package com.ayanami.reader.modsdk

import androidx.compose.runtime.Composable

/**
 * 一个可插拔功能模块的声明。
 *
 * ## 为什么要有这层
 *
 * R-ARC-2 要求宿主**零硬编码业务页面**：底栏有几个 tab、点进去显示什么，
 * 只能由「谁注册了自己」决定，不能由宿主里的 `when (id) { ... }` 决定。
 *
 * 于是模块把自己的四件事声明出来：
 * 1. [id]     —— 稳定标识（一旦发布不可改，MOD 与设置项会引用它）
 * 2. [name]   —— 底栏标签的显示名
 * 3. [navTab] —— 是否占底栏、用什么图标、排第几；`null` 表示「不占底栏」（详情页类模块）
 * 4. [routes] —— 该模块提供的页面路由；第一个路由就是点 tab 时渲染的页面
 *
 * 宿主只消费 [FeatureModuleRegistry]，永远不认识具体模块类型。
 */
interface FeatureModule {

    /** 唯一标识。发布后不可修改。 */
    val id: String

    /** 底栏/调试列表里的显示名。 */
    val name: String

    /** 底栏 tab 声明；`null` = 不占底栏。 */
    val navTab: NavTab?

    /**
     * 本模块提供的路由。
     *
     * 约定：**第一个路由是 tab 的落地页**。声明了 [navTab] 的模块必须至少有一个路由
     * （`RouteRegistrationTest.everyNavTabRouteResolves` 会守住这一点）。
     */
    val routes: List<ModuleRoute>

    /**
     * 可选：模块被卸载/禁用时要做的清理。M0-S5 的模块都是无状态的，默认空实现。
     */
    fun onUnload() {
        // 默认无清理动作
    }
}

/**
 * 模块在底栏上的一格。
 *
 * 只有 [icon] 和 [order] —— 名称来自 [FeatureModule.name]，
 * 页面的 key 来自 `routes.first().route`。这样宿主不需要额外的字段就能画完整格底栏。
 *
 * @property order 越大越靠右。排序在 [FeatureModuleRegistry.tabs] 里做，同一 order 按注册顺序。
 */
data class NavTab(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val order: Int,
)

/**
 * 一条路由：一个 key + 一段 Compose 内容。
 *
 * [content] 拿到的是 [HostServices] 而不是 Activity/Context —— 模块只能用宿主明确
 * 暴露的能力（R-ARC-3），拿不到就不该拿。
 *
 * @property route 全局唯一的路由 key，形如 `"模块id/页面"`（如 `"shelf/main"`）。
 */
data class ModuleRoute(
    val route: String,
    val content: @Composable (HostServices) -> Unit,
)
