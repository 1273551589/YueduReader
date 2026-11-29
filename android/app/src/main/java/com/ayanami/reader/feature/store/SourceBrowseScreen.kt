package com.ayanami.reader.feature.store

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.util.Log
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
    /** R18 三态（R-CLS-4）：Hidden / Blurred / Shown */
    adultMode: R18DisplayMode = if (r18Enabled) R18DisplayMode.Shown else R18DisplayMode.Hidden,
    modifier: Modifier = Modifier,
) {
    // 分类器：复用引擎已加载的词典（不重复读 assets）
    val classifier = remember { BookClassifier(engine.lexiconForUi()) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val snapshotCache = remember { StoreSnapshotCache(context) }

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
            classifier = classifier,
            r18Enabled = r18Enabled,
            snapshotCache = snapshotCache,
            adultMode = adultMode,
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
    classifier: BookClassifier,
    r18Enabled: Boolean,
    snapshotCache: StoreSnapshotCache,
    adultMode: R18DisplayMode = R18DisplayMode.Shown,
    modifier: Modifier = Modifier,
) {
    val raw = remember { mutableStateListOf<SearchBook>() }
    var page by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var end by remember { mutableStateOf(false) }
    // 筛选状态跨页面切换保留（R-STR-6「state persisted」）。
    // 用普通 remember 而不是 rememberSaveable：StoreFilterState 里
    // 都是可空 String + enum，saveable 需要自定义 Saver，收益（进程死亡恢复）
    // 小于复杂度成本。切 tab 时 LazyColumn 的 remember 会保留。
    var filter by remember { mutableStateOf(StoreFilterState()) }
    val listState = rememberLazyListState()
    // R-STR-7：滚动折叠
    val collapse = remember { FilterCollapseState() }
    val nestedConnection = remember { filterCollapseConnection(collapse) }

    suspend fun loadNext() {
        if (loading || end) return
        loading = true
        val next = page + 1
        val got = engine.page(source.sourceUrl, category.url, next)
        if (got.isEmpty()) {
            end = true
        } else {
            raw.addAll(got)
            page = next
            // 第 1 页落盘（R-STR-8 的快照只存首页就够，避免文件过大）
            if (next == 1) {
                runCatching {
                    snapshotCache.write(
                        sourceUrl = source.sourceUrl,
                        categoryUrl = category.url,
                        r18Enabled = r18Enabled,
                        books = got.map { b ->
                            StoreSnapshotCache.CachedBook(
                                name = b.name,
                                author = b.author,
                                bookUrl = b.bookUrl,
                                origin = b.origin,
                                originName = b.originName,
                                // ★ 必须带 sourceGroup（R18 判定依赖它）
                                sourceGroup = source.group,
                                coverUrl = b.coverUrl,
                                intro = b.intro,
                                kind = b.kind,
                                // 引擎在 BookList.kt:242 填的是 text 版全书字数（「12.5万字」）
                                chapterWordCountText = b.wordCount,
                            )
                        },
                    )
                }
            }
        }
        loading = false
    }

    // R-STR-8：先读快照做首屏（30 分钟有效），再静默刷新。
    // R18 关闭时缓存层会拒绝「R18 打开时写的快照」，所以这里不需要再判断。
    LaunchedEffect(category.url, r18Enabled) {
        raw.clear(); page = 0; end = false

        val snap = runCatching {
            snapshotCache.read(source.sourceUrl, category.url, r18Enabled)
        }.getOrNull()
        if (snap != null && snap.books.isNotEmpty()) {
            // 用快照立刻渲染（陈旧数据也比白屏好）
            raw.addAll(snap.books.map { it.toSearchBook() })
            Log.d("BookList", "[SNAPSHOT] 首屏用快照 ${snap.books.size} 本 fresh=${snap.isFresh()}")
        }
        // 静默刷新：从第 1 页重新拉
        loadNext()
    }

    // 滚到底自动翻页（R-STR-5 渐进加载）
    LaunchedEffect(listState) {
        snapshotFlow {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= raw.size - 3
        }.collect { near -> if (near) loadNext() }
    }

    // SearchBook → FilterableBook（分类用 BookClassifier 现算）
    val filterable = remember(raw.toList(), r18Enabled) {
        raw.map { b ->
            // 成人判定：分类名里带「成人」等字样，或书名/简介命中成人词
            val adult = isAdultCategory(category.title) || engine.isAdultBook(b)
            FilterableBook(
                name = b.name,
                author = b.author,
                mainCategory = classifier.classify(b.kind, b.name, b.intro).categoryId,
                isAdult = adult,
                sourceUrl = b.origin,
                // ⚠️ SearchBook.time 是**抓取时刻**，不是源给的更新时间
                // （引擎的 BookList.getSearchItem 没传 ruleUpdateTime）。
                // 所以「最近更新」排序在这里不可用 —— 见下方 hint。
                updatedText = null,
                wordCountText = b.wordCount,
                bookUrl = b.bookUrl,
            )
        }
    }

    val shown = remember(filterable, filter, r18Enabled) {
        StoreFiltering.apply(filterable, filter, r18Enabled)
    }

    // R-STR-6：整批缺该字段时给提示
    val sortHint = remember(shown, filter.sort) {
        when (filter.sort) {
            StoreFilterState.StoreSort.RecentlyUpdated ->
                if (StoreFiltering.allMissing(shown, "time")) {
                    "这些书源没提供更新时间，无法按时间排序"
                } else null
            StoreFilterState.StoreSort.WordCountDesc,
            StoreFilterState.StoreSort.WordCountAsc ->
                if (StoreFiltering.allMissing(shown, "wordCount")) {
                    "这些书源没提供字数，无法按字数排序"
                } else null
            StoreFilterState.StoreSort.Default -> null
        }
    }

    val categoryOptions = remember { StoreLexicon.MAIN_ORDER.map { it to labelOfCategory(it) } }
    // 单源页面里「源」筛选没有意义（只有这一个源），传空
    val sourceOptions = remember { emptyList<Pair<String, String>>() }

    Column(modifier.fillMaxSize()) {
        LevelHeader(
            title = category.title,
            subtitle = "${source.sourceName} · 共 ${raw.size} 本",
            onBack = onBack,
        )

        // R-STR-7：收起时只留一行摘要；展开时显示完整筛选栏。
        // 摘要行**始终可见**（收起状态下它就是唯一入口）。
        FilterSummaryLine(
            filter = filter,
            collapsed = collapse.collapsed,
            totalCount = shown.size,
            onToggle = { collapse.toggle() },
        )

        AnimatedVisibility(
            visible = !collapse.collapsed,
            enter = expandVertically(tween(180)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(180)) + fadeOut(tween(120)),
        ) {
            StoreFilterBar(
                filter = filter,
                onChange = {
                    filter = it
                    // 用户正在改筛选 → 保持展开，让他看到效果
                    collapse.expandForInteraction()
                },
                categories = categoryOptions,
                sources = sourceOptions,
                r18Enabled = r18Enabled,
                totalCount = shown.size,
                hint = sortHint,
            )
        }

        LazyColumn(
            state = listState,
            // weight(1f) 必须加：Column 里的 LazyColumn 不给权重时高度按内容算，
            // 内容超出屏幕的部分被父容器裁掉，**列表看起来不能滚**。
            modifier = Modifier.weight(1f).nestedScroll(nestedConnection),
            contentPadding = PaddingValues(vertical = 8.dp),
        ) {
            items(shown, key = { it.bookUrl }) { fb ->
                val book = raw.firstOrNull { it.bookUrl == fb.bookUrl }
                if (book != null) {
                    BookRow(
                        book = book,
                        onClick = { onOpenBook(book) },
                        adultMode = adultMode,
                        isAdult = fb.isAdult,
                    )
                }
            }
            if (loading) {
                item { CenterLoading(height = 64.dp) }
            }
            if (end && shown.isNotEmpty()) {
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
            if (end && raw.isEmpty()) {
                item { EmptyHint("这个分类没解析到书。源规则可能已失效。") }
            }
        }
    }
}

/** 快照里的书还原成 SearchBook（供列表渲染）。 */
private fun StoreSnapshotCache.CachedBook.toSearchBook(): SearchBook = SearchBook(
    name = name,
    author = author,
    bookUrl = bookUrl,
    origin = origin,
    originName = originName,
    coverUrl = coverUrl,
    intro = intro,
    kind = kind,
    chapterWordCountText = chapterWordCountText,
)

/** 分类名里带这些字样时整类视为成人。 */
private fun isAdultCategory(title: String): Boolean {
    val t = title.lowercase()
    return t.contains("成人") || t.contains("r18") || t.contains("18禁") ||
        t.contains("情色") || t.contains("🔞")
}

/** 分类 id → 中文标签（UI 用）。 */
private fun labelOfCategory(id: String): String = when (id) {
    "fantasy" -> "玄幻"
    "wuxia-xianxia" -> "武侠仙侠"
    "urban-romance" -> "都市言情"
    "sci-fi-apocalypse" -> "科幻末世"
    "mystery-supernatural" -> "悬疑灵异"
    "history-military" -> "历史军事"
    "light-novel" -> "轻小说"
    "gaming" -> "游戏"
    "fan-fiction" -> "同人"
    else -> "其他"
}

@Composable
private fun BookRow(
    book: SearchBook,
    onClick: () -> Unit,
    /** R18 三态（R-CLS-4）：Blurred 时成人书的封面/简介打码 */
    adultMode: R18DisplayMode = R18DisplayMode.Shown,
    isAdult: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    // 只有「成人书 + 模糊态」才打码；正常书永远完整显示
    val blurred = isAdult && adultMode == R18DisplayMode.Blurred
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
                .background(if (blurred) scheme.outlineVariant else scheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (blurred) "18" else book.name.take(1),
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
            if (blurred) {
                Text(
                    text = "成人内容，已模糊（点开可看）",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.outline,
                    maxLines = 1,
                )
            } else if (!book.intro.isNullOrBlank()) {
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
