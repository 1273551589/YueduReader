package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 筛选块折叠行为测试（R-STR-7）。
 *
 * ## 这组测试守的是什么
 * 折叠逻辑靠**滚动增量方向**判断，一旦方向搞反，
 * 用户往下滚书却把筛选栏展开了 —— 体验上的明显 bug。
 *
 * 另外必须验证**阈值**：不设阈值的实现会因为手抖反复切换，
 * 视觉上像抽搐。
 */
class FilterCollapseStateTest {

    // ---------- 方向 ----------

    @Test
    fun scrollDownCollapses() {
        val s = FilterCollapseState()
        assertFalse(s.collapsed)
        // ⚠️ Compose 语义：available.y < 0 = 手指上推 = 内容向上滚 = 往下看
        // 这是真机日志确认过的（最初按 >0 判断，折叠永远不触发）
        s.onScroll(-50f)
        assertTrue("向下滚应该收起", s.collapsed)
    }

    @Test
    fun scrollUpExpands() {
        val s = FilterCollapseState()
        s.onScroll(-50f)
        assertTrue(s.collapsed)
        s.onScroll(50f)
        assertFalse("向上滚应该展开", s.collapsed)
    }

    @Test
    fun alreadyCollapsedDoesNotToggleOnMoreDownScroll() {
        val s = FilterCollapseState()
        s.onScroll(-50f)              // 往下看 → 收起
        assertTrue(s.collapsed)
        // 继续往下滚，仍保持收起（不该反复切换）
        s.onScroll(-100f)
        s.onScroll(-100f)
        assertTrue(s.collapsed)
    }

    @Test
    fun alreadyExpandedDoesNotToggleOnMoreUpScroll() {
        val s = FilterCollapseState()
        s.onScroll(100f)              // 往上滚 → 已展开，保持
        assertFalse(s.collapsed)
        s.onScroll(100f)
        assertFalse(s.collapsed)
    }

    // ---------- 阈值 ----------

    @Test
    fun smallScrollDoesNotToggle() {
        val s = FilterCollapseState()
        // 单次 10px 不够阈值（40px）
        s.onScroll(-10f)
        assertFalse("10px 不该触发收起", s.collapsed)
    }

    @Test
    fun accumulatedSmallScrollsDoToggle() {
        val s = FilterCollapseState()
        // 累计 45px > 40px 阈值
        s.onScroll(-15f)
        s.onScroll(-15f)
        s.onScroll(-15f)
        assertTrue("累计超过阈值应收起", s.collapsed)
    }

    @Test
    fun directionChangeResetsAccumulation() {
        val s = FilterCollapseState()
        s.onScroll(-30f)    // 差 10px 到阈值
        s.onScroll(30f)     // 反向，清零
        s.onScroll(-30f)    // 重新累计，仍差 10px
        assertFalse("反向应该清零累计", s.collapsed)
    }

    // ---------- 手动切换 ----------

    @Test
    fun toggleFlipsState() {
        val s = FilterCollapseState()
        s.toggle()
        assertTrue(s.collapsed)
        s.toggle()
        assertFalse(s.collapsed)
    }

    @Test
    fun toggleResetsAccumulation() {
        val s = FilterCollapseState()
        s.onScroll(-35f)    // 接近阈值
        s.toggle()          // 手动收起
        assertTrue(s.collapsed)
        // 此时再滚 10px 不该因为「累计 45」而做任何事
        s.onScroll(-10f)
        assertTrue(s.collapsed)
    }

    // ---------- 交互时自动展开 ----------

    @Test
    fun interactionExpandsCollapsedBar() {
        val s = FilterCollapseState()
        s.onScroll(-50f)
        assertTrue(s.collapsed)
        s.expandForInteraction()
        assertFalse("用户改筛选时应自动展开", s.collapsed)
    }

    @Test
    fun interactionOnExpandedBarIsNoop() {
        val s = FilterCollapseState()
        assertFalse(s.collapsed)
        s.expandForInteraction()
        assertFalse(s.collapsed)
    }

    // ---------- 摘要文案 ----------

    @Test
    fun summaryShowsDefaults() {
        assertEquals(
            "全部分类 · 全部分级 · 全部源 · 默认",
            summaryOf(StoreFilterState()),
        )
    }

    @Test
    fun summaryShowsActiveFilters() {
        val f = StoreFilterState(
            mainCategory = "fantasy",
            adultMode = StoreFilterState.AdultMode.Safe,
            sort = StoreFilterState.StoreSort.RecentlyUpdated,
        )
        assertEquals("玄幻 · 全年龄 · 全部源 · 最近更新", summaryOf(f))
    }

    @Test
    fun summaryShowsAdultMode() {
        val f = StoreFilterState(adultMode = StoreFilterState.AdultMode.Adult)
        assertEquals("全部分类 · 成人 · 全部源 · 默认", summaryOf(f))
    }

    @Test
    fun summaryShowsSingleSource() {
        val f = StoreFilterState(sourceUrl = "https://x.com")
        assertEquals("全部分类 · 全部分级 · 单个源 · 默认", summaryOf(f))
    }

    @Test
    fun summaryCoversAllCategories() {
        // 10 个主分类都要有中文标签，不能出现 id 原文
        StoreLexicon.MAIN_ORDER.filter { it != "other" }.forEach { id ->
            val label = labelOfMainCategory(id)
            assertTrue("分类 $id 应有中文标签，实际=$label", label != id && label.isNotBlank())
        }
    }
}
