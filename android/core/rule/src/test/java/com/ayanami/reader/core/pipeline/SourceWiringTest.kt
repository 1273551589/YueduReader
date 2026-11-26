package com.ayanami.reader.core.pipeline

import com.ayanami.reader.core.model.BookChapter
import com.ayanami.reader.core.model.BookSource
import com.ayanami.reader.core.model.ContentRule
import com.ayanami.reader.core.model.SearchRule
import com.ayanami.reader.core.net.FetchResult
import com.ayanami.reader.core.net.HttpFetcher
import com.ayanami.reader.core.net.WebViewFetcher
import com.ayanami.reader.core.rule.AnalyzeRule
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger

/**
 * v0.8.2：v0.8.1 里「只解析不生效」的四个书源字段，逐个证明它们改变了实际行为。
 */
class SourceWiringTest {

    private var server: HttpServer? = null
    private val hits = AtomicInteger(0)

    private fun serve(handler: (path: String, cookie: String?) -> Triple<Int, String, Map<String, String>>): String {
        val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        s.createContext("/") { ex ->
            hits.incrementAndGet()
            val (code, body, headers) = handler(ex.requestURI.toString(), ex.requestHeaders.getFirst("Cookie"))
            headers.forEach { (k, v) -> ex.responseHeaders.add(k, v) }
            ex.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
            ex.close()
        }
        s.start()
        server = s
        return "http://127.0.0.1:${s.address.port}"
    }

    @After
    fun tearDown() {
        server?.stop(0)
        WebViewFetcher.install(null)
        HttpFetcher.SourceCookieJar.clear()
    }

    @Test
    fun `jsLib 中定义的函数可被规则脚本直接调用`() {
        val src = BookSource(bookSourceUrl = "http://x.test", bookSourceName = "t",
            jsLib = "function dec(s){ return s.split('').reverse().join('') }")
        val session = SourceSession(src)
        val rt = session.newJsRuntime(HttpJsBridge(session, { null }, { AnalyzeRule() }))
        assertEquals("cba", rt.eval("dec('abc')"))

        // 没有 jsLib 的源：同一脚本应报 ReferenceError（证明上面的结果来自 jsLib）
        val bare = SourceSession(BookSource(bookSourceUrl = "http://x.test", bookSourceName = "t"))
        val rt2 = bare.newJsRuntime(HttpJsBridge(bare, { null }, { AnalyzeRule() }))
        assertEquals(null, rt2.eval("dec('abc')"))
    }

    @Test
    fun `UrlOption webView 为 true 时请求交给 WebViewFetcher 而不是 OkHttp`() = runBlocking {
        val base = serve { _, _ -> Triple(200, "<ul></ul>", emptyMap()) }
        val seen = mutableListOf<Pair<String, String?>>()
        WebViewFetcher.install(object : WebViewFetcher {
            override suspend fun fetch(url: String, javaScript: String?, timeoutMs: Long): String {
                seen += url to javaScript
                return """<ul><li class="b"><a href="/book/1">渲染后才有的书</a></li></ul>"""
            }
        })
        val src = BookSource(
            bookSourceUrl = base, bookSourceName = "wv",
            searchUrl = "$base/s?k={{key}},{\"webView\":true,\"webJs\":\"document.body.innerHTML\"}",
            ruleSearch = SearchRule(bookList = "li.b", name = "a@text", bookUrl = "a@href")
        )
        val books = SourceSession(src).search("x")
        assertEquals(1, seen.size)
        assertEquals("document.body.innerHTML", seen[0].second)
        assertEquals(0, hits.get())
        assertEquals("渲染后才有的书", books.single().name)
    }

    @Test
    fun `@js 形态的 replaceRegex 在正文阶段真正执行`() = runBlocking {
        val base = serve { _, _ ->
            Triple(200, """<div id="txt"><p>正文第一段</p><p>本站广告请收藏</p><p>正文第二段</p></div>""", emptyMap())
        }
        val src = BookSource(
            bookSourceUrl = base, bookSourceName = "js-replace",
            ruleContent = ContentRule(
                content = "div#txt@html",
                replaceRegex = "@js:result.replace(/本站广告[^\\n]*\\n?/g, '')"
            )
        )
        val text = SourceSession(src).content(BookChapter(title = "c", url = "$base/c/1"))!!.text
        assertFalse(text, text.contains("广告"))
        assertTrue(text.contains("正文第一段") && text.contains("正文第二段"))
    }

    @Test
    fun `enabledCookieJar 只对声明了它的书源记住并回带 Set-Cookie`() = runBlocking {
        val base = serve { path, cookie ->
            when (path) {
                "/login" -> Triple(200, "ok", mapOf("Set-Cookie" to "sid=abc; Path=/"))
                else -> Triple(200, "cookie=${cookie.orEmpty()}", emptyMap())
            }
        }
        // 未启用：不记 cookie
        HttpFetcher.fetch("$base/login")
        val plain = HttpFetcher.fetch("$base/check") as FetchResult.Ok
        assertEquals("cookie=", plain.body)

        // 启用：第二次请求自动带上
        HttpFetcher.fetch("$base/login", useCookieJar = true)
        val jarred = HttpFetcher.fetch("$base/check", useCookieJar = true) as FetchResult.Ok
        assertEquals("cookie=sid=abc", jarred.body)

        // 脚本的 cookie.getCookie 也能读到
        val on = SourceSession(BookSource(bookSourceUrl = base, bookSourceName = "c", enabledCookieJar = true))
        assertEquals("sid=abc", on.cookieFor("$base/any"))
        val off = SourceSession(BookSource(bookSourceUrl = base, bookSourceName = "c"))
        assertEquals("", off.cookieFor("$base/any"))
    }
}
