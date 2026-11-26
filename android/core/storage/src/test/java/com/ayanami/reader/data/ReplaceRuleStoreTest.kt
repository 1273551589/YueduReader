package com.ayanami.reader.data

import com.ayanami.reader.core.model.ReplaceRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 净化规则的存储与管理。
 *
 * 覆盖三类真实场景：
 * 1. 内置规则随代码走（不进文件），升级新增会自动出现
 * 2. 用户只能「关」内置规则，不能删
 * 3. 导入 Legado 规则包按 name 去重
 */
class ReplaceRuleStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var dir: File
    private lateinit var store: ReplaceRuleStore

    @Before
    fun setUp() {
        dir = tmp.newFolder("reader")
        store = ReplaceRuleStore(dir)
    }

    // ============ 内置规则 ============

    @Test
    fun `默认加载出内置规则`() {
        val all = store.load()
        assertEquals(ReplaceRule.BUILTIN.size, all.size)
        assertTrue(all.all { it.isEnabled })
    }

    @Test
    fun `内置规则默认不落文件`() {
        store.load()
        // 只有用户操作过才会写文件
        assertFalse(File(dir, ReplaceRuleStore.FILE_NAME).exists())
    }

    @Test
    fun `可以禁用内置规则`() {
        val target = ReplaceRule.BUILTIN.first()
        assertTrue(store.setEnabled(target.id, false))

        val loaded = store.load().first { it.id == target.id }
        assertFalse("内置规则应变为禁用", loaded.isEnabled)
    }

    @Test
    fun `重新启用内置规则`() {
        val target = ReplaceRule.BUILTIN.first()
        store.setEnabled(target.id, false)
        store.setEnabled(target.id, true)
        assertTrue(store.load().first { it.id == target.id }.isEnabled)
    }

    /** 内置规则不能删 —— 它们由代码定义。 */
    @Test
    fun `内置规则删不掉`() {
        val target = ReplaceRule.BUILTIN.first()
        assertFalse(store.delete(target.id))
        assertEquals(ReplaceRule.BUILTIN.size, store.load().size)
    }

    /** 内置规则也不能被 upsert 覆盖。 */
    @Test
    fun `内置规则不能被 upsert 改内容`() {
        val target = ReplaceRule.BUILTIN.first()
        val ok = store.upsert(target.copy(pattern = "hacked"))
        assertFalse(ok)
        assertEquals(target.pattern, store.load().first { it.id == target.id }.pattern)
    }

    @Test
    fun `恢复默认清空用户规则和内置覆盖`() {
        store.upsert(ReplaceRule(id = 0, name = "自定义", pattern = "x"))
        store.setEnabled(ReplaceRule.BUILTIN.first().id, false)

        store.resetToDefault()

        assertEquals(ReplaceRule.BUILTIN.size, store.load().size)
        assertTrue("内置应全部恢复启用", store.load().all { it.isEnabled })
        assertEquals(0, store.userRules().size)
    }

    // ============ 用户规则 ============

    @Test
    fun `新增规则分配正数 id`() {
        val ok = store.upsert(ReplaceRule(id = 0, name = "去广告", pattern = "广告"))
        assertTrue(ok)

        val user = store.userRules()
        assertEquals(1, user.size)
        assertTrue("用户规则 id 必须是正数，避开内置的负数区间", user[0].id > 0)
        assertEquals("去广告", user[0].name)
    }

    @Test
    fun `更新已有规则不改 id`() {
        store.upsert(ReplaceRule(id = 0, name = "A", pattern = "a"))
        val id = store.userRules()[0].id

        store.upsert(ReplaceRule(id = id, name = "A2", pattern = "a2"))
        val user = store.userRules()
        assertEquals(1, user.size)
        assertEquals(id, user[0].id)
        assertEquals("A2", user[0].name)
    }

    @Test
    fun `删除用户规则`() {
        store.upsert(ReplaceRule(id = 0, name = "A", pattern = "a"))
        val id = store.userRules()[0].id
        assertTrue(store.delete(id))
        assertEquals(0, store.userRules().size)
        assertFalse("重复删除返回 false", store.delete(id))
    }

    @Test
    fun `用户规则与内置规则合并排序`() {
        store.upsert(ReplaceRule(id = 0, name = "早期", pattern = "x", order = 1))
        val all = store.load()
        assertEquals(ReplaceRule.BUILTIN.size + 1, all.size)
        // 新规则 order=1 应排在所有内置规则（order>=10）之前
        assertEquals("早期", all[0].name)
    }

    @Test
    fun `多 id 分配不撞车`() {
        repeat(5) { i ->
            store.upsert(ReplaceRule(id = 0, name = "R$i", pattern = "p$i"))
        }
        val ids = store.userRules().map { it.id }
        assertEquals("id 必须唯一", 5, ids.toSet().size)
    }

    // ============ 导入 ============

    @Test
    fun `导入数组格式`() {
        val json = """
        [
          {"name":"规则A","pattern":"a+"},
          {"name":"规则B","pattern":"b+"}
        ]
        """.trimIndent()
        val r = store.import(json)
        assertEquals(2, r.added)
        assertEquals(0, r.updated)
        assertEquals(2, store.userRules().size)
    }

    @Test
    fun `导入分组对象格式`() {
        // Legado 的分组导出：{组名: [规则...]}
        val json = """
        {"净化":[{"name":"C","pattern":"c"}]}
        """.trimIndent()
        val r = store.import(json)
        assertEquals(1, r.added)
        assertEquals("C", store.userRules()[0].name)
    }

    @Test
    fun `导入单条对象`() {
        val json = """{"name":"单条","pattern":"x"}"""
        val r = store.import(json)
        assertEquals(1, r.added)
    }

    @Test
    fun `同名规则视为更新而不是重复`() {
        store.upsert(ReplaceRule(id = 0, name = "同规则", pattern = "old"))
        val r = store.import("""[{"name":"同规则","pattern":"new"}]""")

        assertEquals(0, r.added)
        assertEquals(1, r.updated)
        assertEquals(1, store.userRules().size)
        assertEquals("new", store.userRules()[0].pattern)
    }

    @Test
    fun `缺 pattern 的条目被拒绝`() {
        val r = store.import("""[{"name":"空规则"}]""")
        assertEquals(0, r.added)
        assertTrue("应记录错误", r.errors.isNotEmpty())
    }

    @Test
    fun `坏 JSON 不崩`() {
        val r = store.import("[{broken")
        assertEquals(0, r.added)
        assertTrue(r.errors.isNotEmpty())
        assertFalse(r.ok)
    }

    @Test
    fun `导出只含用户规则`() {
        store.upsert(ReplaceRule(id = 0, name = "我的", pattern = "m"))
        val json = store.export()
        assertTrue(json.contains("我的"))
        // 内置规则不该出现在导出里（对方版本可能没有这批 id）
        assertFalse(json.contains(ReplaceRule.BUILTIN[0].name))
    }

    // ============ 内置规则的正则正确性 ============

    @Test
    fun `内置规则的正则都能编译`() {
        ReplaceRule.BUILTIN.forEach { rule ->
            assertTrue("规则「${rule.name}」的 pattern 为空", rule.pattern.isNotEmpty())
            if (rule.isRegex) {
                // 编译失败会抛异常，测试自然失败
                Regex(rule.pattern)
            }
        }
    }

    @Test
    fun `内置规则 id 全为负数且唯一`() {
        val ids = ReplaceRule.BUILTIN.map { it.id }
        assertEquals("id 不能重复", ids.size, ids.toSet().size)
        assertTrue("内置 id 必须为负数，避开用户规则区间", ids.all { it < 0 })
        assertNotNull(ReplaceRule.builtinIds)
    }
}
