package com.ayanami.reader.modules

import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * Pixiv模块。
 *
 * M0-S5 阶段：只交付**导航占位**，页面内容是 M0-S6 的任务。
 * 这里刻意不桥接 Legado —— 书城/Pixiv 是 Legado 没有的东西，
 * 用一个「待实现」占位比跳到一个不相干的引擎页面更诚实。
 */
internal class PixivModule : FeatureModule {

    override val id: String = "pixiv"

    override val name: String = "Pixiv"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.Palette, order = 30)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "pixiv/home") { services ->
            BridgeScreen(
                title = "Pixiv",
                subtitle = "Pixiv 模块在 M0-S6 实现（Vue 逻辑逐文件移植到 Kotlin）",
                description = "Pixiv 模块会把 pixiv-viewer-app 的 Vue 逻辑逐文件移植到 Kotlin",
                actionLabel = "重新载入",
                onAction = {},
                services = services,
            )
        },
    )
}
