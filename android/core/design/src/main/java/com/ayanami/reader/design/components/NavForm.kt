package com.ayanami.reader.design.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/**
 * 宽度断点（与 MD3 / `WindowSizeClass` 的定义一致）。
 *
 * | 类别 | 宽度 | 导航形态 |
 * |---|---|---|
 * | Compact | < 600dp | 底部悬浮栏 |
 * | Medium | 600–839dp | 左侧 rail |
 * | Expanded | ≥ 840dp | 左侧 rail |
 *
 * ## 为什么不直接用 `material3-window-size-class`
 * 那个产物在 material3 1.4 里已被 androidx.window 的新 API 取代，
 * 引入它会带来一条「已废弃」的编译告警（C8 要求零警告）。
 * 而这里需要的只有一件事：**按宽度选导航形态**。断点值与 MD3 相同，
 * 用 `LocalConfiguration.screenWidthDp` 判一下就够，零新增依赖、零告警。
 * 该取舍登记在 `M0-S5-evidence.md` 的 C4。
 */
enum class NavForm { Bottom, Rail }

/** 由宽度（dp）决定导航形态。 */
fun navFormFor(widthDp: Int): NavForm =
    if (widthDp < 600) NavForm.Bottom else NavForm.Rail

/** 当前窗口的导航形态，随配置变化自动重组。 */
@Composable
fun currentNavForm(): NavForm {
    val widthDp = LocalConfiguration.current.screenWidthDp
    return navFormFor(widthDp)
}

/**
 * 「内容区滚到哪儿了」的最小信号，供底栏判断该隐藏还是出现。
 *
 * 只有两个方向的累积量 —— 不持有 LazyListState，因为 M0-S5 的内容区大多是
 * Legado 的 Activity（桥接页），根本不会有 Compose 的滚动状态。
 *
 * 语义（Part 3 §3.3「滚动下移隐藏 / 上移出现」）：
 * - 向下累计超过 [HideThresholdDp] 就隐藏
 * - 只要向上滚了 [RevealThresholdDp]，立刻出现
 * - 滚到顶部（[onScrolledToTop]）无条件出现
 */
@Stable
class NavBarScrollState(initiallyVisible: Boolean = true) {

    var visible by mutableStateOf(initiallyVisible)
        private set

    /** 向下累积的未处理位移（dp）；向上滚时递减。 */
    private var downAccum = 0f

    fun onScrolled(deltaDp: Float) {
        if (deltaDp > 0f) {
            downAccum += deltaDp
            if (visible && downAccum > HideThresholdDp) {
                visible = false
            }
        } else if (deltaDp < 0f) {
            downAccum += deltaDp
            if (downAccum < RevealThresholdDp) {
                downAccum = RevealThresholdDp
                if (!visible) visible = true
            }
        }
    }

    fun onScrolledToTop() {
        downAccum = 0f
        visible = true
    }

    companion object {
        /** 向下滚多少 dp 才隐藏（规格：>160dp）。 */
        const val HideThresholdDp = 160f

        /** 向上滚多少 dp 就重新出现。 */
        const val RevealThresholdDp = -24f

        val Saver: Saver<NavBarScrollState, Boolean> = Saver(
            save = { it.visible },
            restore = { NavBarScrollState(it) },
        )
    }
}

/** 跨配置变更加可保存的 [NavBarScrollState]。 */
@Composable
fun rememberNavBarScrollState(): NavBarScrollState =
    rememberSaveable(saver = NavBarScrollState.Saver) { NavBarScrollState() }

/** 底栏高度，宿主留出内容区 padding 用。 */
val BottomBarReservedHeight = 72.dp
