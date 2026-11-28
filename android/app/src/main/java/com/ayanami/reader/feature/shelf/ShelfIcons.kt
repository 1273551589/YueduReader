package com.ayanami.reader.feature.shelf

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 书架页需要的图标。
 *
 * ## 为什么手写
 * `material-icons-core` 只有 40 个基础图标，**没有** `GridView` / `ViewList` / `History`。
 * 它们的正式版都在 `material-icons-extended` 里，而那个 AAR 实测 34.1 MiB
 * （见 `ModuleIcons` 的说明与 DEV-017），为一个页面引入它不划算。
 *
 * 做法与 `ModuleIcons` 完全一致：把官方 Material Design Icons 仓库
 * （`@material-design-icons/svg@0.14.13`，Apache-2.0）对应图标的
 * **filled / 24px 路径数据原样搬过来**，用 `PathParser` 还原成 `ImageVector`。
 * 图形与 extended 里逐点相同（同一份 SVG 源）。
 *
 * 搜索 / 更多 用 `material-icons-core` 已有的 `Search` / `MoreVert`，不重复手写。
 */
internal object ShelfIcons {

    /** 网格视图（`grid_view`） */
    val GridView: ImageVector by lazy {
        filled(
            "Filled.GridView",
            listOf(
                "M3 3h8v8H3V3zm10 0h8v8h-8V3zM3 13h8v8H3v-8zm10 0h8v8h-8v-8z",
            ),
        )
    }

    /** 列表视图（`view_list`） */
    val ViewList: ImageVector by lazy {
        filled(
            "Filled.ViewList",
            listOf(
                "M3 14h4v-4H3v4zm0 5h4v-4H3v4zM3 9h4V5H3v4zm5 5h13v-4H8v4zm0 5h13v-4H8v4zM8 5v4h13V5H8z",
            ),
        )
    }

    /** 阅读记录 / 历史（`history`） */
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

    /** 空态用的书本图标（`menu_book`，与底栏同一形状，来源一致） */
    val MenuBook: ImageVector by lazy {
        filled(
            "Filled.MenuBook",
            listOf(
                "M21 5c-1.11-.35-2.33-.5-3.5-.5-1.95 0-4.05.4-5.5 1.5-1.45-1.1-3.55-1.5-5.5-1.5" +
                    "S2.45 4.9 1 6v14.65c0 .25.25.5.5.5.1 0 .15-.05.25-.05C3.1 20.45 5.05 20 6.5 20" +
                    "c1.95 0 4.05.4 5.5 1.5 1.35-.85 3.8-1.5 5.5-1.5 1.65 0 3.35.3 4.75 1.05" +
                    ".1.05.15.05.25.05.25 0 .5-.25.5-.5V6c-.6-.45-1.25-.75-2-1zm0 13.5" +
                    "c-1.1-.35-2.3-.5-3.5-.5-1.7 0-4.15.65-5.5 1.5V8c1.35-.85 3.8-1.5 5.5-1.5" +
                    "1.2 0 2.4.15 3.5.5v11.5z",
            ),
        )
    }

    /** `Icons.Filled.Search` 的等价物（`material-icons-core` 在 `:core:design` 里是
     *  `implementation`，`:app` 看不见 —— 所以这里手写，来源与 `ModuleIcons.Search` 相同） */
    val Search: ImageVector by lazy {
        filled(
            "Filled.Search",
            listOf(
                "M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57" +
                    "l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5" +
                    " 11.99 14 9.5 14z",
            ),
        )
    }

    /** `Icons.Filled.MoreVert` 的等价物 */
    val MoreVert: ImageVector by lazy {
        filled(
            "Filled.MoreVert",
            listOf(
                "M12 8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm0 2c-1.1 0-2 .9-2 2s.9 2 2 2" +
                    " 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z",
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
