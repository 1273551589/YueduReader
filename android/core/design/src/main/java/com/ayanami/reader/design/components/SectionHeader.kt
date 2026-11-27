package com.ayanami.reader.design.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.theme.AppTheme

/**
 * 分区标题 —— 线图标 + 标题 + `＞`。
 *
 * 来源：模版截图 1 的 `👑 Ranking ＞` / `✦ Pixivision ＞` / `🪐 Popular ＞`，
 * Part 3 §3.4③：「**Section header = icon + title + `＞`**; tapping the chevron opens
 * the full list. Icons are **line style**」。
 *
 * 整行可点（点 chevron 打开完整列表），可点区域 ≥48dp。
 * 没有 [onMoreClick] 时右侧不渲染 chevron —— 不出现「点了没反应」的死箭头。
 */
@Composable
fun SectionHeader(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onMoreClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val rowModifier = if (onMoreClick != null) {
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onMoreClick, role = Role.Button)
    } else {
        modifier.fillMaxWidth().heightIn(min = 48.dp)
    }

    Row(
        modifier = rowModifier.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            // 纯装饰：标题文字已经表达了这一行是什么，图标重复朗读只会更吵
            contentDescription = null,
            tint = scheme.onSurface,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = title,
            style = AppTheme.typography.sectionTitle,
            color = scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (onMoreClick != null) {
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = "查看全部 $title",
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * 描边胶囊按钮 —— 模版截图 4 的 `Bookmarked / Download / Comments`。
 *
 * 形状：全圆胶囊（`md.styl` 的 `--md-sys-shape-full`）。
 * 描边 = `outline`，文字 = `onSurface`，与模版的浅描边白底一致。
 * 高度 48dp 满足最小触摸目标。
 */
@Composable
fun OutlinedCapsuleButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = if (enabled) scheme.outline else scheme.outlineVariant
    val contentColor = if (enabled) scheme.onSurface else scheme.onSurfaceVariant

    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                // 纯装饰：文字已经说明了按钮做什么
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = text,
            style = AppTheme.typography.button,
            color = contentColor,
        )
    }
}
