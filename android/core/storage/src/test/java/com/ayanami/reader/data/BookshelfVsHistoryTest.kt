package com.ayanami.reader.data

import com.ayanami.reader.core.model.Book
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * 书架与阅读历史**彻底分离**的回归测试。
 *
 * v0.7.x 只有一份 `progress.json`，书架页直接渲染「最近打开过的书」，
 * 导致「看一眼就进书架」「移出书架就丢进度」两个硬伤。这里逐条锁住新语义。
 */
class BookshelfVsHistoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var dir: File
    private lateinit var shelf: BookshelfStore
    private lateinit var history: ReadingHistoryStore

    private fun book(url: String, name: String = "书$url") = Book(
        name = name,
        author = "作者",
        bookUrl = url,
        origin = "https://src.example.com",
        originName = "源"
    )

    @Before
    fun setUp() {
        dir = tmp.newFolder("reader")
        shelf = BookshelfStore(dir)
        history = ReadingHistoryStore(dir)
    }

    // ============ 两份文件，互不干扰 ============

    @Test
    fun `书架与历史各写各的文件`() {
        shelf.add(book("https://a.com/1"))
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "https://a.com/2", bookName = "书2"))

        assertTrue("书架文件应存在", File(dir, BookshelfStore.FILE_NAME).exists())
        assertTrue("历史文件应存在", File(dir, ReadingHistoryStore.FILE_NAME).exists())

        assertEquals(1, shelf.load().size)
        assertEquals("https://a.com/1", shelf.load()[0].bookUrl)
        assertEquals(1, history.load().size)
        assertEquals("https://a.com/2", history.load()[0].bookUrl)
    }

    /** 阅读**不会**把书加进书架 —— 这是最核心的一条。 */
    @Test
    fun `读一本书不会自动加入书架`() {
        history.record(
            ReadingHistoryStore.HistoryItem(
                bookUrl = "https://a.com/read-only",
                bookName = "只是看过",
                chapterTitle = "第1章",
                chapterIndex = 0
            )
        )
        assertFalse("看过 ≠ 收藏", shelf.contains("https://a.com/read-only"))
        assertEquals("历史里应该有", 1, history.load().size)
    }

    /** 移出书架**不清**阅读历史（旧版做不到这点）。 */
    @Test
    fun `移出书架不丢阅读进度`() {
        val b = book("https://a.com/1")
        shelf.add(b)
        history.record(
            ReadingHistoryStore.HistoryItem(
                bookUrl = b.bookUrl,
                bookName = b.name,
                chapterTitle = "第5章",
                chapterIndex = 4,
                charOffset = 1200
            )
        )

        assertTrue(shelf.remove(b.bookUrl))
        assertFalse("书架应移除", shelf.contains(b.bookUrl))

        val h = history.find(b.bookUrl)
        assertNotNull("进度必须还在", h)
        assertEquals("章号保留", 4, h!!.chapterIndex)
        assertEquals("字符偏移保留", 1200, h.charOffset)
    }

    /** 清空历史**不影响**书架。 */
    @Test
    fun `清空历史不影响书架`() {
        val b = book("https://a.com/1")
        shelf.add(b)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = b.bookUrl, bookName = b.name))

        history.clear()

        assertEquals("历史应清空", 0, history.load().size)
        assertTrue("书架必须保留", shelf.contains(b.bookUrl))
    }

    /** 清空书架**不影响**历史。 */
    @Test
    fun `清空书架不影响历史`() {
        val b = book("https://a.com/1")
        shelf.add(b)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = b.bookUrl, bookName = b.name))

        shelf.clear()

        assertEquals(0, shelf.load().size)
        assertEquals("历史必须保留", 1, history.load().size)
    }

    // ============ 书架自身语义 ============

    @Test
    fun `重复加入书架是幂等的且不刷新加入时间`() {
        val b = book("https://a.com/1")
        assertTrue(shelf.add(b, now = 1000L))
        val firstAddedAt = shelf.load()[0].addedAt

        assertFalse("第二次应返回 false", shelf.add(b, now = 9000L))
        assertEquals(1, shelf.load().size)
        assertEquals(
            "addedAt 不能被刷成新时间，否则书架顺序会莫名跳动",
            firstAddedAt,
            shelf.load()[0].addedAt
        )
    }

    @Test
    fun `置顶项排在前面`() {
        shelf.add(book("https://a.com/1"), now = 1000L)
        shelf.add(book("https://a.com/2"), now = 2000L)
        shelf.add(book("https://a.com/3"), now = 3000L)

        // 默认按加入时间倒序
        assertEquals(
            listOf("https://a.com/3", "https://a.com/2", "https://a.com/1"),
            shelf.load().map { it.bookUrl }
        )

        shelf.setPinned("https://a.com/1", true)
        val sorted = shelf.load()
        assertEquals("置顶项应排第一", "https://a.com/1", sorted[0].bookUrl)
        assertTrue(sorted[0].pinned)
        // 组内仍按时间倒序
        assertEquals(
            listOf("https://a.com/3", "https://a.com/2"),
            sorted.drop(1).map { it.bookUrl }
        )
    }

    @Test
    fun `阅读回写只更新书架里已有的书`() {
        val b = book("https://a.com/1")
        shelf.add(b)

        assertTrue(shelf.noteRead(b.bookUrl, chapterIndex = 7, chapterTitle = "第8章"))
        val item = shelf.load().first { it.bookUrl == b.bookUrl }
        assertEquals(7, item.readChapterIndex)
        assertEquals("第8章", item.lastChapter)

        // 不在书架的书：什么都不做，绝不顺手加入
        assertFalse(shelf.noteRead("https://a.com/not-in-shelf", 1, "第2章"))
        assertFalse(shelf.contains("https://a.com/not-in-shelf"))
    }

    @Test
    fun `置顶不存在的书返回 false`() {
        assertFalse(shelf.setPinned("https://nope.com", true))
    }

    // ============ 历史自身语义 ============

    @Test
    fun `同一本书只留一条历史`() {
        val url = "https://a.com/1"
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = url, chapterIndex = 0), now = 1000L)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = url, chapterIndex = 1), now = 2000L)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = url, chapterIndex = 2), now = 3000L)

        val list = history.load()
        assertEquals("不该堆出三条", 1, list.size)
        assertEquals("应是最后一次", 2, list[0].chapterIndex)
    }

    @Test
    fun `历史按时间倒序`() {
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "a", bookName = "A"), now = 1000L)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "b", bookName = "B"), now = 3000L)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "c", bookName = "C"), now = 2000L)

        assertEquals(listOf("b", "c", "a"), history.load().map { it.bookUrl })
    }

    @Test
    fun `书名缺失时保留旧值而不是被空串覆盖`() {
        // 早期版本没存书名，直接覆盖会让列表出现一串 URL 尾巴
        val url = "https://a.com/1"
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = url, bookName = "真名"), now = 1000L)
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = url, bookName = ""), now = 2000L)

        assertEquals("真名", history.load()[0].bookName)
    }

    @Test
    fun `历史支持 limit`() {
        repeat(5) { i ->
            history.record(ReadingHistoryStore.HistoryItem(bookUrl = "u$i", bookName = "书$i"), now = 1000L + i)
        }
        assertEquals(3, history.load(limit = 3).size)
    }

    @Test
    fun `删除单条历史`() {
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "a", bookName = "A"))
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "b", bookName = "B"))
        assertTrue(history.remove("a"))
        assertEquals(1, history.load().size)
        assertFalse("已删的不应再找到", history.remove("a"))
    }

    @Test
    fun `空存储读取不抛异常`() {
        // 首次启动、或用户手工删了文件
        assertEquals(0, shelf.load().size)
        assertEquals(0, history.load().size)
        assertNull(history.find("nope"))
        assertFalse(shelf.contains("nope"))
    }

    // ============ 旧数据迁移 ============

    @Test
    fun `旧 progress 文件被迁移到历史`() {
        // 模拟 v0.7.x 留下的 progress.json
        val legacy = """
            {
              "https://a.com/1": {"index":3,"title":"第4章","name":"旧书","time":1700000000000,"offset":880}
            }
        """.trimIndent()
        File(dir, "progress.json").writeText(legacy)

        migrate(dir, history)
        val h = history.load()

        assertEquals(1, h.size)
        assertEquals("https://a.com/1", h[0].bookUrl)
        assertEquals("旧书", h[0].bookName)
        assertEquals(3, h[0].chapterIndex)
        assertEquals(880, h[0].charOffset)
    }

    @Test
    fun `迁移只执行一次 不会覆盖新历史`() {
        File(dir, "progress.json").writeText(
            """{"https://a.com/1":{"index":1,"title":"旧","name":"旧书","time":1,"offset":0}}"""
        )
        migrate(dir, history)

        // 用户之后读了别的章
        history.record(ReadingHistoryStore.HistoryItem(bookUrl = "https://a.com/1", chapterIndex = 9))
        // 再次触发迁移检查（此时应有哨兵文件，直接返回）
        migrate(dir, history)
        val again = history.load()
        assertEquals("新数据不能被旧文件反覆盖", 9, again[0].chapterIndex)
    }

    @Test
    fun `清空历史后迁移不会把旧数据灌回来`() {
        File(dir, "progress.json").writeText(
            """{"https://a.com/1":{"index":1,"title":"旧","name":"旧书","time":1,"offset":0}}"""
        )
        migrate(dir, history)
        assertEquals(1, history.load().size)

        // 用户点「清空历史」
        history.clear()
        LegacyProgressMigration.markCleared(dir)
        migrate(dir, history)
        assertEquals("清空后必须是空的", 0, history.load().size)
    }

    /** 迁移测试直接用生产实现 —— 复制一份逻辑来测等于没测。 */
    private fun migrate(dir: File, history: ReadingHistoryStore) =
        LegacyProgressMigration.migrateOnce(dir, history)
}
