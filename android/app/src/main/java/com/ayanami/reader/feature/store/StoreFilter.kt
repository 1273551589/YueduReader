package com.ayanami.reader.feature.store

/**
 * 书店筛选与排序状态（R-STR-3 / R-STR-6）。
 *
 * ## 三行筛选（R-STR-3）
 * 1. **主分类**：All / 玄幻 / 武侠仙侠 / 都市言情 / 科幻末世 / 悬疑灵异 /
 *    历史军事 / 轻小说 / 游戏 / 同人 / 其他
 * 2. **分级**：All / 全年龄 / 成人（**成人只在 R18 开关打开时出现**）
 * 3. **源**：全部 / 单个源
 *
 * ## 四种排序（R-STR-6）
 * 默认 / 最近更新 / 字数降 / 字数升
 *
 * ## 为什么状态和设置要持久化在一起
 * 规格 R-STR-6 原文「state and settings persisted together」——
 * 用户切到别的 tab 再回来，筛选应该还在。所以本类是可序列化的纯数据。
 */
internal data class StoreFilterState(
    /** null = All */
    val mainCategory: String? = null,
    /** 是否只看成人书。false = 全部（含成人，由 R18 开关决定可见性） */
    val adultMode: AdultMode = AdultMode.All,
    /** null = 全部源 */
    val sourceUrl: String? = null,
    val sort: StoreSort = StoreSort.Default,
) {
    enum class AdultMode(val label: String) {
        All("全部"),
        /** 只看非成人 */
        Safe("全年龄"),
        /** 只看成人（需要 R18 开关） */
        Adult("成人"),
    }

    enum class StoreSort(val label: String) {
        Default("默认"),
        RecentlyUpdated("最近更新"),
        WordCountDesc("字数最多"),
        WordCountAsc("字数最少"),
    }

    /**
     * R18 关闭时，成人选项必须消失（R-STR-3 / R-CLS-4）。
     *
     * @return 当前实际生效的筛选（R18 关时把 Adult 模式降级为 All）
     */
    fun effective(r18Enabled: Boolean): StoreFilterState =
        if (!r18Enabled && adultMode == AdultMode.Adult) copy(adultMode = AdultMode.All) else this
}

/** 一条待筛选/排序的书（比 StoreBookMerger.StoreBook 更轻，UI 用）。 */
internal data class FilterableBook(
    val name: String,
    val author: String,
    val mainCategory: String,
    val isAdult: Boolean,
    val sourceUrl: String,
    /** 源给的更新时间原文（可能为空） */
    val updatedText: String? = null,
    /** 源给的字数原文（可能为空） */
    val wordCountText: String? = null,
    val bookUrl: String = "",
) {
    /** 解析后的时间戳（0 = 未知） */
    val updatedAt: Long by lazy { StoreTimeParser.parse(updatedText) }

    /** 解析后的字数（-1 = 未知） */
    val wordCount: Int by lazy { StoreTimeParser.parseWordCount(wordCountText) }
}

/**
 * 筛选 + 排序执行器。
 *
 * ## 排序的「未知值永远排最后」
 * 规格 R-STR-6：「missing word counts always last」。
 * 时间同理 —— 未知时间不该混在「刚刚更新」里。
 *
 * 实现方式：**先按「是否有值」分组**，再在组内排序。
 * 不用 `Comparator.nullsLast` 是因为 -1 / 0 不是 null，
 * 而直接把 -1 当最小值排序会让「未知」排最前。
 */
internal object StoreFiltering {

    fun apply(
        books: List<FilterableBook>,
        filter: StoreFilterState,
        r18Enabled: Boolean,
    ): List<FilterableBook> {
        val f = filter.effective(r18Enabled)

        // ---- 筛选 ----
        val filtered = books.filter { b ->
            // R-CLS-4：R18 关闭时成人书根本不出现（不是筛选掉，是源头就不给）
            if (!r18Enabled && b.isAdult) return@filter false

            // 分类
            if (f.mainCategory != null && b.mainCategory != f.mainCategory) return@filter false

            // 分级
            when (f.adultMode) {
                StoreFilterState.AdultMode.All -> Unit
                StoreFilterState.AdultMode.Safe -> if (b.isAdult) return@filter false
                StoreFilterState.AdultMode.Adult -> if (!b.isAdult) return@filter false
            }

            // 源
            if (f.sourceUrl != null && b.sourceUrl != f.sourceUrl) return@filter false

            true
        }

        // ---- 排序 ----
        return when (f.sort) {
            StoreFilterState.StoreSort.Default -> filtered

            StoreFilterState.StoreSort.RecentlyUpdated ->
                sortKnownLast(filtered, key = { it.updatedAt }, descending = true)

            StoreFilterState.StoreSort.WordCountDesc ->
                sortKnownLast(filtered, key = { it.wordCount.toLong() }, descending = true)

            StoreFilterState.StoreSort.WordCountAsc ->
                sortKnownLast(filtered, key = { it.wordCount.toLong() }, descending = false)
        }
    }

    /**
     * 排序，**未知值（0 / -1）永远排最后**。
     *
     * @param key 取值函数；返回 0（时间）或 -1（字数）视为「未知」
     */
    private fun sortKnownLast(
        books: List<FilterableBook>,
        key: (FilterableBook) -> Long,
        descending: Boolean,
    ): List<FilterableBook> {
        val (known, unknown) = books.partition { key(it) > 0 }
        val sorted = if (descending) {
            known.sortedByDescending(key)
        } else {
            known.sortedBy(key)
        }
        return sorted + unknown
    }

    /**
     * 整批书是否**全都缺**某个字段。
     *
     * 规格 R-STR-6：「when the whole filtered set lacks the field,
     * show a light hint」—— 全都没有字数时，按字数排序没有意义，
     * 应该提示用户而不是默默排成原序。
     *
     * @param field "time" 或 "wordCount"
     */
    fun allMissing(books: List<FilterableBook>, field: String): Boolean {
        if (books.isEmpty()) return false
        return when (field) {
            "time" -> books.all { it.updatedAt <= 0 }
            "wordCount" -> books.all { it.wordCount <= 0 }
            else -> false
        }
    }
}
