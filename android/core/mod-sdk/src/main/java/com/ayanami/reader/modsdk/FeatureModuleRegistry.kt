package com.ayanami.reader.modsdk

/**
 * 全局模块注册表。
 *
 * ## 唯一职责
 * 记住「谁注册了自己」，并按 [NavTab.order] 把底栏排好。
 * 它**不认识**任何具体模块 —— 往里面放模块的是 `:app` 的 `ModuleCatalog`。
 *
 * ## 为什么不是 ServiceLoader
 * 本工程的 `:app` 是单一 APK（不是动态特性 / 外部 APK 插件），
 * `ModuleCatalog` 显式列表已经能做到「删一行 = 少一个 tab」，
 * 且编译期就能拿到类型检查。ServiceLoader 在这里只会带来 `META-INF/services`
 * 的隐式约定与混淆风险，没有收益。该选择登记在 `M0-S5-evidence.md` 的 C1。
 *
 * ## 为什么 `tabs()` 是派生而不是缓存
 * tab 数量必须跟随注册数量（C1 的机器判定）。任何缓存都会让
 * 「注销一个模块后底栏没变」这类 bug 潜伏。模块数量是个位数，
 * 每次重组重算的代价可以忽略。
 */
object FeatureModuleRegistry {

    /** 按注册顺序保存，排序结果可预期（`sortedBy` 是稳定排序）。 */
    private val modules = LinkedHashMap<String, FeatureModule>()

    /**
     * 注册一个模块。
     *
     * @throws IllegalArgumentException id 为空或重复 —— 这两种在编译期抓不到，
     *   但一定是写错了，早失败比底栏少一格好排查。
     */
    fun register(module: FeatureModule) {
        require(module.id.isNotBlank()) { "模块 id 不能为空" }
        require(!modules.containsKey(module.id)) { "模块 id 重复: ${module.id}" }
        modules[module.id] = module
    }

    /** 批量注册（`ModuleCatalog` 的入口）。 */
    fun registerAll(list: Iterable<FeatureModule>) {
        list.forEach(::register)
    }

    /** 已注册的全部模块，按注册顺序。 */
    fun all(): List<FeatureModule> = modules.values.toList()

    /**
     * 底栏内容：只包含声明了 [FeatureModule.navTab] 的模块，
     * 按 [NavTab.order] 升序（order 相同则保持注册顺序）。
     *
     * 条目数 == 声明了 navTab 的模块数，这是 C1 / C7 的行为基础。
     */
    fun tabs(): List<TabEntry> =
        modules.values
            .mapNotNull { module ->
                val navTab = module.navTab ?: return@mapNotNull null
                TabEntry(
                    moduleId = module.id,
                    name = module.name,
                    icon = navTab.icon,
                    order = navTab.order,
                    landingRoute = module.routes.firstOrNull()?.route.orEmpty(),
                )
            }
            .sortedBy { it.order }

    /** 按 key 找路由；找不到返回 `null`（宿主据此画空态而不是崩）。 */
    fun routeFor(key: String): ModuleRoute? =
        modules.values.firstNotNullOfOrNull { module ->
            module.routes.firstOrNull { it.route == key }
        }

    /** 按 id 找模块。 */
    fun moduleFor(id: String): FeatureModule? = modules[id]

    /**
     * 清空注册表。
     *
     * 只给单元测试用：测试之间必须隔离，否则 `tabs()` 的数量断言会被上个测试污染。
     * 生产代码永远不该调用它。
     */
    fun clearForTesting() {
        modules.clear()
    }
}

/**
 * 底栏上的一格：由 [FeatureModule] 派生，不是模块自己 new 出来的。
 *
 * 宿主拿到它就能画完整的一格（标题 / 图标 / 点击后渲染哪条路由），
 * 不需要 `"模块id" + 某个后缀` 这种拼接 —— 那等于宿主又知道了模块的内部结构。
 */
data class TabEntry(
    val moduleId: String,
    val name: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val order: Int,
    /**
     * 点击这一格时渲染的路由 key（= 该模块 `routes.first().route`）。
     *
     * 若为空串，说明模块声明了 tab 却没给任何路由 ——
     * `RouteRegistrationTest.everyNavTabRouteResolves` 会把这种情况判红。
     */
    val landingRoute: String,
)
