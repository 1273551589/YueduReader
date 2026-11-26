package com.ayanami.reader.core.pipeline

import com.ayanami.reader.core.model.BookChapter
import com.ayanami.reader.core.net.FetchResult
import com.ayanami.reader.core.net.HttpFetcher
import com.ayanami.reader.core.rule.AndroidBase64Compat
import com.ayanami.reader.core.rule.AnalyzeRule
import com.ayanami.reader.core.rule.JsBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.jsoup.nodes.Element
import java.net.URLEncoder

/**
 * 把真实的抓取 / 解析能力接到 JS 宿主上。
 *
 * 注意：`@js` 里的 `java.ajax` 是**同步阻塞**调用，而 Rhino 跑在独立线程池里，
 * 所以这里用 `runBlocking` 是安全的（那个线程不是主线程，也不在协程调度器上）。
 */
class HttpJsBridge(
    private val session: SourceSession,
    private val currentContent: () -> Any?,
    private val analyzerProvider: () -> AnalyzeRule?
) : JsBridge {

    var logSink: ((String) -> Unit)? = null

    /** `java.setContent` 写入的内容。非 null 时优先于宿主给的内容。 */
    private var overriddenContent: String? = null

    override fun ajax(url: String, headers: Map<String, String>?): String? {
        val res = runBlocking { HttpFetcher.fetch(url, headers = mergedHeaders(headers)) }
        return when (res) {
            is FetchResult.Ok -> res.body
            is FetchResult.Err -> {
                logSink?.invoke("ajax 失败 ${res.error.humanMessage}: $url")
                null
            }
        }
    }

    override fun request(
        url: String,
        method: String,
        body: String?,
        headers: Map<String, String>?
    ): String? {
        if (method.equals("GET", ignoreCase = true) && body.isNullOrEmpty()) {
            return ajax(url, headers)
        }
        val res = runBlocking {
            HttpFetcher.fetch(
                url = url,
                method = method.uppercase(),
                body = body,
                headers = mergedHeaders(headers)
            )
        }
        return when (res) {
            is FetchResult.Ok -> res.body
            is FetchResult.Err -> {
                logSink?.invoke("${method.uppercase()} 失败 ${res.error.humanMessage}: $url")
                null
            }
        }
    }

    /**
     * `java.ajaxAll(urls)` 并发抓取。
     *
     * 用真实的并发：书源常用它一次拉多个目录页，串行会很慢。
     * 结果**按输入顺序**返回（`awaitAll` 保证），失败的位给空串 ——
     * 脚本里一般按下标取值，顺序错了整个规则就崩了。
     */
    override fun ajaxAll(urls: List<String>): List<String> {
        if (urls.isEmpty()) return emptyList()
        return runBlocking(Dispatchers.IO) {
            urls.map { url ->
                async {
                    when (val r = HttpFetcher.fetch(url, headers = mergedHeaders(null))) {
                        is FetchResult.Ok -> r.body
                        is FetchResult.Err -> {
                            logSink?.invoke("ajaxAll 失败 ${r.error.humanMessage}: $url")
                            ""
                        }
                    }
                }
            }.awaitAll()
        }
    }

    override fun log(msg: String) {
        logSink?.invoke(msg)
    }

    override fun base64Encode(data: String, flags: Int): String =
        AndroidBase64Compat.encodeString(data, flags)

    override fun base64Decode(data: String, flags: Int): String =
        AndroidBase64Compat.decodeToString(data, flags)

    override fun encodeUri(s: String, enc: String): String =
        runCatching { URLEncoder.encode(s, enc) }.getOrDefault(s)

    override fun currentContent(): Any? = overriddenContent ?: currentContent()

    override fun setContent(html: String, baseUrl: String) {
        overriddenContent = html
    }

    override fun getElements(rule: String): List<Element> {
        // setContent 之后，解析必须落在新内容上 —— 否则 `java.setContent` 白调
        val content = overriddenContent
        if (content != null) {
            return AnalyzeRule().apply { setContent(content, "") }.getElements(rule)
        }
        val a = analyzerProvider() ?: return emptyList()
        return a.getElements(rule)
    }

    override fun getStringList(rule: String): List<String> {
        val content = overriddenContent
        if (content != null) {
            return AnalyzeRule().apply { setContent(content, "") }.getStringList(rule) ?: emptyList()
        }
        val a = analyzerProvider() ?: return emptyList()
        return a.getStringList(rule) ?: emptyList()
    }

    override fun putVar(key: String, value: String) {
        session.putSharedVar(key, value)
    }

    override fun getVar(key: String): String? = session.getSharedVar(key)

    // ---------------- Cookie / 缓存 ----------------

    /**
     * `java.webView` —— 用 Android WebView 渲染后取回 HTML。
     *
     * Rhino 里这是同步调用，但 WebView 必须异步等，所以在 IO 线程 `runBlocking`
     * （Rhino 本身就跑在独立线程池，不会卡主线程）。
     */
    override fun webView(html: String?, url: String, js: String?): String? =
        runBlocking(Dispatchers.IO) {
            when (val r = com.ayanami.reader.core.net.WebViewFetcher.fetch(url, js)) {
                is FetchResult.Ok -> r.body
                is FetchResult.Err -> {
                    logSink?.invoke("webView 失败 ${r.error.humanMessage}: $url")
                    null
                }
            }
        }

    override fun getCookie(url: String): String = session.cookieFor(url)

    override fun setCookie(url: String, cookie: String) = session.setCookieFor(url, cookie)

    override fun cachePut(key: String, value: String) {
        session.cachePut(key, value)
    }

    override fun cacheGet(key: String): String? = session.cacheGet(key)

    /**
     * `source` / `book` / `chapter` 三个上下文对象。
     *
     * 书源脚本里大量出现 `source.getKey()`、`book.name`、`chapter.title`，
     * 不提供它们会直接 `ReferenceError`。缺哪个返回 null（JS 侧就不注入）。
     */
    override fun contextObject(name: String): Map<String, String>? = when (name) {
        "source" -> mapOf(
            "bookSourceUrl" to session.source.bookSourceUrl,
            "bookSourceName" to session.source.bookSourceName,
            "bookSourceGroup" to (session.source.bookSourceGroup ?: ""),
            "bookSourceType" to session.source.bookSourceType.toString(),
            "bookSourceComment" to (session.source.bookSourceComment ?: ""),
            // Legado 的 getKey/getTag 语义
            "key" to session.source.bookSourceUrl,
            "tag" to session.source.bookSourceName,
            "getKey" to session.source.bookSourceUrl,
            "getTag" to session.source.bookSourceName
        )
        "book" -> session.currentBook?.let { b ->
            mapOf(
                "name" to b.name,
                "author" to b.author,
                "bookUrl" to b.bookUrl,
                "origin" to b.origin,
                "originName" to b.originName,
                "tocUrl" to b.tocUrl,
                "intro" to (b.intro ?: ""),
                "kind" to (b.kind ?: ""),
                "lastChapter" to (b.lastChapter ?: "")
            )
        }
        "chapter" -> session.currentChapter?.let { c: BookChapter ->
            mapOf(
                "title" to c.title,
                "url" to c.url,
                "index" to c.index.toString(),
                "baseUrl" to session.source.bookSourceUrl
            )
        }
        else -> null
    }

    /** 书源自带 header 必须叠加上去，否则 java.ajax 的请求会被站点判定为爬虫。 */
    private fun mergedHeaders(extra: Map<String, String>?): Map<String, String>? =
        session.mergedHeadersFor(extra)
}
