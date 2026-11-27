package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.tokens.ShapeTokens
import com.ayanami.reader.design.tokens.SpacingTokens
import com.ayanami.reader.design.theme.AppTheme

/**
 * 商店/列表里的书卡 —— 左封面 + 右列（系列名 / 标题 / 作者 / tag flow / 徽章行）。
 *
 * 层级**逐项**对应模版 `src/components/NovelCard.vue` 的 DOM 顺序：
 * ```
 * .img-cont  > .image
 * .meta
 *   .series      (series.title)         ← 小字，橙色 #faa200
 *   .content
 *     .title     (h2, 28px/600)
 *     .author    ("by" + author.name)
 *   .novel_tags  (tag 列表)
 *   .novel_tips  (#index / R-18 / AI / 字数 / 点赞)
 * ```
 * 模版顺序不能改（Part 3 §3.9 第一条反模式：在店里发明另一套卡片层级）。
 *
 * 封面渲染由调用方通过 [cover] 槽传入 —— 设计系统不该知道 Glide/Coil 的存在。
 *
 * @param series 系列名；模版 `v-if="artwork.series && artwork.series.id"`，为 null 时不渲染
 * @param title 书名/标题，最多 2 行（Part 3 §3.8「titles ellipsize at 2 lines」）
 * @param author 作者名（模版渲染成 `by {name}`）
 * @param tags tag 文本列表，用 [TagPillRow] 渲染成多色 pastel
 * @param badges 徽章行内容；由调用方用 [RatingBadge] / [AiBadge] / [WordCountBadge] / [LikeBadge] 组合
 * @param cover 封面槽；为 null 时（模版 `showImg=false`）不占位
 */
@Composable
fun NovelCard(
    title: String,
    author: String,
    modifier: Modifier = Modifier,
    series: String? = null,
    tags: List<String> = emptyList(),
    cover: (@Composable () -> Unit)? = null,
    badges: (@Composable () -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(ShapeTokens.Card)
            .background(scheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(SpacingTokens.CardPadding)
            // TalkBack：整卡读成一句「标题，作者，标签…」，而不是逐个子元素念
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    append(title)
                    append("，作者 ").append(author)
                    if (series != null) append("，系列 ").append(series)
                }
            },
        horizontalArrangement = Arrangement.spacedBy(SpacingTokens.CardContentGap),
    ) {
        if (cover != null) {
            // 模版 .img-cont { width: 2rem; min-width: 2rem; min-height: 3rem }
            // 2rem @375dp = 75dp 宽，3rem = 112dp 高（3:4 封面比例）
            Box(
                modifier = Modifier
                    .width(75.dp)
                    .height(112.dp)
                    .clip(ShapeTokens.Sm),
            ) {
                cover()
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (series != null) {
                // 模版 .series { font-size: 20px; color: #faa200 } —— 橙色是**内容语义**（系列），
                // 不是主题色；在 token 里以 tertiary 表达（浅色 #7D5260 / 深色 #EFB8C8 都属暖色系），
                // 硬编码 #faa200 会在暗色主题下失去对比。登记 DEV-015。
                Text(
                    text = series,
                    style = AppTheme.typography.seriesName,
                    color = scheme.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = title,
                style = AppTheme.typography.cardTitle,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = "by $author",
                style = AppTheme.typography.author,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (tags.isNotEmpty()) {
                TagPillRow(tags = tags)
            }

            if (badges != null) {
                Row(
                    modifier = Modifier.heightIn(min = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    badges()
                }
            }
        }
    }
}

/**
 * 封面占位 —— 没有图源时用 token 色块顶上，避免「空白窟窿」。
 * 有图时由调用方传入自己的异步图片组件。
 */
@Composable
fun CoverPlaceholder(
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "无封面",
            style = AppTheme.typography.meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
