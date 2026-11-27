package com.ayanami.reader.design.tokens

import androidx.compose.ui.graphics.Color

/**
 * Tag pill 的 pastel 色板。
 *
 * 来源：模版截图 4（Artwork detail）里 tag 是**多色 pastel**（粉/奶油/绿/薰衣草）。
 * Part 3 §3.2 的 advice：「map to `primaryContainer / tertiaryContainer /
 * secondaryContainer / a custom green`, and **hash the tag text to a color so the
 * same tag is always the same color**」。
 *
 * 实现选择：色板做成**主题无关的固定色**（而不是取 colorScheme 的 container），
 * 理由有两个：
 * 1. 「同一个 tag 永远同一颜色」在切换明暗主题时也必须成立，否则同一个 tag 会变色；
 * 2. 与 [BadgeTokens] 的处理一致 —— 模版里 tag/badge 也是与主题解耦的固定语义色。
 * 每个 slot 的前景色对背景色的对比度都 ≥ 4.5:1（Part 3 §3.1④），实测值见
 * `docs/parity/m0s4-tokens.md`。
 */
object TagTokens {

    /** 一个 pill 的配色 */
    data class Pill(val background: Color, val foreground: Color)

    /** 粉（与徽章 R-18 同一色系，但更浅） */
    val Rose = Pill(Color(0xFFFFE3EC), Color(0xFFA63A5B))

    /** 奶油 */
    val Cream = Pill(Color(0xFFFFF2D6), Color(0xFF8A5B00))

    /** 绿 */
    val Green = Pill(Color(0xFFDDF3E4), Color(0xFF1F6B3E))

    /** 薰衣草 */
    val Lavender = Pill(Color(0xFFEADDFF), Color(0xFF4A2D7A))

    /** 天蓝 */
    val Sky = Pill(Color(0xFFDCEEFF), Color(0xFF0B5C99))

    /** 蜜桃 */
    val Peach = Pill(Color(0xFFFFE6D5), Color(0xFF97431A))

    /**
     * 色板顺序。**顺序一旦发布就不要改** —— 改了会让历史 tag 变色。
     * 追加新色只能加在末尾。
     */
    val Palette: List<Pill> = listOf(Rose, Cream, Green, Lavender, Sky, Peach)

    /**
     * 同一个 tag 文本 → 同一个 slot。
     *
     * 用 `text.hashCode()` 取模。注意 Kotlin/Java 的 `String.hashCode()` 是**稳定**的
     * （按 UTF-16 code unit 计算，规范写死），所以跨进程、跨版本都一致。
     * `hashCode()` 可能为负或为 `Int.MIN_VALUE`，所以要 `and 0x7FFFFFFF` 而不是 `abs`。
     */
    fun indexFor(text: String): Int = (text.hashCode() and 0x7FFFFFFF) % Palette.size

    /** 同一个 tag 文本 → 同一个 pill 配色 */
    fun pillFor(text: String): Pill = Palette[indexFor(text)]
}
