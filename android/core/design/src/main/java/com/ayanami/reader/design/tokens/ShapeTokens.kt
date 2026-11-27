package com.ayanami.reader.design.tokens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 形状令牌 —— **逐值**来自模版 `src/assets/style/md.styl:31-34`（`--md-sys-shape-*`）：
 *
 * ```styl
 * --md-sys-shape-sm: 8PX
 * --md-sys-shape-md: 12PX
 * --md-sys-shape-xl: 28PX
 * --md-sys-shape-full: 999PX
 * ```
 *
 * `md.styl` 里的 `PX`（大写）是绕过 `postcss-pxtorem` 的写法，值就是 CSS px，
 * 在 Compose 里按 1:1 当 dp 用。
 */
object ShapeTokens {
    val Sm = RoundedCornerShape(8.dp)
    val Md = RoundedCornerShape(12.dp)
    val Xl = RoundedCornerShape(28.dp)
    val Full = RoundedCornerShape(999.dp)

    val SmDp = 8.dp
    val MdDp = 12.dp
    val XlDp = 28.dp
    val FullDp = 999.dp

    /**
     * 卡片圆角。模版 `NovelCard.vue` 用 `border-radius: 20px`（设计稿 750 宽，
     * `pxtorem rootValue 75` → 20/75 = 0.2667rem ≈ 10.0dp @ 375dp 宽视口），
     * 而 `md.styl` 把 `.image-card` 覆盖成 `--md-sys-shape-md`（12）。
     * Part 3 §3.2 的 advice 是「卡片约 16」，三处不一致，取 md.styl 的 12（逐值优先于印象）。
     * 登记见 docs/parity/DEVIATIONS.md DEV-013。
     */
    val Card = Md
}
