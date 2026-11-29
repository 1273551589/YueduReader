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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.legado.app.data.entities.SearchBook
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * 搜索页：跨源搜索，**边搜边显示**。
 *
 * ## 为什么结果按源分组
 * 同一本书常在多个源都有，但不同源的正文质量、更新速度、广告多少差别很大。
 * 合并成一条会剥夺用户「选哪个源」的权利。所以按源分组，
 * 每组标题写明源名和本组结果数。
 *
 * ## 为什么搜索进度要显示
 * 51 条源全跑完要 1-2 分钟。用户必须能看到「已经搜了几条 / 有几条出结果」，
 * 否则会以为卡死了。
 *
 * ## 脏数据过滤
 * 实测有源会把 403 错误页当书名返回（见 [SearchSanitizer]）。
 * 不过滤的话用户会看到「You do not have permission to view this directory」当书名。
 */
@Composable
internal fun SearchScreen(
    engine: SourceBrowseEngine,
    r18Enabled: Boolean,
    onOpenBook: (SearchBook) -> Unit,
    modifier: Modifier = Modifier,
) {
    var keyword by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val results = remember { mutableStateListOf<SourceBrowseEngine.SourceSearchResult>() }
    val failures = remember { mutableStateListOf<SourceBrowseEngine.SourceSearchResult>() }
    val done = remember { mutableStateOf(AtomicInteger(0)) }
    val scoped = rememberCoroutineScope()
    var submittedKey by remember { mutableStateOf("") }

    fun startSearch() {
        val k = keyword.trim()
        if (k.isEmpty() || searching) return
        submittedKey = k
        results.clear()
        failures.clear()
        done.value = AtomicInteger(0)
        searching = true
        scoped.launch {
            // collect 在协程所在线程（主线程）执行，所以这里写 state 是安全的，
            // 不需要额外 withContext —— 这正是用 Flow 而不是回调的原因。
            engine.searchAll(k, r18Enabled).collect { r ->
                done.value.incrementAndGet()
                if (r.isOk) results.add(r) else failures.add(r)
            }
            searching = false
        }
    }

    val total = results.sumOf { it.books.size }

    Column(modifier.fillMaxSize()) {
        // ---- 搜索框 ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = keyword,
                onValueChange = { keyword = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("搜索书名或作者", style = MaterialTheme.typography.bodyMedium) },
                singleLine = true,
                shape = RoundedCornerShape(50),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { startSearch() }),
                trailingIcon = {
                    if (keyword.isNotEmpty()) {
                        TextButton(onClick = { keyword = "" }) {
                            Text("清空", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (searching) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.primary,
                    )
                    .clickable(enabled = !searching) { startSearch() }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Text(
                    text = if (searching) "搜索中" else "搜索",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (searching) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onPrimary,
                )
            }
        }

        // ---- 常用关键词（也是无键盘也能搜的入口）----
        if (submittedKey.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("都市", "玄幻", "校园").forEach { kw ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable {
                                keyword = kw
                                startSearch()
                            }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = kw,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // ---- 进度 ----
        if (submittedKey.isNotEmpty()) {
            Text(
                text = buildString {
                    append("「$submittedKey」")
                    if (searching) append(" · 已搜 ${done.value.get()} 条源…")
                    else append(" · 完成")
                    append(" · ${results.size} 条源有结果 · 共 $total 本")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }

        if (searching && results.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().height(160.dp),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(modifier = Modifier.size(28.dp)) }
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            // 有结果的源：分组显示
            results.forEach { group ->
                item(key = "hdr-${group.source.sourceUrl}") {
                    GroupHeader(sourceName = group.source.sourceName, count = group.books.size)
                }
                items(
                    items = group.books,
                    key = { "${group.source.sourceUrl}|${it.bookUrl}" },
                ) { book ->
                    SearchBookRow(book = book, onClick = { onOpenBook(book) })
                }
            }

            // 失败的源：折叠成一行小字，用户可选是否关心
            if (!searching && failures.isNotEmpty()) {
                item(key = "fail-header") {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "${failures.size} 条源没结果",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                }
                items(failures, key = { "fail-${it.source.sourceUrl}" }) { f ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 3.dp),
                    ) {
                        Text(
                            text = f.source.sourceName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = f.error ?: "搜到 0 本",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (!searching && submittedKey.isNotEmpty() && results.isEmpty() && failures.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "没搜到。换个关键词，或检查书源是否还有效。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupHeader(sourceName: String, count: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = sourceName,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$count 本",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchBookRow(book: SearchBook, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 60.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(scheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = book.name.take(1),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = book.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = scheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (book.author.isNotBlank()) {
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}
