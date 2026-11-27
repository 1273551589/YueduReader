package com.ayanami.reader.design.tokens

import androidx.compose.ui.graphics.Color

/**
 * 预设强调色 —— **逐值**来自模版 `src/views/Setting/AccentColor.vue:25-40`。
 *
 * 模版里强调色只驱动 `--accent-color`（选中胶囊、细指示线等），
 * 卡片/弹层始终走 MD3 token；本项目把它升级成 **seed → SchemeTonalSpot → 完整 ColorScheme**
 * （模版 `utils/theme-md.js` 的做法），见 [com.ayanami.reader.design.theme.AppTheme]。
 */
object AccentTokens {

    /** 一个强调色预设 */
    data class Accent(val name: String, val seed: Color)

    /**
     * 默认 seed —— Part 3 §3.2「**[advice]** Default this project's seed to a pink family
     * (e.g. `#FF6F9F` or IA `#D6758F`)」，取前者 `#FF6F9F`。
     *
     * 与模版 `md.styl` 的静态基线 seed `#6750A4` 不同（那是 MD3 默认紫）。
     * 两者并存：`AppTheme()` 默认用 [DefaultSeed]，`AppTheme(seed = M3BaselineSeed)` 可复现模版截图基线。
     */
    val DefaultSeed = Color(0xFFFF6F9F)

    /** 模版 `md.styl` 静态基线 seed（`#6750A4`），用于逐值对齐模版 */
    val M3BaselineSeed = Color(0xFF6750A4)

    /** 模版 `AccentColor.vue` 顺序：Arcana */
    val Arcana = Accent("Arcana", Color(0xFF88A9F4))

    /** Privaty */
    val Privaty = Accent("Privaty", Color(0xFFBA6AF4))

    /** Miku */
    val Miku = Accent("Miku", Color(0xFF39C5BB))

    /** Teto */
    val Teto = Accent("Teto", Color(0xFFD93A49))

    /** Luka */
    val Luka = Accent("Luka", Color(0xFFFAAFBE))

    /** Rin */
    val Rin = Accent("Rin", Color(0xFFFFA500))

    /** IA */
    val IA = Accent("IA", Color(0xFFD6758F))

    /** 洛天依 */
    val LuoTianyi = Accent("LuoTianyi", Color(0xFF66CCFF))

    /**
     * 全部预设（顺序与模版 `AccentColor.vue` 前 8 项一致，方便逐值复核）。
     * 模版后面还有 40+ 个和风色，本轮只搬 Part 3 点名的 8 个 + 默认粉；
     * 完整色表待「设置 → 外观」页（M0-S6）再补，登记 DEV-012。
     */
    val Presets: List<Accent> = listOf(
        Arcana, Privaty, Miku, Teto, Luka, Rin, IA, LuoTianyi,
        Accent("Default", DefaultSeed),
    )
}
