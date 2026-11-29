package com.ayanami.reader.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ayanami.reader.feature.store.SourceBrowseEngine
import com.ayanami.reader.feature.store.SourceBrowseScreen
import com.ayanami.reader.feature.store.StorePrefs
import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 书城模块。
 *
 * ## 形态（M1-S3 起）
 * **Legado 式「按源浏览」**，不是跨源聚合列表。
 *
 * ```
 * 书源（成书源 / 爱丽丝书屋 / PO18全书 …）
 *   └─ 分类（玄幻 / 都市 / 穿越 …）
 *        └─ 书（封面 / 书名 / 作者 / 简介，滚到底自动翻页）
 * ```
 *
 * ### 为什么要换掉聚合式
 * 业主实测后指出：Legado 里这些源明明能出书，聚合界面却只看到少数几本。
 * 原因：① 聚合会去重，单源独有的书被吃掉；② 某个源坏了会被合并掩盖。
 * 按源浏览则**每个源的状态都可见**，坏源会明确标出来。
 *
 * 实测数据（`deepLoad(pages=3)`）：**18/51 源可用，去重后 3473 本**。
 */
internal class StoreModule : FeatureModule {

    override val id: String = "store"

    override val name: String = "书城"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.Storefront, order = 20)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "store/home") { services ->
            StoreHome(services)
        },
    )
}

/**
 * 书城首页：源列表 + 顶部 R18 开关。
 *
 * R18 开关放在首页顶部而不是设置里 —— 这个开关**直接决定看到什么**，
 * 藏在三层设置里用户找不到。而且它要能一眼看出当前状态。
 */
@Composable
private fun StoreHome(services: com.ayanami.reader.modsdk.HostServices) {
    val context = LocalContext.current
    val prefs = remember { StorePrefs(context) }
    val engine = remember { SourceBrowseEngine() }
    var r18 by remember { mutableStateOf(prefs.r18Enabled) }
    var blurred by remember { mutableStateOf(prefs.r18Blurred) }

    Column(Modifier.fillMaxSize()) {
        R18Bar(
            enabled = r18,
            blurred = blurred,
            onToggle = {
                r18 = !r18
                prefs.r18Enabled = r18
            },
            onToggleBlur = {
                blurred = !blurred
                prefs.r18Blurred = blurred
            },
        )
        SourceBrowseScreen(
            engine = engine,
            r18Enabled = r18,
            adultMode = com.ayanami.reader.feature.store.R18DisplayMode.of(r18, blurred),
            onOpenBook = { book ->
                // 打开引擎的书籍详情页 —— 复用 Legado 已有的详情/目录/正文链路，
                // 不重复实现（阅读器本身是 M0 交付的引擎页面）。
                services.openStoreBook(
                    name = book.name,
                    author = book.author,
                    bookUrl = book.bookUrl,
                    origin = book.origin,
                    originName = book.originName,
                    coverUrl = book.coverUrl,
                    intro = book.intro,
                    kind = book.kind,
                    tocUrl = book.tocUrl,
                    latestChapterTitle = book.latestChapterTitle,
                )
            },
        )
    }
}

@Composable
private fun R18Bar(
    enabled: Boolean,
    blurred: Boolean,
    onToggle: () -> Unit,
    onToggleBlur: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = when {
                !enabled -> "成人内容：已隐藏"
                blurred -> "成人内容：模糊显示"
                else -> "成人内容：完整显示"
            },
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        if (enabled) {
            // 三态的第二档：开着但模糊
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (blurred) scheme.secondary else scheme.surfaceVariant)
                    .clickable(onClick = onToggleBlur)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (blurred) "模糊中" else "模糊",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (blurred) scheme.onSecondary else scheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(if (enabled) scheme.primary else scheme.surfaceVariant)
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        ) {
            Text(
                text = if (enabled) "R18 开" else "R18 关",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
            )
        }
    }
}
