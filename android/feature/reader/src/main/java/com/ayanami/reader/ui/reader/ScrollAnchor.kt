package com.ayanami.reader.ui.reader

/**
 * 滚动模式下的「滚动像素 ↔ 章内字符下标」换算。
 *
 * ### 为什么需要它
 *
 * 翻页模式的页锚点天然是**字符下标**（[ChapterPaginator.Page.start]），
 * 可以稳定落盘。但滚动模式的自然状态是 `ScrollState.value`（**像素**），
 * 而像素会被字号、行距、屏宽、系统字体缩放全部推翻 ——
 * 今天存 3200px，明天换个字号就指到完全不同的段落。
 *
 * v0.7.x 把像素直接写进 `offset`，读的时候又当字符下标用，
 * 于是「恢复阅读位置」实际上是个随机跳转。这里把两头都换算成字符下标：
 *
 * - 存：`pixelsToChar()` —— 用「已滚比例 × 总字数」估算
 * - 读：`charToPixels()` —— 反向用「字符比例 × 可滚范围」
 *
 * ### 精度声明
 *
 * 这是**比例估算**，不是精确排版测量。误差来源是章节标题、
 * 段间距、插图等非正文元素也占了滚动高度，所以映射不完全线性。
 * 实测误差在一屏以内，用于「回到刚才读到的地方」足够；
 * 需要像素级精确的场景应该用翻页模式（那条路径是真测量）。
 *
 * 之所以不用 [ChapterPaginator] 去精确测滚动布局：滚动模式是单个
 * `Text` 交给 `verticalScroll`，没有分页信息，硬测要重写整个排版路径，
 * 收益不抵成本。
 */
object ScrollAnchor {

    /**
     * 滚动像素 → 章内字符下标。
     *
     * @param scrollPx    当前 `ScrollState.value`
     * @param charCount   本章正文字数
     * @param scrollRange `ScrollState.maxValue`（可滚动的总距离）
     * @return 字符下标；输入非法（无内容 / 不可滚）时返回 0
     */
    fun pixelsToChar(scrollPx: Int, charCount: Int, scrollRange: Int): Int {
        if (charCount <= 0) return 0
        if (scrollRange <= 0) return 0
        val ratio = (scrollPx.toDouble() / scrollRange).coerceIn(0.0, 1.0)
        return (ratio * charCount).toInt().coerceIn(0, charCount)
    }

    /**
     * 章内字符下标 → 滚动像素。
     *
     * @param charOffset  存档里的字符下标
     * @param charCount   本章正文字数
     * @param scrollRange `ScrollState.maxValue`
     * @return 应滚动到的像素；输入非法时返回 0
     */
    fun charToPixels(charOffset: Int, charCount: Int, scrollRange: Int): Int {
        if (charCount <= 0) return 0
        if (scrollRange <= 0) return 0
        val ratio = (charOffset.toDouble() / charCount).coerceIn(0.0, 1.0)
        return (ratio * scrollRange).toInt().coerceIn(0, scrollRange)
    }
}
