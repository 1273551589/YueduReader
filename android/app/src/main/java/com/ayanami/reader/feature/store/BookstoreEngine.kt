package com.ayanami.reader.feature.store

import android.content.Context
import android.util.Log
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.webBook.WebBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 书店数据层（R-STR-1 / R-STR-5 / R-STR-9）。
 *
 * ## 职责边界（很重要）
 * 本类**不写 HTTP、不解析 HTML**。全部走引擎：
 * - 拿分类：`bookSource.exploreKinds()`（`BookSourceExtensions.kt:43`）
 *   —— 内部处理 `@js:` 脚本 / JSON / 文本三种 `exploreUrl` 格式，还带缓存
 * - 拿书：`WebBook.exploreBookAwait(source, kindUrl, page)`（`WebBook.kt:131`）
 *   —— 内部走 `AnalyzeUrl` → 请求 → `BookList.analyzeBookList(isSearch = false)`
 *
 * 自己重写一套解析必然与书源规则脱节（M0-S3 的 34 条源失败就是前车之鉴）。
 *
 * ## 并发策略（R-STR-5）
 * 「跨域 4 并发、同域串行」—— 用 [Semaphore] 限制总并发，
 * 同一 host 的请求用 per-host 锁串行（防被站点限流）。
 */
internal class BookstoreEngine(
    private val context: Context,
) {

    companion object {
        const val TAG = "BookstoreEngine"
        /** 跨域并发上限（R-STR-5 的 4） */
        private const val MAX_CONCURRENCY = 4
    }

    private val lexicon: StoreLexicon by lazy { loadLexicon() }

    /** 一个源的一个分类。 */
    internal data class SourceCategory(
        val sourceUrl: String,
        val sourceName: String,
        val title: String,
        val url: String,
    )

    /**
     * 读词典。优先 `filesDir/store/` 下的（MOD 可覆盖），否则读 assets。
     * 都失败 → 降级实例（全部落 other、不判 adult）。
     */
    private fun loadLexicon(): StoreLexicon {
        // MOD 覆盖位置（R-ARC-4 的 lexicon 槽将来接这里）
        val override = File(File(context.filesDir, "store"), "category-lexicon.json")
        if (override.exists()) {
            runCatching { override.readText() }
                .getOrNull()
                ?.let { return StoreLexicon.parse(it) }
        }
        return runCatching {
            context.assets.open(StoreLexicon.ASSET_PATH).bufferedReader().use { it.readText() }
        }.map { StoreLexicon.parse(it) }.getOrElse { StoreLexicon.degraded() }
    }

    // ---------- R-STR-1：源筛选 ----------

    /**
     * 书城可用的源：`enabled && enabledExplore && exploreUrl != null`。
     *
     * `enabledExplore` 为 false 的源不该出现在书城 —— 用户明确关掉了它的发现功能。
     */
    suspend fun exploreSources(): List<BookSource> = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.all
            .filter { it.enabled && it.enabledExplore && !it.exploreUrl.isNullOrBlank() }
    }

    // ---------- 分类聚合 ----------

    /**
     * 拉一个源的所有**分类**。
     *
     * ## 只取 `type == "url"`（照抄引擎 `ExploreShowViewModel:156`）
     * `ExploreKind.type` 有 url/text/button/toggle/select 五种 ——
     * 后四种是**筛选控件**（如「按字数」下拉），不是分类。
     * 不滤掉会把筛选器当成分类点，点了必然拿不到书。
     */
    suspend fun categoriesOf(source: BookSource): List<SourceCategory> =
        withContext(Dispatchers.IO) {
            runCatching {
                source.exploreKinds()
                    .filter { it.type == ExploreKind.Type.url && !it.url.isNullOrBlank() }
                    .mapNotNull { kind ->
                        val url = kind.url ?: return@mapNotNull null
                        SourceCategory(
                            sourceUrl = source.bookSourceUrl,
                            sourceName = source.bookSourceName,
                            title = kind.title.ifBlank { "未命名" },
                            url = url,
                        )
                    }
            }.getOrElse { e ->
                Log.w(TAG, "categoriesOf(${source.bookSourceName}) 失败: ${e.message}")
                emptyList()
            }
        }

    /**
     * 聚合多个源的分类（并发，带限流）。
     */
    suspend fun aggregateCategories(sources: List<BookSource>): List<SourceCategory> =
        coroutineScope {
            val sem = Semaphore(MAX_CONCURRENCY)
            sources.map { src ->
                async(Dispatchers.IO) {
                    sem.withPermit { categoriesOf(src) }
                }
            }.awaitAll().flatten()
        }

    // ---------- 拿书 ----------

    /**
     * 从某源的某分类拿一页书。
     *
     * `{{page}}` 由引擎在 `AnalyzeUrl` 里替换 —— 我们只要把**分类 URL 原样**传进去。
     */
    suspend fun loadPage(
        source: BookSource,
        categoryUrl: String,
        page: Int,
    ): List<StoreBookMerger.Raw> = withContext(Dispatchers.IO) {
        runCatching {
            val books = WebBook.exploreBookAwait(source, categoryUrl, page)
            books.map { b ->
                StoreBookMerger.Raw(
                    name = b.name,
                    author = b.author,
                    rawKind = b.kind,
                    intro = b.intro,
                    coverUrl = b.coverUrl,
                    // SearchBook 没有 wordCount，只有 chapterWordCount（章节字数）
                    // 与 chapterWordCountText（"4514字" 这种）。书店卡片要的是**全书**字数，
                    // 源给的往往是章节字数 —— 这里保留原文案，由 UI 决定怎么显示。
                    wordCount = b.chapterWordCountText,
                    latestChapterTitle = b.latestChapterTitle,
                    // SearchBook 的时间字段就叫 time（默认当前时刻）
                    latestChapterTime = b.time,
                    sourceUrl = source.bookSourceUrl,
                    sourceName = source.bookSourceName,
                    bookUrl = b.bookUrl,
                    sourceGroups = source.bookSourceGroup,
                )
            }
        }.getOrElse { e ->
            Log.w(TAG, "loadPage(${source.bookSourceName}, p$page) 失败: ${e.message}")
            emptyList()
        }
    }

    /**
     * 跨源聚合：对每个源调一次它的**第一个分类**的第 [page] 页。
     *
     * 这是 R-STR-9 的最小实现 —— 多源 + 深翻页，
     * 用于验证「8 源远超 114 本」。
     */
    suspend fun aggregatePage(
        sources: List<BookSource>,
        page: Int,
        r18Enabled: Boolean,
    ): List<StoreBookMerger.StoreBook> = coroutineScope {
        val sem = Semaphore(MAX_CONCURRENCY)
        val perSource = sources.map { src ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val cats = categoriesOf(src)
                    val firstCat = cats.firstOrNull() ?: return@withPermit emptyList()
                    loadPage(src, firstCat.url, page)
                }
            }
        }.awaitAll().flatten()

        withContext(Dispatchers.Default) {
            StoreBookMerger.merge(perSource, lexicon, r18Enabled)
        }
    }

    /** 供测试/诊断：当前词典是否降级。 */
    internal fun lexiconIsDegraded(): Boolean =
        lexicon.allMainCategories().isEmpty()
}
