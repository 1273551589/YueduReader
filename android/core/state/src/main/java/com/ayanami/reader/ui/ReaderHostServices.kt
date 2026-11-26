package com.ayanami.reader.ui

import com.ayanami.reader.core.model.Book
import com.ayanami.reader.core.model.BookChapter
import com.ayanami.reader.mod.HostServices
import com.ayanami.reader.mod.NavEventBus

/**
 * [HostServices] 的实现 —— 功能模块跨模块调用的**唯一通道**。
 *
 * ### 为什么放在 state 中枢
 *
 * 它要同时看得到「书架」「阅读器状态」「导航」三样东西，只有 state 中枢
 * 全都持有。放在任何一个 feature 模块里都会让那个模块变成事实上的宿主。
 *
 * ### 导航怎么发出去
 *
 * [openReader] 不能直接拿 `NavHostController`（那属于 UI 层，且可能还没建好）。
 * 所以走 [NavEventBus]：宿主订阅事件后自己导航。
 * 这样「阅读器还没打开时先点了详情页的章节」也不会崩。
 */
class ReaderHostServices(private val vm: ReaderViewModel) : HostServices {

    override fun openReader(book: Book, chapters: List<BookChapter>, startIndex: Int) {
        // 详情页可能已经抓过目录了，直接复用，避免再发一轮网络
        vm.applyOpenedBook(book, chapters)
        val index = startIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
        if (chapters.isNotEmpty()) {
            vm.loadChapter(chapters[index], index)
        }
        NavEventBus.emit(NavEventBus.Event.OpenReader)
    }

    override fun addToBookshelf(book: Book): Boolean = vm.addToShelf(book)

    override fun removeFromBookshelf(bookUrl: String): Boolean = vm.removeFromShelf(bookUrl)

    override fun isInBookshelf(bookUrl: String): Boolean = vm.isInShelf(bookUrl)

    override fun readingProgressOf(bookUrl: String): HostServices.ReadingProgress? {
        val h = vm.repo.history.find(bookUrl) ?: return null
        return HostServices.ReadingProgress(
            chapterIndex = h.chapterIndex,
            chapterTitle = h.chapterTitle,
            charOffset = h.charOffset
        )
    }

    override fun notifyThemeChanged() {
        vm.notifySettingsChanged()
    }

    override fun toast(message: String) {
        vm.toast(message)
    }

    /**
     * 把「当前打开的书 + 目录」直接写进 UI 状态。
     *
     * 用于「外部模块已经抓到目录、只想打开阅读器」的场景，
     * 避免阅读器再抓一次详情页。
     */
    private fun ReaderViewModel.applyOpenedBook(book: Book, chapters: List<BookChapter>) {
        _state.value = _state.value.copy(
            openedBook = book,
            toc = chapters,
            loadingToc = false
        )
    }
}
