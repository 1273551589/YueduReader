package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.tokens.TagTokens
import com.ayanami.reader.design.theme.AppTheme

/**
 * 多色 pastel 的 tag 胶囊。
 *
 * **硬要求**：同一个 tag 文本必须总是同一颜色 —— 由 [TagTokens.pillFor] 的
 * `hashCode() % palette.size` 保证，并有单测锁住（`TagPillColorTest`）。
 *
 * 形状用 8dp（模版 `#app .van-tag { border-radius: var(--md-sys-shape-sm) }`，
 * 即 `md.styl` 的 shape-sm = 8PX），不是全圆 —— 模版里 tag 是 squircle，只有
 * `van-tag--round` 才是全圆。
 */
@Composable
fun TagPill(
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val pill = TagTokens.pillFor(text)
    val shape = RoundedCornerShape(8.dp)

    var m = modifier
        .background(pill.background, shape)
        .padding(horizontal = 8.dp, vertical = 4.dp)
        .semantics { contentDescription = "标签 $text" }

    if (onClick != null) {
        // 触摸目标 >= 48dp（C4 硬要求），视觉尺寸不变
        m = m.minimumInteractiveComponentSize().clickable(onClick = onClick)
    }

    Text(
        text = text,
        style = AppTheme.typography.meta,
        color = pill.foreground,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = m,
    )
}

/**
 * tag 流布局用的一串 pill。
 *
 * 容器（宽高、换行策略）由调用方给，这里只负责渲染，避免设计系统里藏布局决定。
 */
@Composable
fun TagPillRow(
    tags: List<String>,
    modifier: Modifier = Modifier,
    onTagClick: ((String) -> Unit)? = null,
) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
    ) {
        tags.forEach { tag ->
            TagPill(
                text = tag,
                onClick = onTagClick?.let { cb -> { cb(tag) } },
            )
        }
    }
}
