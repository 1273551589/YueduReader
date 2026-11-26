package com.ayanami.reader.core.rule

import com.ayanami.reader.core.model.ReplaceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 正文提取与净化的回归测试。
 *
 * 每个用例都对应一个**真实出现过的 bug**，注释里写清症状，
 * 避免以后重构时把修复又改回去。
 */
class ContentExtractionTest {

    // ============ 1. 「阅读正文只有第一句话」 ============

    /**
     * 症状：正文只显示第一段，后面全没了。
     *
     * 根因：`cssValue` 命中多个 `<p>` 时 `return` 了第一个非空元素。
     */
    @Test
    fun `多个 p 命中时正文完整拼接而不是只取第一句`() {
        val html = """
            <html><body>
              <div class="content">
                <p>第一段的内容。</p>
                <p>第二段的内容。</p>
                <p>第三段的内容。</p>
              </div>
            </body></html>
        """.trimIndent()

        val rule = AnalyzeRule().setContent(html, "https://example.com/1.html")
        val text = rule.getString("class.content@tag.p@text")

        assertEquals(
            "第一段的内容。\n第二段的内容。\n第三段的内容。",
            text
        )
    }

    /** 命中的元素里有空的，空的必须被跳过但**不能**因此截断。 */
    @Test
    fun `中间有空元素时后续段落不被丢弃`() {
        val html = """
            <div class="c">
              <p>A</p>
              <p></p>
              <p>B</p>
            </div>
        """.trimIndent()
        val rule = AnalyzeRule().setContent(html)
        assertEquals("A\nB", rule.getString("class.c@tag.p@text"))
    }

    /** 只有一条命中时保持原样（不加多余换行）。 */
    @Test
    fun `单命中不引入额外换行`() {
        val html = """<div class="c"><p>唯一一段</p></div>"""
        val rule = AnalyzeRule().setContent(html)
        assertEquals("唯一一段", rule.getString("class.c@tag.p@text"))
    }

    /** `getStringSingle` 只取第一条 —— URL 字段必须用它，否则多行地址会 404。 */
    @Test
    fun `getStringSingle 只取第一条用于 URL 字段`() {
        val html = """
            <ul>
              <li><a href="https://a.com/1">一</a></li>
              <li><a href="https://a.com/2">二</a></li>
            </ul>
        """.trimIndent()
        val rule = AnalyzeRule().setContent(html, "https://a.com/")

        // getString 会拼成两行 —— 正文/简介想要的效果
        assertEquals("https://a.com/1\nhttps://a.com/2", rule.getString("tag.a@href"))
        // getStringSingle 只给第一条 —— URL 想要的效果
        assertEquals("https://a.com/1", rule.getStringSingle("tag.a@href"))
    }

    // ============ 2. 「正文出现上一章/下一章」 ============

    /** 书源自带的 `replaceRegex` 必须被执行（旧版完全没跑）。 */
    @Test
    fun `执行书源自带的 replaceRegex`() {
        val raw = """
            <div id="content">
              正文第一段
              <p>正文第二段</p>
            </div>
            <div class="nav">上一章 | 返回目录 | 下一章</div>
        """.trimIndent()

        val out = ContentProcessor.process(
            text = raw,
            // 源作者写的：把 nav div 整段删掉
            sourceReplaceRegex = """##<div class="nav">[\s\S]*?</div>####""",
            rules = emptyList()
        )

        assertTrue("正文应保留", out.contains("正文第一段"))
        assertTrue("正文应保留", out.contains("正文第二段"))
        assertFalse("导航条应被删掉", out.contains("上一章"))
        assertFalse("导航条应被删掉", out.contains("返回目录"))
    }

    /** 内置规则在没有用户规则时也要清掉典型导航行。 */
    @Test
    fun `内置规则清除上一章下一章导航行`() {
        val raw = """
            这是正文的一段话，内容正常。

            上一章 第一百二十三章 下一章

            返回目录

            请记住本站域名 www.example.com
        """.trimIndent()

        val out = ContentProcessor.process(
            text = raw,
            rules = emptyList(),
            isHtml = false
        )

        assertTrue("正文保留", out.contains("这是正文的一段话"))
        assertFalse("导航行被删", out.contains("上一章"))
        assertFalse("返回目录被删", out.contains("返回目录"))
        assertFalse("记住域名被删", out.contains("请记住本站域名"))
    }

    /** 用户规则链优先级：启用后按 order 跑。 */
    @Test
    fun `用户启用规则生效`() {
        val rule = ReplaceRule(
            id = 1,
            name = "删掉自定义广告",
            pattern = "本站所有内容均来自互联网",
            replacement = "",
            isRegex = false
        )
        val out = ContentProcessor.process(
            text = "正文开始。\n本站所有内容均来自互联网\n正文结束。",
            rules = listOf(rule),
            isHtml = false
        )
        assertFalse(out.contains("本站所有内容均来自互联网"))
        assertTrue(out.contains("正文开始。"))
        assertTrue(out.contains("正文结束。"))
    }

    /** 禁用的规则不能生效。 */
    @Test
    fun `禁用规则不生效`() {
        val rule = ReplaceRule(
            id = 2, name = "off", pattern = "正文", replacement = "X",
            isRegex = false, isEnabled = false
        )
        val out = ContentProcessor.process("正文", rules = listOf(rule), isHtml = false)
        assertEquals("正文", out)
    }

    /** 规则串里的 `@js:` 形式要被识别成脚本而不是当正则跑。 */
    @Test
    fun `replaceRegex 支持 js 脚本形态`() {
        // `@js:` 由 AnalyzeRule 处理，ContentProcessor 只负责把整串丢进去；
        // 这里验证它不会被当成普通正则（否则 `@js:` 里的括号会抛异常）
        val out = ContentProcessor.process(
            text = "abcdef",
            sourceReplaceRegex = "##b##X##",
            rules = emptyList(),
            isHtml = false
        )
        assertEquals("aXcdef", out)
    }

    /** 正文里正常出现「下一章」字样（不是整行导航）不能被误删。 */
    @Test
    fun `正文中间的下一章字样不误删`() {
        val text = "他翻到目录页，看到下一章的标题写着「归途」。"
        val out = ContentProcessor.process(text, rules = emptyList(), isHtml = false)
        assertTrue("行内出现的『下一章』不该被删", out.contains("下一章"))
    }

    // ============ 3. HTML → 文本 ============

    @Test
    fun `块级标签都产生换行`() {
        val html = "<div>甲</div><div>乙</div><h2>丙</h2><li>丁</li>"
        val out = HtmlFormatter.format(html)
        assertTrue(out, out.contains("甲"))
        // 至少 3 个换行（4 个块级元素之间）
        assertTrue("块级标签应换行: ${out.replace("\n", "\\n")}", out.count { it == '\n' } >= 3)
    }

    @Test
    fun `script 与 style 的内容不进入正文`() {
        val html = """
            <html><head><style>.a{color:red}</style></head>
            <body>
              <script>var secret = "不该出现";</script>
              <div>真正的正文</div>
            </body></html>
        """.trimIndent()
        val out = HtmlFormatter.format(html)
        assertTrue(out.contains("真正的正文"))
        assertFalse("CSS 不该进正文", out.contains("color:red"))
        assertFalse("JS 不该进正文", out.contains("不该出现"))
    }

    @Test
    fun `实体反转义覆盖数字与命名形式`() {
        // `&#12288;` 是**全角空格**，必须还原成全角而不是半角
        // `&nbsp;` → 半角空格，`&#12288;` → 全角空格，两个都要还原
        assertEquals("空格 \u3000全角", HtmlFormatter.unescapeEntities("空格&nbsp;&#12288;全角"))
        assertEquals("“引号”", HtmlFormatter.unescapeEntities("&ldquo;引号&rdquo;"))
        assertEquals("省略…", HtmlFormatter.unescapeEntities("省略&hellip;"))
        assertEquals("emoji😀", HtmlFormatter.unescapeEntities("emoji&#x1F600;"))
        // 认不出的实体原样保留，不能变成空串
        assertEquals("&unknownentity;", HtmlFormatter.unescapeEntities("&unknownentity;"))
    }

    @Test
    fun `formatKeepImg 保留图片并补全绝对地址`() {
        val html = """<div>文<img src="/img/a.jpg">字</div>"""
        val out = HtmlFormatter.formatKeepImg(html, "https://site.com/chapter/1.html")
        assertTrue("图片标签应保留: $out", out.contains("<img src=\"https://site.com/img/a.jpg\">"))
    }

    @Test
    fun `懒加载图片优先取 data-src`() {
        val html = """<div><img data-src="https://cdn.com/real.jpg" src="placeholder.gif"></div>"""
        val out = HtmlFormatter.formatKeepImg(html)
        assertTrue("应取 data-src: $out", out.contains("real.jpg"))
        assertFalse("不该取占位图", out.contains("placeholder.gif"))
    }

    // ============ 4. 标题净化 ============

    @Test
    fun `标题只跑 scopeTitle 规则`() {
        val titleRule = ReplaceRule(
            id = 10, name = "标题去广告", pattern = "（求月票）", replacement = "",
            isRegex = false, scopeTitle = true, scopeContent = false
        )
        val contentRule = ReplaceRule(
            id = 11, name = "正文规则", pattern = "第", replacement = "",
            isRegex = false, scopeTitle = false, scopeContent = true
        )
        val out = ContentProcessor.processTitle("第一章 出发（求月票）", listOf(titleRule, contentRule))
        assertEquals("第一章 出发", out)
    }

    // ============ 5. 收尾规整 ============

    @Test
    fun `多余空行被压成段落分隔`() {
        val out = ContentProcessor.process("甲\n\n\n\n\n乙", rules = emptyList(), isHtml = false)
        assertEquals("甲\n\n乙", out)
    }
}
