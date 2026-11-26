package com.ayanami.reader.mod

import com.ayanami.reader.core.model.Book
import com.ayanami.reader.core.model.BookChapter

/**
 * 宿主能力契约 —— 功能模块**只能**通过它反向调用宿主。
 *
 * ### 为什么需要这一层
 *
 * 功能模块之间必须能协作（在书城点一本书 → 加书架 → 打开阅读器），
 * 但**不能互相直接依赖**：`:feature:bookstore` 依赖 `:feature:reader`
 * 会让两者绑死，将来 Pixiv 模块要复用阅读器就得跟着拖进书城。
 *
 * 所以把「跨模块的动作」抽成这个接口，由状态中枢实现，任何模块持有
 * 一个 [HostServices] 就能发起跳转。模块之间零 import，只有契约。
 *
 * ### 谁实现
 *
 * 由 `:core:state` 实现（它同时看得到书架与阅读器状态），
 * 再经注册表交给各模块。模块自己**不许** new 一个实现。
 */
interface HostServices {

    /**
     * 打开阅读器。
     *
     * @param book     书。`bookUrl` 用来存进度、`name` 用来显示。
     * @param chapters 目录。空目录也能打开（阅读器会显示「目录为空」），
     *                 但那就等于让用户盯着一个空页 —— 调用方应尽量先拿到 toc。
     * @param startIndex 从第几章开始。默认 0；「继续阅读」传上次的章号。
     */
    fun openReader(book: Book, chapters: List<BookChapter>, startIndex: Int = 0)

    /**
     * 加入书架。
     *
     * 幂等：已在书架时直接返回 `false`，不重复写盘。
     * @return 本次是否**新增**成功。
     */
    fun addToBookshelf(book: Book): Boolean

    /**
     * 移出书架。
     * @return 本次是否真的移除了一条。
     */
    fun removeFromBookshelf(bookUrl: String): Boolean

    /** 是否已在书架。用于详情页/阅读器菜单渲染「加入书架 / 已收藏」。 */
    fun isInBookshelf(bookUrl: String): Boolean

    /** 当前阅读器的章内定位（字符偏移），用于「继续阅读」。没有记录返回 null。 */
    fun readingProgressOf(bookUrl: String): ReadingProgress?

    /**
     * 通知主题/外观发生变化。
     *
     * MOD 换了配色之后必须喊一声，否则已经渲染过的页面还挂着旧色 ——
     * 用户会看到「设置里改了颜色，退出重进才生效」。
     */
    fun notifyThemeChanged()

    /** 上报一条用户可见的提示（宿主决定是走 snackbar 还是 Toast）。 */
    fun toast(message: String)

    /** 阅读进度快照。字段语义与 `Repository.Progress` 一致。 */
    data class ReadingProgress(
        val chapterIndex: Int,
        val chapterTitle: String,
        /** 章内**字符**偏移，不是像素、不是页码。 */
        val charOffset: Int
    )
}
