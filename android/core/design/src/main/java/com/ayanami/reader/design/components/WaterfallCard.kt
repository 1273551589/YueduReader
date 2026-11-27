package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.tokens.ShapeTokens
import com.ayanami.reader.design.theme.AppTheme

/**
 * 瀑布流卡 —— 左上 rank 徽章 `#N`，右下心形按钮。
 *
 * 来源：模版截图 3（Ranking 页）+ Part 3 §3.4④ 的线框图：
 * 「grey rank badge #N top-left; heart button bottom-right (soft pink fill)」，
 * 卡下方是 title + author avatar + name。
 *
 * @param rank 排名；null 时不渲染 rank 徽章（模版 `v-if="index"`）
 * @param image 图片槽，由调用方给 `AsyncImage`/`GlideImage`；为 null 时画 token 占位块
 * @param aspectRatio 高/宽。瀑布流的核心是**比例不一**，由调用方按真实图尺寸传入
 * @param liked 心形按钮的当前状态
 * @param onLikeClick 心形点击；为 null 时心形降级成纯展示（不渲染成死按钮）
 */
@Composable
fun WaterfallCard(
    title: String,
    author: String,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    image: (@Composable () -> Unit)? = null,
    aspectRatio: Float = 0.75f,
    liked: Boolean = false,
    onLikeClick: (() -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    var likedLocal by remember(liked) { mutableStateOf(liked) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ShapeTokens.Card)
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .semantics(mergeDescendants = true) {
                contentDescription = buildString {
                    if (rank != null) append("第 $rank 名，")
                    append(title)
                    append("，作者 ").append(author)
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(ShapeTokens.Card)
                .background(scheme.surfaceVariant),
        ) {
            if (image != null) {
                image()
            }

            if (rank != null) {
                RankBadge(
                    rank = rank,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                )
            }

            // 右下心形：模版是 soft pink fill。用 surfaceContainerLowest 做底 + primary 图标，
            // 保证在任何封面上都看得见，且不写死粉色。
            val effectiveLiked = onLikeClick?.let { likedLocal } ?: liked
            val heartButtonModifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(6.dp)

            if (onLikeClick != null) {
                IconButton(
                    onClick = {
                        likedLocal = !likedLocal
                        onLikeClick()
                    },
                    modifier = heartButtonModifier
                        .size(32.dp)
                        .background(scheme.surfaceContainerLowest.copy(alpha = 0.88f), RoundedCornerShape(999.dp)),
                ) {
                    Icon(
                        imageVector = if (effectiveLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = if (effectiveLiked) "取消收藏 $title" else "收藏 $title",
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Box(
                    modifier = heartButtonModifier
                        .size(28.dp)
                        .background(scheme.surfaceContainerLowest.copy(alpha = 0.88f), RoundedCornerShape(999.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (effectiveLiked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        // 纯装饰：无点击行为，状态由父级语义表达
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Text(
            text = title,
            style = AppTheme.typography.cardTitle,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        Row(
            modifier = Modifier.heightIn(min = 20.dp).padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // 模版是作者头像 + 名字。设计系统不加载网络头像，用占位圆点 + 名字表达同样的层级。
            Icon(
                imageVector = Icons.Filled.Person,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = author,
                style = AppTheme.typography.meta,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 排名徽章 `#N`。
 *
 * 模版截图 3 里是**灰色**底 + 白字（与 R-18/AI 的语义徽章不同，它只是页码）。
 * 用 `inverseSurface` + `inverseOnSurface`：浅色下深灰底白字，暗色下浅灰底深字，
 * 始终在封面上可读，且不引入新的硬编码灰。
 */
@Composable
private fun RankBadge(
    rank: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .background(
                MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.80f),
                RoundedCornerShape(8.dp),
            )
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = "#$rank",
            style = AppTheme.typography.badge,
            color = MaterialTheme.colorScheme.inverseOnSurface,
        )
    }
}
