package com.ayanami.reader.host

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.components.FloatingNavBar
import com.ayanami.reader.design.components.LocalNavBarAutoHide
import com.ayanami.reader.design.components.NavForm
import com.ayanami.reader.design.components.NavItem
import com.ayanami.reader.design.components.NavRail
import com.ayanami.reader.design.components.currentNavForm
import com.ayanami.reader.design.components.rememberNavBarAutoHideState
import com.ayanami.reader.design.theme.AppTheme
import com.ayanami.reader.modsdk.FeatureModuleRegistry
import com.ayanami.reader.modsdk.HostContentController
import com.ayanami.reader.modsdk.HostServices
import com.ayanami.reader.modsdk.LocalHostContentController
import com.ayanami.reader.modsdk.TabEntry

/**
 * 宿主的骨架：内容区 + 导航（底栏或侧栏），**两样都只从注册表派生**。
 *
 * ## R-ARC-2 的落地点
 * 本文件里不出现任何具体模块的名字、id、或页面类型：
 * - 底栏有哪几格 → [FeatureModuleRegistry.tabs]
 * - 每格显示什么 → [TabEntry] 自带（name / icon）
 * - 点这一格渲染什么 → [TabEntry.landingRoute] → [FeatureModuleRegistry.routeFor]
 * - 路由内容拿到什么 → 注册表里模块自己写的 `@Composable (HostServices) -> Unit`
 *
 * 因此**删掉一个模块，本文件一个字都不用改**，底栏自然少一格。
 * `RouteRegistrationTest.hostHasNoHardcodedModuleIds` 会读本文件的源码文本守住这一条。
 *
 * ## 为什么这个文件写得「笨」
 * 第一版用了 `produceState` + 匿名 `object : HostContentController`，
 * 触发了 Kotlin 2.4 的 IR codegen 崩溃（`ERROR_EXPR 'Default Stub' type=Modifier`，
 * 定位不到具体行）。改成「不捕获 Compose 状态、只用构造参数传值」的写法后正常。
 * 这个取舍记在 `M0-S5-evidence.md` 的「踩坑」一节。
 */
@Composable
fun HostScaffold(
    services: HostServices,
    modifier: Modifier = Modifier,
) {
    // 每次重组都从注册表派生：tab 数量必须跟着注册数量走，不能缓存（C1/C7）。
    val tabs: List<TabEntry> = FeatureModuleRegistry.tabs()

    if (tabs.isEmpty()) {
        NoModulesPlaceholder(modifier)
        return
    }

    // 首次进入停在第一个 tab；用 saveable 让旋转/进程重建后回到原处。
    var selectedRoute by rememberSaveable { mutableStateOf(tabs.first().landingRoute) }
    // 「再点当前 tab 回顶」的信号值。内容区通过 LocalHostContentController 订阅。
    var scrollToTopSignal by rememberSaveable { mutableIntStateOf(0) }

    val navItems = tabs.map { tab ->
        NavItem(
            label = tab.name,
            icon = tab.icon,
            contentDescription = tab.name,
        )
    }
    val selectedIndex = tabs.indexOfFirst { it.landingRoute == selectedRoute }
        .coerceAtLeast(0)

    val form = currentNavForm()

    // DEV-019：底栏自动隐藏的状态机。**放在这里**（宿主层）而不是各页各建一个 ——
    // 「底栏收不收」是全 App 统一的观感，不能让每个模块自己定义阈值。
    // 160dp 来自 Part 3 §3.3（scrolling down past 160）。
    val navAutoHide = rememberNavBarAutoHideState(NavBarHideThreshold)
    // 切 tab 必须把底栏放回来：新页面一进来就看不到底栏是很糟的第一印象。
    LaunchedEffect(selectedRoute) { navAutoHide.expand() }

    // ★ 主色 seed 必须传进来：`HostServicesImpl.currentSettings()` 早就在读
    // `ThemeStore.accentColor` 并算出 `accentSeed`，但这里一直是 `AppTheme {}`（无参）
    // —— 于是用户选的主色从来没生效过（M0-S5 遗留缺口，M0-S9 审核发现）。
    // 接上之后 MOD 的 `layout` 槽才有落地位置。
    val settings = services.currentSettings
    AppTheme(seed = settings.accentSeed) {
        // 底栏形态：内容留出底部空间（胶囊是悬浮的）。
        // Rail 形态：内容留出**左侧**空间 —— 否则 80dp 宽的 rail 会把标题和按钮整个盖住
        // （M0-S5 审核实测发现的真缺陷：宽屏下「重新打开」按钮点不到）。
        val contentBottomPadding = if (form == NavForm.Bottom) 96.dp else 0.dp
        val contentStartPadding = if (form == NavForm.Rail) NavRailWidth else 0.dp

        Box(modifier = modifier.fillMaxSize()) {
            // ---------- 内容区 ----------
            // controller 用「每次重组新建一个只含 Int 的实例」，
            // 不捕获 Compose 的委托属性 —— 那种写法会崩 codegen。
            val controller: HostContentController = remember(scrollToTopSignal) {
                PlainContentController(scrollToTopSignal)
            }

            CompositionLocalProvider(
                LocalHostContentController provides controller,
                // DEV-019：内容区「往下滚 → 底栏收起」的上报通道。
                // 只有 Bottom 形态需要（Rail 在左侧，不挡内容，也没有「收起」的说法）。
                LocalNavBarAutoHide provides navAutoHide,
            ) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .safeDrawingPadding()
                        .padding(start = contentStartPadding, bottom = contentBottomPadding),
                ) {
                    val route = FeatureModuleRegistry.routeFor(selectedRoute)
                    if (route == null) {
                        MissingRoutePlaceholder(selectedRoute)
                    } else {
                        route.content(services)
                    }
                }
            }

            // ---------- 导航 ----------
            when (form) {
                NavForm.Bottom -> FloatingNavBar(
                    items = navItems,
                    selectedIndex = selectedIndex,
                    // DEV-019：内容往下滚超过阈值 → false → 底栏 200ms 滑出
                    visible = navAutoHide.visible,
                    onSelect = { index ->
                        val target = tabs.getOrNull(index) ?: return@FloatingNavBar
                        selectedRoute = target.landingRoute
                    },
                    onTabReselected = { scrollToTopSignal += 1 },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )

                NavForm.Rail -> NavRail(
                    items = navItems,
                    selectedIndex = selectedIndex,
                    onSelect = { index ->
                        val target = tabs.getOrNull(index) ?: return@NavRail
                        selectedRoute = target.landingRoute
                    },
                    onTabReselected = { scrollToTopSignal += 1 },
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }
        }
    }
}

/**
 * [HostContentController] 的朴素实现。
 *
 * 只持有一个 `Int` 构造参数，**不引用任何 Compose 状态**。
 * 见 [HostScaffold] 类注释里关于 codegen 崩溃的说明。
 */
private class PlainContentController(
    override val scrollToTopSignal: Int,
) : HostContentController

/**
 * 注册表空的时候画什么。
 *
 * 这个分支存在的意义：C7「删掉所有模块」时宿主不该白屏或崩，
 * 而应该明确告诉用户「一个模块都没装」。
 */
@Composable
private fun NoModulesPlaceholder(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "没有可用的功能模块",
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
        )
        Text(
            text = "检查 ModuleCatalog 是否为空。宿主完全由注册表驱动，注册几个就有几个 tab。",
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * 注册表里有这个 tab，但 `routeFor` 找不到对应路由。
 *
 * 正常情况下不会发生（`RouteRegistrationTest` 守着），
 * 但**不能因此崩** —— 一个模块写错路由不该让整个 App 打不开。
 */
@Composable
private fun MissingRoutePlaceholder(routeKey: String) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "路由未注册",
            style = MaterialTheme.typography.titleMedium,
            color = scheme.error,
        )
        Text(
            text = routeKey,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

/**
 * 宽屏 rail 的宽度。
 *
 * 必须与 `NavRail` 内部的 `widthIn(min = 80.dp, max = 80.dp)` 保持一致 ——
 * 内容区靠它算左侧留白。将来若把 rail 宽度做成可配置，这里是唯一需要改的地方。
 */
private val NavRailWidth = 80.dp

/**
 * 底栏自动隐藏的滚动阈值。
 *
 * Part 3 §3.3：「Scrolling down past **160** slides the bar out」。
 * 单位 dp（不是 px）—— 在密度不同的设备上「160 个物理像素」的含义会完全不同。
 */
private val NavBarHideThreshold = 160.dp
