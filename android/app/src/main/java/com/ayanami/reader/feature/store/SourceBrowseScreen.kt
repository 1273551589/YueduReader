package com.ayanami.reader.feature.store

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import kotlinx.coroutines.launch

/**
 * Legado 式「按源浏览」三级页面。
 *
 * ```
 * 源列表（成书源 / 爱丽丝书屋 / PO18全书 …）
 *   └─ 点源 → 分类页（玄幻 / 都市 / 穿越 …）
 *        └─ 点分类 → 书列表（封面 + 书名 + 作者 + 简介）
 * ```
 *
 * ## 为什么不用「聚合到一个界面」
 * 业主实测后指出：Legado 里这些源明明能出书，聚合界面却看不到。
 * 原因有二：① 聚合会去重，单源独有的书被吃掉；② 某个源坏了会被合并掩盖。
 * 按源浏览则**每个源的状态都可见**。
 *
 * ## R18 开关
 * 关掉时**成人源整个不出现**（R-CLS-4：不许泄露）。
 */
@Composable
internal fun SourceBrowseScreen(
    engine: SourceBrowseEngine,
    r18Enabled: Boolean,
    onOpenBook: (SearchBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 三级状态：null = 在源列表；非 null = 在该源的分类页
    var openedSource by remember { mutableStateOf<SourceBrowseEngine.SourceEntry?>(null) }
    var openedCategory by remember { mutableStateOf<SourceBrowseEngine.CategoryEntry?>(null) }

    val cat = openedCategory
    val src = openedSource
    when {
        src == null -> SourceListLevel(
            engine = engine,
            r18Enabled = r18Enabled,
            onPick = { openedSource = it },
            modifier = modifier,
        )
        cat == null -> CategoryLevel(
            engine = engine,
            source = src,
            onBack = { openedSource = null },
            onPick = { openedCategory = it },
            modifier = modifier,
        )
        else -> BookListLevel(
            engine = engine,
            source = src,
            category = cat,
            onBack = { openedCategory = null },
            onOpenBook = onOpenBook,
            modifier = modifier,
        )
    }
}

// ---------- 第 1 级：源列表 ----------

@Composable
private fun SourceListLevel(
    engine: SourceBrowseEngine,
    r18Enabled: Boolean,
    onPick: (SourceBrowseEngine.SourceEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val entries = remember { mutableStateListOf<SourceBrowseEngine.SourceEntry>() }
    var loading by remember { mutableStateOf(true) }
    var probed by remember { mutableStateOf(0) }
    var total by remember { mutableStateOf(0) }

    LaunchedEffect(r18Enabled) {
        loading = true
        val all = engine.allSources()
        // R-CLS-4：R18 关闭时，成人分组/成人书名的源整个不展示
        val visible = if (r18Enabled) all else all.filter { e ->
            !isR18SourceName(e.sourceName) && !isR18Group(e.group)
        }
        entries.clear()
        entries.addAll(visible)
        total = visible.size
        probed = 0
        loading = false
        // 逐个探测（并发 4），先到先显示
        engine.probeAll(visible) { updated ->
            val idx = entries.indexOfFirst { it.sourceUrl == updated.sourceUrl }
            if (idx >= 0) entries[idx] = updated else entries.add(updated)
            probed++
        }
    }

    Column(modifier.fillMaxSize()) {
        LevelHeader(
            title = "书源",
            subtitle = if (loading) "读取中…" else "$total 个源 · 已探测 $probed",
        )
        if (loading) {
            CenterLoading()
            return@Column
        }
        LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(entries, key = { it.sourceUrl }) { entry ->
                SourceRow(entry = entry, onClick = { onPick(entry) })
            }
        }
    }
}

@Composable
private fun SourceRow(
    entry: SourceBrowseEngine.SourceEntry,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val broken = entry.brokenReason != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.sourceName,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (broken) scheme.onSurfaceVariant else scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val hint = when {
                entry.categoryCount < 0 -> "探测中…"
                broken -> entry.brokenReason.orEmpty()
                else -> "${entry.categoryCount} 个分类"
            }
            if (hint.isNotBlank()) {
                Text(
                    text = hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Text(
            text = "›",
            style = MaterialTheme.typography.titleLarge,
            color = scheme.onSurfaceVariant,
        )
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
}

// ---------- 第 2 级：分类 ----------

@Composable
private fun CategoryLevel(
    engine: SourceBrowseEngine,
    source: SourceBrowseEngine.SourceEntry,
    onBack: () -> Unit,
    onPick: (SourceBrowseEngine.CategoryEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    var cats by remember { mutableStateOf<List<SourceBrowseEngine.CategoryEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(source.sourceUrl) {
        loading = true
        cats = engine.categories(source.sourceUrl)
        loading = false
    }

    Column(modifier.fillMaxSize()) {
        LevelHeader(title = source.sourceName, subtitle = "选分类", onBack = onBack)
        if (loading) {
            CenterLoading()
            return@Column
        }
        if (cats.isEmpty()) {
            EmptyHint("这个源读不到分类。可能源已失效。")
            return@Column
        }
        // 截图里就是这种「胶囊」流式排布
        LazyColumn(contentPadding = PaddingValues(16.dp)) {
            item {
                FlowCapsules(items = cats.map { it.title }) { i -> onPick(cats[i]) }
            }
        }
    }
}

/** 胶囊流式布局（模拟 Legado 的分类选择）。 */
@Composable
private fun FlowCapsules(items: List<String>, onClick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // Compose 没有内置 FlowRow 的稳定版依赖保证，用一个简单的分行算法
    val rows = remember(items) { chunkByWidth(items, perRow = 4) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { idx ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(scheme.surfaceVariant)
                            .clickable { onClick(idx) }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                    ) {
                        Text(
                            text = items[idx],
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

private fun chunkByWidth(items: List<String>, perRow: Int): List<List<Int>> {
    val out = ArrayList<List<Int>>()
    var i = 0
    while (i < items.size) {
        out.add((i until minOf(i + perRow, items.size)).toList())
        i += perRow
    }
    return out
}

// ---------- 第 3 级：书列表 ----------

@Composable
private fun BookListLevel(
    engine: SourceBrowseEngine,
    source: SourceBrowseEngine.SourceEntry,
    category: SourceBrowseEngine.CategoryEntry,
    onBack: () -> Unit,
    onOpenBook: (SearchBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    val books = remember { mutableStateListOf<SearchBook>() }
    var page by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    suspend fun loadNext() {
        if (loading || end) return
        loading = true
        val next = page + 1
        val got = engine.page(source.sourceUrl, category.url, next)
        if (got.isEmpty()) {
            end = true
        } else {
            books.addAll(got)
            page = next
        }
        loading = false
    }

    LaunchedEffect(category.url) {
        books.clear(); page = 0; end = false
        loadNext()
    }

    // 滚到底自动翻页（R-STR-5 渐进加载）
    LaunchedEffect(listState) {
        snapshotFlow {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= books.size - 3
        }.collect { near -> if (near) loadNext() }
    }

    Column(modifier.fillMaxSize()) {
        LevelHeader(
            title = category.title,
            subtitle = "${source.sourceName} · 已加载 ${books.size} 本",
            onBack = onBack,
        )
        LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
            items(books) { book ->
                BookRow(book = book, onClick = { onOpenBook(book) })
            }
            if (loading) {
                item { CenterLoading(height = 64.dp) }
            }
            if (end && books.isNotEmpty()) {
                item {
                    Text(
                        text = "— 没有更多了 —",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
            if (end && books.isEmpty()) {
                item { EmptyHint("这个分类没解析到书。源规则可能已失效。") }
            }
        }
    }
}

@Composable
private fun BookRow(book: SearchBook, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        // 封面位（不加载网络图，先用色块占位 —— 书店图省流量、也不会因图挂掉而白屏）
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 76.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(scheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = book.name.take(1),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = book.name,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.author.isNotBlank()) {
                Text(
                    text = "作者：${book.author}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            if (!book.intro.isNullOrBlank()) {
                Text(
                    text = "简介：${book.intro}",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.3f))
}

// ---------- 共用小组件 ----------

@Composable
private fun LevelHeader(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (onBack != null) 4.dp else 18.dp, end = 18.dp, top = 10.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Text(
                    text = "‹",
                    style = MaterialTheme.typography.headlineMedium,
                    color = scheme.onSurface,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun CenterLoading(height: androidx.compose.ui.unit.Dp = 200.dp) {
    Box(
        modifier = Modifier.fillMaxWidth().height(height),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp))
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ---------- R18 判定用的小工具 ----------

/**
 * 源名里带这些标记 → 视为成人源。
 * R18 关闭时整个源不展示（R-CLS-4：不许泄露）。
 */
private fun isR18SourceName(name: String): Boolean {
    val n = name.lowercase()
    return n.contains("🔞") || n.contains("r18") || n.contains("18禁") ||
        n.contains("成人") || n.contains("po18") || n.contains("黄")
}

private fun isR18Group(group: String?): Boolean {
    val g = group.orEmpty().lowercase()
    return g.contains("🔞") || g.contains("r18") || g.contains("18禁") || g.contains("成人")
}
