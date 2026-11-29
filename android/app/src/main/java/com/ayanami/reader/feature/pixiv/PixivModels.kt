package com.ayanami.reader.feature.pixiv

/**
 * Pixiv 数据模型（从 `pixiv-viewer-app` 的 `api/index.js` 逐字段移植）。
 *
 * ## 为什么字段名和 JS 版不同
 * JS 里大量用 `d.illust_id` / `d.user_name` 这种下划线命名（来自网页 API 的原始 JSON）。
 * Kotlin 侧用驼峰，**转换发生在解析函数里**，模型本身保持现代表达。
 *
 * ## 为什么 `images` 是三个尺寸的 URL
 * pixiv 的原图 URL 有一个 `_master1200` 后缀，去掉就是原图。模板的做法是：
 * - `s` = 方图（列表用，省流量）
 * - `m` = master1200（详情预览）
 * - `l` = 原图（下载用）
 * 三个都预先算好，避免每次拼接。
 */
internal data class PixivArtwork(
    val id: Long,
    val title: String,
    val caption: String = "",
    val author: PixivUserBrief,
    /** 创建时间（原始字符串，pixiv 给的是 `2026-11-27T12:00:00+09:00`） */
    val created: String = "",
    val images: List<PixivImage>,
    val tags: List<PixivTag> = emptyList(),
    val width: Int = 0,
    val height: Int = 0,
    /** 多图作品的总页数 */
    val count: Int = 1,
    val viewCount: Int = 0,
    val bookmarkCount: Int = 0,
    val likeCount: Int = 0,
    /** 是否 R18（`x_restrict == 1`） */
    val isR18: Boolean = false,
    /** 是否 R18G（`x_restrict == 2`） */
    val isR18G: Boolean = false,
    /** 是否 AI 生成 */
    val isAi: Boolean = false,
    /** 作品类型：illust / manga / ugoira */
    val type: String = "illust",
    /** 榜单里的名次（非榜单场景为 0） */
    val rank: Int = 0,
) {
    val isMultiPage: Boolean get() = count > 1
    val isUgoira: Boolean get() = type == "ugoira"
}

internal data class PixivImage(
    /** 方图（列表用） */
    val square: String,
    /** 中等尺寸（详情预览） */
    val medium: String,
    /** 原图（下载用） */
    val original: String,
)

internal data class PixivUserBrief(
    val id: Long,
    val name: String,
    val avatar: String = "",
)

internal data class PixivTag(
    val name: String,
    /** 译文（部分接口给） */
    val translatedName: String? = null,
) {
    val display: String get() = translatedName ?: name
}

/**
 * 榜单类型（R-PX-3，**枚举值从 `views/Rank/index.vue` 的 menu 表逐条照抄**）。
 *
 * ## 为什么分成四个 cat
 * 模板的 `RankNav` 有 5 个分类（总榜 / 插画 / 动图 / 漫画 / 小说），
 * 前四个用 `cat = 0..3`，小说走独立的 `RankNovel.vue`。
 * 这里把 cat 编进枚举，一个枚举就能表达全部 33 个榜单。
 */
internal enum class PixivRankMode(
    /** 传给 API 的 `mode` 参数（模板里的 `io`） */
    val io: String,
    /** 中文显示名 */
    val label: String,
    /** 分类：0=总榜 1=插画 2=动图 3=漫画 */
    val cat: Int,
    /** 需要 R18 开关打开才显示 */
    val requiresR18: Boolean = false,
    val isAi: Boolean = false,
    val isR18G: Boolean = false,
) {
    // ---------- cat 0：总榜 ----------
    Daily("day", "日榜", 0),
    Weekly("week", "周榜", 0),
    Monthly("month", "月榜", 0),
    Rookie("week_rookie", "新人榜", 0),
    Original("week_original", "原创榜", 0),
    DailyAi("day_ai", "AI 榜", 0, isAi = true),
    Male("day_male", "男性向", 0),
    Female("day_female", "女性向", 0),
    R18Daily("day_r18", "R18 日榜", 0, requiresR18 = true),
    R18Weekly("week_r18", "R18 周榜", 0, requiresR18 = true),
    R18DailyAi("day_r18_ai", "R18 AI 榜", 0, requiresR18 = true, isAi = true),
    R18Male("day_male_r18", "R18 男性向", 0, requiresR18 = true),
    R18Female("day_female_r18", "R18 女性向", 0, requiresR18 = true),
    R18GWeekly("week_r18g", "R18G 周榜", 0, requiresR18 = true, isR18G = true),

    // ---------- cat 1：插画（网页版） ----------
    DailyIllust("daily-illust-web", "日榜", 1),
    WeeklyIllust("weekly-illust-web", "周榜", 1),
    MonthlyIllust("monthly-illust-web", "月榜", 1),
    RookieIllust("rookie-illust-web", "新人榜", 1),
    R18DailyIllust("daily_r18-illust-web", "R18 日榜", 1, requiresR18 = true),
    R18WeeklyIllust("weekly_r18-illust-web", "R18 周榜", 1, requiresR18 = true),

    // ---------- cat 2：动图（ugoira） ----------
    DailyUgoira("daily-ugoira-web", "日榜", 2),
    WeeklyUgoira("weekly-ugoira-web", "周榜", 2),
    R18DailyUgoira("daily_r18-ugoira-web", "R18 日榜", 2, requiresR18 = true),
    R18WeeklyUgoira("weekly_r18-ugoira-web", "R18 周榜", 2, requiresR18 = true),

    // ---------- cat 3：漫画 ----------
    DailyManga("daily-manga-web", "日榜", 3),
    WeeklyManga("weekly-manga-web", "周榜", 3),
    MonthlyManga("monthly-manga-web", "月榜", 3),
    RookieManga("rookie-manga-web", "新人榜", 3),
    R18DailyManga("daily_r18-manga-web", "R18 日榜", 3, requiresR18 = true),
    R18WeeklyManga("weekly_r18-manga-web", "R18 周榜", 3, requiresR18 = true),
    ;

    companion object {
        /** 分类标签（照抄模板 `getRankCatLabels`）。 */
        val CAT_LABELS = listOf("总榜", "插画", "动图", "漫画", "小说")

        /** 某分类下可见的榜单（R18 关时过滤掉 requiresR18 的）。 */
        fun forCat(cat: Int, r18Enabled: Boolean): List<PixivRankMode> =
            entries.filter { it.cat == cat && (r18Enabled || !it.requiresR18) }

        /** 全部可见榜单。 */
        fun visible(r18Enabled: Boolean): List<PixivRankMode> =
            entries.filter { r18Enabled || !it.requiresR18 }
    }
}
