package com.ayanami.reader.feature.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置页结构测试（M0-S6c 的 C7 要求）。
 *
 * 守的是「用户点进去不会迷路」这件事：
 * - 行数/顺序不能悄悄变
 * - 每个 `Bridge` 行必须带**非空类名**（空类名 = 点下去没反应）
 * - `ConfigActivity` 的行必须带 `configTag`（引擎靠它路由，缺了会打开默认页）
 */
class SettingsCatalogTest {

    @Test
    fun hasExpectedRowCount() {
        // 9 行（M2-S4 加了「MOD 管理」）：
        // 阅读历史 / 阅读记录同步 / 内容与缓存 / 书源与 MOD / MOD 管理 /
        // 外观与主题 / 欢迎页配置 / 备份与恢复 / 关于
        assertEquals(9, SettingsCatalog.allTitles.size)
    }

    @Test
    fun rowOrderIsStable() {
        // 顺序变了就是 UI 回归 —— 用户会找不到东西
        assertEquals(
            listOf(
                "阅读历史", "阅读记录同步",
                "内容、缓存与杂项",
                "书源与 MOD", "MOD 管理", "外观与主题", "欢迎页配置",
                "备份与恢复", "关于",
            ),
            SettingsCatalog.allTitles,
        )
    }

    @Test
    fun everyBridgeRowHasClassName() {
        val bridges = SettingsCatalog.bridgeRows
        assertTrue("应该至少有 5 个桥接行", bridges.size >= 5)
        bridges.forEach { row ->
            assertTrue("「${row.title}」的类名为空，点下去不会有反应", row.className.isNotBlank())
            assertTrue(
                "「${row.title}」的类名应是全限定名（含 .），实际是 ${row.className}",
                row.className.contains('.'),
            )
        }
    }

    @Test
    fun configActivityRowsCarryConfigTag() {
        // 引擎 ConfigActivity 靠 intent.getStringExtra("configTag") 路由。
        // 漏了 tag 会打开默认页（看起来「点进去了但内容不对」），最难查的那种。
        val configRows = SettingsCatalog.bridgeRows
            .filter { it.className == "io.legado.app.ui.config.ConfigActivity" }
        assertTrue("应该有 ConfigActivity 的行", configRows.isNotEmpty())
        configRows.forEach { row ->
            // 断言纯字符串 configTag（不碰 Bundle —— 它在 JVM 单测里是 stub）
            val tag = row.configTag
            assertNotNull("「${row.title}」缺 configTag，会打开错误的页", tag)
            assertTrue("「${row.title}」的 configTag 为空", tag!!.isNotBlank())
        }
    }

    @Test
    fun configTagValuesMatchEngineConstants() {
        // 与 ui/config/ConfigTag.kt 逐字对齐 —— 引擎改了这里会红
        assertEquals("themeConfig", SettingsCatalog.TAG_THEME)
        assertEquals("otherConfig", SettingsCatalog.TAG_OTHER)
        assertEquals("backupConfig", SettingsCatalog.TAG_BACKUP)
        assertEquals("welcomeConfig", SettingsCatalog.TAG_WELCOME)
    }

    @Test
    fun configTagKeyMatchesEngine() {
        // ConfigActivity.kt:27 是 `intent.getStringExtra("configTag")`。
        // 这里断言的是**常量名**而不是 Bundle 内容 —— Bundle 在 JVM 单测里是 stub，
        // 真机上的等价验证在 M0-S6c-evidence 的 C2 逐行实测里（8 行全通）。
        assertEquals("configTag", SettingsCatalog.CONFIG_TAG_KEY)
    }

    @Test
    fun inAppRowsPointToKnownTargets() {
        val inApp = SettingsCatalog.groups.flatMap { g -> g.rows }
            .filterIsInstance<SettingsCatalog.Row.InApp>()
        assertEquals("自有二级页应有三行：阅读历史 / 书源与 MOD / MOD 管理", 3, inApp.size)
        assertEquals(
            setOf(
                SettingsCatalog.InAppTarget.HISTORY,
                SettingsCatalog.InAppTarget.SOURCES,
                SettingsCatalog.InAppTarget.MODS,
            ),
            inApp.map { it.target }.toSet(),
        )
    }

    @Test
    fun everyRowHasIcon() {
        // 规格 §3.4 ⑩ 明确：每行是「line icon + title + chevron」。
        // 第一版漏了图标（审核指出），这条守住它不再漏。
        val rows = SettingsCatalog.groups.flatMap { g -> g.rows }
        assertTrue("应该至少有 8 行", rows.size >= 8)
        rows.forEach { row ->
            assertTrue("「${row.title}」的图标是空的", row.icon.glyph.isNotBlank())
        }
        // 图标不重复（重复了用户分不清行）
        val glyphs = rows.map { it.icon.glyph }
        assertEquals("行图标重复：$glyphs", glyphs.size, glyphs.toSet().size)
    }

    @Test
    fun noDuplicateTitles() {
        val titles = SettingsCatalog.allTitles
        assertEquals("行标题重复会让用户以为点错了", titles.size, titles.toSet().size)
    }
}
