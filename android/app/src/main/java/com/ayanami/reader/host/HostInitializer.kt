package com.ayanami.reader.host

import android.content.pm.ApplicationInfo
import android.text.InputType
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import io.legado.app.R
import io.legado.app.constant.AppConst
import io.legado.app.help.AppWebDav
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.LocalConfig
import io.legado.app.lib.dialogs.AndroidAlertBuilder
import io.legado.app.ui.about.CrashLogsDialog
import io.legado.app.ui.widget.dialog.TextDialog
import io.legado.app.utils.showDialogFragment
import io.legado.app.utils.toastOnUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * 集中处理 **Legado 原本放在 `MainActivity.onPostCreate()` 里的首启初始化**（DEV-018）。
 *
 * ## 为什么需要它
 * Legado 的初始化分两段，**都不在 `WelcomeActivity`**：
 * 1. `App.onCreate()` —— 进程级的（Rhino、通知渠道、`BookCover`、`DefaultData.upVersion`…），
 *    只要 App 进程起来就会跑，换入口不受影响。
 * 2. `MainActivity.onPostCreate()` —— **只在那一个 Activity 被创建时**才跑。
 *
 * 本项目从 M0-S5 起把入口换成了自己的 `HostActivity`，并且 M0-S6a 起书架已经
 * 是自己的 Compose 页 —— 于是「用户从不点进 Legado 的 MainActivity」成了
 * **完全正常的使用路径**，这一段初始化会永久丢失。这是换入口最大的坑，
 * M0-S5 登记为 DEV-018 技术债，本类在此还清。
 *
 * ## 处置表（C5 要求逐项写明判断依据）
 *
 * | 原方法 | 处置 | 判断依据 |
 * |---|---|---|
 * | `privacyPolicy()` | **搬**（已在 `HostActivity.ensureLegadoInit()`，本类不重复） | 合规前置门，后续初始化都以它为门 |
 * | `upVersion()` 的**版本记账** | **搬** | 只写一个 `Long` 到 SharedPreferences，无 UI 无 IO |
 * | `upVersion()` 的**首次帮助 / 更新日志对话框** | **搬（延后一帧）** | 有 UI。必须等 `decorView` 过一帧，否则 Activity 尚未 resume 时 `DialogFragment.show()` 会抛 `IllegalStateException` |
 * | `upVersion()` 的**自动检查新版本（GitHub API）** | **不搬** | 见下方「未搬清单」 |
 * | `setLocalPassword()` | **搬** | 纯本地一次性设置。不搬的实际后果：`LocalConfig.password == null` 会让含 cookie 的 WebDAV 备份**永远失败**（`Backup.kt` 直接抛 `cookie_backup_password_required`），用户无从得知原因 |
 * | `notifyAppCrash()` | **搬** | 读一个 boolean + 弹一次框，零 IO |
 * | `backupSync()` | **搬（延后 8s + IO 线程）** | `suspend` + 走网络（WebDAV 列目录）。延后保证启动帧不被阻塞；没配 WebDAV 时 `AppWebDav.isOk == false` 直接早退，零开销 |
 *
 * ### 未搬清单（逐条理由，不是遗漏）
 *
 * - **`viewModel.ruleSubsUp()`（书源自动更新）**：会通过 `MainViewModel.CallBack.openImportUi`
 *   弹「发现新书源，是否导入」对话框，且逐个子源发网络请求。挂在启动路径上等于
 *   「每次冷启都可能被弹窗打断」。书源更新是低频运维动作，应由用户在书源管理页主动触发。
 * - **`viewModel.upAllBookToc()`（书籍自动更新）**：需要 `MainViewModel` 的生命周期
 *   （`onDestroy` 里 `tocUpdateRequests.cancelAll()`）。搬出来就要自己管一个后台队列的生命周期，
 *   风险大于收益。且它会顺带改 DB 里的章节列表，不该在用户没打开 App 意图时静默发生。
 * - **`viewModel.postLoad()`（首次灌 httpTTS 默认数据）**：只在 `httpTTSDao.count == 0` 时
 *   插入朗读引擎列表。本项目尚未实现朗读（无播放器），且用户进朗读设置时 Legado 的页面会补。
 *   搬过来等于每次启动多一次全表 count。
 * - **`scheduleSourceSharePassphraseRead()`（书源分享口令）**：属于 M0 尚未接入的功能
 *   （需要读剪贴板 + 专门的导入指引 UI）。
 * - **`viewModel.setActivityCallback(this)`**：那是 `MainViewModel` 自己的回调，
 *   本宿主不用 `MainViewModel`。
 *
 * ## 幂等（三重）
 * 1. [started] —— 进程内 `AtomicBoolean`，Activity 重建（旋转）不重跑
 * 2. `LocalConfig` 自己的 flag（`versionCode` / `password` / `appCrash`）—— 跨进程重启不重复弹
 * 3. [pendingVersionDialog] 在弹过一次后立刻清掉，不会因为重组而重复弹
 *
 * ## 线程
 * 可能慢的（WebDAV 列目录、restore）全在 [Dispatchers.IO]；
 * 所有碰 UI 的都回到主线程。没有一处阻塞调用落在主线程上。
 */
internal class HostInitializer(
    private val activity: AppCompatActivity,
) {

    /** 宿主 `onCreate` 里调一次。重复调用是安全的（第二次直接返回）。 */
    fun start(scope: CoroutineScope) {
        if (!started.compareAndSet(false, true)) return

        // ---- 第一段：纯内存 / 纯 SharedPreferences，可以立刻做 ----
        recordVersion()
        consumeCrashFlag()

        // ---- 第二段：有 UI，必须让启动帧先出来 ----
        // 用 decorView.post 而不是 Handler().postDelayed：
        // 前者保证「view 已 attached」，对话框不会撞上 onSaveInstanceState。
        activity.window.decorView.post {
            if (!isUsable()) return@post
            showVersionDialogIfNeeded()
            askLocalPasswordIfMissing()
            showCrashDialogIfPending()
        }

        // ---- 第三段：后台网络，最晚 ----
        scope.launch {
            delay(BACKUP_SYNC_DELAY_MS)
            backupSync()
        }
    }

    // ---------------------------------------------------------------- 版本

    /**
     * 版本记账：只写 flag，不弹窗。
     *
     * 与 `MainActivity.upVersion()` 的**前半段**语义一致（`LocalConfig.versionCode = 当前版本`），
     * 但**不做**自动检查更新 —— 理由见类注释的处置表。
     */
    private fun recordVersion() {
        if (LocalConfig.versionCode == AppConst.appInfo.versionCode) return
        LocalConfig.versionCode = AppConst.appInfo.versionCode
        pendingVersionDialog = true
    }

    /**
     * `upVersion()` 的 UI 部分。
     *
     * - 首次打开 → 显示「帮助」（`web/help/md/appHelp.md`）
     * - 非首次 → 只在**正式构建**显示更新日志（`updateLog.md`）
     *
     * 与引擎实现逐条对齐（含「Debug 构建不显示更新日志」这一条：开发期版本号天天变，
     * 每次都弹一版更新日志纯噪音）。
     */
    private fun showVersionDialogIfNeeded() {
        if (!pendingVersionDialog) return
        pendingVersionDialog = false

        val isFirstOpen = LocalConfig.isFirstOpenApp
        val assetName: String
        val titleRes: Int
        val showToc: Boolean
        if (isFirstOpen) {
            assetName = "web/help/md/appHelp.md"
            titleRes = R.string.help
            showToc = true
        } else {
            // 非首次 + Debug：什么都不弹（与引擎的 `!BuildConfig.DEBUG` 分支等价）
            if (isDebuggable()) return
            assetName = "updateLog.md"
            titleRes = R.string.update_log
            showToc = false
        }
        val content = readAssetOrNull(assetName) ?: return
        activity.showDialogFragment(
            TextDialog(
                title = activity.getString(titleRes),
                content = content,
                mode = TextDialog.Mode.MD,
                showToc = showToc,
            )
        )
    }

    // ---------------------------------------------------------------- 密码

    /**
     * `setLocalPassword()`：`LocalConfig.password == null` 时才问一次。
     *
     * 三个分支与引擎**逐条对齐**：
     * - 点「确定」→ 写入用户输入（可以是空串）
     * - 点「取消」→ 写入 `""`（**空串 != null**，所以下次不再问）
     * - 直接 dismiss（返回键 / 点外面）→ 什么都不写，下次启动还会问
     *
     * 第三条容易写错成「dismiss 也算取消」，那就变成「不小心按了返回键 → 永远没有密码」，
     * 而密码决定 WebDAV 备份能否带 cookie，静默丢失不可接受。
     *
     * 唯一与引擎的差异：输入框用 `AlertDialog.Builder.setView(EditText)`，
     * 引擎用的是 `DialogEditTextBinding`（Material TextInputLayout）。
     * 视觉略有差别，**语义完全一致**；不 inflate 引擎的 binding 是为了不依赖
     * `io.legado.app.databinding.*`（那是引擎的 ViewBinding 生成类，宿主引它会形成
     * 「宿主编译期依赖引擎布局」的脆弱耦合）。此项登记为 DEV-024。
     */
    private fun askLocalPasswordIfMissing() {
        if (LocalConfig.password != null) return

        val input = EditText(activity).apply {
            hint = "password"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine()
        }
        // AlertBuilder 的 setTitle/setMessage/setCustomView 返回 Unit（不是 builder），
        // 所以只能分步调用，不能链式。
        AndroidAlertBuilder(activity).apply {
            setTitle(activity.getString(R.string.set_local_password))
            setMessage(activity.getString(R.string.set_local_password_summary))
            setCustomView(input)
            positiveButton(R.string.ok) {
                LocalConfig.password = input.text.toString()
            }
            negativeButton(R.string.cancel) {
                LocalConfig.password = ""
            }
            show()
        }
    }

    // ---------------------------------------------------------------- 崩溃

    /**
     * `notifyAppCrash()` 的前半段：读 flag 并**立刻清掉**。
     *
     * 与前一段分开的原因：清 flag 是纯内存操作，必须无条件先做 ——
     * 万一后面的对话框抛异常（比如 Activity 正在销毁），至少不会每次启动都弹。
     */
    private fun consumeCrashFlag() {
        if (!LocalConfig.appCrash) return
        if (isDebuggable()) return
        LocalConfig.appCrash = false
        pendingCrashDialog = true
    }

    /** `notifyAppCrash()` 的后半段：真的弹一次。 */
    private fun showCrashDialogIfPending() {
        if (!pendingCrashDialog) return
        pendingCrashDialog = false
        AndroidAlertBuilder(activity).apply {
            setTitle(activity.getString(R.string.draw))
            setMessage(CRASH_NOTICE)
            positiveButton(R.string.yes) {
                activity.showDialogFragment(CrashLogsDialog())
            }
            negativeButton(R.string.no, null)
            show()
        }
    }

    // ---------------------------------------------------------------- 备份

    /**
     * `backupSync()`：WebDAV 上有比本地 `lastBackup` 更新的备份就提示恢复。
     *
     * 早退条件（全部零开销）：
     * - 用户关了 `autoCheckNewBackup`
     * - 没配 WebDAV（`AppWebDav.isOk == false`）
     * - 网络不通（引擎 `lastBackUp()` 的 `Result` 被 `getOrNull()` 吃掉）
     *
     * 没有自动恢复：恢复会覆盖本地书源 / 书架，必须用户明确点「确定」。
     * 「取消」也推进 `lastBackup` —— 否则同一个旧备份每次启动都会问一次。
     */
    private suspend fun backupSync() {
        if (!AppConfig.autoCheckNewBackup) return
        if (!AppWebDav.isOk) return

        val remote = withContext(Dispatchers.IO) {
            AppWebDav.lastBackUp().getOrNull()
        } ?: return
        if (remote.lastModify - LocalConfig.lastBackup <= ONE_MINUTE_MS) return
        if (!isUsable()) return
        if (activity.supportFragmentManager.isStateSaved) return

        AndroidAlertBuilder(activity).apply {
            setTitle(activity.getString(R.string.restore))
            setMessage(activity.getString(R.string.webdav_after_local_restore_confirm))
            positiveButton(R.string.ok) {
                activity.lifecycleScope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            AppWebDav.restoreWebDav(remote.displayName)
                        }
                    }.onSuccess {
                        LocalConfig.lastBackup =
                            max(LocalConfig.lastBackup, remote.lastModify)
                    }.onFailure {
                        activity.toastOnUi(
                            activity.getString(R.string.restore_fail) +
                                "\n" + it.localizedMessage
                        )
                    }
                }
            }
            negativeButton(R.string.cancel) {
                LocalConfig.lastBackup = max(LocalConfig.lastBackup, remote.lastModify)
            }
            setCancelable(false)
            show()
        }
    }

    // ---------------------------------------------------------------- 辅助

    /** Activity 还能安全弹窗吗。 */
    private fun isUsable(): Boolean =
        !activity.isFinishing && !activity.isDestroyed

    private fun readAssetOrNull(name: String): String? = runCatching {
        activity.assets.open(name).use { String(it.readBytes()) }
    }.getOrNull()

    private companion object {

        /**
         * 进程级只跑一次的闸门。
         *
         * 为什么是 `companion`（进程级）而不是实例字段：`Activity` 重建（旋转、深色切换）
         * 会 new 一个新的 `HostActivity`，实例字段的闸门就被绕过了 ——
         * 那样每转一次屏就重问一次密码。
         */
        val started = AtomicBoolean(false)

        /** 「版本变了、还欠一次对话框」。跨进程由 `LocalConfig.versionCode` 兜底。 */
        var pendingVersionDialog = false

        /** 「上次崩过、还欠一次提示」。跨进程由 `LocalConfig.appCrash` 兜底。 */
        var pendingCrashDialog = false

        /** 让启动帧先出来：`decorView.post` 之后再等这么久才碰网络。 */
        const val BACKUP_SYNC_DELAY_MS = 8_000L

        /** 引擎 `backupSync` 用 `DateUtils.MINUTE_IN_MILLIS` 做同样的比较。 */
        const val ONE_MINUTE_MS = 60_000L

        /** 引擎 `notifyAppCrash` 里的提示文案，逐字一致。 */
        const val CRASH_NOTICE = "检测到阅读发生了崩溃，是否打开崩溃日志以便报告问题？"

        /**
         * Debug 构建判定。
         *
         * 为什么不直接 `BuildConfig.DEBUG`：那是 `:app` 里 `io.legado.app` 包下
         * AGP 生成的类，宿主包引用它等于「宿主编译期依赖引擎的生成物」。
         * `FLAG_DEBUGGABLE` 语义等价（debug 构建一定 debuggable）且无编译期耦合。
         */
        fun isDebuggable(): Boolean = runCatching {
            (appCtx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        }.getOrDefault(false)
    }
}
