package com.ayanami.reader.mod

/**
 * 功能模块注册表 —— 对应 Minecraft 的 `Registry`。
 *
 * ### 设计要点（踩过的坑都在这里）
 *
 * 1. **加载顺序必须确定**：用 [LinkedHashMap]，注册表遍历顺序 = 注册顺序，
 *    再由 [NavTabSpec.order] 决定展示顺序。不用 `HashMap` —— 它的遍历顺序
 *    会随 hashCode 变化，冷启动时默认 Tab 会漂。
 *
 * 2. **重复 id 不覆盖**：`register` 会拒绝并记进 [errors]。
 *    静默覆盖是「模块不生效」最难查的一类问题。
 *
 * 3. **路由前缀校验**：`routes()` 里注册的路由必须以 `id` 开头，
 *    否则两个模块可能撞同一个路由名（NavHost 会直接崩）。
 *    这里没法在注册时静态检查 `NavGraphBuilder` 的内容，
 *    所以校验放在 [FeatureModule.routes] 的文档契约 + 宿主 debug 断言里。
 *
 * 4. **坏模块不 crash**：[register] 只校验元数据；[routes] 里抛异常
 *    由宿主侧 try/catch（见 `:app` 的 NavHost 构建），一个模块炸了
 *    不该让整个 App 白屏。
 */
class FeatureRegistry {

    private val modules = LinkedHashMap<String, FeatureModule>()

    /** 注册期发现的错误。UI 可以列出来，别让用户猜。 */
    private val errorList = ArrayList<String>()

    val errors: List<String> get() = errorList.toList()

    /** 已注册模块（注册顺序）。 */
    val all: List<FeatureModule> get() = modules.values.toList()

    val size: Int get() = modules.size

    /**
     * 注册一个模块。
     *
     * @return 是否注册成功。重复 id / 空 id 会失败并记错误。
     */
    fun register(module: FeatureModule): Boolean {
        val id = module.id
        if (id.isBlank()) {
            errorList.add("${module.javaClass.simpleName}：FeatureModule.id 为空，已跳过")
            return false
        }
        if (modules.containsKey(id)) {
            val existing = modules.getValue(id)
            errorList.add(
                "模块 id 重复：'$id' 已被 ${existing.javaClass.simpleName} 占用，" +
                    "${module.javaClass.simpleName} 已跳过"
            )
            return false
        }
        // Tab id 也要唯一 —— 否则底栏两个 Tab 都是「选中」状态
        val tab = module.navTab
        if (tab != null) {
            val clash = modules.values.mapNotNull { it.navTab }.firstOrNull { it.id == tab.id }
            if (clash != null) {
                errorList.add("Tab id 重复：'${tab.id}'（${module.id}），已跳过该模块")
                return false
            }
        }
        modules[id] = module
        return true
    }

    /** 批量注册，返回成功个数。 */
    fun registerAll(list: List<FeatureModule>): Int = list.count { register(it) }

    /**
     * 底部导航要展示的 Tab，已按 [NavTabSpec.order] 排好。
     *
     * 同 order 时按 id 字典序 —— 保证每次冷启动顺序一致。
     */
    fun navTabs(): List<NavTabSpec> =
        modules.values.mapNotNull { it.navTab }
            .sortedWith(compareBy({ it.order }, { it.id }))

    /** 按 Tab id 找对应模块（宿主点击底栏时用）。 */
    fun moduleOfTab(tabId: String): FeatureModule? =
        modules.values.firstOrNull { it.navTab?.id == tabId }

    /**
     * 默认选中的 Tab id。
     *
     * 多个模块声明 `defaultSelected` 时取 order 最小的；
     * 没人声明就取第一个 Tab。没有任何 Tab 时返回 null。
     */
    fun defaultTabId(): String? {
        val tabs = navTabs()
        if (tabs.isEmpty()) return null
        return (tabs.firstOrNull { it.defaultSelected } ?: tabs.first()).id
    }

    /** 全部模块 id，用于调试面板。 */
    fun ids(): List<String> = modules.keys.toList()

    fun clear() {
        modules.clear()
        errorList.clear()
    }
}
