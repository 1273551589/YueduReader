package com.ayanami.reader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ayanami.reader.host.ReaderHost
import com.ayanami.reader.host.defaultFeatureModules
import com.ayanami.reader.mod.FeatureRegistry
import com.ayanami.reader.mod.ModLoader
import com.ayanami.reader.ui.ReaderHostServices
import com.ayanami.reader.ui.ReaderViewModel
import com.ayanami.reader.ui.theme.ReaderTheme

/**
 * 唯一的 Activity —— 整个 App 只有这一屏宿主。
 *
 * 业务页面全部由注册进来的 `FeatureModule` 提供，
 * 这里只负责：建 ViewModel、建注册表、套主题、交给 [ReaderHost]。
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { Root() }
    }
}

@Composable
private fun Root() {
    val vm: ReaderViewModel = viewModel()

    // 注册表在重组间必须保持同一个实例，否则每次重组都会重新注册一遍
    val registry = remember(vm) {
        FeatureRegistry().apply {
            registerAll(defaultFeatureModules(vm, vm.state))
        }
    }

    // 宿主能力实现只建一次：它持有 VM 引用与导航事件总线
    val host = remember(vm) { ReaderHostServices(vm) }

    val state by vm.state.collectAsState()
    val modTheme: ModLoader.ThemeTokens? = vm.activeModTheme

    // 冷启动后延迟触发一次后台巡检：
    // - 距上次检查未过 TTL 时 `shouldRun` 自己会拒绝，不会白跑
    // - 延迟 3 秒是为了不跟首屏渲染抢资源
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(3000)
        vm.inspector.start()
    }

    ReaderTheme(modTheme = modTheme) {
        ReaderHost(vm = vm, registry = registry, host = host)
    }
}
