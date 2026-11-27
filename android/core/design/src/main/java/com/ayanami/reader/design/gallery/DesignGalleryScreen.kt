
package com.ayanami.reader.design.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.AiBadge
import com.ayanami.reader.design.components.AppBadge
import com.ayanami.reader.design.components.AppIcons
import com.ayanami.reader.design.components.BadgeStyle
import com.ayanami.reader.design.components.CapsuleTabRow
import com.ayanami.reader.design.components.CoverPlaceholder
import com.ayanami.reader.design.components.FloatingNavBar
import com.ayanami.reader.design.components.LikeBadge
import com.ayanami.reader.design.components.NavItem
import com.ayanami.reader.design.components.NovelCard
import com.ayanami.reader.design.components.OutlinedCapsuleButton
import com.ayanami.reader.design.components.RatingBadge
import com.ayanami.reader.design.components.SearchBar
import com.ayanami.reader.design.components.SectionHeader
import com.ayanami.reader.design.components.StateView
import com.ayanami.reader.design.components.StateViewState
import com.ayanami.reader.design.components.TagPill
import com.ayanami.reader.design.components.TagPillRow
import com.ayanami.reader.design.components.WaterfallCard
import com.ayanami.reader.design.components.WordCountBadge
import com.ayanami.reader.design.tokens.AccentTokens
import com.ayanami.reader.design.tokens.SpacingTokens
import com.ayanami.reader.design.theme.AppTheme

/**
 * Design Gallery —— 一屏展示 `:core:design` 的全部组件与令牌。
 *
 * 用途：设计系统的**可执行规格**。改令牌/改组件后跑一眼就知道有没有跑偏，
 * 也避免「token 只写在文档里、代码里各写各的」。
 *
 * 本函数是**纯内容**，不自带 [AppTheme] —— 调用方（GalleryActivity）负责套主题，
 * 这样工具栏和各分区一定落在同一套 `colorScheme` 上，不会出现两套主题拼接。
 * [darkMode] / [seed] 只用于顶部那行调试文字（把当前主题写清楚，截图时不用猜）。
 */
@Composable
fun DesignGalleryScreen(
    darkMode: Boolean,
    seed: Color?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
    ) {
        GalleryContent(darkMode = darkMode, seed = seed)
    }
}

@Composable
private fun GalleryContent(darkMode: Boolean, seed: Color?) {
    val scheme = MaterialTheme.colorScheme
    var selectedTab by remember { mutableStateOf(1) }
    var selectedNav by remember { mutableStateOf(0) }
    var keyword by remember { mutableStateOf("") }
    var submittedKeyword by remember { mutableStateOf("飘渺之旅") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                start = SpacingTokens.PageHorizontal,
                end = SpacingTokens.PageHorizontal,
                top = SpacingTokens.PageTop,
                bottom = 120.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(SpacingTokens.SectionGap),
    ) {
        // ---------------------------------------------------------- 页头
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Design Gallery",
                style = AppTheme.typography.sectionTitle,
                color = scheme.onSurface,
            )
            Text(
                text = "theme=${if (darkMode) "dark" else "light"} · seed=${
                    seed?.let { hexOf(it) } ?: "md.styl baseline"
                }",
                style = AppTheme.typography.meta,
                color = scheme.onSurfaceVariant,
            )
        }

        GallerySection("1. CapsuleTabRow") {
            CapsuleTabRow(
                tabs = listOf("首页", "插画", "漫画", "小说"),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )
        }

        GallerySection("2. SectionHeader") {
            Column {
                SectionHeader(
                    title = "排行榜",
                    icon = AppIcons.Crown,
                    onMoreClick = {},
                )
                SectionHeader(
                    title = "Pixivision",
                    icon = AppIcons.Sparkle,
                    onMoreClick = {},
                )
                SectionHeader(
                    title = "热门",
                    icon = AppIcons.Planet,
                )
            }
        }

        GallerySection("3. SearchBar") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchBar(
                    keyword = keyword,
                    onKeywordChange = { keyword = it },
                    onSearch = { submittedKeyword = keyword },
                )
                Text(
                    text = "已提交关键词：$submittedKeyword",
                    style = AppTheme.typography.meta,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        GallerySection("4. AppBadge") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    RatingBadge("R-18")
                    AppBadge("R-18G", BadgeStyle.RatingOther)
                    AiBadge()
                    WordCountBadge("12.3k")
                    LikeBadge("2.1k")
                }
                Text(
                    text = "R-18 #fb7299 · 其他分级 #ff3f3f · AI #536cb8 · 字数 #cdeefe/#0b6aaf · 点赞 #ffe1e1/#ad0000",
                    style = AppTheme.typography.meta,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        GallerySection("5. TagPill（同文本恒同色）") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TagPillRow(
                    tags = listOf("战斗", "奇幻", "校园", "恋爱", "悬疑", "科幻", "日常", "治愈"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // 重复渲染同一个 tag，验证颜色稳定
                    TagPill("战斗")
                    TagPill("战斗")
                    TagPill("战斗")
                    Text(
                        text = "↑ 同一 tag 三连",
                        style = AppTheme.typography.meta,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterVertically),
                    )
                }
            }
        }

        GallerySection("6. OutlinedCapsuleButton") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedCapsuleButton(
                    text = "已收藏",
                    onClick = {},
                    icon = Icons.Filled.Star,
                )
                OutlinedCapsuleButton(
                    text = "下载",
                    onClick = {},
                    icon = Icons.Filled.Share,
                )
                OutlinedCapsuleButton(
                    text = "评论",
                    onClick = {},
                    icon = Icons.Filled.ThumbUp,
                )
            }
        }

        GallerySection("7. NovelCard") {
            Column(verticalArrangement = Arrangement.spacedBy(SpacingTokens.CardGap)) {
                NovelCard(
                    title = "我在东京当道士的那些年",
                    author = "青衣",
                    series = "阴阳师系列",
                    tags = listOf("都市", "灵异", "战斗"),
                    cover = {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(112.dp)
                                .background(
                                    Brush.linearGradient(
                                        listOf(scheme.primaryContainer, scheme.tertiaryContainer)
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "封面",
                                style = AppTheme.typography.meta,
                                color = scheme.onPrimaryContainer,
                            )
                        }
                    },
                    badges = {
                        RatingBadge("R-18")
                        WordCountBadge("486k")
                        LikeBadge("9.8k")
                    },
                )
                NovelCard(
                    title = "关于我转生变成史莱姆这档事",
                    author = "伏濑",
                    tags = listOf("异世界", "转生"),
                    cover = { CoverPlaceholder(Modifier.fillMaxWidth().height(112.dp)) },
                    badges = {
                        RatingBadge("R-18G")
                        AiBadge()
                        WordCountBadge("1.2M")
                    },
                )
            }
        }

        GallerySection("8. WaterfallCard") {
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingTokens.WaterfallGap)) {
                WaterfallCard(
                    title = "黄昏时的教室",
                    author = "雨宫",
                    rank = 1,
                    aspectRatio = 1.2f,
                    liked = true,
                    onLikeClick = {},
                    image = { WaterfallPlaceholder(1.2f) },
                    modifier = Modifier.weight(1f),
                )
                WaterfallCard(
                    title = "夏日祭的烟火",
                    author = "桐谷",
                    rank = 2,
                    aspectRatio = 0.75f,
                    onLikeClick = {},
                    image = { WaterfallPlaceholder(0.75f) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        GallerySection("9. FloatingNavBar") {
            // Gallery 里就地展示（不用底部吸附），方便同一屏截图
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.surfaceContainerLow)
                    .padding(4.dp),
            ) {
                GalleryNavBar(
                    selectedIndex = selectedNav,
                    onSelect = { selectedNav = it },
                )
            }
        }

        GallerySection("10. StateView") {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("loading", style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
                StateView(
                    state = StateViewState.Loading(rows = 2),
                    modifier = Modifier.height(240.dp),
                )
                HorizontalDivider(color = scheme.outlineVariant)
                Text("empty", style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
                StateView(
                    state = StateViewState.Empty(
                        title = "书架还是空的",
                        actionLabel = "导入书源",
                        icon = Icons.AutoMirrored.Filled.List,
                    ),
                )
                HorizontalDivider(color = scheme.outlineVariant)
                Text("error", style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
                StateView(
                    state = StateViewState.Error(
                        reason = "HTTP 403 · 规则 searchBook.url 被源站拒绝",
                    ),
                )
            }
        }

        GallerySection("11. 强调色 seed") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccentTokens.Presets.chunked(5).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { accent ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(48.dp),
                            ) {
                                Box(
                                    Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent.seed)
                                )
                                Text(
                                    text = accent.name,
                                    style = AppTheme.typography.badge,
                                    color = scheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }

        GallerySection("12. 语义色样板") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SwatchRow("primary / onPrimary", scheme.primary, scheme.onPrimary)
                SwatchRow("primaryContainer / on", scheme.primaryContainer, scheme.onPrimaryContainer)
                SwatchRow("secondaryContainer / on", scheme.secondaryContainer, scheme.onSecondaryContainer)
                SwatchRow("tertiary / onTertiary", scheme.tertiary, scheme.onTertiary)
                SwatchRow("surfaceContainer / on", scheme.surfaceContainer, scheme.onSurface)
                SwatchRow("outline / outlineVariant", scheme.outline, scheme.outlineVariant)
            }
        }
    }
}

@Composable
private fun GalleryNavBar(selectedIndex: Int, onSelect: (Int) -> Unit) {
    FloatingNavBar(
        items = listOf(
            NavItem("书架", Icons.Filled.Home),
            NavItem("书城", Icons.AutoMirrored.Filled.List),
            NavItem("Pixiv", Icons.Filled.Star),
            NavItem("搜索", Icons.Filled.Search),
            NavItem("设置", Icons.Filled.Settings),
        ),
        selectedIndex = selectedIndex,
        onSelect = onSelect,
    )
}

@Composable
private fun GallerySection(
    title: String,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = AppTheme.typography.cardTitle,
            color = scheme.primary,
        )
        content()
    }
}

@Composable
private fun SwatchRow(label: String, a: Color, b: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .size(width = 48.dp, height = 24.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(a)
        )
        Box(
            Modifier
                .size(width = 24.dp, height = 24.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(b)
        )
        Text(
            text = label,
            style = AppTheme.typography.meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun WaterfallPlaceholder(aspectRatio: Float) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .height((150 * aspectRatio).dp)
            .background(
                Brush.verticalGradient(
                    listOf(scheme.tertiaryContainer, scheme.primaryContainer)
                )
            ),
    )
}

private fun hexOf(color: Color): String =
    "#%06X".format(color.toArgb() and 0xFFFFFF)
