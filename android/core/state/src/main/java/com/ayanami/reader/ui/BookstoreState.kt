package com.ayanami.reader.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.ayanami.reader.core.bookstore.BookstoreEngine
import com.ayanami.reader.core.classify.BookClassifier

/**
 * 书城页的 UI 状态。
 *
 * 独立于 [ReaderUiState] —— 书城的筛选条件（3 排胶囊 + 排序）维度多，
 * 全塞进主 state 会让那个类变得难读，且书城是唯一会用到它们的地方。
 *
 * 用 Compose 的 `mutableStateOf` 而不是 `StateFlow`：书城的筛选是
 * **纯 UI 派生**（过滤 + 排序都是内存操作，没有 IO），
 * 走 Compose 快照系统能让筛选立刻生效，不需要额外一次 collect。
 *
 * ### 为什么筛选结果是派生状态而不是 `remember(一堆 key)`
 *
 * v0.7.x 的写法是 `remember(allBooks, genre, rating, sourceFilter, sort, adultOn) { visible(...) }`。
 * 它有一个结构性缺陷：**筛选条件新增一个字段，就必须记得在 key 列表里加一项**。
 * 漏了 `adultSubGenre`，结果就是「点母子胶囊列表纹丝不动」——
 * 而且编译器不会报错、纯函数测试也照绿。
 *
 * 现在 [visible] 是 [derivedStateOf]：Compose 会记录求值过程中读到的
 * **每一个** 快照状态，任何一个变了都自动重算。新增筛选条件时只要在
 * [computeVisible] 里读它，就必然生效 —— 漏 key 这件事从此不可能发生。
 */
class BookstoreState(
    /** 引擎延迟取：VM 里两个字段的初始化顺序不保证。 */
    private val engine: () -> BookstoreEngine = { BookstoreEngine(kotlinx.coroutines.MainScope()) },
    /**
     * R18 开关的读取器。
     *
     * ⚠️ 必须读到 Compose 快照状态（VM 传进来的是「设置版本号」），
     * 否则关掉 R18 后派生状态不会失效 —— SharedPreferences 不是快照状态。
     */
    private val adultOn: () -> Boolean = { false }
) {

    /** 全部已加载的书（跨分类混排）。 */
    var allBooks by mutableStateOf<List<BookstoreEngine.StoreBook>>(emptyList())

    /** 可逛的源。 */
    var sources by mutableStateOf<List<BookstoreEngine.StoreSource>>(emptyList())
        private set

    var loading by mutableStateOf(false)
    var loadingMore by mutableStateOf(false)
    var hasMore by mutableStateOf(true)
        private set

    var errors by mutableStateOf<List<Pair<String, String>>>(emptyList())

    /** 第 1 排：主分类。`ALL` 表示全部。 */
    var genre by mutableStateOf("ALL")

    /** 第 2 排：内容分级。`ALL` / `GENERAL` / `ADULT`。 */
    var rating by mutableStateOf("ALL")

    /** 第 3 排：书源筛选。`ALL` 或具体 bookSourceUrl。 */
    var sourceFilter by mutableStateOf("ALL")

    /** R18 细分分类（`null` = 不限）。仅在 R18 开关打开时可选。 */
    var adultSubGenre by mutableStateOf<String?>(null)

    /** 排序。 */
    var sort by mutableStateOf("DEFAULT")

    /** 是否已做过首屏加载。 */
    var initialized by mutableStateOf(false)

    /** 当前列表是否来自过期快照（UI 借此提示"显示的是上次缓存"）。 */
    var fromSnapshot by mutableStateOf(false)

    fun setBooks(books: List<BookstoreEngine.StoreBook>, more: Boolean) {
        allBooks = books
        hasMore = more
    }

    fun appendBooks(books: List<BookstoreEngine.StoreBook>, more: Boolean) {
        // 按 id 去重后追加
        val existing = allBooks.mapTo(HashSet()) { it.id }
        allBooks = allBooks + books.filterNot { it.id in existing }
        hasMore = more
    }

    fun updateSources(list: List<BookstoreEngine.StoreSource>) {
        sources = list
    }

    fun reset() {
        allBooks = emptyList()
        hasMore = true
        initialized = false
        genre = "ALL"
        rating = "ALL"
        adultSubGenre = null
        sourceFilter = "ALL"
        sort = "DEFAULT"
    }

    /** 当前生效的筛选结果。派生状态：自动跟随上面每一个筛选字段。 */
    val visible: List<BookstoreEngine.StoreBook> by derivedStateOf {
        computeVisible(
            books = allBooks,
            genre = genre,
            rating = rating,
            adultSubGenre = adultSubGenre,
            sourceFilter = sourceFilter,
            sort = sort,
            adultOn = adultOn(),
            engine = engine()
        )
    }

    /** 当前可用的主分类（R18 关闭时不含成人向）。 */
    fun genres(adultOn: Boolean): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out.add("ALL" to "全部")
        for (g in BookCatalog.GENRES) {
            if (!adultOn && g == BookClassifier.Genre.ADULT) continue
            out.add(g.name to g.label)
        }
        return out
    }

    /** R18 细分分类（仅在开关打开时出现）。 */
    fun adultGenres(adultOn: Boolean): List<Pair<String, String>> {
        if (!adultOn) return emptyList()
        return BookCatalog.ADULT_TAGS.map { it.name to it.label }
    }

    companion object {
        /**
         * 筛选 + 排序的**唯一**实现。
         *
         * 抽成纯函数是为了两条：
         * 1. JVM 单测能直接调它（不依赖 Compose 运行时）；
         * 2. 派生状态里没有第二份逻辑，不会出现「UI 和测试各算一遍」的漂移。
         *
         * 顺序有意义：先挡 R18（安全边界最先），再按分类/分级/细分/源收窄，最后排序。
         */
        fun computeVisible(
            books: List<BookstoreEngine.StoreBook>,
            genre: String,
            rating: String,
            adultSubGenre: String?,
            sourceFilter: String,
            sort: String,
            adultOn: Boolean,
            engine: BookstoreEngine
        ): List<BookstoreEngine.StoreBook> {
            var list = books
            // R18 兜底：即使书城层已经过滤过，这里再挡一次 ——
            // 设置可能在加载后才被关掉
            if (!adultOn) list = list.filterNot { it.classification.isAdult }
            list = engine.filterByGenre(list, genre)
            list = engine.filterByRating(list, rating)
            // 成人细分（母子/NTR/百合…）是二级过滤，叠在分级之上
            adultSubGenre?.let { sub ->
                val tag = runCatching { BookClassifier.AdultTag.valueOf(sub) }.getOrNull()
                if (tag != null) list = list.filter { tag in it.classification.adultTags }
            }
            list = engine.filterBySource(list, sourceFilter)
            return engine.sort(list, sort)
        }
    }
}

/** 分类目录常量。 */
object BookCatalog {
    val GENRES = listOf(
        BookClassifier.Genre.FANTASY,
        BookClassifier.Genre.WUXIA,
        BookClassifier.Genre.URBAN,
        BookClassifier.Genre.SCIFI,
        BookClassifier.Genre.MYSTERY,
        BookClassifier.Genre.HISTORY,
        BookClassifier.Genre.LIGHT_NOVEL,
        BookClassifier.Genre.GAME,
        BookClassifier.Genre.ADULT,
        BookClassifier.Genre.OTHER
    )

    /**
     * R18 细分口径。
     *
     * ⚠️ 必须覆盖 `AdultTag` 的每一个值。
     * v0.7.x 漏了 `OTHER_ADULT` —— 后果是命中「其他成人」标签的书
     * 在任何细分下都点不出来，只能从「不限」里翻。
     * `V080PhaseATest.book catalog covers every adult tag` 锁住这一点。
     */
    val ADULT_TAGS = listOf(
        BookClassifier.AdultTag.MOTHER_SON,
        BookClassifier.AdultTag.CAMPUS,
        BookClassifier.AdultTag.NTR,
        BookClassifier.AdultTag.YURI,
        BookClassifier.AdultTag.BDSM,
        BookClassifier.AdultTag.MATURE_WOMAN,
        BookClassifier.AdultTag.OTHER_ADULT
    )
}
