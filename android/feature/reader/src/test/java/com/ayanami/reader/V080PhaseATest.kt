package com.ayanami.reader.data

import com.ayanami.reader.core.bookstore.BookstoreEngine
import com.ayanami.reader.core.bookstore.BookstoreSnapshot
import com.ayanami.reader.core.classify.BookClassifier
import com.ayanami.reader.core.model.SearchBook
import com.ayanami.reader.ui.BookCatalog
import com.ayanami.reader.ui.BookstoreState
import com.ayanami.reader.ui.reader.ScrollAnchor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

/**
 * v0.8.0 阶段 A 的回归锁：P0 止血五项。
 *
 * 这个文件存在的理由是**上一版这五个 bug 全是「纯函数测试全绿但线上照错」**：
 * - A1 漏 remember key → 纯函数测不出来（`visible()` 自己是对的，是 UI 没重算）
 * - A3 快照丢 sourceGroup → 从没人测过 save→load 这条路径
 * - A4 `if (x) -1 else -1` → 死代码没有断言保护
 *
 * 所以这里的测试都尽量**对着真实调用路径**测：
 * A1 直接测派生状态的数据源（`computeVisible`），A3 真的落盘再读回来。
 */
class V080PhaseATest {

    private lateinit var tmp: File

    @Before
    fun setUp() {
        tmp = File.createTempFile("bs-state", "").let {
            it.delete()
            it.mkdirs()
            it
        }
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private val engine = BookstoreEngine(CoroutineScope(Dispatchers.Default))

    // ============ A1: 「成人细分」筛选必须真的生效 ============

    /**
     * 构造三本成人书，分别带不同细分标签。
     *
     * 标签是通过真实词库命中的，不是硬塞进 `Result` —— 这样
     * 「改了词库导致某标签再也匹配不上」也能被抓到。
     */
    private fun adultBooks(): List<BookstoreEngine.StoreBook> = listOf(
        storeBook("母亲的秘密", "母亲一个人把我拉扯大，母子之间的羁绊越来越深"),
        storeBook("绿帽之城", "妻子被朋友缠上，我成了戴绿帽的那个"),
        storeBook("百合花园", "两个女生在宿舍里萌生的百合之情")
    )

    private fun storeBook(name: String, intro: String): BookstoreEngine.StoreBook {
        val cls = BookClassifier.classify(name = name, intro = intro)
        return BookstoreEngine.StoreBook(
            book = SearchBook(
                name = name,
                author = "某人",
                bookUrl = "http://x/$name",
                origin = "http://src",
                originName = "测试源",
                intro = intro
            ),
            classification = cls
        )
    }

    @Test
    fun `adult books are classified into the expected sub tags`() {
        val books = adultBooks()
        assertTrue("三本书都应判为成人向", books.all { it.classification.isAdult })
        assertTrue(
            "第一本应命中母子：" + books[0].classification.adultTags,
            BookClassifier.AdultTag.MOTHER_SON in books[0].classification.adultTags
        )
        assertTrue(
            "第二本应命中 NTR：" + books[1].classification.adultTags,
            BookClassifier.AdultTag.NTR in books[1].classification.adultTags
        )
        assertTrue(
            "第三本应命中百合：" + books[2].classification.adultTags,
            BookClassifier.AdultTag.YURI in books[2].classification.adultTags
        )
    }

    /**
     * **这是 A1 的核心回归锁。**
     *
     * 点「母子」胶囊后，列表必须只剩带 MOTHER_SON 的书。
     * v0.7.x 这里返回的是全部三本 —— 因为 `remember()` 的 key 里
     * 没有 `adultSubGenre`，派生结果压根没重算。
     */
    @Test
    fun `selecting adult sub genre narrows the list`() {
        val books = adultBooks()

        val all = BookstoreState.computeVisible(
            books = books,
            genre = "ALL",
            rating = "ALL",
            adultSubGenre = null,
            sourceFilter = "ALL",
            sort = "DEFAULT",
            adultOn = true,
            engine = engine
        )
        assertEquals("不限时三本都在", 3, all.size)

        val motherSon = BookstoreState.computeVisible(
            books = books,
            genre = "ALL",
            rating = "ALL",
            adultSubGenre = BookClassifier.AdultTag.MOTHER_SON.name,
            sourceFilter = "ALL",
            sort = "DEFAULT",
            adultOn = true,
            engine = engine
        )
        assertEquals("点母子后应只剩一本", 1, motherSon.size)
        assertEquals("母亲的秘密", motherSon[0].book.name)

        val ntr = BookstoreState.computeVisible(
            books = books,
            genre = "ALL",
            rating = "ALL",
            adultSubGenre = BookClassifier.AdultTag.NTR.name,
            sourceFilter = "ALL",
            sort = "DEFAULT",
            adultOn = true,
            engine = engine
        )
        assertEquals("点 NTR 后应只剩一本", 1, ntr.size)
        assertEquals("绿帽之城", ntr[0].book.name)

        // 换回「不限」必须恢复全集 —— 这是验收要求里明写的
        val back = BookstoreState.computeVisible(
            books = books,
            genre = "ALL",
            rating = "ALL",
            adultSubGenre = null,
            sourceFilter = "ALL",
            sort = "DEFAULT",
            adultOn = true,
            engine = engine
        )
        assertEquals("点回不限应恢复全集", 3, back.size)
    }

    /**
     * 派生状态真的会跟着字段变。
     *
     * 这条比上一条更接近 UI 行为：它测的是 `BookstoreState` 实例本身，
     * 也就是 Composable 实际读的那个对象。如果哪天有人把 `visible`
     * 改回普通 getter（每次都重算但 Compose 不感知），这条会过，
     * 但 `Selecting` 那条组合测试会抓住它 —— 所以两条都留。
     */
    @Test
    fun `visible derived state follows adult sub genre changes`() {
        val state = BookstoreState(engine = { engine }, adultOn = { true })
        state.setBooks(adultBooks(), more = false)

        assertEquals("初始应全部可见", 3, state.visible.size)

        state.adultSubGenre = BookClassifier.AdultTag.YURI.name
        assertEquals("设成百合后应只剩一本", 1, state.visible.size)
        assertEquals("百合花园", state.visible[0].book.name)

        state.adultSubGenre = null
        assertEquals("清掉细分应恢复三本", 3, state.visible.size)
    }

    /** R18 关掉后，成人书目必须从可见结果里消失（UI 层兜底）。 */
    @Test
    fun `visible hides adult books when switch is off`() {
        val state = BookstoreState(engine = { engine }, adultOn = { false })
        state.setBooks(adultBooks(), more = false)
        assertEquals("R18 关闭时成人书不能出现在列表里", 0, state.visible.size)
    }

    // ============ A3: 快照恢复不能丢 sourceGroup ============

    /**
     * **这条必须先红后绿。**
     *
     * 场景：一本书来自分组为 `R18` 的源，书名和简介都很干净
     * （`kind = "玄幻"`）。实时路径靠 `sourceGroup` 判成成人向，
     * 但快照路径以前没存分组 → 恢复后 `isAdult` 变成 false →
     * 书漏进全年龄列表。
     */
    @Test
    fun `snapshot restore keeps adult flag from source group`() {
        val bookName = "九天玄帝"
        val book = SearchBook(
            name = bookName,
            author = "无名",
            kind = "玄幻",
            intro = "少年踏入修行之路，一路高歌。",
            bookUrl = "http://r18-site.com/book/1",
            origin = "http://r18-site.com",
            originName = "某 R18 源"
        )
        // 实时路径的判定：分组是 R18 → 成人向
        val live = BookClassifier.classify(
            name = book.name,
            author = book.author,
            intro = book.intro,
            kindRaw = book.kind,
            sourceGroup = "R18"
        )
        assertTrue("前提：实时路径必须把它判成成人向", live.isAdult)

        // 不带分组时是非成人的 —— 这正是快照丢分组后的错误结论
        val withoutGroup = BookClassifier.classify(
            name = book.name,
            author = book.author,
            intro = book.intro,
            kindRaw = book.kind,
            sourceGroup = null
        )
        assertFalse("前提：丢了分组就会漏判", withoutGroup.isAdult)

        // 存快照时带上分组表，再读回来
        BookstoreSnapshot.save(
            dir = tmp,
            books = listOf(BookstoreEngine.StoreBook(book, live)),
            sourceGroups = mapOf("http://r18-site.com" to "R18")
        )
        val restored = BookstoreSnapshot.load(tmp, allowStale = true, adultOn = true)
        assertNotNull("快照应该能读回来", restored)
        val restoredBook = restored!!.books.single()
        assertTrue(
            "⚠️ 快照恢复后必须仍然判为成人向，否则会漏进全年龄列表",
            restoredBook.classification.isAdult
        )
    }

    /**
     * 旧格式快照（没有 sourceGroups）在 R18 关闭时必须被拦掉。
     *
     * 这是「宁可少显示也不漏」的兜底：分组信息缺失时，
     * `load(adultOn = false)` 至少还要按书名词库那层过滤一次。
     */
    @Test
    fun `legacy snapshot without groups still filters obvious adult books`() {
        val adultBook = SearchBook(
            name = "母亲的秘密",
            author = "某人",
            kind = "言情",
            intro = "母子之间的禁忌之情。",
            bookUrl = "http://x/1",
            origin = "http://x",
            originName = "x"
        )
        val cleanBook = SearchBook(
            name = "星舰指挥官",
            author = "某人",
            kind = "科幻",
            intro = "舰队穿越星系。",
            bookUrl = "http://x/2",
            origin = "http://x",
            originName = "x"
        )
        // 故意不传 sourceGroups，模拟 v0.7.x 写下的快照
        BookstoreSnapshot.save(
            dir = tmp,
            books = listOf(adultBook, cleanBook).map {
                BookstoreEngine.StoreBook(it, BookClassifier.classify(it.name, it.author, it.intro, it.kind))
            }
        )

        val off = BookstoreSnapshot.load(tmp, allowStale = true, adultOn = false)
        assertNotNull(off)
        assertEquals("关着 R18 时词库能认出的成人书必须被挡掉", 1, off!!.books.size)
        assertEquals("星舰指挥官", off.books[0].book.name)

        val on = BookstoreSnapshot.load(tmp, allowStale = true, adultOn = true)
        assertEquals("开着 R18 时两本都应在", 2, on!!.books.size)
    }

    /** 快照里没有任何可显示的书时返回 null，而不是空 Snapshot。 */
    @Test
    fun `snapshot returns null when everything gets filtered`() {
        val adult = SearchBook(
            name = "母亲的秘密",
            author = "某人",
            intro = "母子之间的禁忌之情。",
            bookUrl = "http://x/1",
            origin = "http://x"
        )
        BookstoreSnapshot.save(
            dir = tmp,
            books = listOf(BookstoreEngine.StoreBook(adult, BookClassifier.classify(adult.name, "", adult.intro)))
        )
        assertNull(
            "过滤后为空应该返回 null，让调用方走正常加载路径",
            BookstoreSnapshot.load(tmp, allowStale = true, adultOn = false)
        )
    }

    // ============ A4: 进度只存字符偏移 ============

    /** 字符偏移 ↔ 滚动像素的换算必须可逆（同一组参数下）。 */
    @Test
    fun `scroll anchor round trips within one character`() {
        val charCount = 8000
        val range = 12_000
        for (px in listOf(0, 300, 3000, 7000, 12_000)) {
            val ch = ScrollAnchor.pixelsToChar(px, charCount, range)
            val back = ScrollAnchor.charToPixels(ch, charCount, range)
            assertTrue(
                "px=$px → char=$ch → px=$back 偏差过大",
                kotlin.math.abs(back - px) <= range / charCount + 1
            )
        }
    }

    /** 输入非法时不能崩，也不能返回负数。 */
    @Test
    fun `scroll anchor handles degenerate input`() {
        assertEquals(0, ScrollAnchor.pixelsToChar(100, 0, 500))
        assertEquals(0, ScrollAnchor.pixelsToChar(100, 500, 0))
        assertEquals(0, ScrollAnchor.charToPixels(100, 0, 500))
        assertEquals(0, ScrollAnchor.charToPixels(100, 500, 0))
        // 越界输入要被夹住
        assertEquals(500, ScrollAnchor.pixelsToChar(999_999, 500, 1000))
        assertEquals(1000, ScrollAnchor.charToPixels(999_999, 500, 1000))
        assertEquals(0, ScrollAnchor.pixelsToChar(-50, 500, 1000))
    }

    /** 0 偏移就是章首，不应该被换算到别的地方。 */
    @Test
    fun `zero offset maps to chapter start`() {
        assertEquals(0, ScrollAnchor.charToPixels(0, 5000, 20_000))
        assertEquals(0, ScrollAnchor.pixelsToChar(0, 5000, 20_000))
    }

    // ============ 分类目录一致性 ============

    /**
     * `BookCatalog.GENRES` 必须覆盖 `Genre` 的每一个值。
     *
     * 这条防的是「新加一个分类但忘了挂进筛选栏」——
     * 那样这个分类的书只能从「全部」里翻到，用户没法定向浏览。
     */
    @Test
    fun `book catalog covers every genre`() {
        val missing = BookClassifier.Genre.entries.filterNot { it in BookCatalog.GENRES }
        assertTrue("这些分类没挂进筛选栏：$missing", missing.isEmpty())
    }

    /** R18 细分同理，少一个就等于该细分永远点不到。 */
    @Test
    fun `book catalog covers every adult tag`() {
        val missing = BookClassifier.AdultTag.entries.filterNot { it in BookCatalog.ADULT_TAGS }
        assertTrue("这些 R18 细分没挂进筛选栏：$missing", missing.isEmpty())
    }

    // ============ A2: 卡片要显示来源 ============

    /**
     * `StoreBook` 必须能拿到可显示的源名。
     *
     * 这是 A2 的数据前提：UI 用 `book.book.originName` 渲染徽标，
     * 如果解析阶段没填这个字段，卡片上永远是空的。
     */
    @Test
    fun `store book exposes origin name and switchable origins`() {
        val main = SearchBook(
            name = "书", author = "作者", bookUrl = "http://a/1",
            origin = "http://a", originName = "A 源"
        )
        val other = SearchBook(
            name = "书", author = "作者", bookUrl = "http://b/1",
            origin = "http://b", originName = "B 源"
        )
        val sb = BookstoreEngine.StoreBook(
            book = main,
            classification = BookClassifier.classify(main.name),
            altOrigins = listOf(other)
        )
        assertEquals("A 源", sb.book.originName)
        assertEquals("应能看到另一个源", 1, sb.switchableOrigins.size)
        assertEquals("http://b", sb.switchableOrigins[0].origin)
    }
}
