package com.ayanami.reader.mods

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 新增三个槽位的校验测试（M2-S1）。
 *
 * ## 这组测试守的是什么
 * MOD 来自第三方，**校验是唯一的防线**：
 * - 坏的 `theme` 颜色 → App 变色或崩
 * - 坏的 `lexicon` 分类 id → 书店分类损坏
 * - 坏的 `purify` 正则 → **每次翻页都抛 PatternSyntaxException**，整本书读不了
 *
 * 第三条最致命 —— 用户会以为「这个 App 坏了」，其实是某个 MOD 塞了个 `"("`。
 */
class ModSlotsExtraTest {

    private fun ok(r: ModSlots.ApplyResult): ModSlots.ApplyResult.Ok {
        assertTrue("应通过校验，实际=${(r as? ModSlots.ApplyResult.Reject)?.reason}", r is ModSlots.ApplyResult.Ok)
        return r as ModSlots.ApplyResult.Ok
    }

    private fun reject(r: ModSlots.ApplyResult): String {
        assertTrue("应被拒绝，实际通过了", r is ModSlots.ApplyResult.Reject)
        return (r as ModSlots.ApplyResult.Reject).reason
    }

    // ---------- theme ----------

    @Test
    fun themeAcceptsValidColors() {
        val r = ok(ModSlots.validateTheme(JSONObject("""{"light":"#FF6750A4"}""")))
        assertEquals("#FF6750A4", r.payload["light"])
    }

    @Test
    fun themeAcceptsMultipleThemes() {
        val r = ok(
            ModSlots.validateTheme(
                JSONObject("""{"light":"#6750A4","dark":"#D0BCFF","night":"#BB86FC"}"""),
            ),
        )
        assertEquals(3, r.payload.size)
    }

    @Test
    fun themeRejectsInvalidColor() {
        val reason = reject(ModSlots.validateTheme(JSONObject("""{"light":"not-a-color"}""")))
        assertTrue("原因应提到颜色", reason.contains("颜色"))
    }

    @Test
    fun themeRejectsEmpty() {
        reject(ModSlots.validateTheme(JSONObject("{}")))
    }

    @Test
    fun themeRejectsUnknownKeyOnly() {
        // 只写了未知 key，等于什么都没给
        reject(ModSlots.validateTheme(JSONObject("""{"purple":"#FF00FF"}""")))
    }

    // ---------- lexicon ----------

    private val knownIds = setOf("fantasy", "urban-romance", "wuxia-xianxia", "other")

    @Test
    fun lexiconAcceptsExtendMode() {
        val r = ok(
            ModSlots.validateLexicon(
                JSONObject("""{"mode":"extend","categories":{"fantasy":["斗气","异火"]}}"""),
                knownIds,
            ),
        )
        assertEquals("extend", r.payload["mode"])
    }

    @Test
    fun lexiconDefaultsToExtendMode() {
        val r = ok(
            ModSlots.validateLexicon(
                JSONObject("""{"categories":{"fantasy":["新词"]}}"""),
                knownIds,
            ),
        )
        assertEquals("extend", r.payload["mode"])
    }

    @Test
    fun lexiconAcceptsReplaceMode() {
        val r = ok(
            ModSlots.validateLexicon(
                JSONObject("""{"mode":"replace","categories":{"fantasy":["只留这个词"]}}"""),
                knownIds,
            ),
        )
        assertEquals("replace", r.payload["mode"])
    }

    @Test
    fun lexiconRejectsUnknownCategory() {
        val reason = reject(
            ModSlots.validateLexicon(
                JSONObject("""{"categories":{"不存在的分类":["词"]}}"""),
                knownIds,
            ),
        )
        assertTrue("原因应提到未知分类", reason.contains("未知分类"))
    }

    @Test
    fun lexiconRejectsBadMode() {
        reject(
            ModSlots.validateLexicon(
                JSONObject("""{"mode":"append","categories":{"fantasy":["词"]}}"""),
                knownIds,
            ),
        )
    }

    @Test
    fun lexiconRejectsEmptyCategories() {
        reject(ModSlots.validateLexicon(JSONObject("""{"categories":{}}"""), knownIds))
    }

    @Test
    fun lexiconRejectsMissingCategories() {
        reject(ModSlots.validateLexicon(JSONObject("""{"mode":"extend"}"""), knownIds))
    }

    // ---------- purify（最要命的一组） ----------

    @Test
    fun purifyAcceptsValidRules() {
        val r = ok(
            ModSlots.validatePurify(
                JSONObject(
                    """{"rules":[{"name":"去广告","pattern":"本章未完.*?请收藏","replacement":""}]}""",
                ),
            ),
        )
        @Suppress("UNCHECKED_CAST")
        val rules = r.payload["rules"] as List<Map<String, String>>
        assertEquals(1, rules.size)
        assertEquals("去广告", rules[0]["name"])
    }

    @Test
    fun purifyRejectsInvalidRegex() {
        // "(" 是经典坏正则 —— 会导致 PatternSyntaxException
        val reason = reject(
            ModSlots.validatePurify(
                JSONObject("""{"rules":[{"pattern":"("}]}"""),
            ),
        )
        assertTrue("原因应提到正则非法，实际=$reason", reason.contains("正则"))
    }

    @Test
    fun purifyRejectsUnbalancedBracket() {
        reject(ModSlots.validatePurify(JSONObject("""{"rules":[{"pattern":"[a-"}]}""")))
    }

    @Test
    fun purifyRejectsMissingPattern() {
        reject(ModSlots.validatePurify(JSONObject("""{"rules":[{"name":"无 pattern"}]}""")))
    }

    @Test
    fun purifyRejectsEmptyRules() {
        reject(ModSlots.validatePurify(JSONObject("""{"rules":[]}""")))
    }

    @Test
    fun purifyRejectsTooManyRules() {
        val many = (1..60).joinToString(",") { """{"pattern":"x$it"}""" }
        val reason = reject(ModSlots.validatePurify(JSONObject("""{"rules":[$many]}""")))
        assertTrue("原因应提到条数，实际=$reason", reason.contains("超过"))
    }

    @Test
    fun purifyRejectsOverlongPattern() {
        val long = "a".repeat(600)
        reject(ModSlots.validatePurify(JSONObject("""{"rules":[{"pattern":"$long"}]}""")))
    }

    @Test
    fun purifyDefaultsNameAndReplacement() {
        val r = ok(ModSlots.validatePurify(JSONObject("""{"rules":[{"pattern":"abc"}]}""")))
        @Suppress("UNCHECKED_CAST")
        val rules = r.payload["rules"] as List<Map<String, String>>
        assertEquals("规则1", rules[0]["name"])
        assertEquals("", rules[0]["replacement"])
    }

    @Test
    fun purifyAcceptsValidComplexRegex() {
        // 复杂但合法的正则不该被误拒
        ok(ModSlots.validatePurify(JSONObject("""{"rules":[{"pattern":"https?://\\S+"}]}""")))
        ok(ModSlots.validatePurify(JSONObject("""{"rules":[{"pattern":"(?:第[一二三四五六七八九十]+章)"}]}""")))
        ok(ModSlots.validatePurify(JSONObject("""{"rules":[{"pattern":"\\d{4}-\\d{2}-\\d{2}"}]}""")))
    }

    // ---------- normalizeColor 边界 ----------

    @Test
    fun normalizeColorHandlesThreeSixEightDigits() {
        // 3 位 / 6 位都补成不透明（alpha=FF），与 Android Color.parseColor 一致：
        // parseColor("#FF0000") 得到的也是不透明红，不是半透明。
        assertEquals("#FFFF0000", ModSlots.normalizeColor("#F00"))
        assertEquals("#FFFF0000", ModSlots.normalizeColor("FF0000"))
        // 8 位带自己的 alpha，原样保留
        assertEquals("#80FF0000", ModSlots.normalizeColor("#80FF0000"))
    }

    @Test
    fun normalizeColorRejectsGarbage() {
        assertEquals(null, ModSlots.normalizeColor(""))
        assertEquals(null, ModSlots.normalizeColor("red"))
        assertEquals(null, ModSlots.normalizeColor("#GGG"))
        assertEquals(null, ModSlots.normalizeColor("#FF00"))
    }
}
