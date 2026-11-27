package com.ayanami.reader.design.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.ayanami.reader.design.tokens.AccentTokens
import com.ayanami.reader.design.tokens.TypographyTokens

/**
 * 项目唯一的主题入口。
 *
 * ```kotlin
 * AppTheme(darkTheme = isSystemInDarkTheme(), seed = null) { /* 页面 */ }
 * ```
 *
 * - `seed = null` → 用模版 `md.styl` 的静态基线（两套硬编码 ColorScheme）
 * - `seed = 某个强调色` → 走 [SchemeGenerator]，与模版 `theme-md.js` 的 `SchemeTonalSpot` 等价
 *
 * 所有子组件只准从这里/`MaterialTheme.colorScheme` 取色，
 * 严禁 `Color(0x…)` 出现在 `:core:design` 之外。
 */
@Composable
fun AppTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    seed: Color? = null,
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = remember(seed, darkTheme) {
        when {
            seed == null -> if (darkTheme) SchemeGenerator.BaselineDark else SchemeGenerator.BaselineLight
            else -> SchemeGenerator.schemeFromSeed(seed, darkTheme)
        }
    }

    val typography = remember { appTypography() }

    CompositionLocalProvider(LocalAppTypography provides typography) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography.material,
            content = content,
        )
    }
}

/**
 * 本项目自己的字体表。
 *
 * 除了喂给 `MaterialTheme.typography`（保证 MD3 组件不会用默认字），
 * 还把 Part 3 §3.2 的层级显式暴露给业务代码，避免各处自己写 `fontSize = 15.sp`。
 */
class AppTypography internal constructor(
    val sectionTitle: TextStyle,
    val cardTitle: TextStyle,
    val seriesName: TextStyle,
    val author: TextStyle,
    val meta: TextStyle,
    val badge: TextStyle,
    val tab: TextStyle,
    val navLabel: TextStyle,
    val button: TextStyle,
    val searchInput: TextStyle,
    val stateTitle: TextStyle,
    val stateBody: TextStyle,
) {
    internal val material: Typography = Typography(
        titleLarge = sectionTitle,
        titleMedium = cardTitle,
        titleSmall = seriesName,
        bodyMedium = author,
        bodySmall = meta,
        labelMedium = button,
        labelSmall = badge,
    )
}

private fun appTypography() = AppTypography(
    sectionTitle = TypographyTokens.SectionTitle,
    cardTitle = TypographyTokens.CardTitle,
    seriesName = TypographyTokens.SeriesName,
    author = TypographyTokens.Author,
    meta = TypographyTokens.Meta,
    badge = TypographyTokens.Badge,
    tab = TypographyTokens.Tab,
    navLabel = TypographyTokens.NavLabel,
    button = TypographyTokens.Button,
    searchInput = TypographyTokens.SearchInput,
    stateTitle = TypographyTokens.StateTitle,
    stateBody = TypographyTokens.StateBody,
)

val LocalAppTypography = staticCompositionLocalOf { appTypography() }

/** 便捷取值：`AppTheme.typography.cardTitle` */
object AppTheme {
    val typography: AppTypography
        @Composable @ReadOnlyComposable get() = LocalAppTypography.current

    /** 默认 seed（粉色），供 Gallery / 设置页引用 */
    val defaultSeed: Color get() = AccentTokens.DefaultSeed
}
