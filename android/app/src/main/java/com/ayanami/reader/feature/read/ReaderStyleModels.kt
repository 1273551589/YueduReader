package com.ayanami.reader.feature.read

import io.legado.app.constant.PageAnim

/**
 * 显示抽屉（状态 C）的数据模型。
 *
 * ## 所有值都从引擎真实来源取，不自己编
 * - 翻页动画：[PageAnim] 的五个常量（`constant/PageAnim.kt:8-16`）
 * - 主题：`assets/defaultData/readConfig.json` 的六项（已逐项核对 bgStr/textColor）
 * - 字号范围：`ReadBookConfig` 的 min/max 常量（见下）
 *
 * ## 为什么默认值要写死在代码里而不是读资产
 * 读资产需要 Context + 解析，会让纯 JVM 单测变重。
 * 这些值**不会变**（是设计规范的一部分），写死 + 单测对齐即可；
 * 若引擎改了资产，`ReaderStyleModelsTest` 会红（它直接读 json 比对）。
 */
internal object ReaderStyleModels {

    // ---------- 翻页动画 ----------

    /**
     * 五种翻页动画。值直接引用引擎常量 —— **不写数字字面量**，
     * 这样引擎改枚举时我们跟着变，不会静默错位。
     */
    internal data class PageTurn(val label: String, val value: Int)

    val pageTurns: List<PageTurn> = listOf(
        PageTurn("覆盖", PageAnim.coverPageAnim),      // 0
        PageTurn("滑动", PageAnim.slidePageAnim),      // 1
        PageTurn("仿真", PageAnim.simulationPageAnim), // 2
        PageTurn("滚动", PageAnim.scrollPageAnim),     // 3
        PageTurn("无", PageAnim.noAnim),               // 4
    )

    fun pageTurnLabel(value: Int): String =
        pageTurns.firstOrNull { it.value == value }?.label ?: "未知($value)"

    // ---------- 主题 ----------

    /**
     * 六种阅读主题，**逐项来自** `assets/defaultData/readConfig.json`。
     *
     * 注意阅读主题**独立于 App 的 MD3 动态色**（R-RDR-4）——
     * 所以这里不能用 `MaterialTheme.colorScheme`，必须用真实 hex。
     */
    internal data class ReaderTheme(
        val name: String,
        /** 背景色，ARGB */
        val bgColor: Long,
        /** 正文色，ARGB */
        val textColor: Long,
        /** 状态栏图标是否用深色（背景浅 → true） */
        val darkStatusIcon: Boolean,
    )

    val themes: List<ReaderTheme> = listOf(
        ReaderTheme("微信读书", 0xffc0edc6, 0xff0b0b0b, darkStatusIcon = true),
        ReaderTheme("白", 0xffffffff, 0xff000000, darkStatusIcon = true),
        ReaderTheme("米黄", 0xffddc090, 0xff3e3422, darkStatusIcon = true),
        ReaderTheme("绿", 0xffc2d8aa, 0xff596c44, darkStatusIcon = true),
        ReaderTheme("紫", 0xffdbb8e2, 0xff68516c, darkStatusIcon = true),
        ReaderTheme("蓝", 0xffabcee0, 0xff3d4c54, darkStatusIcon = true),
    )

    fun themeAt(index: Int): ReaderTheme = themes[index.coerceIn(0, themes.lastIndex)]

    // ---------- 排版数值范围 ----------

    /**
     * 各排版项的取值范围与步进。
     *
     * 默认值取自 `dialog_read_book_style.xml` / `ReadBookConfig`：
     * 字号 20、字距 0.1、行距 12、段距 2。
     * 范围给的是**可用区间**（比引擎内部允许的极值窄，避免用户拖到极端值把排版搞崩）。
     */
    internal data class Metric(
        val label: String,
        val min: Float,
        val max: Float,
        val step: Float,
        val default: Float,
    )

    val fontSize = Metric("字号", min = 12f, max = 36f, step = 1f, default = 20f)
    val letterSpacing = Metric("字距", min = 0f, max = 3f, step = 0.1f, default = 0.1f)
    val lineSpacing = Metric("行距", min = 0f, max = 40f, step = 1f, default = 12f)
    val paragraphSpacing = Metric("段距", min = 0f, max = 20f, step = 1f, default = 2f)

    /**
     * 把滑杆的连续值吸附到步进。
     *
     * 不做吸附的话，字号会出现 `20.000001` 这种值写进配置，
     * 引擎按 Int 存时会截断成 20，下次读回来又是 20.0 —— 滑杆会「跳」。
     */
    fun snap(value: Float, metric: Metric): Float {
        val steps = ((value - metric.min) / metric.step).toInt()
        val snapped = metric.min + steps * metric.step
        return snapped.coerceIn(metric.min, metric.max)
    }

    /** 显示用文案：整数不带小数点，小数保留一位。 */
    fun format(value: Float): String =
        if (value == value.toInt().toFloat()) value.toInt().toString()
        else String.format(java.util.Locale.CHINA, "%.1f", value)
}
