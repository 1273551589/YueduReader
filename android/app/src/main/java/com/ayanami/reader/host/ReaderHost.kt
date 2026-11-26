package com.ayanami.reader.host

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.ayanami.reader.mod.FeatureModule
import com.ayanami.reader.mod.FeatureRegistry
import com.ayanami.reader.mod.HostServices
import com.ayanami.reader.mod.NavEventBus
import com.ayanami.reader.mod.NavTabSpec
import com.ayanami.reader.mod.Navigator
import com.ayanami.reader.ui.ReaderUiState
import com.ayanami.reader.ui.ReaderViewModel
import com.ayanami.reader.ui.theme.LocalReaderTokens
import com.ayanami.reader.ui.theme.PillSelectedBg

/**
 * 极简宿主壳。
 *
 * ### 这里做什么
 *
 * 1. 遍历 [FeatureRegistry] 里注册的模块，为每个模块画一个底栏 Tab。
 * 2. 把宿主能力（[HostServices]）与导航能力（[Navigator]）交给模块。
 * 3. 注册二级页路由（详情 / 阅读器 / 书源 …）。
 *
 * ### 这里**不做**什么
 *
 * 不 import 任何业务屏幕，不硬编码 Tab 列表，不判断「这是书架还是书城」。
 * 加一个新 Tab 只需在 [defaultFeatureModules] 里多 new 一个模块 ——
 * 本文件一行不用改。这是「MC 式注册表」的验收点。
 */
@Composable
fun ReaderHost(
    vm: ReaderViewModel,
    registry: FeatureRegistry,
    host: HostServices
) {
    val nav = rememberNavController()
    val state by vm.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val tokens = LocalReaderTokens.current

    // VM 的 message 通道 → snackbar
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.consumeMessage()
        }
    }

    // 模块发起的导航请求 → 真实导航。订阅一次，离开时退订。
    DisposableEffect(nav) {
        val unsubscribe = NavEventBus.subscribe { event ->
            when (event) {
                NavEventBus.Event.OpenReader -> nav.navigate(Routes.READER) {
                    launchSingleTop = true
                }
                NavEventBus.Event.OpenBookshelf -> nav.popBackStack(Routes.HOME, false)
                NavEventBus.Event.OpenSources -> nav.navigate(Routes.SOURCES) {
                    launchSingleTop = true
                }
            }
        }
        onDispose { unsubscribe() }
    }

    Box(modifier = Modifier.fillMaxSize().background(tokens.background)) {
        NavHost(navController = nav, startDestination = Routes.HOME) {
            composable(Routes.HOME) {
                HomeWithTabs(vm, state, registry, host, nav)
            }
            composable(Routes.BOOK_DETAIL) {
                SecondaryScreen(Routes.BOOK_DETAIL, vm, state, nav)
            }
            composable(Routes.READER) {
                SecondaryScreen(Routes.READER, vm, state, nav)
            }
            composable(Routes.SOURCES) {
                SecondaryScreen(Routes.SOURCES, vm, state, nav)
            }
        }
        SnackbarHost(
            hostState = snackbar,
            modifier = Modifier.fillMaxSize().padding(16.dp)
        )
    }
}

/**
 * 带底栏的容器。
 *
 * Tab 列表**完全来自注册表** —— `registry.navTabs()` 已经按 order 排好，
 * 默认选中项由 `defaultTabId()` 决定（多个模块声明 defaultSelected 也不会漂）。
 */
@Composable
private fun HomeWithTabs(
    vm: ReaderViewModel,
    state: ReaderUiState,
    registry: FeatureRegistry,
    host: HostServices,
    nav: NavHostController
) {
    val t = LocalReaderTokens.current
    val tabs = remember(registry) { registry.navTabs() }
    val defaultTab = remember(registry) { registry.defaultTabId() }

    // `rememberSaveable` 保证「进详情页再返回」还停在这个 Tab
    var current by rememberSaveable { mutableStateOf(defaultTab) }

    // 每个 Tab 的滚动位置/局部状态要独立保存，否则切换 Tab 时列表跳回顶部
    val saveableStateHolder = rememberSaveableStateHolder()

    val navigator = remember(nav) { NavControllerNavigator(nav) }

    Scaffold(
        containerColor = t.background,
        bottomBar = {
            if (tabs.isNotEmpty()) {
                NavigationBar(containerColor = t.surface, tonalElevation = 0.dp) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = current == tab.id,
                            onClick = { current = tab.id },
                            icon = { Icon(iconFor(tab.icon), contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = t.primary,
                                selectedTextColor = t.primary,
                                indicatorColor = PillSelectedBg,
                                unselectedIconColor = t.textSecondary,
                                unselectedTextColor = t.textSecondary
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            val activeId = current ?: defaultTab
            val module = activeId?.let { registry.moduleOfTab(it) }
            if (module == null) {
                // 注册表为空 = 装配错误。不白屏，给一句能查的话。
                Text(
                    text = "没有已注册的功能模块。\n检查 defaultFeatureModules() 是否被调用。",
                    color = t.textSecondary,
                    modifier = Modifier.padding(24.dp)
                )
            } else {
                saveableStateHolder.SaveableStateProvider(module.id) {
                    module.content(host, navigator)
                }
            }
        }
    }
}

/** 二级页（非 Tab）。放在这里而不是各模块，避免模块持有导航控制器。 */
@Composable
private fun SecondaryScreen(
    route: String,
    vm: ReaderViewModel,
    state: ReaderUiState,
    nav: NavHostController
) {
    val navigator = remember(nav) { NavControllerNavigator(nav) }
    SecondaryScreens(
        route = route,
        vm = vm,
        state = state,
        nav = navigator,
        onBack = { nav.popBackStack() }
    )
}

/** [Navigator] 的 NavController 实现。 */
private class NavControllerNavigator(private val nav: NavHostController) : Navigator {

    override fun push(route: String) {
        // launchSingleTop：连点两次不会叠出两层同一个页面
        nav.navigate(route) { launchSingleTop = true }
    }

    override fun back() {
        nav.popBackStack()
    }

    override fun switchTab(tabId: String) {
        // Tab 是 home 内部的局部状态，切 Tab 等于「回 home」
        nav.popBackStack(Routes.HOME, false)
    }
}

/**
 * 图标名 → ImageVector。
 *
 * 内核里用字符串而不是 ImageVector，是为了让 `:core:mod-sdk` 不绑定
 * Compose 版本。认不出的名字退回默认图标，不会崩。
 */
private fun iconFor(name: String): ImageVector = when (name) {
    "home" -> Icons.Filled.Home
    "search" -> Icons.Filled.Search
    "store" -> Icons.Filled.Star
    "image" -> Icons.Filled.Build
    "settings" -> Icons.Filled.Settings
    else -> Icons.Filled.Home
}

/** 供注册表遍历用的空模块判断（避免空 Tab 页）。 */
private fun FeatureModule.hasTab(): Boolean = navTab != null

/** 一个辅助：解析 Tab 对应的模块 id（测试与调试用）。 */
internal fun tabModuleIds(registry: FeatureRegistry): List<String> =
    registry.navTabs().mapNotNull { it.id }

private fun NavTabSpec.describe(): String = "$label($id)"
