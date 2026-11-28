package com.ayanami.reader.modules

import com.ayanami.reader.feature.shelf.ShelfScreen
import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 书架模块。
 *
 * ## 历史
 * M0-S5 阶段这里是一条**桥接路由**：点 tab 就 `startActivity` 进 Legado 的
 * `MainActivity`。当时的理由写在 `M0-S5-evidence.md` —— 桥接能真实可用，
 * 且换实现时只改这一个文件。
 *
 * ## 现在（M0-S6a）
 * 换成了本项目自己的 Compose 书架页 [ShelfScreen]：
 * 数据从真实 Room 读（`BookDao` / `BookGroupDao`），点书进引擎阅读器。
 * **桥接的那一行就是这条替换的唯一改动点** —— 当初的设计意图兑现了。
 */
internal class ShelfModule : FeatureModule {

    override val id: String = "shelf"

    override val name: String = "书架"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.MenuBook, order = 10)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "shelf/home") { services ->
            ShelfScreen(services = services)
        },
    )
}
