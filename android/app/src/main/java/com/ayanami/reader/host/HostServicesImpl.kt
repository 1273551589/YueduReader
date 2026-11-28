package com.ayanami.reader.host

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import com.ayanami.reader.modsdk.HostServices
import com.ayanami.reader.modsdk.HostSettings
import io.legado.app.constant.BookType
import io.legado.app.data.appDb
import io.legado.app.help.book.addType
import io.legado.app.help.book.isNotShelf
import io.legado.app.help.book.removeType
import io.legado.app.help.book.update
import io.legado.app.help.config.AppConfig
import io.legado.app.help.config.ReadBookConfig
import io.legado.app.lib.theme.ThemeStore

/**
 * [HostServices] 的唯一实现 —— 宿主与 Legado 引擎之间的**唯一**接触面。
 *
 * ## 为什么在 `:app` 而不是 `:core:mod-sdk`
 * 它要读 `appDb` / `AppConfig` / `ThemeStore` / `ReadBookConfig`，这些都在引擎里。
 * 契约层只声明接口，实现放在能看见引擎的地方 —— 依赖方向始终是
 * `:app` → (`:core:mod-sdk`, 引擎)，反向不存在。
 *
 * ## 异常策略
 * 所有「能不能做到」的方法都**返回布尔**、不抛：模块页面不能因为一次跳转失败就崩。
 * 唯一允许不返回值的 `openReader`/`notifyThemeChanged` 内部的失败也只是静默无效，
 * 因为它们没有合理的失败反馈通道（阅读器打不开时引擎自己会 toast）。
 *
 * @param activity 宿主 Activity，用来 `startActivity` 与取主题资源。
 */
internal class HostServicesImpl(
    private val activity: androidx.activity.ComponentActivity,
) : HostServices {

    /**
     * 设置版本号：任何一项影响外观的设置变了就 +1。
     * [currentSettings] 读它 → 读它的组合函数会在 [notifyThemeChanged] 后重组。
     */
    private val settingsRevision = mutableStateOf(0)

    override fun openLegadoActivity(className: String, args: Bundle?): Boolean {
        val intent = Intent().apply {
            component = ComponentName(activity.packageName, className)
            args?.let(::putExtras)
        }
        // 先解析再启动：类不存在 / 未注册 / 被禁用时 resolveActivity 返回 null，
        // 比 startActivity 抛 ActivityNotFoundException 更好分辨（也不留下日志噪音）。
        val resolvable = runCatching {
            activity.packageManager.resolveActivity(intent, 0) != null
        }.getOrDefault(false)
        if (!resolvable) return false
        return runCatching {
            activity.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    override fun openReader(bookUrl: String, chapterIndex: Int?) {
        val intent = Intent().apply {
            component = ComponentName(activity.packageName, READ_ACTIVITY)
            putExtra("bookUrl", bookUrl)
            if (chapterIndex != null) {
                // 引擎的 ReadBookViewModel.initData 只在这两个 extra 同时存在时才定位章节
                putExtra("index", chapterIndex)
                putExtra("chapterPos", 0)
            }
        }
        runCatching { activity.startActivity(intent) }
    }

    override fun addToBookshelf(bookUrl: String): Boolean {
        val book = appDb.bookDao.getBook(bookUrl) ?: return false
        if (!book.isNotShelf) return false
        book.removeType(BookType.notShelf)
        book.update()
        return true
    }

    override fun removeFromBookshelf(bookUrl: String): Boolean {
        val book = appDb.bookDao.getBook(bookUrl) ?: return false
        if (book.isNotShelf) return false
        book.addType(BookType.notShelf)
        book.update()
        return true
    }

    override fun isInBookshelf(bookUrl: String): Boolean {
        val book = appDb.bookDao.getBook(bookUrl) ?: return false
        return !book.isNotShelf
    }

    override val currentSettings: HostSettings
        get() {
            // 关键：先读快照状态，让调用方（组合函数）订阅它。
            // 少了这一行，notifyThemeChanged() 之后界面不会重画。
            settingsRevision.value
            return HostSettings(
                darkMode = AppConfig.isNightTheme,
                accentSeed = accentSeedOrNull(),
                readerFontScale = ReadBookConfig.textSize.toFloat() / READER_FONT_BASE,
            )
        }

    override fun notifyThemeChanged() {
        settingsRevision.value += 1
    }

    /**
     * 引擎的强调色 → Compose 种子色。
     *
     * 引擎存的是 ARGB int；设计系统的 `AppTheme(seed = …)` 吃 Compose `Color`。
     * 注意**不做**「亮度/饱和度」再加工 —— 种子色交给 `SchemeGenerator` 处理，
     * 与模版 `theme-md.js` 的 `SchemeTonalSpot` 同一套推导。
     */
    private fun accentSeedOrNull(): Color? = runCatching {
        Color(ThemeStore.accentColor(activity).toLong() and 0xFFFFFFFFL)
    }.getOrNull()

    private companion object {
        /**
         * 本项目自己的阅读器（M0-S7a）。
         *
         * 原来指向引擎的 `ReadBookActivity`（M0-S5 的临时桥接）。
         * 换成自己的之后，**菜单/面板才能用 Compose 重写**（R-RDR-1）。
         * 引擎的 `ReadBookActivity` 仍在 manifest 里、仍可解析（不能因为换入口让它坏掉）。
         */
        const val READ_ACTIVITY = "com.ayanami.reader.feature.read.ReadActivity"

        /**
         * 引擎的默认正文字号（`ReadBookConfig.config.textSize` 的出厂值 20）。
         * 用它当 1.0 基准线，阅读设置里调大调小就映射到倍率。
         */
        const val READER_FONT_BASE = 20f
    }

    /** 仅用于调试：把当前包名暴露给宿主日志，避免各处硬编码 applicationId。 */
    internal val packageName: String get() = activity.packageName

    /** 让 `Context` 需求方（如隐私门）复用同一个 Activity。 */
    internal fun context(): Context = activity
}
