package com.ayanami.reader.feature.shelf

import io.legado.app.constant.BookType
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.data.entities.BookGroup
import io.legado.app.help.book.addType
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.removeType
import io.legado.app.help.book.update
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/**
 * 书架的数据层：**只读引擎的公开 API**（`appDb.bookDao` / `appDb.bookGroupDao`
 * 以及 `help/book` 下那几个公开扩展函数），一行引擎代码都不改。
 *
 * ## 为什么不用 `flowBookshelfBooks()`
 * 那个 query 为了体积只 select 了 12 个列，返回的 `BookshelfBook` **没有**
 * `totalChapterNum` / `durChapterIndex` / `durChapterTitle` ——
 * 而本页的未读徽章与「读到第N章」恰恰全靠这三个字段。
 * 所以走 `flowAll()`（`SELECT * FROM books ORDER BY durChapterTime DESC`）再过滤
 * `isNotShelf`，拿到的是完整的 `Book`。
 *
 * 代价：把「移出书架但保留记录」的书也读出来了。`books` 表在这种场景下通常
 * 几十到几百行，一次 `SELECT *` 完全可接受。加一个新 query 当然更省，
 * 但那要改 `BookDao`，**违反本步的引擎零改动红线**。
 *
 * ## 分组为什么在内存里过滤
 * 见 `ShelfModels.kt` 的 `matchesGroup`：一次订阅 + 内存过滤，
 * 切分组不会重新订阅 Flow，切太快也不会闪一帧旧数据。
 */
internal class ShelfRepository {

    /** 书架上的全部书（已排除 `notShelf`），沿用引擎的 `durChapterTime desc` 排序。 */
    val books: Flow<List<ShelfItem>> =
        appDb.bookDao.flowAll().map { list ->
            list.filterNot { it.isNotShelf }.map { it.toShelfItem() }
        }

    /**
     * 分组 tab 的数据源。
     *
     * 保留规则（与引擎 `BookGroupDao.show` 那条大 SQL 的意图一致，只是简化）：
     * - `show == false` 的分组一律不显示（用户在分组管理里关掉了）
     * - `groupId >= 0` 的用户分组**即使为空也显示**（刚建完就消失会让人以为没建成功）
     * - 内置分组（负 id）只有真的有书时才显示
     */
    val groups: Flow<List<ShelfGroup>> =
        combine(appDb.bookGroupDao.flowAll(), books) { allGroups, shelfBooks ->
            val sum = userGroupIdsSumOf(allGroups)
            allGroups
                .filter { it.show }
                .filter { group ->
                    group.groupId >= 0 || shelfBooks.any { it.matchesGroup(group.groupId, sum) }
                }
                .sortedBy { it.order }
                .map { it.toShelfGroup() }
        }

    /**
     * 移出书架：打 `notShelf` 位，**保留书籍记录**（与引擎同一语义）。
     *
     * 走的是引擎自己的 `Book.addType` / `Book.update()`，不是手写 SQL ——
     * 这样「封面字段不被覆盖」等细节跟引擎行为完全一致
     * （`Book.update()` 内部是 `updatePreservingCustomCoverUrl`）。
     *
     * @return 真的改变了状态才返回 `true`
     */
    suspend fun removeFromShelf(bookUrl: String): Boolean {
        val book = appDb.bookDao.getBook(bookUrl) ?: return false
        if (book.isNotShelf) return false
        book.addType(BookType.notShelf)
        book.update()
        return true
    }

    /** 加入书架：清掉 `notShelf` 位。 */
    suspend fun addToShelf(bookUrl: String): Boolean {
        val book = appDb.bookDao.getBook(bookUrl) ?: return false
        if (!book.isNotShelf) return false
        book.removeType(BookType.notShelf)
        book.update()
        return true
    }
}

/** 页面上的一格分组 tab。 */
internal data class ShelfGroup(
    val groupId: Long,
    val groupName: String,
    val order: Int,
)

/**
 * 所有 `groupId >= 0` 分组 id 之和。
 *
 * 引擎把分组当**位掩码**用（一个分组一个 bit），所以「这本书属于任何用户分组」
 * 可以写成 `(book.group and sum) != 0L` —— 不用 join，也不用 N 次查询。
 * 这里复用同一个技巧，保证内存过滤与 `BookDao.flowByGroup` 的 SQL 结果一致。
 */
internal fun userGroupIdsSumOf(groups: List<BookGroup>): Long =
    groups.filter { it.groupId >= 0 }.sumOf { it.groupId }

private fun Book.toShelfItem(): ShelfItem = ShelfItem(
    bookUrl = bookUrl,
    name = name,
    author = author,
    // 与 BookshelfBook.displayCover 同一条优先级链：持久化封面 > 自定义封面 > 书源封面
    coverUrl = persistedCoverUrl?.takeIf { it.isNotEmpty() }
        ?: customCoverUrl?.takeIf { it.isNotEmpty() }
        ?: coverUrl,
    groupId = group,
    type = type,
    totalChapterNum = totalChapterNum,
    durChapterIndex = durChapterIndex,
    durChapterPos = durChapterPos,
    durChapterTitle = durChapterTitle,
    latestChapterTitle = latestChapterTitle,
    latestChapterTime = latestChapterTime,
    durChapterTime = durChapterTime,
    order = order,
)

private fun BookGroup.toShelfGroup(): ShelfGroup = ShelfGroup(
    groupId = groupId,
    groupName = groupName.ifBlank { "分组$groupId" },
    order = order,
)
