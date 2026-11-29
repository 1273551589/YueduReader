package com.ayanami.reader.feature.source

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.CapsuleTabRow
import com.ayanami.reader.design.components.OutlinedCapsuleButton
import com.ayanami.reader.design.components.StateView
import com.ayanami.reader.design.components.StateViewState
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.modsdk.HostServices
import kotlinx.coroutines.launch

/**
 * 书源管理页（Part 3 §3.4 ⑨）。
 *
 * ## 职责边界（刻意收窄）
 * 本页只做**列表 + 筛选 + 多选批量操作 + 桥接入口**。
 * 书源的**增删改编辑器不在这里** —— 那是引擎的 `BookSourceEditActivity`，
 * 一个字段一个「测试」按钮的界面重写一遍没有收益，只会引入规则语法差异。
 *
 * ## 状态徽章只反映设备真实数据
 * 设备上的 `book_source_check_states` 44 行**全是 `NEEDS_CHECK`**（从没校验过）。
 * 所以这里一律显示「未校验」——**不拿 M0-S3c 的离线五桶结论冒充运行时状态**。
 * 那 43 条源的 READABLE/dead 归属是文档结论，不在数据库里，硬编码进来就是编造。
 *
 * 校验动作本身走引擎的 `CheckSource.start(...)`，跑完引擎会写回
 * `book_source_check_states`，本页 Flow 监听 `book_source` 表，届时徽章会自己变。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SourceScreen(
    services: HostServices,
    modifier: Modifier = Modifier,
) {
    val repository = remember { SourceRepository() }
    // 校验要起前台服务，需要 Context
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var all by remember { mutableStateOf<List<SourceItem>?>(null) }
    var keyword by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf<SourceFilter>(SourceFilter.All) }
    var selection by remember { mutableStateOf(SourceSelection()) }
    var menuTarget by remember { mutableStateOf<SourceItem?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    suspend fun reload() {
        all = repository.load()
    }

    LaunchedEffect(Unit) { reload() }

    val loading = all == null
    val items = all.orEmpty()

    val filters = remember(items) { SourceFilters.build(items) }
    val visible = remember(items, keyword, filter) { SourceFilters.query(items, keyword, filter) }
    // **不要包 `remember`**：selection 内部是 SnapshotStateList，
    // 直接读 `urls` 会在每次重组时建立订阅；包了 remember 反而把 key 固化成对象引用，
    // 永远拿不到新值（M0-S6b 审核抓到的原 bug）。
    val selectedUrls = selection.urls

    // 多选态：有任何选中 → 顶部换成批量操作栏
    val multi = selectedUrls.isNotEmpty()

    Box(modifier = modifier.fillMaxSize().safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            SourceTopBar(
                count = items.size,
                multi = multi,
                selectedCount = selectedUrls.size,
                searchVisible = !multi,
                keyword = keyword,
                onKeyword = { keyword = it },
                onSelectAll = { selection.toggleAll(visible.map { it.bookSourceUrl }) },
                onExitMulti = { selection.clear() },
                onNew = { services.openLegadoActivity(BridgeTarget.BOOK_SOURCE_EDIT, BridgeTarget.newSourceArgs) },
                // ★ 不能指向 ONLINE_IMPORT：那是「从 URL 在线导入」的页面，
                // 需要 `legado://import/bookSource?src=...` 这种带参数的深链，
                // 从本地 startActivity 起来是**空白 translucent 页**（审核实测）。
                // 改用引擎的书源管理页 —— 它带完整的导入菜单
                // （本地文件 / 剪贴板 / 二维码 / 在线），是本版本的可靠落点。
                onSearch = { services.openLegadoActivity(BridgeTarget.BOOK_SOURCE_MANAGE, null) },
            )

            if (!multi) {
                CapsuleTabRow(
                    tabs = filters.map { it.label },
                    selectedIndex = filters.indexOf(filter).coerceAtLeast(0),
                    onSelect = { index -> filters.getOrNull(index)?.let { filter = it } },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }

            when {
                loading -> StateView(
                    state = StateViewState.Loading(),
                    modifier = Modifier.weight(1f),
                )

                items.isEmpty() -> StateView(
                    state = StateViewState.Empty(title = "还没有书源", actionLabel = "导入书源"),
                    onAction = { services.openLegadoActivity(BridgeTarget.BOOK_SOURCE_MANAGE, null) },
                    modifier = Modifier.weight(1f),
                )

                visible.isEmpty() -> StateView(
                    state = StateViewState.Empty(title = "没有匹配的书源", actionLabel = "清空筛选"),
                    onAction = { keyword = ""; filter = SourceFilter.All },
                    modifier = Modifier.weight(1f),
                )

                else -> LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visible, key = { it.bookSourceUrl }) { item ->
                        SourceRow(
                            item = item,
                            selected = selection.isSelected(item.bookSourceUrl),
                            multi = multi,
                            onClick = {
                                if (multi) selection.toggle(item.bookSourceUrl)
                                else services.openLegadoActivity(
                                    BridgeTarget.BOOK_SOURCE_DEBUG,
                                    BridgeTarget.debugArgs(item.bookSourceUrl),
                                )
                            },
                            onLongClick = {
                                selection.toggle(item.bookSourceUrl)
                            },
                            onMenu = { menuTarget = item },
                        )
                    }
                }
            }
        }

        // 批量操作栏（浮在底部）
        if (multi) {
            SourceBatchBar(
                selectedCount = selectedUrls.size,
                onEnable = {
                    scope.launch {
                        val targets = items.filter { it.bookSourceUrl in selectedUrls }
                        message = if (repository.setEnabled(targets, true)) "已启用 ${targets.size} 条" else "操作失败"
                        selection.clear(); reload()
                    }
                },
                onDisable = {
                    scope.launch {
                        val targets = items.filter { it.bookSourceUrl in selectedUrls }
                        message = if (repository.setEnabled(targets, false)) "已禁用 ${targets.size} 条" else "操作失败"
                        selection.clear(); reload()
                    }
                },
                onCheck = {
                    scope.launch {
                        val targets = items.filter { it.bookSourceUrl in selectedUrls }
                        val id = repository.startCheck(context, targets)
                        message = if (id != null) {
                            "已开始校验 ${targets.size} 条（通知栏可看进度）"
                        } else {
                            "校验启动失败"
                        }
                        selection.clear()
                    }
                },
                onExport = {
                    scope.launch {
                        val targets = items.filter { it.bookSourceUrl in selectedUrls }
                        val f = repository.exportToFile(targets)
                        message = if (f != null) "已导出到 ${f.absolutePath}" else "导出失败"
                        selection.clear()
                    }
                },
                onDelete = {
                    scope.launch {
                        val targets = items.filter { it.bookSourceUrl in selectedUrls }
                        message = if (repository.delete(targets)) "已删除 ${targets.size} 条" else "删除失败"
                        selection.clear(); reload()
                    }
                },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        // 单项菜单
        menuTarget?.let { target ->
            DropdownMenu(expanded = true, onDismissRequest = { menuTarget = null }) {
                DropdownMenuItem(
                    text = { Text("编辑") },
                    onClick = {
                        menuTarget = null
                        services.openLegadoActivity(BridgeTarget.BOOK_SOURCE_EDIT, BridgeTarget.editArgs(target.bookSourceUrl))
                    },
                )
                DropdownMenuItem(
                    text = { Text("调试（跑四阶段）") },
                    onClick = {
                        menuTarget = null
                        services.openLegadoActivity(BridgeTarget.BOOK_SOURCE_DEBUG, BridgeTarget.debugArgs(target.bookSourceUrl))
                    },
                )
                DropdownMenuItem(
                    text = { Text(if (target.enabled) "禁用" else "启用") },
                    onClick = {
                        menuTarget = null
                        scope.launch {
                            repository.setEnabled(listOf(target), !target.enabled)
                            reload()
                        }
                    },
                )
                DropdownMenuItem(
                    text = { Text("置顶") },
                    onClick = {
                        menuTarget = null
                        scope.launch { repository.moveToTop(listOf(target)); reload() }
                    },
                )
                DropdownMenuItem(
                    text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuTarget = null
                        scope.launch { repository.delete(listOf(target)); reload() }
                    },
                )
            }
        }

        // 一次性提示
        message?.let { text ->
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 120.dp, start = 24.dp, end = 24.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = text,
                    style = AppTheme.typography.meta,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            LaunchedEffect(text) {
                kotlinx.coroutines.delay(2200)
                message = null
            }
        }
    }
}

@Composable
private fun SourceTopBar(
    count: Int,
    multi: Boolean,
    selectedCount: Int,
    searchVisible: Boolean,
    keyword: String,
    onKeyword: (String) -> Unit,
    onSelectAll: () -> Unit,
    onExitMulti: () -> Unit,
    onNew: () -> Unit,
    onSearch: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (multi) {
                IconButton(onClick = onExitMulti) {
                    Text("退出", style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
                }
                Text(
                    text = "已选 $selectedCount 条",
                    style = AppTheme.typography.sectionTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                OutlinedCapsuleButton(text = "全选", onClick = onSelectAll)
            } else {
                Text(
                    text = "书源（$count）",
                    style = AppTheme.typography.sectionTitle,
                    color = scheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onSearch) {
                    Text("导入", style = AppTheme.typography.meta, color = scheme.primary)
                }
                IconButton(onClick = onNew) {
                    Text("＋", style = AppTheme.typography.sectionTitle, color = scheme.primary)
                }
            }
        }

        if (searchVisible) {
            OutlinedTextField(
                value = keyword,
                onValueChange = onKeyword,
                singleLine = true,
                placeholder = { Text("搜索名称 / 分组 / URL") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SourceRow(
    item: SourceItem,
    selected: Boolean,
    multi: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val badge = SourceStatusText.badge(item)
    val detail = SourceStatusText.detail(item)
    val respond = SourceStatusText.formatRespondTime(item.respondTimeMs, checked = item.checkedAt > 0L)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(12.dp),
        color = if (selected) scheme.primaryContainer else scheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (multi) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(
                            if (selected) scheme.primary else scheme.surfaceContainerHighest,
                            RoundedCornerShape(4.dp),
                        ),
                )
                Spacer(Modifier.size(10.dp))
            }

            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.name,
                        style = AppTheme.typography.cardTitle,
                        color = if (item.enabled) scheme.onSurface else scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!item.enabled) {
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = "已禁用",
                            style = AppTheme.typography.badge,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = buildString {
                        append(item.bookSourceUrl)
                        if (respond != null) append("   ").append(respond)
                    },
                    style = AppTheme.typography.meta,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // 校验失败时**点名具体字段**（R-CHK-2），不是笼统一句「失败」
                if (detail != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = detail,
                        style = AppTheme.typography.meta,
                        color = if (badge == SourceStatus.FAILED) scheme.error else scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.groups.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.groups.joinToString(" · "),
                        style = AppTheme.typography.badge,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.size(8.dp))
            Text(
                text = badge.label,
                style = AppTheme.typography.badge,
                color = when (badge) {
                    SourceStatus.PASSED -> scheme.primary
                    SourceStatus.FAILED -> scheme.error
                    else -> scheme.onSurfaceVariant
                },
            )

            if (!multi) {
                IconButton(onClick = onMenu) {
                    Text("⋮", style = AppTheme.typography.sectionTitle, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SourceBatchBar(
    selectedCount: Int,
    onEnable: () -> Unit,
    onDisable: () -> Unit,
    onCheck: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 12.dp),
        shape = RoundedCornerShape(28.dp),
        color = scheme.surfaceContainer.copy(alpha = 0.94f),
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("$selectedCount 项", style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
            Spacer(Modifier.size(4.dp))
            OutlinedCapsuleButton(text = "启用", onClick = onEnable)
            OutlinedCapsuleButton(text = "禁用", onClick = onDisable)
            OutlinedCapsuleButton(text = "校验", onClick = onCheck)
            OutlinedCapsuleButton(text = "导出", onClick = onExport)
            OutlinedCapsuleButton(text = "删除", onClick = onDelete)
        }
    }
}
