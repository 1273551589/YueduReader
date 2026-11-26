package com.ayanami.reader.core.rule

import com.ayanami.reader.core.model.BookSource
import com.ayanami.reader.core.model.SearchRule
import com.ayanami.reader.core.model.TocRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `%%` 交织、`+`/`-` 排序修饰符、`init` 预处理。
 *
 * 这三项在 v0.8.0 都是「字段读了但没实现」，属于静默失效 ——
 * 书源不报错，只是一直返回空。
 */
class ListInterleaveTest {

    // ============ %% 交叉运算 ============

    /** `%%` 必须被拆出来 —— 旧代码里 `op !== "%%"` 把它排除了。 */
    @Test
    fun `百分号双写不会被当成普通字符`() {
        val split = RuleAnalyzer.splitRule("class.title@text%%class.author@text")
        assertEquals(2, split.rules.size)
        assertEquals("%%", split.mode)
    }

    /**
     * 交织语义：两列并排的页面上 `A%%B` 得到 `a1,b1,a2,b2`，
     * 而 `A&&B` 得到 `a1,a2,b1,b2`。
     */
    @Test
    fun `百分号双写按下标交错合并两列结果`() {
        val html = """
            <div class="row">
              <span class="t">书名一</span><span class="a">作者一</span>
            </div>
            <div class="row">
              <span class="t">书名二</span><span class="a">作者二</span>
            </div>
        """.trimIndent()

        val rule = AnalyzeRule().setContent(html)

        // && 是拼接
        assertEquals(
            "书名一\n书名二\n作者一\n作者二",
            rule.getString("class.t@text&&class.a@text")
        )

        // %% 是交错
        val interleaved = rule.getStringList("class.t@text%%class.a@text")
        assertEquals(listOf("书名一", "作者一", "书名二", "作者二"), interleaved)
    }

    @Test
    fun `百分号双写长度不等时短的先耗尽`() {
        val html = """
            <div><span class="t">A</span><span class="t">B</span><span class="t">C</span></div>
            <div><span class="a">1</span></div>
        """.trimIndent()
        val list = AnalyzeRule().setContent(html).getStringList("class.t@text%%class.a@text")
        // A,1 然后 B、C 没有配对项 —— 交错时短的先耗尽，长的一侧不补空
        assertEquals(listOf("A", "1", "B", "C"), list)
    }

    @Test
    fun `&& 仍然正常拼接`() {
        val html = """<div><span class="t">A</span></div><div><span class="a">B</span></div>"""
        assertEquals("A\nB", AnalyzeRule().setContent(html).getString("class.t@text&&class.a@text"))
    }

    @Test
    fun `或或仍然取第一个非空`() {
        val html = """<div><span class="x"></span><span class="y">Y</span></div>"""
        assertEquals("Y", AnalyzeRule().setContent(html).getString("class.x@text||class.y@text"))
    }

    // ============ +/- 排序修饰符 ============

    @Test
    fun `减号表示倒序`() {
        val src = BookSource(
            bookSourceUrl = "https://a.com",
            bookSourceName = "A",
            ruleToc = TocRule(chapterList = "-class.ch")
        )
        assertEquals(-1, SourceSessionProbe(src).orderOf("-class.ch"))
    }

    @Test
    fun `加号表示正序`() {
        val src = BookSource(bookSourceUrl = "https://a.com", bookSourceName = "A")
        assertEquals(1, SourceSessionProbe(src).orderOf("+class.ch"))
    }

    @Test
    fun `无修饰符为默认`() {
        val src = BookSource(bookSourceUrl = "https://a.com", bookSourceName = "A")
        assertEquals(0, SourceSessionProbe(src).orderOf("class.ch"))
    }

    /** 修饰符必须从选择器里剥掉，否则 `-class.ch` 是非法 CSS。 */
    @Test
    fun `修饰符不会污染选择器`() {
        val html = """<div class="ch"><a>第一章</a></div>"""
        // 剥掉 `-` 之后 `class.ch` 才能正常选中
        val list = AnalyzeRule().setContent(html).getElements("class.ch")
        assertEquals(1, list.size)
        // 直接喂 `-class.ch` 应该选不中任何东西（这就是不剥的后果）
        assertTrue(AnalyzeRule().setContent(html).getElements("-class.ch").isEmpty())
    }

    // ============ init 预处理 ============

    /**
     * `init` 里 `@put` 出来的变量，后续字段的 `{{var}}` 必须能读到。
     * 旧实现完全不执行 init，所有依赖它的源字段全是空串。
     */
    @Test
    fun `init 写入的变量能被后续规则插值引用`() {
        val html = """<html><body><div id="real">真正的正文</div></body></html>"""
        val rule = AnalyzeRule().setContent(html)
        // 模拟 init：把选择器存进变量表
        rule.getString("@put{sel: id.real}")
        assertEquals("真正的正文", rule.getString("{{sel}}@text"))
    }

    @Test
    fun `未定义变量插成空串而不是字面量`() {
        val html = """<div class="x">X</div>"""
        // 未定义变量 → 插成空串，于是规则退化成 `class.x@text` 之外的空选择器。
        // 关键是**不能把 `{{undefinedVar}}` 当字面量去选**（那必然选不中），
        // 也不能抛异常 —— 与 Legado 的 `{{}}` 语义一致。
        val out = AnalyzeRule().setContent(html).getString("class.x@text{{undefinedVar}}")
        assertEquals("X", out)
    }

    // ============ 辅助 ============

    /** 只为了访问 `internal` 的 [com.ayanami.reader.core.pipeline.SourceSession.listOrderOf]。 */
    private class SourceSessionProbe(src: BookSource) {
        private val session = com.ayanami.reader.core.pipeline.SourceSession(src)
        fun orderOf(rule: String) = session.listOrderOf(rule)
    }
}
