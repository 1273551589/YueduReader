package com.ayanami.reader.core.pipeline

import com.ayanami.reader.core.model.BookSource
import com.ayanami.reader.core.model.ExploreRule
import com.ayanami.reader.core.model.SearchRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书源字段兼容 + 发现规则回落。
 *
 * 这两块共同解释了「34 个书源读不到」：
 * - `enabled` / `bookSourceEnabled` 双写法（导入后启用状态错乱）
 * - `ruleExplore.bookList` 为空时该复用 `ruleSearch`（Legado BookList.kt 的行为）
 */
class SourceFallbackTest {

    // ============ 字段兼容：enabled vs bookSourceEnabled ============

    @Test
    fun `只写 enabled false 的源被识别成禁用`() {
        val json = """
        [{
          "bookSourceUrl": "https://old.example.com",
          "bookSourceName": "老写法书源",
          "enabled": false,
          "searchUrl": "/s?q={{key}}",
          "ruleSearch": {"bookList": "class.item"}
        }]
        """.trimIndent()

        val r = SourceImporter.parse(json)
        assertEquals("应导入 1 条", 1, r.sources.size)
        assertFalse(
            "`enabled: false` 必须让源变成禁用状态，" +
                "否则用户关掉的源会在导入后自动启用",
            r.sources[0].bookSourceEnabled
        )
    }

    @Test
    fun `只写 bookSourceEnabled false 也禁用`() {
        val json = """
        [{
          "bookSourceUrl": "https://new.example.com",
          "bookSourceName": "新写法书源",
          "bookSourceEnabled": false,
          "ruleSearch": {"bookList": "class.item"}
        }]
        """.trimIndent()
        val r = SourceImporter.parse(json)
        assertFalse(r.sources[0].bookSourceEnabled)
    }

    @Test
    fun `两个键冲突时 false 优先`() {
        // 真实场景：包里 `enabled: false` + `bookSourceEnabled: true` 并存。
        // 用户的意思是「关掉」，不能被另一个键的 true 覆盖。
        val json = """
        [{
          "bookSourceUrl": "https://conflict.example.com",
          "bookSourceName": "冲突书源",
          "enabled": false,
          "bookSourceEnabled": true,
          "ruleSearch": {"bookList": "class.item"}
        }]
        """.trimIndent()
        val r = SourceImporter.parse(json)
        assertFalse("显式 false 应胜过 true", r.sources[0].bookSourceEnabled)
    }

    @Test
    fun `缺省时默认启用`() {
        val json = """
        [{
          "bookSourceUrl": "https://default.example.com",
          "bookSourceName": "默认书源",
          "ruleSearch": {"bookList": "class.item"}
        }]
        """.trimIndent()
        val r = SourceImporter.parse(json)
        assertTrue("没写启用状态应默认启用", r.sources[0].bookSourceEnabled)
    }

    @Test
    fun `字符串形式的布尔值也能识别`() {
        val json = """
        [{
          "bookSourceUrl": "https://strbool.example.com",
          "bookSourceName": "字符串布尔",
          "enabled": "false",
          "ruleSearch": {"bookList": "class.item"}
        }]
        """.trimIndent()
        val r = SourceImporter.parse(json)
        assertFalse("\"false\" 字符串应被识别成 false", r.sources[0].bookSourceEnabled)
    }

    @Test
    fun `导出时同时写出两种布尔键`() {
        // 这样导出的包拿到旧版 Legado 也认
        val src = BookSource(
            bookSourceUrl = "https://a.com",
            bookSourceName = "A",
            bookSourceEnabled = false
        )
        val out = SourceImporter.export(listOf(src))
        assertTrue("应含 bookSourceEnabled: $out", out.contains("\"bookSourceEnabled\":false"))
        assertTrue("应含 enabled: $out", out.contains("\"enabled\":false"))
    }

    @Test
    fun `导入保留 enabledExplore 等其余字段`() {
        val json = """
        [{
          "bookSourceUrl": "https://full.example.com",
          "bookSourceName": "全字段",
          "enabled": true,
          "enabledExplore": false,
          "enabledCookieJar": true,
          "concurrentRate": "1000",
          "jsLib": "var a=1;",
          "bookUrlPattern": "/book/\\\\d+",
          "ruleSearch": {"bookList": "class.item"}
        }]
        """.trimIndent()
        val r = SourceImporter.parse(json)
        val s = r.sources[0]
        assertFalse("enabledExplore 应被读到", s.enabledExplore)
        assertEquals("concurrentRate 应保留", "1000", s.concurrentRate)
        assertEquals("jsLib 应保留", "var a=1;", s.jsLib)
        assertEquals("bookUrlPattern 应保留", "/book/\\\\d+", s.bookUrlPattern)
    }

    // ============ 发现规则回落 ============

    @Test
    fun `ruleExplore 缺 bookList 时回落 ruleSearch`() {
        // Legado BookList.kt：
        //   getExploreRule().bookList.isNullOrBlank() -> getSearchRule()
        // 少了这条回落，大批「只写搜索规则」的源发现页全空
        val src = BookSource(
            bookSourceUrl = "https://fallback.example.com",
            bookSourceName = "回落源",
            // 故意只配 exploreUrl，不给 ruleExplore.bookList
            exploreUrl = "玄幻::/list/xhuan",
            ruleExplore = ExploreRule(bookList = null, name = null),
            ruleSearch = SearchRule(
                bookList = "class.book-item",
                name = "tag.h3@text",
                author = "class.author@text",
                bookUrl = "tag.a@href"
            )
        )
        val session = SourceSession(src)

        // 直接验证「用哪套规则」这个决策，不发网络
        val decision = session.debugListRuleForExplore()
        assertNotNull(decision)
        assertEquals("必须回落到 ruleSearch", "class.book-item", decision!!.bookList)
        assertEquals("字段规则也要跟着回落", "tag.h3@text", decision.name)
    }

    @Test
    fun `ruleExplore 有 bookList 时优先用它`() {
        val src = BookSource(
            bookSourceUrl = "https://own.example.com",
            bookSourceName = "自有发现规则",
            exploreUrl = "/explore",
            ruleExplore = ExploreRule(
                bookList = "class.explore-item",
                name = "class.title@text"
            ),
            ruleSearch = SearchRule(bookList = "class.search-item", name = "class.s@text")
        )
        val decision = SourceSession(src).debugListRuleForExplore()
        assertEquals("自有规则优先", "class.explore-item", decision!!.bookList)
        assertEquals("class.title@text", decision.name)
    }

    @Test
    fun `两套规则都缺时返回 null 并记原因`() {
        val src = BookSource(
            bookSourceUrl = "https://none.example.com",
            bookSourceName = "空规则",
            exploreUrl = "/explore",
            ruleExplore = ExploreRule(bookList = "  "),   // 空白也算缺
            ruleSearch = SearchRule(bookList = null)
        )
        val session = SourceSession(src)
        assertEquals(null, session.debugListRuleForExplore())
        assertNotNull("应记录跳过原因", session.lastError)
    }
}
