package com.ayanami.reader.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 「内容滚下去 → 底栏收起 / 滚回来 → 底栏出现」的状态机（Part 3 §3.3 的
 * *Scrolling down past 160 slides the bar out*）。
 *
 * ## 为什么状态在 `:core:design` 而不是在宿主里
 * 两件事同时需要它：
 * 1. 宿主（`HostScaffold`）需要读 [visible] 喂给 [FloatingNavBar] 的 `visible` 参数；
 * 2. 内容页（书架）需要**上报**滚动量 —— 只有内容页自己知道往哪滚。
 *
 * 而 `ModuleRoute.content` 的签名是固定的 `@Composable (HostServices) -> Unit`，
 * 不能给模块加参数；模块也不该为了隐藏底栏去认识宿主。于是用 CompositionLocal
 * 表达这条**单向信号**，与 `HostContentController`（回顶信号）同一套思路。
 *
 * ## 方向约定（容易搞反，写清楚）
 * 这里吃的是 Compose 嵌套滚动的 `available.y`：
 * - 手指向上推、内容往下翻（用户「向下滚动」）→ `delta < 0`
 * - 手指向下拉、内容往上回（用户「向上滚动」）→ `delta > 0`
 *
 * 所以：`delta < 0` 累计，超过阈值就收起；`delta > 0` **立刻**回来并把累计清零。
 *
 * 阈值用 px 存：dp→px 需要 density，构造时由 [rememberNavBarAutoHideState] 换算一次，
 * 避免每次事件都查 density。
 */
class NavBarAutoHideState internal constructor(
    private val hideThresholdPx: Float,
) {

    /** 底栏当前是否应该可见。初值 true（刚进页面不该是收起的）。 */
    var visible: Boolean by mutableStateOf(true)
        private set

    /** 同方向累计的下滑距离（px）。换方向即清零。 */
    private var accumulatedDownPx: Float = 0f

    /**
     * 内容区上报一次滚动增量。
     *
     * @param deltaY Compose 嵌套滚动的 `available.y`：负 = 用户往下翻内容。
     */
    fun onScroll(deltaY: Float) {
        when {
            deltaY < 0f -> {
                accumulatedDownPx += -deltaY
                if (visible && accumulatedDownPx > hideThresholdPx) {
                    visible = false
                }
            }

            deltaY > 0f -> {
                // 「向上滚任意」就回来 —— 不设阈值，模版也是这个手感。
                accumulatedDownPx = 0f
                if (!visible) visible = true
            }
        }
    }

    /** 无条件展开（切 tab、换分组、内容重建时调用，避免「回来就没底栏」）。 */
    fun expand() {
        accumulatedDownPx = 0f
        if (!visible) visible = true
    }
}

/**
 * 供宿主 `provide`、内容页 `consume` 的通道。
 *
 * 默认 `null`：模块的独立预览 / 单元测试里没有宿主，此时内容页应当完全不理会它
 * （`LocalNavBarAutoHide.current?.onScroll(...)` 自然变成空操作）。
 */
val LocalNavBarAutoHide = staticCompositionLocalOf<NavBarAutoHideState?> { null }

/**
 * 建一个状态机的便捷入口：把 dp 阈值换成 px。
 *
 * 只在 `AppTheme`/`HostScaffold` 这一层调用一次，然后 provide 下去。
 */
@Composable
fun rememberNavBarAutoHideState(threshold: Dp = 160.dp): NavBarAutoHideState {
    val density = LocalDensity.current
    val px = with(density) { threshold.toPx() }
    // 阈值只在密度变化（分屏 / 字体缩放）时才需要重算
    return remember(px) { NavBarAutoHideState(px) }
}
