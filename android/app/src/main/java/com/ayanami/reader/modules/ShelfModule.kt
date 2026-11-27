package com.ayanami.reader.modules

import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 书架模块。
 *
 * M0-S5 阶段：书架页仍由 Legado 的 `MainActivity` 提供（M0-S6 才换成自己的 Compose 页）。
 * 所以这里是一条**桥接路由**：点 tab → 真的 `startActivity` 进 Legado 书架。
 *
 * 为什么不等 M0-S6 再写：如果现在给个白屏占位，五 tab 的截图就证明不了
 * 「导航真的通了」。桥接能真实可用，且 M0-S6 换实现时**只改这一个文件**。
 */
internal class ShelfModule : FeatureModule {

    override val id: String = "shelf"

    override val name: String = "书架"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.MenuBook, order = 10)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "shelf/home") { services ->
            LegadoBridgeScreen(
                title = "书架",
                subtitle = "书架页暂由 Legado 引擎提供，M0-S6 换成本项目的 Compose 页",
                className = LegadoActivities.MAIN,
                args = null,
                services = services,
                failureHint = "若 Legado 主界面打不开，通常是 manifest 里 MainActivity 被禁用或未注册。",
            )
        },
    )
}
