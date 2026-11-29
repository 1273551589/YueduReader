package com.ayanami.reader.feature.store

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 可折叠的筛选块（R-STR-7）。
 *
 * ## 交互设计（照规格原文）
 * > on scroll the three rows collapse into one summary line
 * > `Fantasy · All-ages · All sources · Recently updated ▾` (tap to expand)
 * > via `NestedScrollConnection`; ≥80% of the viewport remains.
 *
 * 规则：
 * - **向下滚（手指上推，内容向上走）→ 收起**
 * - **向上滚 → 展开**
 * - **点摘要行 → 手动切换**
 * - 收起后只留一行摘要，显示当前筛选状态
 *
 * ## 为什么用 NestedScrollConnection 而不是监听列表位置
 * 监听 `firstVisibleItemIndex` 分不清「用户手动滑到顶部」和「惯性回弹」。
 * `NestedScrollConnection` 拿到的是**原始滚动增量**，
 * 能准确判断方向。
 *
 * ## 为什么要设阈值
 * 不设阈值时，任何一个像素的滚动都会切换状态，
 * 手指轻微抖动就会反复折叠/展开（视觉上像抽搐）。用 8px 起始 + 累计 40px 才切换。
 */
internal class FilterCollapseState {
    var collapsed by mutableStateOf(false)
        private set

    /** 同方向累计的滚动量（反向时清零） */
    private var accumulated = 0f

    fun onScroll(delta: Float) {
        // ⚠️ Compose 的 NestedScrollConnection 里，
        // `available.y < 0` = 手指上推 = 内容向上滚 = 用户在**往下看** → 收起
        // 一开始我按「delta > 0」判断，实测日志显示真机上滑时 delta 全是负数，
        // 导致折叠永远不触发（累计恒为 0）。
        val scrollingDown = delta < 0

        if (accumulated != 0f && (accumulated < 0) != scrollingDown) {
            // 方向变了 → 清零重新累计（避免上下抖动攒够阈值）
            accumulated = 0f
        }

        accumulated += delta

        if (!collapsed && accumulated < -THRESHOLD) {
            collapsed = true
            accumulated = 0f
        } else if (collapsed && accumulated > THRESHOLD) {
            collapsed = false
            accumulated = 0f
        }
    }

    fun toggle() {
        collapsed = !collapsed
        accumulated = 0f
    }

    /** 筛选条件变了 → 自动展开（用户正在操作，收起会让他看不到效果） */
    fun expandForInteraction() {
        if (collapsed) {
            collapsed = false
            accumulated = 0f
        }
    }

    companion object {
        /** 累计滚动多少像素才切换（避免手抖反复切） */
        private const val THRESHOLD = 40f
    }
}

/** 供列表用的 NestedScrollConnection。 */
internal fun filterCollapseConnection(state: FilterCollapseState): NestedScrollConnection =
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            state.onScroll(available.y)
            return Offset.Zero
        }
    }

/**
 * 一行摘要：`玄幻 · 全年龄 · 全部源 · 默认 ▾`
 *
 * 收起时显示这一行；展开时它也在顶部（点它可收起）。
 */
@Composable
internal fun FilterSummaryLine(
    filter: StoreFilterState,
    collapsed: Boolean,
    totalCount: Int,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = summaryOf(filter),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "$totalCount 本",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        // 展开/收起箭头（▾ / ▴）
        Text(
            text = "▾",
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.rotate(if (collapsed) -90f else 0f),
        )
    }
}

/**
 * 摘要文案。
 *
 * 格式照规格：`Fantasy · All-ages · All sources · Recently updated`
 */
internal fun summaryOf(filter: StoreFilterState): String {
    val parts = ArrayList<String>(4)

    parts.add(filter.mainCategory?.let { labelOfMainCategory(it) } ?: "全部分类")

    parts.add(
        when (filter.adultMode) {
            StoreFilterState.AdultMode.All -> "全部分级"
            StoreFilterState.AdultMode.Safe -> "全年龄"
            StoreFilterState.AdultMode.Adult -> "成人"
        },
    )

    parts.add(if (filter.sourceUrl == null) "全部源" else "单个源")

    parts.add(filter.sort.label)

    return parts.joinToString(" · ")
}

/** 分类 id → 中文标签（与 UI 侧保持一致）。 */
internal fun labelOfMainCategory(id: String): String = when (id) {
    "fantasy" -> "玄幻"
    "wuxia-xianxia" -> "武侠仙侠"
    "urban-romance" -> "都市言情"
    "sci-fi-apocalypse" -> "科幻末世"
    "mystery-supernatural" -> "悬疑灵异"
    "history-military" -> "历史军事"
    "light-novel" -> "轻小说"
    "gaming" -> "游戏"
    "fan-fiction" -> "同人"
    else -> "其他"
}
