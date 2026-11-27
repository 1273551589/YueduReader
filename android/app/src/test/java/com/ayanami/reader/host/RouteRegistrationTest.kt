package com.ayanami.reader.host

import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.FeatureModuleRegistry
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.ui.unit.dp
import org.junit.Test
import java.io.File

/**
 * 路由注册表的守护测试。
 *
 * 这些测试守的是 **R-ARC-2**：
 * 「宿主 `:app` 只遍历注册表来生成底栏与导航 —— 不许硬编码业务页面」。
 *
 * 最后一条 [hostHasNoHardcodedModuleIds] 是这条需求的**机器化判定**：
 * 它直接读宿主源码文本，断言里面不出现任何已注册模块的 id 字面量。
 * 如果哪天有人为了图快写了 `if (id == "shelf")`，这条会立刻红。
 */
class RouteRegistrationTest {

    /** 用于测试的假模块（不依赖真实模块的实现细节）。 */
    private class FakeModule(
        override val id: String,
        override val name: String,
        override val navTab: NavTab?,
        routeKey: String,
    ) : FeatureModule {
        override val routes: List<ModuleRoute> = listOf(
            ModuleRoute(routeKey) { /* 测试里不需要渲染 */ },
        )
    }

    /** `NavTab` 需要一个 ImageVector，但测试不关心图标长相，统一复用一个。 */
    private fun tab(order: Int): NavTab = NavTab(
        icon = androidx.compose.ui.graphics.vector.ImageVector.Builder(
            name = "test",
            defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).build(),
        order = order,
    )

    @After
    fun tearDown() {
        FeatureModuleRegistry.clearForTesting()
    }

    // ---------- 1. 每个模块至少一个路由 ----------

    @Test
    fun everyRegisteredModuleHasAtLeastOneRoute() {
        FeatureModuleRegistry.clearForTesting()
        FeatureModuleRegistry.registerAll(
            listOf(
                FakeModule("a", "A", tab(10), "a/home"),
                FakeModule("b", "B", tab(20), "b/home"),
                FakeModule("c", "C", null, "c/detail"),   // 不占底栏的模块也要有路由
            ),
        )
        for (m in FeatureModuleRegistry.all()) {
            assertTrue("模块 ${m.id} 没有任何路由", m.routes.isNotEmpty())
        }
    }

    // ---------- 2. 路由 key 全局唯一 ----------

    @Test
    fun everyRouteIsUnique() {
        FeatureModuleRegistry.clearForTesting()
        FeatureModuleRegistry.registerAll(
            listOf(
                FakeModule("a", "A", tab(10), "a/home"),
                FakeModule("b", "B", tab(20), "b/home"),
            ),
        )
        val keys = FeatureModuleRegistry.all().flatMap { m -> m.routes.map { it.route } }
        assertEquals("路由 key 有重复：$keys", keys.size, keys.toSet().size)
    }

    // ---------- 3. 每个底栏 tab 的落地页都能解析到路由 ----------

    @Test
    fun everyNavTabRouteResolves() {
        FeatureModuleRegistry.clearForTesting()
        FeatureModuleRegistry.registerAll(
            listOf(
                FakeModule("a", "A", tab(10), "a/home"),
                FakeModule("b", "B", tab(20), "b/home"),
            ),
        )
        val tabs = FeatureModuleRegistry.tabs()
        assertTrue(tabs.isNotEmpty())
        for (entry in tabs) {
            val route = FeatureModuleRegistry.routeFor(entry.landingRoute)
            assertNotNull("tab ${entry.name} 的落地页 ${entry.landingRoute} 解析不到", route)
        }
    }

    // ---------- 4. tab 按 order 升序 ----------

    @Test
    fun tabsAreSortedByOrder() {
        FeatureModuleRegistry.clearForTesting()
        // 故意打乱注册顺序
        FeatureModuleRegistry.registerAll(
            listOf(
                FakeModule("c", "C", tab(30), "c/home"),
                FakeModule("a", "A", tab(10), "a/home"),
                FakeModule("b", "B", tab(20), "b/home"),
            ),
        )
        val orders = FeatureModuleRegistry.tabs().map { it.order }
        assertEquals("tab 没有按 order 升序：$orders", orders.sorted(), orders)
    }

    // ---------- 5. tab 数量必须跟随注册数量（C1 / C7 的基础） ----------

    @Test
    fun tabCountFollowsRegistrationCount() {
        FeatureModuleRegistry.clearForTesting()
        assertEquals(0, FeatureModuleRegistry.tabs().size)

        FeatureModuleRegistry.register(FakeModule("a", "A", tab(10), "a/home"))
        assertEquals(1, FeatureModuleRegistry.tabs().size)

        FeatureModuleRegistry.register(FakeModule("b", "B", tab(20), "b/home"))
        assertEquals(2, FeatureModuleRegistry.tabs().size)

        // 不占底栏的模块不增加 tab
        FeatureModuleRegistry.register(FakeModule("c", "C", null, "c/detail"))
        assertEquals("navTab == null 的模块不该占底栏", 2, FeatureModuleRegistry.tabs().size)
        assertEquals("但它仍然在 all() 里", 3, FeatureModuleRegistry.all().size)
    }

    // ---------- 6. 没注册的 route 返回 null 而不是崩 ----------

    @Test
    fun unknownRouteReturnsNull() {
        FeatureModuleRegistry.clearForTesting()
        FeatureModuleRegistry.register(FakeModule("a", "A", tab(10), "a/home"))
        assertNull(FeatureModuleRegistry.routeFor("does/not/exist"))
    }

    // ---------- 7. ★ R-ARC-2 的机器化判定 ----------

    /**
     * 宿主源码里**不许出现任何已注册模块的 id 字面量**。
     *
     * ## 为什么这条重要
     * 「宿主只遍历注册表」这件事，靠人眼 review 很难守住 —— 写宿主时
     * 「顺手 `if (id == "shelf")` 处理一下特例」是最自然的诱惑。
     * 这条测试把它变成机器可判定的：源码文本里出现 `"shelf"` 就红。
     *
     * ## 检测方式
     * 1. 从 `ModuleCatalog` 的实际源码里抽出模块 id（而不是在这条测试里写死一份列表，
     *    否则新增模块时测试不会自动涵盖）
     * 2. 读宿主源码文本（`HostActivity.kt` / `HostScaffold.kt`）
     * 3. 去掉注释行（注释里提到模块名是允许的、也是应该的 —— 文档需要）
     * 4. 断言剩余代码里不含 `"<id>"` 这样的字符串字面量
     */
    @Test
    fun hostHasNoHardcodedModuleIds() {
        val moduleIds = idsFromModuleCatalogSource()
        assertTrue("没能从 ModuleCatalog 源码里解析出模块 id，测试本身失效了", moduleIds.isNotEmpty())

        // 【修复 BYPASS-B】之前只扫两个硬编码文件名，
        // 把硬编码挪到 host/ 包下第三个文件就能完全逃检。
        // 现在扫 **host 包下所有 .kt**，新增文件自动被覆盖。
        val hostFiles = findSourceFilesInPackage("host")
        assertTrue("没找到 host 包下的源文件，测试本身失效了", hostFiles.isNotEmpty())

        val offenders = mutableListOf<String>()

        for (file in hostFiles) {
            // 去掉 // 行注释与 /* */ 块注释后再检查，注释里可以提模块名
            val code = stripComments(file.readText())

            for (id in moduleIds) {
                // 只匹配「带引号的 id 字面量」，避免把 route 前缀（"shelf/home"）算进来
                if (Regex("""["']$id["']""").containsMatchIn(code)) {
                    offenders += "${file.name}: \"$id\""
                }
            }
        }

        assertTrue(
            "宿主里出现了模块 id 字面量，违反 R-ARC-2（宿主只能遍历注册表）：\n" +
                offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }

    // ---------- 辅助 ----------

    /**
     * 从 `ModuleCatalog.kt` 的源码文本里解析出模块 id。
     *
     * 为什么不直接 `ModuleCatalog.modules().map { it.id }`：
     * 那样会把 `:core:mod-sdk` 的实现细节拖进这条单元测试（模块里有 Compose 的
     * `@Composable` 内容，单测环境不具备）。读源码文本更轻，且**新增模块时自动涵盖**。
     */
    private fun idsFromModuleCatalogSource(): List<String> {
        val catalog = findSourceFile("ModuleCatalog.kt")
        // 匹配 `XxxModule(),` 这样的列表项
        val moduleClasses = Regex("""(\w+Module)\(\)""")
            .findAll(catalog.readText())
            .map { it.groupValues[1] }
            .toList()

        // 再到各模块文件里读 `override val id: String = "xxx"`
        // 【修复 BYPASS-E】以前 `mapNotNull` 会**静默跳过**抽不到 id 的模块 ——
        // 把 id 声明写成 `override val id:String="shelf"`（去空格）就逃检了。
        // 现在抽不到就报错：宁可测试崩，也不能让某个模块悄悄脱离保护。
        return moduleClasses.map { cls ->
            val f = findSourceFileOrNull("$cls.kt")
                ?: error("模块 $cls 的源文件找不到，无法抽取 id")
            val id = Regex("""override\s+val\s+id\s*:\s*String\s*=\s*"([^"]+)"""")
                .find(f.readText())
                ?.groupValues?.get(1)
                ?: error(
                    "模块 $cls 里抽不到 `override val id: String = \"...\"`，\n" +
                        "该模块会脱离 hostHasNoHardcodedModuleIds 的保护。\n" +
                        "请保持 id 声明为单行 `override val id: String = \"...\"`。",
                )
            id
        }
    }

    /**
     * 在工程里找源文件。
     *
     * 单测的工作目录是模块根（`:app`），源码在 `src/main/java/...` 下。
     * 用文件名递归查找，避免把包路径写死在测试里。
     */
    /**
     * 剥离代码里的注释。
     *
     * 【修复误报】以前只过滤「整行注释」（`trimStart().startsWith("//")`），
     * 行尾注释 `val x = y // "shelf"` 会被误判成硬编码。
     * 现在逐行剥掉 `//` 之后的部分，再整体去掉块注释。
     *
     * 注意：这个实现不处理字符串里出现的 `//`（如 `"http://"`）。宿主的源码里
     * 没有这类字面量；若将来有，这条测试需要升级成真正的词法分析。
     */
    private fun stripComments(source: String): String =
        source
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")     // 块注释
            .lineSequence()
            .map { line -> line.substringBefore("//") }     // 行尾/整行注释
            .joinToString("\n")

    /** 找某个包下的所有 .kt（用于 host 包全量扫描）。 */
    private fun findSourceFilesInPackage(pkgDir: String): List<File> {
        val roots = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("../app/src/main/java"),
        )
        for (root in roots) {
            if (!root.exists()) continue
            val dir = File(root, "com/ayanami/reader/$pkgDir")
            if (dir.isDirectory) {
                return dir.walkTopDown()
                    .filter { it.isFile && it.extension == "kt" }
                    .toList()
            }
        }
        return emptyList()
    }

    private fun findSourceFileOrNull(fileName: String): File? {
        val roots = listOf(
            File("src/main/java"),
            File("app/src/main/java"),
            File("../app/src/main/java"),
        )
        for (root in roots) {
            if (!root.exists()) continue
            val hit = root.walkTopDown().firstOrNull { it.isFile && it.name == fileName }
            if (hit != null) return hit
        }
        return null
    }

    private fun findSourceFile(fileName: String): File =
        findSourceFileOrNull(fileName)
            ?: error("找不到源文件 $fileName")
}
