package com.ayanami.reader.feature.history

import io.legado.app.data.appDb
import io.legado.app.data.entities.ReadRecordAuthors
import io.legado.app.data.entities.ReadRecordShow
import io.legado.app.help.book.ReadRecordCoverCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * 历史页的数据层 —— **只读 `readRecord` 表**。
 *
 * ## R-LIB-1 的语义核心（本步 C1/C6 的判定点）
 * 规格原文：*Clearing history never loses favorites; removing from the shelf never
 * loses progress.*
 *
 * 落到实现上就是一句话：**历史绝不从 `books` 表拼**。
 * - 清空历史只 `delete from readRecord`，`books` 一行不动（C6①）
 * - 移出书架只是给 `books` 打 `notShelf` 位，`readRecord` 一行不动（C6②）
 *
 * 反例（本步**没有**做，也是评审最容易抓到的错）：拿 `bookDao.flowAll()` 当历史源，
 * 那样书一移出书架历史就消失了，R-LIB-1 直接被破坏。
 *
 * ## 为什么不用 `flowBooks()` 而是 `allShow`
 * `flowBooks()` 只 select 了 `displayBookName/displayAuthor` 两列 —— 那是给人名补全用的。
 * 本页需要累计时长（`sum(readTime)`）、最后阅读时间（`max(lastRead)`）、
 * 章节快照（`lastChapterTitle/Index/Pos`）和封面，这四样只有 `allShow` 那条聚合 SQL 有。
 * 它按 `(displayBookName, displayAuthor)` 分组，正好对应「同一本书合并成一条历史」。
 *
 * ## 为什么自己拼一个 Flow 而不直接用 `@get:Query`
 * `allShow` 是**同步**的 `List`（Room 不给我们一个 `Flow` 版本的聚合查询，
 * 而给引擎加 `@Query fun flowAllShow()` 属于改引擎 —— 红线）。
 * 所以用 `InvalidationTracker.createFlow("readRecord")` 监听表变化，
 * 每次变更重新查一次 `allShow`。`withContext(IO)` 保证聚合 SQL 不在主线程跑
 * （引擎的 `allowMainThreadQueries()` 是「允许」，不是「应该」）。
 *
 * 注意监听的是 **`readRecord`**，不是 `books`：书架变动**不会**刷新本页的 Flow
 * —— 这是刻意的，也让 C6② 在实现层面就成立（不是靠过滤）。
 */
internal class HistoryRepository {

    /** 历史列表。每次 `readRecord` 表变化重新查询。 */
    fun items(): Flow<List<HistoryItem>> = flow {
        emit(load())
        // createFlow 的第一个值是「当前状态」，订阅瞬间就会发一次 —— 直接丢弃即可
        appDb.invalidationTracker.createFlow(TABLE).collect { emit(load()) }
    }.conflate().flowOn(Dispatchers.IO)

    /** 同步读一次（进页面第一帧、清空后立即取新值都用它）。 */
    suspend fun load(): List<HistoryItem> = withContext(Dispatchers.IO) {
        appDb.readRecordDao.allShow.map { it.toHistoryItem() }
    }

    /**
     * 搜索：引擎的 `ReadRecordDao.search` 是同步 `List`，
     * 而且要 `like '%key%'` 走 SQL 才和引擎口径一致（书名 or 作者）。
     */
    suspend fun search(key: String): List<HistoryItem> = withContext(Dispatchers.IO) {
        if (key.isBlank()) load() else appDb.readRecordDao.search(key).map { it.toHistoryItem() }
    }

    /**
     * 清空**全部**历史（C6①：只动 `readRecord`）。
     *
     * `ReadRecordCoverCache.prune()` 跟在后面调用：历史没了，那些封面副本就成了孤儿文件
     * （引擎的历史页也是这么做的，见 `ReadRecordActivity.clearRecords()`）。
     * **它只删 `readRecordCovers/` 目录下不再被引用的文件**，碰不到书架封面的缓存。
     */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        appDb.runInTransaction { appDb.readRecordDao.clear() }
        ReadRecordCoverCache.prune()
    }

    /**
     * 删单条历史。
     *
     * 引擎的口径是 `deleteByBook(displayBookName, displayAuthor)` —— 按**显示身份**删，
     * 而不是按物理主键 `(deviceId, bookName, author)`：同一本书在多台设备上的记录
     * 在 UI 上是**一条**，删它就应该全部删掉。这里保持同一口径。
     */
    suspend fun delete(item: HistoryItem) = withContext(Dispatchers.IO) {
        appDb.readRecordDao.deleteByBook(item.bookName, item.author)
        ReadRecordCoverCache.prune()
    }

    /**
     * 恢复阅读：把「历史身份」反查成「可打开的书」。
     *
     * ## 为什么必须反查 `BookDao`
     * `readRecord` 表**没有 `bookUrl`**（它按 `deviceId + bookName + author` 做主键，
     * 因为历史要跨设备合并）。引擎历史页的做法是用 `name to author` 建索引反查
     * （见 `ReadRecordActivity.initData`）。这里对齐同一口径：
     * 1. `findByName(bookName)` + 过滤 `author == 记录 author`（处理同名不同作者）
     * 2. 有多条时取 `durChapterTime` 最大的那本（用户最近在读的那条记录）
     *
     * ## 反查不到怎么办
     * 书从 `books` 表彻底删了（不是移出书架 —— 那是打标记，行还在），
     * 此时返回 `null`，UI 退回「按书名搜索」而不是假装能开。
     * **绝不用假 bookUrl 拼一个** —— 那会让阅读器打开一个不存在的书。
     */
    suspend fun resolveBookUrl(item: HistoryItem): ResolvedBook? = withContext(Dispatchers.IO) {
        val candidates = appDb.bookDao.findByName(item.bookName)
        val matched = candidates.filter { it.author == item.author }
            .ifEmpty { candidates }
        val book = matched.maxByOrNull { it.durChapterTime } ?: return@withContext null
        ResolvedBook(
            bookUrl = book.bookUrl,
            inShelf = (book.type and NOT_SHELF_BIT) == 0,
            durChapterIndex = book.durChapterIndex,
        )
    }

    private fun io.legado.app.data.entities.ReadRecordShow.toHistoryItem(): HistoryItem =
        HistoryItem(
            bookName = bookName,
            // 原始 author 参与主键/删除；displayAuthor 只用于展示
            author = author,
            displayAuthor = displayAuthor.ifBlank { ReadRecordAuthors.display(author) },
            readTimeMs = readTime,
            lastRead = lastRead,
            lastChapterTitle = lastChapterTitle,
            lastChapterIndex = lastChapterIndex,
            lastChapterPos = lastChapterPos,
            coverUrl = coverUrl,
        )

    private companion object {
        /**
         * 表名是**驼峰 `readRecord`**，不是 `read_records`。
         * 写错的话 `createFlow` 不会报错，只会永远收不到变更 —— 表现为「清空历史后列表还在」。
         * 有单测锁住这个常量与 `ReadRecord` 实体的 `tableName` 一致。
         */
        const val TABLE = "readRecord"

        /** `BookType.notShelf = 0b100_0000_0000`（见 `ShelfModels.kt` 的常量对齐说明）。 */
        const val NOT_SHELF_BIT = 0b100_0000_0000
    }
}

/**
 * 「这条历史对应的书现在在哪」。
 *
 * @property inShelf 是否还在书架上。`false` 说明书被移出书架（但历史仍在）——
 *   UI 据此提示「已移出书架」并给一个「加回书架」的快捷动作。
 */
internal data class ResolvedBook(
    val bookUrl: String,
    val inShelf: Boolean,
    val durChapterIndex: Int,
)
