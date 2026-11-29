package com.ayanami.reader.modules

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.ayanami.reader.feature.store.SearchScreen
import com.ayanami.reader.feature.store.SourceBrowseEngine
import com.ayanami.reader.feature.store.StorePrefs
import com.ayanami.reader.modsdk.FeatureModule
import com.ayanami.reader.modsdk.ModuleRoute
import com.ayanami.reader.modsdk.NavTab

/**
 * 搜索模块。
 *
 * ## 历史
 * M0-S5 阶段这里是一条**桥接路由**：点 tab 就 `startActivity` 进 Legado 的
 * `SearchActivity`。当时的理由是引擎的搜索链路已经能跑。
 *
 * ## 现在（M1-S2）
 * 换成自己的 Compose 页 [SearchScreen]。三个理由：
 * 1. 引擎页把结果**混在一起**，看不出哪本书来自哪个源
 * 2. 引擎页会显示**脏数据**（实测有源把 403 错误页当书名）
 * 3. 引擎页**不能边搜边显示**，51 条源要等 1-2 分钟才有东西
 */
internal class SearchModule : FeatureModule {

    override val id: String = "search"

    override val name: String = "搜索"

    override val navTab: NavTab = NavTab(icon = ModuleIcons.Search, order = 40)

    override val routes: List<ModuleRoute> = listOf(
        ModuleRoute(route = "search/home") { services ->
            SearchHome(services)
        },
    )
}

@Composable
private fun SearchHome(services: com.ayanami.reader.modsdk.HostServices) {
    val context = LocalContext.current
    val prefs = remember { StorePrefs(context) }
    val engine = remember { SourceBrowseEngine() }
    var r18 by remember { mutableStateOf(prefs.r18Enabled) }

    Column(Modifier.fillMaxSize()) {
        SearchScreen(
            engine = engine,
            r18Enabled = r18,
            onOpenBook = { book ->
                services.openStoreBook(
                    name = book.name,
                    author = book.author,
                    bookUrl = book.bookUrl,
                    origin = book.origin,
                    originName = book.originName,
                    coverUrl = book.coverUrl,
                    intro = book.intro,
                    kind = book.kind,
                    tocUrl = book.tocUrl,
                    latestChapterTitle = book.latestChapterTitle,
                )
            },
        )
    }
}
