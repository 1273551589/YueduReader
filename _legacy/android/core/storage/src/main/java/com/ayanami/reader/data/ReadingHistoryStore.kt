package com.ayanami.reader.data

import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * 阅读历史 —— 打开过就读过，**自动写**，用户不能手动「加」。
 *
 * 和 [BookshelfStore] 是两份文件、两套语义：
 *
 * - 这里每读一章就更新一次（阅读器的职责）
 * - 书架只由用户点「加入书架」写
 *
 * 支持一键清空 —— 清历史不该影响收藏，这是分开存之后才有的事。
 */
class ReadingHistoryStore(private val dir: File) {

    private val gson = com.ayanami.reader.core.rule.LenientJson.lenient
    private val file: File get() = File(dir, ReadingHistoryStore.FILE_NAME).also { dir.mkdirs() }

    data class HistoryItem(
        val bookUrl: String = "",
        val bookName: String = "",
        val chapterTitle: String = "",
        val chapterIndex: Int = -1,
        /**
         * 章内**字符**偏移。
         *
         * 不是像素、不是页码 —— 页码是排版产物，字号一改就失效；
         * 字符下标跨排版稳定，才是能落盘的东西。
         */
        val charOffset: Int = 0,
        val origin: String = "",
        val originName: String = "",
        val updatedAt: Long = 0L
    )

    /** 最近读过，按时间倒序。 */
    fun load(limit: Int = Int.MAX_VALUE): List<HistoryItem> {
        if (!file.exists()) return emptyList()
        val text = runCatching { file.readText() }.getOrNull() ?: return emptyList()
        val list = runCatching {
            gson.fromJson<List<HistoryItem>>(text, object : TypeToken<List<HistoryItem>>() {}.type)
        }.getOrNull() ?: return emptyList()
        return list.sortedWith(
            compareByDescending<HistoryItem> { it.updatedAt }.thenBy { it.bookUrl }
        ).take(limit)
    }

    fun find(bookUrl: String): HistoryItem? = load().firstOrNull { it.bookUrl == bookUrl }

    fun save(list: List<HistoryItem>) {
        file.writeText(
            gson.toJson(
                list.sortedWith(compareByDescending<HistoryItem> { it.updatedAt }.thenBy { it.bookUrl })
            )
        )
    }

    /**
     * 记一次阅读。同一本书只留一条（按 bookUrl 覆盖），不堆历史。
     *
     * `bookName` 为空时**保留旧值** —— 早期版本没存书名，
     * 直接覆盖会让书架/历史里出现一串 URL 尾巴。
     */
    fun record(item: HistoryItem, now: Long = System.currentTimeMillis()): Unit {
        val list = load()
        val old = list.firstOrNull { it.bookUrl == item.bookUrl }
        val merged = item.copy(
            bookName = item.bookName.ifBlank { old?.bookName ?: "" },
            origin = item.origin.ifBlank { old?.origin ?: "" },
            originName = item.originName.ifBlank { old?.originName ?: "" },
            updatedAt = now
        )
        save(list.filterNot { it.bookUrl == item.bookUrl } + merged)
    }

    fun remove(bookUrl: String): Boolean {
        val list = load()
        val next = list.filterNot { it.bookUrl == bookUrl }
        if (next.size == list.size) return false
        save(next)
        return true
    }

    /** 一键清空。收藏不受影响。 */
    fun clear() {
        save(emptyList())
    }

    fun size(): Int = load().size

    companion object {
        const val FILE_NAME = "readingHistory.json"
    }
}
