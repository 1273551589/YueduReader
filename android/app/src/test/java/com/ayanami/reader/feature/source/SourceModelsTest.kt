package com.ayanami.reader.feature.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书源管理页的纯函数测试（M0-S6b 的 C8 要求）。
 *
 * 覆盖：
 * 1. [SourceGroupParser] —— 分组串拆分（**必须与引擎 `AppPattern.splitGroupRegex` 逐字一致**）
 * 2. [SourceStatusText] —— 状态徽章。**没有校验数据时必须显示「未校验」，不许猜**
 * 3. [SourceSelection] —— 多选状态机
 */
class SourceModelsTest {

    private fun item(
        url: String = "https://a.com",
        name: String = "源A",
        groupRaw: String? = null,
        enabled: Boolean = true,
        checkStatus: String = "NEEDS_CHECK",
        checkDetail: String = "",
        respondTimeMs: Long = 180_000,
    ) = SourceItem(
        bookSourceUrl = url,
        name = name,
        groupRaw = groupRaw,
        enabled = enabled,
        enabledExplore = true,
        respondTimeMs = respondTimeMs,
        checkStatus = checkStatus,
        checkDetail = checkDetail,
        checkedAt = 0,
        hasExploreUrl = true,
        hasJs = false,
    )

    // ---------- 分组拆分：四种分隔符 ----------

    @Test
    fun groupSplitHandlesAllFourSeparators() {
        // 引擎 AppPattern.splitGroupRegex = [,;，；]  —— 半角+全角各两种
        assertEquals(listOf("A", "B"), SourceGroupParser.parse("A,B"))
        assertEquals(listOf("A", "B"), SourceGroupParser.parse("A;B"))
        assertEquals(listOf("A", "B"), SourceGroupParser.parse("A，B"))
        assertEquals(listOf("A", "B"), SourceGroupParser.parse("A；B"))
        // 混用
        assertEquals(listOf("A", "B", "C", "D"), SourceGroupParser.parse("A,B；C;D"))
    }

    @Test
    fun groupSplitTrimsAndDropsBlank() {
        assertEquals(listOf("A", "B"), SourceGroupParser.parse(" A , B "))
        assertEquals(listOf("A"), SourceGroupParser.parse("A,,"))
        assertEquals(emptyList<String>(), SourceGroupParser.parse(null))
        assertEquals(emptyList<String>(), SourceGroupParser.parse(""))
        assertEquals(emptyList<String>(), SourceGroupParser.parse("   "))
    }

    @Test
    fun groupSplitKeepsChineseGroupNames() {
        // 设备上真实值
        assertEquals(listOf("🔞中文R18"), SourceGroupParser.parse("🔞中文R18"))
        assertEquals(listOf("🔞中文R18", "轻小说"), SourceGroupParser.parse("🔞中文R18；轻小说"))
    }

    // ---------- 状态徽章：不猜 ----------

    @Test
    fun needsCheckShowsUnchecked() {
        assertEquals(SourceStatus.UNCHECKED, SourceStatusText.of("NEEDS_CHECK"))
        assertEquals("未校验", SourceStatus.UNCHECKED.label)
    }

    @Test
    fun unknownStatusFallsBackToUnchecked() {
        // 引擎将来新增状态值 → 不能崩，也不能假装「正常」
        assertEquals(SourceStatus.UNCHECKED, SourceStatusText.of("SOME_NEW_STATUS"))
        assertEquals(SourceStatus.UNCHECKED, SourceStatusText.of(null))
        assertEquals(SourceStatus.UNCHECKED, SourceStatusText.of(""))
    }

    @Test
    fun passedAndFailedMapCorrectly() {
        assertEquals(SourceStatus.PASSED, SourceStatusText.of("PASSED"))
        assertEquals(SourceStatus.FAILED, SourceStatusText.of("FAILED"))
        assertEquals(SourceStatus.UNCHECKABLE, SourceStatusText.of("UNCHECKABLE"))
    }

    @Test
    fun uncheckedNeverShowsDetail() {
        // 没校验过就没有失败原因可显示 —— 编造一个「正常」或「失败」都是撒谎
        assertNull(SourceStatusText.detail(item(checkStatus = "NEEDS_CHECK")))
    }

    @Test
    fun failedShowsDetailNamingField() {
        val failed = item(checkStatus = "FAILED", checkDetail = "ruleToc.chapterList 为空")
        assertEquals("ruleToc.chapterList 为空", SourceStatusText.detail(failed))
    }

    @Test
    fun passedButNeverCheckedStillHidesRespondTime() {
        // 状态被写成 PASSED，但 checkedAt = 0（从未真正测过）→ 仍然不显示耗时，
        // 否则就是「编造一个测出来的 3 分」。
        val fake = item(checkStatus = "PASSED", respondTimeMs = 180_000)
            .copy(checkedAt = 0L)
        assertNull(SourceStatusText.detail(fake))
        // 真测过才显示
        val real = fake.copy(checkedAt = 1_795_000_000_000L)
        assertEquals("3 分", SourceStatusText.detail(real))
    }

    @Test
    fun respondTimeHiddenWhenNeverChecked() {
        // 12 条源的 respondTime 停在默认 180000（从没测过）。
        // 照直显示「3 分」等于编造「测过但很慢」。
        assertNull(SourceStatusText.formatRespondTime(180_000, checked = false))
        assertEquals("3 分", SourceStatusText.formatRespondTime(180_000, checked = true))
    }

    // ---------- 多选状态机 ----------

    @Test
    fun selectionTogglesAndReportsSize() {
        val s = SourceSelection()
        assertFalse(s.isActive)
        assertTrue(s.toggle("a"))
        assertTrue(s.isSelected("a"))
        assertEquals(1, s.size)
        assertFalse(s.toggle("a"))
        assertFalse(s.isSelected("a"))
        assertEquals(0, s.size)
    }

    @Test
    fun toggleAllSelectsWhenPartial() {
        // 部分选中时点「全选」→ 补齐剩余；全部选中时再点 → 清空
        val s = SourceSelection()
        s.toggle("a")
        s.toggleAll(listOf("a", "b", "c"))
        assertEquals(setOf("a", "b", "c"), s.urls.toSet())
        // 再点一次（已全选）→ 清空
        s.toggleAll(listOf("a", "b", "c"))
        assertFalse(s.isActive)
    }

    @Test
    fun toggleAllSelectsWhenNone() {
        val s = SourceSelection()
        s.toggleAll(listOf("a", "b", "c"))
        assertEquals(setOf("a", "b", "c"), s.urls.toSet())
    }

    @Test
    fun retainVisibleDropsHidden() {
        // 切筛选后，之前选中但已不可见的源必须被丢弃，
        // 否则「删掉看不见的源」这种事会静默发生
        val s = SourceSelection()
        s.toggle("a"); s.toggle("b"); s.toggle("c")
        s.retainVisible(listOf("a", "c"))
        assertEquals(setOf("a", "c"), s.urls.toSet())
    }

    @Test
    fun clearEmptiesEverything() {
        val s = SourceSelection()
        s.toggle("a"); s.toggle("b")
        s.clear()
        assertFalse(s.isActive)
    }

    // ---------- 筛选 ----------

    @Test
    fun filterAllReturnsEverything() {
        val items = listOf(item(url = "a"), item(url = "b", enabled = false))
        assertEquals(2, SourceFilters.apply(items, SourceFilter.All).size)
    }

    @Test
    fun filterEnabledOnly() {
        val items = listOf(item(url = "a", enabled = true), item(url = "b", enabled = false))
        assertEquals(listOf("a"), SourceFilters.apply(items, SourceFilter.EnabledOnly(true)).map { it.bookSourceUrl })
        assertEquals(listOf("b"), SourceFilters.apply(items, SourceFilter.EnabledOnly(false)).map { it.bookSourceUrl })
    }

    @Test
    fun filterByGroup() {
        val items = listOf(
            item(url = "a", groupRaw = "🔞中文R18"),
            item(url = "b", groupRaw = "轻小说"),
            item(url = "c", groupRaw = "🔞中文R18；轻小说"),
        )
        val r18 = SourceFilters.apply(items, SourceFilter.Group("🔞中文R18"))
        assertEquals(setOf("a", "c"), r18.map { it.bookSourceUrl }.toSet())
    }

    @Test
    fun queryMatchesNameUrlAndGroup() {
        val items = listOf(
            item(url = "https://po18gw.com", name = "po18gw", groupRaw = "🔞中文R18"),
            item(url = "https://book.sfacg.com", name = "SF轻小说", groupRaw = "轻小说"),
        )
        assertEquals(listOf("po18gw"), SourceFilters.query(items, "po18", SourceFilter.All).map { it.name })
        assertEquals(listOf("SF轻小说"), SourceFilters.query(items, "sfacg", SourceFilter.All).map { it.name })
        // 分组名也能搜到 —— 只有 SF 那条的 groupRaw 含「轻小说」
        assertEquals(listOf("SF轻小说"), SourceFilters.query(items, "轻小说", SourceFilter.All).map { it.name })
        // 空关键词 = 不过滤
        assertEquals(2, SourceFilters.query(items, "  ", SourceFilter.All).size)
    }
}
