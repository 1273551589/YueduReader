package com.ayanami.reader.feature.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BookActions 测试（M4-S1 / M4-S2）。
 *
 * ## 能测什么、不能测什么
 * 下载/导出本身要 `Context` + Service，纯 JVM 测不了。
 * 但**枚举映射**和**缓存进度计算**是纯逻辑，可以测 ——
 * 而这两块正是最容易出错的（格式字符串错了导出会失败）。
 */
class BookActionsTest {

    // ---------- 导出格式 ----------

    @Test
    fun exportTypeKeysMatchEngine() {
        // 引擎 ExportBookService 用 `intent.getStringExtra("exportType")`，
        // 值是 "txt" / "epub"（小写）。写错就导出不了。
        assertEquals("txt", BookActions.ExportType.Txt.key)
        assertEquals("epub", BookActions.ExportType.Epub.key)
    }

    @Test
    fun exportTypeExtensions() {
        assertEquals("txt", BookActions.ExportType.Txt.ext)
        assertEquals("epub", BookActions.ExportType.Epub.ext)
    }

    @Test
    fun exactlyTwoFormats() {
        // 规格 R-DLD-2 只要求 TXT/EPUB
        assertEquals(2, BookActions.ExportType.entries.size)
    }

    // ---------- 缓存进度 ----------

    @Test
    fun cacheStatePercent() {
        assertEquals(0, BookActions.CacheState(0, 0).percent)
        assertEquals(0, BookActions.CacheState(0, 10).percent)
        assertEquals(50, BookActions.CacheState(5, 10).percent)
        assertEquals(100, BookActions.CacheState(10, 10).percent)
    }

    @Test
    fun cacheStateComplete() {
        assertTrue(BookActions.CacheState(10, 10).isComplete)
        assertFalse(BookActions.CacheState(9, 10).isComplete)
        // 0/0 不算完成 —— 没章节时不该显示「已缓存」
        assertFalse(BookActions.CacheState(0, 0).isComplete)
    }

    @Test
    fun cacheStateDoesNotDivideByZero() {
        // total=0 时 percent 不能崩（Integer divide by zero）
        assertEquals(0, BookActions.CacheState(5, 0).percent)
    }
}
