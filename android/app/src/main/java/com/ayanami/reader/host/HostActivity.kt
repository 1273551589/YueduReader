package com.ayanami.reader.host

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.ayanami.reader.modules.ModuleCatalog
import com.ayanami.reader.modsdk.FeatureModuleRegistry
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
 * 本类的处理（M0-S6a 起完整了）：
 * - [ensureLegadoInit] 补跑「隐私协议」这一段（它是最关键的：既是合规要求，
 *   也是后续所有初始化的前置 —— 没同意就 `return@launch` 了）。
 * - [HostInitializer] 补跑其余四项：`upVersion`（记账 + 对话框）、
 *   `setLocalPassword`、`notifyAppCrash`、`backupSync`。
 *   每个方法「搬 / 不搬」的判断依据写在 `HostInitializer` 的类注释处置表里。
 *
 * ## 为什么从 `ComponentActivity` 改成 `AppCompatActivity`（M0-S6a）
 * `HostInitializer` 要用 `supportFragmentManager`（`TextDialog` / `CrashLogsDialog`
 * 都是 `DialogFragment`）与引擎的 `showDialogFragment` 扩展（接收者是 `AppCompatActivity`）。
 * 而 manifest 里本 Activity 的主题本来就是 `@style/AppTheme.Light`
 * → `Theme.AppCompat.DayNight.NoActionBar`，`AppCompatActivity` 才是与其匹配的基类
 * （用 `ComponentActivity` 配 AppCompat 主题属于「能跑但主题能力没接上」）。
 */
class HostActivity : AppCompatActivity() {

    private lateinit var services: HostServicesImpl

    /**
     * 首次安装时把 assets 里的示例 MOD 复制到 `filesDir/mods/`。
     *
     * ## 为什么要复制到 filesDir
     * assets 是只读的，而 MOD 的语义是「用户的、可增删的文件」。
     * Mod Studio 的卸载要能真删掉目录 —— assets 删不了。
     *
     * ## 为什么只复制一次
     * 用版本号做标记（`seed_version`）。用户删掉示例 MOD 后重启，
     * 不该又被塞回来 —— 那等于「删不掉」。
     * 升级 App 时版本号变化才重新播种。
     *
     * ## 不覆盖已有目录
     * 用户可能改过示例 MOD 的 mod.json。已有同名目录就跳过。
     */
    private fun seedExampleModsIfNeeded() {
        val prefs = getSharedPreferences("mod_seed", MODE_PRIVATE)
        val seededVersion = prefs.getInt("seed_version", 0)
        val currentVersion = io.legado.app.BuildConfig.VERSION_CODE
        if (seededVersion == currentVersion) return

        val target = java.io.File(filesDir, "mods").apply { mkdirs() }
        val names = runCatching { assets.list("mods")?.toList() ?: emptyList() }
            .getOrDefault(emptyList())

        var copied = 0
        names.forEach { dirName ->
            val dest = java.io.File(target, dirName)
            if (dest.exists()) return@forEach   // 用户已有的不动
            runCatching {
                val files = assets.list("mods/$dirName") ?: emptyArray()
                dest.mkdirs()
                files.forEach { fileName ->
                    assets.open("mods/$dirName/$fileName").use { input ->
                        java.io.File(dest, fileName).outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
                copied++
            }.onFailure {
                android.util.Log.w("ModLoader", "播种 $dirName 失败：${it.message}")
                dest.deleteRecursively()
            }
        }
        prefs.edit().putInt("seed_version", currentVersion).apply()
        android.util.Log.i("ModLoader", "示例 MOD 播种完成：复制 $copied 个")
    }

    /**
     * 加载并应用 `filesDir/mods/` 下的所有 MOD。
     *
     * **任何异常都不能拖垮启动** —— 一个坏 MOD 只影响它自己。
     * 失败原因写日志（`ModLoader` tag），不弹窗打扰用户。
     */
    private fun applyModsAsync() {
        lifecycleScope.launch {
            runCatching {
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    seedExampleModsIfNeeded()
                    val loader = com.ayanami.reader.mods.ModLoader(java.io.File(filesDir, "mods"))
                    val report = loader.scan()
                    // 注意：**不能在 isEmpty 时提前 return** ——
                    // 用户删掉所有 MOD 目录时 report 是空的，但恰恰是这时最需要回滚。
                    val applier = com.ayanami.reader.mods.ModApplier(this@HostActivity)

                    // ★ 先回滚「已应用但目录已消失」的 MOD。
                    //
                    // 实测发现的缺口：用户直接删掉 `files/mods/<id>/` 后，
                    // 之前写进 `ReadBookConfig` 的阅读背景会**一直残留** ——
                    // 因为回滚只在显式调 `revert` 时才发生。
                    // 这里把「目录没了」视为卸载意图，自动回滚。
                    val presentIds = report.loaded.map { it.id }.toSet()
                    (applier.appliedModIds() - presentIds).forEach { gone ->
                        runCatching { applier.revert(gone) }
                            .onSuccess { android.util.Log.i("ModLoader", "自动回滚已移除的 MOD: $gone → $it") }
                            .onFailure { android.util.Log.e("ModLoader", "回滚 $gone 失败", it) }
                    }

                    report.loaded.forEach { mod ->
                        runCatching { applier.apply(mod) }
                            .onFailure { android.util.Log.e("ModLoader", "apply ${mod.id} 失败", it) }
                    }
                    android.util.Log.i(
                        "ModLoader",
                        "启动加载：ok=${report.loaded.size} failed=${report.failures.size}",
                    )
                }
            }.onFailure { android.util.Log.e("ModLoader", "MOD 加载整体失败", it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        services = HostServicesImpl(this)
        ensureModulesRegistered()
        // 隐私协议是前置门：没同意就什么都不做（与 MainActivity.onPostCreate 的 return@launch 等价）
        val privacyAccepted = ensureLegadoInit()
        // DEV-018：其余初始化。放在隐私门之后 —— 不能在没有授权的情况下
        // 就去列 WebDAV 目录（那会把账号信息发到网上）。
        if (privacyAccepted) {
            // M0-S9：先应用 MOD（阅读背景要赶在阅读器打开前生效），再跑其余初始化。
            // 放在隐私门之后 —— MOD 里可能有额外书源，不该在没授权时就读文件。
            applyModsAsync()
            HostInitializer(this).start(lifecycleScope)
        }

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
     * 已经同意过（`LocalConfig.privacyPolicyOk == true`）时直接返回 `true`，零开销。
     *
     * @return 当前是否已同意。`false` = 用户点了「拒绝」（本 Activity 已 `finish()`）
     *   或对话框刚弹出还没答复 —— 两种情况都不该继续跑后续初始化。
     */
    private fun ensureLegadoInit(): Boolean {
        if (LocalConfig.privacyPolicyOk) return true
        // 复用引擎的资源（privacyPolicy.md + strings），不改引擎一个字。
        // MainActivity.privacyPolicy() 是私有 suspend + 走 BaseActivity 的 alert DSL，
        // 这里用等价的 AlertDialog 实现：同一份文案、同样的两个按钮、同样的语义
        // （同意 -> privacyPolicyOk = true；拒绝 -> finish）。
        // ★ 不用 assets/privacyPolicy.md 的原文 —— 那份是引擎的，写着
        // 「采用 Google Firebase 收集崩溃报告」，而本项目已把 Firebase **完全剥离**
        // （DEV-003）。逐字复制的要求让 assets 不能改，所以在这里换成我们自己的文案。
        // 原文仍可通过「关于 → 隐私政策」看到（引擎 AboutFragment 读 assets），
        // 那是有意保留的历史，不是我们的承诺。
        val policy = HostPrivacy.POLICY
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(io.legado.app.R.string.privacy_policy)
            .setMessage(policy)
            .setCancelable(false)
            .setPositiveButton(io.legado.app.R.string.agree) { _, _ ->
                LocalConfig.privacyPolicyOk = true
                // 同意后立刻补跑 DEV-018 的那几项 —— 不能等到下次启动，
                // 否则「首启同意 → 同一次会话里就一直没跑过」。
                HostInitializer(this).start(lifecycleScope)
            }
            .setNegativeButton(io.legado.app.R.string.refuse) { _, _ ->
                finish()
            }
            .show()
        return false
    }

    override fun onResume() {
        super.onResume()
        // 设置可能在别处被改（比如进了 Legado 的设置页），回来时刷新一次
        services.notifyThemeChanged()
    }
}
