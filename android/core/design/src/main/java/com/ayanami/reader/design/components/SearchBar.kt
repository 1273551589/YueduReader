package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.theme.AppTheme

/**
 * 圆角搜索栏，关键词渲染成粉色 chip。
 *
 * 来源：模版截图 2 的 `( 🔍 [WutheringWaves ✕] … 🔥 )`，
 * Part 3 §3.4⑤：「rounded search bar; **keyword rendered as a pink chip**」。
 *
 * 交互取舍：模版把已提交的关键词显示成 chip，**输入过程**仍然是普通文本。
 * 本组件用「聚焦状态」区分这两者 —— 输入时是文本光标（可编辑），
 * 失焦且有内容时渲染成 chip（可一键清除）。这样只有一个可编辑区域，
 * 不会出现「两个看起来都能输入」的死区分（Part 3 §1.7 的假开关审计）。
 *
 * 形状：全圆 pill（模版 `md.styl` 的 `.van-search__content { border-radius: var(--md-sys-shape-full) }`）。
 * 背景：`surfaceContainerHigh`（保证在页面上可见，且暗色下自动变深）。
 */
@Composable
fun SearchBar(
    keyword: String,
    onKeywordChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索",
    onClear: (() -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(999.dp)
    var focused by remember { mutableStateOf(false) }
    val showChip = !focused && keyword.isNotEmpty()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(scheme.surfaceContainerHigh, shape)
            .padding(start = 12.dp, end = if (onSearch != null) 0.dp else 12.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Search,
            // 纯装饰：输入框已有语义，重复朗读"搜索"是噪音
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )

        Box(Modifier.weight(1f)) {
            // 单一可编辑区域：聚焦时是普通文本输入，失焦且有内容时同一位置渲染成 chip。
            // 不叠两层输入框 —— 那会造出「看起来能点、其实不响应」的死区（§1.7 假开关）。
            BasicTextField(
                value = keyword,
                onValueChange = onKeywordChange,
                singleLine = true,
                textStyle = AppTheme.typography.searchInput.copy(
                    // chip 状态下把原生文字藏起来，由 decorationBox 里的 chip 表达内容
                    color = if (showChip) Color.Transparent else scheme.onSurface,
                ),
                cursorBrush = SolidColor(if (showChip) Color.Transparent else scheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 32.dp)
                    .onFocusChanged { focused = it.isFocused }
                    .semantics { contentDescription = "搜索关键词" },
                decorationBox = { inner ->
                    Box(Modifier.heightIn(min = 32.dp)) {
                        when {
                            showChip -> KeywordChip(
                                keyword = keyword,
                                onClear = onClear ?: { onKeywordChange("") },
                            )

                            keyword.isEmpty() -> Text(
                                text = placeholder,
                                style = AppTheme.typography.searchInput,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        inner()
                    }
                },
            )
        }

        if (onSearch != null) {
            IconButton(
                onClick = onSearch,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "开始搜索",
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * 关键词 chip —— 粉色填充。
 *
 * 模版截图里是粉底/粉字的圆角块 + `✕`。这里取 `primaryContainer` + `onPrimaryContainer`：
 * 默认 seed 是粉色（`#FF6F9F`）时它天然就是粉色系，暗色下又自动变成深粉底浅粉字。
 * 硬编码粉色会在暗色主题下变成一块刺眼的高亮，也违反「只用 token 取色」的约束。
 */
@Composable
private fun KeywordChip(
    keyword: String,
    onClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(999.dp)

    Row(
        modifier = Modifier
            .heightIn(min = 32.dp)
            .background(scheme.primaryContainer, shape)
            .padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = keyword,
            style = AppTheme.typography.searchInput,
            color = scheme.onPrimaryContainer,
            maxLines = 1,
        )
        IconButton(
            onClick = onClear,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Clear,
                contentDescription = "清除关键词 $keyword",
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
