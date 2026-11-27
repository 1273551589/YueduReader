package com.ayanami.reader.design.tokens

import androidx.compose.ui.unit.dp

/**
 * 间距令牌 —— 4dp 基准栅格。
 *
 * 来源：模版 `components/MainLayout.vue` 的页面容器 `padding 10px 8px 0`
 * （设计稿 750 宽，`pxtorem rootValue 75`，所以 10px → 10/75 rem ≈ 0.1333rem；
 * 以 375dp 视口 rem=50dp 换算 ≈ **6.7dp**，8px → **5.3dp**）。
 * 模版的原始 px 值在本项目的 dp 尺度下偏小，因此按 Part 3 §3.2 的 advice 落值：
 * 页面水平 padding 12–16dp、卡片间距 8–12dp、区块间距 24dp、4dp 栅格。
 * 逐值换算与取舍见 `docs/parity/m0s4-tokens.md`。
 */
object SpacingTokens {
    /** 4dp 栅格基准 */
    val Grid = 4.dp

    /** 页面水平 padding —— Part 3 §3.2 advice 区间 12–16dp 的下界 */
    val PageHorizontal = 12.dp

    /** 页面顶部 padding（模版 `padding 10px 8px 0` 的 `10px` → 见类注释） */
    val PageTop = 12.dp

    /** 页面底部：留出悬浮底栏 + 手势区的呼吸空间 */
    val PageBottom = 24.dp

    /** 卡片之间的间距 —— advice 区间 8–12dp */
    val CardGap = 12.dp

    /** 瀑布流两列间距 */
    val WaterfallGap = 8.dp

    /** 区块（section）之间的间距 —— advice 24dp */
    val SectionGap = 24.dp

    /** 卡片内边距 */
    val CardPadding = 12.dp

    /** 卡片内左侧封面与右侧文字列的间距 */
    val CardContentGap = 12.dp

    /** 组件内部的小间距（图标与文字之间等） */
    val InlineGap = 6.dp

    /** 徽章/胶囊之间的间距 */
    val PillGap = 4.dp

    /** 最小触摸目标 —— Part 3 §3.1④ / §3.7「≥48dp」 */
    val MinTouchTarget = 48.dp
}
