package com.ayanami.reader.modsdk

/**
 * 宿主暴露给模块的稳定能力（R-ARC-3）。
 *
 * 模块**只能**通过这几个方法影响宿主与引擎，拿不到 Activity、Context、Room DAO。
 * 好处：模块换实现（甚至将来换成外部 APK 里的 MOD）时，宿主契约不变。
 *
 * 实现类 `com.ayanami.reader.host.HostServicesImpl` 在 `:app` 里 —— 契约层不依赖引擎。
 */
interface HostServices {

    /**
     * 打开 Legado 引擎里的一个 Activity（M0-S5 的桥接手段）。
     *
     * 实现必须真的 `startActivity`；类不存在、未在 manifest 注册、被禁用等
     * 任何失败都返回 `false`，**不抛异常**（模块画面不能因为一次跳转失败就崩）。
     *
     * @param className 全限定类名，如 `io.legado.app.ui.main.MainActivity`
     * @param args 作为 Intent extras 传入（如 `ConfigActivity` 的 `configTag`）
     */
    fun openLegadoActivity(className: String, args: android.os.Bundle? = null): Boolean

    /**
     * 打开阅读器。
     *
     * @param chapterIndex 指定章节；`null` 表示从上次进度继续
     */
    fun openReader(bookUrl: String, chapterIndex: Int? = null)

    /** 加入书架。返回是否真的改变了状态（已在本架返回 false）。 */
    fun addToBookshelf(bookUrl: String): Boolean

    /** 移出书架（保留书籍记录，只打 `notShelf` 标记，与引擎语义一致）。 */
    fun removeFromBookshelf(bookUrl: String): Boolean

    /** 是否在书架里。 */
    fun isInBookshelf(bookUrl: String): Boolean

    /**
     * 打开一本「书城/发现页」里看到的书（进详情页）。
     *
     * ## 为什么需要单独一个方法
     * [openLegadoActivity] 只能跳页面，而引擎的 `BookInfoActivity`
     * 要求书**已经在数据库里**（它按 `name + author` 查）。
     * 书城里点一本书时书还没入库，所以必须「先建记录，再跳」。
     *
     * 参数用基本类型而不是引擎的 `SearchBook`：契约层（modsdk）不依赖引擎。
     *
     * @return 是否成功打开；任何失败返回 `false`，不抛异常
     */
    fun openStoreBook(
        name: String,
        author: String,
        bookUrl: String,
        origin: String,
        originName: String,
        coverUrl: String? = null,
        intro: String? = null,
        kind: String? = null,
        tocUrl: String = "",
        latestChapterTitle: String? = null,
    ): Boolean

    /** 当前宿主设置快照（暗色 / 强调色 / 阅读字号）。 */
    val currentSettings: HostSettings

    /**
     * 通知宿主「主题/设置变了，重画吧」。
     *
     * 实现会让 [currentSettings] 的读取产生新的 Compose 快照版本，触发重组。
     */
    fun notifyThemeChanged()
}

/**
 * 宿主设置的只读快照。
 *
 * 之所以是「快照」而不是直接暴露引擎的 AppConfig/ReadBookConfig：
 * 模块不该知道 Legado 的偏好键，也不该顺手改它们。
 */
data class HostSettings(
    /** 是否暗色（跟随 Legado 的主题配置，不是系统 uiMode） */
    val darkMode: Boolean,
    /** 强调色种子；`null` = 用设计系统的静态基线 */
    val accentSeed: androidx.compose.ui.graphics.Color?,
    /** 阅读正文字号倍率，1.0 = 引擎默认 */
    val readerFontScale: Float,
)
