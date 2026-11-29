package com.ayanami.reader.feature.store

import org.json.JSONArray
import org.json.JSONObject

/**
 * 书店分类词典（R-CLS-1 / R-CLS-2 / R-CLS-3）。
 *
 * ## 为什么是 JSON 且可注入
 * 规格 R-ARC-4 要求「classification lexicons」能由 MOD 替换/扩展。
 * 所以词典是 `assets/store/category-lexicon.json`，
 * 本类只负责**解析 + 匹配**，不把词写死在代码里。
 *
 * ## 三条硬规则（规格原文，逐条对应）
 * - **R-CLS-1**：权重看「源 kind + 标题 + 简介」，不迷信源标签
 * - **R-CLS-2**：`isAdult` 只在「源是纯 R18 站」**或**「标题/标签/简介命中高置信度成人词」时为真
 * - **R-CLS-3**：`学生/老师/学姐/学妹/同桌/校服/宿舍/妈妈/母亲/姐姐`
 *   **绝不能单独触发 adult**，只在 `isAdult` 已为真后用于**子分类**
 *
 * 第三条是最容易写错的：一个正常校园小说里有「学姐」，
 * 如果把它当成人词，整个书店会全是假 R18。
 */
internal class StoreLexicon(
    /** 主分类：[{id, label, keywords[]}] */
    private val mainCategories: List<MainCategory>,
    /** R18 子分类：[{id, label, keywords[]}] —— **只在 isAdult 后使用** */
    private val adultSubCategories: List<AdultSubCategory>,
    /** 高置信度成人词 —— 只有这些能单独把 isAdult 判 true */
    private val adultStrongKeywords: List<String>,
    /** 整个源被标成这些分组时视为纯 R18 站 */
    private val r18SourceGroups: List<String>,
) {

    internal data class MainCategory(
        val id: String,
        val label: String,
        val keywords: List<String>,
    )

    internal data class AdultSubCategory(
        val id: String,
        val label: String,
        val keywords: List<String>,
    )

    companion object {
        const val ASSET_PATH = "store/category-lexicon.json"

        /** 主分类的稳定顺序（R-STR-3 的 11 类，All 是 UI 层的「不过滤」，不在这里）。 */
        val MAIN_ORDER = listOf(
            "fantasy", "wuxia-xianxia", "urban-romance", "sci-fi-apocalypse",
            "mystery-supernatural", "history-military", "light-novel",
            "gaming", "fan-fiction", "other",
        )

        /**
         * 从 JSON 文本解析。
         *
         * **不抛异常**：词典坏掉时返回一个「全部落 other、不判 adult」的降级实例，
         * 不能让书店因为词典文件坏了就白屏。
         */
        fun parse(json: String): StoreLexicon = runCatching {
            val root = JSONObject(json)
            StoreLexicon(
                mainCategories = root.optJSONArray("mainCategories").mapObjects { o ->
                    MainCategory(
                        id = o.optString("id"),
                        label = o.optString("label"),
                        keywords = o.optJSONArray("keywords").toStringList(),
                    )
                },
                adultSubCategories = root.optJSONArray("adultSubCategories").mapObjects { o ->
                    AdultSubCategory(
                        id = o.optString("id"),
                        label = o.optString("label"),
                        keywords = o.optJSONArray("keywords").toStringList(),
                    )
                },
                adultStrongKeywords = root.optJSONObject("adultStrongKeywords")
                    ?.optJSONArray("keywords").toStringList()
                    .ifEmpty { DEFAULT_ADULT_STRONG },
                r18SourceGroups = root.optJSONObject("r18SourceGroups")
                    ?.optJSONArray("groups").toStringList()
                    .ifEmpty { DEFAULT_R18_GROUPS },
            )
        }.getOrElse { degraded() }

        /** 降级实例：不判 adult、全部落 other。宁可少分类，不可误判 R18。 */
        fun degraded(): StoreLexicon = StoreLexicon(
            mainCategories = emptyList(),
            adultSubCategories = emptyList(),
            // 降级时**连成人词也为空** —— 宁可不判，不可错判
            adultStrongKeywords = emptyList(),
            r18SourceGroups = emptyList(),
        )

        private val DEFAULT_ADULT_STRONG = listOf("成人", "18禁", "r18", "h文", "肉文", "色情")
        private val DEFAULT_R18_GROUPS = listOf("🔞中文R18", "R18", "18禁")
    }

    // ---------- 主分类（R-STR-3 的 11 类） ----------

    /**
     * 把源给的分类名映射到主分类 id。
     *
     * ## 匹配策略
     * 1. 先判**空 / 未知** → `other`
     * 2. 按关键词**长度降序**匹配（「东方玄幻」要先于「玄幻」命中，虽然结果一样，
     *    但「都市修真」应优先命中「修真」而不是「都市」—— 具体看词典顺序）
     * 3. 全不命中 → `other`（**不许丢**）
     */
    fun mainCategoryOf(sourceKind: String?): String {
        val k = normalizeKind(sourceKind)
        if (k.isEmpty()) return "other"
        // 遍历顺序由词典决定，先匹配先返回
        mainCategories.forEach { cat ->
            if (cat.id == "other") return@forEach
            if (cat.keywords.any { kw -> k.contains(normalizeKind(kw)) }) {
                return cat.id
            }
        }
        return "other"
    }

    fun labelOf(categoryId: String): String =
        mainCategories.firstOrNull { it.id == categoryId }?.label ?: "其他"

    /** 所有主分类（按 MAIN_ORDER 排序，保证 UI 顺序稳定）。 */
    fun allMainCategories(): List<MainCategory> {
        val byId = mainCategories.associateBy { it.id }
        return MAIN_ORDER.mapNotNull { byId[it] }
    }

    // ---------- 成人判定（R-CLS-2 / R-CLS-3） ----------

    /**
     * 这本书是不是成人向。
     *
     * ## 两条独立路径（R-CLS-2 的「或」）
     * 1. **源本身是纯 R18 站**（`sourceGroups` 命中 [r18SourceGroups]）
     * 2. **标题/简介命中高置信度成人词**（[adultStrongKeywords]）
     *
     * ## 明确排除（R-CLS-3）
     * `学生/老师/学姐/学妹/同桌/校服/宿舍/妈妈/母亲/姐姐` **不参与这个判断**。
     * 它们只在 [adultSubCategoryOf] 里用，前提是这里已经返回 true。
     */
    fun isAdult(
        sourceGroups: String?,
        name: String,
        intro: String?,
        sourceKind: String? = null,
    ): Boolean {
        // 路径 1：源分组
        if (r18SourceGroups.isNotEmpty()) {
            val g = sourceGroups.orEmpty()
            if (r18SourceGroups.any { g.contains(it, ignoreCase = true) }) return true
        }
        // 路径 2：高置信度词（标题权重 > 简介）
        val text = (name + "\n" + intro.orEmpty() + "\n" + sourceKind.orEmpty()).lowercase()
        return adultStrongKeywords.any { kw ->
            kw.isNotBlank() && text.contains(kw.lowercase())
        }
    }

    /**
     * R18 子分类（**调用前必须已确认 isAdult == true**）。
     *
     * @return 命中的子分类 id 列表；没命中返回空。
     *   调用方应保证「isAdult 为 false 时根本不来问」——
     *   这也是 R-CLS-4「R18 off 时什么都不泄露」的结构保证。
     */
    fun adultSubCategoriesOf(name: String, intro: String?): List<String> {
        val text = (name + "\n" + intro.orEmpty()).lowercase()
        return adultSubCategories
            .filter { cat -> cat.keywords.any { text.contains(it.lowercase()) } }
            .map { it.id }
    }

    // ---------- 工具 ----------

    /**
     * 归一化分类名：
     * - 去空白、全角括号转半角
     * - `·` `、` 等分隔符统一成空格（「玄幻·东方」→「玄幻 东方」）
     */
    fun normalizeKind(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return raw
            .replace('（', '(').replace('）', ')')
            .replace('·', ' ').replace('、', ' ').replace('/', ' ')
            .replace('\u3000', ' ')
            .trim()
            .lowercase()
    }
}

// ---------- JSON 小工具（Android org.json 的 Kotlin 友好封装） ----------

private inline fun <T> JSONArray?.mapObjects(transform: (JSONObject) -> T): List<T> {
    if (this == null) return emptyList()
    val out = ArrayList<T>(length())
    for (i in 0 until length()) {
        optJSONObject(i)?.let { out.add(transform(it)) }
    }
    return out
}

private fun JSONArray?.toStringList(): List<String> {
    if (this == null) return emptyList()
    val out = ArrayList<String>(length())
    for (i in 0 until length()) {
        optString(i).takeIf { it.isNotBlank() }?.let { out.add(it) }
    }
    return out
}
