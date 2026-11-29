package com.ayanami.reader.feature.download

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import io.legado.app.constant.IntentAction
import io.legado.app.data.appDb
import io.legado.app.service.CacheBookService
import io.legado.app.service.ExportBookService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 下载 / 导出的封装层（M4-S1 / M4-S2）。
 *
 * ## 为什么不直接在 UI 里 startService
 * 引擎的两个服务都靠 **Intent extra 的字符串 key** 通信
 * （`"bookUrl"` / `"start"` / `"end"` / `"exportPath"` …）。
 * 这些 key 是**没有类型检查的魔法字符串**，散落在 UI 里迟早写错。
 * 本类把它们收成一处，UI 只调 `download(book, from, to)`。
 *
 * ## 复用的是引擎能力，不是重写
 * 规格 R-DLD-1 明确要求「reuse `CacheBookService`」。
 * 引擎的实现已经处理了：
 * - 前台服务通知（Android 8+ 必须）
 * - 断点续传（跳过已缓存章节）
 * - 限速与重试
 * - 阅读器优先读缓存
 *
 * 重写一遍只会丢这些细节。
 */
internal object BookActions {

    private const val TAG = "BookActions"

    // ---------- 下载 ----------

    /**
     * 下载整本或一段章节。
     *
     * @param from 起始章节索引（0-based）
     * @param to   结束章节索引（0-based）；-1 = 到最后一章
     */
    /**
     * 是否已授予通知权限（Android 13+）。
     *
     * ## 为什么下载必须先查这个
     * 引擎的 `BaseService.checkPermission()` 会请求 `POST_NOTIFICATIONS`，
     * **只有授予后才会调 `startForeground()`**。
     * 没授权 → 服务永远不进前台 → 2 秒后被系统 `Stop FGS timeout` 杀掉。
     *
     * 实测（2026-11-30）：模拟器上该权限默认 `granted=false`，
     * 下载点了没反应，`CacheBookService onStartCommand` 后直接 `onDestroy`。
     * 授权后才出现 `startForegroundNotification 被调用`。
     */
    fun hasNotificationPermission(context: Context): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return true
        return androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }

    fun download(
        context: Context,
        bookUrl: String,
        from: Int = 0,
        to: Int = -1,
    ): Boolean = runCatching {
        val intent = Intent(context, CacheBookService::class.java).apply {
            action = IntentAction.start
            putExtra("bookUrl", bookUrl)
            putExtra("start", from)
            putExtra("end", to)
        }
        // Android 8+ 后台起服务必须 startForegroundService
        ContextCompat.startForegroundService(context, intent)
        Log.i(TAG, "下载已启动 bookUrl=$bookUrl [$from, $to]")
        true
    }.getOrElse { e ->
        Log.e(TAG, "下载启动失败：${e.message}", e)
        false
    }

    /** 取消某本书的下载。 */
    fun cancelDownload(context: Context, bookUrl: String): Boolean = runCatching {
        val intent = Intent(context, CacheBookService::class.java).apply {
            action = IntentAction.remove
            putExtra("bookUrl", bookUrl)
        }
        context.startService(intent)
        true
    }.getOrElse { false }

    // ---------- 导出 ----------

    /** 导出格式。 */
    enum class ExportType(val key: String, val label: String, val ext: String) {
        Txt("txt", "TXT", "txt"),
        Epub("epub", "EPUB", "epub"),
    }

    /**
     * 导出一本书。
     *
     * @param exportPath 目标文件的**完整路径**
     */
    fun export(
        context: Context,
        bookUrl: String,
        exportPath: String,
        type: ExportType,
        epubSize: Int = 1,
    ): Boolean = runCatching {
        val intent = Intent(context, ExportBookService::class.java).apply {
            action = IntentAction.start
            putExtra("bookUrl", bookUrl)
            putExtra("exportPath", exportPath)
            putExtra("exportType", type.key)
            putExtra("epubSize", epubSize)
        }
        ContextCompat.startForegroundService(context, intent)
        Log.i(TAG, "导出已启动 bookUrl=$bookUrl → $exportPath (${type.label})")
        true
    }.getOrElse { e ->
        Log.e(TAG, "导出启动失败：${e.message}", e)
        false
    }

    /**
     * 生成默认导出路径。
     *
     * ## 为什么放在 App 私有目录
     * 写系统「下载」目录需要 `MediaStore` 或 `MANAGE_EXTERNAL_STORAGE`，
     * 权限流程复杂且各厂商 ROM 行为不一。私有目录先落盘，
     * 再由用户「分享/另存」更稳。
     *
     * @return `filesDir/export/<safe书名>-<时间戳>.<ext>`
     */
    suspend fun defaultExportPath(
        context: Context,
        bookName: String,
        type: ExportType,
    ): String = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "export").apply { mkdirs() }
        val safe = bookName.replace(Regex("""[\\/:*?"<>|]"""), "_").take(60)
        File(dir, "$safe-${System.currentTimeMillis()}.${type.ext}").absolutePath
    }

    // ---------- 缓存状态查询 ----------

    /** 一本书的缓存进度。 */
    internal data class CacheState(
        val cached: Int,
        val total: Int,
    ) {
        val percent: Int get() = if (total <= 0) 0 else cached * 100 / total
        val isComplete: Boolean get() = total > 0 && cached >= total
    }

    /**
     * 查某本书缓存了多少章。
     *
     * ## 缓存判断的真实机制（照 `CacheViewModel.loadCacheFiles`）
     * `BookChapter` **没有** `isCached` 字段。引擎的做法是：
     * 1. `BookHelp.getChapterFiles(book)` 拿到**已落盘的文件名集合**
     * 2. 遍历章节，用 `chapter.getFileName()` 去匹配
     *
     * 我一开始写 `it.isCached` 编译不过 —— 那是想当然。
     */
    suspend fun cacheState(book: io.legado.app.data.entities.Book): CacheState =
        withContext(Dispatchers.IO) {
            runCatching {
                val cacheNames = io.legado.app.help.book.BookHelp.getChapterFiles(book).toSet()
                val all = appDb.bookChapterDao.getChapterList(book.bookUrl)
                val cached = all.count {
                    it.isVolume || cacheNames.contains(it.getFileName())
                }
                CacheState(cached = cached, total = all.size)
            }.getOrElse { CacheState(0, 0) }
        }
}
