package com.ayanami.reader.feature.settings

import android.os.Bundle

/**
 * 设置页的**结构**（Part 3 §3.4 ⑩）。
 *
 * ## 为什么把结构做成数据而不是直接写在 Composable 里
 * 1. 分组/行数可单测（不依赖 Android UI）
 * 2. 桥接参数（`configTag`）集中在一处，**不会某个行写错 key**
 * 3. 加/删一行只改这个文件
 *
 * ## 关于「同一页被多行引用」
 * `OtherConfigFragment` 是引擎的「杂项」大杂烩，缓存、下载、数据库、MCP 全在里面。
 * 所以「内容与缓存」**合并成一行**（而不是画三行都指向同一页 ——
 * 那会让用户点三次都到同一个地方，像 bug）。
 * 这个取舍登记在 `DEVIATIONS.md` DEV-030。
 */
internal object SettingsCatalog {

    /** 一行设置。 */
    internal sealed interface Row {
        val title: String

        /** 行首的线图标（规格 §3.4 ⑩：「line icon + title + chevron」）。 */
        val icon: SettingIcon

        /**
         * 桥接到引擎的某个 Activity。
         *
         * **不持 `Bundle`**：`Bundle` 是 Android 类，在 JVM 单测里会抛 `Stub!`，
         * 整个 `SettingsCatalog` 的静态初始化就会崩，测试全部 `ExceptionInInitializerError`。
         * 这里只存 `configTag` 这个**纯字符串**，`Bundle` 在 UI 层用
         * [SettingsCatalog.configArgs] 现造。
         */
        data class Bridge(
            override val title: String,
            override val icon: SettingIcon,
            val className: String,
            val configTag: String? = null,
        ) : Row

        /** 导航到本项目自己的 Compose 二级页。 */
        data class InApp(
            override val title: String,
            override val icon: SettingIcon,
            val target: InAppTarget,
        ) : Row
    }

    /** 本项目自己的二级页。 */
    internal enum class InAppTarget { HISTORY, SOURCES, MODS }

    /**
     * 行首图标。
     *
     * 用枚举而不是直接塞 `ImageVector` —— 理由同 `configTag`：
     * `ImageVector` 构建依赖 Compose 运行时，塞进数据层会让纯 JVM 单测变重。
     * UI 层用 `when(icon)` 映射到具体图形（文字符号，零额外依赖）。
     */
    internal enum class SettingIcon(val glyph: String) {
        HISTORY("⏱"),
        SYNC("⇄"),
        CONTENT("▤"),
        SOURCES("❏"),
        /** MOD 管理。独立图标 —— 与书源区分开，也避免「行图标重复」的断言失败。 */
        MODS("▩"),
        THEME("◐"),
        WELCOME("✦"),
        BACKUP("☁"),
        ABOUT("ⓘ"),
    }

    /** 一个分组（用留白分隔，不画分隔线）。 */
    internal data class Group(val rows: List<Row>)

    // ---------- 引擎侧目标的类名（逐个 grep manifest 确认，见证据） ----------

    private const val CONFIG_ACTIVITY = "io.legado.app.ui.config.ConfigActivity"
    private const val ABOUT_ACTIVITY = "io.legado.app.ui.about.AboutActivity"
    private const val READ_RECORD_ACTIVITY = "io.legado.app.ui.about.ReadRecordActivity"

    /** `ConfigActivity` 的 extra key（`intent.getStringExtra("configTag")`）。 */
    internal const val CONFIG_TAG_KEY = "configTag"

    // ---------- `ui/config/ConfigTag.kt` 的真实值 ----------
    internal const val TAG_THEME = "themeConfig"
    internal const val TAG_OTHER = "otherConfig"
    internal const val TAG_BACKUP = "backupConfig"
    internal const val TAG_WELCOME = "welcomeConfig"

    /**
     * 构造一个 `ConfigActivity` 的跳转参数。
     *
     * **只能在 Android 运行时调用**（`Bundle` 在 JVM 单测里是 stub）。
     * 单测请断言 [Row.Bridge.configTag] 这个纯字符串，不要调本函数。
     */
    internal fun configArgs(tag: String): Bundle = Bundle().apply {
        putString(CONFIG_TAG_KEY, tag)
    }

    /**
     * App 标题块下方的设置分组。
     *
     * ## 为什么没有「账号与登录」
     * 引擎 `ui/login/` 下**只有 `SourceLoginActivity`**（书源登录），
     * 没有通用账号页。造一个假的登录入口比不放更糟 —— 见 DEV-031。
     */
    val groups: List<Group> = listOf(
        Group(
            listOf(
                Row.InApp("阅读历史", SettingIcon.HISTORY, InAppTarget.HISTORY),
                Row.Bridge("阅读记录同步", SettingIcon.SYNC, READ_RECORD_ACTIVITY),
            ),
        ),
        Group(
            listOf(
                // 缓存 / 下载 / 数据库 / MCP 全在 OtherConfigFragment 一页，
                // 所以合并成一行而不是画三行指向同一处。
                Row.Bridge("内容、缓存与杂项", SettingIcon.CONTENT, CONFIG_ACTIVITY, TAG_OTHER),
            ),
        ),
        Group(
            listOf(
                Row.InApp("书源与 MOD", SettingIcon.SOURCES, InAppTarget.SOURCES),
                Row.InApp("MOD 管理", SettingIcon.MODS, InAppTarget.MODS),
                Row.Bridge("外观与主题", SettingIcon.THEME, CONFIG_ACTIVITY, TAG_THEME),
                Row.Bridge("欢迎页配置", SettingIcon.WELCOME, CONFIG_ACTIVITY, TAG_WELCOME),
            ),
        ),
        Group(
            listOf(
                Row.Bridge("备份与恢复", SettingIcon.BACKUP, CONFIG_ACTIVITY, TAG_BACKUP),
                Row.Bridge("关于", SettingIcon.ABOUT, ABOUT_ACTIVITY),
            ),
        ),
    )

    /** 所有行的标题（供测试断言顺序/完整性）。 */
    val allTitles: List<String> get() = groups.flatMap { g -> g.rows.map { it.title } }

    /** 所有 `Bridge` 行（供测试断言每个都有非空类名）。 */
    val bridgeRows: List<Row.Bridge>
        get() = groups.flatMap { g -> g.rows.filterIsInstance<Row.Bridge>() }
}
