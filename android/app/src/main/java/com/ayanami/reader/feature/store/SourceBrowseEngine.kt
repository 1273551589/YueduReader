package com.ayanami.reader.feature.store

import android.util.Log
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.data.entities.rule.ExploreKind
import io.legado.app.data.entities.SearchBook
import io.legado.app.help.source.exploreKinds
import io.legado.app.model.webBook.WebBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Legado 式「按源浏览」数据层。
 *
 * ## 为什么单独一个引擎
 * [BookstoreEngine] 做的是**跨源聚合**（把所有源的书混成一个列表、去重）。
 * 业主实测后指出：那样会丢信息，而且 Legado 的原生体验是
 * **一个源一个入口 → 看它的分类 → 点分类看书**。
 *
 * 这样做的三个好处：
 * 1. **不丢源**：单源能出的书，聚合后可能被去重吃掉
 * 2. **符合用户预期**：用惯 Legado 的人就是按源找书
 * 3. **失败可见**：某个源坏了，在那个入口上看得到，而不是被合并掩盖
 *
 * 所以本类是书店的**主路径**，[BookstoreEngine] 的聚合降为「全部」一个特殊入口。
 */
internal class SourceBrowseEngine {

    companion object {
        const val TAG = "SourceBrowse"

        /** 跨域并发上限 */
        private const val MAX_CONCURRENCY = 4

        /**
         * 已知**规则失效**的源特征。
         *
         * ## 为什么要有这个名单
         * 33 条源能拿到分类但解析 0 本（`ruleExplore` 与站点 HTML 不匹配）。
         * 让用户点进去看到空列表是很差的体验 —— 但**也不能直接隐藏**，
         * 因为站点可能哪天恢复、或者只是暂时抽风。
         *
         * 折中：**首次探测失败后标记**，UI 上灰显 + 一句说明，
         * 用户仍可点进去「重试」。名单存内存（重启会重新探），
         * 避免把一次性失败永久钉死。
         */
        private val knownBroken = java.util.concurrent.ConcurrentHashMap<String, String>()
    }

    /** 一条源 + 它的分类（供源列表页用）。 */
    internal data class SourceEntry(
        val sourceUrl: String,
        val sourceName: String,
        val group: String?,
        /** 分类数；-1 = 还没探测 */
        val categoryCount: Int = -1,
        /** 已知失效原因；null = 正常 */
        val brokenReason: String? = null,
    )

    /** 一条分类（点进去加载书）。 */
    internal data class CategoryEntry(
        val title: String,
        val url: String,
    )

    // ---------- 源列表 ----------

    /**
     * 全部可探索的源，按分组排序。
     *
     * **不过滤失效源** —— 而是在 [SourceEntry.brokenReason] 上标记，
     * 让 UI 决定怎么显示。用户有知情权。
     */
    suspend fun allSources(): List<SourceEntry> = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.all
            .filter { it.enabled && it.enabledExplore && !it.exploreUrl.isNullOrBlank() }
            .map { src ->
                SourceEntry(
                    sourceUrl = src.bookSourceUrl,
                    sourceName = src.bookSourceName,
                    group = src.bookSourceGroup,
                    brokenReason = knownBroken[src.bookSourceUrl],
                )
            }
            // 有分组的排前面，组内按名字
            .sortedWith(compareBy({ it.group.isNullOrBlank() }, { it.group ?: "" }, { it.sourceName }))
    }

    private suspend fun sourceByUrl(url: String): BookSource? = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.all.firstOrNull { it.bookSourceUrl == url }
    }

    // ---------- 分类 ----------

    /**
     * 拿一个源的全部分类。
     *
     * 只取 `type == "url"`（照抄引擎 `ExploreShowViewModel:156`）——
     * `text`/`button`/`toggle`/`select` 是**筛选控件**，不是分类。
     */
    suspend fun categories(sourceUrl: String): List<CategoryEntry> = withContext(Dispatchers.IO) {
        val src = sourceByUrl(sourceUrl) ?: return@withContext emptyList()
        runCatching {
            src.exploreKinds()
                .filter { it.type == ExploreKind.Type.url && !it.url.isNullOrBlank() }
                .mapNotNull { kind ->
                    val u = kind.url ?: return@mapNotNull null
                    CategoryEntry(title = kind.title.ifBlank { "未命名" }, url = u)
                }
        }.getOrElse { e ->
            Log.w(TAG, "categories(${src.bookSourceName}) 失败: ${e.message}")
            emptyList()
        }
    }

    // ---------- 书 ----------

    /**
     * 拿某源某分类的第 [page] 页。
     *
     * 失败时**记录到 [knownBroken]**，让源列表能反映「这条源用不了」。
     */
    suspend fun page(
        sourceUrl: String,
        categoryUrl: String,
        page: Int,
    ): List<SearchBook> = withContext(Dispatchers.IO) {
        val src = sourceByUrl(sourceUrl) ?: return@withContext emptyList()
        runCatching {
            WebBook.exploreBookAwait(src, categoryUrl, page)
        }.getOrElse { e ->
            Log.w(TAG, "page(${src.bookSourceName}, p$page) 失败: ${e.message}")
            emptyList()
        }
    }

    /**
     * 探测一个源是否可用（源列表页首次进入时用）。
     *
     * 判据：**前 2 个分类里至少一个能拿到 ≥1 本**。
     * 只要有一个分类出书，就认为源是活的 ——
     * 有些源的部分分类确实没内容（空栏目）。
     */
    suspend fun probe(sourceUrl: String): Int = withContext(Dispatchers.IO) {
        val cats = categories(sourceUrl)
        if (cats.isEmpty()) {
            knownBroken[sourceUrl] = "无法读取分类"
            return@withContext 0
        }
        for (cat in cats.take(2)) {
            val books = page(sourceUrl, cat.url, 1)
            if (books.isNotEmpty()) {
                knownBroken.remove(sourceUrl)
                return@withContext cats.size
            }
        }
        knownBroken[sourceUrl] = "分类页解析不到书（规则可能失效）"
        cats.size
    }

    /** 并发探测多条源（源列表页首屏用）。 */
    suspend fun probeAll(
        sources: List<SourceEntry>,
        onEach: (SourceEntry) -> Unit = {},
    ): List<SourceEntry> = coroutineScope {
        val sem = Semaphore(MAX_CONCURRENCY)
        sources.map { entry ->
            async(Dispatchers.IO) {
                val cats = sem.withPermit { probe(entry.sourceUrl) }
                entry.copy(
                    categoryCount = cats,
                    brokenReason = knownBroken[entry.sourceUrl],
                ).also { onEach(it) }
            }
        }.awaitAll()
    }

    /** 清掉失效标记（用户点「重试」时用）。 */
    fun forget(sourceUrl: String) {
        knownBroken.remove(sourceUrl)
    }
}
