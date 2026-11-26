package com.ayanami.reader.feature.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v0.8.2：翻页模式的两处纯逻辑。
 *
 * v0.8.1 只用 1/1 页的夹具测，音量键「永远切章」和「测量文本≠绘制文本」都没暴露。
 * 这里一律用多页章节。
 */
class PagedReaderLogicTest {

    @Test
    fun `音量下键在多页章节内逐页前进，末页才切下一章`() {
        val b = PagerBridge()
        b.pageCount.intValue = 37
        assertEquals(PagerBridge.Step.Go(1), b.step(forward = true))
        b.request(1)
        assertEquals(PagerBridge.Step.Go(2), b.step(forward = true))
        b.request(36)
        assertEquals(PagerBridge.Step.NextChapter, b.step(forward = true))
    }

    @Test
    fun `音量上键在首页切上一章，其余页内后退`() {
        val b = PagerBridge()
        b.pageCount.intValue = 10
        assertEquals(PagerBridge.Step.PrevChapter, b.step(forward = false))
        b.request(5)
        assertEquals(PagerBridge.Step.Go(4), b.step(forward = false))
    }

    @Test
    fun `排版文本与原文下标可互转且单调`() {
        val raw = "第一段\n  第二段开头\n\n第三段"
        val fb = formatBodyMapped(raw, indent = true, paragraphSpacing = 20)
        assertEquals(formatBody(raw, true, 20), fb.text)
        // 每个原文非空白字符在排版文本里都能找回自己（段首会先落在缩进上，跳过缩进即是）
        raw.forEachIndexed { i, c ->
            if (!c.isWhitespace()) assertEquals(c, fb.text.substring(fb.fmtOf(i)).trimStart('　').first())
        }
        var prev = 0
        for (k in fb.text.indices) {
            val r = fb.rawOf(k)
            assertTrue(r >= prev)
            prev = r
        }
        assertEquals(raw.length, fb.rawOf(fb.text.length))
    }

    @Test
    fun `段距插入的空行计入排版文本`() {
        val raw = "甲\n乙"
        val tight = formatBodyMapped(raw, indent = false, paragraphSpacing = 0).text
        val loose = formatBodyMapped(raw, indent = false, paragraphSpacing = 30).text
        assertEquals("甲\n乙", tight)
        assertEquals("甲\n\n\n\n乙", loose)
    }
}
