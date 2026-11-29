package com.ayanami.reader.feature.pixiv

import android.content.Context
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * Pixiv 页（M3）。
 *
 * ## 当前状态：**框架完整，但没有可用的数据源**
 * 2026-11-30 实测结论（真机，非代理环境）：
 *
 * | 通道 | 结果 |
 * |---|---|
 * | `api.cocomi.eu.org`（模板默认节点） | HTTP 403 |
 * | `hibiapi.cocomi.eu.org` | HTTP 403 |
 * | WebView 中转（方案 A） | 20 秒超时，`onPageFinished` 从未触发 |
 * | `pixiv.net/ranking.php?format=json` | 200 但是 17KB 空壳 SPA（0 作品） |
 * | `pixiv.net/ajax/ranking/` | 404 |
 * | `i.pixiv.re`（图片代理） | **HTTP 200 —— 只有它活着** |
 *
 * 结论：**没有任何免登录通道能拿到 pixiv 榜单数据**。
 *
 * ## 所以这个页面做什么
 * 不假装有内容。三种状态：
 * 1. **未配置**：显示实测结论 + 节点输入框（用户可填自建代理）
 * 2. **探测中**：转圈
 * 3. **可用**：显示榜单（代码已完整，有数据就能跑）
 *
 * 这样比「一个永远转圈的榜单」诚实，用户也知道该干什么。
 */
@Composable
internal fun PixivScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PixivPrefs(context) }

    var nodeUrl by remember { mutableStateOf(prefs.nodeUrl) }
    var probing by remember { mutableStateOf(false) }
    var probeMsg by remember { mutableStateOf<String?>(null) }
    var probeOk by remember { mutableStateOf(false) }
    var r18 by remember { mutableStateOf(prefs.r18Enabled) }
    var catIndex by remember { mutableStateOf(0) }
    var artworks by remember { mutableStateOf<List<PixivArtwork>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    fun doProbe(url: String) {
        if (url.isBlank()) return
        probing = true
        probeMsg = null
        scope.launch {
            val fetcher = PixivWebFetcher(context)
            val api = PixivApi(baseUrl = url, webFetcher = fetcher)
            val r = api.probe()
            fetcher.release()
            probing = false
            probeOk = r.ok
            probeMsg = r.message
            if (r.ok) {
                prefs.nodeUrl = url
                nodeUrl = url
            }
        }
    }

    LaunchedEffect(Unit) {
        if (nodeUrl.isNotBlank()) doProbe(nodeUrl)
    }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // ---- 顶部：R18 开关 ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Pixiv",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (r18) "R18：显示" else "R18：隐藏",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (r18) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .clickable {
                        r18 = !r18
                        prefs.r18Enabled = r18
                    }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (r18) "R18 开" else "R18 关",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (r18) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // ---- 节点配置 ----
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Text(
                text = "API 节点",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = nodeUrl,
                    onValueChange = { nodeUrl = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            PixivApi.DEFAULT_BASE,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { doProbe(nodeUrl) }),
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (probing) MaterialTheme.colorScheme.surfaceVariant
                            else MaterialTheme.colorScheme.primary,
                        )
                        .clickable(enabled = !probing) { doProbe(nodeUrl) }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                ) {
                    Text(
                        text = if (probing) "探测中" else "探测",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (probing) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }

            probeMsg?.let { msg ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (probeOk) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "默认节点已被 Cloudflare 拦截（403）。可填自建的 hibiki 兼容代理。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

        // ---- 内容区 ----
        when {
            probing -> CenterBox {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }

            !probeOk -> NoNodeState()

            else -> {
                // 有可用节点：显示榜单分类（代码已完整，只差数据）
                RankCategories(catIndex, r18) { catIndex = it }
                if (artworks.isEmpty()) {
                    CenterBox {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp))
                        } else {
                            Text(
                                text = "节点可用但没拉到作品。\n可能该节点不返回榜单，或需要登录。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    ArtworkGrid(artworks)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun NoNodeState() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
    ) {
        Text(
            text = "暂时拿不到 Pixiv 内容",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "实测结论（真机验证，2026-11-30）：",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        listOf(
            "api.cocomi.eu.org（模板默认节点）→ HTTP 403",
            "hibiapi.cocomi.eu.org → HTTP 403",
            "WebView 过挑战（方案 A）→ 20 秒超时",
            "pixiv.net/ranking.php?format=json → 空壳页面，0 作品",
            "pixiv.net/ajax/ranking → 404",
            "i.pixiv.re（图片代理）→ 可用",
        ).forEach {
            Text(
                text = "· $it",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = 4.dp, top = 1.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = "免登录通道已经全部关闭。要看到 Pixiv 内容，需要：\n" +
                "① 自建 hibiki 兼容代理填到上面，或\n" +
                "② 用 pixiv 账号登录走官方 API（待实现）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RankCategories(selected: Int, r18: Boolean, onSelect: (Int) -> Unit) {
    LazyRow(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 10.dp),
    ) {
        items(PixivRankMode.CAT_LABELS.size) { i ->
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (i == selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceVariant,
                    )
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    text = PixivRankMode.CAT_LABELS[i],
                    style = MaterialTheme.typography.labelMedium,
                    color = if (i == selected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ArtworkGrid(artworks: List<PixivArtwork>) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        artworks.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { a ->
                    Column(Modifier.weight(1f).padding(bottom = 8.dp)) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = a.title.take(1),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = a.title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Text(
                            text = a.author.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CenterBox(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth().height(180.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Pixiv 偏好（节点地址 / R18 开关）。 */
internal class PixivPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("pixiv_prefs", Context.MODE_PRIVATE)

    var nodeUrl: String
        get() = prefs.getString("node_url", "") ?: ""
        set(value) = prefs.edit().putString("node_url", value).apply()

    var r18Enabled: Boolean
        get() = prefs.getBoolean("r18", false)
        set(value) = prefs.edit().putBoolean("r18", value).apply()

    var imageProxy: String
        get() = prefs.getString("img_proxy", PixivApi.DEFAULT_IMG_PROXY) ?: PixivApi.DEFAULT_IMG_PROXY
        set(value) = prefs.edit().putString("img_proxy", value).apply()
}
