package com.ayanami.reader.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.ayanami.reader.ui.PixivSearchMode
import com.ayanami.reader.ui.ReaderUiState
import com.ayanami.reader.ui.ReaderViewModel
import com.ayanami.reader.ui.loadPixivChapter
import com.ayanami.reader.ui.openHitFromBookstore
import com.ayanami.reader.ui.openRecent
import com.ayanami.reader.ui.openShelfItem
import com.ayanami.reader.feature.bookstore.BookstoreScreen
import com.ayanami.reader.feature.pixiv.PixivScreen
import com.ayanami.reader.feature.reader.ReadScreen
import com.ayanami.reader.feature.shelf.BookDetailScreen
import com.ayanami.reader.feature.shelf.SearchScreen
import com.ayanami.reader.feature.shelf.SettingsScreen
import com.ayanami.reader.feature.shelf.ShelvesScreen
import com.ayanami.reader.feature.shelf.SourcesScreen
import com.ayanami.reader.mod.FeatureModule
import com.ayanami.reader.mod.HostServices
import com.ayanami.reader.mod.NavTabSpec
import com.ayanami.reader.mod.Navigator
import com.ayanami.reader.feature.pixiv.PixivArtistScreen
import com.ayanami.reader.feature.pixiv.PixivViewerScreen
import com.ayanami.reader.feature.shelf.ModsScreen
import com.ayanami.reader.ui.savePixivImage

/**
 * 宿主统一定义的路由名。
 *
 * 集中在这里的理由：跨模块跳转必须有个共同的坐标系。分散在各模块里
 * 会出现「A 写 `"reader"`、B 写 `"read"`」的撞名，且改一个名字
 * 编译器完全不报错 —— 运行时才发现白屏。
 */
object Routes {
    const val HOME = "home"
    const val BOOK_DETAIL = "book"
    const val READER = "read"
    const val SEARCH = "search"
    const val SOURCES = "sources"
    const val SETTINGS = "settings"
    const val MODS = "mods"
    const val HISTORY = "history"
    const val PIXIV_ARTIST = "pixivArtist"
    const val PIXIV_VIEWER = "pixivViewer"
}

/**
 * 书架模块 —— 底栏第一个 Tab。
 *
 * 有独立 Tab，首页是 [ShelvesScreen]。搜索/书源/设置/详情都是从它推出去的二级页，
 * 由宿主的 NavHost 注册（不放这里，避免模块持有导航控制器）。
 */
class ShelfFeatureModule(
    private val vm: ReaderViewModel,
    /**
     * 直接拿 `StateFlow` 而不是 `() -> ReaderUiState`。
     *
     * 传 lambda 的写法在 Compose 里是**不响应**的：`state()` 是个普通函数调用，
     * 不进快照系统，`_state` 变了也不会触发重组 —— 实测表现就是
     * 「搜索确实拿到了结果，界面一直是空的」。
     * 必须 `collectAsState()` 才会订阅。
     */
    private val stateFlow: kotlinx.coroutines.flow.StateFlow<ReaderUiState>
) : FeatureModule {

    override val id = "shelf"
    override val name = "书架"

    override val navTab = NavTabSpec(
        id = "shelf",
        label = "书架",
        icon = "home",
        order = 10,
        defaultSelected = true
    )

    @Composable
    override fun content(host: HostServices, nav: Navigator) {
        // ⚠️ 必须在这里 collect —— 只有进快照系统才会随状态变化重组
        val state by stateFlow.collectAsState()
        ShelvesScreen(
            vm = vm,
            state = state,
            // 「搜索」直接切到底栏的搜索 Tab —— 搜索是个常驻功能，
            // 不该作为二级页叠在书架上面（返回键语义会变乱）。
            onSearch = { nav.switchTab("search") },
            onSources = { nav.push(Routes.SOURCES) },
            onMods = { nav.push(Routes.MODS) },
            onSettings = { nav.push(Routes.SETTINGS) },
            onOpenRecent = { item ->
                vm.openRecent(item)
                nav.push(Routes.BOOK_DETAIL)
            },
            // 收藏项点开也要能进详情 —— 之前这里没接回调，
            // 书架上的书点了没反应（截图实测发现）。
            // 用 bookUrl 重新抓详情，与「最近阅读」走同一条链路。
            onOpenShelfItem = { item ->
                vm.openShelfItem(item.bookUrl)
                nav.push(Routes.BOOK_DETAIL)
            }
        )
    }
}

/** 搜索模块 —— 独立 Tab。 */
class SearchFeatureModule(
    private val vm: ReaderViewModel,
    private val stateFlow: kotlinx.coroutines.flow.StateFlow<ReaderUiState>
) : FeatureModule {

    override val id = "search"
    override val name = "搜索"

    override val navTab = NavTabSpec(
        id = "search",
        label = "搜索",
        icon = "search",
        order = 20
    )

    @Composable
    override fun content(host: HostServices, nav: Navigator) {
        val state by stateFlow.collectAsState()
        SearchScreen(
            vm = vm,
            state = state,
            onBack = null,
            onOpen = { hit ->
                vm.openHit(hit)
                nav.push(Routes.BOOK_DETAIL)
            },
            onOpenViewer = { nav.push(Routes.PIXIV_VIEWER) },
            onOpenNovel = { nav.push(Routes.READER) },
            onOpenArtist = { nav.push(Routes.PIXIV_ARTIST) }
        )
    }
}

/**
 * 书城模块 —— 本阶段保留入口。
 *
 * 任务明确要求「不要在本阶段重写书城」，所以这里只把已有的页面接上，
 * 后续由独立模块替换实现，宿主不用改。
 */
class BookstoreFeatureModule(
    private val vm: ReaderViewModel,
    private val stateFlow: kotlinx.coroutines.flow.StateFlow<ReaderUiState>
) : FeatureModule {

    override val id = "bookstore"
    override val name = "书城"

    override val navTab = NavTabSpec(
        id = "bookstore",
        label = "书城",
        icon = "store",
        order = 30
    )

    @Composable
    override fun content(host: HostServices, nav: Navigator) {
        val state by stateFlow.collectAsState()
        BookstoreScreen(
            vm = vm,
            state = state,
            onOpen = { storeBook ->
                vm.openHitFromBookstore(storeBook)
                nav.push(Routes.BOOK_DETAIL)
            }
        )
    }
}

/** Pixiv 模块 —— 保留入口，后续独立模块接入。 */
class PixivFeatureModule(
    private val vm: ReaderViewModel,
    private val stateFlow: kotlinx.coroutines.flow.StateFlow<ReaderUiState>
) : FeatureModule {

    override val id = "pixiv"
    override val name = "Pixiv"

    override val navTab = NavTabSpec(
        id = "pixiv",
        label = "Pixiv",
        icon = "image",
        order = 40
    )

    @Composable
    override fun content(host: HostServices, nav: Navigator) {
        val state by stateFlow.collectAsState()
        PixivScreen(
            vm = vm,
            state = state,
            onOpenNovel = { nav.push(Routes.READER) },
            onOpenViewer = { nav.push(Routes.PIXIV_VIEWER) },
            onOpenSettings = { nav.push(Routes.SETTINGS) },
            onSearchTag = { tag ->
                vm.openPixivSearch(tag, PixivSearchMode.ILLUST)
                nav.switchTab("search")
            },
            onOpenArtist = { nav.push(Routes.PIXIV_ARTIST) }
        )
    }
}

/** 设置模块 —— 无独立 Tab，从书架页右上角进入。 */
class SettingsFeatureModule(
    private val vm: ReaderViewModel,
    private val stateFlow: kotlinx.coroutines.flow.StateFlow<ReaderUiState>
) : FeatureModule {

    override val id = "settings"
    override val name = "设置"

    /** 不占底栏 —— 设置是低频页面，占一格 Tab 太浪费。 */
    override val navTab: NavTabSpec? = null

    @Composable
    override fun content(host: HostServices, nav: Navigator) {
        val state by stateFlow.collectAsState()
        SettingsScreen(
            vm = vm,
            state = state,
            onSources = { nav.push(Routes.SOURCES) },
            onMods = { nav.push(Routes.MODS) }
        )
    }
}

/**
 * 组装全部模块。
 *
 * 这是宿主唯一需要知道「有哪些功能」的地方 —— 加一个新 Tab 只是在这里
 * 多 new 一个 [FeatureModule]，底栏、导航都自动跟上。
 */
fun defaultFeatureModules(
    vm: ReaderViewModel,
    stateFlow: kotlinx.coroutines.flow.StateFlow<ReaderUiState>
): List<FeatureModule> = listOf(
    ShelfFeatureModule(vm, stateFlow),
    SearchFeatureModule(vm, stateFlow),
    BookstoreFeatureModule(vm, stateFlow),
    PixivFeatureModule(vm, stateFlow),
    SettingsFeatureModule(vm, stateFlow)
)

/** 二级页（不是 Tab 的那些）。宿主注册路由时用。 */
@Composable
internal fun SecondaryScreens(
    route: String,
    vm: ReaderViewModel,
    state: ReaderUiState,
    nav: Navigator,
    onBack: () -> Unit
) {
    when (route) {
        Routes.BOOK_DETAIL -> BookDetailScreen(
            vm = vm,
            state = state,
            onBack = onBack,
            onRead = { chapter, index ->
                vm.loadChapter(chapter, index)
                nav.push(Routes.READER)
            }
        )
        Routes.READER -> ReadScreen(
            vm = vm,
            state = state,
            onBack = onBack,
            onPixivChapter = { index -> vm.loadPixivChapter(index) }
        )
        Routes.SOURCES -> SourcesScreen(vm = vm, state = state, onBack = onBack)
        Routes.SETTINGS -> SettingsScreen(
            vm = vm,
            state = state,
            onSources = { nav.push(Routes.SOURCES) },
            onMods = { nav.push(Routes.MODS) },
            onBack = onBack
        )
        Routes.MODS -> ModsScreen(vm = vm, state = state, onBack = onBack)
        Routes.SEARCH -> SearchScreen(
            vm = vm,
            state = state,
            onBack = onBack,
            onOpen = { hit ->
                vm.openHit(hit)
                nav.push(Routes.BOOK_DETAIL)
            },
            onOpenViewer = { nav.push(Routes.PIXIV_VIEWER) },
            onOpenNovel = { nav.push(Routes.READER) },
            onOpenArtist = { nav.push(Routes.PIXIV_ARTIST) }
        )
        Routes.PIXIV_VIEWER -> PixivViewerScreen(
            vm = vm,
            onBack = onBack,
            onSave = { url -> vm.savePixivImage(url) }
        )
        Routes.PIXIV_ARTIST -> PixivArtistScreen(
            vm = vm,
            onBack = onBack,
            onOpenViewer = { nav.push(Routes.PIXIV_VIEWER) }
        )
        else -> Unit
    }
}
