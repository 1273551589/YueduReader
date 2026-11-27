package com.ayanami.reader.modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.OutlinedCapsuleButton
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.modsdk.HostServices
import com.ayanami.reader.modsdk.LocalHostContentController

/**
 * 「打开 Legado 引擎页面」的桥接 composable。
 *
 * ## 为什么是它，而不是重写页面
 * M0-S5 的决策 2：引擎页面用桥接 route 暴露，**不重写**。
 * 于是这里做的是**真导航**：`HostServices.openLegadoActivity(...)` 真的
 * `startActivity` 起一个 Legado 的 Activity，用户看到的是引擎的真实页面。
 *
 * ## 进入 tab 就打开，而不是再点一次
 * 规格要求「五个 tab 点进去能真的看到东西」。
 * 所以 [autoOpen] 为真时，页面一进入就发一次跳转（`LaunchedEffect(Unit)`，
 * 只在本次组合首次进入时执行；从 Legado 页面返回不会重复弹）。
 * 从别的 tab 切回来 → 组合重建 → 再打开一次，符合「点 tab = 去那个页面」的直觉。
 *
 * ## 打开失败怎么办
 * 不抛、不崩：显示失败的类名 + 重试按钮。
 * 这条很重要 —— 桥接的类名是**外部契约**（Legado 的类名），
 * M0-S6 删掉某个引擎 Activity 时，这里必须表现为一条可读的错误，而不是闪退。
 */
@Composable
internal fun LegadoBridgeScreen(
    title: String,
    subtitle: String,
    className: String,
    args: android.os.Bundle?,
    services: HostServices,
    modifier: Modifier = Modifier,
    autoOpen: Boolean = false,
    failureHint: String = "",
) {
    val scheme = MaterialTheme.colorScheme
    var lastResult by remember { mutableStateOf<Boolean?>(null) }
    var attempt by remember { mutableStateOf(0) }

    val open: () -> Unit = remember(className, args, services) {
        {
            lastResult = services.openLegadoActivity(className, args)
        }
    }

    // 每次进入（或每次点「重新打开」）尝试一次真跳转
    LaunchedEffect(attempt) {
        if (autoOpen || attempt > 0) open()
    }

    val scrollState = rememberScrollState()

    // 「再点当前 tab 回顶」：订阅宿主的信号（M0-S5 审核发现第一版是空操作）
    val control = LocalHostContentController.current
    val signal = control?.scrollToTopSignal ?: 0
    LaunchedEffect(signal) {
        if (signal > 0) scrollState.animateScrollTo(0)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(PaddingValues(horizontal = 20.dp, vertical = 24.dp)),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = title, style = AppTheme.typography.sectionTitle, color = scheme.onSurface)
        Text(text = subtitle, style = AppTheme.typography.meta, color = scheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text(
            text = "目标页面：$className",
            style = AppTheme.typography.meta,
            color = scheme.onSurfaceVariant,
        )
        when (lastResult) {
            true -> Text(
                text = "已打开引擎页面。按返回键回到宿主后，可再点下面的按钮重新打开。",
                style = AppTheme.typography.stateBody,
                color = scheme.onSurfaceVariant,
            )

            false -> {
                Text(
                    text = "打开失败：$className 无法解析（未安装/未在 manifest 注册/被禁用）。",
                    style = AppTheme.typography.stateBody,
                    color = scheme.error,
                )
                if (failureHint.isNotEmpty()) {
                    Text(
                        text = failureHint,
                        style = AppTheme.typography.meta,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            null -> Text(
                text = if (autoOpen) "正在打开…" else "点下面的按钮打开这个页面",
                style = AppTheme.typography.stateBody,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(6.dp))
        OutlinedCapsuleButton(
            text = "重新打开",
            onClick = { attempt++ },
        )
        Spacer(Modifier.height(160.dp))
    }
}
