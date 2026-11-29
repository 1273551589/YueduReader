package com.ayanami.reader.feature.store

import android.util.Log
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.webBook.WebBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Legado 式「按源浏览」数据层。
 *
 * ## 为什么单独一个引擎
 * [BookstoreEngine] 做的是**跨源聚合**（把所有源的书混成一个列表、去重）。
 * 业主实测后指出：那样会丢信息，而且 Legado 的原生体验是
 * **一个源一个入口 → 看它的分类 → 点分类看书**。
 *
 * 这样做的三个好处：
 * 1. **不丢源**：单源能出的书，聚合后可能被去重吃掉
 * 2. **符合用户预期**：用惯 Legado 的人就是按源找书
 * 3. **失败可见**：某个源坏了，在那个入口上看得到，而不是被合并掩盖
 *
 * 所以本类是书店的**主路径**，[BookstoreEngine] 的聚合降为「全部」一个特殊入口。
 */
internal class SourceBrowseEngine {

    companion object {
        const val TAG = "SourceBrowse"

        /** 跨域并发上限 */
        private const val MAX_CONCURRENCY = 4

        /**
         * 已知**规则失效**的源特征。
         *
         * ## 为什么要有这个名单
         * 33 条源能拿到分类但解析 0 本（`ruleExplore` 与站点 HTML 不匹配）。
         * 让用户点进去看到空列表是很差的体验 —— 但**也不能直接隐藏**，
         * 因为站点可能哪天恢复、或者只是暂时抽风。
         *
         * 折中：**首次探测失败后标记**，UI 上灰显 + 一句说明，
         * 用户仍可点进去「重试」。名单存内存（重启会重新探），
         * 避免把一次性失败永久钉死。
         */
        private val knownBroken = java.util.concurrent.ConcurrentHashMap<String, String>()
    }

    /**
     * 词典（懒加载，UI 与引擎共用一份）。
     *
     * ⚠️ **不能用 `classLoader.getResourceAsStream`** ——
     * Android 的 assets 打在 APK 里，不在 JVM classpath 上，
     * 那个 API 只会返回 null（本地单测能过，真机就空）。
     * 必须用 `appCtx.assets.open(...)`。
     */
    private val uiLexicon: StoreLexicon by lazy {
        runCatching {
            val ctx = splitties.init.appCtx
            ctx.assets.open(StoreLexicon.ASSET_PATH).bufferedReader().use { it.readText() }
        }.getOrNull()?.let { StoreLexicon.parse(it) } ?: StoreLexicon.degraded()
    }

    /** 一条源 + 它的分类（供源列表页用）。 */
    internal data class SourceEntry(
        val sourceUrl: String,
        val sourceName: String,
        val group: String?,
        /** 分类数；-1 = 还没探测 */
        val categoryCount: Int = -1,
        /** 已知失效原因；null = 正常 */
        val brokenReason: String? = null,
    )

    /** 一条分类（点进去加载书）。 */
    internal data class CategoryEntry(
        val title: String,
        val url: String,
    )

    // ---------- 源列表 ----------

    /**
     * 全部可探索的源，按分组排序。
     *
     * **不过滤失效源** —— 而是在 [SourceEntry.brokenReason] 上标记，
     * 让 UI 决定怎么显示。用户有知情权。
     */
    suspend fun allSources(): List<SourceEntry> = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.all
            .filter { it.enabled && it.enabledExplore && !it.exploreUrl.isNullOrBlank() }
            .map { src ->
                SourceEntry(
                    sourceUrl = src.bookSourceUrl,
                    sourceName = src.bookSourceName,
                    group = src.bookSourceGroup,
                    brokenReason = knownBroken[src.bookSourceUrl],
                )
            }
            // 有分组的排前面，组内按名字
            .sortedWith(compareBy({ it.group.isNullOrBlank() }, { it.group ?: "" }, { it.sourceName }))
    }

    private suspend fun sourceByUrl(url: String): BookSource? = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.all.firstOrNull { it.bookSourceUrl == url }
    }

    // ---------- 分类 ----------

    /**
     * 拿一个源的全部分类。
     *
     * 只取 `type == "url"`（照抄引擎 `ExploreShowViewModel:156`）——
     * `text`/`button`/`toggle`/`select` 是**筛选控件**，不是分类。
     */
    suspend fun categories(sourceUrl: String): List<CategoryEntry> = withContext(Dispatchers.IO) {
        val src = sourceByUrl(sourceUrl) ?: return@withContext emptyList()
        runCatching {
            src.exploreKinds()
                .filter { it.type == ExploreKind.Type.url && !it.url.isNullOrBlank() }
                .mapNotNull { kind ->
                    val u = kind.url ?: return@mapNotNull null
                    CategoryEntry(title = kind.title.ifBlank { "未命名" }, url = u)
                }
        }.getOrElse { e ->
            Log.w(TAG, "categories(${src.bookSourceName}) 失败: ${e.message}")
            emptyList()
        }
    }

    // ---------- 书 ----------

    /**
     * 拿某源某分类的第 [page] 页。
     *
     * 失败时**记录到 [knownBroken]**，让源列表能反映「这条源用不了」。
     */
    suspend fun page(
        sourceUrl: String,
        categoryUrl: String,
        page: Int,
    ): List<SearchBook> = withContext(Dispatchers.IO) {
        val src = sourceByUrl(sourceUrl) ?: return@withContext emptyList()
        runCatching {
            WebBook.exploreBookAwait(src, categoryUrl, page)
        }.getOrElse { e ->
            Log.w(TAG, "page(${src.bookSourceName}, p$page) 失败: ${e.message}")
            emptyList()
        }
    }

    /**
     * 探测一个源是否可用（源列表页首次进入时用）。
     *
     * 判据：**前 2 个分类里至少一个能拿到 ≥1 本**。
     * 只要有一个分类出书，就认为源是活的 ——
     * 有些源的部分分类确实没内容（空栏目）。
     */
    suspend fun probe(sourceUrl: String): Int = withContext(Dispatchers.IO) {
        val cats = categories(sourceUrl)
        if (cats.isEmpty()) {
            knownBroken[sourceUrl] = "无法读取分类"
            return@withContext 0
        }
        for (cat in cats.take(2)) {
            val books = page(sourceUrl, cat.url, 1)
            if (books.isNotEmpty()) {
                knownBroken.remove(sourceUrl)
                return@withContext cats.size
            }
        }
        knownBroken[sourceUrl] = "分类页解析不到书（规则可能失效）"
        cats.size
    }

    /** 并发探测多条源（源列表页首屏用）。 */
    suspend fun probeAll(
        sources: List<SourceEntry>,
        onEach: (SourceEntry) -> Unit = {},
    ): List<SourceEntry> = coroutineScope {
        val sem = Semaphore(MAX_CONCURRENCY)
        sources.map { entry ->
            async(Dispatchers.IO) {
                val cats = sem.withPermit { probe(entry.sourceUrl) }
                entry.copy(
                    categoryCount = cats,
                    brokenReason = knownBroken[entry.sourceUrl],
                ).also { onEach(it) }
            }
        }.awaitAll()
    }

    // ---------- 搜索 ----------

    /**
     * 用某条源搜索关键字。
     *
     * ## 与探索是两条独立链路
     * - 探索走 `exploreUrl` + `ruleExplore`（分类页）
     * - 搜索走 `searchUrl` + `ruleSearch`（搜索接口）
     *
     * 所以「分类能出书但搜索搜不到」完全可能 —— 源的 `ruleSearch` 坏了而已。
     * 业主反馈「许多书源都搜不到书」就是这条链路的问题。
     */
    suspend fun search(
        sourceUrl: String,
        key: String,
        page: Int = 1,
    ): List<SearchBook> = withContext(Dispatchers.IO) {
        val src = sourceByUrl(sourceUrl) ?: return@withContext emptyList()
        if (src.searchUrl.isNullOrBlank()) return@withContext emptyList()
        runCatching {
            WebBook.searchBookAwait(src, key, page)
        }.getOrElse { e ->
            Log.w(TAG, "search(${src.bookSourceName}, $key) 失败: ${e.javaClass.simpleName}: ${e.message?.take(60)}")
            emptyList()
        }
    }

    /**
     * 跨源搜索：对每条源并发搜关键词，**边搜边回调**。
     *
     * ## 为什么要逐条回调
     * 51 条源全跑完要 1-2 分钟。如果用 collect 等全部完成，
     * 用户会盯着空白页等两分钟。逐条回调让结果**一个个出现**，
     * 先搜到的先显示 —— 这是搜索体验的关键。
     *
     * ## 为什么按源分组返回而不是合并
     * 搜索结果里同一本书可能来自 5 个源。合并后用户无法选择
     * 「我想要落宅那版」（不同源的正文质量和更新速度差别很大）。
     * 所以返回 `List<SourceSearchResult>`，由 UI 决定怎么分组。
     *
     * @param onResult 每搜完一条源就回调一次（在 IO 线程，UI 侧自行切主线程）
     */
    fun searchAll(
        key: String,
        r18Enabled: Boolean,
    ): kotlinx.coroutines.flow.Flow<SourceSearchResult> = kotlinx.coroutines.flow.channelFlow {
        val keyword = key.trim()
        if (keyword.isEmpty()) return@channelFlow

        val sources = allSources().filter { entry ->
            if (!r18Enabled) !isR18Source(entry) else true
        }

        val sem = Semaphore(MAX_CONCURRENCY)
        sources.map { entry ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val src = sourceByUrl(entry.sourceUrl)
                    val result = if (src == null || src.searchUrl.isNullOrBlank()) {
                        SourceSearchResult(entry, emptyList(), "无 searchUrl")
                    } else {
                        runCatching {
                            val raw = WebBook.searchBookAwait(src, keyword, 1)
                            // 关键：过滤掉「错误页被当书名」的脏数据
                            val clean = SearchSanitizer.filter(raw)
                            SourceSearchResult(
                                source = entry,
                                books = clean,
                                error = if (clean.isEmpty() && raw.isNotEmpty()) {
                                    "全是脏数据（${raw.size} 条错误页）"
                                } else null,
                            )
                        }.getOrElse { e ->
                            SourceSearchResult(
                                source = entry,
                                books = emptyList(),
                                error = friendlyError(e),
                            )
                        }
                    }
                    send(result)
                }
            }
        }.awaitAll()
    }

    /** 一条源的搜索结果。 */
    internal data class SourceSearchResult(
        val source: SourceEntry,
        val books: List<SearchBook>,
        /** null = 正常；非空 = 失败原因（给用户看的） */
        val error: String? = null,
    ) {
        val isOk: Boolean get() = books.isNotEmpty()
    }

    /**
     * 把异常翻译成用户能懂的话。
     *
     * ## 为什么不能直接显示异常名
     * `SSLHandshakeException` 对用户没有意义。而且这些多半是
     * **站点倒闭 / 被墙 / 证书过期**，说清楚比报技术名词有用。
     */
    private fun friendlyError(e: Throwable): String {
        val msg = e.message.orEmpty()
        return when {
            e is javax.net.ssl.SSLException || msg.contains("SSL", true) ->
                "SSL 连接失败（站点证书问题或被拦截）"
            e is java.net.SocketTimeoutException || msg.contains("timeout", true) ->
                "连接超时"
            msg.contains("unexpected end of stream", true) ->
                "连接被中断（站点可能已失效）"
            e is java.net.UnknownHostException ->
                "域名解析失败（站点可能已关闭）"
            else -> "请求失败：${e.javaClass.simpleName}"
        }
    }

    /**
     * 全量搜索诊断：对每条源跑同一个关键字，记录结果。
     *
     * 用来回答「为什么很多源搜不到书」——是修的问题还是源的问题。
     */
    suspend fun diagnoseSearch(key: String): List<String> = withContext(Dispatchers.IO) {
        val sources = allSources()
        val out = java.util.Collections.synchronizedList(ArrayList<String>())
        Log.d(TAG, "[SEARCH-DIAG] 关键字「$key」共 ${sources.size} 条源")

        val sem = Semaphore(MAX_CONCURRENCY)
        coroutineScope {
            sources.map { entry ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val src = sourceByUrl(entry.sourceUrl) ?: return@withPermit
                        val hasSearchUrl = !src.searchUrl.isNullOrBlank()
                        val row = runCatching {
                            if (!hasSearchUrl) {
                                return@runCatching "无searchUrl|${src.bookSourceName}|0|-"
                            }
                            val books = WebBook.searchBookAwait(src, key, 1)
                            val status = if (books.isEmpty()) "搜到0本" else "有结果"
                            "$status|${src.bookSourceName}|${books.size}|${books.firstOrNull()?.name ?: "-"}"
                        }.getOrElse { e ->
                            "异常|${src.bookSourceName}|0|${e.javaClass.simpleName}: ${e.message?.take(50)}"
                        }
                        out.add(row)
                        Log.d(TAG, "[SEARCH-DIAG] $row")
                    }
                }
            }.awaitAll()
        }
        out.sorted()
    }

    /** 该源是否属于成人源（R18 关闭时整源不展示）。 */
    internal fun isR18Source(entry: SourceEntry): Boolean {
        val name = entry.sourceName.lowercase()
        val group = entry.group.orEmpty().lowercase()
        return name.contains("🔞") || name.contains("r18") || name.contains("18禁") ||
            name.contains("成人") || name.contains("po18") ||
            group.contains("🔞") || group.contains("r18") || group.contains("18禁")
    }

    /** 给 UI 用的词典实例（避免重复读 assets）。 */
    internal fun lexiconForUi(): StoreLexicon = uiLexicon

    /** 一本书是否成人向（书名/简介命中成人词）。 */
    internal fun isAdultBook(book: SearchBook): Boolean =
        uiLexicon.isAdult(null, book.name, book.intro, book.kind)

    /** 清掉失效标记（用户点「重试」时用）。 */
    fun forget(sourceUrl: String) {
        knownBroken.remove(sourceUrl)
    }
}
