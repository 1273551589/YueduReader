package com.ayanami.reader.feature.history

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * 历史页的一条记录 —— **纯数据**，不含任何 Android / Room 类型。
 *
 * ## 为什么要这层拷贝
 * 与 `ShelfItem` 同样的理由（见 `ShelfModels.kt`）：分桶、时长、相对时间、章节文案
 * 这几条规则要能在**纯 JVM** 单测里断言，而引擎的 `ReadRecordShow` 只是个 data class 没错，
 * 但它来自 `ReadRecordDao` 的聚合 SQL，测试里没法凭空构造出「真实聚合结果」的语义。
 * 所以页面渲染规则全部落在本文件的纯函数上，改错了测试会红。
 *
 * ## 数据来源
 * **只来自 `readRecord` 表**（`ReadRecordDao.allShow`），不走 `books` 表。
 * 这是 R-LIB-1 的语义核心：书从书架移除了，它的历史还在。
 *
 * @property author 记录身份的原始 author（可能是历史合并作者编码 `\u001Eauthors:[…]`），
 *   删除记录 / 反向查书时必须用它，不能用 [displayAuthor]
 * @property displayAuthor 给人看的作者名（`ReadRecordShow.displayAuthor`，已解码、已排序）
 */
internal data class HistoryItem(
    val bookName: String,
    val author: String,
    val displayAuthor: String,
    val readTimeMs: Long,
    val lastRead: Long,
    val lastChapterTitle: String?,
    val lastChapterIndex: Int,
    val lastChapterPos: Int,
    val coverUrl: String?,
)

/**
 * 时间范围胶囊（Part 3 §3.4① 的 `(全部)(今天)(本周)(更早)`）。
 *
 * 顺序就是胶囊顺序 —— [tabs] 直接喂给 `CapsuleTabRow`。
 */
internal enum class HistoryBucket(val label: String) {
    ALL("全部"),
    TODAY("今天"),
    THIS_WEEK("本周"),
    EARLIER("更早"),
}

/**
 * 分桶规则 —— **只按 `lastRead`**（最后阅读时间戳），不看 `readTime`（累计时长）。
 *
 * 定义写清楚（评审最容易在这里抓到「含糊」）：
 * - `今天`：`lastRead` 的**本地日历日** == 今天
 * - `本周`：不满足上面，且不早于**本周一 00:00**（自然周，ISO 周一为首日）
 * - `更早`：其余，含 `lastRead <= 0`（无时间戳的脏数据）
 *
 * 为什么用自然周而不是「最近 7 天」：胶囊写的是「本周」，字面就是自然周。
 * 用滚动 7 天会让「周一」和「周日」看到的同一批记录落在不同桶里。
 */
internal object HistoryBuckets {

    val tabs: List<HistoryBucket> = listOf(
        HistoryBucket.ALL,
        HistoryBucket.TODAY,
        HistoryBucket.THIS_WEEK,
        HistoryBucket.EARLIER,
    )

    fun of(lastRead: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): HistoryBucket {
        if (lastRead <= 0L) return HistoryBucket.EARLIER
        val date = Instant.ofEpochMilli(lastRead).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        // 时间戳在未来（设备时钟被改过 / 记录来自另一台机器）也算「今天」，
        // 否则它会掉进「本周」甚至「更早」，用户会觉得记录丢了。
        if (!date.isBefore(today)) return HistoryBucket.TODAY
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return if (!date.isBefore(monday)) HistoryBucket.THIS_WEEK else HistoryBucket.EARLIER
    }

    fun filter(
        items: List<HistoryItem>,
        bucket: HistoryBucket,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<HistoryItem> =
        if (bucket == HistoryBucket.ALL) items
        else items.filter { of(it.lastRead, now, zone) == bucket }

    /**
     * 列表排序：**最近读的在前**。
     *
     * 引擎历史页默认按书名排（还有三种排序模式），那是给「翻旧账找人名」用的；
     * 本页是「继续上次阅读」的入口，最近的排前面才有用。
     * 同一时间戳时按书名兜底，保证顺序稳定（否则 LazyColumn 的 key 会跳）。
     */
    fun sorted(items: List<HistoryItem>): List<HistoryItem> =
        items.sortedWith(
            compareByDescending<HistoryItem> { it.lastRead }.thenBy { it.bookName },
        )
}

/**
 * 历史页上所有的**文案**规则。
 *
 * 全部是纯函数、全部吃显式 `now` / `zone` —— 测试里不依赖设备时钟。
 */
internal object HistoryText {

    /**
     * 累计阅读时长。
     *
     * 口径与验收基线一致：`readTime = 4593ms` → **「4.6 秒」**。
     * 分级：不足 1 秒 / 1 位小数的秒 / 整分钟 / 小时+分钟 / 天+小时。
     * 秒级保留 1 位小数而不是取整 —— 只有几分钟阅读的记录取整会变成「0 分钟」，
     * 看起来像没读过。
     */
    fun duration(ms: Long): String {
        if (ms <= 0L) return "0 秒"
        if (ms < 1_000L) return "不足 1 秒"
        val seconds = ms / 1000.0
        if (seconds < 60.0) return String.format(Locale.CHINA, "%.1f 秒", seconds)
        val totalMinutes = ms / 60_000L
        if (totalMinutes < 60L) return "$totalMinutes 分钟"
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        if (hours < 24L) return if (minutes == 0L) "$hours 小时" else "$hours 小时 $minutes 分钟"
        val days = hours / 24L
        val restHours = hours % 24L
        return if (restHours == 0L) "$days 天" else "$days 天 $restHours 小时"
    }

    /**
     * 「最后阅读」的相对时间：`刚刚 / N 分钟前 / N 小时前 / 昨天 / N 天前 / 11月28日`。
     *
     * 超过一周就退化成日期 —— 「37 天前」这种数字对用户没有信息量，日期才对得上记忆。
     */
    fun relative(lastRead: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        if (lastRead <= 0L) return "时间未知"
        val diff = now - lastRead
        // 未来时间戳（时钟回拨）显示「刚刚」，不显示「-3 小时前」
        if (diff < 60_000L) return "刚刚"
        val minutes = diff / 60_000L
        if (minutes < 60L) return "$minutes 分钟前"

        val date = Instant.ofEpochMilli(lastRead).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        if (!date.isBefore(today)) return "${diff / 3_600_000L} 小时前"
        if (date == today.minusDays(1L)) return "昨天"
        val days = ChronoUnit.DAYS.between(date, today)
        if (days in 2L..6L) return "$days 天前"
        return if (date.year == today.year) {
            String.format(Locale.CHINA, "%d月%d日", date.monthValue, date.dayOfMonth)
        } else {
            String.format(Locale.CHINA, "%d年%d月%d日", date.year, date.monthValue, date.dayOfMonth)
        }
    }

    /**
     * 「读到哪」：优先用记录里的章节名快照。
     *
     * 快照是引擎在**移出书架前**存下的（`ReadRecord.lastChapterTitle`），
     * 所以书没了也还看得到读到第几章 —— 这正是 R-LIB-1 要的效果。
     * 没有章节名但有索引 → 用索引+1 兜底；两者都没有 → 明确说「章节未记录」。
     */
    fun chapter(item: HistoryItem): String {
        val title = item.lastChapterTitle?.takeIf { it.isNotBlank() }
        if (title != null) return title
        if (item.lastChapterIndex >= 0) return "第 ${item.lastChapterIndex + 1} 章"
        return "章节未记录"
    }

    /** 第一行副标题：`千幻冰云 · 楔子`。作者为空时显示「佚名」而不是留空。 */
    fun subtitle(item: HistoryItem): String =
        listOf(item.displayAuthor.ifBlank { "佚名" }, chapter(item)).joinToString(" · ")

    /** 第二行：`阅读 4.6 秒 · 3 小时前`。 */
    fun progress(item: HistoryItem, now: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "阅读 ${duration(item.readTimeMs)} · ${relative(item.lastRead, now, zone)}"

    /** 顶栏的汇总：`12 本 · 累计 3 小时 20 分钟`。空列表时返回 `null`（不显示汇总）。 */
    fun summary(items: List<HistoryItem>): String? {
        if (items.isEmpty()) return null
        return "${items.size} 本 · 累计 ${duration(items.sumOf { it.readTimeMs })}"
    }
}
