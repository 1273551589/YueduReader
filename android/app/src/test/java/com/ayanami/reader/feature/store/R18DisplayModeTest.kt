package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R18 三态测试（R-CLS-4 / R-PX-13）。
 *
 * ## 规格要求
 * > Implement R18 as three states — hidden / blurred / shown
 *
 * ## 这组测试守的核心
 * **R18 关闭时必须强制 [R18DisplayMode.Hidden]** ——
 * 不给上层任何「关着但显示」的可能性。
 *
 * 这是结构保证：两态实现里常见的 bug 是「关着以为过滤了，
 * 但某个分支忘了判断」。三态 + `of()` 的唯一入口把这条路封死。
 */
class R18DisplayModeTest {

    @Test
    fun r18OffAlwaysHidden() {
        // 无论 blurred 标志是什么，R18 关就是 Hidden
        assertEquals(R18DisplayMode.Hidden, R18DisplayMode.of(r18Enabled = false, blurredWhenOn = false))
        assertEquals(R18DisplayMode.Hidden, R18DisplayMode.of(r18Enabled = false, blurredWhenOn = true))
    }

    @Test
    fun r18OnWithoutBlurIsShown() {
        assertEquals(R18DisplayMode.Shown, R18DisplayMode.of(r18Enabled = true, blurredWhenOn = false))
    }

    @Test
    fun r18OnWithBlurIsBlurred() {
        assertEquals(R18DisplayMode.Blurred, R18DisplayMode.of(r18Enabled = true, blurredWhenOn = true))
    }

    @Test
    fun exactlyThreeStates() {
        assertEquals("规格要求三态，不多不少", 3, R18DisplayMode.entries.size)
    }

    @Test
    fun everyStateHasLabel() {
        R18DisplayMode.entries.forEach { m ->
            assertEquals("每个状态都要有中文标签", true, m.label.isNotBlank())
        }
    }

    @Test
    fun hiddenLabelExplainsWhatHappened() {
        // 「隐藏了」比「关闭」更明确 —— 用户知道书还在，只是没显示
        assertEquals("隐藏了", R18DisplayMode.Hidden.label)
    }
}
