package com.ayanami.reader.data

import android.content.Context
import com.ayanami.reader.core.classify.BookClassifier

/**
 * 全局设置 —— 收口所有开关，单一入口。
 *
 * ### 为什么用 `SharedPreferences` 而不是 JSON 文件
 *
 * 设置要在每个 Composable 里读（字号、主题、R18 开关），
 * 走文件 + 反序列化会让每次重组都可能触发 IO。`SharedPreferences`
 * 首次读之后全在内存里，且系统保证原子性写入。
 *
 * ### R18 开关的安全语义
 *
 * `adultEnabled = false` 时，**上层必须硬过滤**，不能只靠 UI 不显示入口。
 * 见 [allows]：它把「这本书该不该出现在列表里」做成一个纯函数，
 * 书城 / 搜索 / Pixiv 三处都调它，避免某一处忘了过滤。
 */
class Settings(context: Context) {

    private val prefs = context.getSharedPreferences("reader_settings", Context.MODE_PRIVATE)

    // ---------------- 内容安全 ----------------

    /**
     * R18 内容总开关。
     *
     * 默认 **false**。用户显式打开才能看到成人向内容，
     * 且这个开关同时影响：书城的成人向分类入口、内容分级筛选、
     * 搜索结果的过滤、Pixiv 的 R18 榜单。
     */
    var adultEnabled: Boolean
        get() = prefs.getBoolean(KEY_ADULT, false)
        set(v) = prefs.edit().putBoolean(KEY_ADULT, v).apply()

    // ---------------- 阅读器 ----------------

    /** 字号（sp）。 */
    var fontSize: Int
        get() = prefs.getInt(KEY_FONT_SIZE, 18)
        set(v) = prefs.edit().putInt(KEY_FONT_SIZE, v.coerceIn(MIN_FONT, MAX_FONT)).apply()

    /** 行距倍数 × 100（避免 SharedPreferences 没有 float 精度顾虑）。 */
    var lineHeightPercent: Int
        get() = prefs.getInt(KEY_LINE_HEIGHT, 170)
        set(v) = prefs.edit().putInt(KEY_LINE_HEIGHT, v.coerceIn(120, 240)).apply()

    /** 段落间距（dp，以 sp 计）。 */
    var paragraphSpacing: Int
        get() = prefs.getInt(KEY_PARAGRAPH_SPACING, 8)
        set(v) = prefs.edit().putInt(KEY_PARAGRAPH_SPACING, v.coerceIn(0, 40)).apply()

    /** 字距（单位 0.01em，避免浮点精度问题）。 */
    var letterSpacingPercent: Int
        get() = prefs.getInt(KEY_LETTER_SPACING, 0)
        set(v) = prefs.edit().putInt(KEY_LETTER_SPACING, v.coerceIn(-10, 40)).apply()

    /** 首行缩进 2 字符。 */
    var indentFirstLine: Boolean
        get() = prefs.getBoolean(KEY_INDENT, true)
        set(v) = prefs.edit().putBoolean(KEY_INDENT, v).apply()

    /** 页边距（dp）。 */
    var pagePadding: Int
        get() = prefs.getInt(KEY_PAGE_PADDING, 20)
        set(v) = prefs.edit().putInt(KEY_PAGE_PADDING, v.coerceIn(6, 48)).apply()

    /**
     * 字重（400 / 500 / 700）。
     *
     * 只给三档：字体本身往往只有 Regular/Medium/Bold 三套字面，
     * 开放任意整数会让用户调到「看起来没变化」的值而困惑。
     */
    var fontWeight: Int
        get() = prefs.getInt(KEY_FONT_WEIGHT, 400)
        set(v) = prefs.edit().putInt(KEY_FONT_WEIGHT, if (v in listOf(400, 500, 700)) v else 400).apply()

    /**
     * 字体族。
     *
     * 存 key 而不是文件路径：内置字体随版本可能增减，路径会让用户
     * 升级后得到一个不存在的字体名。认不出的 key 一律回落 [FontFamilyChoice.SANS]。
     */
    var fontFamily: FontFamilyChoice
        get() = runCatching {
            FontFamilyChoice.valueOf(prefs.getString(KEY_FONT_FAMILY, FontFamilyChoice.SANS.name)!!)
        }.getOrDefault(FontFamilyChoice.SANS)
        set(v) = prefs.edit().putString(KEY_FONT_FAMILY, v.name).apply()

    /** 自定义前景色（ARGB；null = 跟随主题）。 */
    var customTextColor: Int?
        get() = prefs.getInt(KEY_CUSTOM_FG, 0).takeIf { it != 0 }
        set(v) = prefs.edit().putInt(KEY_CUSTOM_FG, v ?: 0).apply()

    /** 自定义背景色（ARGB；null = 跟随主题）。 */
    var customBackgroundColor: Int?
        get() = prefs.getInt(KEY_CUSTOM_BG, 0).takeIf { it != 0 }
        set(v) = prefs.edit().putInt(KEY_CUSTOM_BG, v ?: 0).apply()

    /**
     * 阅读页屏幕亮度（0-100，-1 = 跟随系统）。
     *
     * 只在阅读页生效 —— 全局改系统亮度会很粗暴地影响用户其他使用场景。
     */
    var screenBrightness: Int
        get() = prefs.getInt(KEY_BRIGHTNESS, -1)
        set(v) = prefs.edit().putInt(KEY_BRIGHTNESS, v.coerceIn(-1, 100)).apply()

    /** 音量键翻页。 */
    var volumeKeyPaging: Boolean
        get() = prefs.getBoolean(KEY_VOLUME_PAGING, false)
        set(v) = prefs.edit().putBoolean(KEY_VOLUME_PAGING, v).apply()

    /** 阅读时屏幕常亮。 */
    var keepScreenOn: Boolean
        get() = prefs.getBoolean(KEY_KEEP_ON, false)
        set(v) = prefs.edit().putBoolean(KEY_KEEP_ON, v).apply()

    /** 自动滚屏速度（像素/秒；0 = 关闭）。 */
    var autoScrollSpeed: Int
        get() = prefs.getInt(KEY_AUTO_SCROLL, 0)
        set(v) = prefs.edit().putInt(KEY_AUTO_SCROLL, v.coerceIn(0, 200)).apply()

    /** 翻页动画。 */
    var pageAnimation: PageAnimation
        get() = runCatching {
            PageAnimation.valueOf(prefs.getString(KEY_PAGE_ANIM, PageAnimation.SLIDE.name)!!)
        }.getOrDefault(PageAnimation.SLIDE)
        set(v) = prefs.edit().putString(KEY_PAGE_ANIM, v.name).apply()

    /**
     * 首次打开阅读器的操作引导是否已看过。
     *
     * 看过就写 true 并持久化 —— 引导只该出现一次，
     * 每次进阅读器都弹一遍是纯骚扰。
     */
    /** 上次书源自动巡检的时间戳（0 = 从未跑过）。 */
    var lastInspectAt: Long
        get() = prefs.getLong(KEY_LAST_INSPECT, 0L)
        set(v) = prefs.edit().putLong(KEY_LAST_INSPECT, v).apply()

    var readerGuideShown: Boolean
        get() = prefs.getBoolean(KEY_GUIDE_SHOWN, false)
        set(v) = prefs.edit().putBoolean(KEY_GUIDE_SHOWN, v).apply()

    /** 阅读背景主题。 */
    var readerTheme: ReaderTheme
        get() = runCatching {
            ReaderTheme.valueOf(prefs.getString(KEY_READER_THEME, ReaderTheme.DAY.name)!!)
        }.getOrDefault(ReaderTheme.DAY)
        set(v) = prefs.edit().putString(KEY_READER_THEME, v.name).apply()

    /** 翻页方式。 */
    var pageMode: PageMode
        get() = runCatching {
            PageMode.valueOf(prefs.getString(KEY_PAGE_MODE, PageMode.SCROLL.name)!!)
        }.getOrDefault(PageMode.SCROLL)
        set(v) = prefs.edit().putString(KEY_PAGE_MODE, v.name).apply()

    /** 打开书籍时自动恢复上次阅读进度。 */
    var restoreProgress: Boolean
        get() = prefs.getBoolean(KEY_RESTORE, true)
        set(v) = prefs.edit().putBoolean(KEY_RESTORE, v).apply()

    /**
     * 净化规则总开关。
     *
     * 关掉后**完全不跑** [com.ayanami.reader.core.model.ReplaceRule] 链，
     * 但书源自带的 `ruleContent.replaceRegex` 仍然执行 —— 那是源作者
     * 写在自己规则里的，属于「书源配置」而不是「用户偏好」。
     */
    var replaceRuleEnabled: Boolean
        get() = prefs.getBoolean(KEY_REPLACE_ENABLED, true)
        set(v) = prefs.edit().putBoolean(KEY_REPLACE_ENABLED, v).apply()

    // ---------------- 书城 ----------------

    /** 书城默认主分类（存 enum name，避免序号漂移）。 */
    var bookstoreGenre: String
        get() = prefs.getString(KEY_BOOKSTORE_GENRE, "ALL") ?: "ALL"
        set(v) = prefs.edit().putString(KEY_BOOKSTORE_GENRE, v).apply()

    /** 书城默认内容分级：ALL / GENERAL / ADULT。 */
    var contentRating: String
        get() = prefs.getString(KEY_CONTENT_RATING, "ALL") ?: "ALL"
        set(v) = prefs.edit().putString(KEY_CONTENT_RATING, v).apply()

    /** 书城排序。 */
    var sortMode: SortMode
        get() = runCatching {
            SortMode.valueOf(prefs.getString(KEY_SORT, SortMode.DEFAULT.name)!!)
        }.getOrDefault(SortMode.DEFAULT)
        set(v) = prefs.edit().putString(KEY_SORT, v.name).apply()

    // ---------------- Pixiv ----------------

    var pixivCookie: String
        get() = prefs.getString(KEY_PIXIV_COOKIE, "") ?: ""
        set(v) = prefs.edit().putString(KEY_PIXIV_COOKIE, v).apply()

    var pixivRefreshToken: String
        get() = prefs.getString(KEY_PIXIV_TOKEN, "") ?: ""
        set(v) = prefs.edit().putString(KEY_PIXIV_TOKEN, v).apply()

    /** 代理地址（空 = 直连）。 */
    var proxyUrl: String
        get() = prefs.getString(KEY_PROXY, "") ?: ""
        set(v) = prefs.edit().putString(KEY_PROXY, v).apply()

    /**
     * Pixiv 图床镜像域名。
     *
     * 默认 `i.pximg.net`（官方，需 Referer）。国内网络直连不稳时
     * 可切到反代域名，见 [com.ayanami.reader.core.pixiv.PixivImageUrls.KNOWN_MIRRORS]。
     */
    var pixivImageMirror: String
        get() = prefs.getString(KEY_PIXIV_MIRROR, "i.pximg.net") ?: "i.pximg.net"
        set(v) = prefs.edit().putString(KEY_PIXIV_MIRROR, v.trim()).apply()

    /**
     * Pixiv API 镜像前缀（自建反代时填）。
     *
     * 留空 = 直连 `https://www.pixiv.net`。填了就必须是完整前缀，
     * 例如 `https://px.example.com`。
     */
    var pixivApiBase: String
        get() = prefs.getString(KEY_PIXIV_API_BASE, "") ?: ""
        set(v) = prefs.edit().putString(KEY_PIXIV_API_BASE, v.trim().trimEnd('/')).apply()

    // ---------------- 纯函数：可见性判定 ----------------

    /**
     * 一本书在当前设置下是否**允许出现**。
     *
     * 这是 R18 边界的唯一判定点 —— 书城、搜索、书架三处都必须过这里。
     * 做成纯函数而不是散落在 UI 里，是因为"某一处忘了过滤"这种 bug
     * 一旦漏出去就是产品事故，而测试可以逐条锁住这个函数。
     */
    fun allows(classification: BookClassifier.Result): Boolean {
        if (!adultEnabled && classification.isAdult) return false
        return when (contentRating) {
            "GENERAL" -> !classification.isAdult
            "ADULT" -> classification.isAdult
            else -> true          // ALL
        }
    }

    enum class ReaderTheme(val label: String) {
        DAY("日间"),
        EYE_CARE("护眼"),
        PARCHMENT("羊皮纸"),
        NIGHT("夜间"),
        PURE_BLACK("纯黑")
    }

    /** 字体族。key 对应内置字体表，见阅读器实现。 */
    enum class FontFamilyChoice(val label: String) {
        SANS("系统黑体"),
        SERIF("系统宋体"),
        MONO("等宽")
    }

    /** 翻页动画。 */
    enum class PageAnimation(val label: String) {
        SLIDE("平移"),
        SIMULATION("仿真"),
        COVER("覆盖"),
        NONE("无动画")
    }

    enum class PageMode(val label: String) {
        SCROLL("上下滚动"),
        PAGE("左右翻页")
    }

    enum class SortMode(val label: String) {
        DEFAULT("综合默认"),
        RECENT("近期更新"),
        WORD_COUNT_DESC("字数倒序"),
        WORD_COUNT_ASC("字数正序")
    }

    companion object {
        const val MIN_FONT = 13
        const val MAX_FONT = 30

        private const val KEY_REPLACE_ENABLED = "replace_rule_enabled"
        private const val KEY_PARAGRAPH_SPACING = "paragraph_spacing"
        private const val KEY_LETTER_SPACING = "letter_spacing_pct"
        private const val KEY_INDENT = "indent_first_line"
        private const val KEY_PAGE_PADDING = "page_padding"
        private const val KEY_FONT_WEIGHT = "font_weight"
        private const val KEY_FONT_FAMILY = "font_family"
        private const val KEY_CUSTOM_FG = "custom_text_color"
        private const val KEY_CUSTOM_BG = "custom_background_color"
        private const val KEY_BRIGHTNESS = "screen_brightness"
        private const val KEY_VOLUME_PAGING = "volume_key_paging"
        private const val KEY_KEEP_ON = "keep_screen_on"
        private const val KEY_AUTO_SCROLL = "auto_scroll_speed"
        private const val KEY_PAGE_ANIM = "page_animation"
        private const val KEY_GUIDE_SHOWN = "reader_guide_shown"
        private const val KEY_LAST_INSPECT = "last_inspect_at"
        private const val KEY_ADULT = "adult_enabled"
        private const val KEY_FONT_SIZE = "font_size"
        private const val KEY_LINE_HEIGHT = "line_height_pct"
        private const val KEY_READER_THEME = "reader_theme"
        private const val KEY_PAGE_MODE = "page_mode"
        private const val KEY_RESTORE = "restore_progress"
        private const val KEY_BOOKSTORE_GENRE = "bookstore_genre"
        private const val KEY_CONTENT_RATING = "content_rating"
        private const val KEY_SORT = "sort_mode"
        private const val KEY_PIXIV_COOKIE = "pixiv_cookie"
        private const val KEY_PIXIV_TOKEN = "pixiv_token"
        private const val KEY_PROXY = "proxy_url"
        private const val KEY_PIXIV_MIRROR = "pixiv_image_mirror"
        private const val KEY_PIXIV_API_BASE = "pixiv_api_base"
    }
}
