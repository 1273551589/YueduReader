package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 快照编解码测试（R-STR-8 / R-CLS-4）。
 *
 * ## 为什么测 `Codec` 而不是 `StoreSnapshotCache`
 * 项目里**没有 Robolectric**（我一开始写了 `@RunWith(RobolectricTestRunner::class)`
 * 才发现这一点）。引入新测试依赖会增加构建风险，而快照的核心逻辑
 * （R18 隔离、sourceGroup 持久化、TTL）**全在编解码里**，
 * 文件 IO 只是搬运字节。所以把逻辑抽成纯函数 `Codec` 来测。
 *
 * ## 这组测试守的是什么
 * 1. **R-CLS-4**：R18 关闭时，**R18 打开时写的快照绝对不能用**
 *    （快照里有成人数据，用了就是泄露）
 * 2. **R-STR-8**：快照必须存 `sourceGroup`（R18 判定依赖它）
 * 3. 30 分钟 TTL
 */
class StoreSnapshotTest {

    private val codec = StoreSnapshotCache.Codec
    private val ttl = 30L * 60 * 1000

    private fun book(
        name: String = "书",
        group: String? = "🔞中文R18",
    ) = StoreSnapshotCache.CachedBook(
        name = name,
        author = "作者",
        bookUrl = "https://x.com/book/1",
        origin = "https://x.com",
        originName = "源A",
        sourceGroup = group,
        coverUrl = "https://x.com/c.jpg",
        intro = "简介",
        kind = "玄幻",
        chapterWordCountText = "10万字",
    )

    private fun roundTrip(
        books: List<StoreSnapshotCache.CachedBook>,
        writtenWithR18: Boolean,
        readWithR18: Boolean,
    ): StoreSnapshotCache.Snapshot? {
        val text = codec.encode(
            sourceUrl = "srcA",
            categoryUrl = "catA",
            writtenWithR18 = writtenWithR18,
            savedAt = System.currentTimeMillis(),
            books = books,
        )
        return codec.decode(text, readWithR18)
    }

    // ---------- 基础往返 ----------

    @Test
    fun encodeDecodeRoundTrips() {
        val snap = roundTrip(listOf(book("修真世界")), writtenWithR18 = true, readWithR18 = true)
        assertNotNull(snap)
        assertEquals(1, snap!!.books.size)
        assertEquals("修真世界", snap.books[0].name)
        assertEquals("作者", snap.books[0].author)
        assertEquals("https://x.com/book/1", snap.books[0].bookUrl)
        assertEquals("源A", snap.books[0].originName)
    }

    @Test
    fun allFieldsSurviveRoundTrip() {
        val b = book("完整书")
        val snap = roundTrip(listOf(b), true, true)!!
        assertEquals(b, snap.books[0])
    }

    // ---------- ★ R-CLS-4：R18 隔离（本组最重要） ----------

    @Test
    fun r18WrittenSnapshotIsRejectedWhenR18Off() {
        // 在 R18 打开时写快照，R18 关闭时读 → 必须 null
        val snap = roundTrip(listOf(book("成人书")), writtenWithR18 = true, readWithR18 = false)
        assertNull(
            "R18 关闭时不能用 R18 打开时写的快照（会泄露）",
            snap,
        )
    }

    @Test
    fun safeWrittenSnapshotIsUsableWhenR18Off() {
        val snap = roundTrip(listOf(book("正常书", group = null)), writtenWithR18 = false, readWithR18 = false)
        assertNotNull(snap)
        assertEquals(1, snap!!.books.size)
    }

    @Test
    fun r18OnCanReadSafeSnapshot() {
        // 反向安全：R18 开着读「安全快照」只是少显示，不是泄露
        assertNotNull(roundTrip(listOf(book("正常书", group = null)), false, true))
    }

    @Test
    fun r18OnCanReadR18Snapshot() {
        assertNotNull(roundTrip(listOf(book()), true, true))
    }

    // ---------- R-STR-8：sourceGroup 必须持久化 ----------

    @Test
    fun sourceGroupIsPersisted() {
        val g = "🔞中文R18"
        val snap = roundTrip(listOf(book(group = g)), true, true)!!
        assertEquals(
            "R-STR-8 明确要求快照存 sourceGroup（R18 判定依赖它）",
            g,
            snap.books[0].sourceGroup,
        )
    }

    @Test
    fun nullSourceGroupIsPreserved() {
        val snap = roundTrip(listOf(book(group = null)), true, true)!!
        assertNull(snap.books[0].sourceGroup)
    }

    @Test
    fun writtenWithR18FlagIsPersisted() {
        val snap = roundTrip(listOf(book()), writtenWithR18 = true, readWithR18 = true)!!
        assertTrue("必须记录写入时的 R18 状态", snap.writtenWithR18)
    }

    // ---------- TTL ----------

    @Test
    fun freshSnapshotIsFresh() {
        val snap = roundTrip(listOf(book()), true, true)!!
        assertTrue("刚写的快照应新鲜", snap.isFresh())
    }

    @Test
    fun snapshotOlderThan30MinIsStale() {
        val snap = roundTrip(listOf(book()), true, true)!!
        assertFalse("超过 30 分钟应过期", snap.isFresh(snap.savedAt + ttl + 1))
    }

    @Test
    fun snapshotAtExactly30MinStillFresh() {
        val snap = roundTrip(listOf(book()), true, true)!!
        assertTrue("正好 30 分钟仍算新鲜", snap.isFresh(snap.savedAt + ttl))
    }

    // ---------- 损坏内容 ----------

    @Test
    fun corruptJsonReturnsNull() {
        assertNull(codec.decode("{ 坏掉的 json", r18Enabled = true))
    }

    @Test
    fun emptyJsonObjectReturnsEmptyBooks() {
        // 合法 JSON 但没有 books 字段 → 返回空列表的 snapshot（不是 null）
        val snap = codec.decode("{}", r18Enabled = true)
        assertNotNull(snap)
        assertEquals(0, snap!!.books.size)
    }

    @Test
    fun multipleBooksRoundTripInOrder() {
        val names = listOf("书1", "书2", "书3", "书4", "书5")
        val snap = roundTrip(names.map { book(it) }, true, true)!!
        assertEquals(names, snap.books.map { it.name })
    }
}
