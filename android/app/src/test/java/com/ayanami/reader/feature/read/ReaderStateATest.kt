package com.ayanami.reader.feature.read

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 阅读器状态 A 的纯函数测试（M0-S7a 的 C7 要求）。
 *
 * 覆盖两块**有业务判断**的逻辑：
 * 1. [ReaderProgress] —— `durChapterPos`（章内字符偏移）↔ 页序号
 * 2. [ReaderImmersivePolicy] —— 沉浸态下系统栏怎么处理
 *
 * ## 为什么进度换算值得单独测
 * `books.durChapterPos` **不是页号**，是章内字符偏移。
 * 第一次看这个字段很容易当成页号，写错后表现为「重进阅读器回到章节开头」，
 * 而且只在多页章节才暴露（单页章节恰好第 0 页，看起来「对」）。
 */
class ReaderStateATest {

    // ---------- ReaderProgress：字符偏移 ↔ 页序号 ----------

    @Test
    fun firstPageStartsAtZero() {
        val starts = listOf(0, 300, 650, 1000)
        assertEquals(0, ReaderProgress.pageIndexForPos(starts, 0))
    }

    @Test
    fun posInsidePageMapsToThatPage() {
        // 页起始偏移 [0, 300, 650, 1000]
        // pos=325 落在第 1 页（300 ≤ 325 < 650）—— 真实设备上第 2 页的偏移就是 325
        val starts = listOf(0, 300, 650, 1000)
        assertEquals(1, ReaderProgress.pageIndexForPos(starts, 325))
        assertEquals(1, ReaderProgress.pageIndexForPos(starts, 300))
        assertEquals(2, ReaderProgress.pageIndexForPos(starts, 650))
        assertEquals(2, ReaderProgress.pageIndexForPos(starts, 999))
    }

    @Test
    fun posBeyondLastPageClampsToLast() {
        // 章节被编辑后 pos 可能超出 —— 不能崩，落到最后一页
        val starts = listOf(0, 300, 650)
        assertEquals(2, ReaderProgress.pageIndexForPos(starts, 99_999))
    }

    @Test
    fun emptyPageListIsSafe() {
        assertEquals(0, ReaderProgress.pageIndexForPos(emptyList(), 100))
        assertEquals(0, ReaderProgress.posForPageIndex(emptyList(), 3))
    }

    @Test
    fun pageIndexToPosRoundTrips() {
        val starts = listOf(0, 300, 650, 1000)
        // 页号 → 字符偏移 应取该页的起始偏移
        assertEquals(0, ReaderProgress.posForPageIndex(starts, 0))
        assertEquals(300, ReaderProgress.posForPageIndex(starts, 1))
        assertEquals(650, ReaderProgress.posForPageIndex(starts, 2))
        // 往返
        for (i in starts.indices) {
            val pos = ReaderProgress.posForPageIndex(starts, i)
            assertEquals(i, ReaderProgress.pageIndexForPos(starts, pos))
        }
    }

    @Test
    fun unsortedPageStartsFallsBackToFirstPage() {
        // 这个用例**专门**为 `if (found < 0) 0 else found` 那条守卫写的。
        // 审核实测「把它改成 `found` 测试仍绿」—— 因为当时的用例都是
        // 有序表 + 负偏移，被前置守卫拦住了，走不到二分返回 -1 的路径。
        //
        // 未排序的页表在二分下会找不到任何一页（found 保持 -1），
        // 此时必须归 0，否则调用方 `pages[-1]` 越界。
        val unsorted = listOf(500, 100, 900)
        val idx = ReaderProgress.pageIndexForPos(unsorted, 50)   // 50 比所有元素都小
        assertEquals(0, idx)
        assertTrue("页号不能是负数", idx >= 0)
    }

    @Test
    fun negativePosIsSafe() {
        val starts = listOf(0, 300, 650)
        assertEquals(0, ReaderProgress.pageIndexForPos(starts, -1))
    }

    // ---------- ReaderImmersivePolicy：系统栏 ----------

    private fun input(
        hideStatusBar: Boolean = false,
        hideNavigationBar: Boolean = false,
        isInMultiWindow: Boolean = false,
        chromeVisible: Boolean = false,
        darkStatusIconsOnPage: Boolean = true,
    ) = ReaderImmersivePolicy.Input(
        hideStatusBar = hideStatusBar,
        hideNavigationBar = hideNavigationBar,
        isInMultiWindow = isInMultiWindow,
        chromeVisible = chromeVisible,
        darkStatusIconsOnPage = darkStatusIconsOnPage,
    )

    @Test
    fun defaultsKeepSystemBars() {
        // hideStatusBar 默认 false（readConfig.json 没有这个键）
        // → 页内页眉隐藏，时间和电量由系统状态栏承担，所以不能把它藏掉
        val d = ReaderImmersivePolicy.decide(input())
        assertFalse("默认配置下不该藏状态栏", d.hideSystemStatusBar)
        assertFalse("默认配置下不该藏导航栏", d.hideSystemNavigationBar)
    }

    @Test
    fun readingAlwaysDrawsBehindSystemBars() {
        // 沉浸阅读要求正文铺到系统栏下面（引擎 fullScreen() 的语义）
        assertTrue(ReaderImmersivePolicy.decide(input()).drawBehindSystemBars)
        assertTrue(ReaderImmersivePolicy.decide(input(chromeVisible = true)).drawBehindSystemBars)
    }

    @Test
    fun hiddenBarsOnlyWhenUserAskedAndNoChrome() {
        val on = ReaderImmersivePolicy.decide(input(hideStatusBar = true, hideNavigationBar = true))
        assertTrue(on.hideSystemStatusBar)
        assertTrue(on.hideSystemNavigationBar)

        // 菜单打开时（chromeVisible）不能藏系统栏，否则菜单会被系统栏压住
        val withChrome = ReaderImmersivePolicy.decide(
            input(hideStatusBar = true, hideNavigationBar = true, chromeVisible = true),
        )
        assertFalse(withChrome.hideSystemStatusBar)
        assertFalse(withChrome.hideSystemNavigationBar)
    }

    @Test
    fun darkIconsFollowPageBackground() {
        assertTrue(ReaderImmersivePolicy.decide(input(darkStatusIconsOnPage = true)).darkStatusIcons)
        assertFalse(ReaderImmersivePolicy.decide(input(darkStatusIconsOnPage = false)).darkStatusIcons)
    }

    // ---------- ReaderInfoSlots：页眉页脚槽位 ----------

    @Test
    fun assetDefaultsMatchReadConfigJson() {
        // 与 assets/defaultData/readConfig.json 第一项（微信读书主题）逐值对齐：
        // tipHeaderLeft=1(章节名) tipHeaderRight=2(时间)
        // tipFooterLeft=7(书名) tipFooterRight=6(页码/总页+进度)
        assertEquals(
            listOf(
                io.legado.app.help.config.ReadTipConfig.chapterTitle,
                io.legado.app.help.config.ReadTipConfig.none,
                io.legado.app.help.config.ReadTipConfig.time,
                io.legado.app.help.config.ReadTipConfig.bookName,
                io.legado.app.help.config.ReadTipConfig.none,
                io.legado.app.help.config.ReadTipConfig.pageAndTotal,
            ),
            ReaderInfoSlots.assetDefaults,
        )
    }

    @Test
    fun sixSlotsAreNamed() {
        assertEquals(6, ReaderInfoSlots.slotNames.size)
        assertEquals("页眉左", ReaderInfoSlots.slotNames.first())
        assertEquals("页脚右", ReaderInfoSlots.slotNames.last())
    }

    @Test
    fun templateOfDelegatesToEngine() {
        // 不自己维护映射表（引擎改了这里会跟着变，不会静默失配）
        val t = ReaderInfoSlots.templateOf(io.legado.app.help.config.ReadTipConfig.bookName)
        assertTrue("书名模板应是 {书名}", t.contains("书名"))
    }
}
