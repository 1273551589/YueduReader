package com.ayanami.reader.data

import com.ayanami.reader.core.model.Book
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * 书架 —— 用户**主动收藏**的书。
 *
 * ### 为什么要和阅读历史彻底分离
 *
 * v0.7.x 只有一份 `progress.json`，书架页直接把「最近打开过的书」当成
 * 书架渲染。后果：
 *
 * - 只是点进去看一眼的书也进了书架，用户没法「只留我想看的」
 * - 移出书架就必然丢进度（因为是同一条记录），只能二选一
 * - 书架没法承载「置顶 / 排序 / 分组 / 封面墙」这类真正属于收藏的语义
 *
 * 现在拆成两个文件：
 *
 * | 文件 | 谁在写 | 语义 |
 * |---|---|---|
 * | `bookshelf.json` | 用户显式点「加入书架」 | 收藏。**只有用户能改** |
 * | `progress.json` | 阅读器每次翻章/停手 | 读过的痕迹。**自动写** |
 *
 * 两者用 `bookUrl` 关联但互不覆盖：移出书架不清进度，
 * 清空历史不影响收藏。
 */
class BookshelfStore(private val dir: File) {

    private val gson = com.ayanami.reader.core.rule.LenientJson.lenient
    private val file: File get() = File(dir, BookshelfStore.FILE_NAME).also { dir.mkdirs() }

    /** 书架条目。字段比 [Book] 少，但足够渲染网格/列表并跳转阅读。 */
    data class ShelfItem(
        val bookUrl: String = "",
        val name: String = "",
        val author: String = "",
        val coverUrl: String? = null,
        /** 来源书源名，详情页重开时用来选源。 */
        val origin: String = "",
        val originName: String = "",
        /** 加入时间，列表默认按它倒序。 */
        val addedAt: Long = 0L,
        /** 置顶。置顶组永远排在前面，组内仍按 [addedAt] 倒序。 */
        val pinned: Boolean = false,
        /**
         * 「已读到最新章」提示用的最后章名。
         *
         * 阅读时由阅读器回写（不是用户操作），但**只更新这一个字段**，
         * 不下沉成「历史」语义 —— 书架需要它来显示进度。
         */
        val lastChapter: String? = null,
        /** 已读到的章号，-1 表示还没开始读。 */
        val readChapterIndex: Int = -1
    ) {
        /** 展示用的稳定键。 */
        val key: String get() = bookUrl
    }

    fun load(): List<ShelfItem> {
        if (!file.exists()) return emptyList()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val list = runCatching {
            gson.fromJson<List<ShelfItem>>(text, object : TypeToken<List<ShelfItem>>() {}.type)
        }.getOrNull() ?: return emptyList()
        return sort(list)
    }

    /** 置顶优先，组内按加入时间倒序。不做原地排序，返回新列表。 */
    private fun sort(list: List<ShelfItem>): List<ShelfItem> =
        list.sortedWith(
            compareByDescending<ShelfItem> { it.pinned }
                .thenByDescending { it.addedAt }
                .thenBy { it.bookUrl }   // 时间戳相同时保证顺序稳定
        )

    fun save(list: List<ShelfItem>) {
        file.writeText(gson.toJson(sort(list)))
    }

    fun contains(bookUrl: String): Boolean = load().any { it.bookUrl == bookUrl }

    /**
     * 加入书架。幂等 —— 已在书架时直接返回 false，重写一次会把
     * `addedAt` 刷成当前时间，书架顺序会莫名其妙跳。
     */
    fun add(book: Book, now: Long = System.currentTimeMillis()): Boolean {
        val list = load()
        if (list.any { it.bookUrl == book.bookUrl }) return false
        val item = ShelfItem(
            bookUrl = book.bookUrl,
            name = book.name,
            author = book.author,
            coverUrl = book.coverUrl,
            origin = book.origin,
            originName = book.originName,
            addedAt = now,
            lastChapter = book.lastChapter,
            readChapterIndex = -1
        )
        save(list + item)
        return true
    }

    /** 移出书架。**不动** 阅读历史 —— 那是另一份存储。 */
    fun remove(bookUrl: String): Boolean {
        val list = load()
        val next = list.filterNot { it.bookUrl == bookUrl }
        if (next.size == list.size) return false
        save(next)
        return true
    }

    /** 置顶/取消置顶。不存在返回 false。 */
    fun setPinned(bookUrl: String, pinned: Boolean): Boolean {
        val list = load()
        val target = list.firstOrNull { it.bookUrl == bookUrl } ?: return false
        save(list.map { if (it.bookUrl == bookUrl) target.copy(pinned = pinned) else it })
        return true
    }

    /**
     * 回写阅读进度到书架条目（只更新最后章与已读章号）。
     *
     * 书不在书架时什么都不做 —— 阅读不该顺手把书加进收藏。
     */
    fun noteRead(bookUrl: String, chapterIndex: Int, chapterTitle: String): Boolean {
        val list = load()
        val target = list.firstOrNull { it.bookUrl == bookUrl } ?: return false
        save(
            list.map {
                if (it.bookUrl != bookUrl) it
                else it.copy(lastChapter = chapterTitle.ifBlank { it.lastChapter }, readChapterIndex = chapterIndex)
            }
        )
        return true
    }

    /** 只保留这些 bookUrl（用于「清理失效收藏」）。 */
    fun retain(urls: Set<String>) {
        save(load().filter { it.bookUrl in urls })
    }

    fun clear() {
        save(emptyList())
    }

    companion object {
        const val FILE_NAME = "bookshelf.json"
    }
}
