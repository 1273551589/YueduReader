package com.ayanami.reader.feature.store

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * 书店本地快照缓存（R-STR-8）。
 *
 * ## 为什么需要
 * 每次进书店都要等 51 条源探测 + 请求，首屏白 10-30 秒。
 * 快照让「进来立刻有东西看」，同时后台静默刷新。
 *
 * ## 三条硬约束
 * 1. **有效期 30 分钟** —— 超过就认为过期，但仍可作为「陈旧数据」先显示
 * 2. **R18 关闭时绝不用快照做首屏**（R-CLS-4：「with R18 off,
 *    nothing leaks anywhere (snapshot, search, Pixiv)」）
 * 3. **快照必须存 `sourceGroup`** —— 因为 R18 分组判定依赖它，
 *    不存的话恢复后就没法重新判定哪些书是成人向
 *
 * ## 第 2 条为什么是这样
 * 快照可能是 R18 打开时写的，里面**确实含成人数据**。
 * 如果 R18 关着还拿它做首屏，就等于把成人内容泄露给了关闭状态的用户。
 * 所以 R18 关时**必须重新拉取**（宁可慢，不可泄露）。
 */
internal class StoreSnapshotCache(context: Context) {

    companion object {
        private const val TAG = "StoreSnapshot"
        private const val DIR = "store_snapshot"
        /** 有效期 30 分钟（R-STR-8） */
        private val TTL_MS = TimeUnit.MINUTES.toMillis(30)

        /**
         * 最多保留多少个快照文件。
         *
         * ## 为什么需要上限
         * 每个「源 + 分类」一个文件。51 源 × 每源 6 个分类 ≈ 300 个，
         * 单个约 17 KB → 约 5 MB。不算致命，但**无上限的增长是隐患**：
         * 用户点得越多积累越多，且旧文件永远不会被清。
         *
         * 上限 40 个（约 700 KB）：够覆盖「最近逛过的几个源」，
         * 超出后按 **mtime 最旧** 淘汰。
         */
        private const val MAX_FILES = 40
    }

    private val dir = File(context.filesDir, DIR).apply { mkdirs() }

    /** 一条缓存的书。 */
    internal data class CachedBook(
        val name: String,
        val author: String,
        val bookUrl: String,
        val origin: String,
        val originName: String,
        /** **必须存**：R18 判定依赖它（R-STR-8 明确要求） */
        val sourceGroup: String?,
        val coverUrl: String?,
        val intro: String?,
        val kind: String?,
        val chapterWordCountText: String?,
    )

    /** 一个分类的快照。 */
    internal data class Snapshot(
        val sourceUrl: String,
        val categoryUrl: String,
        /** **是否在 R18 打开时写入** —— 决定关闭状态下能不能用 */
        val writtenWithR18: Boolean,
        val savedAt: Long,
        val books: List<CachedBook>,
    ) {
        fun isFresh(now: Long = System.currentTimeMillis()): Boolean =
            now - savedAt <= TTL_MS
    }

    /**
     * 序列化 / 反序列化（**纯函数，不依赖 Context**）。
     *
     * 抽出来是为了能写纯 JVM 单测 —— 项目里没有 Robolectric，
     * 而 `Context` 依赖会让缓存逻辑没法测。文件 IO 由外层负责。
     */
    internal object Codec {
        fun encode(
            sourceUrl: String,
            categoryUrl: String,
            writtenWithR18: Boolean,
            savedAt: Long,
            books: List<CachedBook>,
        ): String {
            val arr = JSONArray()
            books.forEach { b ->
                arr.put(
                    JSONObject().apply {
                        put("name", b.name)
                        put("author", b.author)
                        put("bookUrl", b.bookUrl)
                        put("origin", b.origin)
                        put("originName", b.originName)
                        // ★ R-STR-8：必须存 sourceGroup
                        put("sourceGroup", b.sourceGroup ?: "")
                        put("coverUrl", b.coverUrl ?: "")
                        put("intro", b.intro ?: "")
                        put("kind", b.kind ?: "")
                        put("chapterWordCountText", b.chapterWordCountText ?: "")
                    },
                )
            }
            return JSONObject().apply {
                put("sourceUrl", sourceUrl)
                put("categoryUrl", categoryUrl)
                put("writtenWithR18", writtenWithR18)
                put("savedAt", savedAt)
                put("books", arr)
            }.toString()
        }

        /** @return null = 内容坏掉了 */
        fun decode(
            text: String,
            r18Enabled: Boolean,
        ): Snapshot? = runCatching {
            val json = JSONObject(text)
            val writtenWithR18 = json.optBoolean("writtenWithR18")
            // ★ 核心规则：R18 关闭时不许用 R18 打开时写的快照
            if (!r18Enabled && writtenWithR18) return null

            val arr = json.optJSONArray("books") ?: JSONArray()
            val books = ArrayList<CachedBook>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                books.add(
                    CachedBook(
                        name = o.optString("name"),
                        author = o.optString("author"),
                        bookUrl = o.optString("bookUrl"),
                        origin = o.optString("origin"),
                        originName = o.optString("originName"),
                        sourceGroup = o.optString("sourceGroup").takeIf { it.isNotEmpty() },
                        coverUrl = o.optString("coverUrl").takeIf { it.isNotEmpty() },
                        intro = o.optString("intro").takeIf { it.isNotEmpty() },
                        kind = o.optString("kind").takeIf { it.isNotEmpty() },
                        chapterWordCountText = o.optString("chapterWordCountText").takeIf { it.isNotEmpty() },
                    ),
                )
            }
            Snapshot(
                sourceUrl = json.optString("sourceUrl"),
                categoryUrl = json.optString("categoryUrl"),
                writtenWithR18 = writtenWithR18,
                savedAt = json.optLong("savedAt"),
                books = books,
            )
        }.getOrNull()
    }

    private fun fileFor(sourceUrl: String, categoryUrl: String): File {
        // 用 hash 做文件名：URL 里有 / : ? 等不能做文件名
        val key = "${sourceUrl}|$categoryUrl".hashCode().toUInt().toString(16)
        return File(dir, "$key.json")
    }

    /**
     * 读快照。
     *
     * @param r18Enabled 当前 R18 状态。
     *   **false 时，`writtenWithR18 == true` 的快照直接返回 null**
     *   （不是「过滤掉成人书」，是整个快照不用 —— 因为没法保证
     *   我们重新判定的结果和写入时一致，而漏判就是泄露）。
     */
    fun read(
        sourceUrl: String,
        categoryUrl: String,
        r18Enabled: Boolean,
    ): Snapshot? {
        val f = fileFor(sourceUrl, categoryUrl)
        if (!f.exists()) return null
        return runCatching {
            val text = f.readText()
            val snap = Codec.decode(text, r18Enabled)
            if (snap == null) {
                // 要么内容坏了，要么是 R18 隔离拒绝 —— 后者不该删文件
                // （用户可能稍后打开 R18 还要用）。
                // 区分方式：内容能解析但被拒 = 保留；解析失败 = 删。
                val intact = runCatching { JSONObject(text) }.isSuccess
                if (!intact) f.delete()
                Log.d(TAG, "快照不可用（损坏或 R18 隔离）")
            }
            snap
        }.getOrElse { e ->
            Log.w(TAG, "读快照失败: ${e.message}")
            runCatching { f.delete() }
            null
        }
    }

    /** 写快照。 */
    fun write(
        sourceUrl: String,
        categoryUrl: String,
        r18Enabled: Boolean,
        books: List<CachedBook>,
    ) {
        if (books.isEmpty()) return
        runCatching {
            val text = Codec.encode(
                sourceUrl = sourceUrl,
                categoryUrl = categoryUrl,
                writtenWithR18 = r18Enabled,
                savedAt = System.currentTimeMillis(),
                books = books,
            )
            fileFor(sourceUrl, categoryUrl).writeText(text)
            evictIfNeeded()
        }.onFailure { Log.w(TAG, "写快照失败: ${it.message}") }
    }

    /**
     * 超过 [MAX_FILES] 时按最旧修改时间淘汰。
     *
     * 用 `lastModified()` 而不是文件里的 `savedAt`：
     * 后者是 JSON 字段，读一遍才知道，淘汰时没必要解析每个文件。
     * 两者在写入时几乎同时，差异可忽略。
     */
    private fun evictIfNeeded() {
        val files = dir.listFiles() ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }
            .take(files.size - MAX_FILES)
            .forEach { runCatching { it.delete() } }
        Log.d(TAG, "淘汰快照，剩 ${MAX_FILES} 个")
    }

    /** 清空所有快照（切换 R18 状态时调用，避免状态混用）。 */
    fun clearAll() {
        runCatching { dir.listFiles()?.forEach { it.delete() } }
    }

    /** 当前占用字节数（诊断用）。 */
    fun sizeBytes(): Long = runCatching {
        dir.listFiles()?.sumOf { it.length() } ?: 0L
    }.getOrDefault(0L)
}
