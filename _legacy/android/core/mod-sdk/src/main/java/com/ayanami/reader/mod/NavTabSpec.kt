package com.ayanami.reader.mod

/**
 * 一个功能模块想在底部导航栏占的位置。
 *
 * ### 为什么是「描述」而不是「Composable」
 *
 * 如果这里直接放一个 `@Composable () -> Unit`，那 `:core:mod-sdk` 就必须
 * 依赖每个 feature 的实现 —— 方向反了（内核不该知道功能层）。
 * 所以这里只声明**元数据**：谁、叫什么、图标、排第几。
 * 真正的页面由 [FeatureModule.routes] 把路由注册进 `NavGraphBuilder`，
 * 宿主只按 `navTab` 画 Tab，不 import 任何业务页面。
 *
 * 这样加一个新 Tab 就是「实现一个 FeatureModule 并注册」，
 * `:app` 一行不用改 —— 和 Minecraft 的注册表一个思路。
 */
data class NavTabSpec(
    /** 稳定 id，也用作出租路由前缀。改了就相当于换了一个 Tab。 */
    val id: String,
    /** 底栏显示的名字。 */
    val label: String,
    /**
     * 图标标识。
     *
     * 故意用字符串而不是 `ImageVector`：`ImageVector` 是 Compose 类型，
     * 放进内核会让内核绑定 UI 框架版本。宿主侧用一张
     * `Map<String, ImageVector>` 把它翻译成图标，认不出时退回默认图标。
     */
    val icon: String,
    /** 排序权重，小的在前。同权重按 [id] 字典序，保证稳定。 */
    val order: Int = 100,
    /**
     * 是否默认选中。
     *
     * 多个模块都声明 `true` 时只有 [order] 最小的那个生效 —— 否则
     * 冷启动的默认页会随机漂移（取决于 map 遍历顺序）。
     */
    val defaultSelected: Boolean = false
) {
    init {
        require(id.isNotBlank()) { "NavTabSpec.id 不能为空" }
        require(label.isNotBlank()) { "NavTabSpec.label 不能为空（$id）" }
    }
}
