package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.theme.AppTheme

/**
 * 胶囊 tab 行 —— 选中 = 强调色填充 + 白字，可横向滚动。
 *
 * 来源：模版截图 1/2/3 的 `(Home)(Illusts)(Mangas)(Novels)` / 店页三行分类胶囊。
 * Part 3 §3.4②：「row 1: category capsules (selected = accent fill)」。
 *
 * 形状：全圆胶囊（`md.styl` 的 `--md-sys-shape-full`）。
 * 选中色取 `MaterialTheme.colorScheme.primary` / `onPrimary`（= seed 派生的强调色），
 * 未选中取 `surfaceVariant` / `onSurfaceVariant`（模版 `md.styl` 的分类 tab 规则：
 * `background: var(--md-sys-color-surface-variant)`）。
 */
@Composable
fun CapsuleTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, label ->
            CapsuleTab(
                label = label,
                selected = index == selectedIndex,
                onClick = { onSelect(index) },
            )
        }
    }
}

@Composable
private fun CapsuleTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val background = if (selected) scheme.primary else scheme.surfaceVariant
    val foreground = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
    val shape = RoundedCornerShape(999.dp)

    // 触摸目标 ≥48dp（Part 3 §3.1④ / §3.7）：外层 48dp 是**可点区域**，
    // 内层才是 32dp 高的视觉胶囊 —— 两者分离，视觉不被无障碍要求撑胖。
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .heightIn(min = 32.dp)
                .background(background, shape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = AppTheme.typography.tab,
                color = foreground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
