package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 分类词典与成人判定测试（R-CLS-1 / R-CLS-2 / R-CLS-3 / R-CLS-5）。
 *
 * ## 这组测试守的是什么
 * R-CLS-3 是**最容易被写错**的一条：
 * `学生/老师/学姐/学妹/同桌/校服/宿舍/妈妈/母亲/姐姐` 这些词
 * **绝不能单独触发 adult**。写错的后果是整个书店全是假 R18 ——
 * 用户开 R18 会被校园小说淹没，关 R18 会看不到正常书。
 */
class StoreLexiconTest {

    private val lexicon: StoreLexicon by lazy {
        val f = listOf(
            File("src/main/assets/store/category-lexicon.json"),
            File("app/src/main/assets/store/category-lexicon.json"),
        ).firstOrNull { it.exists() }
        requireNotNull(f) { "找不到 category-lexicon.json" }
        StoreLexicon.parse(f.readText())
    }

    private fun adult(sourceGroups: String? = null, name: String = "书", intro: String? = null) =
        lexicon.isAdult(sourceGroups, name, intro)

    // ---------- R-CLS-3：这些词绝不单独触发 adult（最重要） ----------

    @Test
    fun campusWordsNeverTriggerAdultAlone() {
        val words = listOf("学生", "老师", "学姐", "学妹", "同桌", "校服", "宿舍")
        words.forEach { w ->
            assertFalse(
                "「$w」不该单独触发 adult（R-CLS-3 明确禁止）",
                adult(name = "我的${w}", intro = "一个关于${w}的故事"),
            )
        }
    }

    @Test
    fun familyWordsNeverTriggerAdultAlone() {
        val words = listOf("妈妈", "母亲", "姐姐")
        words.forEach { w ->
            assertFalse(
                "「$w」不该单独触发 adult（R-CLS-3 明确禁止）",
                adult(name = "${w}的秘密", intro = "讲述${w}的一生"),
            )
        }
    }

    @Test
    fun typicalLightNovelIsNotAdult() {
        // 规格 R-CLS-5 的红/绿测试集第一条：
        // 「light novel with 'senior' → not adult」
        assertFalse(adult(name = "我的学姐是学生会长", intro = "校园日常喜剧"))
    }

    // ---------- R-CLS-2：两条独立路径 ----------

    @Test
    fun r18SourceGroupMakesEverythingAdult() {
        // 路径 1：源本身是纯 R18 站
        assertTrue(adult(sourceGroups = "🔞中文R18", name = "随便什么书名"))
    }

    @Test
    fun multipleGroupsOneIsR18() {
        assertTrue(adult(sourceGroups = "轻小说；🔞中文R18", name = "书"))
    }

    @Test
    fun strongKeywordInTitleTriggersAdult() {
        // 路径 2：高置信度词
        assertTrue(adult(name = "成人小说合集"))
        assertTrue(adult(name = "R18 作品"))
        assertTrue(adult(name = "某书", intro = "这是一本肉文作品"))
    }

    @Test
    fun normalBookIsNotAdult() {
        assertFalse(adult(name = "修真世界", intro = "一个少年的修仙之路"))
        assertFalse(adult(name = "都市重生", intro = "重来一世，我要活得精彩"))
    }

    // ---------- R-CLS-2 的分级评分（强阈值） ----------

    @Test
    fun singleWeakWordDoesNotTriggerAdult() {
        // 「淫」是 tier2（2 分），书名权重 ×2 = 4 ≥ 3 —— 会触发。
        // 但「np」是 tier1（1 分），书名 ×2 = 2 < 3 —— 不该触发。
        assertFalse(
            "「np」单字不该触发 adult（tier1 权重不足）",
            adult(name = "np 故事"),
        )
    }

    @Test
    fun tier3WordAloneTriggersAdult() {
        // tier3 单词即定：书名 3 分 ×2 = 6 ≥ 3
        assertTrue(adult(name = "肉文合集"))
        assertTrue(adult(name = "R18 作品"))
    }

    @Test
    fun introWeakWordsAccumulateButNeedEnough() {
        // 简介里一个 tier2 词只有 2 分 < 3，不够
        assertFalse(adult(name = "普通书名", intro = "有点色情的情节"))
        // 但两个 tier2 词 = 4 分 ≥ 3，够了
        assertTrue(adult(name = "普通书名", intro = "色情又淫荡的故事"))
    }

    @Test
    fun scoreIsExposedForDiagnosis() {
        val (score, hits) = lexicon.adultScore(name = "肉文合集", intro = null)
        assertTrue("书名里的 tier3 词应给出高分", score >= lexicon.adultThreshold())
        assertTrue("应能列出命中细节", hits.any { it.first.contains("肉文") })
    }

    @Test
    fun nameWeighsMoreThanIntro() {
        // ★ 这条是为了真正测到「书名 ×2」而写的。
        //
        // 用 tier1 词（各 1 分）做对照：
        //   - 书名里 2 个 tier1 词：2 × 2 = 4 分 ≥ 3 → 成人
        //   - 简介里 2 个 tier1 词：2 × 1 = 2 分 < 3 → 不是
        //
        // 如果去掉书名 ×2，第一条会掉到 2 分，测试就该红。
        assertTrue(
            "书名里 2 个 tier1 词应够阈值（因为书名权重 ×2）",
            adult(name = "np h 的故事"),
        )
        assertFalse(
            "同样的词放在简介里就不够（简介不加权）",
            adult(name = "普通书名", intro = "np h 的故事"),
        )
    }

    @Test
    fun thresholdIsThree() {
        // R-CLS-2 的 strongThreshold，改了要同步改测试
        assertEquals(3, lexicon.adultThreshold())
    }

    // ---------- R-CLS-3 的子分类（只在 adult 后使用） ----------

    @Test
    fun adultSubCategoryOnlyMatchesWhenAsked() {
        // 这条只在 isAdult 已为 true 时被调用。
        val subs = lexicon.adultSubCategoriesOf("我妈的秘密", "一段往事")
        assertTrue("「妈」应命中 mother-son 子分类", subs.contains("mother-son"))
    }

    @Test
    fun adultSubCategoryCampus() {
        val subs = lexicon.adultSubCategoriesOf("校园往事", "学姐和学妹")
        assertTrue(subs.contains("campus"))
    }

    @Test
    fun adultSubCategoryNoMatchReturnsEmpty() {
        assertEquals(emptyList<String>(), lexicon.adultSubCategoriesOf("无关书名", "无关简介"))
    }

    // ---------- 主分类映射（R-STR-3 的 11 类） ----------

    @Test
    fun realCategoryNamesMapCorrectly() {
        // 至少 20 个真实分类名（规格 C3 要求）
        val cases = mapOf(
            "玄幻" to "fantasy",
            "东方玄幻" to "fantasy",
            "异世界" to "fantasy",
            "仙侠" to "wuxia-xianxia",
            "修真" to "wuxia-xianxia",
            "武侠" to "wuxia-xianxia",
            "洪荒" to "wuxia-xianxia",
            "都市" to "urban-romance",
            "言情" to "urban-romance",
            "校园" to "urban-romance",
            "总裁" to "urban-romance",
            "科幻" to "sci-fi-apocalypse",
            "末世" to "sci-fi-apocalypse",
            "机甲" to "sci-fi-apocalypse",
            "星际" to "sci-fi-apocalypse",
            "悬疑" to "mystery-supernatural",
            "灵异" to "mystery-supernatural",
            "盗墓" to "mystery-supernatural",
            "历史" to "history-military",
            "军事" to "history-military",
            "三国" to "history-military",
            "轻小说" to "light-novel",
            "二次元" to "light-novel",
            "游戏" to "gaming",
            "网游" to "gaming",
            "电竞" to "gaming",
            "同人" to "fan-fiction",
            "综漫" to "fan-fiction",
        )
        assertEquals(28, cases.size)
        cases.forEach { (kind, expected) ->
            assertEquals("「$kind」应映射到 $expected", expected, lexicon.mainCategoryOf(kind))
        }
    }

    @Test
    fun unknownCategoryFallsToOther() {
        // R-CLS-1：未知分类**不许丢**
        assertEquals("other", lexicon.mainCategoryOf("完全不认识的分类"))
        assertEquals("other", lexicon.mainCategoryOf(""))
        assertEquals("other", lexicon.mainCategoryOf(null))
        assertEquals("other", lexicon.mainCategoryOf("   "))
    }

    @Test
    fun allMainCategoriesInStableOrder() {
        val ids = lexicon.allMainCategories().map { it.id }
        assertEquals(StoreLexicon.MAIN_ORDER, ids)
        assertEquals(10, ids.size)   // 10 个具体分类 + UI 层的 All
    }

    @Test
    fun labelLookup() {
        assertEquals("玄幻", lexicon.labelOf("fantasy"))
        assertEquals("其他", lexicon.labelOf("nonexistent"))
    }

    // ---------- 归一化 ----------

    @Test
    fun normalizeKindHandlesFullWidthAndSeparators() {
        assertEquals("玄幻 东方", lexicon.normalizeKind("玄幻·东方"))
        assertEquals("a b", lexicon.normalizeKind("a、b"))
        assertEquals("", lexicon.normalizeKind(null))
    }

    // ---------- 降级 ----------

    @Test
    fun degradedLexiconNeverJudgesAdult() {
        // 词典坏掉时，宁可不判 R18，也不能误判
        val d = StoreLexicon.degraded()
        assertFalse(d.isAdult("🔞中文R18", "成人小说", "肉文"))
        assertEquals("other", d.mainCategoryOf("玄幻"))
        assertTrue(d.allMainCategories().isEmpty())
    }

    @Test
    fun malformedJsonFallsBackToDegraded() {
        val bad = StoreLexicon.parse("{ this is not json")
        assertEquals("other", bad.mainCategoryOf("玄幻"))
        assertFalse(bad.isAdult("🔞中文R18", "成人", null))
    }
}
