package com.ayanami.reader.feature.read

import io.legado.app.constant.PageAnim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 阅读器菜单 / 显示抽屉的纯函数测试（M0-S7b 的 C6 要求）。
 *
 * 这一组守的是**「不许假开关」**（C7）：
 * - 每个可调控件都必须能映射到一个真实的引擎配置字段
 * - 每个配置改动都必须映射到 `EventBus.UP_CONFIG` 的真实通道
 * - 主题/动画的枚举值必须与引擎/资产逐字对齐（写死数字就会静默错位）
 */
class ReaderMenuModelsTest {

    // ---------- 三态 ----------

    @Test
    fun chromeStatesAreDistinctAndOnlyNoneIsChromeFree() {
        assertFalse(ReaderChrome.NONE.hasChrome)
        assertTrue("菜单态必须有 chrome", ReaderChrome.MENU.hasChrome)
        assertTrue("抽屉态必须有 chrome", ReaderChrome.STYLE.hasChrome)
    }

    // ---------- UP_CONFIG 通道（★ 这是「不生效」bug 的根源） ----------

    @Test
    fun channelValuesMatchEngineWhenBranches() {
        // 逐值对照 ReadBookActivity.kt:3291 的 when(value)
        assertEquals(0, ConfigChannel.SYSTEM_UI)
        assertEquals(1, ConfigChannel.BG)
        assertEquals(2, ConfigChannel.STYLE)
        assertEquals(3, ConfigChannel.BG_ALPHA)
        assertEquals(4, ConfigChannel.PAGE_SLOP)
        assertEquals(5, ConfigChannel.LOAD_CONTENT)
        assertEquals(6, ConfigChannel.CONTENT)
        assertEquals(8, ConfigChannel.CHAPTER_STYLE)
        assertEquals(9, ConfigChannel.TEXT_PAGE)
        assertEquals(10, ConfigChannel.LAYOUT)
        assertEquals(11, ConfigChannel.RENDER_TASK)
        assertEquals(12, ConfigChannel.TOUCH_CLICK)
        assertEquals(13, ConfigChannel.PAGE_ANIM)
    }

    @Test
    fun themeChannelsMatchEngineReadStyleDialog() {
        // 引擎 `ReadStyleDialog.changeBgTextConfig` 用的是 arrayListOf(1, 2, 5)。
        // 我最初写成 [1,2,3,9,11]，漏了 5 → 实测「白底白字」（文字颜色换不掉）。
        assertEquals(
            listOf(ConfigChannel.BG, ConfigChannel.STYLE, ConfigChannel.LOAD_CONTENT),
            ConfigChannel.THEME,
        )
    }

    @Test
    fun textMetricsChannelsMatchEngineReadStyleDialog() {
        // 引擎 `ReadStyleDialog:152-166` 四个滑杆（字号/字距/行距/段距）**全都是**
        //     postEvent(EventBus.UP_CONFIG, arrayListOf(8, 5))
        // 这条断言原本写的是 [2,6,9,11]（我最初的错版），审核实测证明那不够：
        // 只重画当前页、不重新分页 → 页脚页数不动 + 正文出现新旧排版重影。
        assertEquals(
            listOf(ConfigChannel.CHAPTER_STYLE, ConfigChannel.LOAD_CONTENT),
            ConfigChannel.TEXT_METRICS,
        )
        // 尤其必须有 LOAD_CONTENT —— 它是「重新分页」的唯一通道
        assertTrue(
            "改排版必须重新分页，否则页脚页数不更新",
            ConfigChannel.LOAD_CONTENT in ConfigChannel.TEXT_METRICS,
        )
    }

    @Test
    fun pageTurnAndTouchZoneChannels() {
        assertEquals(listOf(ConfigChannel.PAGE_ANIM), ConfigChannel.PAGE_TURN)
        assertEquals(listOf(ConfigChannel.TOUCH_CLICK), ConfigChannel.TOUCH_ZONES)
        assertEquals(listOf(ConfigChannel.SYSTEM_UI), ConfigChannel.SYSTEM_BARS)
    }

    // ---------- 翻页动画 ----------

    @Test
    fun fivePageTurnsMatchEngineConstants() {
        // 不是写死 0..4，而是引用 PageAnim 的真实常量
        val values = ReaderStyleModels.pageTurns.map { it.value }
        assertEquals(5, values.size)
        assertEquals(
            listOf(
                PageAnim.coverPageAnim,
                PageAnim.slidePageAnim,
                PageAnim.simulationPageAnim,
                PageAnim.scrollPageAnim,
                PageAnim.noAnim,
            ),
            values,
        )
        assertEquals("覆盖", ReaderStyleModels.pageTurns[0].label)
        assertEquals("无", ReaderStyleModels.pageTurns[4].label)
    }

    @Test
    fun pageTurnLabelFallsBackForUnknownValue() {
        assertEquals("覆盖", ReaderStyleModels.pageTurnLabel(PageAnim.coverPageAnim))
        assertTrue(ReaderStyleModels.pageTurnLabel(99).contains("未知"))
    }

    // ---------- 主题 ----------

    @Test
    fun sixThemesMatchReadConfigJson() {
        // 直接读资产比对 —— 引擎改了 readConfig.json 这里会红
        val asset = findAsset()
        assertNotNull("找不到 assets/defaultData/readConfig.json", asset)
        val text = asset!!.readText()

        assertEquals("readConfig.json 应该是 6 个主题", 6, ReaderStyleModels.themes.size)
        ReaderStyleModels.themes.forEach { theme ->
            // 资产里有两种写法：#RRGGBB（如 #FFFFFF）和 #AARRGGBB（如 #ffc0edc6）。
            // 用 6 位和 8 位两种形态各查一次。
            val rgb = "#" + java.lang.Long.toHexString(theme.bgColor and 0xFFFFFFL)
            val argb = "#" + java.lang.Long.toHexString(theme.bgColor)
            assertTrue(
                "主题「${theme.name}」的底色 $rgb / $argb 在 readConfig.json 里都找不到",
                text.contains(rgb, ignoreCase = true) || text.contains(argb, ignoreCase = true),
            )
        }
    }

    @Test
    fun themeAtClampsOutOfRange() {
        assertEquals(ReaderStyleModels.themes.first(), ReaderStyleModels.themeAt(-5))
        assertEquals(ReaderStyleModels.themes.last(), ReaderStyleModels.themeAt(99))
        assertEquals(ReaderStyleModels.themes[2], ReaderStyleModels.themeAt(2))
    }

    @Test
    fun themesHaveDistinctBackgrounds() {
        val bgs = ReaderStyleModels.themes.map { it.bgColor }
        assertEquals("主题底色不能重复，否则用户分不清", bgs.size, bgs.toSet().size)
    }

    // ---------- 排版数值 ----------

    @Test
    fun defaultsMatchEngineDefaults() {
        // dialog_read_book_style.xml: 字号20 / 字距0.1 / 行距12 / 段距2
        assertEquals(20f, ReaderStyleModels.fontSize.default)
        assertEquals(0.1f, ReaderStyleModels.letterSpacing.default)
        assertEquals(12f, ReaderStyleModels.lineSpacing.default)
        assertEquals(2f, ReaderStyleModels.paragraphSpacing.default)
    }

    @Test
    fun snapAlignsToStepAndClamps() {
        val m = ReaderStyleModels.fontSize   // 12..36 step 1
        assertEquals(20f, ReaderStyleModels.snap(20.4f, m))
        assertEquals(20f, ReaderStyleModels.snap(20.6f, m))
        assertEquals(12f, ReaderStyleModels.snap(5f, m))    // 下界
        assertEquals(36f, ReaderStyleModels.snap(99f, m))   // 上界
    }

    @Test
    fun snapHandlesFractionalStep() {
        val m = ReaderStyleModels.letterSpacing  // 0..3 step 0.1
        val snapped = ReaderStyleModels.snap(0.37f, m)
        // 必须落在 0.1 的整数倍上（容差 1e-4，避免浮点误差）
        val ratio = snapped / 0.1f
        assertTrue(
            "0.37 吸附后应是 0.1 的整数倍，实际 $snapped",
            kotlin.math.abs(ratio - Math.round(ratio)) < 1e-3f,
        )
    }

    @Test
    fun formatDropsTrailingZero() {
        assertEquals("20", ReaderStyleModels.format(20f))
        assertEquals("0.1", ReaderStyleModels.format(0.1f))
        assertEquals("12", ReaderStyleModels.format(12f))
    }

    // ---------- 九宫格 ----------

    @Test
    fun guideGridHasNineZonesWithCenterMenu() {
        val zones = ClickZones.grid { ClickZones.defaultAction(it) }
        assertEquals(9, zones.size)
        assertEquals("菜单", zones[4].action)
        assertTrue("中心格必须标出来", zones[4].isCenter)
        assertEquals("左上", zones[0].label)
        assertEquals("右下", zones[8].label)
    }

    @Test
    fun defaultActionsCoverPrevNextAndMenu() {
        // Legado 出厂默认：左=上一页，右/下=下一页，其余=菜单
        assertEquals("上一页", ClickZones.defaultAction(ClickZones.ZONE_LEFT))
        assertEquals("下一页", ClickZones.defaultAction(ClickZones.ZONE_RIGHT))
        assertEquals("下一页", ClickZones.defaultAction(ClickZones.ZONE_BOTTOM))
        assertEquals("菜单", ClickZones.defaultAction(ClickZones.ZONE_TOP))
        assertEquals("菜单", ClickZones.defaultAction(ClickZones.ZONE_TOP_LEFT))
    }

    @Test
    fun guideReadsThroughCallbackNotHardcoded() {
        // 引导页必须能反映当前配置（规格：reflecting the current config）
        val zones = ClickZones.grid { "自定义$it" }
        assertEquals("自定义0", zones[0].action)
        assertEquals("自定义7", zones[8].action)
        // 中心格仍固定是菜单（引擎里那格不可配）
        assertEquals("菜单", zones[4].action)
    }

    // ---------- 工具 ----------

    private fun findAsset(): File? {
        // 单测 cwd 是 app/；资产在 src/main/assets/
        val candidates = listOf(
            File("src/main/assets/defaultData/readConfig.json"),
            File("app/src/main/assets/defaultData/readConfig.json"),
        )
        return candidates.firstOrNull { it.exists() }
    }
}
