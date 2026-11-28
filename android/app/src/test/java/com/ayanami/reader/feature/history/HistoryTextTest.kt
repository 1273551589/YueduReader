package com.ayanami.reader.feature.history

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 历史页纯函数测试（M0-S6b 的 C8 要求）。
 *
 * 覆盖两类：
 * 1. [HistoryBuckets] —— 时间分桶（今天 / 本周 / 更早）
 * 2. [HistoryText] —— 时长与相对时间的文案
 *
 * 这些函数不碰 Room、不碰 Android，可以在 JVM 单测里直接跑。
 */
class HistoryTextTest {

    private val zone = ZoneId.of("Asia/Shanghai")

    /** 造一个本地时间戳（毫秒）。 */
    private fun at(y: Int, mo: Int, d: Int, h: Int = 12, mi: Int = 0): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    // ---------- 分桶 ----------

    @Test
    fun todayIsToday() {
        val now = at(2026, 11, 28, 11, 0)      // 周六
        val read = at(2026, 11, 28, 9, 0)
        assertEquals(HistoryBucket.TODAY, HistoryBuckets.of(read, now, zone))
    }

    @Test
    fun earlierThisWeekIsThisWeek() {
        // 2026-11-28 是周六，本周一是 11-23
        val now = at(2026, 11, 28, 11, 0)
        val read = at(2026, 11, 25, 20, 0)     // 周三
        assertEquals(HistoryBucket.THIS_WEEK, HistoryBuckets.of(read, now, zone))
    }

    @Test
    fun lastWeekIsEarlier() {
        val now = at(2026, 11, 28, 11, 0)
        val read = at(2026, 11, 20, 20, 0)     // 上周五
        assertEquals(HistoryBucket.EARLIER, HistoryBuckets.of(read, now, zone))
    }

    @Test
    fun mondayBelongsToThisWeek() {
        // 边界：周一 00:00 应算本周，不能因「差一天」掉到更早
        val now = at(2026, 11, 28, 11, 0)
        val monday = at(2026, 11, 23, 0, 0)
        assertEquals(HistoryBucket.THIS_WEEK, HistoryBuckets.of(monday, now, zone))
    }

    @Test
    fun futureTimestampCountsAsToday() {
        // 设备时钟被改过 / 记录来自另一台机器：不能让记录「消失」到更早
        val now = at(2026, 11, 28, 11, 0)
        val future = at(2026, 11, 30, 11, 0)
        assertEquals(HistoryBucket.TODAY, HistoryBuckets.of(future, now, zone))
    }

    @Test
    fun zeroTimestampIsEarlier() {
        // lastRead=0 是「从未读过」的哨兵值，不该算今天
        val now = at(2026, 11, 28, 11, 0)
        assertEquals(HistoryBucket.EARLIER, HistoryBuckets.of(0L, now, zone))
    }

    @Test
    fun bucketTabsOrderIsFixed() {
        assertEquals(
            listOf("全部", "今天", "本周", "更早"),
            HistoryBuckets.tabs.map { it.label },
        )
    }

    // ---------- 时长文案 ----------

    @Test
    fun durationUnderOneSecond() {
        assertEquals("不足 1 秒", HistoryText.duration(300))
        assertEquals("0 秒", HistoryText.duration(0))
        assertEquals("0 秒", HistoryText.duration(-5))
    }

    @Test
    fun durationInSeconds() {
        // 真实设备记录：readTime = 4593ms → 4.6 秒
        assertEquals("4.6 秒", HistoryText.duration(4_593))
    }

    @Test
    fun durationInMinutesAndHours() {
        assertEquals("2 分钟", HistoryText.duration(120_000))
        assertEquals("1 小时", HistoryText.duration(3_600_000))
        assertEquals("1 小时 30 分钟", HistoryText.duration(5_400_000))
        assertEquals("2 天", HistoryText.duration(2 * 86_400_000L))
        assertEquals("2 天 3 小时", HistoryText.duration(2 * 86_400_000L + 3 * 3_600_000L))
    }

    // ---------- 相对时间 ----------

    @Test
    fun relativeWithinMinute() {
        val now = at(2026, 11, 28, 11, 0)
        assertEquals("刚刚", HistoryText.relative(now - 30_000, now, zone))
    }

    @Test
    fun relativeInMinutesAndHours() {
        val now = at(2026, 11, 28, 11, 0)
        assertEquals("5 分钟前", HistoryText.relative(now - 5 * 60_000, now, zone))
        assertEquals("3 小时前", HistoryText.relative(now - 3 * 3_600_000, now, zone))
    }

    @Test
    fun relativeUnknownWhenZero() {
        assertEquals("时间未知", HistoryText.relative(0L, at(2026, 11, 28), zone))
    }

    // ---------- 排序 ----------

    @Test
    fun sortedPutsMostRecentFirst() {
        val items = listOf(
            HistoryItem(
                bookName = "旧书", author = "", displayAuthor = "",
                readTimeMs = 0, lastRead = at(2026, 11, 20), lastChapterTitle = null,
                lastChapterIndex = 0, lastChapterPos = 0, coverUrl = null,
            ),
            HistoryItem(
                bookName = "新书", author = "", displayAuthor = "",
                readTimeMs = 0, lastRead = at(2026, 11, 28), lastChapterTitle = null,
                lastChapterIndex = 0, lastChapterPos = 0, coverUrl = null,
            ),
        )
        assertEquals(listOf("新书", "旧书"), HistoryBuckets.sorted(items).map { it.bookName })
    }
}
