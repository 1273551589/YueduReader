package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

/**
 * 时间解析测试（R-STR-6）。
 *
 * ## 为什么这组测试必须写得很细
 * 规格点名的格式有 8 种，而 `SimpleDateFormat` 在 `isLenient=false` 下
 * 对短字符串的行为很容易出错（比如用 `yyyy-MM-dd` 的格式去 parse `"11-29"`
 * 会当成「2025 年 11 月 29 日」而不是报错）。
 *
 * 排序功能一旦时间解析错，用户会看到「最近更新的排最后」这种明显 bug。
 */
class StoreTimeParserTest {

    /** 用一个固定的「现在」避免测试依赖真实时钟：2026-11-29 21:00:00 */
    private val now: Long = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.NOVEMBER, 29, 21, 0, 0)
    }.timeInMillis

    private fun parse(s: String?) = StoreTimeParser.parse(s, now)

    /**
     * 构造期望时间戳。
     *
     * ⚠️ **必须先 clear()**：`Calendar.getInstance()` 带着当前日期（含 29 号），
     * 直接 `set(MONTH, 1)` 之后 Calendar 会按「1 月 29 日」重算，
     * 再 `set(DAY_OF_MONTH, 30)` 才正确 —— 但如果顺序反过来
     * （先设 30 号再设月份），2 月 30 日这种不存在的日期会被宽松滚动。
     * `clear()` 把时间归零到 epoch，所有字段从确定状态开始。
     */
    private fun at(year: Int, month: Int, day: Int, hour: Int = 0, minute: Int = 0): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }.timeInMillis

    // ---------- 绝对日期 ----------

    @Test
    fun parsesFullDateTime() {
        assertEquals(at(2026, 11, 29, 16, 0), parse("2026-11-29 16:00"))
    }

    @Test
    fun parsesFullDateTimeWithSeconds() {
        assertEquals(at(2026, 11, 29, 16, 0), parse("2026-11-29 16:00:00"))
    }

    @Test
    fun parsesDateOnly() {
        assertEquals(at(2026, 11, 29), parse("2026-11-29"))
    }

    @Test
    fun parsesSlashSeparator() {
        assertEquals(at(2026, 11, 29), parse("2026/11/29"))
        assertEquals(at(2026, 11, 29, 16, 0), parse("2026/11/29 16:00"))
    }

    @Test
    fun parsesChineseYearMonthDay() {
        assertEquals(at(2026, 11, 29), parse("2026年11月29日"))
    }

    @Test
    fun parsesMonthDayOnlyAssumesThisYear() {
        // 规格要求的 `MM-dd HH:mm`
        assertEquals(at(2026, 11, 29, 16, 0), parse("11-29 16:00"))
        assertEquals(at(2026, 11, 28), parse("11-28"))
    }

    @Test
    fun parsesChineseMonthDay() {
        assertEquals(at(2026, 11, 28), parse("11月28日"))
    }

    @Test
    fun monthDayInFutureMeansLastYear() {
        // 今天是 11-29；「12-25」不可能是今年的（还没到），应是去年
        val v = parse("12-25")
        assertTrue("未来的月日应回退到去年，实际=${v}", v < now)
        assertEquals(at(2025, 12, 25), v)
    }

    // ---------- 相对时间 ----------

    @Test
    fun parsesMinutesAgo() {
        assertEquals(now - 3 * 60_000, parse("3分钟前"))
        assertEquals(now - 3 * 60_000, parse("3 分钟前"))
    }

    @Test
    fun parsesHoursAgo() {
        assertEquals(now - 5 * 3_600_000, parse("5小时前"))
        assertEquals(now - 2 * 3_600_000, parse("2时前"))
    }

    @Test
    fun parsesDaysAgo() {
        assertEquals(now - 2 * 24 * 3_600_000, parse("2天前"))
    }

    @Test
    fun parsesWeeksMonthsYearsAgo() {
        // ⚠️ 必须用 Long 字面量：`30 * 24 * 3_600_000` = 2,592,000,000
        // 超过 Int.MAX_VALUE（2,147,483,647）会溢出成负数。
        // 这是测试自己踩的坑，不是生产代码的问题 —— 生产代码里
        // `n * 30 * DAY` 的 n 是 Long，会自动提升。
        assertEquals(now - 7L * 24 * 3_600_000, parse("1周前"))
        assertEquals(now - 30L * 24 * 3_600_000, parse("1月前"))
        assertEquals(now - 365L * 24 * 3_600_000, parse("1年前"))
    }

    // ---------- 今天 / 昨天 / 前天 ----------

    @Test
    fun parsesTodayWithTime() {
        assertEquals(at(2026, 11, 29, 16, 0), parse("今天 16:00"))
        assertEquals(at(2026, 11, 29, 8, 30), parse("今天08:30"))
    }

    @Test
    fun parsesTodayWithoutTime() {
        assertEquals(at(2026, 11, 29), parse("今天"))
    }

    @Test
    fun parsesYesterday() {
        assertEquals(at(2026, 11, 28), parse("昨天"))
        assertEquals(at(2026, 11, 28, 16, 0), parse("昨天 16:00"))
    }

    @Test
    fun parsesDayBeforeYesterday() {
        assertEquals(at(2026, 11, 27), parse("前天"))
    }

    @Test
    fun parsesJustNow() {
        assertEquals(now, parse("刚刚"))
    }

    // ---------- 时间戳 ----------

    @Test
    fun parsesSecondTimestamp() {
        assertEquals(1712345678000L, parse("1712345678"))
    }

    @Test
    fun parsesMilliTimestamp() {
        assertEquals(1712345678901L, parse("1712345678901"))
    }

    // ---------- 无法解析 → 0（排序时排最后） ----------

    @Test
    fun unparsableReturnsZero() {
        assertEquals(0L, parse(null))
        assertEquals(0L, parse(""))
        assertEquals(0L, parse("   "))
        assertEquals(0L, parse("未知"))
        assertEquals(0L, parse("连载中"))
        assertEquals(0L, parse("——"))
    }

    @Test
    fun invalidDateDoesNotCrash() {
        // 2月30日不存在
        assertEquals(0L, parse("2026-02-30"))
        // 13 月
        assertEquals(0L, parse("2026-13-01"))
    }

    // ---------- 字数解析 ----------

    @Test
    fun parsesWordCountWithWan() {
        assertEquals(125000, StoreTimeParser.parseWordCount("12.5万字"))
        assertEquals(10000, StoreTimeParser.parseWordCount("1万"))
    }

    @Test
    fun parsesPlainWordCount() {
        assertEquals(3500, StoreTimeParser.parseWordCount("3500字"))
        assertEquals(3500, StoreTimeParser.parseWordCount("3500"))
    }

    @Test
    fun parsesQianAndK() {
        assertEquals(1000, StoreTimeParser.parseWordCount("1千字"))
        assertEquals(1000, StoreTimeParser.parseWordCount("1k"))
    }

    @Test
    fun unknownWordCountReturnsMinusOne() {
        // -1 表示「未知」，排序时排最后
        assertEquals(-1, StoreTimeParser.parseWordCount(null))
        assertEquals(-1, StoreTimeParser.parseWordCount(""))
        assertEquals(-1, StoreTimeParser.parseWordCount("连载中"))
    }
}
