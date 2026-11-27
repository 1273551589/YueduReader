package com.ayanami.reader.design.theme

import androidx.annotation.VisibleForTesting
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.ayanami.reader.design.tokens.ColorTokens
import com.google.android.material.color.utilities.DynamicColor
import com.google.android.material.color.utilities.DynamicScheme
import com.google.android.material.color.utilities.Hct
import com.google.android.material.color.utilities.MaterialDynamicColors
import com.google.android.material.color.utilities.SchemeTonalSpot

/**
 * seed → 完整 MD3 ColorScheme。
 *
 * ## 为什么是 `com.google.android.material.color.utilities`
 *
 * 模版 `src/utils/theme-md.js` 用的 `@material/material-color-utilities` 的
 * `SchemeTonalSpot(hct, isDark, 0)`。Compose 侧没有官方 Kotlin 移植，
 * 但 `com.google.android.material:material`（本项目已有依赖，版本 1.14.0）
 * **内嵌了同一个库的 Java 移植**：`SchemeTonalSpot` / `Hct` / `MaterialDynamicColors`。
 *
 * 实测：对同一 seed 的 27 个 MD3 role，Java 版与 JS 版（`@material/material-color-utilities@0.3.0`）
 * 输出**逐值完全相同**（证据见 `docs/parity/steps/M0-S4-evidence.md` §C3）。
 * 所以选择 C3 的 (a) 方案「引入 material-color-utilities 的移植」，而不是 (b) 手写或静态降级。
 *
 * 该 package 带 `@RestrictTo(LIBRARY_GROUP)`，属 Google 内部的「半公开」API：
 * 风险与退路都登记在 `docs/parity/DEVIATIONS.md` DEV-011。
 */
object SchemeGenerator {

    private val dynamicColors = MaterialDynamicColors()

    /**
     * 用 seed 生成一套 MD3 ColorScheme。
     *
     * @param seed 种子色（用户强调色）
     * @param dark 是否生成深色方案
     * @param contrastLevel 对比度等级，0.0 = 标准（与模版 `theme-md.js` 的第三个参数一致）
     */
    fun schemeFromSeed(
        seed: Color,
        dark: Boolean,
        contrastLevel: Double = 0.0,
    ): ColorScheme {
        val hct = Hct.fromInt(seed.toArgb())
        val scheme = SchemeTonalSpot(hct, dark, contrastLevel)
        return scheme.toColorScheme(dark)
    }

    /** 静态基线：模版 `md.styl` 的两套 token（模版自身动态取色失败时的回退外观） */
    val BaselineLight: ColorScheme = lightColorScheme(
        primary = ColorTokens.LightPrimary,
        onPrimary = ColorTokens.LightOnPrimary,
        primaryContainer = ColorTokens.LightPrimaryContainer,
        onPrimaryContainer = ColorTokens.LightOnPrimaryContainer,
        secondary = ColorTokens.LightSecondary,
        onSecondary = ColorTokens.LightOnSecondary,
        secondaryContainer = ColorTokens.LightSecondaryContainer,
        onSecondaryContainer = ColorTokens.LightOnSecondaryContainer,
        tertiary = ColorTokens.LightTertiary,
        onTertiary = ColorTokens.LightOnTertiary,
        tertiaryContainer = ColorTokens.LightTertiaryContainer,
        onTertiaryContainer = ColorTokens.LightOnTertiaryContainer,
        error = ColorTokens.LightError,
        onError = ColorTokens.LightOnError,
        background = ColorTokens.LightBackground,
        onBackground = ColorTokens.LightOnBackground,
        surface = ColorTokens.LightSurface,
        onSurface = ColorTokens.LightOnSurface,
        surfaceVariant = ColorTokens.LightSurfaceVariant,
        onSurfaceVariant = ColorTokens.LightOnSurfaceVariant,
        outline = ColorTokens.LightOutline,
        outlineVariant = ColorTokens.LightOutlineVariant,
        surfaceContainerLowest = ColorTokens.LightSurfaceContainerLowest,
        surfaceContainerLow = ColorTokens.LightSurfaceContainerLow,
        surfaceContainer = ColorTokens.LightSurfaceContainer,
        surfaceContainerHigh = ColorTokens.LightSurfaceContainerHigh,
        surfaceContainerHighest = ColorTokens.LightSurfaceContainerHighest,
    )

    /** 静态基线（深色）：模版 `md.styl` 的 `md-dark-tokens()` */
    val BaselineDark: ColorScheme = darkColorScheme(
        primary = ColorTokens.DarkPrimary,
        onPrimary = ColorTokens.DarkOnPrimary,
        primaryContainer = ColorTokens.DarkPrimaryContainer,
        onPrimaryContainer = ColorTokens.DarkOnPrimaryContainer,
        secondary = ColorTokens.DarkSecondary,
        onSecondary = ColorTokens.DarkOnSecondary,
        secondaryContainer = ColorTokens.DarkSecondaryContainer,
        onSecondaryContainer = ColorTokens.DarkOnSecondaryContainer,
        tertiary = ColorTokens.DarkTertiary,
        onTertiary = ColorTokens.DarkOnTertiary,
        tertiaryContainer = ColorTokens.DarkTertiaryContainer,
        onTertiaryContainer = ColorTokens.DarkOnTertiaryContainer,
        error = ColorTokens.DarkError,
        onError = ColorTokens.DarkOnError,
        background = ColorTokens.DarkBackground,
        onBackground = ColorTokens.DarkOnBackground,
        surface = ColorTokens.DarkSurface,
        onSurface = ColorTokens.DarkOnSurface,
        surfaceVariant = ColorTokens.DarkSurfaceVariant,
        onSurfaceVariant = ColorTokens.DarkOnSurfaceVariant,
        outline = ColorTokens.DarkOutline,
        outlineVariant = ColorTokens.DarkOutlineVariant,
        surfaceContainerLowest = ColorTokens.DarkSurfaceContainerLowest,
        surfaceContainerLow = ColorTokens.DarkSurfaceContainerLow,
        surfaceContainer = ColorTokens.DarkSurfaceContainer,
        surfaceContainerHigh = ColorTokens.DarkSurfaceContainerHigh,
        surfaceContainerHighest = ColorTokens.DarkSurfaceContainerHighest,
    )

    // -------------------------------------------------------------- mapping

    /**
     * `DynamicScheme` → Compose [ColorScheme]。
     *
     * 用 [MaterialDynamicColors] 的 role getter 取名，而不是手工按 tonal palette 拼，
     * 这样「和模版 theme-md.js 一样」这件事是由**同一份算法**保证的，
     * 不依赖我抄写 27 个 tone 值是否抄对。
     */
    @VisibleForTesting
    internal fun DynamicScheme.toColorScheme(dark: Boolean): ColorScheme {
        fun c(color: DynamicColor): Color = Color(getArgb(color))

        val base = if (dark) darkColorScheme() else lightColorScheme()
        return base.copy(
            primary = c(dynamicColors.primary()),
            onPrimary = c(dynamicColors.onPrimary()),
            primaryContainer = c(dynamicColors.primaryContainer()),
            onPrimaryContainer = c(dynamicColors.onPrimaryContainer()),
            inversePrimary = c(dynamicColors.inversePrimary()),
            secondary = c(dynamicColors.secondary()),
            onSecondary = c(dynamicColors.onSecondary()),
            secondaryContainer = c(dynamicColors.secondaryContainer()),
            onSecondaryContainer = c(dynamicColors.onSecondaryContainer()),
            tertiary = c(dynamicColors.tertiary()),
            onTertiary = c(dynamicColors.onTertiary()),
            tertiaryContainer = c(dynamicColors.tertiaryContainer()),
            onTertiaryContainer = c(dynamicColors.onTertiaryContainer()),
            background = c(dynamicColors.background()),
            onBackground = c(dynamicColors.onBackground()),
            surface = c(dynamicColors.surface()),
            onSurface = c(dynamicColors.onSurface()),
            surfaceVariant = c(dynamicColors.surfaceVariant()),
            onSurfaceVariant = c(dynamicColors.onSurfaceVariant()),
            surfaceTint = c(dynamicColors.surfaceTint()),
            inverseSurface = c(dynamicColors.inverseSurface()),
            inverseOnSurface = c(dynamicColors.inverseOnSurface()),
            error = c(dynamicColors.error()),
            onError = c(dynamicColors.onError()),
            errorContainer = c(dynamicColors.errorContainer()),
            onErrorContainer = c(dynamicColors.onErrorContainer()),
            outline = c(dynamicColors.outline()),
            outlineVariant = c(dynamicColors.outlineVariant()),
            scrim = c(dynamicColors.scrim()),
            surfaceBright = c(dynamicColors.surfaceBright()),
            surfaceDim = c(dynamicColors.surfaceDim()),
            surfaceContainer = c(dynamicColors.surfaceContainer()),
            surfaceContainerHigh = c(dynamicColors.surfaceContainerHigh()),
            surfaceContainerHighest = c(dynamicColors.surfaceContainerHighest()),
            surfaceContainerLow = c(dynamicColors.surfaceContainerLow()),
            surfaceContainerLowest = c(dynamicColors.surfaceContainerLowest()),
        )
    }
}
