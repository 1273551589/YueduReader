package com.ayanami.reader.feature.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.CapsuleTabRow
import com.ayanami.reader.design.components.LocalNavBarAutoHide
import com.ayanami.reader.design.components.NavBarAutoHideState
import com.ayanami.reader.design.components.OutlinedCapsuleButton
import com.ayanami.reader.design.components.SearchBar
import com.ayanami.reader.design.components.StateView
import com.ayanami.reader.design.components.StateViewState
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.modsdk.HostServices
import com.ayanami.reader.modsdk.LocalHostContentController
import io.legado.app.help.glide.ImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * 阅读历史页（Part 3 §3.4 ① 的 ⏱ 入口）。
 *
 * ## 数据从哪来 —— R-LIB-1 的第一半
 * **只来自 `readRecord` 表**（[HistoryRepository] → `ReadRecordDao.allShow`）。
 * 页面里没有任何一处读 `books`（除了点击时反查 `bookUrl`，那是导航不是数据源）。
 *
 * 这一条决定了两个可观察行为，也就是 C6 的两张截图：
 * - 清空历史 → `books` 一行不动 → 书架照旧（清空按钮只调 `readRecordDao.clear()`）
 * - 移出书架 → `readRecord` 一行不动 → 本页照旧（Flow 只监听 `readRecord` 表）
 *
 * ## 结构
 * ```
 * [←] 阅读历史        [搜索] [清空]
 * (全部)(今天)(本周)(更早)              ← 按 lastRead 分桶，纯函数在 HistoryBuckets
 * 12 本 · 累计 3 小时 20 分钟            ← 真实 sum(readTime)
 * ┌──┐ 修真                            ← 封面来自 readRecord.coverUrl（含离架后的本地副本）
 * │cv│ 千幻冰云 · 楔子
 * └──┘ 阅读 4.6 秒 · 3 小时前
 * ```
 *
 * ## 为什么是页面内的「顶层覆盖」而不是新 tab / 新路由
 * 历史是**从书架进去的二级页面**（Part 3 §3.4① 的 ⏱ 在书架顶栏），不是底栏 tab。
 * 宿主 `HostScaffold` 只按注册表渲染 tab 的落地页，没有「压栈导航」——
 * 而宿主不在本步的白名单里（不能改）。所以在调用方（`ShelfScreen` / `SettingsModule`）
 * 用一个 `rememberSaveable` 布尔来「压栈」，本页自己带返回箭头与 [BackHandler]，
 * 行为与真正的导航页一致，且宿主一个字没动。
 *
 * @param onBack 返回上一层。调用方负责把「压栈」状态清掉。
 */
@Composable
internal fun HistoryScreen(
    services: HostServices,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val repository = remember { HistoryRepository() }
    // null = 还没收到第一帧。用 null 而不是 emptyList()，否则「还没有阅读记录」的空态
    // 会先闪一下再被真实数据替换 —— 看着像记录丢了。
    val loaded by repository.items().collectAsState(initial = null)
    val all = loaded.orEmpty()

    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val navAutoHide = LocalNavBarAutoHide.current

    var bucket by rememberSaveable { mutableStateOf(HistoryBucket.ALL) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var keyword by rememberSaveable { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    var menuTarget by remember { mutableStateOf<HistoryItem?>(null) }
    var missingBook by remember { mutableStateOf<HistoryItem?>(null) }

    // 「现在」每分钟走一次 —— 否则「3 分钟前」会一直停在进页面那一刻。
    // 用状态而不是每次现调 System.currentTimeMillis()：后者不会触发重组，文案永远不刷新。
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(RELATIVE_TIME_TICK_MS)
            now = System.currentTimeMillis()
        }
    }

    // 换胶囊 / 开关搜索 → 滚回顶部，并把底栏放回来
    LaunchedEffect(bucket, searching) {
        listState.animateScrollToItem(0)
        navAutoHide?.expand()
    }

    // 系统返回键 = 页面返回（不是退出 App）
    BackHandler(enabled = true) { onBack() }

    // 搜索在**真实的 readRecord 列表**上过滤（书名 / 作者），与 `ReadRecordDao.search` 同一口径。
    // 用内存过滤而不是每次击键跑一次 SQL：历史通常几十条，没有延迟也不会让输入框卡顿。
    val visible = remember(all, bucket, keyword, now) {
        val key = keyword.trim()
        val byKey = if (key.isEmpty()) all else all.filter {
            it.bookName.contains(key, ignoreCase = true) ||
                it.displayAuthor.contains(key, ignoreCase = true)
        }
        HistoryBuckets.sorted(HistoryBuckets.filter(byKey, bucket, now))
    }

    val tabLabels = remember { HistoryBuckets.tabs.map { it.label } }
    val selectedTabIndex = HistoryBuckets.tabs.indexOf(bucket).coerceAtLeast(0)

    Column(modifier = modifier.fillMaxSize()) {
        HistoryTopBar(
            searching = searching,
            onBack = onBack,
            onToggleSearch = {
                searching = !searching
                if (!searching) keyword = ""
            },
            onClear = { confirmClear = true },
            clearEnabled = all.isNotEmpty(),
        )

        if (searching) {
            SearchBar(
                keyword = keyword,
                onKeywordChange = { keyword = it },
                placeholder = "搜索书名或作者",
                onClear = { keyword = "" },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        CapsuleTabRow(
            tabs = tabLabels,
            selectedIndex = selectedTabIndex,
            onSelect = { index -> HistoryBuckets.tabs.getOrNull(index)?.let { bucket = it } },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        // 汇总：真实 sum(readTime)。空列表时不显示（不显示「共 0 本」噪音）
        HistoryText.summary(all)?.let { summary ->
            Text(
                text = summary,
                style = AppTheme.typography.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        when {
            // 第一帧还没到 → 骨架屏（不是空白，也不是「还没有记录」）
            loaded == null -> StateView(
                state = StateViewState.Loading(rows = 3),
                modifier = Modifier.padding(16.dp),
            )

            // 真的没有任何记录
            all.isEmpty() -> StateView(
                state = StateViewState.Empty(
                    title = "还没有阅读记录",
                    actionLabel = "去书架翻一本",
                    icon = HistoryIcons.History,
                ),
                onAction = onBack,
                modifier = Modifier.padding(top = 48.dp),
            )

            // 有数据但当前胶囊 / 关键词下没有
            visible.isEmpty() -> StateView(
                state = StateViewState.Empty(
                    title = if (keyword.isNotBlank()) {
                        "没有匹配「$keyword」的记录"
                    } else {
                        "这个时间段没有记录"
                    },
                    actionLabel = if (keyword.isNotBlank()) "清除关键词" else "看全部",
                    icon = HistoryIcons.Search,
                ),
                onAction = {
                    if (keyword.isNotBlank()) keyword = "" else bucket = HistoryBucket.ALL
                },
                modifier = Modifier.padding(top = 48.dp),
            )

            else -> HistoryList(
                items = visible,
                now = now,
                listState = listState,
                navAutoHide = navAutoHide,
                onOpen = { item ->
                    scope.launch {
                        val resolved = repository.resolveBookUrl(item)
                        if (resolved == null) {
                            // 书在 books 表里已经不存在（不是移出书架 —— 那只是打标记）。
                            // 诚实退回「按书名搜索」，绝不拿假 bookUrl 去开阅读器。
                            missingBook = item
                        } else {
                            // 定位到记录里的章节：index >= 0 才传，否则交给引擎的「继续上次进度」
                            services.openReader(
                                bookUrl = resolved.bookUrl,
                                chapterIndex = item.lastChapterIndex.takeIf { it >= 0 },
                            )
                        }
                    }
                },
                onLongPress = { menuTarget = it },
            )
        }
    }

    // ---------------- 清空确认（C6①） ----------------
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空阅读记录？") },
            text = {
                Text(
                    "只删除阅读历史（${all.size} 条），" +
                        "**不会**动书架上的书、阅读进度和书源。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClear = false
                        scope.launch { repository.clearAll() }
                    },
                ) { Text("清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            },
        )
    }

    // ---------------- 单条长按菜单 ----------------
    menuTarget?.let { target ->
        DropdownMenu(expanded = true, onDismissRequest = { menuTarget = null }) {
            Text(
                text = target.bookName,
                style = AppTheme.typography.meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("继续阅读") },
                onClick = {
                    menuTarget = null
                    scope.launch {
                        val resolved = repository.resolveBookUrl(target)
                        if (resolved == null) missingBook = target
                        else services.openReader(
                            resolved.bookUrl,
                            target.lastChapterIndex.takeIf { it >= 0 },
                        )
                    }
                },
            )
            DropdownMenuItem(
                text = { Text("删除这条记录") },
                onClick = {
                    menuTarget = null
                    // 只删 readRecord，不碰 books —— 这是 R-LIB-1 的单条版本
                    scope.launch { repository.delete(target) }
                },
            )
        }
    }

    // ---------------- 书已不在库时的诚实退路 ----------------
    missingBook?.let { target ->
        AlertDialog(
            onDismissRequest = { missingBook = null },
            title = { Text("这本书已不在本地") },
            text = {
                Text(
                    "《${target.bookName}》的书籍记录已被删除（不是移出书架），" +
                        "打开阅读器会失败。可以按书名重新搜索书源。",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        missingBook = null
                        services.openLegadoActivity(
                            SEARCH_ACTIVITY,
                            android.os.Bundle().apply { putString("key", target.bookName) },
                        )
                    },
                ) { Text("搜索这本书") }
            },
            dismissButton = {
                TextButton(onClick = { missingBook = null }) { Text("取消") }
            },
        )
    }
}

// ---------------------------------------------------------------- 顶栏

@Composable
private fun HistoryTopBar(
    searching: Boolean,
    clearEnabled: Boolean,
    onBack: () -> Unit,
    onToggleSearch: () -> Unit,
    onClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = HistoryIcons.ArrowBack,
                contentDescription = "返回",
                tint = scheme.onSurfaceVariant,
            )
        }
        Text(
            text = "阅读历史",
            style = AppTheme.typography.sectionTitle,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onToggleSearch) {
            Icon(
                imageVector = if (searching) HistoryIcons.Close else HistoryIcons.Search,
                contentDescription = if (searching) "关闭搜索" else "搜索历史",
                tint = scheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onClear, enabled = clearEnabled) {
            Icon(
                imageVector = HistoryIcons.Delete,
                contentDescription = "清空阅读记录",
                // 没有记录时置灰但仍存在（不是假开关：它有 enabled 语义）
                tint = if (clearEnabled) scheme.error else scheme.outlineVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- 列表

@Composable
private fun HistoryList(
    items: List<HistoryItem>,
    now: Long,
    listState: androidx.compose.foundation.lazy.LazyListState,
    navAutoHide: NavBarAutoHideState?,
    onOpen: (HistoryItem) -> Unit,
    onLongPress: (HistoryItem) -> Unit,
) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(navBarScrollConnection(navAutoHide))
            .semantics { contentDescription = "阅读历史，共 ${items.size} 条" },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items, key = { "${it.bookName}\u0000${it.author}" }) { item ->
            HistoryRow(item = item, now = now, onOpen = onOpen, onLongPress = onLongPress)
        }
    }
}

@Composable
private fun HistoryRow(
    item: HistoryItem,
    now: Long,
    onOpen: (HistoryItem) -> Unit,
    onLongPress: (HistoryItem) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = { onOpen(item) }, onLongClick = { onLongPress(item) })
            .semantics(mergeDescendants = true) {
                contentDescription =
                    "${item.bookName}，${HistoryText.subtitle(item)}，${HistoryText.progress(item, now)}"
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(width = 64.dp, height = 86.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(scheme.surfaceVariant),
        ) {
            HistoryCover(
                url = item.coverUrl,
                name = item.bookName,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.bookName,
                style = AppTheme.typography.cardTitle,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = HistoryText.subtitle(item),
                style = AppTheme.typography.author,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = HistoryText.progress(item, now),
                style = AppTheme.typography.meta,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- 封面

/**
 * 封面：直接复用引擎的 `ImageLoader`（Glide）。
 *
 * 历史记录的 `coverUrl` 可能是
 * 1. 远程 URL（书还在、封面没缓存）
 * 2. `readRecordCovers/…cover` 的**本地副本**（书移出书架时引擎存下的，见
 *    `ReadRecordCoverCache`）—— 这条正是「离架后历史还能显示封面」的原因
 *
 * 两种 `ImageLoader.load` 都认（`isAbsUrl` / 本地文件分支）。**只调用，不改引擎。**
 */
@Composable
private fun HistoryCover(url: String?, name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(url) {
        bitmap = null
        if (url.isNullOrBlank()) return@LaunchedEffect
        val future = runCatching { ImageLoader.load(context, url).submit() }.getOrNull()
            ?: return@LaunchedEffect
        val drawable = withContext(Dispatchers.IO) { runCatching { future.get() }.getOrNull() }
        bitmap = drawable?.let { runCatching { it.toBitmap().asImageBitmap() }.getOrNull() }
    }

    val bmp = bitmap
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier,
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = name.take(1),
                style = AppTheme.typography.sectionTitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun android.graphics.drawable.Drawable.toBitmap(): android.graphics.Bitmap {
    if (this is android.graphics.drawable.BitmapDrawable) {
        bitmap?.let { return it }
    }
    val w = intrinsicWidth.coerceAtLeast(1)
    val h = intrinsicHeight.coerceAtLeast(1)
    val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
    val canvas = android.graphics.Canvas(bmp)
    setBounds(0, 0, canvas.width, canvas.height)
    draw(canvas)
    return bmp
}

// ---------------------------------------------------------------- 滚动 → 底栏

/**
 * 与 `ShelfScreen` 同一套「只观察不消费」的桥：
 * 返回 `Offset.Zero`，列表照常滚，底栏同时收。
 */
private fun navBarScrollConnection(state: NavBarAutoHideState?): NestedScrollConnection =
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            state?.onScroll(available.y)
            return Offset.Zero
        }
    }

private const val RELATIVE_TIME_TICK_MS = 60_000L

/** 引擎的搜索页（书不在库时按书名重搜）。全限定名已核对 manifest:246。 */
private const val SEARCH_ACTIVITY = "io.legado.app.ui.book.search.SearchActivity"

