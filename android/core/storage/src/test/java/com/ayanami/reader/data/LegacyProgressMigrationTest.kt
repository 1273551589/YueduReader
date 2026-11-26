package com.ayanami.reader.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 旧 `progress.json` 迁移的细节边界。 */
class LegacyProgressMigrationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var dir: File
    private lateinit var history: ReadingHistoryStore

    @Before
    fun setUp() {
        dir = tmp.newFolder("reader")
        history = ReadingHistoryStore(dir)
    }

    @Test
    fun `没有旧文件时什么也不做`() {
        LegacyProgressMigration.migrateOnce(dir, history)
        assertEquals(0, history.load().size)
        // 哨兵仍应落下，避免每次启动都重试
        assertTrue(File(dir, LegacyProgressMigration.SENTINEL_FILE).exists())
    }

    @Test
    fun `迁移保留章号与字符偏移`() {
        File(dir, LegacyProgressMigration.LEGACY_FILE).writeText(
            """{"https://a/1":{"index":7,"title":"第8章","name":"某书","time":1700000000000,"offset":4321}}"""
        )
        LegacyProgressMigration.migrateOnce(dir, history)

        val h = history.find("https://a/1")
        assertEquals(7, h!!.chapterIndex)
        assertEquals("第8章", h.chapterTitle)
        assertEquals("某书", h.bookName)
        assertEquals(4321, h.charOffset)
    }

    @Test
    fun `已有新记录时不被旧数据覆盖`() {
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "https://a/1", chapterIndex = 99))
        File(dir, LegacyProgressMigration.LEGACY_FILE).writeText(
            """{"https://a/1":{"index":1,"title":"旧","name":"旧","time":1,"offset":0}}"""
        )
        LegacyProgressMigration.migrateOnce(dir, history)

        assertEquals("新数据优先", 99, history.find("https://a/1")!!.chapterIndex)
    }

    @Test
    fun `只迁一次`() {
        File(dir, LegacyProgressMigration.LEGACY_FILE).writeText(
            """{"https://a/1":{"index":1,"title":"旧","name":"旧","time":1,"offset":0}}"""
        )
        LegacyProgressMigration.migrateOnce(dir, history)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "https://a/1", chapterIndex = 5))
        LegacyProgressMigration.migrateOnce(dir, history)

        assertEquals("第二次调用必须直接返回", 5, history.find("https://a/1")!!.chapterIndex)
    }

    @Test
    fun `清空后不会灌回旧数据`() {
        File(dir, LegacyProgressMigration.LEGACY_FILE).writeText(
            """{"https://a/1":{"index":1,"title":"旧","name":"旧","time":1,"offset":0}}"""
        )
        LegacyProgressMigration.migrateOnce(dir, history)
        assertEquals(1, history.load().size)

        history.clear()
        LegacyProgressMigration.markCleared(dir)
        LegacyProgressMigration.migrateOnce(dir, history)

        assertEquals(0, history.load().size)
    }

    @Test
    fun `坏的旧文件不影响启动`() {
        File(dir, LegacyProgressMigration.LEGACY_FILE).writeText("{not json")
        LegacyProgressMigration.migrateOnce(dir, history)
        assertEquals(0, history.load().size)
    }

    @Test
    fun `空 bookUrl 的条目被跳过`() {
        File(dir, LegacyProgressMigration.LEGACY_FILE).writeText(
            """{"":{"index":1,"title":"x","name":"y","time":1,"offset":0}}"""
        )
        LegacyProgressMigration.migrateOnce(dir, history)
        assertEquals(0, history.load().size)
        assertNull(history.find(""))
    }

    @Test
    fun `可选删除旧文件`() {
        val legacy = File(dir, LegacyProgressMigration.LEGACY_FILE)
        legacy.writeText("""{"https://a/1":{"index":1,"title":"t","name":"n","time":1,"offset":0}}""")
        LegacyProgressMigration.migrateOnce(dir, history, deleteLegacy = true)
        assertFalse("deleteLegacy = true 时应删掉", legacy.exists())
    }
}
