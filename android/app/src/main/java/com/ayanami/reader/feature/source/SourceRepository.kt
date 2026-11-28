package com.ayanami.reader.feature.source

import android.os.Bundle
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.help.source.SourceHelp
import io.legado.app.utils.GSON
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import splitties.init.appCtx
import java.io.File

/**
 * 书源页的数据层 —— **读**走真实 Room，**写**只走引擎已有的 DAO / helper。
 *
 * ## 为什么不自己写 SQL
 * 引擎的 `BookSourceDao` 已经把「启用/禁用」「排序」「删除」都封装成带事务的方法，
 * 而且删除必须连带清 `cacheDao` 里的源变量（`SourceHelp.deleteBookSourceParts`）。
 * 自己写 `update book_sources set enabled = …` 会漏掉这些连带动作，
 * 表现为「删了源但源变量还在」。
 *
 * ## 桥接契约（本步的硬边界）
 * 编辑 / 调试 / 导入 / 校验**全部桥接引擎 Activity / Service**，不自己实现编辑器。
 * 下面 [BridgeTarget] 里的类名是**逐个 grep 确认过**的，不是猜的：
 * ```
 * app/src/main/AndroidManifest.xml:205  .ui.book.source.edit.BookSourceEditActivity
 * app/src/main/AndroidManifest.xml:255  .ui.book.source.manage.BookSourceActivity
 * app/src/main/AndroidManifest.xml:298  .ui.book.source.debug.BookSourceDebugActivity
 * app/src/main/AndroidManifest.xml:404  .ui.association.OnLineImportActivity
 * app/src/main/java/io/legado/app/ui/book/source/edit/BookSourceEditViewModel.kt:39  getStringExtra("sourceUrl")
 * app/src/main/java/io/legado/app/ui/book/source/debug/BookSourceDebugActivity.kt      getStringExtra("key")
 * app/src/main/java/io/legado/app/ui/book/source/manage/BookSourceActivity.kt:874     putExtra("key", bookSourceUrl)
 * ```
 * 注意 **没有** `ImportBookSourceActivity` 这个类 —— 导入是
 * `OnLineImportActivity`（处理 `legado://import/bookSource?src=…`）+ `ImportBookSourceDialog`。
 * 任务描述里那个类名不存在，这里按实际存在的入口接。
 */
internal class SourceRepository {

    /** 全部书源（`flowAll()`，已按 `customOrder` asc）。 */
    fun flowAll() = appDb.bookSourceDao.flowAll()

    suspend fun load(): List<SourceItem> = withContext(Dispatchers.IO) {
        appDb.bookSourceDao.allPart.map { it.toSourceItem() }
    }

    /**
     * 启用 / 禁用**真的写库**（C4 的判定点）。
     *
     * 走引擎的 `BookSourceDao.enable(enable, sources)` —— 它内部是
     * `for (bs in sources) enable(bs.bookSourceUrl, enable)` 的 `@Transaction`，
     * 一条 SQL 一个源，改完 `book_sources.enabled` 立刻可见。
     *
     * @return 真的改了才算 `true`（已处于目标状态的源不算改动）
     */
    suspend fun setEnabled(items: List<SourceItem>, enabled: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext false
            val changed = items.filter { it.enabled != enabled }
            if (changed.isEmpty()) return@withContext false
            appDb.bookSourceDao.enable(enabled, changed.toParts())
            true
        }

    /**
     * 删除**真的写库**。
     *
     * 用 `SourceHelp.deleteBookSourceParts`（引擎自己的入口）：它会
     * 1. `appDb.bookSourceDao.delete(key)` 删源
     * 2. `appDb.cacheDao.deleteSourceVariables(key)` 删源变量
     * 3. `SourceConfig.removeSources` + `AppCacheManager.clearSourceVariables()`
     *
     * 漏掉第 2/3 步会留下悬空的源变量 cookie，后续同名章节请求会带上脏 cookie。
     */
    suspend fun delete(items: List<SourceItem>): Boolean = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext false
        SourceHelp.deleteBookSourceParts(items.toParts())
        true
    }

    /**
     * 触发引擎的校验（R-CHK-1）。
     *
     * ## 为什么直接调引擎
     * `CheckSource.start` 已经做齐四阶段（搜索 → 详情 → 目录 → 正文采样），
     * 并把结果写进 `book_source_check_states`（含 `detail` 的具体字段）。
     * 自己重写一套必然走样 —— 规格也明确要求「Extend Legado's CheckSource」。
     *
     * ## 它是异步的
     * 该函数只负责「把任务排进队列并起前台服务」，**立刻返回**。
     * 结果要靠 Flow 监听 `book_source_check_states`（`SourceScreen` 已订阅
     * `book_source`，但状态表是另一张表 —— 见 [checkStates]）。
     *
     * @return 会话 id，用于 `CheckSource.stop(context, sessionId)`
     */
    suspend fun startCheck(context: android.content.Context, items: List<SourceItem>): Long? =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext null
            runCatching {
                // ★ 必须先用 `Debug.tryStartCheckSession()` 注册会话，不能用时间戳自己造 ID。
                //
                // 引擎的 `Debug.markCheckServiceStarted(sessionId)`（Debug.kt:182）
                // 和 `prepareCheckSession`（:200）都要求
                // `activeCheckSessionId == sessionId`，而这个 ID **只能**由
                // `tryStartCheckSession()` 生成并写入（Debug.kt:168-176）。
                //
                // 用 `System.currentTimeMillis()` 当 ID 的后果（实测）：
                // 服务 onCreate → onStartCommand → **立刻 onDestroy**，
                // 日志里只有这三行，44 条源一条都没检查 ——
                // 因为 `markCheckServiceStarted` 返回 false 直接 `stopSelf`。
                val sessionId = io.legado.app.model.Debug.tryStartCheckSession()
                    ?: return@withContext null  // 已有校验在跑
                val parts = items.toParts()
                android.util.Log.d(
                    "SourceCheck",
                    "startCheck: items=${items.size} parts=${parts.size} session=$sessionId",
                )
                io.legado.app.model.CheckSource.start(context, parts, sessionId)
                sessionId
            }.getOrNull()
        }

    /**
     * 读所有源的校验状态（`book_source_check_states`）。
     *
     * 与 `flowAll()` 是**两张表**：`book_sources` 存源定义，
     * `book_source_check_states` 存校验结果。M0-S6b 的徽章读的是后者。
     */
    suspend fun checkStates(): Map<String, Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            appDb.bookSourceDao.allCheckStates()
                .associate { it.bookSourceUrl to (it.status to it.detail) }
        }.getOrDefault(emptyMap())
    }

    /**
     * 置顶：把选中的源挪到列表最前。
     *
     * 与引擎 `BookSourceViewModel.topSource` 逐行等价（`minOrder - 1 - index`），
     * 但**不改 customOrder 的语义** —— 只写 `book_sources.customOrder`，
     * 不 touch `weight`（那是智能排序用的）。
     */
    suspend fun moveToTop(items: List<SourceItem>): Boolean = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext false
        val keys = items.map(SourceItem::bookSourceUrl).toSet()
        val parts = appDb.bookSourceDao.allPart
            .filter { it.bookSourceUrl in keys }
            .sortedBy { it.customOrder }
        if (parts.isEmpty()) return@withContext false
        val minOrder = appDb.bookSourceDao.minOrder
        val updated = parts.mapIndexed { index, part -> part.copy(customOrder = minOrder - 1 - index) }
        appDb.bookSourceDao.upOrder(updated)
        true
    }

    /**
     * 导出选中的源到 files/share 目录，返回可分享的文件。
     *
     * 用引擎的 `GSON` 序列化 `List<BookSource>`（与引擎导出格式逐字一致，
     * 见 `BookSourceViewModel.saveToFile`），这样导出的 JSON 能被 Legado / 本项目再导入。
     * 落在 `filesDir/share/` 是因为 manifest 的 `file_paths.xml` 恰好声明了
     * `<files-path name="share" path="." />`，FileProvider 能直接授权这个目录。
     */
    suspend fun exportToFile(items: List<SourceItem>): File? = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext null
        val sources = appDb.bookSourceDao.getBookSources(items.map { it.bookSourceUrl })
        if (sources.isEmpty()) return@withContext null
        runCatching {
            val dir = File(File(appCtx.filesDir, "share").apply { mkdirs() }, "")
            val file = File(dir, "shareBookSource.json")
            file.writeText(GSON.toJson(sources))
            file
        }.getOrNull()
    }

    private fun List<SourceItem>.toParts(): List<BookSourcePart> {
        val byUrl = appDb.bookSourceDao.allPart.associateBy { it.bookSourceUrl }
        return mapNotNull { byUrl[it.bookSourceUrl] }
    }

    private fun BookSourcePart.toSourceItem() = SourceItem(
        bookSourceUrl = bookSourceUrl,
        name = bookSourceName,
        groupRaw = bookSourceGroup,
        enabled = enabled,
        enabledExplore = enabledExplore,
        respondTimeMs = respondTime,
        checkStatus = checkStatus,
        checkDetail = checkDetail,
        checkedAt = checkedAt,
        hasExploreUrl = hasExploreUrl,
        hasJs = hasJs,
    )
}

/**
 * 桥接目标：引擎里那些「本步不重写、只跳转」的页面。
 *
 * 全部全限定名都已核对 manifest / 源码，不是猜的（见类注释的 grep 清单）。
 */
internal object BridgeTarget {

    /** 新建 / 编辑书源。extra 用 `sourceUrl`（空 = 新建）。 */
    const val BOOK_SOURCE_EDIT = "io.legado.app.ui.book.source.edit.BookSourceEditActivity"

    /** 调试书源（一次跑完 搜索→详情→目录→正文）。extra 用 `key` = bookSourceUrl。 */
    const val BOOK_SOURCE_DEBUG = "io.legado.app.ui.book.source.debug.BookSourceDebugActivity"

    /** 引擎的书源管理页（分组管理 / 排序 / 导入导出等运维动作的兜底入口）。 */
    const val BOOK_SOURCE_MANAGE = "io.legado.app.ui.book.source.manage.BookSourceActivity"

    /**
     * 在线导入（`legado://import/bookSource?src={url}`）。
     * **没有** `ImportBookSourceActivity` —— 导入由这个 Activity + 它的 Dialog 完成。
     */
    const val ONLINE_IMPORT = "io.legado.app.ui.association.OnLineImportActivity"

    fun editArgs(sourceUrl: String): Bundle = Bundle().apply { putString("sourceUrl", sourceUrl) }

    fun debugArgs(sourceUrl: String): Bundle = Bundle().apply { putString("key", sourceUrl) }

    /** 「＋」新建：不传 sourceUrl，引擎会开空白编辑页。 */
    val newSourceArgs: Bundle = Bundle()
}
