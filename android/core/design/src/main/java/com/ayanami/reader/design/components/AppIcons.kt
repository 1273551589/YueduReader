package com.ayanami.reader.design.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 线框图标（line style）。
 *
 * Part 3 §3.4③ 要求分区标题的图标是**线框**（截图里的王冠 / 星芒 / 行星）。
 * `material-icons-core` 只提供 filled 变体，所以三个分区图标按 24×24 网格手写路径，
 * 描边宽度 2dp、圆头圆角，视觉上与 filled 图标区分但同一套重量。
 *
 * 其余（箭头、搜索、关闭等）直接用 `material-icons-core`：
 * 它们是 UI 控件而非品牌装饰，形状一致性比「线框」更重要。
 */
object AppIcons {

    /** 王冠 —— 对应模版截图 1 的 `👑 Ranking` */
    val Crown: ImageVector by lazy { lineIcon("Crown") { crown() } }

    /** 星芒 —— 对应 `✦ Pixivision` */
    val Sparkle: ImageVector by lazy { lineIcon("Sparkle") { sparkle() } }

    /** 行星 —— 对应 `🪐 Popular` */
    val Planet: ImageVector by lazy { lineIcon("Planet") { planet() } }

    /** 右尖括号 —— 分区标题的 `＞`（AutoMirrored：RTL 下自动翻转） */
    val ChevronRight: ImageVector
        get() = Icons.AutoMirrored.Filled.KeyboardArrowRight
}

/** 用 24×24 网格 + 2dp 描边构造一个线框图标 */
private fun lineIcon(
    name: String,
    strokeWidth: Float = 2f,
    pathBuilder: PathBuilder.() -> Unit,
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
).apply {
    path(
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = pathBuilder,
    )
}.build()

/** 王冠：底边 + 三个尖角 */
private fun PathBuilder.crown() {
    moveTo(3f, 8f)
    lineTo(6.5f, 12f)
    lineTo(12f, 5f)
    lineTo(17.5f, 12f)
    lineTo(21f, 8f)
    lineTo(19f, 19f)
    lineTo(5f, 19f)
    close()
}

/** 四角星芒 */
private fun PathBuilder.sparkle() {
    moveTo(12f, 3f)
    lineTo(13.9f, 9.1f)
    lineTo(20f, 11f)
    lineTo(13.9f, 12.9f)
    lineTo(12f, 19f)
    lineTo(10.1f, 12.9f)
    lineTo(4f, 11f)
    lineTo(10.1f, 9.1f)
    close()
}

/** 行星：一个圆 + 一道斜环 */
private fun PathBuilder.planet() {
    moveTo(12f, 4f)
    arcToRelative(8f, 8f, 0f, true, false, 0.01f, 0f)
    close()
    moveTo(4.5f, 15.5f)
    quadTo(12f, 20f, 19.5f, 8.5f)
}
