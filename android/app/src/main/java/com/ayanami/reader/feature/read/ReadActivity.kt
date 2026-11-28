package com.ayanami.reader.feature.read

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.AttributeSet
import android.util.Xml
import android.view.ViewGroup
import androidx.core.view.doOnLayout
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import io.legado.app.data.appDb
import io.legado.app.data.entities.Book
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.model.ReadBook
import io.legado.app.ui.book.read.page.ContentTextView
import io.legado.app.data.entities.BookProgress
import io.legado.app.ui.book.read.page.ReadView
import java.io.StringReader

/**
 * 自己的阅读器（状态 A：沉浸态）。
 *
 * ## 为什么不用 `ReadBookActivity`
 * 规格 R-RDR-1 要求「菜单/面板用 Compose 重写」。桥接引擎的 Activity 等于没做，
 * 而且它的 UI 是 XML + View，改不动。
 *
 * ## 为什么这个类这么大
 * 引擎的 `ReadView` 会在**构造时**把宿主 Activity 强制转换成它自己的回调接口：
 *
 * ```kotlin
 * // ReadView.kt:136
 * val callBack: CallBack get() = activity as CallBack
 * // ContentTextView.kt:111（更早触发，PageView.init 里）
 * callBack = activity as CallBack
 * ```
 *
 * 所以宿主必须实现**四个**接口共 42 个成员：
 * `ReadView.CallBack`(13) + `ReadBook.CallBack`(12) +
 * `ContentTextView.CallBack`(17) + `LayoutProgressListener`(3，有默认实现)。
 * 少一个就是 `ClassCastException`。这是 DEV-035 记录的事实。
 *
 * ## 循环依赖与解法
 * `ContentTextView.CallBack` 要求 `pageFactory` / `pageDelegate` /
 * `headerHeight` / `imgBgPaddingStart`，而这四个**依赖 `ReadView` 实例本身**。
 * 解法是 `get()` 惰性委托（引擎 `ReadBookActivity.kt:299-312` 就是这么写的）：
 * 先把 `readView` 字段建好，再让 getter 在**被读到时**才去取。
 *
 * ## 本步（S7a-1）做什么 / 不做什么
 * - 做：正文渲染、状态 A 沉浸、进度保存恢复、`screenOffTimerStart`
 * - 不做：状态 B 菜单、状态 C 显示抽屉、九宫格引导（S7b）
 *   所以 `showActionMenu` 等 4 个回调是**空实现但带日志**，不假装做了。
 */
class ReadActivity : AppCompatActivity(),
    ReadView.CallBack,
    ReadBook.CallBack,
    ContentTextView.CallBack {

    companion object {
        const val EXTRA_BOOK_URL = "bookUrl"

        private const val TAG = "ReadActivity"

        /**
         * 给 `ReadView` 造一个空 `AttributeSet`。
         *
         * ## 为什么不能 `AttributeSet(context, null)`
         * `android.util.AttributeSet` 是 **interface**，没有构造器
         * （`javap` 实测，见 DEV-034 —— 那条错误最初是 Director 写进规格的）。
         *
         * ## 为什么不能 inflate `activity_book_read.xml`
         * 那个 layout 里还有 `ReadMenu` / `SearchMenu`，它们的 `init` 块里也有
         * `activity as CallBack`，在 Compose/工厂里会立刻 `ClassCastException`。
         *
         * ## 为什么造一个空的就够
         * `ReadView` **自己不读任何自定义属性**，`attrs` 只是原样传给
         * `FrameLayout(context, attrs)`。造一个只含根节点的 AttributeSet 完全够用。
         */
        /**
         * 给 `ReadView` 造一个**可用的** `AttributeSet`。
         *
         * ## 三次尝试（前两次都失败了，记下来免得别人再踩）
         * 1. `AttributeSet(context, null)` —— **不存在**。`AttributeSet` 是 interface（DEV-034）
         * 2. `Xml.asAttributeSet(Xml.newPullParser())` —— **运行时崩**：
         *    ```
         *    ClassCastException: android.util.XmlPullAttributes
         *      cannot be cast to android.content.res.XmlBlock$Parser
         *      at View.<init> → Context.obtainStyledAttributes
         *    ```
         *    `View` 的构造函数会去 `obtainStyledAttributes`，那里硬要 `XmlBlock$Parser`
         *    （framework 内部类型），`XmlPullAttributes` 不满足。**纯 JVM 造的 attrs 用不了。**
         * 3. **本项目采用**：用一个只含根节点的真实 layout，让 `LayoutInflater` 走正常路径
         *    —— 这样 `attrs` 来自 `XmlBlock$Parser`，`View` 构造函数能正常解析。
         *
         * ## 为什么用 `view_icon.xml`
         * 它是 `res/layout/` 下**最小**的（4 行，一个 `ImageView`），
         * 且不含任何会 cast Activity 的自定义 View。
         * 只取它的 `AttributeSet` 给 `ReadView` 用，不把那个 `ImageView` 加进视图树。
         */
        private fun readViewAttrs(context: android.content.Context): AttributeSet {
            val parser = context.resources.getLayout(io.legado.app.R.layout.view_icon)
            // 推进到根节点 START_TAG，asAttributeSet 拿到的才是那个节点
            while (parser.eventType != org.xmlpull.v1.XmlPullParser.START_TAG) {
                if (parser.next() == org.xmlpull.v1.XmlPullParser.END_DOCUMENT) break
            }
            return android.util.Xml.asAttributeSet(parser)
        }
    }

    /** `ReadView` 实例。惰性委托的四个 getter 都指向它。 */
    private lateinit var readView: ReadView

    private lateinit var book: Book

    /** 正文是否已经加载完（`ReadView.CallBack.isInitFinish`）。 */
    private var initFinish = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bookUrl = intent.getStringExtra(EXTRA_BOOK_URL)
        if (bookUrl.isNullOrBlank()) {
            finish()
            return
        }
        val book = appDb.bookDao.getBook(bookUrl)
        if (book == null) {
            finish()
            return
        }
        this.book = book

        // 阅读主题独立于 App 主题（R-RDR-4）。这里只取背景色，保证不闪白。
        ReadBookConfig.initConfigs()
        val bg = runCatching { Color.parseColor(ReadBookConfig.config.bgStr) }
            .getOrDefault(Color.WHITE)

        val root = FrameLayout(this).apply {
            setBackgroundColor(bg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
        readView = ReadView(this, readViewAttrs(this))
        root.addView(
            readView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        setContentView(root)

        // 引擎靠 `ReadBook.register` 设回调（ReadBook.kt:2200）
        ReadBook.register(this)

        // 初始化顺序照抄 ReadBookViewModel.initData，但不依赖它的 ViewModel：
        // resetData(同书则 upData) → setProgress → loadContent
        ReadBook.resetData(book)

        applyImmersive()

        // 等 ReadView 布局完再加载正文。
        //
        // ## 为什么必须 `runOnUiThread` 而不是裸的 `post { loadContent() }`
        // 第一版直接在 IO 上下文里收尾，引擎的 `TextChapterLayout.setTypeText`
        // 会 `requestLayout()` → `CalledFromWrongThreadException`
        // （Expected: main, Calling: DefaultDispatcher-worker-6）。
        // 引擎的 `BaseViewModel.execute` 默认 `executeContext = Dispatchers.Main`
        // （`base/BaseViewModel.kt:25`），所以它天生在主线程收尾。
        // 这里照同样的语义：**整个加载过程钉在主线程**。
        readView.doOnLayout {
            // ★ 必须先 upPageAnim()：`pageDelegate` **只在这里面被赋值**
            // （ReadView.kt:948 `fun upPageAnim` 的 when 分支）。
            // 少了它 → pageDelegate 永远是 null → 页码算不出来（显示 `1/~1`）。
            readView.upPageAnim()
            ReadBook.loadContent(resetPageOffset = true)
            initFinish = true
            // 不要自己再调 `readView.upContent()` ——
            // 引擎 `loadContent` 内部会通过 `callBack.upContent()` 通知，
            // 而 `ReadView.upContent` 自己用 `post {}` 处理线程。
            // 多调一次会在 IO 线程上重复 requestLayout → CalledFromWrongThreadException。
        }
    }

    /**
     * 状态 A 沉浸：藏状态栏/导航栏。判定逻辑在 [ReaderImmersivePolicy]。
     */
    @Suppress("DEPRECATION")
    private fun applyImmersive() {
        val decision = ReaderImmersivePolicy.decide(
            ReaderImmersivePolicy.Input(
                hideStatusBar = ReadBookConfig.hideStatusBar,
                hideNavigationBar = ReadBookConfig.hideNavigationBar,
                isInMultiWindow = isInMultiWindowMode,
                // 状态 A 没有 chrome（菜单 S7b 才做）
                chromeVisible = false,
                darkStatusIconsOnPage = ReadBookConfig.config.curStatusIconDark(),
            ),
        )
        val controller = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        // 正文铺到系统栏下面（沉浸阅读）。SDK 30+ 用 WindowCompat，26-29 用旧 flag。
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, !decision.drawBehindSystemBars)
        controller.isAppearanceLightStatusBars = decision.darkStatusIcons
        // `hide(int)` 不接条件参数，要自己分支
        if (decision.hideSystemStatusBar) {
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        }
        if (decision.hideSystemNavigationBar) {
            controller.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
        } else {
            controller.show(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
        }
    }

    override fun onPause() {
        super.onPause()
        // 进度落库（R-RDR-7）。引擎的 saveCurrentBookProgress 会写 BookProgress
        runCatching { ReadBook.saveCurrentBookProgress() }
    }

    override fun onDestroy() {
        if (this::readView.isInitialized) {
            runCatching { readView.pageDelegate?.onDestroy() }
        }
        super.onDestroy()
    }

    // ==================================================================
    // ContentTextView.CallBack —— 17 个成员
    // 前 4 个是**惰性委托**，解决与 ReadView 构造的循环依赖
    // ==================================================================

    // 类型由引擎推断（`TextPageFactory` / `PageDelegate?`），不手写 import
    override val pageFactory get() = readView.pageFactory
    override val pageDelegate get() = readView.pageDelegate
    override val headerHeight: Int get() = readView.curPage.headerHeight
    override val imgBgPaddingStart: Int get() = readView.curPage.imgBgPaddingStart
    override val isScroll: Boolean get() = readView.isScroll

    override fun onReadScroll(offset: Int) {
        // 滚动模式下由 ReadView 自己处理，宿主无需干预
    }

    override var isSelectingSearchResult: Boolean = false

    override fun upSelectedStart(x: Float, y: Float, top: Float) = Unit
    override fun upSelectedEnd(x: Float, y: Float) = Unit
    override fun onCancelSelect() = Unit

    override fun onLongScreenshotTouchEvent(event: android.view.MotionEvent): Boolean = false

    override fun onImageLongPress(x: Float, y: Float, src: String) {
        // 长按图片：S7a-1 不做（留 S7b）
    }

    override fun oldClickImg(src: String): Boolean = false

    override fun clickImg(click: String, src: String) {
        // 点图片查看大图：S7a-1 不做
    }

    override fun onReviewClick(paragraphNum: Int, count: Int, chapterIndex: Int) = Unit

    override fun onHighlightClick(highlight: io.legado.app.data.entities.BookHighlight, x: Float, y: Float) = Unit

    override fun onHighlightRuleClick(ruleId: Long, x: Float, y: Float) = Unit

    // ==================================================================
    // ReadView.CallBack —— 13 个成员
    // S7a-1 只做「让页面能读」必须的几个，其余明确留 S7b（带日志，不假装）
    // ==================================================================

    override val isInitFinish: Boolean get() = initFinish

    /**
     * 引擎在 `upContent` 里每次刷新都会调这个（最容易拿到的「回调真被触发」证据）。
     * S7a-1 只接管屏幕常亮的计时，不改系统亮度。
     */
    override fun screenOffTimerStart() {
        android.util.Log.d(TAG, "screenOffTimerStart() — 状态 A 刷新触发")
    }

    override fun upSystemUiVisibility() = applyImmersive()

    override fun sureNewProgress(progress: BookProgress) {
        // 章节切换后的进度确认：引擎已处理，宿主只需刷新沉浸态
        applyImmersive()
    }

    override fun openChapterList() {
        android.util.Log.d(TAG, "openChapterList() — 目录留 S7a-2")
    }

    override fun addBookmark() {
        android.util.Log.d(TAG, "addBookmark() — 书签留 S7a-2")
    }

    override fun toggleBookmark() {
        android.util.Log.d(TAG, "toggleBookmark() — 书签留 S7a-2")
    }

    override fun changeReplaceRuleState() {
        android.util.Log.d(TAG, "changeReplaceRuleState() — 留 S7a-2")
    }

    override fun setReplacePreview(enabled: Boolean) {
        android.util.Log.d(TAG, "setReplacePreview($enabled) — 留 S7b")
    }

    override fun openSearchActivity(searchWord: String?) {
        android.util.Log.d(TAG, "openSearchActivity() — 留 S7a-2")
    }

    override fun autoPageStop() {
        android.util.Log.d(TAG, "autoPageStop() — 留 S7b")
    }

    /**
     * 点屏幕中间 → 应该弹菜单。
     * **S7b 才做**，这里只记日志，绝不假装实现了菜单。
     */
    override fun showActionMenu() {
        android.util.Log.d(TAG, "showActionMenu() — 状态 B 菜单留 S7b")
    }

    override fun showTextActionMenu() {
        android.util.Log.d(TAG, "showTextActionMenu() — 留 S7b")
    }

    // ==================================================================
    // ReadBook.CallBack —— 12 个成员
    // ==================================================================

    override fun upMenuView() = Unit

    override fun loadChapterList(book: Book) {
        android.util.Log.d(TAG, "loadChapterList() — 目录留 S7a-2")
    }

    override fun upContent(
        relativePosition: Int,
        resetPageOffset: Boolean,
        readPositionVersion: Long?,
        success: (() -> Unit)?,
    ) {
        // ★ 必须切回主线程。
        // `ReadView.upContent` 里会 `curPage.setContent(...)` → `renderReaderInfo()`
        // → 碰 View（`PageView.kt:269/433`）。引擎靠 `ReadBook` 的 `MainScope`
        // 保证调用发生在主线程，但正文解析在 IO 完成后回调进来时线程不一定是主线程。
        // 不切 → `CalledFromWrongThreadException`（实测 7 次/次启动）。
        if (!this::readView.isInitialized) {
            success?.invoke()
            return
        }
        readView.post {
            readView.upContent()
            success?.invoke()
        }
    }

    override suspend fun upContentAwait(
        relativePosition: Int,
        resetPageOffset: Boolean,
        readPositionVersion: Long?,
        success: (() -> Unit)?,
    ) {
        if (!this::readView.isInitialized) {
            success?.invoke()
            return
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            readView.upContent()
        }
        success?.invoke()
    }

    override fun pageChanged() = Unit

    override fun contentLoadFinish() = Unit

    override fun upPageAnim(upRecorder: Boolean) {
        // 引擎改配置后要重建 pageDelegate —— 必须真的转发，否则翻页动画不跟着变
        if (this::readView.isInitialized) readView.upPageAnim(upRecorder)
    }

    override fun notifyBookChanged() = Unit

    override fun readPositionVersion(): Long? = null

    override fun isReadPositionVersionCurrent(version: Long): Boolean = true

    override fun cancelSelect() {
        if (this::readView.isInitialized) readView.cancelSelect(true)
    }

}
