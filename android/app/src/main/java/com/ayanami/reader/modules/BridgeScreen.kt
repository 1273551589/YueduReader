package com.ayanami.reader.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.OutlinedCapsuleButton
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.modsdk.HostServices

/**
 * 桥接页的公共外壳。
 *
 * ## 它解决什么问题
 * M0-S5 **不重写** Legado 的页面（那是 M0-S6 的事），但 §「决策 2」又要求
 * 五个 tab 点进去必须**真的看到东西**，不能是白屏。
 *
 * 于是桥接页做两件事：
 * 1. 显示这个 tab 将来会变成什么（让业主一眼看出「这里是占位」而不是「这里是坏的」）
 * 2. 提供一个按钮，通过 `HostServices.openLegadoActivity` 打开 Legado 的真实页面
 *
 * ## 为什么不做成「自动跳转」
 * 自动跳转会让新宿主变成一张透明纸 —— 用户永远看不到宿主自己的壳子，
 * 也看不出 M0-S6 还需要做什么。手动按钮是**有意的**过渡形态。
 *
 * ## 滚动
 * 内容区用 `verticalScroll` 而不是 `LazyColumn`：这些桥接页只有几行字，
 * 但**必须能滚**，否则 C4 的滚动隐藏在宿主层面就无处触发。
 */
@Composable
internal fun BridgeScreen(
    title: String,
    subtitle: String,
    description: String,
    actionLabel: String,
    onAction: () -> Unit,
    services: HostServices,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(PaddingValues(horizontal = 20.dp, vertical = 24.dp)),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = AppTheme.typography.sectionTitle,
            color = scheme.onSurface,
        )
        Text(
            text = subtitle,
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = description,
            style = AppTheme.typography.stateBody,
            color = scheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        OutlinedCapsuleButton(
            text = actionLabel,
            onClick = { runCatching(onAction) },
        )
        Spacer(Modifier.height(16.dp))
        HostSettingsFooter(services)
        // 留白，让「滚动隐藏」在内容不足一屏时也有可滚的余量
        Spacer(Modifier.height(240.dp))
    }
}

/** 把宿主当前设置印在页面上 —— 顺带证明 `HostServices.currentSettings` 是活的。 */
@Composable
private fun HostSettingsFooter(services: HostServices) {
    val settings = services.currentSettings
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = "宿主设置快照（HostServices.currentSettings）",
            style = AppTheme.typography.sectionTitle,
            color = scheme.onSurfaceVariant,
        )
        Text(
            text = "darkMode = ${settings.darkMode}",
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
        )
        Text(
            text = "accentSeed = ${settings.accentSeed}",
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
        )
        Text(
            text = "readerFontScale = ${settings.readerFontScale}",
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
        )
    }
}

/**
 * Legado 里各个 Activity 的全限定类名。
 *
 * 集中在一处，因为这是**引擎契约**：M0-S6 重写页面时，桥接页逐个删掉，
 * 这里的条目也跟着少。散落在五个模块里会让「哪些 tab 还在靠引擎」难以盘点。
 */
object LegadoActivities {
    const val MAIN = "io.legado.app.ui.main.MainActivity"
    const val SEARCH = "io.legado.app.ui.book.search.SearchActivity"
    const val CONFIG = "io.legado.app.ui.config.ConfigActivity"
    const val READ = "io.legado.app.ui.book.read.ReadBookActivity"
}
