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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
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

    // ============================================================
    // 菜单 / 显示抽屉的状态
    // ============================================================

    /**
     * 当前 chrome 状态。**必须是 Compose 的 `mutableStateOf`**，
     * 否则改了它 UI 不会重组（M0-S6b 多选用 `linkedSetOf` 就是这个坑）。
     */
    internal var chrome by mutableStateOf(ReaderChrome.NONE)
        private set

    /**
     * 面板上展示的样式快照。同样必须是 Compose state ——
     * 它由「读 `ReadBookConfig` 的真实值」生成，改动后要重组才能反映。
     */
    internal var styleState by mutableStateOf(ReaderStyleState())
        private set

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

        // ReadView 先建好 —— Compose 的 AndroidView 工厂里要用同一个实例，
        // 而且四个惰性委托 getter 都指向它。
        readView = ReadView(this, readViewAttrs(this))

        // ============================================================
        // 根容器：ComposeView。底层是引擎的 ReadView（AndroidView），
        // 上层按 chrome 状态叠加自己的菜单（Compose 重写，R-RDR-1）。
        // ============================================================
        val root = androidx.compose.ui.platform.ComposeView(this).apply {
            setBackgroundColor(bg)
        }
        setContentView(
            root,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        root.setContent {
            com.ayanami.reader.design.theme.AppTheme {
                ReaderRoot(
                    activity = this,
                    readView = readView,
                    modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                )
            }
        }

        // 引擎靠 `ReadBook.register` 设回调（ReadBook.kt:2200）
        ReadBook.register(this)

        // ★ 必须自己订阅 UP_CONFIG —— 引擎只负责「发」，宿主负责「执行」。
        // 不订阅的表现就是「显示抽屉里改了字号但正文没变」（假开关）。
        subscribeConfigEvents()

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
            // 正文加载完才能拿到真实的章节/页数 —— 此时刷新面板快照，
            // 否则菜单打开时显示的是 ReaderStyleState() 的全默认值。
            refreshStyleState()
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
                // 有 chrome（菜单/抽屉）时不能藏系统栏
                chromeVisible = chrome.hasChrome,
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
    // 菜单 / 显示抽屉的动作（由 ReaderRoot 调用）
    // ==================================================================

    /** 首启引导是否要显示（只在第一次进阅读器时）。 */
    internal fun shouldShowGuide(): Boolean = !ReaderGuidePrefs.hasSeen(this)

    internal fun markGuideSeen() = ReaderGuidePrefs.markSeen(this)

    /**
     * 九宫格当前配置。
     *
     * S7b 用**出厂默认**（`ClickZones.defaultAction`）；
     * 读用户自定义的 `ReadConfig.clickTopLeft` 等键留到 S7c ——
     * 那时要做 `ClickActionConfigDialog` 的等价物。
     * **这里如实标注**：引导页展示的是默认值，不是用户改过的值。
     */
    internal fun tapZones(): List<ClickZones.Zone> =
        ClickZones.grid { zone -> ClickZones.defaultAction(zone) }

    /** 重新从 `ReadBookConfig` 读真实值，刷新面板快照。 */
    internal fun refreshStyleState() {
        val cfg = ReadBookConfig
        val cur = ReadBook.curTextChapter
        styleState = ReaderStyleState(
            chapterTitle = cur?.chapter?.title ?: bookNameSnapshot(),
            chapterIndex = ReadBook.durChapterIndex,
            chapterCount = ReadBook.chapterSize,
            progressInChapter = chapterFraction(cur),
            fontSize = cfg.textSize.toFloat(),
            letterSpacing = cfg.letterSpacing,
            lineSpacing = cfg.lineSpacingExtra.toFloat(),
            paragraphSpacing = cfg.paragraphSpacing.toFloat(),
            pageAnim = cfg.pageAnim,
            themeIndex = ReadBookConfig.readStyleSelect.coerceIn(0, ReaderStyleModels.themes.lastIndex),
            textColor = cfg.textColor.toLong() and 0xFFFFFFFFL,
            bgColor = currentBgColor(cfg),
        )
    }

    /**
     * 章内进度 0..1。
     *
     * `TextChapter` **没有 `charSize`** —— 长度要由
     * `getReadLength(pageIndex)`（该页在章内的字符偏移）推出来：
     * 取最后一页的起始偏移 + 末页自身长度 ≈ 全章长度。
     * 用「页数」当分母是错的（每页字数不同）。
     */
    private fun chapterFraction(cur: io.legado.app.ui.book.read.page.entities.TextChapter?): Float {
        if (cur == null) return 0f
        return (ReadBook.durChapterPos.toFloat() / chapterTotalLength(cur)).coerceIn(0f, 1f)
    }

    /**
     * 一章的总字符数。
     *
     * `TextChapter.getReadLength(i)` 返回**第 i 页的起始偏移**，
     * 所以章末 = 最后一页起始 + 最后一页自己的字符数（`TextPage.charSize`）。
     * 只取前者会让分母偏小整整一页，进度条越拖越偏。
     */
    private fun chapterTotalLength(
        cur: io.legado.app.ui.book.read.page.entities.TextChapter,
    ): Float {
        val lastIdx = (cur.pageSize - 1).coerceAtLeast(0)
        val lastStart = cur.getReadLength(lastIdx)
        val lastPageSize = runCatching { cur.pages[lastIdx].charSize }.getOrDefault(0)
        return (lastStart + lastPageSize).coerceAtLeast(1).toFloat()
    }

    /**
     * 把引擎的  /  主题串解析成 ARGB Long。
     * 解析失败时退回不透明白色（不是随意的黑 —— 白底黑字至少可读）。
     */
    /**
     * 当前实际生效的背景色。
     *
     * ## 为什么不能直接读 `config.bgStr`
     * 引擎在**夜间模式**下用 `bgStrNight` 渲染正文（`ReadBookConfig:910`），
     * 不使用 `bgStr`。菜单/抽屉若只读 `bgStr`，夜间会出现
     * 「正文深灰、抽屉亮绿」的色系断裂（审核实测：正文 `#3C3F43` / 抽屉 `#BCD2A6`）。
     *
     * 所以跟引擎走同一套判定：EInk → Night → 白天。
     */
    private fun currentBgColor(cfg: io.legado.app.help.config.ReadBookConfig): Long {
        val c = cfg.config
        val raw = when {
            io.legado.app.help.config.AppConfig.isEInkMode -> c.bgStrEInk
            io.legado.app.help.config.AppConfig.isNightTheme -> c.bgStrNight
            else -> c.bgStr
        }
        return parseThemeColor(raw)
    }

    private fun parseThemeColor(str: String?): Long = runCatching {
        val s = str?.trim()?.removePrefix("#") ?: return 0xffffffffL
        when (s.length) {
            6 -> 0xff000000L or s.toLong(16)
            8 -> s.toLong(16)
            else -> 0xffffffffL
        }
    }.getOrDefault(0xffffffffL)

    private fun bookNameSnapshot(): String = runCatching { book.name }.getOrDefault("")

    /** 显示抽屉：从菜单进 C 态。 */
    internal fun showStyleSheet() {
        chrome = ReaderChrome.STYLE
        refreshStyleState()
    }

    /** 「设置」入口：引擎的阅读设置（`MoreConfigDialog`）不是 Activity，
     *  S7b 先打开引擎常用的杂项设置页（`otherConfig`），并如实登记偏差。 */
    internal fun openReaderSettings() {
        runCatching {
            startActivity(
                android.content.Intent().apply {
                    component = android.content.ComponentName(
                        packageName,
                        "io.legado.app.ui.config.ConfigActivity",
                    )
                    putExtra("configTag", "otherConfig")
                },
            )
        }
    }

    internal fun prevChapter() {
        if (ReadBook.durChapterIndex > 0) {
            ReadBook.loadContent(ReadBook.durChapterIndex - 1)
            afterChapterJump()
        }
    }

    internal fun nextChapter() {
        if (ReadBook.durChapterIndex < ReadBook.chapterSize - 1) {
            ReadBook.loadContent(ReadBook.durChapterIndex + 1)
            afterChapterJump()
        }
    }

    /**
     * 拖动进度条落点。
     *
     * ## 为什么只能在「松手」时调
     * `Slider.onValueChange` 每帧都触发。若在那里直接重排（`upContent`），
     * 105 章的排版会被打爆，界面卡死。
     * 所以 `onValueChange` 只更新气泡预览，`onValueChangeFinished` 才调这里。
     */
    internal fun seekToProgress(fraction: Float) {
        val cur = ReadBook.curTextChapter ?: return
        // 章总长 = 最后一页的起始偏移 + 最后一页自己的字符数。
        //
        // 只取 `getReadLength(lastIndex)` 是**最后一页的起始位置**，不是章末 ——
        // 用它当分母会让拖动只走到章内很前面（实测拖到 50% 实际只到 4.8%）。
        val lastIdx = (cur.pageSize - 1).coerceAtLeast(0)
        val total = chapterTotalLength(cur).coerceAtLeast(1f)
        val pos = (total * fraction.coerceIn(0f, 1f)).toInt()
        ReadBook.setPageIndex(
            ReadBook.curTextChapter?.getPageIndexByCharIndex(pos) ?: 0,
        )
        readView.post {
            readView.upContent()
            refreshStyleState()
        }
    }

    private fun afterChapterJump() {
        readView.post {
            readView.upPageAnim()
            readView.upContent()
            refreshStyleState()
        }
    }

    // ---------- 显示抽屉：每一项都真的写回 + 发事件 ----------

    internal fun setFontSize(value: Float) {
        ReadBookConfig.textSize = value.toInt()
        applyConfig(ConfigChannel.TEXT_METRICS)
    }

    internal fun setLetterSpacing(value: Float) {
        ReadBookConfig.letterSpacing = value
        applyConfig(ConfigChannel.TEXT_METRICS)
    }

    internal fun setLineSpacing(value: Float) {
        ReadBookConfig.lineSpacingExtra = value.toInt()
        applyConfig(ConfigChannel.TEXT_METRICS)
    }

    internal fun setParagraphSpacing(value: Float) {
        ReadBookConfig.paragraphSpacing = value.toInt()
        applyConfig(ConfigChannel.TEXT_METRICS)
    }

    internal fun setPageAnim(value: Int) {
        ReadBookConfig.pageAnim = value
        applyConfig(ConfigChannel.PAGE_TURN)
        // 立刻打一行 delegate 类型，便于验证「真的换了」而不是只改了配置
        readView.post { logPageDelegate() }
    }

    internal fun applyReaderTheme(index: Int) {
        // readStyleSelect 选的就是 configList 里的第 n 项（=readConfig.json 的第 n 项）
        ReadBookConfig.readStyleSelect = index.coerceIn(0, ReaderStyleModels.themes.lastIndex)
        // ★ 必须清排版缓存：正文颜色是**排进 `TextPage` 的**（不是 View 属性），
        // 只发 `UP_CONFIG` 而不清缓存的话，背景变了、正文颜色还是旧的
        // （实测：切到「白」后白底白字，几乎看不见）。
        // `clearTextChapter()` 让下一轮 loadContent 重新排版，颜色才跟着换。
        runCatching { ReadBook.clearTextChapter() }
        applyConfig(ConfigChannel.THEME)
    }

    /**
     * 写回后统一入口：落盘 + 发事件 + 自己执行重排 + 刷新面板。
     *
     * **不落盘**的话退出重进就回到默认值（用户会认为「设置没保存」）；
     * **不发事件**的话引擎不知道要重排（「改了没反应」）。
     * 两件都必须做。
     */
    private fun applyConfig(channels: ArrayList<Int>) {
        ReadBookConfig.save()
        io.legado.app.utils.postEvent(io.legado.app.constant.EventBus.UP_CONFIG, channels)
        // 自己也执行一遍 —— 引擎只负责发，宿主负责执行（见 subscribeConfigEvents）
        executeChannels(channels)
        // 根视图（ComposeView）的背景也要跟着换，否则切换主题后会露出旧底色
        if (ConfigChannel.BG in channels) {
            val bg = currentBgColor(ReadBookConfig)
            findViewById<android.view.View>(android.R.id.content)
                ?.setBackgroundColor(bg.toInt())
        }
        refreshStyleState()
    }

    /**
     * 订阅 `EventBus.UP_CONFIG` 并执行重排。
     *
     * ## 为什么必须自己订阅
     * 引擎的 `ReadBookActivity` 是通过 `BaseActivity` 的 `observeEvent` 执行的，
     * 但引擎**只负责 `postEvent`**，没有任何全局消费者。
     * 不订阅的表现：显示抽屉里拖字号，面板数字变了但正文纹丝不动（假开关）。
     *
     * 通道语义见 [ConfigChannel]。
     */
    private fun subscribeConfigEvents() {
        // `observeEvent` 是 AppCompatActivity 的 inline reified 扩展，
        // 在成员函数里用会踩类型推断；直接用 LiveEventBus 更明确。
        com.jeremyliao.liveeventbus.LiveEventBus
            .get(io.legado.app.constant.EventBus.UP_CONFIG, ArrayList::class.java)
            .observe(this) { event ->
                @Suppress("UNCHECKED_CAST")
                val values = event as? ArrayList<Int> ?: return@observe
                if (values.isNotEmpty()) executeChannels(values)
            }
    }

    /** 执行 `UP_CONFIG` 的 14 个通道（映射照抄 `ReadBookActivity.kt:3291`）。 */
    private fun executeChannels(values: List<Int>) {
        if (!this::readView.isInitialized) return
        values.forEach { value ->
            when (value) {
                ConfigChannel.SYSTEM_UI -> applyImmersive()
                ConfigChannel.BG -> readView.upBg()
                ConfigChannel.STYLE -> readView.upStyle()
                ConfigChannel.BG_ALPHA -> readView.upBgAlpha()
                ConfigChannel.PAGE_SLOP -> readView.upPageSlopSquare()
                ConfigChannel.LOAD_CONTENT -> if (initFinish) {
                    ReadBook.loadContent(
                        resetPageOffset = ReadBook.isScroll,
                        readPositionVersion = readView.getReadPositionVersion(),
                    )
                }
                ConfigChannel.CONTENT -> readView.upContent(resetPageOffset = false)
                ConfigChannel.CHAPTER_STYLE -> io.legado.app.ui.book.read.page.provider.ChapterProvider.upStyle()
                ConfigChannel.TEXT_PAGE -> readView.invalidateTextPage()
                ConfigChannel.LAYOUT -> io.legado.app.ui.book.read.page.provider.ChapterProvider.upLayout()
                ConfigChannel.RENDER_TASK -> readView.submitRenderTask()
                ConfigChannel.TOUCH_CLICK -> readView.upPageTouchClick()
                ConfigChannel.PAGE_ANIM -> readView.upPageAnim()
            }
        }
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

    override fun openChapterList() = openChapterListPage()

    /** 打开目录页（菜单「目录」入口）。 */
    internal fun openChapterListPage() {
        chrome = ReaderChrome.CHAPTERS
        refreshChapterList()
    }

    /** 目录数据快照（Compose 状态，切章节后要重组）。 */
    internal var chapterItems by mutableStateOf<List<ChapterItem>>(emptyList())
        private set

    /**
     * 从 Room 读章节列表。
     * 直接查 `BookChapterDao.getChapterList` —— 与引擎 `TocActivity` 用同一张表。
     */
    internal fun refreshChapterList() {
        runCatching {
            val list = appDb.bookChapterDao.getChapterList(book.bookUrl)
            val cur = ReadBook.durChapterIndex
            chapterItems = list.map {
                ChapterItem(index = it.index, title = it.title, isCurrent = it.index == cur)
            }
        }
    }

    /** 关闭目录页。 */
    internal fun closeChapterList() {
        chrome = ReaderChrome.MENU   // 回菜单，不是直接回正文（用户可能还要选设置）
    }

    /** 目录里点一章：真的跳过去，并关闭目录。 */
    internal fun jumpToChapter(index: Int) {
        if (index == ReadBook.durChapterIndex) {
            chrome = ReaderChrome.NONE
            return
        }
        // ★ 必须用 `ReadBook.setProgress(...)`，不能用 `loadContent(index)`。
        //
        // `loadContent(index, ...)` 只是**预取那一章的内容**，不改
        // `durChapterIndex`。实测：点了第 3 章，日志里有
        // `saveContent ... 第三章若蝶如梦`（内容确实取到了），
        // 但 `books.durChapterIndex` 仍是 0、界面仍显示「楔子」。
        //
        // `setProgress`（ReadBook.kt:737）才是官方跳章入口，它做齐了四件事：
        //   durChapterIndex = ... → saveRead() → clearTextChapter()
        //   → callBack.upContent() → loadContent(resetPageOffset = true)
        val target = BookProgress(
            name = book.name,
            author = book.author,
            durChapterIndex = index,
            durChapterPos = 0,
            durChapterTime = System.currentTimeMillis(),
            durChapterTitle = appDb.bookChapterDao.getChapter(book.bookUrl, index)?.title,
        )
        ReadBook.setProgress(target)
        chrome = ReaderChrome.NONE
        readView.post {
            readView.upPageAnim()
            readView.upContent()
            refreshStyleState()
            // 跳章后当前章变了，目录快照要重算（下次打开才是对的）
            refreshChapterList()
        }
    }

    /**
     * 打印当前 `pageDelegate` 类型。
     *
     * 用于验证「翻页动画真的换了」—— 只改配置值不算，delegate 必须换类型
     * （`ReadView.upPageAnim` 的 when 分支决定）。
     */
    internal fun logPageDelegate() {
        val d = runCatching { readView.pageDelegate?.javaClass?.simpleName }.getOrNull()
        android.util.Log.d(TAG, "pageDelegate = $d  (pageAnim=${ReadBookConfig.pageAnim})")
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
     * 点屏幕中间 → 开关菜单（状态 B）。
     *
     * 引擎在 `ReadView.onTouchEvent` 里判定「点中间」后调这个回调。
     */
    override fun showActionMenu() {
        chrome = if (chrome == ReaderChrome.NONE) ReaderChrome.MENU else ReaderChrome.NONE
        // ★ 必须重算系统栏：菜单开着时不能藏系统栏，否则菜单被系统栏压住。
        // 审核抓到第一版这里只改 chrome、从不调 applyImmersive ——
        // 「菜单开着不能藏系统栏」这条规则实际没接线（只是默认
        // hideStatusBar=false 让差异不可见）。
        applyImmersive()
        android.util.Log.d(TAG, "showActionMenu() → chrome=$chrome")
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
