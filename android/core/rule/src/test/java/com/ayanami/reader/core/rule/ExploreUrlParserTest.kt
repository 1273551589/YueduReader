package com.ayanami.reader.core.rule

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `exploreUrl` 全形态解析测试 —— 对齐 Legado `BookSourceExtensions.exploreKinds()`。
 *
 * 「书城发现页一片空白」的一个成因就是只实现了纯文本一种写法，
 * JSON 数组和 `@js` 动态生成的源全部拿不到分类。
 */
class ExploreUrlParserTest {

    // ---------- 纯文本 ----------

    @Test
    fun `解析 名称双冒号地址 的多行写法`() {
        val raw = """
            玄幻::https://a.com/xhuan.html
            都市::https://a.com/dushi.html
        """.trimIndent()

        val r = ExploreUrlParser.parse(raw)
        assertTrue(r is ExploreUrlParser.Result.Ok)
        val kinds = (r as ExploreUrlParser.Result.Ok).kinds
        assertEquals(2, kinds.size)
        assertEquals("玄幻", kinds[0].title)
        assertEquals("https://a.com/xhuan.html", kinds[0].url)
        assertEquals("都市", kinds[1].title)
    }

    @Test
    fun `解析 双与号 分隔的写法`() {
        val raw = "玄幻::https://a.com/1&&都市::https://a.com/2"
        val kinds = (ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok).kinds
        assertEquals(2, kinds.size)
        assertEquals("都市", kinds[1].title)
    }

    @Test
    fun `双与号与换行混用不会切出空项`() {
        val raw = "玄幻::https://a.com/1&&\n都市::https://a.com/2\n\n校园::https://a.com/3"
        val kinds = (ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok).kinds
        assertEquals(3, kinds.size)
        assertTrue("不应出现空 title", kinds.all { it.title.isNotBlank() })
    }

    @Test
    fun `裸地址归到全部`() {
        val kinds = (ExploreUrlParser.parse("https://a.com/all") as ExploreUrlParser.Result.Ok).kinds
        assertEquals(1, kinds.size)
        assertEquals("全部", kinds[0].title)
    }

    @Test
    fun `地址里的双冒号只切第一处`() {
        // IPv6 字面量：只切第一个 `::`，否则地址会被拦腰截断
        val kinds = (ExploreUrlParser.parse("分类::https://[::1]/list") as ExploreUrlParser.Result.Ok).kinds
        assertEquals(1, kinds.size)
        assertEquals("https://[::1]/list", kinds[0].url)
    }

    @Test
    fun `纯分组标题被保留但不出现在扁平列表里`() {
        val raw = "男生::\n玄幻::https://a.com/1"
        val ok = ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok
        // 树形结构里保留分组
        assertEquals(2, ok.kinds.size)
        assertEquals(null, ok.kinds[0].url)
        // 扁平列表只保留可抓取的
        val flat = ExploreUrlParser.flatPairs(ok)
        assertEquals(1, flat.size)
        assertEquals("玄幻", flat[0].first)
    }

    // ---------- JSON 数组 ----------

    @Test
    fun `解析 JSON 数组 title 与 url`() {
        val raw = """[{"title":"玄幻","url":"/list/1"},{"title":"都市","url":"/list/2"}]"""
        val kinds = (ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok).kinds
        assertEquals(2, kinds.size)
        assertEquals("玄幻", kinds[0].title)
        assertEquals("/list/1", kinds[0].url)
    }

    @Test
    fun `JSON 数组兼容 name 字段`() {
        // 早期书源用 name 而不是 title
        val raw = """[{"name":"校园","url":"/list/3"}]"""
        val kinds = (ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok).kinds
        assertEquals(1, kinds.size)
        assertEquals("校园", kinds[0].title)
    }

    @Test
    fun `JSON 数组里的分组项 url 为 null`() {
        val raw = """[{"title":"男生","url":""},{"title":"玄幻","url":"/1"}]"""
        val kinds = (ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok).kinds
        assertEquals(2, kinds.size)
        assertEquals(null, kinds[0].url)
        assertEquals("/1", kinds[1].url)
    }

    // ---------- @js / <js> ----------

    @Test
    fun `执行 js 脚本返回的纯文本`() {
        var executed: String? = null
        val r = ExploreUrlParser.parse("@js: 'ignored'") { script ->
            executed = script
            "玄幻::https://a.com/1"
        }
        assertTrue(executed!!.contains("ignored"))
        val kinds = (r as ExploreUrlParser.Result.Ok).kinds
        assertEquals(1, kinds.size)
        assertEquals("玄幻", kinds[0].title)
    }

    @Test
    fun `执行 js 脚本返回的 JSON`() {
        val r = ExploreUrlParser.parse("@js: build()") {
            """[{"title":"科幻","url":"/sf"}]"""
        }
        val kinds = (r as ExploreUrlParser.Result.Ok).kinds
        assertEquals("科幻", kinds[0].title)
    }

    @Test
    fun `js 标签形态被识别`() {
        val r = ExploreUrlParser.parse("<js>return build()</js>") { "都市::/ds" }
        val kinds = (r as ExploreUrlParser.Result.Ok).kinds
        assertEquals("都市", kinds[0].title)
    }

    @Test
    fun `js 标签未闭合报错而不是静默返回空`() {
        val r = ExploreUrlParser.parse("<js>broken") { "" }
        assertTrue("未闭合必须显式报错", r is ExploreUrlParser.Result.Failed)
    }

    @Test
    fun `没有 js 运行时遇到脚本必须报错`() {
        val r = ExploreUrlParser.parse("@js: build()", null)
        assertTrue(r is ExploreUrlParser.Result.Failed)
        val msg = (r as ExploreUrlParser.Result.Failed).reason
        assertTrue("错误信息要说明原因: $msg", msg.contains("JS"))
    }

    @Test
    fun `脚本返回空要报错`() {
        val r = ExploreUrlParser.parse("@js: nothing()") { "" }
        assertTrue(r is ExploreUrlParser.Result.Failed)
    }

    // ---------- 边界 ----------

    @Test
    fun `空串返回空列表而不是报错`() {
        val r = ExploreUrlParser.parse(null)
        assertTrue(r is ExploreUrlParser.Result.Ok)
        assertEquals(0, (r as ExploreUrlParser.Result.Ok).kinds.size)
    }

    @Test
    fun `坏 JSON 报错`() {
        val r = ExploreUrlParser.parse("[{broken")
        assertTrue(r is ExploreUrlParser.Result.Failed)
    }

    @Test
    fun `认不出的行被跳过不污染列表`() {
        val raw = "玄幻::https://a.com/1\n???这不是规则???\n都市::https://a.com/2"
        val kinds = (ExploreUrlParser.parse(raw) as ExploreUrlParser.Result.Ok).kinds
        assertEquals(2, kinds.size)
    }
}
