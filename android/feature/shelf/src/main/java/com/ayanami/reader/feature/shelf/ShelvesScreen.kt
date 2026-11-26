package com.ayanami.reader.feature.shelf

import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayanami.reader.core.pipeline.SourceChecker
import com.ayanami.reader.data.BookshelfStore
import com.ayanami.reader.ui.RecentReading
import com.ayanami.reader.ui.ReaderUiState
import com.ayanami.reader.ui.ReaderViewModel
import com.ayanami.reader.ui.clearReadingHistory
import com.ayanami.reader.ui.loadShelf
import com.ayanami.reader.ui.removeFromShelf
import com.ayanami.reader.ui.shelf
import com.ayanami.reader.ui.toggleShelfPin
import com.ayanami.reader.ui.components.BookCover
import com.ayanami.reader.ui.components.EmptyHint
import com.ayanami.reader.ui.components.ScreenHeader
import com.ayanami.reader.ui.components.StatusBarSpacer
import com.ayanami.reader.ui.theme.CardTint
import com.ayanami.reader.ui.theme.LocalReaderTokens
import com.ayanami.reader.ui.theme.PillIdleBg
import com.ayanami.reader.ui.theme.PillSelectedBg
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.IconButton

/**
 * 书架页 —— 收藏与阅读历史**分成两个 Tab**。
 *
 * ### 为什么必须分开（v0.8.0 的核心修复）
 *
 * v0.7.x 这一页只有「最近阅读」一个列表，数据来自 `progress.json`。
 * 后果是：
 * - 点进去看一眼的书就永久占着书架，用户没法只留想看的
 * - 「移出书架」只能靠删进度实现，等于移出即丢进度
 *
 * 现在：
 * - **收藏** Tab 读 `bookshelf.json`，只有用户点「加入书架」才进来
 * - **历史** Tab 读 `readingHistory.json`，自动写，可一键清空
 *
 * 两份存储互不写入，所以「清空历史不丢收藏」「移出书架不丢进度」都成立。
 */
@Composable
fun ShelvesScreen(
    vm: ReaderViewModel,
    state: ReaderUiState,
    onSearch: () -> Unit,
    onSources: () -> Unit,
    onMods: () -> Unit,
    /** 打开设置页。右上角齿轮，一进 App 就能摸到。 */
    onSettings: () -> Unit = {},
    onOpenRecent: (RecentReading) -> Unit = {},
    onOpenShelfItem: (BookshelfStore.ShelfItem) -> Unit = {}
) {
    val t = LocalReaderTokens.current
    val enabled = state.sources.count { it.bookSourceEnabled }
    val readable = state.checks.values.count { it.status == SourceChecker.UiStatus.READABLE }

    var tab by rememberSaveable { mutableStateOf(ShelfTab.SHELF) }
    var gridMode by rememberSaveable { mutableStateOf(true) }

    val shelf = vm.shelf
    val history = vm.recentReading

    Column(modifier = Modifier.fillMaxSize().background(t.background)) {
        StatusBarSpacer(4.dp)
        ScreenHeader(
            title = if (tab == ShelfTab.SHELF) "书架" else "阅读历史",
            trailing = {
                // 设置入口曾经完全丢失（底栏没有设置 Tab、书架也没有入口），
                // 用户根本打不开设置页和净化规则管理
                IconButton(onClick = onSettings) {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = "设置",
                        tint = t.textSecondary
                    )
                }
            },
            subtitle = when {
                state.sources.isEmpty() -> "还没有书源，先导入一个"
                tab == ShelfTab.SHELF -> "${shelf.count} 本收藏 · $enabled 个书源启用"
                else -> "${history.size} 条记录 · $readable 个抽样可读"
            }
        )

        // ---- 三个入口 ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            EntryCard(
                icon = Icons.Filled.Search,
                title = "搜索",
                desc = "跨源找书",
                modifier = Modifier.weight(1f),
                onClick = onSearch
            )
            EntryCard(
                icon = Icons.Filled.Menu,
                title = "书源",
                desc = "${state.sources.size} 条",
                modifier = Modifier.weight(1f),
                onClick = onSources
            )
            EntryCard(
                icon = Icons.Filled.Build,
                title = "MOD",
                desc = "${vm.mods.mods.size} 个",
                modifier = Modifier.weight(1f),
                onClick = onMods
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 两个 Tab ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            FilterPill(
                text = "收藏 ${shelf.count}",
                selected = tab == ShelfTab.SHELF,
                onClick = { tab = ShelfTab.SHELF }
            )
            FilterPill(
                text = "历史 ${history.size}",
                selected = tab == ShelfTab.HISTORY,
                onClick = { tab = ShelfTab.HISTORY }
            )
            Spacer(Modifier.weight(1f))
            if (tab == ShelfTab.SHELF) {
                // 网格/列表切换
                FilterPill(
                    text = if (gridMode) "网格" else "列表",
                    selected = false,
                    onClick = { gridMode = !gridMode }
                )
            } else if (history.isNotEmpty()) {
                FilterPill(
                    text = "清空",
                    selected = false,
                    onClick = { vm.clearReadingHistory() }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        when {
            state.sources.isEmpty() ->
                EmptyHint("点「书源」导入 Legado 格式的 JSON，\n或者装一个带 sources 的 MOD")

            tab == ShelfTab.SHELF ->
                ShelfContent(vm, shelf.items, shelf.loading, gridMode, onOpenShelfItem)

            else ->
                HistoryContent(history, onOpenRecent)
        }
    }
}

private enum class ShelfTab { SHELF, HISTORY }

// ---------------- 收藏 ----------------

@Composable
private fun ShelfContent(
    vm: ReaderViewModel,
    items: List<BookshelfStore.ShelfItem>,
    loading: Boolean,
    gridMode: Boolean,
    onOpen: (BookshelfStore.ShelfItem) -> Unit
) {
    val t = LocalReaderTokens.current

    when {
        loading -> EmptyHint("正在加载书架…")

        items.isEmpty() -> EmptyHint(
            "书架还是空的。\n\n在书籍详情页点「加入书架」，\n或搜索结果里长按收藏。\n\n" +
                "（读过的书会出现在「历史」里，不会自动进书架）"
        )

        gridMode -> LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 108.dp),
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            items(items, key = { it.bookUrl }) { item ->
                ShelfGridCell(
                    item = item,
                    onClick = { onOpen(item) },
                    onLongPress = { vm.removeFromShelf(item.bookUrl) },
                    onTogglePin = { vm.toggleShelfPin(item.bookUrl) }
                )
            }
        }

        else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(items, key = { it.bookUrl }) { item ->
                ShelfRow(
                    item = item,
                    onClick = { onOpen(item) },
                    onRemove = { vm.removeFromShelf(item.bookUrl) },
                    onTogglePin = { vm.toggleShelfPin(item.bookUrl) }
                )
            }
        }
    }
}

@Composable
private fun ShelfGridCell(
    item: BookshelfStore.ShelfItem,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onTogglePin: () -> Unit
) {
    val t = LocalReaderTokens.current
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box {
            BookCover(
                coverUrl = item.coverUrl,
                title = item.name,
                modifier = Modifier.fillMaxWidth().height(150.dp)
            )
            if (item.pinned) {
                // 置顶角标：不占操作空间，一眼能看出
                Text(
                    "置顶",
                    fontSize = 10.sp,
                    color = androidx.compose.ui.graphics.Color.White,
                    modifier = Modifier
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(t.primary)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.name.ifBlank { "未知书名" },
            fontSize = 13.sp,
            color = t.textPrimary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            progressLabel(item),
            fontSize = 11.sp,
            color = t.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        // 长按移出、点角标置顶：用两个小文字按钮，比长按菜单更容易发现
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (item.pinned) "取消置顶" else "置顶",
                fontSize = 10.sp,
                color = t.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onTogglePin)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "移出",
                fontSize = 10.sp,
                color = t.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onLongPress)
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun ShelfRow(
    item: BookshelfStore.ShelfItem,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    onTogglePin: () -> Unit
) {
    val t = LocalReaderTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookCover(
            coverUrl = item.coverUrl,
            title = item.name,
            width = 44.dp,
            height = 60.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.name.ifBlank { "未知书名" },
                fontSize = 15.sp,
                color = t.textPrimary,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                listOfNotNull(item.author.ifBlank { null }, progressLabel(item))
                    .joinToString(" · "),
                fontSize = 12.sp,
                color = t.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            if (item.pinned) "取消置顶" else "置顶",
            fontSize = 11.sp,
            color = t.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onTogglePin)
                .padding(horizontal = 5.dp, vertical = 3.dp)
        )
        Text(
            "移出",
            fontSize = 11.sp,
            color = t.textSecondary,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .clickable(onClick = onRemove)
                .padding(horizontal = 5.dp, vertical = 3.dp)
        )
    }
}

/** 书架条目的副标题：读到第几章。没读过就显示「未开始」。 */
private fun progressLabel(item: BookshelfStore.ShelfItem): String = when {
    item.readChapterIndex >= 0 && !item.lastChapter.isNullOrBlank() -> item.lastChapter!!
    item.readChapterIndex >= 0 -> "第 ${item.readChapterIndex + 1} 章"
    !item.lastChapter.isNullOrBlank() -> "最新：${item.lastChapter}"
    else -> "未开始"
}

// ---------------- 历史 ----------------

@Composable
private fun HistoryContent(
    history: List<RecentReading>,
    onOpen: (RecentReading) -> Unit
) {
    val t = LocalReaderTokens.current
    if (history.isEmpty()) {
        EmptyHint("还没有阅读记录。\n从「搜索」或「书城」找一本书开始读。")
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        items(history, key = { it.bookUrl }) { item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(item) }
                    .padding(horizontal = 22.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        item.bookName.ifBlank { "未知书名" },
                        fontSize = 15.sp,
                        color = t.textPrimary,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        listOfNotNull(
                            item.chapterTitle.ifBlank { null },
                            item.progressLabel.ifBlank { null }
                        ).joinToString(" · "),
                        fontSize = 12.sp,
                        color = t.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(item.timeLabel, fontSize = 11.sp, color = t.textSecondary)
            }
            DividerLine()
        }
    }
}

// ---------------- 小件 ----------------

@Composable
private fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit) {
    val t = LocalReaderTokens.current
    Text(
        text,
        fontSize = 12.sp,
        color = if (selected) t.primary else t.textSecondary,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) PillSelectedBg else PillIdleBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun DividerLine() {
    val t = LocalReaderTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .height(1.dp)
            .background(t.surface)
    )
}

@Composable
private fun EntryCard(
    icon: ImageVector,
    title: String,
    desc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val t = LocalReaderTokens.current
    Column(
        modifier = modifier
            .testTag("entry_$title")
            .clip(RoundedCornerShape(12.dp))
            .background(CardTint)
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp, horizontal = 12.dp)
    ) {
        Icon(icon, contentDescription = title, tint = t.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(7.dp))
        Text(title, fontSize = 13.sp, color = t.textPrimary, fontWeight = FontWeight.SemiBold)
        Text(desc, fontSize = 11.sp, color = t.textSecondary)
    }
}
