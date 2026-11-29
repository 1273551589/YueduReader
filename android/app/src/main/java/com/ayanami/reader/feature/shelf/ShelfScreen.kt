package com.ayanami.reader.feature.shelf

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.CapsuleTabRow
import com.ayanami.reader.feature.history.HistoryScreen
import com.ayanami.reader.design.components.LocalNavBarAutoHide
import com.ayanami.reader.design.components.NavBarAutoHideState
import com.ayanami.reader.design.components.StateView
import com.ayanami.reader.design.components.StateViewState
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.modsdk.HostServices
import com.ayanami.reader.modsdk.LocalHostContentController
import io.legado.app.help.glide.ImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书架页 —— 本项目的**第一个真正的产品页面**（M0-S6a）。
 *
 * ## 数据从哪来（C1 的核心）
 * 全部来自真实 Room：`ShelfRepository` → `appDb.bookDao.flowAll()` /
 * `appDb.bookGroupDao.flowAll()`。**没有任何 mock / 硬编码书名**。
 * 装机上书架里是「修真 / 千幻冰云」一本，本页就必须显示这一本。
 *
 * ## 结构（Part 3 §3.4 ①）
 * ```
 * 书架                     [搜索][历史][更多]
 * (全部)(最近)(本地)…                        ← CapsuleTabRow，真实读 book_groups
 * [网格][列表]                                ← rememberSaveable 保存选择
 * ┌──┐┌──┐┌──┐                               ← LazyVerticalGrid，3 列
 * ```
 *
 * ## 底栏自动隐藏（DEV-019）
 * 内容区通过 [LocalNavBarAutoHide] **上报**滚动增量，宿主据此收起 / 展开底栏。
 * 本页不直接碰 `FloatingNavBar` —— 模块不该认识宿主（R-ARC-2）。
 * 通道为 `null`（模块单独预览 / 单测）时，`?.onScroll(...)` 自然变成空操作。
 */
@Composable
internal fun ShelfScreen(
    services: HostServices,
    modifier: Modifier = Modifier,
) {
    // 历史页是书架的**二级页**（Part 3 §3.4 ①：⏱ 入口），不做成 tab。
    // 用一个本地状态而不是引入导航库 —— 一级页面只有五格，加导航框架得不偿失。
    var showHistory by rememberSaveable { mutableStateOf(false) }
    if (showHistory) {
        HistoryScreen(services = services, onBack = { showHistory = false }, modifier = modifier)
        return
    }

    val repository = remember { ShelfRepository() }
    val books by repository.books.collectAsState(initial = null)
    val groups by repository.groups.collectAsState(initial = emptyList())

    // 当前选中的分组；默认「全部」
    var selectedGroupId by rememberSaveable { mutableLongStateOf(GROUP_ID_ALL) }
    // 网格 / 列表。规格要求 rememberSaveable —— 转屏后不能跳回默认。
    var gridMode by rememberSaveable { mutableStateOf(true) }

    val gridState = rememberLazyGridState()
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()

    // 「再点当前 tab 回顶」（M0-S5 已有的信号，本页接上）
    val control = LocalHostContentController.current
    val scrollSignal = control?.scrollToTopSignal ?: 0
    LaunchedEffect(scrollSignal) {
        if (scrollSignal > 0) {
            if (gridMode) gridState.animateScrollToItem(0)
            else listState.animateScrollToItem(0)
        }
    }

    // 换分组 / 换布局 → 底栏必须回来，否则用户会以为底栏丢了。
    val autoHide = LocalNavBarAutoHide.current
    LaunchedEffect(selectedGroupId, gridMode) { autoHide?.expand() }

    // 分组 tab 的显示名。
    //
    // 【踩坑】第一版是 `add("全部")` 再 `groups.forEach { add(it.groupName) }`，
    // 结果底栏出现两个「全部」—— 因为引擎的 `book_groups` 表里本来就有
    // `groupId = -1, groupName = "全部"` 这个内置分组，`repository.groups` 已经把它带出来了。
    // 现在直接用 repository 的顺序，UI 不再额外插入。
    val tabLabels = remember(groups) { groups.map { it.groupName } }
    val selectedTabIndex = remember(groups, selectedGroupId) {
        groups.indexOfFirst { it.groupId == selectedGroupId }.coerceAtLeast(0)
    }
    val userGroupSum = remember(groups) { groups.filter { it.groupId >= 0 }.sumOf { it.groupId } }
    val visibleBooks = remember(books, selectedGroupId, userGroupSum) {
        books?.filter { it.matchesGroup(selectedGroupId, userGroupSum) }.orEmpty()
    }

    Column(modifier = modifier.fillMaxSize()) {
        ShelfTopBar(
            onSearch = { services.openLegadoActivity(LegadoClass.SEARCH) },
            onHistory = { showHistory = true },
            onManageSources = { services.openLegadoActivity(LegadoClass.BOOK_SOURCE) },
            onImportLocal = {
                services.openLegadoActivity(
                    "io.legado.app.ui.book.import.local.ImportBookActivity",
                )
            },
        )

        CapsuleTabRow(
            tabs = tabLabels,
            selectedIndex = selectedTabIndex,
            onSelect = { index ->
                // groups 已包含引擎的「全部」(groupId = -1)，所以直接用 index 取
                groups.getOrNull(index)?.let { selectedGroupId = it.groupId }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )

        LayoutToggleRow(
            gridMode = gridMode,
            onToggle = { gridMode = it },
            count = visibleBooks.size,
        )

        when {
            // books == null：还没收到第一帧（Room 的 Flow 首次发射前）。
            // 用骨架屏而不是空白 —— 空白会让人以为书架坏了。
            books == null -> StateView(
                state = StateViewState.Loading(rows = 3),
                modifier = Modifier.padding(16.dp),
            )

            visibleBooks.isEmpty() -> StateView(
                state = StateViewState.Empty(
                    title = if (selectedGroupId == GROUP_ID_ALL) {
                        "书架还是空的"
                    } else {
                        "这个分组没有书"
                    },
                    actionLabel = "导入书源",
                    icon = ShelfIcons.MenuBook,
                ),
                // 空态按钮是**必填**的（Part 3 §3.4⑪「never text alone」）。
                // 点它真的进引擎的书源管理页，不是 toast。
                onAction = { services.openLegadoActivity(LegadoClass.BOOK_SOURCE) },
                modifier = Modifier.padding(top = 48.dp),
            )

            gridMode -> ShelfGrid(
                books = visibleBooks,
                state = gridState,
                services = services,
                repository = repository,
                onMutated = { /* Flow 自己会推新列表，无需手动刷新 */ },
                modifier = Modifier.fillMaxSize(),
            )

            else -> ShelfList(
                books = visibleBooks,
                services = services,
                repository = repository,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

// ---------------------------------------------------------------- 顶栏

@Composable
private fun ShelfTopBar(
    onSearch: () -> Unit,
    onHistory: () -> Unit,
    onManageSources: () -> Unit,
    onImportLocal: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "书架",
            style = AppTheme.typography.sectionTitle,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onSearch) {
            Icon(
                imageVector = ShelfIcons.Search,
                contentDescription = "搜索",
                tint = scheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onHistory) {
            Icon(
                imageVector = ShelfIcons.History,
                contentDescription = "阅读记录",
                tint = scheme.onSurfaceVariant,
            )
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(
                    imageVector = ShelfIcons.MoreVert,
                    contentDescription = "更多",
                    tint = scheme.onSurfaceVariant,
                )
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("导入本地书") },
                    onClick = {
                        menuOpen = false
                        // M4-S5（R-LIB-3）：桥接引擎的 ImportBookActivity。
                        // 它用 SAF 选文件（HandleFileContract），用户自己选。
                        onImportLocal()
                    },
                )
                DropdownMenuItem(
                    text = { Text("书源管理") },
                    onClick = {
                        menuOpen = false
                        onManageSources()
                    },
                )
                DropdownMenuItem(
                    text = { Text("阅读记录") },
                    onClick = {
                        menuOpen = false
                        onHistory()
                    },
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 布局切换

@Composable
private fun LayoutToggleRow(
    gridMode: Boolean,
    onToggle: (Boolean) -> Unit,
    count: Int,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "共 $count 本",
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onToggle(true) }, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = ShelfIcons.GridView,
                contentDescription = "网格视图",
                tint = if (gridMode) scheme.primary else scheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = { onToggle(false) }, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = ShelfIcons.ViewList,
                contentDescription = "列表视图",
                tint = if (!gridMode) scheme.primary else scheme.onSurfaceVariant,
            )
        }
    }
}

// ---------------------------------------------------------------- 网格

@Composable
private fun ShelfGrid(
    books: List<ShelfItem>,
    state: LazyGridState,
    services: HostServices,
    repository: ShelfRepository,
    onMutated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val autoHide = LocalNavBarAutoHide.current
    var menuTarget by remember { mutableStateOf<ShelfItem?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        state = state,
        modifier = modifier
            .nestedScroll(navBarScrollConnection(autoHide))
            .semantics { contentDescription = "书架网格，共 ${books.size} 本" },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(books, key = { it.bookUrl }) { item ->
            ShelfGridCell(
                item = item,
                onOpen = { services.openReader(item.bookUrl, item.durChapterIndex) },
                onLongPress = { menuTarget = item },
            )
        }
    }

    BookMenuHost(
        target = menuTarget,
        onDismiss = { menuTarget = null },
        services = services,
        repository = repository,
        onMutated = onMutated,
    )
}

@Composable
private fun ShelfGridCell(
    item: ShelfItem,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .semantics(mergeDescendants = true) {
                contentDescription = "${item.name}，${item.author}，${ShelfText.subtitle(item)}"
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(COVER_ASPECT)
                .clip(RoundedCornerShape(8.dp))
                .background(scheme.surfaceVariant),
        ) {
            CoverImage(
                url = item.coverUrl,
                name = item.name,
                modifier = Modifier.fillMaxSize(),
            )
            // 未读徽章：右上角，数字 = totalChapterNum - durChapterIndex - 1
            ShelfText.badgeLabel(item)?.let { label ->
                UnreadBadge(label = label, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
            }
            // 有更新：左下角一条细带（与徽章区分：徽章=没读的章数，这条=作者刚更新）
            if (ShelfText.hasUpdate(item)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.primary)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "更新",
                        style = AppTheme.typography.badge,
                        color = scheme.onPrimary,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.name,
            style = AppTheme.typography.cardTitle,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = ShelfText.subtitle(item),
            style = AppTheme.typography.meta,
            color = if (ShelfText.hasUpdate(item)) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun UnreadBadge(label: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(scheme.error)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(
            text = label,
            style = AppTheme.typography.badge,
            color = scheme.onError,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------- 列表

@Composable
private fun ShelfList(
    books: List<ShelfItem>,
    services: HostServices,
    repository: ShelfRepository,
    modifier: Modifier = Modifier,
) {
    val autoHide = LocalNavBarAutoHide.current
    var menuTarget by remember { mutableStateOf<ShelfItem?>(null) }

    LazyColumn(
        modifier = modifier
            .nestedScroll(navBarScrollConnection(autoHide))
            .semantics { contentDescription = "书架列表，共 ${books.size} 本" },
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(books, key = { it.bookUrl }) { item ->
            ShelfListRow(
                item = item,
                onOpen = { services.openReader(item.bookUrl, item.durChapterIndex) },
                onLongPress = { menuTarget = item },
            )
        }
    }

    BookMenuHost(
        target = menuTarget,
        onDismiss = { menuTarget = null },
        services = services,
        repository = repository,
        onMutated = {},
    )
}

@Composable
private fun ShelfListRow(
    item: ShelfItem,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .semantics(mergeDescendants = true) {
                contentDescription = "${item.name}，${item.author}，${ShelfText.subtitle(item)}"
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
            CoverImage(item.coverUrl, item.name, Modifier.fillMaxSize())
            ShelfText.badgeLabel(item)?.let { label ->
                UnreadBadge(label, Modifier.align(Alignment.TopEnd).padding(2.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = AppTheme.typography.cardTitle,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.author,
                style = AppTheme.typography.author,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = ShelfText.subtitle(item),
                style = AppTheme.typography.meta,
                color = if (ShelfText.hasUpdate(item)) scheme.primary else scheme.onSurfaceVariant,
            )
            item.durChapterTitle?.takeIf { it.isNotBlank() }?.let { title ->
                Text(
                    text = title,
                    style = AppTheme.typography.meta,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- 长按菜单

/**
 * 长按菜单的宿主。
 *
 * 用 `DropdownMenu` 而不是 `AlertDialog`：长按是**就地操作**，
 * 弹全屏对话框会打断「我正在书架里翻书」的心流。
 *
 * 三项（规格 C6 要求「加入/移出书架、复制链接」）：
 * - 移出书架：真的写库（`notShelf` 位），书上立刻从列表消失（Flow 推新值）
 * - 复制链接：写系统剪贴板
 * - 打开阅读器：长按也能进（比「先点一下再长按」少一次误触）
 */
@Composable
private fun BookMenuHost(
    target: ShelfItem?,
    onDismiss: () -> Unit,
    services: HostServices,
    repository: ShelfRepository,
    onMutated: () -> Unit,
) {
    if (target == null) return
    // 用系统 ClipboardManager 而不是 Compose 的 `LocalClipboardManager`：
    // 后者在 compose-foundation 1.9 起标记为 deprecated（改为 suspend 的 `LocalClipboard`），
    // 而 suspend 版本在某些 Compose 版本上还没稳定。系统 API 行为等价，且不产生警告。
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
        Text(
            text = target.name,
            style = AppTheme.typography.meta,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text("打开阅读") },
            onClick = {
                onDismiss()
                services.openReader(target.bookUrl, target.durChapterIndex)
            },
        )
        DropdownMenuItem(
            text = { Text("移出书架") },
            onClick = {
                onDismiss()
                scope.launch { repository.removeFromShelf(target.bookUrl); onMutated() }
            },
        )
        DropdownMenuItem(
            text = { Text("复制链接") },
            onClick = {
                onDismiss()
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(
                    android.content.ClipData.newPlainText("bookUrl", target.bookUrl)
                )
            },
        )
        HorizontalDivider()
        // M4-S1：下载（复用引擎 CacheBookService，带前台通知/续传/跳过已缓存）
        DropdownMenuItem(
            text = { Text("下载全部章节") },
            onClick = {
                onDismiss()
                if (!com.ayanami.reader.feature.download.BookActions
                        .hasNotificationPermission(context)
                ) {
                    // 没通知权限 → 前台服务起不来 → 下载会静默失败。
                    // 与其让用户以为「点了没反应」，不如明确告诉他去哪开。
                    toast(
                        context,
                        "需要通知权限才能后台下载。请到 系统设置 → 应用 → 阅读 → 通知 打开",
                    )
                } else {
                    val ok = com.ayanami.reader.feature.download.BookActions
                        .download(context, target.bookUrl)
                    toast(context, if (ok) "已开始下载（后台进行）" else "下载启动失败")
                }
            },
        )
        // M4-S2：导出 TXT（EPUB 见下方二级菜单的简化处理）
        DropdownMenuItem(
            text = { Text("导出 TXT") },
            onClick = {
                onDismiss()
                scope.launch {
                    val path = com.ayanami.reader.feature.download.BookActions
                        .defaultExportPath(
                            context,
                            target.name,
                            com.ayanami.reader.feature.download.BookActions.ExportType.Txt,
                        )
                    val ok = com.ayanami.reader.feature.download.BookActions.export(
                        context,
                        target.bookUrl,
                        path,
                        com.ayanami.reader.feature.download.BookActions.ExportType.Txt,
                    )
                    toast(
                        context,
                        if (ok) "开始导出，完成后在 文件/export 目录" else "导出启动失败",
                    )
                }
            },
        )
        DropdownMenuItem(
            text = { Text("导出 EPUB") },
            onClick = {
                onDismiss()
                scope.launch {
                    val path = com.ayanami.reader.feature.download.BookActions
                        .defaultExportPath(
                            context,
                            target.name,
                            com.ayanami.reader.feature.download.BookActions.ExportType.Epub,
                        )
                    val ok = com.ayanami.reader.feature.download.BookActions.export(
                        context,
                        target.bookUrl,
                        path,
                        com.ayanami.reader.feature.download.BookActions.ExportType.Epub,
                    )
                    toast(
                        context,
                        if (ok) "开始导出 EPUB" else "导出启动失败",
                    )
                }
            },
        )
    }
}

/** 轻提示（Android 原生 Toast，避免引入 snackbar 宿主）。 */
private fun toast(context: android.content.Context, msg: String) {
    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
}

// ---------------------------------------------------------------- 封面

/**
 * 封面图。
 *
 * ## 为什么不用 Coil
 * 工程里已经有 Glide（引擎在用，含 `OkHttpModelLoader` 与自定义 `coverRule`）。
 * 再加 Coil 等于同一个 App 两套图片管线、两份磁盘缓存。
 * 这里直接复用引擎的 [ImageLoader]（**只调用，不改**）。
 *
 * ## 加载失败 / 无封面
 * 显示占位：书名首字 + 中性底色。规格要求「加载失败/为空显示占位」，
 * 一个纯灰块在书架里看起来像坏了；带首字的占位能让人认出是哪本书。
 */
@Composable
private fun CoverImage(url: String?, name: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(url) {
        bitmap = null
        if (url.isNullOrBlank()) return@LaunchedEffect
        // Glide 的 RequestBuilder 要在主线程构建；阻塞的 get() 挪到 IO。
        val future = runCatching { ImageLoader.load(context, url).submit() }.getOrNull()
            ?: return@LaunchedEffect
        val drawable = withContext(Dispatchers.IO) {
            runCatching { future.get() }.getOrNull()
        }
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
        CoverPlaceholder(name = name, modifier = modifier)
    }
}

@Composable
private fun CoverPlaceholder(name: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier.background(scheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.take(1),
            style = AppTheme.typography.sectionTitle,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** `Drawable` → `Bitmap`。Glide 返回的可能是 `BitmapDrawable`，也可能需要先画进 Canvas。 */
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
 * 把「内容滚动」翻译成「底栏收起/展开」的桥。
 *
 * ## 为什么用 `NestedScrollConnection` 而不是 `firstVisibleItemScrollOffset`
 * 后者只有**索引**和**偏移**，两次快照之间用户可能滚了 300dp 也可能只滚了 5dp，
 * 差值要自己算，且「换方向」要靠比较索引 —— 列表项高度不一致时判断会抖。
 * `available.y` 直接就是「本次事件想滚多少像素、往哪个方向」，方向和距离都准确。
 *
 * ## 为什么 `onPreScroll` 返回 `Offset.Zero`
 * 我们**只观察、不消费**：返回零表示「这些滚动量我全给列表」，
 * 列表照常滚，底栏同时收。若在这里消费掉，列表就不动了。
 *
 * ## 状态为 null 时
 * 返回一个什么都不做的连接（而不是 `null`）—— `Modifier.nestedScroll` 的参数不可空。
 * 这样调用点不用写 `if`，模块在「没有宿主」的场景（单测、Gallery）下行为一致。
 */
private fun navBarScrollConnection(state: NavBarAutoHideState?): NestedScrollConnection =
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            state?.onScroll(available.y)
            return Offset.Zero
        }
    }

private const val COLUMNS = 3
private const val COVER_ASPECT = 0.72f

/** 引擎里要打开的 Activity 类名（与 `LegadoActivities` 同一份值）。 */
private object LegadoClass {
    const val SEARCH = "io.legado.app.ui.book.search.SearchActivity"
    const val READ_RECORD = "io.legado.app.ui.about.ReadRecordActivity"
    const val BOOK_SOURCE = "io.legado.app.ui.book.source.manage.BookSourceActivity"
}
