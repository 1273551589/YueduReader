package com.ayanami.reader.feature.shelf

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayanami.reader.core.model.ReplaceRule
import com.ayanami.reader.data.ReplaceRuleStore
import com.ayanami.reader.ui.ReaderViewModel

import com.ayanami.reader.ui.theme.LocalReaderTokens

/**
 * 净化规则管理。
 *
 * ### 为什么用全屏浮层而不是新页面
 *
 * 它是个「配置清单」，用户改完就要回去看正文效果。跳一个新页面会
 * 让返回栈多一层，而且从阅读器进来时还要再找回去。
 *
 * ### 为什么内置规则不能删
 *
 * 内置规则是代码定义的（[ReplaceRule.BUILTIN]），用户能做的只有
 * 「关掉」。允许删除的话，升级版本新增规则时就要处理「用户删过又出现」
 * 的矛盾 —— 只给开关就没这问题，且语义更清楚（我要不要这条）。
 */
@Composable
fun ReplaceRuleSheet(
    vm: ReaderViewModel,
    onClose: () -> Unit
) {
    val t = LocalReaderTokens.current
    val store = vm.repo.replaceRules

    // 每次操作后重新读一次，保证列表与磁盘一致
    var revision by remember { mutableStateOf(0) }
    val builtin = remember(revision) { store.builtinRules() }
    val user = remember(revision) { store.userRules() }

    var importText by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<ReplaceRule?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ---- 顶栏 ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "正文净化规则",
                    style = MaterialTheme.typography.titleLarge,
                    color = t.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "关闭",
                    fontSize = 13.sp,
                    color = t.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            // ---- 操作条 ----
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallButton("导入") { showImport = !showImport }
                SmallButton("新增") {
                    editing = ReplaceRule(id = 0, name = "", pattern = "", replacement = "")
                }
                SmallButton("恢复默认") {
                    store.resetToDefault()
                    revision++
                    message = "已恢复默认（自定义规则已清空）"
                    vm.notifySettingsChanged()
                }
                Spacer(Modifier.weight(1f))
            }

            message?.let {
                Text(
                    it,
                    fontSize = 12.sp,
                    color = t.accent,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }

            // ---- 导入框 ----
            if (showImport) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it },
                        label = { Text("粘贴 Legado 格式的 replaceRule JSON", fontSize = 12.sp) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 160.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SmallButton("确认导入") {
                            if (importText.isBlank()) {
                                message = "内容为空"
                            } else {
                                val r = store.import(importText)
                                message = r.summary
                                if (r.ok) {
                                    importText = ""
                                    showImport = false
                                    revision++
                                    vm.notifySettingsChanged()
                                }
                            }
                        }
                        SmallButton("取消") { showImport = false }
                    }
                }
            }

            // ---- 列表 ----
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                item { GroupHeader("内置规则") }
                items(builtin, key = { "b${it.id}" }) { rule ->
                    RuleRow(
                        rule = rule,
                        builtin = true,
                        onToggle = {
                            store.setEnabled(rule.id, !rule.isEnabled)
                            revision++
                            vm.notifySettingsChanged()
                        },
                        onEdit = null
                    )
                }
                item { GroupHeader("自定义规则") }
                if (user.isEmpty()) {
                    item {
                        Text(
                            "还没有自定义规则。点「导入」粘贴 Legado 规则包，或「新增」手写一条。",
                            fontSize = 12.sp,
                            color = t.textSecondary,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                        )
                    }
                } else {
                    items(user, key = { "u${it.id}" }) { rule ->
                        RuleRow(
                            rule = rule,
                            builtin = false,
                            onToggle = {
                                store.setEnabled(rule.id, !rule.isEnabled)
                                revision++
                                vm.notifySettingsChanged()
                            },
                            onEdit = { editing = rule }
                        )
                    }
                }
                item { Spacer(Modifier.height(40.dp)) }
            }
        }

        // ---- 编辑弹层 ----
        editing?.let { rule ->
            RuleEditDialog(
                initial = rule,
                onDismiss = { editing = null },
                onSave = { saved ->
                    store.upsert(saved)
                    revision++
                    editing = null
                    message = "已保存"
                    vm.notifySettingsChanged()
                },
                onDelete = if (rule.id > 0) {
                    {
                        store.delete(rule.id)
                        revision++
                        editing = null
                        message = "已删除"
                        vm.notifySettingsChanged()
                    }
                } else null
            )
        }
    }
}

@Composable
private fun GroupHeader(text: String) {
    val t = LocalReaderTokens.current
    Text(
        text,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        color = t.textSecondary,
        modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp)
    )
}

@Composable
private fun RuleRow(
    rule: ReplaceRule,
    builtin: Boolean,
    onToggle: () -> Unit,
    onEdit: (() -> Unit)?
) {
    val t = LocalReaderTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = onEdit != null) { onEdit?.invoke() }
            .padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                rule.name.ifBlank { rule.pattern.take(24) },
                fontSize = 14.sp,
                color = if (rule.isEnabled) t.textPrimary else t.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                buildString {
                    if (builtin) append("内置 · ")
                    append(if (rule.isRegex) "正则" else "文本")
                    if (rule.scopeTitle) append(" · 标题")
                    if (rule.affectsContent) append(" · 正文")
                },
                fontSize = 11.sp,
                color = t.textSecondary
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = rule.isEnabled, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun SmallButton(text: String, onClick: () -> Unit) {
    val t = LocalReaderTokens.current
    Text(
        text,
        fontSize = 12.sp,
        color = t.primary,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .background(t.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp)
    )
}

/** 新增/编辑一条规则。 */
@Composable
private fun RuleEditDialog(
    initial: ReplaceRule,
    onDismiss: () -> Unit,
    onSave: (ReplaceRule) -> Unit,
    onDelete: (() -> Unit)?
) {
    val t = LocalReaderTokens.current
    var name by remember { mutableStateOf(initial.name) }
    var pattern by remember { mutableStateOf(initial.pattern) }
    var replacement by remember { mutableStateOf(initial.replacement) }
    var isRegex by remember { mutableStateOf(initial.isRegex) }
    var scopeContent by remember { mutableStateOf(initial.scopeContent) }
    var scopeTitle by remember { mutableStateOf(initial.scopeTitle) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.textPrimary.copy(alpha = 0.35f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(t.background)
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
        ) {
            Text("编辑规则", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = t.textPrimary)
            Spacer(Modifier.height(10.dp))

            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("名称", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = pattern, onValueChange = { pattern = it },
                label = { Text(if (isRegex) "正则表达式" else "要替换的文本", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = replacement, onValueChange = { replacement = it },
                label = { Text("替换为（留空 = 删除）", fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))

            ToggleRow("使用正则", isRegex) { isRegex = it }
            ToggleRow("作用于正文", scopeContent) { scopeContent = it }
            ToggleRow("作用于标题", scopeTitle) { scopeTitle = it }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("保存") {
                    if (pattern.isBlank()) return@SmallButton
                    onSave(
                        initial.copy(
                            name = name.ifBlank { pattern.take(20) },
                            pattern = pattern,
                            replacement = replacement,
                            isRegex = isRegex,
                            scopeContent = scopeContent,
                            scopeTitle = scopeTitle,
                            isEnabled = true
                        )
                    )
                }
                SmallButton("取消", onDismiss)
                if (onDelete != null) {
                    Text(
                        "删除",
                        fontSize = 12.sp,
                        color = t.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .clickable(onClick = onDelete)
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalReaderTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, color = t.textPrimary, modifier = Modifier.weight(1f))
        Switch(checked = on, onCheckedChange = onChange)
    }
}
