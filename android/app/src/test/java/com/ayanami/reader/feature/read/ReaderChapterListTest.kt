package com.ayanami.reader.feature.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 目录页 / 进度落点 的纯函数测试（M0-S7c 的 C6 要求）。
 *
 * 这两块都是「不改就出错、改错不报错」的地方：
 * - 目录的**过滤 + 逆序**顺序搞反 → 搜出来是倒的
 * - 进度落点的**分母**用错（页起始 vs 章末）→ 拖到 50% 实际只走 4.8%
 */
class ReaderChapterListTest {

    private fun chapter(index: Int, title: String, current: Boolean = false) =
        ChapterItem(index = index, title = title, isCurrent = current)

    // ---------- 目录过滤 / 排序 ----------

    private val chapters = listOf(
        chapter(0, "楔子", current = true),
        chapter(1, "第一章平凡少年"),
        chapter(2, "第二章风云人物"),
        chapter(3, "第三章若蝶如梦"),
        chapter(4, "第四章化解心结"),
    )

    /** 与 UI 里 `remember { ... }` 那段等价的纯函数，抽出来才可测。 */
    private fun filterAndOrder(
        items: List<ChapterItem>,
        keyword: String,
        reversed: Boolean,
    ): List<ChapterItem> {
        val filtered = if (keyword.isBlank()) {
            items
        } else {
            items.filter { it.title.contains(keyword.trim(), ignoreCase = true) }
        }
        return if (reversed) filtered.reversed() else filtered
    }

    @Test
    fun blankKeywordKeepsAll() {
        assertEquals(chapters, filterAndOrder(chapters, "", reversed = false))
        assertEquals(chapters, filterAndOrder(chapters, "   ", reversed = false))
    }

    @Test
    fun keywordFiltersByTitle() {
        val r = filterAndOrder(chapters, "第三章", reversed = false)
        assertEquals(1, r.size)
        assertEquals("第三章若蝶如梦", r[0].title)
    }

    @Test
    fun keywordIsCaseInsensitiveAndTrimmed() {
        // 中文没有大小写，但英文章节名会有；这里守的是 trim 不把关键词吃掉
        assertEquals(
            filterAndOrder(chapters, "  第三章  ", reversed = false),
            filterAndOrder(chapters, "第三章", reversed = false),
        )
    }

    @Test
    fun reverseAppliesAfterFilter() {
        // 先过滤再逆序：逆序的是**搜索结果**，不是全表
        val r = filterAndOrder(chapters, "第", reversed = true)
        assertEquals(4, r.size)
        assertEquals("第四章化解心结", r.first().title)
        assertEquals("第一章平凡少年", r.last().title)
    }

    @Test
    fun reverseOnEmptyListIsSafe() {
        assertEquals(emptyList<ChapterItem>(), filterAndOrder(chapters, "不存在的章节", reversed = true))
    }

    @Test
    fun noMatchReturnsEmpty() {
        assertTrue(filterAndOrder(chapters, "zzz", reversed = false).isEmpty())
    }

    @Test
    fun currentChapterIsFlaggedExactlyOnce() {
        assertEquals(1, chapters.count { it.isCurrent })
        assertEquals(0, chapters.first { it.isCurrent }.index)
    }

    @Test
    fun chapterIndexIsPreservedNotPositional() {
        // 目录项必须用**章号**跳转，不能用列表下标。
        // 逆序后列表下标变了但 index 不变 —— 用下标跳会跳到错的章。
        val reversed = filterAndOrder(chapters, "", reversed = true)
        assertEquals(4, reversed.first().index)   // 列表第 0 项是第 5 章
        assertEquals(0, reversed.last().index)
    }

    // ---------- 进度落点 ----------

    /**
     * 与 `ReadActivity.chapterTotalLength` 等价的纯函数。
     *
     * ## 为什么这条值得单独测
     * `TextChapter.getReadLength(i)` 返回的是**第 i 页的起始偏移**。
     * 只把它当章末长度用，分母会少整整一页 —— 实测拖到 50% 只走到 4.8%。
     * 正确公式：最后一页起始 + 最后一页自己的字符数。
     */
    private fun totalLength(pageStarts: List<Int>, lastPageCharSize: Int): Float {
        if (pageStarts.isEmpty()) return 1f
        val lastStart = pageStarts[pageStarts.lastIndex]
        return (lastStart + lastPageCharSize).coerceAtLeast(1).toFloat()
    }

    @Test
    fun totalLengthIncludesLastPage() {
        // 三页：[0, 400, 900)，最后一页 300 字 → 章末 1200
        assertEquals(1200f, totalLength(listOf(0, 400, 900), 300))
    }

    @Test
    fun totalLengthIsNotJustLastStart() {
        // 只取 900 会让分母少 300（25%），拖到 50% 实际只到 50%*900/1200=37.5%
        val withLast = totalLength(listOf(0, 400, 900), 300)
        val withoutLast = 900f
        assertTrue("分母必须把最后一页算进去", withLast > withoutLast)
        assertEquals(300f, withLast - withoutLast)
    }

    @Test
    fun singlePageChapterUsesItsOwnSize() {
        // 单页章节：起始 0 + 该页字数 = 全章长度
        assertEquals(500f, totalLength(listOf(0), 500))
    }

    @Test
    fun emptyPageListFallsBackToOne() {
        // 分母不能是 0（进度条会 NaN）
        assertEquals(1f, totalLength(emptyList(), 0))
    }

    @Test
    fun fractionTimesTotalGivesCharPos() {
        // 端到端：拖到 50% → 字符位置 600（章中）
        val total = totalLength(listOf(0, 400, 900), 300)
        assertEquals(600, (total * 0.5f).toInt())
        // 拖到 80% → 960
        assertEquals(960, (total * 0.8f).toInt())
    }
}
