package com.ayanami.reader.modules

import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 书城模块。
 *
 * M0-S5 阶段：只交付**导航占位**，页面内容是 M0-S6 的任务。
 * 这里刻意不桥接 Legado —— 书城/Pixiv 是 Legado 没有的东西，
 * 用一个「待实现」占位比跳到一个不相干的引擎页面更诚实。
 */
internal class StoreModule : FeatureModule {

    override val id: String = "store"

    override val name: String = "书城"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.Storefront, order = 20)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "store/home") { services ->
            BridgeScreen(
                title = "书城",
                subtitle = "书城页在 M0-S6 实现；此处先占位，底栏与导航已打通",
                description = "书城页会按 Legado 的发现页 / 分类体系重建为 Compose 页面",
                actionLabel = "重新载入",
                onAction = {},
                services = services,
            )
        },
    )
}
