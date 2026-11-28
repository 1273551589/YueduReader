package com.ayanami.reader.feature.read

import io.legado.app.help.config.ReadTipConfig
import io.legado.app.help.config.ReaderInfoTemplate

/**
 * 状态 A（沉浸态）里**唯一有判断逻辑**的三块，抽成纯函数。
 *
 * ## 为什么抽出来
 * 这三块都是「差一/差一个分支就静默错」的地方：
 * - 沉浸策略写错的后果是**状态栏还在**（截图能看出来，但 review 代码看不出来）
 * - 进度换算写错的后果是**重进书回到章节开头**（R-RDR-7，用户能忍一次，忍不了第二次）
 * - 书签区间写错的后果是**多出一条重复书签**（DB 里看不出来，UI 上才看得出来）
 *
 * 抽成纯函数后，gradle 单测能直接跑，不需要模拟器、不需要 Robolectric。
 */

/**
 * 沉浸策略 —— 对应引擎 `BaseReadBookActivity.upSystemUiVisibility()` 的判定。
 *
 * 引擎原逻辑（`BaseReadBookActivity.kt`）：
 * ```
 * if (toolBarHide && hideNavigationBar) hide(navigationBars) else show(...)
 * if (toolBarHide && hideStatusBar)     hide(statusBars)     else show(...)
 * ```
 * `toolBarHide` = 「当前没有菜单/对话框」= 我们这里 `chromeVisible == false`。
 *
 * ## 和规格的一处差异（已登记 DEV）
 * 规格 3.4 ⑧ 说状态 A「只有正文 + 页眉页脚小字，无任何 UI 装饰」。
 * 引擎的默认偏好 `hideStatusBar=false` 会**保留系统状态栏**，并同时把
 * 页内页眉藏掉（`PageView.upTipStyle`：`headerMode=0` 时 `llHeader.isGone = !hideStatusBar`）
 * —— 也就是「时间和电量由系统状态栏显示，不在页内重复画一遍」。
 * 这是引擎行为，本步不改它；把 `hideStatusBar` 打开就是完全沉浸（页内页眉接管时间/电量）。
 */
internal object ReaderImmersivePolicy {

    data class Input(
        /** `ReadBookConfig.hideStatusBar`（用户偏好） */
        val hideStatusBar: Boolean,
        /** `ReadBookConfig.hideNavigationBar`（用户偏好） */
        val hideNavigationBar: Boolean,
        /** 分屏 / 自由窗口 */
        val isInMultiWindow: Boolean,
        /** 状态 B/C 的菜单是否呼出；S7a 恒 false（菜单在 S7b） */
        val chromeVisible: Boolean,
        /** `ReadBookConfig.durConfig.curStatusIconDark()` —— 页内是深色字则状态栏图标也要深色 */
        val darkStatusIconsOnPage: Boolean,
    )

    data class Decision(
        val hideSystemStatusBar: Boolean,
        val hideSystemNavigationBar: Boolean,
        /** 正文是否铺到系统栏下面（沉浸阅读要求 true） */
        val drawBehindSystemBars: Boolean,
        val darkStatusIcons: Boolean,
    )

    fun decide(input: Input): Decision {
        val immersive = !input.chromeVisible
        return Decision(
            hideSystemStatusBar = immersive && input.hideStatusBar,
            hideSystemNavigationBar = immersive && input.hideNavigationBar,
            // 正文铺满：引擎在 fullScreen() 里清掉 decorFitsSystemWindows 的效果，
            // 页内自己用 vw_status_bar / vw_navigation_bar 补 inset。
            drawBehindSystemBars = true,
            darkStatusIcons = input.darkStatusIconsOnPage,
        )
    }
}

/**
 * 阅读进度换算 —— `durChapterPos` ↔ 页序号。
 *
 * ## 语义（照抄引擎，别按「页号」理解）
 * `books.durChapterPos` 存的是**章内字符偏移**，不是页号。
 * 证据（引擎原文）：
 * - `ReadBook.setPageIndex()` → `durChapterPos = curTextChapter?.getReadLength(index)`
 * - `TextChapter.getReadLength(pageIndex)` → `pages[min(pageIndex, lastIndex)].chapterPosition`
 * - `ReadBook.durPageIndex` → `curTextChapter?.getPageIndexByCharIndex(durChapterPos)`
 * - `TextChapter.getPageIndexByCharIndex(charIndex)` → 二分查找「起始偏移 ≤ charIndex 的最后一页」
 *
 * 这两个方向必须是**互逆**的，否则「退出再进」会漂页。
 *
 * ## 为什么自己不重算而是镜像
 * 测的是我自己 `ReadActivity` 恢复进度时用的那份换算（见 `ReadActivity.restoreTarget`），
 * 它必须和引擎的页模型一致 —— 直接调引擎内部函数需要 Android 环境，
 * 所以这里用同样的二分语义写一份可在 JVM 上跑的等价实现，并用单测钉住边界。
 */
internal object ReaderProgress {

    /**
     * 字符偏移 → 页序号。
     *
     * 与 `TextChapter.getPageIndexByCharIndex` 等价的「最后一页 start ≤ pos」语义：
     * - 空页表 → -1（引擎也返回 -1，表示「还没排版到」）
     * - pos 小于首页起点 → -1（**注意**：引擎返回 `abs(bIndex+1)-1`，首页起点 > pos 时同样是负数）
     *
     * @param pageStarts 每页的章内起始偏移，升序（`TextPage.chapterPosition`）
     */
    fun pageIndexForPos(pageStarts: List<Int>, charPos: Int): Int {
        // 页号**不能返回 -1**：调用方会拿它去 `pages[index]`，负数直接越界。
        if (pageStarts.isEmpty()) return 0
        var low = 0
        var high = pageStarts.lastIndex
        var found = -1
        while (low <= high) {
            val mid = (low + high).ushr(1)
            if (pageStarts[mid] <= charPos) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        // `found < 0` 有两种来源，都要归 0（首页）：
        // 1. `charPos` 小于所有页起始（位置在首页之前）
        // 2. `pageStarts` **不是升序**（调用方传了未排序的页表）—— 二分失效，找不到任何页
        // 所以这个守卫**不是死代码**：审核实测「改坏它测试仍绿」是因为
        // 当时的测试只喂了有序表 + 负偏移，走不到这条路径。
        // `ReaderStateATest.unsortedPageStartsFallsBackToFirstPage` 现在覆盖它。
        return if (found < 0) 0 else found
    }

    /**
     * 页序号 → 字符偏移（该页起始）。
     *
     * 与 `TextChapter.getReadLength` 等价：越界钳到末页，负索引取首页，空页表取 0。
     */
    fun posForPageIndex(pageStarts: List<Int>, pageIndex: Int): Int {
        if (pageStarts.isEmpty()) return 0
        val index = pageIndex.coerceIn(0, pageStarts.lastIndex)
        return pageStarts[index]
    }

    /**
     * 恢复进度的落点：把书里存着的 `durChapterPos` 折回「页起始偏移」。
     *
     * 引擎恢复时直接把 `durChapterPos` 交给排版，页内再按 `containPos` 落页；
     * 折回页起点可以避免「存的偏移落在页中间时，滚动模式从半页开始」。
     * 页表还没排版好（空表）时原样返回，交给引擎自己处理。
     */
    fun restorePos(pageStarts: List<Int>, savedPos: Int): Int {
        if (pageStarts.isEmpty()) return savedPos
        val index = pageIndexForPos(pageStarts, savedPos)
        if (index < 0) return 0
        return posForPageIndex(pageStarts, index)
    }
}

/**
 * 书签命中的区间判定。
 *
 * 引擎 `ReadBookActivity.toggleBookmark()` 用的是「本页字符区间是否和书签区间相交」，
 * 相交就当作「这一页已经有书签」→ 取消；否则新建。
 * 区间用 `[start, start + charSize)`，`charSize` 至少为 1（空行页也不会退化成空区间）。
 */
internal object ReaderBookmarkRange {

    fun of(pageStart: Int, pageCharSize: Int): IntRange =
        pageStart until (pageStart + maxOf(1, pageCharSize))

    /** 半开区间相交；空区间（`isEmpty`）视为不相交。 */
    fun overlaps(a: IntRange, b: IntRange): Boolean =
        !a.isEmpty() && !b.isEmpty() && a.first < b.last && b.first < a.last

    /** 在 [candidates] 里找第一个与 [target] 相交的下标，没有则 null。 */
    fun firstOverlapping(candidates: List<IntRange>, target: IntRange): Int? =
        candidates.indexOfFirst { overlaps(it, target) }.takeIf { it >= 0 }
}

/**
 * 页眉页脚六个槽位的解析 —— 状态 A 的「微文字」到底是哪六段。
 *
 * ## 为什么值得单测
 * 规格 3.4 ⑧ 写的默认值是「页眉左=时间、页眉右=电量；页脚左=章节名、页脚右=页码/总页」，
 * 但**实际生效的默认值**来自 `assets/defaultData/readConfig.json`：
 * `tipHeaderLeft=1`（章节名）、`tipHeaderRight=2`（时间）、
 * `tipFooterLeft=7`（书名）、`tipFooterRight=6`（页码/总页数 + 阅读进度）。
 *
 * 按 R-RDR-3「以 `assets/defaultData/readConfig.json` 为准」，以实际值为准；
 * 差异已登记 DEV-035（规格文字 vs 资产）。单测把这六个槽位钉死，
 * 以后谁改了资产里的默认值，测试会红。
 */
internal object ReaderInfoSlots {

    /** 引擎 `ReadTipConfig` 里的 legacy 槽位值（`tipHeaderLeft` 等字段的取值域）。 */
    /** `assets/defaultData/readConfig.json` 首个配置的六个槽位。 */
    val assetDefaults = listOf(
        ReadTipConfig.chapterTitle, // 页眉左
        ReadTipConfig.none,         // 页眉中
        ReadTipConfig.time,         // 页眉右
        ReadTipConfig.bookName,     // 页脚左
        ReadTipConfig.none,         // 页脚中
        ReadTipConfig.pageAndTotal, // 页脚右
    )

    val slotNames = listOf(
        "页眉左", "页眉中", "页眉右", "页脚左", "页脚中", "页脚右",
    )

    /** legacy 值 → 模板串。委托给引擎的 `ReaderInfoTemplate.fromLegacy`，不重复实现映射表。 */
    fun templateOf(legacyTip: Int): String = ReaderInfoTemplate.fromLegacy(legacyTip)

    fun templatesOf(legacyTips: List<Int>): List<String> = legacyTips.map(::templateOf)

    /** 诊断用：`页眉左={章节} …`，写进 logcat，方便对着截图核。 */
    fun describe(legacyTips: List<Int> = assetDefaults): String =
        slotNames.zip(templatesOf(legacyTips))
            .joinToString(" ") { (name, template) -> "$name=${template.ifEmpty { "∅" }}" }
}
