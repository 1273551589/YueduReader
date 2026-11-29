package com.ayanami.reader.feature.settings

import com.ayanami.reader.feature.mods.ModStudioScreen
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.feature.history.HistoryScreen
import com.ayanami.reader.feature.source.SourceScreen
import com.ayanami.reader.modsdk.HostServices

/**
 * 设置页（Part 3 §3.4 ⑩）。
 *
 * ## 结构
 * App 标题块 + 四个分组，**分组之间用留白分隔、不画分隔线**（规格明确要求）。
 *
 * ## 为什么有二级页状态而不引入导航库
 * 与书架页同一取舍：一级页面只有五格，「我的」下面最多挂两个自己的二级页
 * （历史 / 书源），用一个 `rememberSaveable` 的枚举足够。
 *
 * ## 不做什么
 * - **不做假的账号登录**（引擎没有通用账号页，见 DEV-031）
 * - **不重写引擎的设置项**（外观/主题/备份/Zen 都是引擎的 Fragment，
 *   字段一多必然走样，直接桥接）
 */
@Composable
internal fun SettingsScreen(
    services: HostServices,
    modifier: Modifier = Modifier,
) {
    // 用枚举名做 key（`rememberSaveable` 只支持基本类型）—— 见 DEV-032 的说明。
    var page by rememberSaveable { mutableStateOf<String?>(null) }

    when (page) {
        SettingsCatalog.InAppTarget.HISTORY.name -> {
            HistoryScreen(services = services, onBack = { page = null }, modifier = modifier)
            return
        }
        SettingsCatalog.InAppTarget.MODS.name -> {
            androidx.activity.compose.BackHandler(enabled = true) { page = null }
            ModStudioScreen(modifier = modifier)
            return
        }
        SettingsCatalog.InAppTarget.SOURCES.name -> {
            // SourceScreen 原是 tab 直出、没有返回按钮；从设置页进来要能退出去。
            // 用 BackHandler 而不是改 SourceScreen 签名 —— 那边是 tab 场景，加了 onBack
            // 反而要传一堆 null。
            androidx.activity.compose.BackHandler(enabled = true) { page = null }
            SourceScreen(services = services, modifier = modifier)
            return
        }
    }

    val scheme = MaterialTheme.colorScheme
    val scroll = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(scroll)
            .padding(bottom = 96.dp),   // 悬浮底栏
    ) {
        AppHeader(onClick = {
            // 强调色选择目前由引擎的主题页承担（自绘一套色板选择器留到 M0-S7+）
            services.openLegadoActivity(
                "io.legado.app.ui.config.ConfigActivity",
                SettingsCatalog.configArgs(SettingsCatalog.TAG_THEME),
            )
        })

        SettingsCatalog.groups.forEach { group ->
            Spacer(Modifier.height(16.dp))
            GroupCard {
                group.rows.forEachIndexed { index, row ->
                    SettingRow(
                        title = row.title,
                        icon = row.icon,
                        onClick = {
                            when (row) {
                                is SettingsCatalog.Row.Bridge ->
                                    services.openLegadoActivity(
                                        row.className,
                                        row.configTag?.let { SettingsCatalog.configArgs(it) },
                                    )
                                is SettingsCatalog.Row.InApp ->
                                    page = row.target.name
                            }
                        },
                    )
                    if (index != group.rows.lastIndex) {
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(24.dp))
        Text(
            text = "阅读 · 基于 Legado 引擎",
            style = AppTheme.typography.badge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
    }
}

/** App 标题块：图标 + 名 + 副标题。点击进主题/强调色。 */
@Composable
private fun AppHeader(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .background(scheme.primaryContainer, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "阅",
                style = AppTheme.typography.sectionTitle,
                color = scheme.onPrimaryContainer,
            )
        }
        Spacer(Modifier.size(14.dp))
        Column(Modifier.weight(1f)) {
            Text("阅读", style = AppTheme.typography.sectionTitle, color = scheme.onSurface)
            Text(
                "你的私人书房",
                style = AppTheme.typography.meta,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text("＞", style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
    }
}

/** 一组设置项：圆角卡片容器。 */
@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(Modifier.padding(vertical = 4.dp)) { content() }
    }
}

/** 一行设置：标题 + 右侧 `＞`。触摸目标 ≥ 48dp。 */
@Composable
private fun SettingRow(
    title: String,
    icon: SettingsCatalog.SettingIcon,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 规格 §3.4 ⑩：「line icon + title + chevron」
        Text(
            text = icon.glyph,
            style = AppTheme.typography.cardTitle,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.size(12.dp))
        Text(
            text = title,
            style = AppTheme.typography.cardTitle,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "＞",
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
        )
    }
}
