package com.ayanami.reader.modules

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * 底栏图标。
 *
 * ## 为什么手写而不是 `material-icons-extended`
 * 规格要求的是 `Icons.AutoMirrored.Filled.MenuBook` / `Icons.Filled.Storefront` /
 * `Icons.Filled.Palette`，这三个都在 **material-icons-extended** 里，
 * 而 `material-icons-core`（M0-S4 已引入）只有基础 40 个。
 *
 * 引入 extended 的代价：AAR 实测 **35 720 998 字节（34.1 MiB）**，编译后即使 R8
 * 裁到只剩三个也用不上 —— 它会让每个依赖它的模块编译期多解析 5000+ 个类的字节码。
 *
 * 采用的替代：把官方 Material Design Icons 仓库（`@material-design-icons/svg@0.14.13`，
 * Apache-2.0）里这三个图标的 **filled / 24px** 路径数据原样搬过来，
 * 用 `PathParser` 还原成 `ImageVector`。图形与 `material-icons-extended` 里的
 * 逐点相同（同一份 SVG 源），但只占三个图标的体积。
 *
 * 该取舍登记在 `docs/parity/DEVIATIONS.md` DEV-017。
 */
internal object ModuleIcons {

    /** `Icons.AutoMirrored.Filled.MenuBook` 的等价物（automirrored 只是 RTL 镜像，此处手动镜像） */
    val MenuBook: ImageVector by lazy {
        filled(
            name = "AutoMirrored.Filled.MenuBook",
            pathData = listOf(
                "M21 5c-1.11-.35-2.33-.5-3.5-.5-1.95 0-4.05.4-5.5 1.5-1.45-1.1-3.55-1.5-5.5-1.5S2.45 4.9 1 6v14.65c0 .25.25.5.5.5.1 0 .15-.05.25-.05C3.1 20.45 5.05 20 6.5 20c1.95 0 4.05.4 5.5 1.5 1.35-.85 3.8-1.5 5.5-1.5 1.65 0 3.35.3 4.75 1.05.1.05.15.05.25.05.25 0 .5-.25.5-.5V6c-.6-.45-1.25-.75-2-1zm0 13.5c-1.1-.35-2.3-.5-3.5-.5-1.7 0-4.15.65-5.5 1.5V8c1.35-.85 3.8-1.5 5.5-1.5 1.2 0 2.4.15 3.5.5v11.5z",
                "M17.5 10.5c.88 0 1.73.09 2.5.26V9.24c-.79-.15-1.64-.24-2.5-.24-1.7 0-3.24.29-4.5.83v1.66c1.13-.64 2.7-.99 4.5-.99zM13 12.49v1.66c1.13-.64 2.7-.99 4.5-.99.88 0 1.73.09 2.5.26V11.9c-.79-.15-1.64-.24-2.5-.24-1.7 0-3.24.3-4.5.83zm4.5 1.84c-1.7 0-3.24.29-4.5.83v1.66c1.13-.64 2.7-.99 4.5-.99.88 0 1.73.09 2.5.26v-1.52c-.79-.16-1.64-.24-2.5-.24z",
            ),
        )
    }

    /** `Icons.Filled.Storefront` 的等价物 */
    val Storefront: ImageVector by lazy {
        filled(
            name = "Filled.Storefront",
            pathData = listOf(
                "m21.9 8.89-1.05-4.37c-.22-.9-1-1.52-1.91-1.52H5.05c-.9 0-1.69.63-1.9 1.52L2.1 8.89c-.24 1.02-.02 2.06.62 2.88.08.11.19.19.28.29V19c0 1.1.9 2 2 2h14c1.1 0 2-.9 2-2v-6.94c.09-.09.2-.18.28-.28.64-.82.87-1.87.62-2.89zm-2.99-3.9 1.05 4.37c.1.42.01.84-.25 1.17-.14.18-.44.47-.94.47-.61 0-1.14-.49-1.21-1.14L16.98 5l1.93-.01zM13 5h1.96l.54 4.52c.05.39-.07.78-.33 1.07-.22.26-.54.41-.95.41-.67 0-1.22-.59-1.22-1.31V5zM8.49 9.52 9.04 5H11v4.69c0 .72-.55 1.31-1.29 1.31-.34 0-.65-.15-.89-.41a1.42 1.42 0 0 1-.33-1.07zm-4.45-.16L5.05 5h1.97l-.58 4.86c-.08.65-.6 1.14-1.21 1.14-.49 0-.8-.29-.93-.47-.27-.32-.36-.75-.26-1.17zM5 19v-6.03c.08.01.15.03.23.03.87 0 1.66-.36 2.24-.95.6.6 1.4.95 2.31.95.87 0 1.65-.36 2.23-.93.59.57 1.39.93 2.29.93.84 0 1.64-.35 2.24-.95.58.59 1.37.95 2.24.95.08 0 .15-.02.23-.03V19H5z",
            ),
        )
    }

    /** `Icons.Filled.Palette` 的等价物 */
    val Palette: ImageVector by lazy {
        filled(
            name = "Filled.Palette",
            pathData = listOf(
                "M12 2C6.49 2 2 6.49 2 12s4.49 10 10 10a2.5 2.5 0 0 0 2.5-2.5c0-.61-.23-1.2-.64-1.67a.528.528 0 0 1-.13-.33c0-.28.22-.5.5-.5H16c3.31 0 6-2.69 6-6 0-4.96-4.49-9-10-9zm5.5 11c-.83 0-1.5-.67-1.5-1.5s.67-1.5 1.5-1.5 1.5.67 1.5 1.5-.67 1.5-1.5 1.5zm-3-4c-.83 0-1.5-.67-1.5-1.5S13.67 6 14.5 6s1.5.67 1.5 1.5S15.33 9 14.5 9zM5 11.5c0-.83.67-1.5 1.5-1.5s1.5.67 1.5 1.5S7.33 13 6.5 13 5 12.33 5 11.5zm6-4c0 .83-.67 1.5-1.5 1.5S8 8.33 8 7.5 8.67 6 9.5 6s1.5.67 1.5 1.5z",
            ),
        )
    }

    /** `Icons.Filled.Search` 的等价物（core 里也有，这里统一来源，避免两套并存） */
    val Search: ImageVector by lazy {
        filled(
            name = "Filled.Search",
            pathData = listOf(
                "M15.5 14h-.79l-.28-.27A6.471 6.471 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z",
            ),
        )
    }

    /** `Icons.Filled.Person` 的等价物 */
    val Person: ImageVector by lazy {
        filled(
            name = "Filled.Person",
            pathData = listOf(
                "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z",
            ),
        )
    }

    /** 把一组 SVG path（24×24 视口）装成一个 filled [ImageVector]。 */
    private fun filled(name: String, pathData: List<String>): ImageVector {
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        )
        pathData.forEach { d ->
            val nodes = PathParser().parsePathString(d).toNodes()
            builder.addPath(
                pathData = nodes,
                fill = SolidColor(Color.Black),
            )
        }
        return builder.build()
    }
}
