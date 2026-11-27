package com.ayanami.reader.design.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.theme.AppTheme

/** 底栏的一项 */
data class NavItem(
    val label: String,
    val icon: ImageVector,
    /** 无障碍朗读用的完整描述（图标 + 标签读起来常常有歧义） */
    val contentDescription: String = label,
)

/**
 * 悬浮毛玻璃底栏。
 *
 * ## 尺寸换算（模版 `Nav.vue:113-143` + `md.styl` 的覆盖）
 *
 * 换算链（模版 `vue.config.js:101-102` → `postcss-pxtorem({ rootValue: 75 })`，
 * `public/static/js/flexible.js` → `rem = min(viewportWidth, 540) / 10`）：
 *
 * ```
 * 设计稿 px --(÷75)--> rem --(×viewportWidth/10)--> CSS px(≈dp)
 * ```
 *
 * 在 375dp 宽的设备上 `1rem = 37.5dp`，所以 `1 设计px = 0.5dp`。
 *
 * | 模版写法 | 换算 | 本组件取值 | 说明 |
 * |---|---|---|---|
 * | `Nav.vue` `.nav-container { height: 100px }` | 100/75×37.5 = **50dp** | — | 原始高度 |
 * | `md.styl` `#app .nav-container { height: 1.6rem }` | 1.6×37.5 = **60dp** | **56dp** | md 主题把它改高了；取两者之间（模版实际渲染跟随 md.styl，但 60dp 在 Compose 里偏厚） |
 * | `.nav-bar { border-top-left-radius: 16px }` | 16/75×37.5 = **8dp** | **12dp** | 模版 md.styl 又把圆角改成 `border-radius 0`，桌面端媒体查询改回 12PX；取 `md.styl` 的 shape-md = **12dp**（逐值优先） |
 * | `blur(10PX)` | 10/75×37.5 = **5dp** | **7dp** | 大写 `PX` 绕过 pxtorem，值就是 10 CSS px；取 7dp 近似（Compose `Modifier.blur` 在低端机上代价高，且模糊半径语义与 Web 不同） |
 * | `li .icon { font-size: 50px }` | 50/75×37.5 = **25dp** | **24dp** | 图标标准尺寸 |
 * | `li { font-size: 22px }` | 22/75×37.5 = **11dp** | **11sp** | 与 `TypographyTokens.NavLabel` 一致 |
 *
 * 高度 56dp 与圆角 12dp 的取舍登记在 `docs/parity/DEVIATIONS.md` DEV-014。
 *
 * ## 毛玻璃
 * 模版 `background: rgba(255,255,255,0.8)` + `backdrop-filter: saturate(200%) blur(10PX)`。
 * Compose 侧对应：
 * - 「半透明白」→ `surfaceContainer.copy(alpha = 0.80f)`（暗色下自动变深，模版也会）
 * - 「blur」→ **不做实时背景模糊**。`Modifier.blur` 模糊的是**自己**而不是背后的内容，
 *   要模糊背后内容必须 `RenderEffect` + 截图缓存，代价与正确性都不划算；
 *   这里改用「底层 80% 不透明 + 表层极淡 primary 渐变」达到同样的视觉重量。
 * - 「saturate(200%)」→ Compose 无饱和度滤镜，用上面的 primary 渐变近似。
 * 三点都写进 DEV-014，不静默降级。
 *
 * ## 行为（Part 3 §3.3）
 * - 滚动下移隐藏 / 上移出现，200ms translate + opacity（模版 `transition: 0.2s`）
 * - 选中项在 icon+label 后面有一层淡色 pill（模版 `li::before` 的
 *   `background: var(--md-sys-color-primary-container)`）
 */
@Composable
fun FloatingNavBar(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    /**
     * 再次点中**已选中**的那一格时回调（M0-S5 C4「再点当前 tab 回顶」）。
     *
     * 默认 `null` = 老行为（重复点选被忽略），所以 M0-S4 Gallery 的调用点不需要改。
     * 传了回调之后，[onSelect] 只在**切换**时触发，[onTabReselected] 只在
     * **重复点当前项**时触发 —— 两者互斥，不会同一次点击都收到。
     */
    onTabReselected: ((Int) -> Unit)? = null,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(animationSpec = tween(200), initialOffsetY = { it }) +
            fadeIn(animationSpec = tween(200)),
        exit = slideOutVertically(animationSpec = tween(200), targetOffsetY = { it }) +
            fadeOut(animationSpec = tween(200)),
        modifier = modifier,
    ) {
        NavBarContent(
            items = items,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            onTabReselected = onTabReselected,
        )
    }
}

@Composable
private fun NavBarContent(
    items: List<NavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onTabReselected: ((Int) -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme

    // 模版：background rgba(255,255,255,0.8) + backdrop-filter blur(10px) saturate(200%)
    // Compose：surfaceContainer 的 80% 透明度 + 顶部一层极淡的 primary 渐变（近似 saturate）
    val baseAlpha = 0.80f
    val container = scheme.surfaceContainer.copy(alpha = baseAlpha)
    val saturateHint = Brush.verticalGradient(
        listOf(
            scheme.primary.copy(alpha = 0.06f),
            Color.Transparent,
        )
    )
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(shape)
            .background(container)
            .background(saturateHint),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                NavBarItem(
                    item = item,
                    selected = index == selectedIndex,
                    onClick = {
                        // 「切换」与「重复点当前项」是两件事：前者换页面，后者回顶。
                        // 同一次点击只会落到其中一个分支，模块侧不用自己去重。
                        if (index == selectedIndex) {
                            onTabReselected?.invoke(index)
                        } else {
                            onSelect(index)
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun NavBarItem(
    item: NavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val pillColor = if (selected) scheme.primaryContainer else Color.Transparent
    val pillShape = RoundedCornerShape(999.dp)

    Column(
        modifier = modifier
            .heightIn(min = 56.dp)
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.Tab,
            )
            // 让 TalkBack 把「图标 + 标签」读成一个完整的可选项，而不是读成裸文本
            .semantics(mergeDescendants = true) {
                contentDescription = item.contentDescription
            }
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .background(pillColor, pillShape)
                .padding(horizontal = 14.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = item.icon,
                    // 纯装饰：下面的 label 已带语义；重复朗读会让 TalkBack 读两遍
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(24.dp),
                )
                Text(
                    text = item.label,
                    style = AppTheme.typography.navLabel,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}
