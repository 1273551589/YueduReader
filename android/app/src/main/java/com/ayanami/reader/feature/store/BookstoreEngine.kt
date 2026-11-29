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
 * 书店跨源聚合数据层（R-STR-1 / R-STR-5 / R-STR-9）。
 *
 * ## ⚠️ 当前状态：**未接入 UI**（只有诊断方法在用）
 * 业主实测后决定走「按源浏览」（[SourceBrowseEngine]）而不是「聚合成一个列表」，
 * 理由是聚合会去重吃掉单源独有的书，且坏源会被合并掩盖。
 *
 * 本类保留的原因：
 * 1. 跨源去重合并（[StoreBookMerger]）是**独立可用的能力**，
 *    将来做「全网搜同一本书」或「聚合推荐」时会用到
 * 2. `exploreSources()` / `categoriesOf()` / `classifyDistribution()` /
 *    `fieldAvailability()` 是**诊断入口**，M1 的每一次数据结论都靠它们拿到
 *
 * 但它**不是主路径**。主路径是 [SourceBrowseEngine]。
 * M1-S6 审计时已确认这一点并记录在案，不假装它被用着。
 *
 * ---
 *
 * 原职责说明：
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

    /**
     * 自检：真发一次请求，把结果打进 logcat。
     *
     * ## 为什么需要这个
     * M1-S1 的 C5 要求「真发请求拿回 ≥10 本书」。书店 UI 还没做，
     * 没有界面可以点，所以留一个可被 adb 触发（或启动时调一次）的自检入口。
     * 它同时是**长期诊断工具** —— 书城出问题时能立刻看出是哪一层断了。
     *
     * 输出形如：
     * ```
     * D BookstoreEngine: [SELFTEST] sources=51
     * D BookstoreEngine: [SELFTEST] 源「我爱电影」→ 分类 3 个，首页 24 本
     * D BookstoreEngine: [SELFTEST] 合计 raw=180 merged=142 (R18=on)
     * ```
     */
    /**
     * 定向自检：只测名字匹配 [nameFilter] 的源。
     * 用来排除「域名过期」的干扰，验证数据层本身。
     */
    suspend fun selfTestFor(nameFilter: String, r18Enabled: Boolean = true): String =
        withContext(Dispatchers.IO) {
            val sb = StringBuilder()
            val all = exploreSources()
            val picked = all.filter { it.bookSourceName.contains(nameFilter, ignoreCase = true) }
            sb.append("[SELFTEST] 匹配「$nameFilter」的源: ${picked.size}/${all.size}\n")
            Log.d(TAG, "[SELFTEST] 匹配「$nameFilter」的源: ${picked.size}/${all.size}")
            if (picked.isEmpty()) return@withContext sb.toString()

            val allRaw = ArrayList<StoreBookMerger.Raw>()
            picked.forEach { src ->
                val cats = categoriesOf(src)
                Log.d(TAG, "[SELFTEST] 「${src.bookSourceName}」分类 ${cats.size} 个")
                var got = 0
                for (cat in cats.take(5)) {
                    val raws = loadPage(src, cat.url, 1)
                    if (raws.isNotEmpty()) {
                        allRaw.addAll(raws)
                        got = raws.size
                        Log.d(TAG, "[SELFTEST] ✓「${src.bookSourceName}」分类「${cat.title}」→ $got 本")
                        break
                    }
                }
                if (got == 0) Log.d(TAG, "[SELFTEST] ✗「${src.bookSourceName}」5 个分类都空")
            }
            val merged = StoreBookMerger.merge(allRaw, lexicon, r18Enabled)
            val line = "[SELFTEST] 定向结果: raw=${allRaw.size} merged=${merged.size} (R18=$r18Enabled)"
            sb.append(line)
            Log.d(TAG, line)
            // 打几个书名做证据
            merged.take(5).forEach { b ->
                Log.d(TAG, "[SELFTEST]   样本: 《${b.name}》/ ${b.author} / ${b.mainCategory} / ${b.extraSourceCount}个副源")
            }
            sb.toString()
        }

    suspend fun selfTest(r18Enabled: Boolean = true, maxSources: Int = 12): String =
        withContext(Dispatchers.IO) {
            val sb = StringBuilder()
            val sources = exploreSources()
            sb.append("[SELFTEST] sources=${sources.size}\n")
            Log.d(TAG, "[SELFTEST] sources=${sources.size}")

            if (sources.isEmpty()) {
                sb.append("[SELFTEST] 没有可用源，中止\n")
                Log.d(TAG, "[SELFTEST] 没有可用源，中止")
                return@withContext sb.toString()
            }

            val picked = sources.take(maxSources)
            var totalRaw = 0
            val allRaw = ArrayList<StoreBookMerger.Raw>()
            var okSources = 0
            picked.forEach { src ->
                val cats = categoriesOf(src)
                if (cats.isEmpty()) {
                    Log.d(TAG, "[SELFTEST] 源「${src.bookSourceName}」→ 无分类")
                    return@forEach
                }
                // 一个分类拿不到就试下一个分类（有些源的第一个分类是坏的）
                var raws: List<StoreBookMerger.Raw> = emptyList()
                var usedCat = ""
                for (cat in cats.take(3)) {
                    raws = loadPage(src, cat.url, 1)
                    if (raws.isNotEmpty()) { usedCat = cat.title; break }
                }
                totalRaw += raws.size
                if (raws.isNotEmpty()) okSources++
                allRaw.addAll(raws)
                val line = "[SELFTEST] 源「${src.bookSourceName}」→ 分类 ${cats.size} 个，" +
                    (if (raws.isNotEmpty()) "「$usedCat」首页 ${raws.size} 本" else "试了 3 个分类都是 0 本")
                sb.append(line).append('\n')
                Log.d(TAG, line)
            }

            val merged = StoreBookMerger.merge(allRaw, lexicon, r18Enabled)
            val line2 = "[SELFTEST] 合计 试了${picked.size}源/${okSources}源有书 raw=$totalRaw merged=${merged.size} (R18=$r18Enabled)"
            sb.append(line2).append('\n')
            Log.d(TAG, line2)
            sb.toString()
        }

    /**
     * 全量诊断：把**每一条**探索源都真跑一遍，记录它停在哪一步。
     *
     * ## 为什么要这个
     * 之前用 curl 脚本探「源活不活」得到「51 条只有 3 条可用」，
     * 但那个脚本只解析出 7 个 URL（其余是 `@js:` 格式被跳过）——
     * **结论是无效的**。业主指出 Legado 里这些源明明能出书。
     *
     * 正确做法：不猜域名活不活，直接让引擎走完整的
     * 「exploreKinds() → exploreBookAwait()」，看每一步的真实结果。
     *
     * @return 每条源一行：`类别|源名|分类数|已有书数|首个成功分类|备注`
     */
    suspend fun diagnoseAll(maxPerSource: Int = 2): List<String> = withContext(Dispatchers.IO) {
        val sources = exploreSources()
        val out = java.util.Collections.synchronizedList(ArrayList<String>())
        Log.d(TAG, "[DIAG] 开始全量诊断，共 ${sources.size} 条源")

        val sem = Semaphore(MAX_CONCURRENCY)
        coroutineScope {
            sources.map { src ->
                async(Dispatchers.IO) {
                    sem.withPermit {
                        val row = runCatching {
                            val cats = categoriesOf(src)
                            if (cats.isEmpty()) {
                                return@runCatching "无分类|${src.bookSourceName}|0|0|-|exploreKinds 返回空"
                            }
                            // 试前 maxPerSource 个分类，记录第一个出书的
                            var okCat = "-"
                            var books = 0
                            val tried = ArrayList<String>()
                            for (cat in cats.take(maxPerSource)) {
                                val raws = loadPage(src, cat.url, 1)
                                tried.add("${cat.title}:${raws.size}")
                                if (raws.isNotEmpty()) {
                                    okCat = cat.title
                                    books = raws.size
                                    break
                                }
                            }
                            val status = if (books > 0) "有书" else "无书"
                            "$status|${src.bookSourceName}|${cats.size}|$books|$okCat|${tried.joinToString(",")}"
                        }.getOrElse { e ->
                            "异常|${src.bookSourceName}|0|0|-|${e.javaClass.simpleName}: ${e.message?.take(40)}"
                        }
                        out.add(row)
                        Log.d(TAG, "[DIAG] $row")
                    }
                }
            }.awaitAll()
        }
        out.sorted()
    }

    /**
     * 深翻页验证：对**每个有书的源**，取它所有分类，每个分类翻 [pages] 页，
     * 统计能拿到多少**不同的**书。
     *
     * 这是 R-STR-9「8 源 114 本 → 远超」的真实验证，
     * 也是业主要的「像 Legado 那样从分类里读书」的完整路径。
     */
    suspend fun deepLoad(pages: Int = 3, r18Enabled: Boolean = true): String =
        withContext(Dispatchers.IO) {
            val sources = exploreSources()
            val allRaw = java.util.Collections.synchronizedList(ArrayList<StoreBookMerger.Raw>())
            val okSources = java.util.concurrent.atomic.AtomicInteger(0)
            val catCount = java.util.concurrent.atomic.AtomicInteger(0)
            val reqCount = java.util.concurrent.atomic.AtomicInteger(0)

            val sem = Semaphore(MAX_CONCURRENCY)
            coroutineScope {
                sources.map { src ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            val cats = categoriesOf(src)
                            if (cats.isEmpty()) return@withPermit
                            var srcGot = 0
                            // 每个源最多试 6 个分类 × pages 页
                            for (cat in cats.take(6)) {
                                var catGot = 0
                                for (pg in 1..pages) {
                                    val raws = loadPage(src, cat.url, pg)
                                    reqCount.incrementAndGet()
                                    if (raws.isEmpty()) break
                                    allRaw.addAll(raws)
                                    catGot += raws.size
                                    srcGot += raws.size
                                }
                                if (catGot > 0) catCount.incrementAndGet()
                            }
                            if (srcGot > 0) {
                                okSources.incrementAndGet()
                                Log.d(TAG, "[DEEP] ✓「${src.bookSourceName}」${srcGot} 本")
                            }
                        }
                    }
                }.awaitAll()
            }

            val merged = StoreBookMerger.merge(allRaw, lexicon, r18Enabled)
            val line = "[DEEP] ===== 源=${okSources.get()}/${sources.size} 分类=${catCount.get()} 请求=${reqCount.get()} " +
                "raw=${allRaw.size} 去重后=${merged.size} (R18=$r18Enabled) ====="
            Log.d(TAG, line)
            line
        }

    /**
     * 分类效果诊断：拿真实书，跑 [BookClassifier]，输出分类分布。
     *
     * ## 为什么需要
     * 之前 `mainCategoryOf` 只用源 kind 做单字段 match，实测 3473 本里
     * 绝大多数落进 `other`（因为源 kind 填的是「精品」「推荐」这种运营词）。
     * 换 [BookClassifier] 后必须**用真实数据验证分布真的改善了**，
     * 不能只靠单测。
     */
    suspend fun classifyDistribution(limitSources: Int = 6): String =
        withContext(Dispatchers.IO) {
            val sources = exploreSources()
            val classifier = BookClassifier(lexicon)
            val dist = java.util.concurrent.ConcurrentHashMap<String, Int>()
            val oldDist = java.util.concurrent.ConcurrentHashMap<String, Int>()
            val samples = java.util.concurrent.ConcurrentHashMap<String, String>()
            val total = java.util.concurrent.atomic.AtomicInteger(0)

            val sem = Semaphore(MAX_CONCURRENCY)
            coroutineScope {
                sources.take(limitSources).map { src ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            val cats = categoriesOf(src)
                            cat@ for (cat in cats.take(2)) {
                                val raws = loadPage(src, cat.url, 1)
                                if (raws.isEmpty()) continue@cat
                                raws.forEach { raw ->
                                    val r = classifier.classify(raw.rawKind, raw.name, raw.intro)
                                    dist.merge(r.categoryId, 1, Int::plus)
                                    oldDist.merge(lexicon.mainCategoryOf(raw.rawKind), 1, Int::plus)
                                    if (samples.size < 6) {
                                        samples[r.categoryId] = raw.name
                                    }
                                    total.incrementAndGet()
                                }
                            }
                        }
                    }
                }.awaitAll()
            }

            val sb = StringBuilder()
            sb.append("[CLASSIFY] 样本 $total 本\n")
            sb.append("[CLASSIFY] 旧（只用 kind）：")
            oldDist.entries.sortedByDescending { it.value }.take(6).forEach {
                sb.append("${it.key}=${it.value} ")
            }
            sb.append("\n[CLASSIFY] 新（kind+书名+简介加权）：")
            dist.entries.sortedByDescending { it.value }.take(8).forEach {
                sb.append("${it.key}=${it.value} ")
            }
            samples.forEach { (k, v) -> sb.append("\n[CLASSIFY]   $k ← 《$v》") }
            val oldOther = oldDist["other"] ?: 0
            val newOther = dist["other"] ?: 0
            sb.append("\n[CLASSIFY] other 占比：旧 ${pct(oldOther, total.get())} → 新 ${pct(newOther, total.get())}")
            Log.d(TAG, sb.toString())
            sb.toString()
        }

    /**
     * 字段可用性诊断：看真实数据里 wordCount / time 到底有没有值。
     *
     * ## 为什么需要
     * 我一度断言「引擎不解析 wordCount」，理由是 grep 了 `chapterWordCount`
     * 没找到。但实际 `BookList.kt:242` 填的是 `searchBook.wordCount`。
     * 这种「查错字段名就下结论」的错误必须用真实数据兜住。
     */
    suspend fun fieldAvailability(limitSources: Int = 8): String =
        withContext(Dispatchers.IO) {
            val sources = exploreSources()
            var books = 0
            var withWords = 0
            var withTime = 0
            val samples = ArrayList<String>()
            val sem = Semaphore(MAX_CONCURRENCY)
            coroutineScope {
                sources.take(limitSources).map { src ->
                    async(Dispatchers.IO) {
                        sem.withPermit {
                            val cats = categoriesOf(src)
                            for (cat in cats.take(2)) {
                                val raws = loadPage(src, cat.url, 1)
                                if (raws.isEmpty()) continue
                                synchronized(this@BookstoreEngine) {
                                    raws.forEach { r ->
                                        books++
                                        if (!r.wordCount.isNullOrBlank()) {
                                            withWords++
                                            if (samples.size < 8) {
                                                samples.add("${src.bookSourceName.take(12)}: 《${r.name.take(10)}》 wc=${r.wordCount}")
                                            }
                                        }
                                        if (r.latestChapterTime > 0) withTime++
                                    }
                                }
                                break
                            }
                        }
                    }
                }.awaitAll()
            }
            val sb = StringBuilder()
            sb.append("[FIELD] 样本 $books 本\n")
            sb.append("[FIELD] 有 wordCount: $withWords (${if (books > 0) withWords * 100 / books else 0}%)\n")
            sb.append("[FIELD] 有 latestChapterTime: $withTime\n")
            samples.forEach { sb.append("[FIELD]   $it\n") }
            Log.d(TAG, sb.toString())
            sb.toString()
        }

    private fun pct(n: Int, total: Int): String =
        if (total == 0) "0%" else "${n * 100 / total}%"

    /** 供测试/诊断：当前词典是否降级。 */
    internal fun lexiconIsDegraded(): Boolean =
        lexicon.allMainCategories().isEmpty()
}
