package com.ayanami.reader.feature.store

/**
 * 加权评分分类器（R-CLS-1）。
 *
 * ## 为什么不能只用源给的 `kind`
 * 规格明确写了 **"don't trust sloppy source tags"**。实际数据印证了这点：
 *
 * | 源给的 kind | 真实内容 | 问题 |
 * |---|---|---|
 * | `其他` | 修真小说 | 没标 |
 * | `玄幻` | 都市言情 | 乱标 |
 * | `精品` | 任意 | 这不是分类，是运营标签 |
 *
 * 只用 `kind` 会把大量书扔进 `other`（实测 3473 本里 most 都是 other，
 * 因为 `🚬 落宅小说` 这类站的 kind 字段填的是 `精品`/`推荐` 这种运营词）。
 *
 * ## 三字段加权（R-CLS-1 的「kind + title + intro」）
 *
 * | 字段 | 权重 | 理由 |
 * |---|---|---|
 * | **书名** | 3 | 作者自己起的名，最能代表类型。《仙逆》→ 仙侠 |
 * | **源 kind** | 2 | 人工标注但可能粗糙，比简介可信 |
 * | **简介** | 1 | 最弱 —— 简介里常提到别的类型（"一个都市人穿越到修真界"） |
 *
 * 权重差设成 3:2:1 而不是更极端的比例，因为：
 * - 书名有时很隐晦（《诡秘之主》看不出是奇幻）
 * - kind 虽然粗糙但方向通常对
 * - 简介能补书名和 kind 都漏的情况
 *
 * ## 与 [StoreLexicon] 的关系
 * `StoreLexicon.mainCategoryOf` 是**单字段 contains 匹配**，用于快速路径。
 * 本类做**多字段加权**，是分类的**主实现**。
 * 两者共用同一份 JSON 词典（[StoreLexicon] 提供数据）。
 */
internal class BookClassifier(private val lexicon: StoreLexicon) {

    companion object {
        /** 字段权重（R-CLS-1 的三字段） */
        const val WEIGHT_NAME = 3
        const val WEIGHT_KIND = 2
        const val WEIGHT_INTRO = 1

        /**
         * 判为某一类所需的最低分数。
         *
         * 为什么是 2 而不是 1：
         * 只有简介（权重 1）命中一次就归类太激进 ——
         * 简介里随口提一句「修真界」不该让整本书被归类为仙侠。
         * 至少要「书名命中」或「kind + intro 都命中」。
         */
        const val MIN_SCORE = 2

        /**
         * 关键词长度系数。
         *
         * ## 为什么必须按长度加权
         * 把「神」「龙」「战」「鬼」这种单字当成和「科幻」「都市」等价的关键词，
         * 会出现实测抓到的错误：
         * 《都市神瞳》→ 命中「都市」(3分) 和「神」(3分) 撞平，
         * 再被 kind 一推就归到 fantasy，而它明明是都市。
         *
         * 信息量：1 字 ≈ 1/3，2 字 ≈ 2/3，3 字及以上 = 1。
         * 乘上字段权重后：
         *   1 字词在书名里 = 3 × 1/3 = 1 分（低于 MIN_SCORE，单靠它定不了类）
         *   2 字词在书名里 = 3 × 2/3 = 2 分（刚好够）
         *   3 字词在书名里 = 3 分（强）
         */
        fun lengthFactor(keyword: String): Double = when (keyword.length) {
            0, 1 -> 1.0 / 3.0
            2 -> 2.0 / 3.0
            else -> 1.0
        }
    }

    /** 一次分类的结果，带可解释的分数明细。 */
    internal data class Result(
        val categoryId: String,
        val score: Int,
        /** 各分类的得分（调试/测试用，也便于将来在 UI 上解释「为什么归到这」） */
        val scores: Map<String, Int>,
    ) {
        val label: String get() = categoryId
    }

    /**
     * 给一本书分类。
     *
     * @param kind 源给的分类名（可能为 null / 空 / 运营词）
     * @param name 书名
     * @param intro 简介（可空）
     */
    fun classify(kind: String?, name: String, intro: String? = null): Result {
        val scores = HashMap<String, Int>(8)

        fun add(categoryId: String, weight: Int) {
            if (categoryId == "other") return
            scores[categoryId] = (scores[categoryId] ?: 0) + weight
        }

        // 字段 1：书名（权重 3，最强信号）
        scoreField(lexicon.normalizeKind(name), WEIGHT_NAME, ::add)

        // 字段 2：源 kind（权重 2）
        scoreField(lexicon.normalizeKind(kind), WEIGHT_KIND, ::add)

        // 字段 3：简介（权重 1，最弱）
        scoreField(lexicon.normalizeKind(intro?.take(200)), WEIGHT_INTRO, ::add)

        val best = scores.maxByOrNull { it.value }
        return if (best != null && best.value >= MIN_SCORE) {
            Result(best.key, best.value, scores)
        } else {
            Result("other", best?.value ?: 0, scores)
        }
    }

    /**
     * 在一个字段的文本里找出所有命中的分类，累加权重。
     *
     * ## 为什么用「最长匹配优先」
     * 「东方玄幻」同时包含「玄幻」，「都市修真」包含「都市」和「修真」。
     * 如果每个关键词都独立累加，「都市修真」会同时给 urban-romance 和
     * wuxia-xianxia 加分，最后按分数决胜负 —— 但两个词说的其实是同一本书，
     * 不该让它们互相抵消。
     *
     * 做法：**按关键词长度降序**遍历，命中后把该段文本「消耗掉」
     * （替换成空格），避免短词在长词内部重复计数。
     */
    private fun scoreField(
        text: String,
        weight: Int,
        add: (String, Int) -> Unit,
    ) {
        if (text.isBlank()) return
        var remaining = text

        // 收集所有 (分类, 关键词) 对，按关键词长度降序
        val pairs = lexicon.allKeywordPairs()
            .filter { it.second.isNotBlank() }
            .sortedByDescending { it.second.length }

        for ((categoryId, keyword) in pairs) {
            val kw = lexicon.normalizeKind(keyword)
            if (kw.isEmpty()) continue
            if (remaining.contains(kw)) {
                // 长度系数 × 字段权重，四舍五入到整数分
                val points = kotlin.math.round(weight * BookClassifier.lengthFactor(kw)).toInt()
                if (points > 0) add(categoryId, points)
                // 消耗掉已匹配的片段，避免「玄幻」在「东方玄幻」里二次计数
                remaining = remaining.replace(kw, " ")
            }
        }
    }
}
