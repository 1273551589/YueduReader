package com.ayanami.reader.mod

import androidx.compose.runtime.Composable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 模块注册表 —— 「MC 式架构」的核心。
 *
 * 这里的每条断言都对应一个**曾经会导致 App 白屏或静默失效**的场景。
 */
class FeatureRegistryTest {

    private fun module(
        id: String,
        tab: NavTabSpec? = null,
        name: String = id
    ) = object : FeatureModule {
        override val id = id
        override val name = name
        override val navTab = tab
        @Composable
        override fun content(host: HostServices, nav: Navigator) = Unit
    }

    private fun tab(id: String, order: Int, default: Boolean = false) =
        NavTabSpec(id = id, label = id, icon = "home", order = order, defaultSelected = default)

    // ============ 基本注册 ============

    @Test
    fun `注册成功并可枚举`() {
        val r = FeatureRegistry()
        assertTrue(r.register(module("a", tab("a", 10))))
        assertTrue(r.register(module("b", tab("b", 20))))
        assertEquals(2, r.size)
        assertEquals(listOf("a", "b"), r.ids())
        assertTrue(r.errors.isEmpty())
    }

    /** 重复 id 必须被拒绝，不能静默覆盖。 */
    @Test
    fun `重复 id 被拒绝且记录原因`() {
        val r = FeatureRegistry()
        r.register(module("dup", tab("t1", 10), name = "第一个"))
        val ok = r.register(module("dup", tab("t2", 20), name = "第二个"))

        assertFalse("重复 id 应注册失败", ok)
        assertEquals(1, r.size)
        assertEquals("第一个", r.all[0].name)
        assertEquals(1, r.errors.size)
        assertTrue("错误信息应含 id: ${r.errors}", r.errors[0].contains("dup"))
    }

    /** Tab id 也要唯一，否则底栏会出现两个「选中」的项。 */
    @Test
    fun `Tab id 重复被拒绝`() {
        val r = FeatureRegistry()
        r.register(module("a", tab("same", 10)))
        val ok = r.register(module("b", tab("same", 20)))

        assertFalse(ok)
        assertEquals(1, r.size)
        assertTrue(r.errors.any { it.contains("same") })
    }

    @Test
    fun `空 id 被拒绝`() {
        val r = FeatureRegistry()
        assertFalse(r.register(module("", tab("t", 10))))
        assertTrue(r.errors.isNotEmpty())
    }

    @Test
    fun `无 Tab 的模块也能注册`() {
        // 设置页这类低频页面不该占底栏
        val r = FeatureRegistry()
        assertTrue(r.register(module("settings", tab = null)))
        assertEquals(1, r.size)
        assertEquals(0, r.navTabs().size)
        assertNotNull("仍可按 id 找到模块", r.all.firstOrNull { it.id == "settings" })
    }

    // ============ Tab 排序与默认选中 ============

    @Test
    fun `Tab 按 order 升序`() {
        val r = FeatureRegistry()
        r.register(module("c", tab("c", 30)))
        r.register(module("a", tab("a", 10)))
        r.register(module("b", tab("b", 20)))

        assertEquals(listOf("a", "b", "c"), r.navTabs().map { it.id })
    }

    /** 同 order 时按 id 字典序 —— 保证冷启动顺序稳定。 */
    @Test
    fun `同 order 时按 id 字典序`() {
        val r = FeatureRegistry()
        r.register(module("z", tab("z", 10)))
        r.register(module("a", tab("a", 10)))
        r.register(module("m", tab("m", 10)))

        assertEquals(listOf("a", "m", "z"), r.navTabs().map { it.id })
    }

    @Test
    fun `多个 defaultSelected 时取 order 最小的`() {
        val r = FeatureRegistry()
        r.register(module("late", tab("late", 30, default = true)))
        r.register(module("first", tab("first", 10, default = true)))

        assertEquals("first", r.defaultTabId())
    }

    @Test
    fun `没人声明默认时取第一个 Tab`() {
        val r = FeatureRegistry()
        r.register(module("b", tab("b", 20)))
        r.register(module("a", tab("a", 10)))
        assertEquals("a", r.defaultTabId())
    }

    @Test
    fun `没有 Tab 时默认返回 null`() {
        val r = FeatureRegistry()
        r.register(module("x", tab = null))
        assertNull(r.defaultTabId())
        assertEquals(0, r.navTabs().size)
    }

    // ============ 按 Tab 找模块 ============

    @Test
    fun `按 Tab id 找到模块`() {
        val r = FeatureRegistry()
        val shelf = module("shelf", tab("shelf", 10))
        r.register(shelf)
        assertEquals("shelf", r.moduleOfTab("shelf")?.id)
        assertNull(r.moduleOfTab("nope"))
    }

    @Test
    fun `clear 之后彻底清空`() {
        val r = FeatureRegistry()
        r.register(module("a", tab("a", 10)))
        r.clear()
        assertEquals(0, r.size)
        assertEquals(0, r.errors.size)
    }

    // ============ NavTabSpec 约束 ============

    @Test(expected = IllegalArgumentException::class)
    fun `Tab id 不能为空`() {
        NavTabSpec(id = "", label = "x", icon = "home")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `Tab label 不能为空`() {
        NavTabSpec(id = "a", label = "", icon = "home")
    }

    // ============ 核心断言：加模块不需要改宿主 ============

    /**
     * 这条是「MC 式注册表」的验收标准：
     * 往注册表里加一个模块，底栏自动多一格，宿主代码一行不改。
     */
    @Test
    fun `加一个模块底栏自动多一格`() {
        val r = FeatureRegistry()
        r.register(module("shelf", tab("shelf", 10, default = true)))
        assertEquals(1, r.navTabs().size)

        // 模拟「后来装了一个新功能模块」
        r.register(module("notes", tab("notes", 25)))
        assertEquals(2, r.navTabs().size)
        assertEquals(listOf("shelf", "notes"), r.navTabs().map { it.id })
        assertEquals("shelf", r.defaultTabId())
    }
}
