package com.ayanami.reader.feature.source

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 五桶映射测试（M0-S8 的 C6 要求）。
 *
 * ## 为什么这层必须严测
 * 引擎只给 4 个状态，规格要 5 桶 —— 中间的映射**是我自己的判断逻辑**，
 * 不是引擎给的。判错的表现是台账数字全错（M0-S3c 就出过「5 类假阳性」）。
 *
 * ## 判据来自设备实测（44 源校验后的真实 detail）
 * ```
 * 搜索失效 | 校验失败:搜索失效 | // Error: 搜索失效
 * 发现失效
 * 搜索目录失效, 发现目录失效
 * No results for path: $['body']['bookInfo']   ← 这条被引擎算作「网站失效」
 * ```
 */
class SourceBucketsTest {

    // ---------- 引擎四个状态 ----------

    @Test
    fun passedIsReadable() {
        assertEquals(SourceBucket.READABLE, SourceBuckets.of("PASSED", ""))
        assertFalse("可读不算失败", SourceBucket.READABLE.isFailure)
    }

    @Test
    fun needsCheckIsUncheckedNeverAFailureBucket() {
        // 「还没查」不是「查了失败」—— 混进任何失败桶都会让台账看起来全挂
        val b = SourceBuckets.of("NEEDS_CHECK", "")
        assertEquals(SourceBucket.UNCHECKED, b)
        assertFalse("未校验不算失败", b.isFailure)
    }

    @Test
    fun uncheckableIsItsOwnBucket() {
        assertEquals(SourceBucket.UNCHECKABLE, SourceBuckets.of("UNCHECKABLE", ""))
        assertFalse(SourceBucket.UNCHECKABLE.isFailure)
    }

    @Test
    fun unknownStatusFallsBackToUncheckedNotReadable() {
        // 引擎将来加新状态 → 不能崩，更不能假装可读
        assertEquals(SourceBucket.UNCHECKED, SourceBuckets.of("SOME_NEW_STATUS", ""))
        assertEquals(SourceBucket.UNCHECKED, SourceBuckets.of("", ""))
    }

    // ---------- FAILED 的细分（本步核心） ----------

    @Test
    fun searchFailureIsRuleParseNotSiteDead() {
        // 站是活的，规则没匹配到 —— 处置是「改规则」，不是「换站」
        val b = SourceBuckets.of("FAILED", "搜索失效 | 校验失败:搜索失效 | // Error: 搜索失效")
        assertEquals(SourceBucket.RULE_PARSE_FAILURE, b)
        assertTrue(b.isFailure)
    }

    @Test
    fun discoverFailureIsRuleParse() {
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "发现失效 | 校验失败:发现失效"),
        )
    }

    @Test
    fun tocFailureIsRuleParse() {
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "搜索目录失效, 发现目录失效 | 校验失败:搜索目录失效"),
        )
    }

    @Test
    fun webViewTakesPriority() {
        // 即使同时提到规则，引擎明确说 webView 就要归 webView（处置完全不同）
        assertEquals(
            SourceBucket.NEEDS_WEBVIEW,
            SourceBuckets.of("FAILED", "需要 webView 渲染 | 搜索失效"),
        )
    }

    @Test
    fun packagesTakesPriorityOverRules() {
        assertEquals(
            SourceBucket.NEEDS_PACKAGES,
            SourceBuckets.of("FAILED", "需要 Packages.java.net | ruleToc 为空"),
        )
    }

    @Test
    fun networkFailureIsSiteDead() {
        assertEquals(
            SourceBucket.SITE_DEAD,
            SourceBuckets.of("FAILED", "connect timeout after 30000ms"),
        )
        assertEquals(
            SourceBucket.SITE_DEAD,
            SourceBuckets.of("FAILED", "DNS 解析失败"),
        )
        assertEquals(
            SourceBucket.SITE_DEAD,
            SourceBuckets.of("FAILED", "HTTP 503"),
        )
    }

    @Test
    fun ruleFieldNamesAreRuleParse() {
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "ruleToc.chapterList 为空"),
        )
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "ruleSearch.bookList 解析为空"),
        )
    }

    @Test
    fun mixedFailurePrefersRuleParse() {
        // 口径锁死：**规则侧关键词先判**。
        //
        // 为什么是规则优先而不是站点优先：
        // 引擎的 detail 是「具体失效组名」在前、「附加说明」在后
        // （实测：`搜索失效 | 校验失败:搜索失效 | // Error: 搜索失效`）。
        // 组名是硬事实（哪个阶段挂了），附加说明可能是噪音。
        // 而「DNS 解析失败」那条靠**先判 dns 关键词**解决，不靠调换整块顺序。
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "搜索失效 | connect timeout"),
        )
    }

    @Test
    fun otherEngineFailureGroupsAreMapped() {
        // 审核指出的盲区：这些组名引擎会产出，但第一版没映射
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "js失效"),
        )
        assertEquals(
            SourceBucket.RULE_PARSE_FAILURE,
            SourceBuckets.of("FAILED", "搜索正文失效"),
        )
        assertEquals(
            SourceBucket.SITE_DEAD,
            SourceBuckets.of("FAILED", "域名失效"),
        )
    }

    @Test
    fun dnsParseFailureIsSiteDeadNotRuleParse() {
        // 「DNS 解析失败」含「解析」—— 站点侧必须先判，否则会被错杀
        assertEquals(SourceBucket.SITE_DEAD, SourceBuckets.of("FAILED", "DNS 解析失败"))
    }

    @Test
    fun emptyDetailIsUncheckableNotSiteDead() {
        // 引擎对 PASSED 才清空 detail；FAILED 却空 detail 是内部问题，
        // 不能猜成「站点挂了」
        assertEquals(SourceBucket.UNCHECKABLE, SourceBuckets.of("FAILED", ""))
        assertEquals(SourceBucket.UNCHECKABLE, SourceBuckets.of("FAILED", "   "))
    }

    @Test
    fun unrecognizedDetailIsUncheckable() {
        // 认不出就说不认识，不瞎猜
        assertEquals(
            SourceBucket.UNCHECKABLE,
            SourceBuckets.of("FAILED", "某个我还没见过的失败原因"),
        )
    }

    // ---------- 汇总 ----------

    @Test
    fun summarizeCountsAndFormats() {
        val statuses = listOf(
            "PASSED" to "",
            "PASSED" to "",
            "FAILED" to "搜索失效",
            "FAILED" to "connect timeout",
            "NEEDS_CHECK" to "",
        )
        val s = SourceBuckets.summarize(statuses)
        assertEquals(5, s.total)
        assertEquals(2, s.count(SourceBucket.READABLE))
        assertEquals(1, s.count(SourceBucket.RULE_PARSE_FAILURE))
        assertEquals(1, s.count(SourceBucket.SITE_DEAD))
        assertEquals(1, s.count(SourceBucket.UNCHECKED))
        // 未校验出现在汇总里（不能藏起来）
        assertTrue(s.format().contains("未校验"))
    }

    @Test
    fun summarizeOnEmptyListIsSafe() {
        val s = SourceBuckets.summarize(emptyList())
        assertEquals(0, s.total)
        assertEquals("", s.format())
    }

    @Test
    fun failureBucketsAreExactlyFour() {
        // 规格的五桶里，失败类正好 4 个（可读 + 4 失败 = 5 桶）
        val failures = SourceBucket.entries.filter { it.isFailure }
        assertEquals(4, failures.size)
        assertEquals(
            setOf(
                SourceBucket.NEEDS_WEBVIEW,
                SourceBucket.NEEDS_PACKAGES,
                SourceBucket.RULE_PARSE_FAILURE,
                SourceBucket.SITE_DEAD,
            ),
            failures.toSet(),
        )
    }
}
