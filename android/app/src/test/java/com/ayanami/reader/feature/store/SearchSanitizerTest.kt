package com.ayanami.reader.feature.store

import io.legado.app.data.entities.SearchBook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 搜索结果清洗测试。
 *
 * ## 这组测试守的是什么
 * 实测发现源会把 **HTTP 错误页当成书名**返回：
 * - `🔞 肉书屋` → `You do not have permission to view this directory...`
 * - `🚬 烟锁重楼` → `1`
 *
 * 这些如果直接进 UI，用户看到的是英文错误信息当书名 ——
 * 比「搜不到」更糟，因为看起来像软件坏了。
 */
class SearchSanitizerTest {

    private fun book(name: String, author: String = "某作者") =
        SearchBook(name = name, author = author, bookUrl = "https://x.com/1", origin = "https://x.com")

    // ---------- 应该被过滤的（实测抓到的脏数据） ----------

    @Test
    fun filtersIisPermissionErrorPage() {
        // 真实抓到的：🔞 肉书屋 把 IIS 403 页当书名
        val dirty = book(
            "You do not have permission to view this directory or page using the credentials that you supplied.",
        )
        assertFalse(SearchSanitizer.looksLikeRealBook(dirty))
    }

    @Test
    fun filtersSingleDigitName() {
        // 真实抓到的：🚬 烟锁重楼 书名是「1」
        assertFalse(SearchSanitizer.looksLikeRealBook(book("1")))
    }

    @Test
    fun filtersCommonHttpErrors() {
        listOf(
            "403 Forbidden",
            "404 Not Found",
            "Access Denied",
            "Server Error",
            "502 Bad Gateway",
            "Service Unavailable",
            "Unauthorized",
        ).forEach { n ->
            assertFalse("「$n」应被过滤", SearchSanitizer.looksLikeRealBook(book(n)))
        }
    }

    @Test
    fun filtersChineseErrorPages() {
        listOf("域名已过期", "网站维护中", "无法访问此页面").forEach { n ->
            assertFalse("「$n」应被过滤", SearchSanitizer.looksLikeRealBook(book(n)))
        }
    }

    @Test
    fun filtersEmptyAndTooLong() {
        assertFalse(SearchSanitizer.looksLikeRealBook(book("")))
        assertFalse(SearchSanitizer.looksLikeRealBook(book("   ")))
        // 超过 80 字的一定不是书名
        assertFalse(SearchSanitizer.looksLikeRealBook(book("书".repeat(81))))
    }

    @Test
    fun filtersPureSymbols() {
        listOf("---", "...", "???", "///").forEach { n ->
            assertFalse("「$n」应被过滤", SearchSanitizer.looksLikeRealBook(book(n)))
        }
    }

    // ---------- 应该保留的（真实书名） ----------

    @Test
    fun keepsRealChineseTitles() {
        listOf(
            "【现代都市】太阳之路",
            "《魂行都市之凡心破浪》",
            "唯安（都市 1V4）",
            "畸恋",
            "都市神瞳",
            "临時起意（校园）",
        ).forEach { n ->
            assertTrue("「$n」应保留", SearchSanitizer.looksLikeRealBook(book(n)))
        }
    }

    @Test
    fun keepsTwoCharChineseTitle() {
        // 最短的真实中文书名（如「畸恋」）
        assertTrue(SearchSanitizer.looksLikeRealBook(book("畸恋")))
    }

    @Test
    fun keepsEnglishTitleWithLetters() {
        // 英文原著是合法的
        assertTrue(SearchSanitizer.looksLikeRealBook(book("The Great Gatsby")))
        assertTrue(SearchSanitizer.looksLikeRealBook(book("1984")))
    }

    @Test
    fun filtersNumberOnlyEvenIfShort() {
        // 「1984」是书名（有 4 位数字，长度 4）
        // 但「1」不是 —— 长度 1 的数字应当过滤
        assertFalse(SearchSanitizer.looksLikeRealBook(book("1")))
        assertFalse(SearchSanitizer.looksLikeRealBook(book("12")))
    }

    // ---------- 批量过滤 ----------

    @Test
    fun filtersBatchKeepingOnlyValid() {
        val mixed = listOf(
            book("都市神瞳"),
            book("1"),
            book("403 Forbidden"),
            book("畸恋"),
            book("You do not have permission to view"),
        )
        val clean = SearchSanitizer.filter(mixed)
        assertEquals(2, clean.size)
        assertEquals(listOf("都市神瞳", "畸恋"), clean.map { it.name })
    }
}
