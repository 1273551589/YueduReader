package com.ayanami.reader.feature.mods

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.mods.ModApplier
import com.ayanami.reader.mods.ModLoader
import com.ayanami.reader.mods.ModManifest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Mod Studio（M2-S4）：装了什么、开了什么、卸掉哪个。
 *
 * ## 三个动作
 * | 动作 | 做了什么 | 怎么撤销 |
 * |---|---|---|
 * | **安装** | 从 ZIP 解压到 `filesDir/mods/<id>/` | 卸载 = 删目录 |
 * | **启用** | `ModApplier.apply()` 写进全局配置 | `revert()` 写回原值 |
 * | **卸载** | 先 `revert()` 再删目录 | 无（不可逆，需重新安装） |
 *
 * ## 为什么「启用」和「安装」分开
 * 用户装一个 MOD 不一定想立刻用它（比如装了一堆主题想挑一个）。
 * 分开之后「装」是纯文件操作，「启用」才动全局配置 —— **副作用可控**。
 *
 * ## 坏 MOD 的隔离
 * `ModLoader.scan()` 把解析失败的单独放 `failures`。
 * UI 上**单独列出来并显示原因**，不让它影响正常 MOD 的显示和启用。
 * 这正是规格要求的「a corrupted MOD is isolated without crashing the body」。
 */
@Composable
internal fun ModStudioScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val modsDir = remember { File(context.filesDir, "mods") }

    var loaded by remember { mutableStateOf<List<ModManifest.Mod>>(emptyList()) }
    var failures by remember {
        mutableStateOf<List<ModLoader.ModLoadReport.Failure>>(emptyList())
    }
    var appliedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var busy by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            withContext(Dispatchers.IO) {
                val report = ModLoader(modsDir).scan()
                val applier = ModApplier(context)
                withContext(Dispatchers.Main) {
                    loaded = report.loaded
                    failures = report.failures
                    appliedIds = applier.appliedModIds()
                }
            }
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { reload() }

    Column(modifier.fillMaxSize()) {
        Header(
            loadedCount = loaded.size,
            appliedCount = appliedIds.size,
            failureCount = failures.size,
            onRefresh = { reload() },
        )

        message?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            // ---- 已加载的 MOD ----
            items(loaded, key = { it.id }) { mod ->
                ModRow(
                    mod = mod,
                    applied = mod.id in appliedIds,
                    busy = busy == mod.id,
                    onToggle = {
                        if (busy != null) return@ModRow
                        busy = mod.id
                        scope.launch {
                            val msg = withContext(Dispatchers.IO) {
                                val applier = ModApplier(context)
                                if (mod.id in appliedIds) {
                                    val reverted = applier.revert(mod.id)
                                    "已停用（回滚 ${reverted.size} 个槽）"
                                } else {
                                    val applied = applier.apply(mod)
                                    if (applied.isEmpty()) {
                                        "启用失败：没有可应用的槽（看 logcat 的 ModApplier）"
                                    } else {
                                        "已启用：${applied.joinToString(", ")}"
                                    }
                                }
                            }
                            message = msg
                            busy = null
                            reload()
                        }
                    },
                    onUninstall = {
                        if (busy != null) return@ModRow
                        busy = mod.id
                        scope.launch {
                            val msg = withContext(Dispatchers.IO) {
                                runCatching {
                                    // 先回滚再删目录：顺序不能反
                                    ModApplier(context).revert(mod.id)
                                    File(modsDir, mod.dirName).deleteRecursively()
                                    "已卸载 ${mod.name}"
                                }.getOrElse { "卸载失败：${it.message}" }
                            }
                            message = msg
                            busy = null
                            reload()
                        }
                    },
                )
            }

            // ---- 坏 MOD（单独隔离） ----
            if (failures.isNotEmpty()) {
                item(key = "fail-hdr") {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "${failures.size} 个 MOD 加载失败（已隔离，不影响其它）",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                items(failures, key = { "f-${it.dirName}" }) { f ->
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            text = f.dirName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = f.reason,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (loaded.isEmpty() && failures.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "还没有装 MOD。把 mod 文件夹放到 files/mods/ 下即可。",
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
private fun Header(
    loadedCount: Int,
    appliedCount: Int,
    failureCount: Int,
    onRefresh: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "MOD",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            Text(
                text = buildString {
                    append("$loadedCount 个已装 · $appliedCount 个启用")
                    if (failureCount > 0) append(" · $failureCount 个加载失败")
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable(onClick = onRefresh)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                text = "刷新",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.primary,
            )
        }
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.4f))
}

@Composable
private fun ModRow(
    mod: ModManifest.Mod,
    applied: Boolean,
    busy: Boolean,
    onToggle: () -> Unit,
    onUninstall: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = mod.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "v${mod.version} · ${mod.author.ifBlank { "未知作者" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            // 启用状态
            Text(
                text = if (applied) "已启用" else "未启用",
                style = MaterialTheme.typography.labelSmall,
                color = if (applied) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }

        if (mod.description.isNotBlank()) {
            Text(
                text = mod.description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        // 槽位徽章
        if (mod.slots.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                mod.slots.keys.forEach { slot ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(scheme.surfaceVariant)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = slot.key,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 动作
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(top = 8.dp),
        ) {
            ActionChip(
                text = when {
                    busy -> "处理中…"
                    applied -> "停用"
                    else -> "启用"
                },
                emphasized = !applied,
                enabled = !busy,
                onClick = onToggle,
            )
            ActionChip(
                text = "卸载",
                emphasized = false,
                enabled = !busy,
                onClick = onUninstall,
            )
        }
    }
    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.25f))
}

@Composable
private fun ActionChip(
    text: String,
    emphasized: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    !enabled -> scheme.surfaceVariant.copy(alpha = 0.5f)
                    emphasized -> scheme.primary
                    else -> scheme.surfaceVariant
                },
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = when {
                !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.5f)
                emphasized -> scheme.onPrimary
                else -> scheme.onSurfaceVariant
            },
        )
    }
}
