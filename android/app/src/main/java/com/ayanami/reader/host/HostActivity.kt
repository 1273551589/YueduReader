package com.ayanami.reader.host

import android.os.Bundle
import com.ayanami.reader.modules.ModuleCatalog
import com.ayanami.reader.modsdk.FeatureModuleRegistry
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig

/**
 * 新的 App 入口：本项目自己的 Compose 宿主。
 *
 * ## 为什么另起一个 Activity 而不改 Legado 的 `MainActivity`
 * 1. `MainActivity` 是 704 行的 View 体系（ViewPager + BottomNavigationView +
 *    硬编码 `R.id.menu_bookshelf to "bookshelf"` 映射），
 *    按 R-ARC-2 它**恰好是反面例子** —— 底栏写死在宿主里。
 * 2. 改它就是改引擎边界内的 UI，会破坏 M0-S3a 的逐字等价（`verify-verbatim.sh` 会红）。
 * 3. 另起一个，才能做到「底栏只从注册表生成」。
 *
 * ## ⚠️ 初始化：本文件最重要的部分
 *
 * Legado 的首启初始化做了两段，**都不在 `WelcomeActivity` 里**：
 *
 * - `App.onCreate()`：`DefaultData.upVersion()`、`applyDayNightInit()`、Rhino、
 *   通知渠道、`BookCover` 初始化等 —— 这些是**进程级**的，只要 App 进程起来就会跑，
 *   换入口不影响。
 * - `MainActivity.onPostCreate()`：**隐私协议弹窗**（`privacyPolicy()`，未同意会
 *   `return@launch` 中断后续）、`upVersion()`、`setLocalPassword()`、
 *   `notifyAppCrash()`、`backupSync()`、书源/书籍自动更新。
 *
 * 也就是说：**如果用户只停在 HostActivity 而从不进 MainActivity，
 * 隐私协议弹窗和书源自动更新就永远不会发生。** 这是换入口最大的坑。
 *
 * 本类的处理：
 * - [ensureLegadoInit] 里显式补跑「隐私协议」这一段（它是最关键的：既是合规要求，
 *   也是后续所有初始化的前置 —— 没同意就 `return@launch` 了）。
 * - 其余（`upVersion` / `setLocalPassword` / `backupSync` / 自动更新）**不在这里重复**，
 *   而是让它们留在 MainActivity：M0-S5 的 shelf 与 settings 两个 tab 都桥接到
 *   `MainActivity`，用户点进去就会触发。M0-S6 把这些页换成自己的 Compose 实现时，
 *   必须把这段迁移过来 —— 已在 `DEVIATIONS.md` DEV-018 登记为**技术债**。
 *
 * 这个取舍是**有意的、写下来的**，不是漏掉。
 */
class HostActivity : ComponentActivity() {

    private lateinit var services: HostServicesImpl

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        services = HostServicesImpl(this)
        ensureModulesRegistered()
        ensureLegadoInit()

        setContent {
            val dark = isSystemInDarkTheme()

            // 系统栏明暗跟随（M0-S4 的教训：不联动会出现白底浅字）
            SideEffect {
                val bg = if (dark) 0xFF141218.toInt() else 0xFFFFFBFE.toInt()
                window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bg))
                val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }

            HostScaffold(services = services)
        }
    }

    /**
     * 把 `ModuleCatalog` 里的模块灌进注册表。
     *
     * ## 为什么放在这里而不是 `ModuleCatalog` 的初始化块
     * 注册表是 `object`，如果让它自己去读 `ModuleCatalog`，就成了「注册表知道有哪些模块」——
     * 那不是可插拔设计，删模块还得改注册表。现在的依赖方向是单向的：
     * ```
     * ModuleCatalog（唯一知道全部模块） --> FeatureModuleRegistry（只记「谁注册了」）
     *                                          ^
     *                                    HostActivity 负责这个动作
     * ```
     * 做两件事：
     * 1. 幂等：Activity 重建（旋转/进程恢复）时不能重复注册（会命中 `require` 抛异常）
     * 2. 每次启动都反映**当前**的 catalog —— 注释掉一个模块重新构建，这里自然少一个
     */
    private fun ensureModulesRegistered() {
        if (FeatureModuleRegistry.all().isNotEmpty()) return
        FeatureModuleRegistry.registerAll(ModuleCatalog.modules())
    }

    /**
     * 补跑 Legado 的隐私协议这一段。
     *
     * 只做这一件，理由见类注释：它是后续初始化的**前置门**。
     * 已经同意过（`LocalConfig.privacyPolicyOk == true`）时直接返回，零开销。
     */
    private fun ensureLegadoInit() {
        if (LocalConfig.privacyPolicyOk) return
        // 复用引擎的资源（privacyPolicy.md + strings），不改引擎一个字。
        // MainActivity.privacyPolicy() 是私有 suspend + 走 BaseActivity 的 alert DSL，
        // 这里用等价的 AlertDialog 实现：同一份文案、同样的两个按钮、同样的语义
        // （同意 -> privacyPolicyOk = true；拒绝 -> finish）。
        val policy = runCatching {
            String(assets.open("privacyPolicy.md").readBytes())
        }.getOrDefault("")
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(io.legado.app.R.string.privacy_policy)
            .setMessage(policy)
            .setCancelable(false)
            .setPositiveButton(io.legado.app.R.string.agree) { _, _ ->
                LocalConfig.privacyPolicyOk = true
            }
            .setNegativeButton(io.legado.app.R.string.refuse) { _, _ ->
                finish()
            }
            .show()
    }

    override fun onResume() {
        super.onResume()
        // 设置可能在别处被改（比如进了 Legado 的设置页），回来时刷新一次
        services.notifyThemeChanged()
    }
}
