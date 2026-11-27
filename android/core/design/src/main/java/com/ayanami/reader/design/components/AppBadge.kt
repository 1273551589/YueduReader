package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.tokens.BadgeTokens
import com.ayanami.reader.design.theme.AppTheme

/**
 * 徽章 —— 三种语义（分级 / AI）+ 两种数值（字数 / 点赞）。
 *
 * 逐值来源：模版 `src/components/NovelCard.vue:17-22`，配色令牌见 [BadgeTokens]。
 *
 * 与 `van-tag` 的对应关系：
 * - `van-tag` 的 `round` 变体 → 数值徽章用 [ShapeFull] 胶囊；
 * - 模版 `#app .van-tag` 默认 `border-radius: var(--md-sys-shape-sm)`（8px）→ 语义徽章用 8dp。
 */
sealed interface BadgeStyle {
    val background: Color
    val foreground: Color
    val shape: RoundedCornerShape

    /** R-18 分级（模版 `#fb7299` + 白字） */
    data object RatingR18 : BadgeStyle {
        override val background get() = BadgeTokens.RatingR18Background
        override val foreground get() = BadgeTokens.OnRating
        override val shape get() = ShapeSm
    }

    /** 其他分级（模版 `#ff3f3f` + 白字） */
    data object RatingOther : BadgeStyle {
        override val background get() = BadgeTokens.RatingOtherBackground
        override val foreground get() = BadgeTokens.OnRating
        override val shape get() = ShapeSm
    }

    /** AI（模版 `#536cb8` + 白字） */
    data object Ai : BadgeStyle {
        override val background get() = BadgeTokens.AiBackground
        override val foreground get() = BadgeTokens.OnRating
        override val shape get() = ShapeSm
    }

    /** 字数（模版 bg `#cdeefe` / fg `#0b6aaf`） */
    data object WordCount : BadgeStyle {
        override val background get() = BadgeTokens.WordCountBackground
        override val foreground get() = BadgeTokens.WordCountForeground
        override val shape get() = ShapeFull
    }

    /** 点赞（模版 bg `#ffe1e1` / fg `#ad0000`） */
    data object Like : BadgeStyle {
        override val background get() = BadgeTokens.LikeBackground
        override val foreground get() = BadgeTokens.LikeForeground
        override val shape get() = ShapeFull
    }

    private companion object {
        val ShapeSm = RoundedCornerShape(8.dp)
        val ShapeFull = RoundedCornerShape(999.dp)
    }
}

/**
 * 徽章本体。
 *
 * @param text 徽章文字（Language 无关，例如 "R-18" / "12.3k"）
 * @param leadingIcon 可选前置图标（模版点赞徽章里有 `like-o`）
 * @param leadingIconDescription 图标的无障碍描述；`null` 表示纯装饰（文字已表达语义）
 */
@Composable
fun AppBadge(
    text: String,
    style: BadgeStyle,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .background(style.background, style.shape)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Box(Modifier.size(11.dp)) {
                leadingIcon()
            }
        }
        Text(
            text = text,
            style = AppTheme.typography.badge,
            color = style.foreground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (leadingIcon != null) Modifier.padding(start = 2.dp) else Modifier,
        )
    }
}

/**
 * 带「N 分级」语义的便捷重载：传入分级原文，内部决定用 R-18 还是通用红。
 *
 * 模版：`tagText === 'R-18' ? '#fb7299' : '#ff3f3f'`
 */
@Composable
fun RatingBadge(
    rating: String,
    modifier: Modifier = Modifier,
) {
    val style = if (rating == "R-18") BadgeStyle.RatingR18 else BadgeStyle.RatingOther
    AppBadge(text = rating, style = style, modifier = modifier)
}

/** AI 徽章。模版用 `&nbsp;AI&nbsp;` 两侧各加一个不换行空格，这里用 padding 表达同样的留白 */
@Composable
fun AiBadge(modifier: Modifier = Modifier) {
    AppBadge(text = "AI", style = BadgeStyle.Ai, modifier = modifier)
}

/**
 * 字数徽章。模版 `{{ convertToK(artwork.text_length) }}` —— 格式化逻辑不属设计系统，
 * 由调用方传入已格式化文本（如 `12.3k`）。
 */
@Composable
fun WordCountBadge(
    formattedCount: String,
    modifier: Modifier = Modifier,
) {
    AppBadge(text = formattedCount, style = BadgeStyle.WordCount, modifier = modifier)
}

/** 点赞徽章。模版里带一个 `like-o` 图标 + 数字 */
@Composable
fun LikeBadge(
    formattedLikes: String,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null,
) {
    AppBadge(
        text = formattedLikes,
        style = BadgeStyle.Like,
        modifier = modifier,
        leadingIcon = leadingIcon,
    )
}

/**
 * 只用于无障碍测试/文档的语义辅助：给整行徽章一个合并后的朗读文本。
 *
 * 说明：徽章内部已用 `Text` 自带语义，此函数只在需要「一行读成一句话」时使用。
 */
fun Modifier.badgeGroupDescription(description: String): Modifier = this
    .semantics(mergeDescendants = true) { contentDescription = description }
    .clearAndSetSemantics { contentDescription = description }
