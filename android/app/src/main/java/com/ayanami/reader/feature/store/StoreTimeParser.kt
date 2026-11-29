package com.ayanami.reader.feature.store

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 时间解析（R-STR-6）。
 *
 * ## 为什么必须自己写
 * 引擎只有「时间戳 → 文字」（`StringUtils.timeFormat`），**没有反向**。
 * 而且 `BookList.getSearchItem` 的参数里**没有 `ruleUpdateTime`** ——
 * `SearchBook.time` 存的是 `System.currentTimeMillis()`（抓取时刻），
 * 不是源给的更新时间。
 *
 * 所以要「按最近更新排序」，必须自己从源的原始文本解析。
 *
 * ## 要处理的格式（规格 R-STR-6 点名的）
 * | 输入 | 解析结果 |
 * |---|---|
 * | `2026-11-29 16:00` | 该时刻 |
 * | `11-29 16:00` | 今年的该时刻 |
 * | `今天 16:00` / `今天` | 今天 |
 * | `昨天 16:00` / `昨天` | 昨天 |
 * | `3分钟前` / `5小时前` / `2天前` | 相对当前 |
 * | `1712345678`（10位时间戳） | 秒级 |
 * | `1712345678901`（13位） | 毫秒级 |
 * | `2026/11/29` | 兼容斜杠 |
 * | `11月29日` | 中文日期 |
 *
 * ## 解析不出来时返回什么
 * **返回 0 而不是当前时间**。
 * 理由：排序时「未知时间」应该排最后，而不是混在「刚刚更新」里。
 */
internal object StoreTimeParser {

    /** 一天毫秒数 */
    private const val DAY = 24L * 60 * 60 * 1000

    private val patterns = listOf(
        "yyyy-MM-dd HH:mm:ss" to 19,
        "yyyy-MM-dd HH:mm" to 16,
        "yyyy-MM-dd" to 10,
        "yyyy/MM/dd HH:mm:ss" to 19,
        "yyyy/MM/dd HH:mm" to 16,
        "yyyy/MM/dd" to 10,
        "yyyy年MM月dd日 HH:mm" to 0,
        "yyyy年MM月dd日" to 0,
        "MM-dd HH:mm" to 0,
        "MM-dd" to 0,
        "MM月dd日 HH:mm" to 0,
        "MM月dd日" to 0,
        "MM/dd" to 0,
    )

    private val relativePattern = Regex("""(\d+)\s*(秒|分钟|分|小时|时|天|周|月|年)\s*前""")
    private val cnMonthDayPattern = Regex("""(\d{1,2})\s*月\s*(\d{1,2})\s*日""")

    /**
     * 把源给的时间文本解析成毫秒时间戳。
     *
     * @param now 当前时刻（测试可注入，避免依赖真实时间）
     * @return 时间戳；无法解析返回 **0**
     */
    fun parse(raw: String?, now: Long = System.currentTimeMillis()): Long {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return 0

        // 1) 纯数字 → 时间戳
        parseTimestamp(text)?.let { return it }

        // 2) 相对时间：3分钟前 / 2天前
        relativePattern.find(text)?.let { m ->
            val n = m.groupValues[1].toLongOrNull() ?: return@let
            return when (m.groupValues[2]) {
                "秒" -> now - n * 1000
                "分钟", "分" -> now - n * 60_000
                "小时", "时" -> now - n * 3_600_000
                "天" -> now - n * DAY
                "周" -> now - n * 7 * DAY
                "月" -> now - n * 30 * DAY
                "年" -> now - n * 365 * DAY
                else -> 0
            }
        }

        // 3) 今天 / 昨天 / 前天（可能带时间）
        //
        // parseWithDay 返回 null 表示「认出了今天/昨天，但后面的时间抽取失败」，
        // 此时退化成「那一天的 00:00」，而不是整体失败 —— 因为
        // 「昨天」本身已经给了足够的信息做排序。
        when {
            text.startsWith("今天") -> return parseWithDay(text, now, 0) ?: startOfDay(now, 0)
            text.startsWith("昨天") -> return parseWithDay(text, now, -1) ?: startOfDay(now, -1)
            text.startsWith("前天") -> return parseWithDay(text, now, -2) ?: startOfDay(now, -2)
            text.startsWith("刚刚") || text.contains("刚才") -> return now
        }

        // 4) 绝对日期
        parseAbsolute(text, now)?.let { return it }

        return 0
    }

    /** 纯数字：10 位当秒，13 位当毫秒。 */
    private fun parseTimestamp(text: String): Long? {
        if (!text.all { it.isDigit() }) return null
        val v = text.toLongOrNull() ?: return null
        return when (text.length) {
            10 -> v * 1000          // 秒级
            13 -> v                 // 毫秒级
            else -> null
        }
    }

    /** `今天 16:00` / `昨天 08:30`。 */
    private fun parseWithDay(text: String, now: Long, dayOffset: Int): Long? {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, dayOffset)
        }
        val hm = parseHourMinute(text) ?: return null
        cal.set(Calendar.HOUR_OF_DAY, hm.first)
        cal.set(Calendar.MINUTE, hm.second)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /** 某天的 00:00。 */
    private fun startOfDay(now: Long, dayOffset: Int): Long =
        Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, dayOffset)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    /** 从文本里抽 `16:00` 这样的时间。 */
    private fun parseHourMinute(text: String): Pair<Int, Int>? {
        val m = Regex("""(\d{1,2}):(\d{2})""").find(text) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = m.groupValues[2].toIntOrNull() ?: return null
        if (h !in 0..23 || min !in 0..59) return null
        return h to min
    }

    /** 绝对日期（含「11月29日」这种没年份的，按今年算）。 */
    private fun parseAbsolute(text: String, now: Long): Long? {
        // 4a) 标准格式
        for ((pattern, exactLen) in patterns) {
            val candidate = if (exactLen > 0) {
                // 有些源会在日期后面加「更新」等字，取前 exactLen 个字符试试
                if (text.length >= exactLen) text.substring(0, exactLen) else text
            } else {
                text
            }
            val fmt = SimpleDateFormat(pattern, Locale.CHINA).apply {
                isLenient = false
            }
            runCatching {
                // 补全缺失的字段：只有 MM-dd 时要用今年
                val parsed = fmt.parse(candidate) ?: return@runCatching null
                val cal = Calendar.getInstance().apply {
                    timeInMillis = now
                    time = parsed
                }
                // 只有月日的格式，年份会是 1970 —— 补成今年
                if (!pattern.contains("yyyy") && !pattern.contains("yy")) {
                    cal.set(Calendar.YEAR, Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR))
                    // 如果解析结果比现在还晚（如 12-31 而今天 11-29），说明是去年
                    if (cal.timeInMillis > now + DAY) {
                        cal.add(Calendar.YEAR, -1)
                    }
                }
                if (pattern.contains("HH")) {
                    // 有具体时间
                } else {
                    cal.set(Calendar.HOUR_OF_DAY, 0)
                    cal.set(Calendar.MINUTE, 0)
                }
                cal.timeInMillis
            }.getOrNull()?.let { return it }
        }

        // 4b) 中文月日（正则兜底，防止格式串里空格不一致）
        cnMonthDayPattern.find(text)?.let { m ->
            val month = m.groupValues[1].toIntOrNull() ?: return@let
            val day = m.groupValues[2].toIntOrNull() ?: return@let
            if (month !in 1..12 || day !in 1..31) return@let
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.MONTH, month - 1)
                set(Calendar.DAY_OF_MONTH, day)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            if (cal.timeInMillis > now + DAY) cal.add(Calendar.YEAR, -1)
            return cal.timeInMillis
        }

        return null
    }

    /**
     * 字数解析：`"12.5万字"` → 125000，`"3500字"` → 3500。
     *
     * @return 字数；无法解析返回 **-1**（排序时「未知」排最后）
     */
    fun parseWordCount(raw: String?): Int {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return -1
        val numMatch = Regex("""(\d+(?:\.\d+)?)""").find(text) ?: return -1
        val num = numMatch.groupValues[1].toDoubleOrNull() ?: return -1
        val multiplier = when {
            text.contains("万") -> 10_000.0
            text.contains("千") -> 1_000.0
            text.contains("k", true) -> 1_000.0
            else -> 1.0
        }
        val v = num * multiplier
        return if (v <= 0 || v > Int.MAX_VALUE) -1 else v.toInt()
    }
}
