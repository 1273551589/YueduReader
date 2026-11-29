package com.ayanami.reader.feature.store

/**
 * 跨源去重合并（R-STR-2）。
 *
 * 同一本书在多个源上都有 → 合成一条卡片，显示「From: 源A +2」，
 * 元数据从兄弟源补齐（一个源没封面就用另一个的）。
 */
internal object StoreBookMerger {

    /** 一条「某源上的这本书」。 */
    internal data class FromSource(
        val sourceUrl: String,
        val sourceName: String,
        val bookUrl: String,
        val latestChapterTitle: String?,
        val latestChapterTime: Long,
    )

    /** 合并后的书（书店卡片的数据）。 */
    internal data class StoreBook(
        val name: String,
        val author: String,
        /** 源给的原始分类（可能不靠谱，最终展示用 [mainCategory]） */
        val rawKind: String?,
        val mainCategory: String,
        val intro: String?,
        val coverUrl: String?,
        val wordCount: String?,
        val sources: List<FromSource>,
        val isAdult: Boolean,
        val adultSubCategories: List<String>,
    ) {
        val primary: FromSource get() = sources.first()
        /** 除主源外还有几个源（R-STR-2 的「+N」） */
        val extraSourceCount: Int get() = (sources.size - 1).coerceAtLeast(0)
    }

    /** 合并的输入：来自某个源的一条 [io.legado.app.data.entities.SearchBook]。 */
    internal data class Raw(
        val name: String,
        val author: String,
        val rawKind: String?,
        val intro: String?,
        val coverUrl: String?,
        val wordCount: String?,
        val latestChapterTitle: String?,
        val latestChapterTime: Long,
        val sourceUrl: String,
        val sourceName: String,
        val bookUrl: String,
        val sourceGroups: String?,
    )

    /**
     * 归一化书名 / 作者，用于判「是不是同一本」。
     *
     * ## 为什么不能直接比字符串
     * 不同源的书名写法差异很大：
     * - `《修真》` vs `修真`（书名号）
     * - `修真（全本）` vs `修真(全本)`（全角括号）
     * - `修真 ` vs `修真`（尾随空格）
     * - `修真·第一部` vs `修真 第一部`（间隔号）
     *
     * 不归一化 → 同一本书被拆成 5 张卡片，去重完全失效。
     */
    fun normalizeForIdentity(s: String?): String {
        if (s.isNullOrBlank()) return ""
        return s
            // 书名号 / 引号
            .replace("《", "").replace("》", "")
            .replace("「", "").replace("」", "")
            .replace("『", "").replace("』", "")
            // 全角 → 半角（括号与常见标点）
            .replace('（', '(').replace('）', ')')
            .replace('【', '[').replace('】', ']')
            .replace('·', ' ').replace('・', ' ')
            // 全角空格
            .replace('\u3000', ' ')
            // 折叠连续空白
            .replace(Regex("\\s+"), " ")
            .trim()
            .lowercase()
    }

    /** 去重键：归一化后的 `name|author`。 */
    fun identityKey(name: String?, author: String?): String {
        val n = normalizeForIdentity(name)
        val a = normalizeForIdentity(author)
        return "$n|$a"
    }

    /**
     * 把来自多个源的原始条目合并成书店卡片。
     *
     * @param raws 所有源的所有条目（顺序决定了主源 —— **先到先得**）
     * @param lexicon 分类词典
     * @param r18Enabled R18 开关。**off 时成人书直接丢弃**（R-CLS-4：不许泄露）
     */
    fun merge(
        raws: List<Raw>,
        lexicon: StoreLexicon,
        r18Enabled: Boolean,
    ): List<StoreBook> {
        val order = LinkedHashMap<String, MutableList<Raw>>()
        raws.forEach { raw ->
            val key = identityKey(raw.name, raw.author)
            if (key == "|") return@forEach   // 书名和作者都空 —— 拿不出有意义的卡
            order.getOrPut(key) { mutableListOf() }.add(raw)
        }

        val out = ArrayList<StoreBook>(order.size)
        // 分类器只建一次：它内部持有词典引用 + 关键词缓存，
        // 每本书都 new 会重复展开词典（3473 本书 × 上百关键词 = 明显浪费）
        val classifier = BookClassifier(lexicon)
        order.forEach { (_, group) ->
            val first = group.first()

            // 成人判定：用**所有兄弟源**里任意一个命中即算
            // （一个源没标 R18 分组，另一个标了 —— 这本书还是成人）
            val adult = group.any {
                lexicon.isAdult(it.sourceGroups, it.name, it.intro, it.rawKind)
            }

            // R-CLS-4：R18 关闭时**根本不产出**，不是产出后隐藏
            if (adult && !r18Enabled) return@forEach

            val merged = StoreBook(
                name = first.name,
                author = first.author,
                rawKind = group.firstNotNullOfOrNull { it.rawKind?.takeIf(String::isNotBlank) },
                // R-CLS-1：综合「kind + 书名 + 简介」加权，不只用源标签
                mainCategory = classifier.classify(
                    kind = group.firstNotNullOfOrNull { it.rawKind?.takeIf(String::isNotBlank) },
                    name = first.name,
                    intro = group.firstNotNullOfOrNull { it.intro?.takeIf(String::isNotBlank) },
                ).categoryId,
                // 元数据补齐：取第一个非空
                intro = group.firstNotNullOfOrNull { it.intro?.takeIf(String::isNotBlank) },
                coverUrl = group.firstNotNullOfOrNull { it.coverUrl?.takeIf(String::isNotBlank) },
                wordCount = group.firstNotNullOfOrNull { it.wordCount?.takeIf(String::isNotBlank) },
                sources = group.map {
                    FromSource(
                        sourceUrl = it.sourceUrl,
                        sourceName = it.sourceName,
                        bookUrl = it.bookUrl,
                        latestChapterTitle = it.latestChapterTitle,
                        latestChapterTime = it.latestChapterTime,
                    )
                },
                isAdult = adult,
                // 子分类只在 adult 为真时计算（R-CLS-3 的结构保证）
                adultSubCategories = if (adult) {
                    lexicon.adultSubCategoriesOf(first.name, first.intro)
                } else {
                    emptyList()
                },
            )
            out.add(merged)
        }
        return out
    }
}
