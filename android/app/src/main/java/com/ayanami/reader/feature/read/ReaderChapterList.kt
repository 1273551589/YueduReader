package com.ayanami.reader.feature.read

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.CapsuleTabRow
import com.ayanami.reader.design.theme.AppTheme

/**
 * 目录页（Part 3 §3.4 ⑧ 的「目录」入口）。
 *
 * ## 为什么自己画而不跳 `TocActivity`
 * 规格 R-RDR-1 要求菜单/面板用 Compose 重写。`io.legado.app.ui.book.toc.TocActivity`
 * 是引擎的 XML + RecyclerView，样式改不动。
 *
 * ## 与引擎目录的差异（如实登记）
 * 引擎 `TocActivity` 有：分组、书签页、字数、更新时间、TXT 规则调试等。
 * 本页只做**阅读器内跳章**这个最小闭环：列表 + 当前章高亮 + 搜索 + 正逆序。
 * 那部分留作后续（见证据的未达成清单）。
 */
internal data class ChapterItem(
    val index: Int,
    val title: String,
    val isCurrent: Boolean,
)

@Composable
internal fun ReaderChapterList(
    chapters: List<ChapterItem>,
    textColor: Long,
    bgColor: Long,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fg = ReaderMenuColors.content(textColor)
    val barBg = ReaderMenuColors.bar(bgColor)

    var keyword by remember { mutableStateOf("") }
    var reversed by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val visible = remember(chapters, keyword, reversed) {
        val filtered = if (keyword.isBlank()) {
            chapters
        } else {
            chapters.filter { it.title.contains(keyword.trim(), ignoreCase = true) }
        }
        if (reversed) filtered.reversed() else filtered
    }

    // 打开时滚到当前章，省得用户自己找
    LaunchedEffect(chapters, reversed) {
        val idx = visible.indexOfFirst { it.isCurrent }
        if (idx >= 0) listState.scrollToItem(idx.coerceAtLeast(0))
    }

    Surface(
        modifier = modifier.fillMaxWidth().fillMaxHeight(0.92f),
        color = barBg,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            // ---------- 顶栏 ----------
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "‹",
                    style = AppTheme.typography.sectionTitle,
                    color = fg,
                    modifier = Modifier
                        .size(48.dp)
                        .clickable(onClick = onDismiss)
                        .padding(start = 12.dp),
                )
                Text(
                    text = "目录（${chapters.size}）",
                    style = AppTheme.typography.sectionTitle,
                    color = fg,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                Text(
                    text = if (reversed) "正序" else "逆序",
                    style = AppTheme.typography.meta,
                    color = fg,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable { reversed = !reversed }
                        .padding(horizontal = 12.dp, vertical = 14.dp),
                )
            }

            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                singleLine = true,
                placeholder = { Text("搜索章节标题") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))

            if (visible.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = if (chapters.isEmpty()) "这本书还没有目录" else "没有匹配的章节",
                        style = AppTheme.typography.cardTitle,
                        color = fg,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (chapters.isEmpty()) {
                            "可能是书源还没解析出目录，回书架重新打开试试。"
                        } else {
                            "换个关键词试试。"
                        },
                        style = AppTheme.typography.meta,
                        color = fg.copy(alpha = 0.6f),
                    )
                }
                return@Column
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            ) {
                items(visible, key = { it.index }) { item ->
                    ChapterRow(item, fg, onClick = { onSelect(item.index) })
                }
            }
        }
    }
}

@Composable
private fun ChapterRow(item: ChapterItem, fg: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 当前章：左侧一条强调条 + 加粗，比只改颜色更醒目
        Box(
            modifier = Modifier
                .size(width = 3.dp, height = 18.dp)
                .background(if (item.isCurrent) fg else androidx.compose.ui.graphics.Color.Transparent),
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = "${item.index + 1}",
            style = AppTheme.typography.meta,
            color = fg.copy(alpha = if (item.isCurrent) 1f else 0.5f),
            modifier = Modifier.size(width = 34.dp, height = 20.dp),
        )
        Text(
            text = item.title,
            style = if (item.isCurrent) AppTheme.typography.cardTitle else AppTheme.typography.meta,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (item.isCurrent) {
            Text("阅读中", style = AppTheme.typography.badge, color = fg.copy(alpha = 0.8f))
        }
    }
}
