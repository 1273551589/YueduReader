package com.ayanami.reader.modules

import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 搜索模块。
 *
 * M0-S5 阶段：页面仍由 Legado 引擎提供（M0-S6 换成本项目的 Compose 页）。
 */
internal class SearchModule : FeatureModule {

    override val id: String = "search"

    override val name: String = "搜索"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.Search, order = 40)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "search/home") { services ->
            LegadoBridgeScreen(
                title = "搜索",
                subtitle = "搜索结果页暂由 Legado 引擎提供",
                className = LegadoActivities.SEARCH,
                args = null,
                services = services,
                failureHint = "若搜索页打不开，检查 Legado 的 SearchActivity 是否在 manifest 里。",
            )
        },
    )
}
