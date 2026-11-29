package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 加权评分分类器测试（R-CLS-1）。
 *
 * ## 这组测试守的是什么
 * 规格原文：**"don't trust sloppy source tags"**。
 * 实测印证了：`🚬 落宅小说` 这类站的 `kind` 填的是「精品」「推荐」这种运营词，
 * 只用 kind 分类会把大量书扔进 `other`。
 *
 * 所以分类必须综合 **书名（权重3）+ kind（2）+ 简介（1）**。
 */
class BookClassifierTest {

    private val lexicon: StoreLexicon by lazy {
        val f = listOf(
            File("src/main/assets/store/category-lexicon.json"),
            File("app/src/main/assets/store/category-lexicon.json"),
        ).firstOrNull { it.exists() }!!
        StoreLexicon.parse(f.readText())
    }

    private val classifier: BookClassifier by lazy { BookClassifier(lexicon) }

    // ---------- 书名权重最高（3） ----------

    @Test
    fun nameAloneIsEnough() {
        // 书名命中权重 3 ≥ MIN_SCORE(2)，单靠书名就能定类
        val r = classifier.classify(kind = null, name = "《仙逆》")
        assertEquals("wuxia-xianxia", r.categoryId)
        assertTrue("分数应 ≥ MIN_SCORE", r.score >= BookClassifier.MIN_SCORE)
    }

    @Test
    fun nameBeatsWrongKind() {
        // R-CLS-1 的核心：源标签乱标时，书名权重（3）应压过 kind（2）
        val r = classifier.classify(
            kind = "玄幻",              // 源标错了
            name = "都市重生之财阀",
        )
        assertEquals("urban-romance", r.categoryId)
    }

    @Test
    fun mechAndSpaceMapToSciFi() {
        // 规格点名的例子：机甲/星际/末日 → Sci-Fi-Apocalypse
        listOf("机甲战神", "星际争霸", "末日求生").forEach { name ->
            assertEquals(
                "「$name」应归科幻末世",
                "sci-fi-apocalypse",
                classifier.classify(null, name).categoryId,
            )
        }
    }

    // ---------- 简介权重最低（1），单独不够 ----------

    @Test
    fun introAloneIsNotEnough() {
        // 简介命中只有 1 分 < MIN_SCORE(2)，不该定类
        val r = classifier.classify(
            kind = null,
            name = "无名之书",
            intro = "这本书讲了一个修真者的故事",
        )
        assertEquals("other", r.categoryId)
    }

    @Test
    fun introPlusKindIsEnough() {
        // kind(2) + intro(1) = 3 ≥ 2，可以定类
        val r = classifier.classify(
            kind = "仙侠",
            name = "无名之书",
            intro = "一个修真者的故事",
        )
        assertEquals("wuxia-xianxia", r.categoryId)
    }

    // ---------- 运营词 kind 不该误导 ----------

    @Test
    fun marketingKindDoesNotMisclassify() {
        // 实测：落宅小说 等站的 kind 是「精品」「推荐」这种运营词
        listOf("精品", "推荐", "其他", "热门", "").forEach { marketing ->
            val r = classifier.classify(kind = marketing, name = "莫名之书")
            assertEquals("「$marketing」不该产生分类", "other", r.categoryId)
        }
    }

    // ---------- 最长匹配优先（避免重复计数） ----------

    @Test
    fun longestKeywordWins() {
        // 「东方玄幻」同时含「玄幻」；应只算一次 Fantasy，不该溢出到别的类
        val r = classifier.classify(null, "东方玄幻录")
        assertEquals("fantasy", r.categoryId)
    }

    @Test
    fun nestedKeywordIsNotDoubleCounted() {
        // ★ 这条是为了真正测到「消耗」逻辑而写的。
        //
        // 「东方玄幻」既命中「东方玄幻」（长）也命中「玄幻」（短）。
        // 如果不消耗，fantasy 会得 3+3=6 分；
        // 如果正确消耗，「玄幻」那段已被替换成空格，只得 3 分。
        //
        // 为什么必须区分：如果两个不同分类的关键词互相嵌套
        //（例如「都市」和「都市修真」分属两类），
        // 不消耗会让两边的分数都被虚高，排序结果就不可信了。
        val r = classifier.classify(null, "东方玄幻录")
        assertEquals(
            "「东方玄幻」不该被「玄幻」二次计数（说明消耗逻辑失效）",
            3,
            r.scores["fantasy"],
        )
    }

    @Test
    fun compoundGenreScoresBoth() {
        // 「都市修真」是跨类书名 —— 两个词都该得分，按分数高者胜
        val r = classifier.classify(null, "都市修真录")
        // 两个词各得 3 分，撞平；结果必须是这两者之一，不能是 other
        assertTrue(
            "跨类书名不应落到 other，实际=${r.categoryId}",
            r.categoryId == "urban-romance" || r.categoryId == "wuxia-xianxia",
        )
    }

    // ---------- 分数明细（可解释性） ----------

    @Test
    fun resultCarriesScoreBreakdown() {
        val r = classifier.classify(kind = "仙侠", name = "修真世界", intro = "剑仙故事")
        assertTrue("应有 score 明细", r.scores.isNotEmpty())
        assertEquals("wuxia-xianxia", r.categoryId)
        // 分数受**长度系数**影响（1字 1/3、2字 2/3、3字+ 1）：
        //   书名「修真世界」→「修真」2字 → round(3 × 2/3) = 2
        //   kind「仙侠」    →「仙侠」2字 → round(2 × 2/3) = 1
        //   intro「剑仙故事」→「剑仙」2字 → round(1 × 2/3) = 1
        //   合计 = 4
        //
        // 之前是 6（没长度加权时）。4 才是对的：
        // 2 字词的信息量小于 3 字词（「科幻」比「科」可信得多）。
        assertEquals(4, r.scores["wuxia-xianxia"])
    }

    @Test
    fun emptyInputFallsToOther() {
        assertEquals("other", classifier.classify(null, "").categoryId)
        assertEquals("other", classifier.classify("", "   ", null).categoryId)
    }

    // ---------- 权重常量本身 ----------

    @Test
    fun weightsMatchSpec() {
        // R-CLS-1 的三字段权重是设计决定，改了要同步改测试和文档
        assertEquals(3, BookClassifier.WEIGHT_NAME)
        assertEquals(2, BookClassifier.WEIGHT_KIND)
        assertEquals(1, BookClassifier.WEIGHT_INTRO)
        assertEquals(2, BookClassifier.MIN_SCORE)
    }

    // ---------- 长度加权（防止单字词压过合理长词） ----------

    @Test
    fun singleCharKeywordCannotBeatReasonanleTwoCharWord() {
        // 实测踩到的真错误：
        // 《都市神瞳》→ 「都市」(2字,3分) 与「神」(1字,原3分) 撞平，
        // 再被 kind 推一下就归到 fantasy，但它明明是都市。
        //
        // 加长度系数后：「都市」= round(3×2/3) = 2，「神」= round(3×1/3) = 1
        val r = classifier.classify(kind = null, name = "都市神瞳")
        assertEquals("urban-romance", r.categoryId)
    }

    @Test
    fun lengthFactorValues() {
        assertEquals(1.0 / 3.0, BookClassifier.lengthFactor("神"), 1e-9)
        assertEquals(2.0 / 3.0, BookClassifier.lengthFactor("都市"), 1e-9)
        assertEquals(1.0, BookClassifier.lengthFactor("科幻末世"), 1e-9)
    }

    @Test
    fun singleCharLatinTitleStillWorks() {
        // 「1949」这种数字书名不参与关键词匹配，但也不该崩
        val r = classifier.classify(null, "1949")
        assertEquals("other", r.categoryId)
    }

    // ---------- 真实数据（从 3473 本里抽的实际书名） ----------

    @Test
    fun realTitlesFromLiveSources() {
        val cases = mapOf(
            "【现代都市】太阳之路" to "urban-romance",
            "都市神瞳" to "urban-romance",
            "魂行都市之凡心破浪" to "urban-romance",
        )
        cases.forEach { (name, expected) ->
            assertEquals("「$name」应归 $expected", expected, classifier.classify(null, name).categoryId)
        }
    }
}
