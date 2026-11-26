package com.ayanami.reader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.ayanami.reader.core.model.Book
import com.ayanami.reader.core.model.BookSource
import com.ayanami.reader.data.ReadingHistoryStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 阅读历史条目（UI 形态）。
 *
 * 数据源是 [ReadingHistoryStore] —— 与书架是**两份独立存储**。
 * 这里只做展示需要的整形（相对时间文案等）。
 */
data class RecentReading(
    /** 书籍详情页地址，作为唯一键 */
    val bookUrl: String,
    val bookName: String,
    val chapterTitle: String,
    val chapterIndex: Int,
    val updatedAt: Long,
    /** 章内字符偏移，续读时传回阅读器。 */
    val charOffset: Int = 0,
    /** 来源书源名，用于列表里显示小字。 */
    val originName: String = ""
) {
    /** 人类可读的时间。"刚刚" / "3 小时前" / "11-26" */
    val timeLabel: String
        get() {
            if (updatedAt <= 0) return ""
            val diff = System.currentTimeMillis() - updatedAt
            val min = diff / 60_000
            return when {
                min < 1 -> "刚刚"
                min < 60 -> "${min} 分钟前"
                min < 60 * 24 -> "${min / 60} 小时前"
                min < 60 * 24 * 7 -> "${min / (60 * 24)} 天前"
                else -> {
                    val d = java.time.Instant.ofEpochMilli(updatedAt)
                        .atZone(java.time.ZoneId.systemDefault())
                    "${d.monthValue}-${d.dayOfMonth}"
                }
            }
        }

    /** 进度文案：第 N 章。 */
    val progressLabel: String
        get() = if (chapterIndex >= 0) "第 ${chapterIndex + 1} 章" else ""
}

/**
 * 载入阅读历史列表。
 *
 * 走 [com.ayanami.reader.data.Repository.loadHistory] —— 它内部会先做一次
 * 旧 `progress.json` 的迁移，老用户升级后进度不会丢。
 */
fun ReaderViewModel.loadRecentReading() {
    viewModelScope.launch {
        val list = withContext(Dispatchers.IO) {
            repo.loadHistory().map { h ->
                RecentReading(
                    bookUrl = h.bookUrl,
                    bookName = h.bookName.ifBlank { guessNameFromUrl(h.bookUrl) },
                    chapterTitle = h.chapterTitle,
                    chapterIndex = h.chapterIndex,
                    updatedAt = h.updatedAt,
                    charOffset = h.charOffset,
                    originName = h.originName
                )
            }
        }
        setRecentReading(list)
    }
}

/** 清空阅读历史。书架不受影响。 */
fun ReaderViewModel.clearReadingHistory() {
    viewModelScope.launch {
        withContext(Dispatchers.IO) { repo.clearHistory() }
        setRecentReading(emptyList())
        toast("阅读历史已清空（书架不受影响）")
    }
}

/** 从 URL 猜书名（进度里没记 name 时的兜底）。 */
private fun guessNameFromUrl(url: String): String {
    val seg = url.trimEnd('/').substringAfterLast('/')
        .substringBefore('?')
        .substringBeforeLast('.')
    return seg.ifBlank { "未知书名" }
}

/**
 * 打开一条最近阅读记录。
 *
 * 需要先找回它属于哪个书源：历史里存的是 bookUrl，
 * 而 bookUrl 是某个源解析出来的绝对地址。
 * 用 `bookSourceUrl` 前缀匹配 —— 书源地址就是它自己站点的根。
 */
fun ReaderViewModel.openRecent(item: RecentReading) {
    val src = matchSource(item.bookUrl)
    if (src == null) {
        toast("找不到这本书对应的书源，可能已被删除")
        return
    }
    viewModelScope.launch {
        _state.value = _state.value.copy(
            loadingToc = true, toc = emptyList(), openedBook = null
        )
        val info = withContext(Dispatchers.IO) { repo.session(src).bookInfo(item.bookUrl) }
        if (info == null) {
            _state.value = _state.value.copy(loadingToc = false)
            toast("详情页抓取失败，书源可能失效了")
            return@launch
        }
        val toc = withContext(Dispatchers.IO) { repo.session(src).toc(info) }
        // 用历史里的书名兜底：站点标题常带广告后缀
        val name = info.name.ifBlank { item.bookName }
        _state.value = _state.value.copy(
            loadingToc = false,
            openedBook = info.copy(name = name),
            toc = toc,
            chapter = null,
            chapterIndex = -1
        )
        if (toc.isEmpty()) toast("目录为空")
    }
}

/** 按 bookUrl 前缀找书源。长的优先 —— 避免短域名的源抢走长域名的书。 */
internal fun ReaderViewModel.matchSource(bookUrl: String): BookSource? =
    _state.value.sources
        .filter { bookUrl.startsWith(it.bookSourceUrl.trimEnd('/')) }
        .maxByOrNull { it.bookSourceUrl.length }

/**
 * 打开指定书籍（供 [com.ayanami.reader.mod.HostServices] 用）。
 *
 * 与 [openRecent] 的区别：调用方已经知道是哪本书、哪个源，不用再猜。
 */
fun ReaderViewModel.openBookWith(source: BookSource, bookUrl: String) {
    viewModelScope.launch {
        _state.value = _state.value.copy(loadingToc = true, toc = emptyList(), openedBook = null)
        val info = withContext(Dispatchers.IO) { repo.session(source).bookInfo(bookUrl) }
        if (info == null) {
            _state.value = _state.value.copy(loadingToc = false)
            toast("详情页抓取失败")
            return@launch
        }
        val toc = withContext(Dispatchers.IO) { repo.session(source).toc(info) }
        _state.value = _state.value.copy(
            loadingToc = false,
            openedBook = info,
            toc = toc,
            chapter = null,
            chapterIndex = -1
        )
        if (toc.isEmpty()) toast("目录为空")
    }
}
