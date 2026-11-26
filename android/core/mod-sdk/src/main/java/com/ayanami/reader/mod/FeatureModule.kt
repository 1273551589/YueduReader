package com.ayanami.reader.mod

import androidx.compose.runtime.Composable

/**
 * 功能模块 SPI —— 一个 Tab（或一组无 Tab 的页面）就是一个实现。
 *
 * ### 契约
 *
 * - [id] 全局唯一。重复注册是**配置错误**，注册表会拒绝并记日志，
 *   而不是悄悄覆盖（覆盖会让「为什么我的模块没生效」变成玄学）。
 * - [content] 只负责画**自己的首页**。要跳到别的页面用 [Navigator]，
 *   不要自己持有 `NavHostController`。
 * - 实现里**不许** new 宿主，[HostServices] / [Navigator] 由宿主传入。
 *
 * ### 为什么不给模块 `NavGraphBuilder`
 *
 * 见 [Navigator] 的文档：`routes()` 里拿不到 composable 作用域的导航控制器，
 * 页面内回调无处可去；且多模块共用一个图会让路由名变成隐式契约。
 * 现在路由由宿主统一定义，模块只声明「我的首页长什么样」。
 */
interface FeatureModule {

    /** 全局唯一 id，例如 `"shelf"`。 */
    val id: String

    /** 人类可读的名字，用于设置页里列「已加载模块」。 */
    val name: String

    /**
     * 要在底栏占的位置。
     *
     * `null` = 这个模块没有独立 Tab（比如「设置」挂在别人的入口里），
     * 但它仍然可以是被跳转的目标。
     */
    val navTab: NavTabSpec?

    /**
     * 这个模块的首页内容。
     *
     * @param host 宿主能力（加书架、开阅读器…）
     * @param nav  导航能力
     */
    @Composable
    fun content(host: HostServices, nav: Navigator)
}
