package com.ayanami.reader.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.theme.AppTheme

/**
 * 宽屏（Medium / Expanded）下的左侧导航栏。
 *
 * ## 为什么要两种导航
 * Part 3 §3.3 的底栏是为竖屏手机设计的「悬浮胶囊」；横屏/平板上把同一根胶囊
 * 贴到底部会让内容区高度被白白吃掉 56dp，且点击目标离拇指很远。
 * MD3 的惯例是宽度 ≥600dp 切到 `NavigationRail`。
 *
 * ## 与 [FloatingNavBar] 的关系
 * **同一个数据源**（同样的 `NavItem` 列表 + 同样的 `selectedIndex` + 同样的两个回调），
 * 只是排布方向不同。宿主的 `HostScaffold` 因此只需换一个组件，不必维护两套状态。
 *
 * ## 尺寸
 * 宽 80dp（MD3 rail 标准）、最小高 56dp 一格、图标 24dp、标签 11sp（与底栏同一个
 * `AppTheme.typography.navLabel`，保证切屏时字号不跳）。
 */
@Composable
fun NavRail(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onTabReselected: ((Int) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val container = scheme.surfaceContainer.copy(alpha = 0.80f)
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .fillMaxHeight()
            .widthIn(min = 80.dp, max = 80.dp)
            .padding(vertical = 12.dp, horizontal = 8.dp)
            .clip(shape)
            .background(container)
            .selectableGroup(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEachIndexed { index, item ->
            NavRailItem(
                item = item,
                selected = index == selectedIndex,
                onClick = {
                    // 与 FloatingNavBar 完全一致的分派语义：切换 vs 重复点当前项。
                    if (index == selectedIndex) {
                        onTabReselected?.invoke(index)
                    } else {
                        onSelect(index)
                    }
                },
            )
        }
    }
}

@Composable
private fun NavRailItem(
    item: NavItem,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val pillColor = if (selected) scheme.primaryContainer else Color.Transparent

    Column(
        modifier = Modifier
            .heightIn(min = 56.dp)
            .widthIn(min = 64.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = item.contentDescription
            }
            .padding(vertical = 6.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .background(pillColor, RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = item.label,
                    style = AppTheme.typography.navLabel,
                    color = contentColor,
                    maxLines = 1,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}
