package com.ayanami.reader.core.bookstore

import com.ayanami.reader.core.classify.BookClassifier
import com.ayanami.reader.core.model.SearchBook
import com.ayanami.reader.core.rule.LenientJson
import java.io.File

/**
 * 书城首屏快照。
 *
 * ### 为什么需要它
 *
 * 书城首屏要并发拉 N 个源的发现页，实测冷启动到有内容要 4–12 秒
 * （取决于源的数量和网速）。这段时间用户面对的是空列表 + 转圈 ——
 * 而有内容之后，它们其实**和上次几乎一样**。
 *
 * 所以：把上一次聚合结果落盘，冷启动先秒出快照，同时后台静默刷新。
 * 用户看到的是「立刻有内容，过一会儿默默换上更新的」。
 *
 * ### 有效期 30 分钟
 *
 * 太短没意义（书城更新频率本来就不高），太长会显示已经下架的书。
 * 过期**不删除**，只是不再用它垫首屏 —— 见 [load] 的 `allowStale`。
 *
 * ### 为什么不存 classification
 *
 * `BookClassifier.Result` 里有 enum 和列表，反序列化容易随版本漂移
 * （加一个 enum 值，旧快照就读不出来了）。分类是**纯本地计算**、
 * 纳秒级，重新算一遍比反序列化更稳。所以快照只存原始 [SearchBook]。
 */
object BookstoreSnapshot {

    /** 快照有效期。 */
    const val TTL_MS = 30 * 60 * 1000L

    /** 落盘形态。字段命名保持精简，减小文件体积。 */
    internal data class Payload(
        val savedAt: Long = 0,
        val books: List<SearchBook> = emptyList(),
        /**
         * `bookSourceUrl → bookSourceGroup` 快照。
         *
         * ### 为什么必须有这个字段
         *
         * 分类是恢复时现算的，而 `BookClassifier.classify()` 判定成人向
         * **依赖 `sourceGroup`**：分组叫「R18」的源，它出的书整源都算成人。
         * v0.7.x 的快照没有存源分组 → 恢复时 `sourceGroup = null` →
         * `isAdult` 变 false → **成人书漏进全年龄列表**。
         *
         * 光靠书名词库是挡不住的（分类标签是「玄幻」的书照样可能出自 R18 源），
         * 所以分组必须跟着快照一起落盘。
         *
         * 默认空 map：旧版本快照能正常读出来（走兜底策略，见 [load]）。
         */
        val sourceGroups: Map<String, String> = emptyMap()
    )

    /** 一份可用的快照。 */
    data class Snapshot(
        val books: List<BookstoreEngine.StoreBook>,
        val savedAt: Long
    ) {
        val ageMs: Long get() = System.currentTimeMillis() - savedAt
        val isFresh: Boolean get() = ageMs in 0..TTL_MS
    }

    fun file(dir: File): File = File(dir, "bookstoreSnapshot.json")

    /**
     * 保存。失败静默 —— 缓存坏了不该影响主流程。
     *
     * @param sourceGroups 当前参与聚合的 `bookSourceUrl → bookSourceGroup`。
     *   **必须传**，否则快照恢复后 R18 判定会退回「只看书名词库」，
     *   从 R18 源来的正常书名书籍会漏进全年龄列表。
     */
    fun save(
        dir: File,
        books: List<BookstoreEngine.StoreBook>,
        sourceGroups: Map<String, String> = emptyMap()
    ) {
        runCatching {
            val payload = Payload(
                savedAt = System.currentTimeMillis(),
                books = books.map { it.book },
                sourceGroups = sourceGroups.filterValues { it.isNotBlank() }
            )
            file(dir).writeText(LenientJson.lenient.toJson(payload))
        }
    }

    /**
     * 读取。
     *
     * @param allowStale 是否接受过期快照。冷启动垫首屏用 true（有总比没有好），
     *   判断「要不要刷新」用 [Snapshot.isFresh]。
     * @param adultOn 当前 R18 开关。**这是安全闸门**：
     *   - `true` → 正常恢复，源分组会把 R18 书籍正确标成成人向
     *   - `false` → 恢复结果会再次按 `isAdult` 硬过滤一遍。
     *     旧版本快照（没有 [Payload.sourceGroups]）在关闭 R18 时
     *     无法可靠判定来源，宁可少显示也不漏 —— 由调用方决定要不要垫首屏。
     */
    fun load(
        dir: File,
        allowStale: Boolean = true,
        adultOn: Boolean = true
    ): Snapshot? {
        val f = file(dir)
        if (!f.exists()) return null
        val payload = runCatching {
            LenientJson.lenient.fromJson(f.readText(), Payload::class.java)
        }.getOrNull() ?: return null
        if (payload.books.isEmpty()) return null

        var restored = payload.books.map { it.toStoreBook(payload.sourceGroups) }
        // 关着 R18 就再挡一次。正常快照里的成人书已经带 isAdult=true，
        // 这条过滤是给「旧格式快照 / 分组信息缺失」兜底的。
        if (!adultOn) restored = restored.filterNot { it.classification.isAdult }
        if (restored.isEmpty()) return null

        val snap = Snapshot(restored, payload.savedAt)
        if (!allowStale && !snap.isFresh) return null
        return snap
    }

    fun clear(dir: File) {
        runCatching { file(dir).delete() }
    }

    /**
     * 快照里的书是裸 [SearchBook]，分类现算。
     *
     * @param sourceGroups 恢复 `sourceGroup` —— 少了它 R18 源的书会被判成非成人。
     */
    private fun SearchBook.toStoreBook(
        sourceGroups: Map<String, String> = emptyMap()
    ): BookstoreEngine.StoreBook =
        BookstoreEngine.StoreBook(
            book = this,
            classification = BookClassifier.classify(
                name = name,
                author = author,
                intro = intro,
                kindRaw = kind,
                sourceGroup = sourceGroups[origin]
            ),
            categoryHint = ""
        )
}
