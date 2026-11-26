package com.ayanami.reader.mod

/**
 * 宿主给功能模块的导航能力。
 *
 * ### 为什么不让模块自己操作 `NavGraphBuilder`
 *
 * 第一版设计是 `fun routes(nav: NavGraphBuilder, host: HostServices)`。
 * 写起来就发现两处硬伤：
 *
 * 1. **页面内的回调无处可去** —— `ShelvesScreen` 需要 `onSearch` / `onSources`
 *    这类"跳到另一个页面"的回调，而 `routes()` 里根本拿不到导航控制器
 *    （lambda 捕获的 `NavHostController` 在 Compose 里是 composable 作用域的东西）。
 * 2. **路由名变成跨模块的隐式契约** —— 三个模块各自往同一个图里塞路由，
 *    谁也不知道 `"book"` 有没有被别人占，改名即断。
 *
 * 所以改成：模块只声明「我有一个 Tab、我的首页是这么一块 Composable」，
 * 跨页面的动作走 [HostServices] 与这个 [Navigator]。
 * 路由集中由宿主定义，模块**不需要**知道别人的路由名。
 */
interface Navigator {

    /** 推入一个宿主定义的路由（如打开详情页）。 */
    fun push(route: String)

    /** 返回上一页。 */
    fun back()

    /** 切到底部某个 Tab（按 [NavTabSpec.id]）。 */
    fun switchTab(tabId: String)
}
