package com.ayanami.reader.feature.read

/**
 * 阅读器三态（Part 3 §3.4 ⑧）。
 *
 * ## 为什么单独抽出来
 * 「菜单开着时不能藏系统栏」这条规则同时影响三处：Compose 布局、沉浸策略、系统栏控制。
 * 散在三个地方写必然有一处忘掉（表现为「打开菜单后状态栏盖住菜单」）。
 */
internal enum class ReaderChrome {
    /** 状态 A：只有正文，没有任何控件 */
    NONE,

    /** 状态 B：顶栏 + 底栏 */
    MENU,

    /** 状态 C：显示抽屉（盖在菜单之上） */
    STYLE,

    /** 目录页（全屏抽屉，盖在菜单之上） */
    CHAPTERS,
    ;

    /** 有控件时不能藏系统栏 —— 否则控件会被系统栏压住。 */
    internal val hasChrome: Boolean get() = this != NONE
}

/**
 * `EventBus.UP_CONFIG` 的重排通道。
 *
 * 取值与语义**逐行核实**自 `ReadBookActivity.kt:3291` 的 `when (value)`。
 * 引擎自己只负责「发」，宿主必须订阅并执行（见 `ReadActivity.subscribeConfigEvents`）。
 *
 * ## 为什么要有这个枚举而不是裸数字
 * 裸数字写错一个（比如把 2 写成 5）的表现是「改了没反应」或「整章重新加载」，
 * 而且不会报错。用常量 + `listOf` 组合，写错就编译不过。
 */
internal object ConfigChannel {

    /** `upSystemUiVisibility()` —— 系统栏 */
    const val SYSTEM_UI = 0

    /** `readView.upBg()` —— 背景 */
    const val BG = 1

    /** `readView.upStyle()` —— **样式重排：字号/字距/行距/段距/缩进** */
    const val STYLE = 2

    /** `readView.upBgAlpha()` —— 背景透明度 */
    const val BG_ALPHA = 3

    /** `readView.upPageSlopSquare()` —— 触摸阈值 */
    const val PAGE_SLOP = 4

    /** `ReadBook.loadContent(...)` —— **重新加载正文** */
    const val LOAD_CONTENT = 5

    /** `readView.upContent(resetPageOffset = false)` —— 内容重排 */
    const val CONTENT = 6

    /** `ChapterProvider.upStyle()` —— 章节样式缓存 */
    const val CHAPTER_STYLE = 8

    /** `readView.invalidateTextPage()` —— 文字页重绘 */
    const val TEXT_PAGE = 9

    /** `ChapterProvider.upLayout()` —— 布局 */
    const val LAYOUT = 10

    /** `readView.submitRenderTask()` */
    const val RENDER_TASK = 11

    /** `readView.upPageTouchClick()` —— **点击区（3×3）** */
    const val TOUCH_CLICK = 12

    /** `upPageAnim()` —— **翻页动画** */
    const val PAGE_ANIM = 13

    // ---------- 常用组合（照抄 ReadStyleDialog 的用法） ----------

    /**
     * 字号 / 字距 / 行距 / 段距 / 缩进。
     *
     * **逐字照抄引擎 `ReadStyleDialog`（:152-166，四个滑杆全都一样）**：
     * ```kotlin
     * ReadBookConfig.textSize = ...
     * postEvent(EventBus.UP_CONFIG, arrayListOf(8, 5))
     * ```
     * = `CHAPTER_STYLE` + `LOAD_CONTENT`。
     *
     * ## 我曾写成 [2, 6, 9, 11]，为什么是错的
     * `2`(upStyle) / `6`(upContent) / `9`(重绘) / `11`(渲染任务) 只是**重画当前页**，
     * 不会**重新分页**。后果（审核实测）：
     * - 字号 34→15，正文文字变小了，但页脚还是 `1/4`（分页没重算）
     * - 34→23，正文出现**新旧排版叠加的重影**
     * 而 `5`(loadContent) 才会重新排版并重算页数，`8` 让章节样式缓存失效。
     */
    val TEXT_METRICS = arrayListOf(CHAPTER_STYLE, LOAD_CONTENT)

    /**
     * 主题 / 背景色。
     *
     * **逐字照抄引擎 `ReadStyleDialog.changeBgTextConfig`（:177）**：
     * ```kotlin
     * postEvent(EventBus.UP_CONFIG, arrayListOf(1, 2, 5))
     * ```
     * 我以为「背景+样式+透明度+重绘」就够，漏了 **5（重新加载正文）**——
     * 后果是背景变了但**正文文字颜色还是旧的**（实测截图：浅绿背景 + 深色正文）。
     * 文字颜色是排进 `TextPage` 里的，不重新加载正文就换不掉。
     */
    val THEME = arrayListOf(BG, STYLE, LOAD_CONTENT)

    /** 翻页动画。 */
    val PAGE_TURN = arrayListOf(PAGE_ANIM)

    /** 点击区配置。 */
    val TOUCH_ZONES = arrayListOf(TOUCH_CLICK)

    /** 系统栏（隐藏状态栏/导航栏的偏好改了）。 */
    val SYSTEM_BARS = arrayListOf(SYSTEM_UI)
}
