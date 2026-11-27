package com.ayanami.reader.design.tokens

import androidx.compose.ui.graphics.Color

/**
 * MD3 语义色令牌 —— **逐值**来自 pixiv-viewer-app 模版
 * `src/assets/style/md.styl` 的 `md-light-tokens()` / `md-dark-tokens()`。
 *
 * 这是**静态基线**（模版自身在动态取色失败时的回退，也是本项目
 * `AppTheme(seed = null)` 的默认外观）。动态取色见 [AppTheme]。
 *
 * 命名与 md.styl 的 `--md-sys-color-*` 变量一一对应，方便逐值复核：
 * 对照表见 `docs/parity/m0s4-tokens.md`。
 */
object ColorTokens {

    // ---------------------------------------------------------------- light

    /** md.styl: --md-sys-color-primary: #6750A4 */
    val LightPrimary = Color(0xFF6750A4)

    /** md.styl: --md-sys-color-on-primary: #FFFFFF */
    val LightOnPrimary = Color(0xFFFFFFFF)

    /** md.styl: --md-sys-color-primary-container: #EADDFF */
    val LightPrimaryContainer = Color(0xFFEADDFF)

    /** md.styl: --md-sys-color-on-primary-container: #21005D */
    val LightOnPrimaryContainer = Color(0xFF21005D)

    /** md.styl: --md-sys-color-secondary: #625B71 */
    val LightSecondary = Color(0xFF625B71)

    /**
     * md.styl 未给 on-secondary；取同一 seed (#6750A4) 的 `SchemeTonalSpot` 输出，
     * 与模版 `theme-md.js` 动态取色结果一致（见 m0s4-tokens.md 注 ¹）。
     */
    val LightOnSecondary = Color(0xFFFFFFFF)

    /** 同上，SchemeTonalSpot(light) secondaryContainer */
    val LightSecondaryContainer = Color(0xFFE8DEF8)

    /** 同上，SchemeTonalSpot(light) onSecondaryContainer */
    val LightOnSecondaryContainer = Color(0xFF4A4458)

    /** md.styl: --md-sys-color-tertiary: #7D5260 */
    val LightTertiary = Color(0xFF7D5260)

    /** 同上，SchemeTonalSpot(light) onTertiary */
    val LightOnTertiary = Color(0xFFFFFFFF)

    /** 同上，SchemeTonalSpot(light) tertiaryContainer */
    val LightTertiaryContainer = Color(0xFFFFD9E3)

    /** 同上，SchemeTonalSpot(light) onTertiaryContainer */
    val LightOnTertiaryContainer = Color(0xFF633B48)

    /** md.styl: --md-sys-color-error: #B3261E */
    val LightError = Color(0xFFB3261E)

    /** 同上，SchemeTonalSpot(light) onError（模版 md.styl 未定义） */
    val LightOnError = Color(0xFFFFFFFF)

    /** md.styl: --md-sys-color-background: #FEF7FF */
    val LightBackground = Color(0xFFFEF7FF)

    /** 同上，SchemeTonalSpot(light) onBackground */
    val LightOnBackground = Color(0xFF1D1B20)

    /** md.styl: --md-sys-color-surface: #FEF7FF */
    val LightSurface = Color(0xFFFEF7FF)

    /** md.styl: --md-sys-color-on-surface: #1D1B20 */
    val LightOnSurface = Color(0xFF1D1B20)

    /** md.styl: --md-sys-color-surface-variant: #E7E0EC */
    val LightSurfaceVariant = Color(0xFFE7E0EC)

    /** md.styl: --md-sys-color-on-surface-variant: #49454F */
    val LightOnSurfaceVariant = Color(0xFF49454F)

    /** md.styl: --md-sys-color-outline: #79747E */
    val LightOutline = Color(0xFF79747E)

    /** md.styl: --md-sys-color-outline-variant: #CAC4D0 */
    val LightOutlineVariant = Color(0xFFCAC4D0)

    /** md.styl: --md-sys-color-surface-container-lowest: #FFFFFF */
    val LightSurfaceContainerLowest = Color(0xFFFFFFFF)

    /** md.styl: --md-sys-color-surface-container-low: #F7F2FA */
    val LightSurfaceContainerLow = Color(0xFFF7F2FA)

    /** md.styl: --md-sys-color-surface-container: #F3EDF7 */
    val LightSurfaceContainer = Color(0xFFF3EDF7)

    /** md.styl: --md-sys-color-surface-container-high: #ECE6F0 */
    val LightSurfaceContainerHigh = Color(0xFFECE6F0)

    /** md.styl: --md-sys-color-surface-container-highest: #E6E0E9 */
    val LightSurfaceContainerHighest = Color(0xFFE6E0E9)

    // ----------------------------------------------------------------- dark

    /** md.styl: --md-sys-color-primary: #D0BCFF */
    val DarkPrimary = Color(0xFFD0BCFF)

    /** md.styl: --md-sys-color-on-primary: #381E72 */
    val DarkOnPrimary = Color(0xFF381E72)

    /** md.styl: --md-sys-color-primary-container: #4F378B */
    val DarkPrimaryContainer = Color(0xFF4F378B)

    /** md.styl: --md-sys-color-on-primary-container: #EADDFF */
    val DarkOnPrimaryContainer = Color(0xFFEADDFF)

    /** md.styl: --md-sys-color-secondary: #CCC2DC */
    val DarkSecondary = Color(0xFFCCC2DC)

    /** md.styl 未定义；SchemeTonalSpot(dark) onSecondary */
    val DarkOnSecondary = Color(0xFF332D41)

    /** SchemeTonalSpot(dark) secondaryContainer */
    val DarkSecondaryContainer = Color(0xFF4A4458)

    /** SchemeTonalSpot(dark) onSecondaryContainer */
    val DarkOnSecondaryContainer = Color(0xFFE8DEF8)

    /** md.styl: --md-sys-color-tertiary: #EFB8C8 */
    val DarkTertiary = Color(0xFFEFB8C8)

    /** SchemeTonalSpot(dark) onTertiary */
    val DarkOnTertiary = Color(0xFF4A2532)

    /** SchemeTonalSpot(dark) tertiaryContainer */
    val DarkTertiaryContainer = Color(0xFF633B48)

    /** SchemeTonalSpot(dark) onTertiaryContainer */
    val DarkOnTertiaryContainer = Color(0xFFFFD9E3)

    /** md.styl: --md-sys-color-error: #F2B8B5 */
    val DarkError = Color(0xFFF2B8B5)

    /** SchemeTonalSpot(dark) onError */
    val DarkOnError = Color(0xFF690005)

    /** md.styl: --md-sys-color-background: #141218 */
    val DarkBackground = Color(0xFF141218)

    /** md.styl: --md-sys-color-on-surface: #E6E0E9（模版 on-background 与 on-surface 同值） */
    val DarkOnBackground = Color(0xFFE6E0E9)

    /** md.styl: --md-sys-color-surface: #141218 */
    val DarkSurface = Color(0xFF141218)

    /** md.styl: --md-sys-color-on-surface: #E6E0E9 */
    val DarkOnSurface = Color(0xFFE6E0E9)

    /** md.styl: --md-sys-color-surface-variant: #49454F */
    val DarkSurfaceVariant = Color(0xFF49454F)

    /** md.styl: --md-sys-color-on-surface-variant: #CAC4D0 */
    val DarkOnSurfaceVariant = Color(0xFFCAC4D0)

    /** md.styl: --md-sys-color-outline: #938F99 */
    val DarkOutline = Color(0xFF938F99)

    /** md.styl: --md-sys-color-outline-variant: #49454F */
    val DarkOutlineVariant = Color(0xFF49454F)

    /** md.styl: --md-sys-color-surface-container-lowest: #0F0D13 */
    val DarkSurfaceContainerLowest = Color(0xFF0F0D13)

    /** md.styl: --md-sys-color-surface-container-low: #1D1B20 */
    val DarkSurfaceContainerLow = Color(0xFF1D1B20)

    /** md.styl: --md-sys-color-surface-container: #211F26 */
    val DarkSurfaceContainer = Color(0xFF211F26)

    /** md.styl: --md-sys-color-surface-container-high: #2B2930 */
    val DarkSurfaceContainerHigh = Color(0xFF2B2930)

    /** md.styl: --md-sys-color-surface-container-highest: #36343B */
    val DarkSurfaceContainerHighest = Color(0xFF36343B)
}
