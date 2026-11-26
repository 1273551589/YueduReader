package com.ayanami.reader.core.pipeline

import com.ayanami.reader.core.model.Book
import com.ayanami.reader.core.model.BookChapter
import com.ayanami.reader.core.model.BookSource
import com.ayanami.reader.core.model.SearchBook
import com.ayanami.reader.core.model.TextChapter
import com.ayanami.reader.core.net.FetchResult
import com.ayanami.reader.core.net.HttpFetcher
import com.ayanami.reader.core.rule.AnalyzeRule
import com.ayanami.reader.core.rule.ContentProcessor
import com.ayanami.reader.core.rule.ExploreUrlParser
import com.ayanami.reader.core.rule.LenientJson
import com.ayanami.reader.core.rule.RuleAnalyzer
import com.ayanami.reader.core.model.RuleError
import com.ayanami.reader.core.rule.JsRuntime
import com.ayanami.reader.core.rule.RuleSteps
import com.ayanami.reader.core.rule.RuleType
import com.ayanami.reader.core.rule.UrlHelper
import com.ayanami.reader.core.rule.UrlOption
import com.ayanami.reader.core.rule.UrlTemplate

/**
 * 一次书源会话：搜索 → 详情 → 目录 → 正文。
 *
 * **实例粒度是本类最重要的一条纪律**（方案 §4.5）：
 * 四个阶段各自 new 一个 [AnalyzeRule]，正文阶段内部复用。
 * 理由：规则缓存与错误状态是实例字段，复用一个实例会让
 * 上一阶段的失败污染这一阶段的判断。
 *
 * 变量表 [sharedVars] 是唯一的跨阶段状态，`@put/@get` 靠它累积。
 *
 * ### v0.4.0 修复的请求层缺陷
 *
 * - 相对 `searchUrl` / `exploreUrl` / `tocUrl` 一律通过 [UrlTemplate]
 *   与 `bookSourceUrl` 拼成绝对地址（书源写 `/s.php` 时以前直接抛 URL 异常）
 * - POST body 里的 `{{key}}` / `{{page}}` 真做替换（以前原样发出去 → 搜空）
 * - 请求参数按书源声明的 `charset` 编码（GBK 站以前用 UTF-8 编码 → 乱码）
 */
class SourceSession(
    val source: BookSource,
    /** 体检模式：强制礼貌间隔、不重试 4xx。 */
    val polite: Boolean = false,
    /**
     * 净化规则链（用户启用 + 内置）。
     *
     * 由上层注入而不是在会话里现读存储：书源会话是「一个源一次抓取」的
     * 短生命周期对象，让它去碰 SharedPreferences / 文件会把
     * `core:rule` 拉成有状态的服务，单测也更难写。
     */
    val replaceRules: List<com.ayanami.reader.core.model.ReplaceRule> = defaultReplaceRules()
) {
    /** `@put` 写在搜索阶段、正文阶段要能读到 —— 跨阶段共享，但每源独立。 */
    private val sharedVars = LinkedHashMap<String, String>()

    private val fetcher = HttpFetcher

    var lastError: RuleError? = null

    /**
     * 书源自带 header，每个请求都要带上 —— 少带会被判成爬虫。
     *
     * ### 三种写法都要支持
     *
     * 1. JSON 串：`{"User-Agent": "..."}`
     * 2. `@js:` / `<js>` 脚本：动态生成（常用来算签名头）
     * 3. 空
     *
     * 脚本形态是 v0.8.0 缺的：那些源每次请求都少一个签名头，
     * 服务端直接 403 —— 表现为「这个源搜什么都是空的」。
     */
    private val sourceHeaders: Map<String, String> by lazy {
        val raw = source.header
        if (raw.isNullOrBlank()) return@lazy emptyMap()
        val trimmed = raw.trim()

        // 脚本形态：跑一次拿 JSON 串
        if (trimmed.startsWith("@js:", ignoreCase = true) ||
            trimmed.startsWith("<js>", ignoreCase = true)
        ) {
            val script = when {
                trimmed.startsWith("@js:", ignoreCase = true) -> trimmed.substring(4)
                else -> {
                    val close = trimmed.lastIndexOf("</js>", ignoreCase = true)
                    if (close < 0) return@lazy emptyMap()
                    trimmed.substring(4, close)
                }
            }
            val rt = newJsRuntime(
                HttpJsBridge(
                    session = this,
                    currentContent = { null },
                    analyzerProvider = { AnalyzeRule() }
                )
            )
            val out = rt.eval(script, null, baseUrl)?.trim()
            if (out.isNullOrBlank()) {
                noteWarning(currentStage.ifBlank { "header" }, RuleError.JsThrown("header 脚本返回空"))
                return@lazy emptyMap()
            }
            return@lazy LenientJson.parseStringMap(out) ?: emptyMap()
        }

        LenientJson.parseStringMap(trimmed) ?: emptyMap()
    }

    /**
     * `concurrentRate` 解析成「同 host 最小间隔毫秒」。
     *
     * Legado 的格式是 `"并发数/间隔毫秒"`，例如 `"1/1000"` = 同时 1 个、间隔 1s。
     * 也接受纯数字（当间隔用）。
     *
     * ### 为什么必须遵守
     *
     * 书源作者写 `"1/2000"` 就是明确告诉你「这个站经不起并发」。
     * 忽略它的后果不是慢，是**封 IP** —— 而封了之后这个源对所有人都废了。
     */
    internal fun concurrentRateIntervalMs(): Long {
        val raw = source.concurrentRate?.trim().orEmpty()
        if (raw.isEmpty()) return 0L
        // "1/1000" → 取斜杠右边
        val right = raw.substringAfter('/', "").trim()
        val candidate = right.ifEmpty { raw }
        return candidate.toLongOrNull()?.takeIf { it > 0 } ?: 0L
    }

    /** 本会话实际使用的请求间隔：书源声明优先，否则用 [defaultIntervalMs]。 */
    /**
     * `public`：搜索聚合在 `:core:state`，跨模块要读它。
     * 书源的限流参数属于**对外契约**，不是内部实现细节。
     */
    fun effectiveIntervalMs(defaultIntervalMs: Long): Long =
        concurrentRateIntervalMs().takeIf { it > 0 } ?: defaultIntervalMs

    /** 书源基地址：所有相对地址都相对它解析。 */
    private val baseUrl: String
        get() = source.bookSourceUrl.trim().trimEnd('/')

    fun putSharedVar(key: String, value: String) {
        sharedVars[key] = value
    }

    fun getSharedVar(key: String): String? = sharedVars[key]

    /** 供 [HttpJsBridge] 复用：书源 header + 额外 header 合并。 */
    internal fun mergedHeadersFor(extra: Map<String, String>? = null): Map<String, String>? =
        mergedHeaders(extra)

    private fun mergedHeaders(extra: Map<String, String>? = null): Map<String, String>? {
        if (sourceHeaders.isEmpty() && extra == null) return null
        val m = HashMap<String, String>(sourceHeaders)
        extra?.forEach { (k, v) -> m[k] = v }
        return m
    }

    fun reset() {
        sharedVars.clear()
        lastError = null
        warnings.clear()
        jsLogs.clear()
        currentBook = null
        currentChapter = null
    }

    /** 当前阶段正在处理的书籍/章节，供 JS 的 `book.*` / `chapter.*` 读取。 */
    var currentBook: Book? = null
        private set
    var currentChapter: BookChapter? = null

    // ---------------- 按域名 Cookie ----------------
    //
    // 为什么按域名分桶：书源脚本里的 `cookie.getCookie(url)` 期望拿到
    // **该站点**的 cookie；用一个全局串会让 A 站的 session 混进 B 站的请求，
    // 轻则 403，重则串号。

    private val cookieByHost = LinkedHashMap<String, String>()

    private fun hostOf(url: String): String = runCatching {
        java.net.URI(url).host ?: ""
    }.getOrDefault("").lowercase()

    /**
     * 取某 URL 对应站点的 cookie。
     *
     * 书源脚本常写 `cookie.getCookie(url)` 拿服务端下发的 Set-Cookie，
     * 这里只维护由 `cookie.setCookie` / 抓取响应写入的那部分
     * （`enabledCookieJar` 的完整实现见 OkHttp 侧，这两条路径互不覆盖）。
     */
    fun cookieFor(url: String): String {
        val own = cookieByHost[hostOf(url)].orEmpty()
        if (!usesCookieJar) return own
        // enabledCookieJar：服务端下发的 Set-Cookie 也要让脚本看得到
        val jar = com.ayanami.reader.core.net.HttpFetcher.SourceCookieJar.cookieHeader(url)
        return listOf(own, jar).filter { it.isNotBlank() }.joinToString("; ")
    }

    /** 书源是否声明了 `enabledCookieJar`。 */
    internal val usesCookieJar: Boolean get() = source.enabledCookieJar == true

    /** 本会话所有 JS 运行时统一从这里建：带上书源的 `jsLib`。 */
    internal fun newJsRuntime(bridge: HttpJsBridge): JsRuntime =
        JsRuntime(bridge, jsLib = source.jsLib)

    fun setCookieFor(url: String, cookie: String) {
        val host = hostOf(url)
        if (host.isEmpty()) return
        if (cookie.isBlank()) cookieByHost.remove(host) else cookieByHost[host] = cookie
    }

    // ---------------- 跨请求缓存 ----------------
    //
    // 与 `@put` 的 sharedVars 分开：sharedVars 是**规则变量**（会参与 {{}} 插值），
    // cache 是**脚本自己的草稿纸**（token、时间戳），不该被插值吃掉。

    private val jsCache = LinkedHashMap<String, String>()

    fun cachePut(key: String, value: String) {
        jsCache[key] = value
    }

    fun cacheGet(key: String): String? = jsCache[key]

    // ---------------- 请求构建 ----------------

    /** 一次请求的完整描述 —— 把 URL/Body/字符集三件事收口。 */
    private data class Request(
        val url: String,
        val method: String,
        val body: String?,
        val charset: String?,
        /** UrlOption `webView: true` —— 这个页面必须用 WebView 渲染。 */
        val webView: Boolean = false,
        val webJs: String? = null
    )

    /**
     * 从模板构建请求。
     *
     * @param template  书源里的原始串，可能是 `url` 或 `url,{json}`
     * @param vars      变量表（`key` / `page`，以及 `@put` 写入的）
     * @param resolveBase 相对地址的基地址；null 表示用 `bookSourceUrl`
     */
    private fun buildRequest(
        template: String,
        vars: Map<String, String>,
        resolveBase: String? = null
    ): Request {
        val (rawUrl, rawOption) = UrlTemplate.splitUrlOption(template)
        val option: UrlOption? = rawOption?.let { LenientJson.parseUrlOption(it) }
        val charset = option?.charset
        val base = resolveBase ?: baseUrl

        val url = UrlTemplate.render(
            template = rawUrl,
            vars = vars,
            charset = charset,
            baseUrl = base,
            encode = true
        )

        val method = (option?.method ?: "GET").uppercase()

        // body 可能是字符串，也可能是对象/数组 —— Legado 里对象要序列化成 JSON
        val rawBody: String? = when (val b = option?.body) {
            null -> null
            is String -> b
            else -> LenientJson.lenient.toJson(b)
        }

        val body = rawBody?.let { b ->
            UrlTemplate.render(
                template = b,
                vars = vars,
                charset = charset,
                baseUrl = "",
                // form 编码的 body 要编；JSON body 不能编，否则引号变 %22
                encode = !b.trimStart().startsWith("{")
            )
        }

        return Request(url, method, body, charset, option?.webView == true, option?.webJs)
    }

    /** 发一次请求，失败时把错误落到 [lastError]。 */
    private suspend fun execute(req: Request, extraHeaders: Map<String, String>? = null): String? {
        val res = if (req.webView) {
            // 书源显式要求 WebView：OkHttp 拿到的只是没跑 JS 的壳页面
            com.ayanami.reader.core.net.WebViewFetcher.fetch(req.url, req.webJs)
        } else {
            fetcher.fetch(
                url = req.url,
                method = req.method,
                body = req.body,
                headers = mergedHeaders(extraHeaders),
                charsetName = req.charset,
                useCookieJar = usesCookieJar
            )
        }
        return when (res) {
            is FetchResult.Ok -> res.body
            is FetchResult.Err -> {
                lastError = res.error
                null
            }
        }
    }

    // ---------------- 解析搜索/发现页 ----------------

    /**
     * 搜索。
     *
     * @param keyword 关键词
     * @param page    页码（`{{page}}`）
     */
    suspend fun search(keyword: String, page: Int = 1): List<SearchBook> {
        val searchUrl = source.searchUrl
        if (searchUrl.isNullOrBlank()) {
            lastError = RuleError.SkippedStage("书源没有配置搜索")
            return emptyList()
        }
        val rule = source.ruleSearch
        val listRule = rule.bookList
        if (listRule.isNullOrBlank()) {
            lastError = RuleError.SkippedStage("书源没有配置搜索规则")
            return emptyList()
        }

        currentStage = "search"
        val req = buildRequest(
            searchUrl,
            vars = mapOf("key" to keyword, "page" to page.toString()),
            resolveBase = baseUrl
        )
        val body = execute(req) ?: return emptyList()

        return parseList(
            body = body,
            pageUrl = req.url,
            initRule = rule.init,
            listRule = listRule,
            name = rule.name,
            author = rule.author,
            kind = rule.kind,
            intro = rule.intro,
            lastChapter = rule.lastChapter,
            updateTime = rule.updateTime,
            coverUrl = rule.coverUrl,
            wordCount = rule.wordCount,
            bookUrl = rule.bookUrl
        )
    }

    /**
     * 发现页（书城）。
     *
     * `exploreUrl` 是 Legado 的特殊字段，格式是
     * `分类名::地址` 用 `\n` 或 `&&` 分隔的多条；不带 `::` 时整串当一条。
     *
     * @param exploreUrl 单条发现页地址（分类由调用方拆好传进来）
     */
    suspend fun explore(exploreUrl: String, page: Int = 1): List<SearchBook> {
        // ---- ruleExplore 缺失时回落 ruleSearch（对齐 Legado BookList.kt）----
        //
        // Legado 的判断是：
        //   val bookListRule = when {
        //       isSearch -> getSearchRule()
        //       getExploreRule().bookList.isNullOrBlank() -> getSearchRule()  // ← 回落
        //       else -> getExploreRule()
        //   }
        //
        // 也就是说：**发现页没有自己的列表规则时，直接复用搜索规则**。
        // 大量书源只写了 ruleSearch、exploreUrl 只用来提供分类入口，
        // 少了这条回落它们整片「发现」都是空的。
        val r = debugListRuleForExplore() ?: return emptyList()

        currentStage = "explore"
        val req = buildRequest(
            exploreUrl,
            vars = mapOf("page" to page.toString(), "key" to ""),
            resolveBase = baseUrl
        )
        val body = execute(req) ?: return emptyList()

        return parseList(
            body = body,
            pageUrl = req.url,
            listRule = r.bookList ?: return emptyList(),
            name = r.name,
            author = r.author,
            kind = r.kind,
            intro = r.intro,
            lastChapter = r.lastChapter,
            updateTime = r.updateTime,
            coverUrl = r.coverUrl,
            wordCount = r.wordCount,
            bookUrl = r.bookUrl
        )
    }

    /**
     * 发现页该用哪套列表规则。
     *
     * 抽成独立方法只为一件事：**能被单测直接验证**。
     * 这段决策逻辑藏在 `explore()` 里时，要验证「回落是否生效」必须发网络，
     * 而它的正确性恰恰是「34 个书源发现页全空」的关键。
     */
    internal fun debugListRuleForExplore(): ListFields? {
        val exploreRule = source.ruleExplore
        val searchRule = source.ruleSearch
        val useSearch = exploreRule.bookList.isNullOrBlank()

        if (useSearch) {
            if (searchRule.bookList.isNullOrBlank()) {
                lastError = RuleError.SkippedStage("书源没有配置发现规则，也没有可复用的搜索规则")
                return null
            }
            return ListFields(
                bookList = searchRule.bookList,
                name = searchRule.name,
                author = searchRule.author,
                kind = searchRule.kind,
                intro = searchRule.intro,
                lastChapter = searchRule.lastChapter,
                updateTime = searchRule.updateTime,
                coverUrl = searchRule.coverUrl,
                wordCount = searchRule.wordCount,
                bookUrl = searchRule.bookUrl
            )
        }
        return ListFields(
            bookList = exploreRule.bookList,
            name = exploreRule.name,
            author = exploreRule.author,
            kind = exploreRule.kind,
            intro = exploreRule.intro,
            lastChapter = exploreRule.lastChapter,
            updateTime = exploreRule.updateTime,
            coverUrl = exploreRule.coverUrl,
            wordCount = exploreRule.wordCount,
            bookUrl = exploreRule.bookUrl
        )
    }

    /** 搜索/发现共用的字段集合，让「回落」不必复制 10 个参数。 */
    internal data class ListFields(
        val bookList: String?,
        val name: String?,
        val author: String?,
        val kind: String?,
        val intro: String?,
        val lastChapter: String?,
        val updateTime: String?,
        val coverUrl: String?,
        val wordCount: String?,
        val bookUrl: String?
    )

    /**
     * 拆 `exploreUrl` 成 `分类名 to 地址` 列表。
     *
     * 支持 Legado 的全部三种写法（纯文本 / JSON 数组 / `@js` 脚本），
     * 细节见 [ExploreUrlParser]。这里只负责把会话里能用的 JS 运行时接上。
     *
     * ⚠️ **不能在构造时缓存结果**：`@js` 规则可能要发网络请求才能拿到分类，
     * 且用户在设置里改了 JS 相关配置后需要重算。调用方按需调即可，
     * 解析本身是纯字符串操作，很便宜。
     */
    fun exploreCategories(): List<Pair<String, String>> =
        ExploreUrlParser.flatPairs(exploreCategoriesResult())

    /**
     * 带错误信息的版本。UI 需要区分「这个源没有发现页」和
     * 「发现页规则跑挂了」—— 后者要提示用户，前者不该报错。
     */
    fun exploreCategoriesResult(): ExploreUrlParser.Result {
        val js: ((String) -> String?)? = if (needsJs(source.exploreUrl)) {
            { script ->
                // 用独立的运行时：分类脚本的执行失败不该污染后续抓取阶段的 lastError
                val rt = newJsRuntime(
                    HttpJsBridge(
                        session = this,
                        currentContent = { null },
                        analyzerProvider = { AnalyzeRule() }
                    )
                )
                rt.eval(script, null, baseUrl)
            }
        } else null

        val result = ExploreUrlParser.parse(source.exploreUrl, js)
        if (result is ExploreUrlParser.Result.Failed) {
            noteWarning("explore.categories", RuleError.RuleSyntaxError(result.reason))
        }
        return result
    }

    /** 搜索 / 发现共用的列表解析。 */
    private fun parseList(
        body: String,
        pageUrl: String,
        /** 该阶段的 `init` 预处理（见 [runInitRule]）。 */
        initRule: String? = null,
        listRule: String,
        name: String?,
        author: String?,
        kind: String?,
        intro: String?,
        lastChapter: String?,
        updateTime: String?,
        coverUrl: String?,
        wordCount: String?,
        bookUrl: String?
    ): List<SearchBook> {
        val analyze = attachJs(newAnalyzer(body, pageUrl))
        // 先跑 init —— 后续字段里的 `{{变量}}` 全靠它填
        runInitRule(analyze, initRule)

        // ---- bookUrlPattern：搜索命中了详情页就直接当详情解析 ----
        //
        // 真实场景：不少站在「搜索」时如果关键词精确匹配，会直接 302/渲染到
        // **详情页**而不是列表页。此时列表选择器必然命中 0 条，整条搜索白跑。
        // Legado 的处理是先用 `bookUrlPattern` 判断当前 URL 是不是详情页，
        // 是的话跳过列表、直接走详情页字段抽取。
        val pattern = source.bookUrlPattern
        if (pattern != null && pattern.isNotBlank() && shouldTreatAsDetail(pageUrl, pattern)) {
            val name = analyze.getString(name ?: "tag.h1@text")?.trim().orEmpty()
            if (name.isNotEmpty()) {
                return listOf(
                    com.ayanami.reader.core.model.SearchBook(
                        name = name,
                        author = analyze.getString(author)?.trim().orEmpty(),
                        kind = analyze.getString(kind)?.takeIf { it.isNotBlank() },
                        intro = analyze.getString(intro)?.takeIf { it.isNotBlank() },
                        lastChapter = analyze.getString(lastChapter)?.takeIf { it.isNotBlank() },
                        updateTime = analyze.getString(updateTime)?.takeIf { it.isNotBlank() },
                        coverUrl = analyze.getStringSingle(coverUrl)?.takeIf { it.isNotBlank() },
                        wordCount = analyze.getString(wordCount)?.takeIf { it.isNotBlank() },
                        bookUrl = pageUrl,
                        origin = source.bookSourceUrl,
                        originName = source.bookSourceName
                    )
                )
            }
        }

        val elements = analyze.getElements(stripForList(listRule)).let { list ->
            // `-` 倒序 / `+` 正序（见 [listOrderOf]）
            if (listOrderOf(listRule) < 0) list.reversed() else list
        }
        if (elements.isEmpty()) {
            lastError = RuleError.SelectorEmpty("$currentStage.bookList")
            return emptyList()
        }

        val out = ArrayList<SearchBook>()
        // 只有规则里真出现 @js 才建引擎 —— 26 条搜索结果不值得建 26 个 Rhino
        val searchRules = listOf(
            name, author, kind, intro, lastChapter, updateTime, coverUrl, wordCount, bookUrl
        )
        val needJs = searchRules.any { needsJs(it) }

        for (el in elements) {
            // 每条再用独立实例，避免条目间状态串
            val per = AnalyzeRule().apply {
                bindSharedVars(sharedVars)
                setContent(el, pageUrl)
                onRuleError = { e -> noteWarning(currentStage, e) }
            }
            if (needJs) attachJsForElement(per, el)
            val bookName = per.getString(name ?: "tag.a@text")?.trim().orEmpty()
            if (bookName.isEmpty()) continue
            val url = per.getStringSingle(bookUrl ?: "tag.a@href")?.trim().orEmpty()
            if (url.isEmpty()) continue
            out.add(
                SearchBook(
                    name = bookName,
                    author = per.getString(author)?.trim().orEmpty(),
                    kind = per.getString(kind)?.takeIf { it.isNotBlank() },
                    intro = per.getString(intro)?.takeIf { it.isNotBlank() },
                    lastChapter = per.getString(lastChapter)?.takeIf { it.isNotBlank() },
                    updateTime = per.getString(updateTime)?.takeIf { it.isNotBlank() },
                    coverUrl = per.getStringSingle(coverUrl)?.takeIf { it.isNotBlank() },
                    wordCount = per.getString(wordCount)?.takeIf { it.isNotBlank() },
                    bookUrl = url,
                    origin = source.bookSourceUrl,
                    originName = source.bookSourceName
                )
            )
        }
        if (out.isEmpty()) lastError = RuleError.SelectorEmpty("$currentStage.items")
        return out
    }

    // ---------------- 详情 ----------------

    suspend fun bookInfo(bookUrl: String): Book? {
        // 详情页脚本可能引用 `baseUrl`
        currentChapter = null
        val rule = source.ruleBookInfo

        currentStage = "bookInfo"
        val url = UrlTemplate.resolveIfRelative(baseUrl, bookUrl)
        val body = execute(Request(url, "GET", null, null)) ?: return null

        val analyze = attachJs(newAnalyzer(body, url))
        runInitRule(analyze, rule.init)

        val name = analyze.getString(rule.name ?: "tag.h1@text")?.trim().orEmpty()
        // tocUrl 可能是相对地址 —— 不拼就会拿 "/list/1.html" 去发请求
        val tocUrl = analyze.getStringSingle(rule.tocUrl)?.trim().orEmpty()
            .let { if (it.isBlank()) url else UrlTemplate.resolveIfRelative(url, it) }

        return Book(
            name = name,
            author = analyze.getString(rule.author)?.trim().orEmpty(),
            intro = analyze.getString(rule.intro)?.takeIf { it.isNotBlank() },
            kind = analyze.getString(rule.kind)?.takeIf { it.isNotBlank() },
            lastChapter = analyze.getString(rule.lastChapter)?.takeIf { it.isNotBlank() },
            updateTime = analyze.getString(rule.updateTime)?.takeIf { it.isNotBlank() },
            coverUrl = analyze.getStringSingle(rule.coverUrl)?.takeIf { it.isNotBlank() },
            wordCount = analyze.getString(rule.wordCount)?.takeIf { it.isNotBlank() },
            tocUrl = tocUrl,
            bookUrl = url,
            origin = source.bookSourceUrl,
            originName = source.bookSourceName
        ).also {
            if (it.name.isBlank()) lastError = RuleError.SelectorEmpty("bookInfo.name")
        }
    }

    // ---------------- 目录 ----------------

    suspend fun toc(book: Book): List<BookChapter> {
        // 目录阶段的 @js 会用到 `book.name` / `book.tocUrl`
        currentBook = book
        val rule = source.ruleToc
        if (rule.chapterList.isNullOrBlank()) {
            lastError = RuleError.SkippedStage("书源没有配置目录规则")
            return emptyList()
        }

        currentStage = "toc"
        val startUrl = UrlTemplate.resolveIfRelative(
            baseUrl,
            book.tocUrl.ifBlank { book.bookUrl }
        )
        val out = ArrayList<BookChapter>()
        val visitedPages = LinkedHashSet<String>()

        var pageUrl: String? = startUrl
        var firstBody: String? = execute(Request(startUrl, "GET", null, null))
        if (firstBody == null) return emptyList()

        while (pageUrl != null && visitedPages.size < MAX_TOC_PAGES) {
            if (!visitedPages.add(pageUrl)) break

            val currentBody = firstBody ?: run {
                val r = HttpFetcher.fetch(pageUrl, headers = mergedHeaders())
                if (r is FetchResult.Ok) r.body else {
                    if (out.isEmpty()) lastError = (r as FetchResult.Err).error
                    break
                }
            }
            firstBody = null

            val analyze = attachJs(newAnalyzer(currentBody, pageUrl))
            // AnalyzeRule 内部会处理 {{}} 插值，这里直接传原串
            runInitRule(analyze, rule.init)

            // 下一页规则要在**当前页**上求值，不能等循环变量被改写
            val nextRaw: String? = rule.nextTocUrl
                ?.takeIf { it.isNotBlank() }
                ?.let { r -> analyze.getString(r)?.trim().orEmpty().ifEmpty { null } }

            val elements = try {
                analyze.getElements(stripForList(rule.chapterList ?: ""))
            } catch (e: UnsupportedRuleException) {
                return emptyList()
            }
            if (elements.isEmpty() && out.isEmpty()) {
                lastError = RuleError.SelectorEmpty("toc.chapterList")
                return emptyList()
            }

            // 只有规则里真的出现 @js / <js> 才建 JS 引擎。
            // 否则 421 章目录会白建 421 个 Rhino 运行时（实测体检从 2.3s 涨到 9.6s）。
            val needJs = needsJs(rule.chapterName) || needsJs(rule.chapterUrl)

            for (el in elements) {
                val per = AnalyzeRule().apply {
                    bindSharedVars(sharedVars)
                    setContent(el, pageUrl)
                    onRuleError = { e -> noteWarning(currentStage, e) }
                }
                if (needJs) attachJsForElement(per, el)
                val title = per.getString(rule.chapterName ?: "tag.a@text")?.trim().orEmpty()
                val chapterUrlRaw = per.getStringSingle(rule.chapterUrl ?: "tag.a@href")?.trim().orEmpty()
                if (title.isEmpty() || chapterUrlRaw.isEmpty()) continue
                val chapterUrl = UrlTemplate.resolveIfRelative(pageUrl, chapterUrlRaw)
                out.add(BookChapter(title = title, url = chapterUrl, index = out.size))
            }

            pageUrl = nextRaw?.let { UrlTemplate.resolveIfRelative(pageUrl, it) }
        }

        if (out.isEmpty()) {
            lastError = RuleError.SelectorEmpty("toc.items")
            return out
        }
        // `-chapterList` = 目录倒序（很多站最新章节在前）
        val ordered = if (listOrderOf(rule.chapterList) < 0) out.reversed() else out
        // 重排后 index 必须与顺序一致 —— 阅读器靠它算「第 N 章」
        return ordered.mapIndexed { i, c -> c.copy(index = i) }
    }

    // ---------------- 正文 ----------------

    /**
     * @param maxPages 正文分页上限。体检传 1–2（只要判断"能读到"），
     *   正常阅读用默认的 [MAX_CONTENT_PAGES]（要读完整章）。
     */
    suspend fun content(chapter: BookChapter, maxPages: Int = MAX_CONTENT_PAGES): TextChapter? {
        // 正文阶段的 @js 会用到 `chapter.title` / `book.name`
        currentChapter = chapter
        val rule = source.ruleContent
        if (rule.content.isNullOrBlank()) {
            lastError = RuleError.SkippedStage("书源没有配置正文规则")
            return null
        }

        currentStage = "content"
        val chapterUrl = UrlTemplate.resolveIfRelative(baseUrl, chapter.url)
        val body = execute(Request(chapterUrl, "GET", null, null)) ?: return null

        // 正文阶段内复用同一实例（同一章的分页合并、图片抽取都靠它）
        val analyze = attachJs(newAnalyzer(body, chapterUrl))

        val text = analyze.getString(rule.content)?.trim().orEmpty()
        if (text.isEmpty()) {
            analyze.lastError?.let { lastError = it }
                ?: run { lastError = RuleError.SelectorEmpty("content.content") }
            return null
        }

        // ---- 正文分页 ----
        // 很多站的正文是分页的，不合并就只能读到第一页 —— 这是"读不完一本书"的直接原因。
        val pieces = ArrayList<String>().apply { add(text) }
        val visited = LinkedHashSet<String>().apply { add(chapterUrl) }
        var nextUrl: String? = rule.nextContentUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { analyze.getStringSingle(it)?.trim().orEmpty().ifEmpty { null } }
            ?.let { UrlTemplate.resolveIfRelative(chapterUrl, it) }

        var pageCount = 1
        while (nextUrl != null && pageCount < maxPages) {
            if (!visited.add(nextUrl)) break

            val r = HttpFetcher.fetch(nextUrl, headers = mergedHeaders())
            if (r !is FetchResult.Ok) break

            val pageAnalyze = attachJs(newAnalyzer(r.body, nextUrl))
            val pageText = pageAnalyze.getString(rule.content)?.trim().orEmpty()
            if (pageText.isEmpty()) break
            pieces.add(pageText)
            pageCount++

            val cur = nextUrl
            nextUrl = rule.nextContentUrl
                ?.takeIf { it.isNotBlank() }
                ?.let { pageAnalyze.getStringSingle(it)?.trim().orEmpty().ifEmpty { null } }
                ?.let { UrlTemplate.resolveIfRelative(cur, it) }
        }

        val merged = pieces.joinToString("\n")

        // 正文内的图（图片型源与插图）。
        // 必须在净化之前抽 —— 净化后 `<img>` 只剩标签形式，能抽到；
        // 但要拿到**绝对地址**，所以这里先按 chapterUrl 补全。
        val images = Regex("""<img[^>]+src=['"]([^'"]+)['"]""")
            .findAll(merged)
            .map { UrlTemplate.resolveIfRelative(chapterUrl, it.groupValues[1]) }
            .distinct()
            .toList()

        // ---- 净化 ----
        // 这是「正文出现上一章/下一章」的正式修复点：
        //   1) 先执行书源自带的 ruleContent.replaceRegex（源作者最懂自家站点）
        //   2) 再跑用户/内置的 ReplaceRule 链
        //   3) 统一做 HTML → 文本（块级标签换行、实体反转义、保留 img）
        // 以前这里的 cleanHtml 只处理 br/p，且完全没有执行 replaceRegex。
        val clean = ContentProcessor.process(
            text = merged,
            sourceReplaceRegex = rule.replaceRegex,
            rules = replaceRules,
            isHtml = true,
            // `@js:` 形态的 replaceRegex：脚本拿到正文（result），返回值即替换结果
            jsExecutor = { script, text ->
                newJsRuntime(
                    HttpJsBridge(
                        session = this,
                        currentContent = { null },
                        analyzerProvider = { AnalyzeRule() }
                    ).also { b -> b.logSink = { msg -> jsLogs.add(msg) } }
                ).run {
                    // 与 AnalyzeRule 的 @js 约定一致：上一步结果放在 `result`
                    bindVar("result", text)
                    bindVar("baseUrl", chapterUrl)
                    eval(script, text, chapterUrl)
                }
            }
        )

        if (clean.isEmpty() && images.isEmpty()) {
            lastError = RuleError.SelectorEmpty("content.text")
            return null
        }

        return TextChapter(
            title = chapter.title,
            url = chapterUrl,
            text = clean,
            images = images
        )
    }

    // ---------------- helpers ----------------

    /**
     * 列表型规则只吃选择器部分。
     *
     * v0.4.0 起统一走 [RuleSteps.selectorSteps] —— 之前用 `indexOf('@')`
     * 只切第一段，`class.odd.0@tag.a@href` 的列表规则会被截成
     * `class.odd.0`，丢掉整段下钻。
     */
    private fun stripForList(ruleRaw: String): String {
        val parsed = RuleAnalyzer.parsePrefix(ruleRaw)
        if (parsed.type == RuleType.Js) {
            lastError = RuleError.UnsupportedApi("@js 规则（列表选择器不支持脚本）")
            throw UnsupportedRuleException()
        }
        // 去掉 `##正则##` 尾巴（列表层的正则在逐条取值时应用）
        var noRegex = parsed.rule.substringBefore("##").trim()
        // 剥掉开头的 `-` / `+` 排序修饰符 —— 它由 [listOrderOf] 单独读取，
        // 留在选择器里会变成非法 CSS（`-class.item` 直接抛异常）
        if (noRegex.startsWith("-") || noRegex.startsWith("+")) {
            noRegex = noRegex.substring(1).trimStart()
        }
        val steps = RuleSteps.splitSteps(noRegex).map { it.trim() }.filter { it.isNotEmpty() }
        val sel = RuleSteps.selectorSteps(steps)
        return sel.joinToString("@")
    }

    /**
     * 读取 `bookList` / `chapterList` 开头的排序修饰符。
     *
     * Legado 的约定（`BookList.kt`）：
     * - `-` 倒序：`-class.item` → 先解析再 `reverse()`
     * - `+` 正序：`+class.item` → 显式正序（与不写等价，但兼容作者写法）
     *
     * 用途：很多站点的目录是「最新章节在前」，作者用 `-` 明确要求倒序。
     * 忽略它会让一卷书从最后一章开始读。
     */
    internal fun listOrderOf(ruleRaw: String?): Int = when {
        ruleRaw.isNullOrBlank() -> 0
        ruleRaw.trimStart().startsWith("-") -> -1
        ruleRaw.trimStart().startsWith("+") -> 1
        else -> 0
    }

    /**
     * 这个 URL 是不是「详情页」？
     *
     * `bookUrlPattern` 是书源作者写的正则（如 `/book/\d+\.html`）。
     * 写错了不该让整条搜索崩掉，所以编译失败按「不是详情页」处理。
     */
    private fun shouldTreatAsDetail(url: String, pattern: String): Boolean =
        runCatching { Regex(pattern).containsMatchIn(url) }.getOrDefault(false)

    /**
     * 执行某阶段的 `init` 预处理规则。
     *
     * ### 它是干什么的
     *
     * Legado 的 `ruleSearch.init` / `ruleBookInfo.init` / `ruleToc.init` 是
     * **在解析正式字段之前**跑的一段规则，典型用途：
     * - `@js:` 把 HTML 里的一段 JS 变量抽出来存进变量表（后续字段用 `{{x}}` 引用）
     * - 修正被转义过的 HTML
     * - 从 `<script>` 里拿 JSON
     *
     * 该脚本**没有返回值**（返回值被忽略），副作用写在 `@put` / `sharedVars` 上。
     *
     * ### 为什么以前完全没实现
     *
     * v0.8.0 把 `init` 字段读进来了却从不执行 —— 所有依赖它的书源，
     * 后续字段里的 `{{变量}}` 全是空串，整条规则静默返回空。
     */
    private fun runInitRule(analyze: com.ayanami.reader.core.rule.AnalyzeRule, initRule: String?) {
        if (initRule.isNullOrBlank()) return
        // init 的结果没人用，但跑一次就能把 @put 的变量填进变量表
        analyze.getString(initRule)
    }

    /**
     * 每阶段一个全新的 [AnalyzeRule]，并配一个属于它的 [JsRuntime]。
     *
     * 为什么 JS 运行时也要每阶段新建：`java.put` 的变量本该跨阶段存活，
     * 那部分走 [sharedVars]；但编译缓存、`lastUnsupported`、超时计数是**实例状态**，
     * 跨阶段复用会让"上一阶段的脚本报错"污染这一阶段的判断。
     */
    private fun newAnalyzer(content: String, url: String): AnalyzeRule {
        val a = AnalyzeRule()
        a.bindSharedVars(sharedVars)
        a.setContent(content, url)
        // 出错当下就记，不能事后看 lastError（会被后续成功冲掉）
        a.onRuleError = { e -> noteWarning(currentStage, e) }
        return a
    }

    /** 当前正在跑哪个阶段，供警告归类。 */
    @Volatile
    var currentStage: String = ""

    /**
     * 阶段级 `@js` 运行时。
     *
     * 注意 `currentContent = { null }` 是**对的**，不是 bug：
     * `JsRuntime` 里取值顺序是 `content ?: bridge.currentContent()`，
     * 而 `AnalyzeRule` 已经把 HTML 存进自己的 `element/document` 了，
     * `java.getString` 走的是那条路径。这里只在**条目级**（[attachJsForElement]）
     * 才需要给出具体的 Element。
     */
    private fun attachJs(analyzer: AnalyzeRule): AnalyzeRule {
        val bridge = HttpJsBridge(
            session = this,
            currentContent = { null },
            analyzerProvider = { analyzer }
        )
        bridge.logSink = { msg -> jsLogs.add(msg) }
        analyzer.jsRuntime = newJsRuntime(bridge)
        return analyzer
    }

    /** 这条规则串是否需要 JS 运行时。 */
    private fun needsJs(rule: String?): Boolean {
        if (rule.isNullOrBlank()) return false
        return rule.contains("@js:", ignoreCase = true) ||
            rule.contains("<js>", ignoreCase = true)
    }

    /** 给某个条目元素配 JS 运行时：`java.getString` 要落在这一条上。 */
    private fun attachJsForElement(analyzer: AnalyzeRule, el: org.jsoup.nodes.Element) {
        val bridge = HttpJsBridge(
            session = this,
            currentContent = { el },
            analyzerProvider = { analyzer }
        )
        bridge.logSink = { msg -> jsLogs.add(msg) }
        analyzer.jsRuntime = newJsRuntime(bridge)
    }

    /** `java.log` 的输出，方便在体检报告里显示。 */
    val jsLogs = ArrayList<String>()

    /**
     * 拿到的**非致命**规则错误。
     *
     * 场景：`ruleSearch.name` 的正则写错了，但 `getString` 会返回原文，
     * 于是"名字有值"、整条流程能跑通 → 状态仍是「抽样可读」，
     * 用户完全不知道书名其实是错的。
     *
     * 这里把过程中的错误收集起来，体检报告里作为「警告」显示。
     */
    val warnings = ArrayList<Pair<String, RuleError>>()

    fun noteWarning(stage: String, e: RuleError?) {
        if (e == null) return
        // 同一阶段同类错误只记一次，避免 421 章刷屏
        if (warnings.any { it.first == stage && it.second.javaClass == e.javaClass }) return
        warnings.add(stage to e)
    }

    class UnsupportedRuleException : RuntimeException()

    private companion object {
        /** 目录分页上限：防止规则写错导致无限抓。 */
        const val MAX_TOC_PAGES = 50

        /** 正文分页上限。 */
        const val MAX_CONTENT_PAGES = 20
    }
}

/**
 * 净化规则的进程级默认值。
 *
 * ### 为什么要有这个「全局默认」
 *
 * `SourceSession` 在 8 个地方被 new（搜索/详情/目录/正文/下载/体检/续读…）。
 * 如果每个构造点都要手动传规则链，漏一处就是「这里正文没净化」——
 * 而正文净化恰恰是最需要一致的地方。
 *
 * 所以由宿主在启动时注入一个 provider，`SourceSession` 默认取它；
 * 单测里不注入就是空列表，行为可预测。
 */
object ReplaceRuleRegistry {

    /**
     * 规则提供者。宿主启动时用 `Settings.replaceRuleEnabled` 判断后注入。
     *
     * 返回空列表 = 这条链路不做用户规则净化（书源自带的 replaceRegex 仍会跑）。
     */
    @Volatile
    var provider: (() -> List<com.ayanami.reader.core.model.ReplaceRule>)? = null

    /** 取当前规则。没注入时返回空列表（不是内置规则 —— 由宿主决定）。 */
    fun get(): List<com.ayanami.reader.core.model.ReplaceRule> =
        runCatching { provider?.invoke() }.getOrNull() ?: emptyList()

    fun install(p: (() -> List<com.ayanami.reader.core.model.ReplaceRule>)?) {
        provider = p
    }
}

/** [SourceSession.replaceRules] 的默认实参。 */
private fun defaultReplaceRules(): List<com.ayanami.reader.core.model.ReplaceRule> =
    ReplaceRuleRegistry.get()
