package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 筛选与排序测试（R-STR-3 / R-STR-6）。
 *
 * ## 这组测试守的是什么
 * 1. **R-CLS-4**：R18 关闭时成人书**根本不出现**（不是筛选掉，是源头不给）
 * 2. **R-STR-6**：「missing word counts always last」—— 未知值永远排最后，
 *    而不是被当成 0 排最前
 * 3. **R-STR-3**：成人选项在 R18 关闭时必须消失
 */
class StoreFilteringTest {

    private fun book(
        name: String,
        category: String = "fantasy",
        adult: Boolean = false,
        source: String = "srcA",
        updated: String? = null,
        words: String? = null,
    ) = FilterableBook(
        name = name,
        author = "作者",
        mainCategory = category,
        isAdult = adult,
        sourceUrl = source,
        updatedText = updated,
        wordCountText = words,
        bookUrl = "https://x.com/$name",
    )

    // ---------- R-CLS-4：R18 关闭时成人书不出现 ----------

    @Test
    fun r18OffRemovesAdultBooksEntirely() {
        val books = listOf(
            book("正常书"),
            book("成人书", adult = true),
        )
        val out = StoreFiltering.apply(books, StoreFilterState(), r18Enabled = false)
        assertEquals(1, out.size)
        assertEquals("正常书", out[0].name)
    }

    @Test
    fun r18OnKeepsBoth() {
        val books = listOf(book("正常书"), book("成人书", adult = true))
        val out = StoreFiltering.apply(books, StoreFilterState(), r18Enabled = true)
        assertEquals(2, out.size)
    }

    // ---------- 分类筛选 ----------

    @Test
    fun filtersByMainCategory() {
        val books = listOf(
            book("玄幻书", "fantasy"),
            book("都市书", "urban-romance"),
            book("仙侠书", "wuxia-xianxia"),
        )
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(mainCategory = "urban-romance"),
            r18Enabled = true,
        )
        assertEquals(1, out.size)
        assertEquals("都市书", out[0].name)
    }

    @Test
    fun nullCategoryMeansAll() {
        val books = listOf(book("a", "fantasy"), book("b", "other"))
        assertEquals(2, StoreFiltering.apply(books, StoreFilterState(), true).size)
    }

    // ---------- 分级筛选 ----------

    @Test
    fun safeModeExcludesAdult() {
        val books = listOf(book("正常"), book("成人", adult = true))
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(adultMode = StoreFilterState.AdultMode.Safe),
            r18Enabled = true,
        )
        assertEquals(1, out.size)
        assertEquals("正常", out[0].name)
    }

    @Test
    fun adultModeKeepsOnlyAdult() {
        val books = listOf(book("正常"), book("成人", adult = true))
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(adultMode = StoreFilterState.AdultMode.Adult),
            r18Enabled = true,
        )
        assertEquals(1, out.size)
        assertEquals("成人", out[0].name)
    }

    @Test
    fun adultModeDegradesToAllWhenR18Off() {
        // R-STR-3：R18 关时「成人」这个筛选项不该生效
        val state = StoreFilterState(adultMode = StoreFilterState.AdultMode.Adult)
        val effective = state.effective(r18Enabled = false)
        assertEquals(StoreFilterState.AdultMode.All, effective.adultMode)
    }

    @Test
    fun adultModePreservedWhenR18On() {
        val state = StoreFilterState(adultMode = StoreFilterState.AdultMode.Adult)
        assertEquals(StoreFilterState.AdultMode.Adult, state.effective(r18Enabled = true).adultMode)
    }

    // ---------- 源筛选 ----------

    @Test
    fun filtersBySource() {
        val books = listOf(book("a", source = "srcA"), book("b", source = "srcB"))
        val out = StoreFiltering.apply(books, StoreFilterState(sourceUrl = "srcB"), true)
        assertEquals(1, out.size)
        assertEquals("b", out[0].name)
    }

    // ---------- 排序：最近更新 ----------

    @Test
    fun sortsByRecentlyUpdated() {
        val books = listOf(
            book("旧", updated = "2026-11-01"),
            book("新", updated = "2026-11-28"),
            book("中", updated = "2026-11-15"),
        )
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(sort = StoreFilterState.StoreSort.RecentlyUpdated),
            true,
        )
        assertEquals(listOf("新", "中", "旧"), out.map { it.name })
    }

    @Test
    fun unknownTimeAlwaysLast() {
        val books = listOf(
            book("未知", updated = null),
            book("旧", updated = "2026-11-01"),
            book("新", updated = "2026-11-28"),
        )
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(sort = StoreFilterState.StoreSort.RecentlyUpdated),
            true,
        )
        assertEquals("新", out[0].name)
        assertEquals("旧", out[1].name)
        assertEquals("未知", out[2].name)   // ★ 关键：未知排最后，不是最前
    }

    // ---------- 排序：字数 ----------

    @Test
    fun sortsByWordCountDesc() {
        val books = listOf(
            book("短", words = "10万字"),
            book("长", words = "200万字"),
            book("中", words = "50万字"),
        )
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(sort = StoreFilterState.StoreSort.WordCountDesc),
            true,
        )
        assertEquals(listOf("长", "中", "短"), out.map { it.name })
    }

    @Test
    fun sortsByWordCountAsc() {
        val books = listOf(
            book("短", words = "10万字"),
            book("长", words = "200万字"),
        )
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(sort = StoreFilterState.StoreSort.WordCountAsc),
            true,
        )
        assertEquals(listOf("短", "长"), out.map { it.name })
    }

    @Test
    fun missingWordCountAlwaysLastInBothDirections() {
        val books = listOf(
            book("未知", words = null),
            book("有字数", words = "50万字"),
        )
        // 降序
        val desc = StoreFiltering.apply(
            books,
            StoreFilterState(sort = StoreFilterState.StoreSort.WordCountDesc),
            true,
        )
        assertEquals("有字数", desc[0].name)
        assertEquals("未知", desc[1].name)

        // 升序 —— 未知**仍然**排最后（不能因为升序就跑最前）
        val asc = StoreFiltering.apply(
            books,
            StoreFilterState(sort = StoreFilterState.StoreSort.WordCountAsc),
            true,
        )
        assertEquals("有字数", asc[0].name)
        assertEquals("未知", asc[1].name)
    }

    // ---------- 「全都没有该字段」的提示（R-STR-6） ----------

    @Test
    fun detectsWholeSetMissingTime() {
        val books = listOf(book("a"), book("b"))
        assertTrue(StoreFiltering.allMissing(books, "time"))
    }

    @Test
    fun detectsPartialTimeNotAllMissing() {
        val books = listOf(book("a", updated = "2026-11-01"), book("b"))
        assertFalse(StoreFiltering.allMissing(books, "time"))
    }

    @Test
    fun detectsAllMissingWordCount() {
        assertTrue(StoreFiltering.allMissing(listOf(book("a")), "wordCount"))
        assertFalse(StoreFiltering.allMissing(listOf(book("a", words = "10万")), "wordCount"))
    }

    @Test
    fun emptySetIsNotAllMissing() {
        // 空集不该触发「提示」，否则空列表也会显示「本批数据都没有字数」
        assertFalse(StoreFiltering.allMissing(emptyList(), "wordCount"))
    }

    // ---------- 组合 ----------

    @Test
    fun filterAndSortCombine() {
        val books = listOf(
            book("玄幻新", "fantasy", updated = "2026-11-28"),
            book("玄幻旧", "fantasy", updated = "2026-11-01"),
            book("都市新", "urban-romance", updated = "2026-11-29"),
        )
        val out = StoreFiltering.apply(
            books,
            StoreFilterState(
                mainCategory = "fantasy",
                sort = StoreFilterState.StoreSort.RecentlyUpdated,
            ),
            r18Enabled = true,
        )
        assertEquals(listOf("玄幻新", "玄幻旧"), out.map { it.name })
    }
}
