package com.ayanami.reader.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewModelScope
import com.ayanami.reader.core.model.Book
import com.ayanami.reader.data.BookshelfStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书架状态与操作。
 *
 * ### 与阅读历史的边界
 *
 * 本文件里**只有**收藏相关的东西：
 * - [ReaderViewModel.shelf] 只存用户点过「加入书架」的书
 * - 阅读行为（翻章、写进度）绝不会调用这里的 add
 *
 * 「继续阅读」用的最近位置来自 [loadRecentReading]（读历史存储），
 * 两者通过 `bookUrl` 关联，但存储与本文件互不写入。
 */
class ShelfUiState {

    /** 书架条目（已按「置顶优先 + 加入时间倒序」排好）。 */
    var items by mutableStateOf<List<BookshelfStore.ShelfItem>>(emptyList())
        internal set

    /** 是否正在读取（首屏骨架用）。 */
    var loading by mutableStateOf(true)
        internal set

    /** 书架里是否有这本书。Compose 会订阅 [items]，所以这里派生即可。 */
    fun contains(bookUrl: String): Boolean = items.any { it.bookUrl == bookUrl }

    val count: Int get() = items.size
}

/** 供 Compose 便捷读取。 */
val ReaderViewModel.shelf: ShelfUiState get() = shelfState

/** 载入书架。 */
fun ReaderViewModel.loadShelf() {
    viewModelScope.launch {
        shelfState.loading = true
        val list = withContext(Dispatchers.IO) { repo.bookshelf.load() }
        shelfState.items = list
        shelfState.loading = false
    }
}

/**
 * 加入书架。
 *
 * @return 是否**新增**成功（已在书架返回 false，不会重复写盘）
 */
fun ReaderViewModel.addToShelf(book: Book): Boolean {
    // 同步写盘 —— 用户点了按钮要立刻看到「已收藏」，
    // 走异步会让按钮闪一下又变回未收藏的样子
    val added = repo.bookshelf.add(book)
    if (added) {
        shelfState.items = repo.bookshelf.load()
        toast("已加入书架")
    } else {
        toast("这本书已在书架里")
    }
    return added
}

/** 移出书架。**不清**阅读历史 —— 那是另一份存储。 */
fun ReaderViewModel.removeFromShelf(bookUrl: String): Boolean {
    val removed = repo.bookshelf.remove(bookUrl)
    if (removed) {
        shelfState.items = repo.bookshelf.load()
        toast("已移出书架（阅读记录仍保留）")
    }
    return removed
}

/** 置顶 / 取消置顶。 */
fun ReaderViewModel.toggleShelfPin(bookUrl: String) {
    val current = shelfState.items.firstOrNull { it.bookUrl == bookUrl } ?: return
    repo.bookshelf.setPinned(bookUrl, !current.pinned)
    shelfState.items = repo.bookshelf.load()
}

/** 是否在书架。 */
fun ReaderViewModel.isInShelf(bookUrl: String): Boolean =
    shelfState.items.any { it.bookUrl == bookUrl }

/**
 * 阅读时回写书架的最后章提示。
 *
 * 与 [com.ayanami.reader.data.Repository.saveProgress] 的区别：
 * 那个写**历史**（全量、自动），这个只更新**已在书架**那一本的
 * 「读到第几章」提示。不在书架时静默跳过，绝不顺手加入。
 */
fun ReaderViewModel.noteShelfProgress(bookUrl: String, chapterIndex: Int, chapterTitle: String) {
    if (repo.bookshelf.noteRead(bookUrl, chapterIndex, chapterTitle)) {
        shelfState.items = repo.bookshelf.load()
    }
}

/**
 * 从书架点开一本书 → 抓详情与目录。
 *
 * 与 [openRecent] 的区别：这条路径的**书名与来源是已知的**（收藏时存了），
 * 所以找不到书源时能用存下来的书名给出可读的提示，而不是只说「找不到」。
 */
fun ReaderViewModel.openShelfItem(bookUrl: String) {
    val src = matchSource(bookUrl)
        ?: repo.loadSources().firstOrNull { bookUrl.startsWith(it.bookSourceUrl.trimEnd('/')) }

    if (src == null) {
        toast("找不到这本书对应的书源，可能已被删除")
        return
    }

    viewModelScope.launch {
        _state.value = _state.value.copy(loadingToc = true, toc = emptyList(), openedBook = null)
        val info = withContext(Dispatchers.IO) { repo.session(src).bookInfo(bookUrl) }
        if (info == null) {
            _state.value = _state.value.copy(loadingToc = false)
            toast("详情页抓取失败，书源可能失效了")
            return@launch
        }
        val toc = withContext(Dispatchers.IO) { repo.session(src).toc(info) }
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
