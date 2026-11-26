package com.ayanami.reader.data

import com.ayanami.reader.core.rule.LenientJson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * `progress.json` → `readingHistory.json` 的一次性迁移。
 *
 * ### 为什么必须迁移
 *
 * v0.7.x 及以前所有阅读位置都存在 `progress.json`。v0.8.0 把
 * 「书架」和「阅读历史」拆成两份存储之后，历史换成了新文件名 ——
 * 不做迁移就等于让每个老用户「阅读进度全丢」。
 *
 * ### 为什么要有哨兵文件
 *
 * 迁移完成后旧的 `progress.json` 还留在盘上（不主动删，用户降级回去还能用）。
 * 没有哨兵的话，每次启动都会再迁一遍，把用户之后读出来的新进度
 * 用旧数据覆盖掉 —— 这是比「不迁移」更严重的 bug。
 *
 * 所以：`progress.migrated` 存在就直接返回。
 *
 * ### 单条不覆盖已有记录
 *
 * 迁移只在「该书还没有历史记录」时写入。核心是 [ReadingHistoryStore.record]
 * 本身按 bookUrl 覆盖，所以必须先查 [ReadingHistoryStore.find]。
 */
object LegacyProgressMigration {

    const val LEGACY_FILE = "progress.json"
    const val SENTINEL_FILE = "progress.migrated"

    /**
     * 执行迁移（幂等）。
     *
     * @param dir       仓储目录（`filesDir/reader`）
     * @param history   目标存储
     * @param deleteLegacy 迁移后是否删掉旧文件。默认 `false` ——
     *        留着不占多少空间，且用户降级回旧版时进度还在。
     */
    fun migrateOnce(
        dir: File,
        history: ReadingHistoryStore,
        deleteLegacy: Boolean = false
    ) {
        val sentinel = File(dir, SENTINEL_FILE)
        if (sentinel.exists()) return

        // 先落哨兵再干活：迁移中途抛异常（磁盘满、文件被占用）
        // 不该导致每次冷启动都重试一遍，那会让启动卡顿。
        runCatching { sentinel.writeText("done") }

        val legacy = File(dir, LEGACY_FILE)
        if (!legacy.exists()) return

        val text = runCatching { legacy.readText() }.getOrNull() ?: return
        val map = runCatching {
            LenientJson.lenient.fromJson<Map<String, Map<String, Any>>>(
                text,
                object : TypeToken<Map<String, Map<String, Any>>>() {}.type
            )
        }.getOrNull() ?: return

        map.forEach { (bookUrl, m) ->
            if (bookUrl.isBlank()) return@forEach
            // 已有新记录就不动它 —— 新结构才是真相
            if (history.find(bookUrl) != null) return@forEach
            history.record(
                ReadingHistoryStore.HistoryItem(
                    bookUrl = bookUrl,
                    bookName = (m["name"] as? String) ?: "",
                    chapterTitle = (m["title"] as? String) ?: "",
                    chapterIndex = (m["index"] as? Number)?.toInt() ?: -1,
                    // 旧版的 "offset" 语义就是章内字符偏移（v0.7.1 已收敛），可直接沿用
                    charOffset = (m["offset"] as? Number)?.toInt() ?: 0,
                    updatedAt = (m["time"] as? Number)?.toLong() ?: 0L
                )
            )
        }

        if (deleteLegacy) runCatching { legacy.delete() }
    }

    /**
     * 用户「清空历史」时调用：删掉旧文件并落哨兵，
     * 否则下次启动迁移会把历史灌回来 —— 用户会觉得「清空没生效」。
     */
    fun markCleared(dir: File) {
        runCatching { File(dir, LEGACY_FILE).delete() }
        runCatching { File(dir, SENTINEL_FILE).writeText("done") }
    }
}
