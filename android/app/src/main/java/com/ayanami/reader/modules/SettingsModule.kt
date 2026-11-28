package com.ayanami.reader.modules

import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 我的模块。
 *
 * M0-S5 阶段：页面仍由 Legado 引擎提供（M0-S6 换成本项目的 Compose 页）。
 */
internal class SettingsModule : FeatureModule {

    override val id: String = "settings"

    override val name: String = "我的"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.Person, order = 50)

    override val routes: List<ModuleRoute> = listOf(
        // M0-S6b：先落地书源管理（设置页本身留给 M0-S6c）
        ModuleRoute(route = "settings/home") { services ->
            com.ayanami.reader.feature.source.SourceScreen(services = services)
        },
    )
}
