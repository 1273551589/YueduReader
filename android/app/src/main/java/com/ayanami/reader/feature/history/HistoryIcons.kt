package com.ayanami.reader.feature.history

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 历史页需要、而 `material-icons-core` 里没有的图标。
 *
 * ## 为什么手写（与 `ShelfIcons` 同一原因）
 * `material-icons-core` 只有 40 个基础图标；`Delete` / `Close` / `ArrowBack` 之外的
 * 都不在里面，而 `material-icons-extended` 实测 34.1 MiB（DEV-017），为一个页面引入不划算。
 * 这里把官方 Material Design Icons 仓库对应图标的 **filled / 24px 路径数据原样搬过来**，
 * 用 `PathParser` 还原成 `ImageVector`，图形与 extended 逐点相同（同一份 SVG 源）。
 *
 * `material-icons-core` 在 `:core:design` 里是 `implementation`，`:app` 看不见，
 * 所以 `Search` / `MoreVert` 这类也用本地拷贝（`ShelfIcons` 里已有一份，本文件按包自足）。
 */
internal object HistoryIcons {

    /** 删除（`delete`） */
    val Delete: ImageVector by lazy {
        filled(
            "Filled.Delete",
            listOf(
                "M6 19c0 1.1.9 2 2 2h8c1.1 0 2-.9 2-2V7H6v12zM19 4h-3.5l-1-1h-5l-1 1H5v2h14V4z",
            ),
        )
    }

    /** 关闭 / 清除（`close`） */
    val Close: ImageVector by lazy {
        filled(
            "Filled.Close",
            listOf(
                "M19 6.41L17.59 5 12 10.59 6.41 5 5 6.41 10.59 12 5 17.59 6.41 19 12 13.41" +
                    " 17.59 19 19 17.59 13.41 12z",
            ),
        )
    }

    /** 返回（`arrow_back`） */
    val ArrowBack: ImageVector by lazy {
        filled(
            "Filled.ArrowBack",
            listOf("M20 11H7.83l5.59-5.59L12 4l-8 8 8 8 1.41-1.41L7.83 13H20v-2z"),
        )
    }

    /** 搜索（`search`，与 `ShelfIcons.Search` 同一路径） */
    val Search: ImageVector by lazy {
        filled(
            "Filled.Search",
            listOf(
                "M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59" +
                    " 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5" +
                    "S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
            ),
        )
    }

    /** 更多（`more_vert`） */
    val MoreVert: ImageVector by lazy {
        filled(
            "Filled.MoreVert",
            listOf(
                "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2" +
                    " 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
            ),
        )
    }

    /** 历史（`history`，与 `ShelfIcons.History` 同一路径） */
    val History: ImageVector by lazy {
        filled(
            "Filled.History",
            listOf(
                "M13 3a9 9 0 0 0-9 9H1l3.89 3.89.07.14L9 12H6c0-3.87 3.13-7 7-7" +
                    "s7 3.13 7 7-3.13 7-7 7c-1.93 0-3.68-.79-4.94-2.06l-1.42 1.42" +
                    "A8.954 8.954 0 0 0 13 21a9 9 0 0 0 0-18z",
                "M12 8v5l4.28 2.54.72-1.21-3.5-2.08V8H12z",
            ),
        )
    }

    private fun filled(name: String, pathData: List<String>): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        pathData.forEach { d ->
            builder.addPath(
                pathData = PathParser().parsePathString(d).toNodes(),
                fill = SolidColor(Color.Black),
            )
        }
        return builder.build()
    }
}
