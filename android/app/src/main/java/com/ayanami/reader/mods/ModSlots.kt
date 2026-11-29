package com.ayanami.reader.mods

import org.json.JSONObject

/**
 * 各槽位的**校验**规则。
 *
 * ## 为什么校验单独一层
 * MOD 可以来自第三方。`bgStr = "not-a-color"` 这种直接写进
 * `ReadBookConfig` 会让阅读器背景变黑（`Color.parseColor` 抛异常后被吞）。
 * 所以**写进去之前先验**，验不过就拒绝这个槽并保留原值。
 */
internal object ModSlots {

    /** 一个槽的应用结果。 */
    internal sealed interface ApplyResult {
        /** 校验通过，可写入。`payload` 是已规范化的值（例如颜色统一成 `#AARRGGBB`）。 */
        data class Ok(val payload: Map<String, Any>) : ApplyResult
        data class Reject(val reason: String) : ApplyResult
    }

    // ---------- readingBackground ----------

    /**
     * 阅读背景槽。
     *
     * 引擎对接点（`ReadBookConfig.Config`，已核实）：
     * ```
     * var bgStr: String   // 白天背景（颜色 hex 或图片路径）
     * var bgStrNight: String
     * var bgStrEInk: String
     * var bgType: Int     // 0:颜色 1:assets图片 2:其它图片
     * ```
     */
    fun validateReadingBackground(obj: JSONObject): ApplyResult {
        val bg = obj.optString("bgStr").trim()
        if (bg.isEmpty()) return ApplyResult.Reject("readingBackground 缺少 bgStr")

        val normalized = normalizeColor(bg)
            ?: return ApplyResult.Reject("bgStr 不是合法颜色：$bg")

        val payload = mutableMapOf<String, Any>("bgStr" to normalized, "bgType" to 0)

        obj.optString("bgStrNight").trim().takeIf { it.isNotEmpty() }?.let { night ->
            val n = normalizeColor(night)
                ?: return ApplyResult.Reject("bgStrNight 不是合法颜色：$night")
            payload["bgStrNight"] = n
        }

        obj.optString("textColor").trim().takeIf { it.isNotEmpty() }?.let { tc ->
            val t = normalizeColor(tc)
                ?: return ApplyResult.Reject("textColor 不是合法颜色：$tc")
            payload["textColor"] = t
        }

        return ApplyResult.Ok(payload)
    }

    // ---------- layout ----------

    /**
     * App 主色槽。
     *
     * ## 第一版这里写的理由是错的（审核推翻）
     * 曾写「`AccentTokens` 没有持久化存储」——
     * 实际存储一直有：`io.legado.app.lib.theme.ThemeStore.accentColor(context)`
     * 读、`ThemeStore(ctx).accentColor(int)` 写，设备上 `app_themes.xml`
     * 的 `accent_color` 一直有真值。
     *
     * 真正缺的是**接线**：`HostScaffold` 的 `AppTheme {}` 没传 `seed`
     * （已在本步补上）。所以 `layout` 槽现在**已支持**。
     */
    fun validateLayout(obj: JSONObject): ApplyResult {
        val accent = obj.optString("accent").trim()
        if (accent.isEmpty()) return ApplyResult.Reject("layout 缺少 accent")
        val normalized = normalizeColor(accent)
            ?: return ApplyResult.Reject("accent 不是合法颜色：$accent")
        return ApplyResult.Ok(mapOf("accent" to normalized))
    }

    // ---------- source ----------

    /**
     * 额外书源槽。
     *
     * 值形如 `{"files": ["sources/extra.json"]}` —— 相对 MOD 目录的文件路径。
     * 本函数只校验**声明**合法；文件读取与入库在 [ModApplier] 里。
     */
    fun validateSource(obj: JSONObject): ApplyResult {
        val arr = obj.optJSONArray("files")
            ?: return ApplyResult.Reject("source 缺少 files 数组")
        if (arr.length() == 0) return ApplyResult.Reject("source.files 是空的")

        val files = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val f = arr.optString(i).trim()
            if (f.isEmpty()) return ApplyResult.Reject("source.files[$i] 是空的")
            // 防路径穿越：MOD 只能读自己目录内的文件
            if (f.contains("..") || f.startsWith("/")) {
                return ApplyResult.Reject("source.files[$i] 不能是绝对路径或含 ..：$f")
            }
            files += f
        }
        return ApplyResult.Ok(mapOf("files" to files))
    }

    // ---------- 未接的槽 ----------

    /** 已在枚举里声明但**本步没接**的槽 —— 明确列出，不许假装支持。 */
    /**
     * 还没有校验器的槽。
     *
     * **M2-S3 之后三个槽（purify / lexicon / theme）都已实现**，
     * 所以现在是空的。保留这个集合是为了将来加新槽时有个明确的挡板 ——
     * 新槽声明了但没写校验器时，`validateSlots` 会明确拒绝并说明原因，
     * 而不是静默失败。
     */
    val notYetImplemented: Set<ModManifest.Slot> = emptySet()

    // ---------- 工具 ----------

    /**
     * 规范化颜色成 `#AARRGGBB`。
     *
     * 接受 `#RGB` / `#RRGGBB` / `#AARRGGBB`，其它一律返回 null。
     * 用 `Color.parseColor` 而不是正则 —— 它会真的按 Android 规则解析，
     * 避免「正则过了但 parseColor 崩」的分裂。
     */
    // ---------- theme（4 个 App 主题色） ----------

    /**
     * 主题槽：替换 App 的四套主题主色（R-ARC-6 的 `ThemeConfig`）。
     *
     * 引擎的 `ThemeStore` 有 **4 个独立主题**（`THEME_*` 常量），
     * 每个有自己的 `accent_color`。MOD 可以只改其中一个或全改。
     *
     * ```json
     * "theme": {
     *   "light":  "#FF6750A4",
     *   "dark":   "#FFD0BCFF",
     *   "night":  "#FFBB86FC",
     *   "eink":   "#FF000000"
     * }
     * ```
     *
     * **只接受合法颜色**，任一非法就整个槽拒绝 ——
     * 部分应用会造成「亮色换了暗色没换」的不一致。
     */
    fun validateTheme(obj: JSONObject): ApplyResult {
        val known = listOf("light", "dark", "night", "eink")
        val payload = mutableMapOf<String, Any>()
        for (k in known) {
            val raw = obj.optString(k).trim()
            if (raw.isEmpty()) continue
            val normalized = normalizeColor(raw)
                ?: return ApplyResult.Reject("theme.$k 不是合法颜色：$raw")
            payload[k] = normalized
        }
        if (payload.isEmpty()) {
            return ApplyResult.Reject("theme 槽至少要有一个颜色（light/dark/night/eink）")
        }
        return ApplyResult.Ok(payload)
    }

    // ---------- lexicon（分类词典覆盖） ----------

    /**
     * 词典槽：替换/扩展书店的分类关键词（R-ARC-4 的 classification lexicons）。
     *
     * ```json
     * "lexicon": {
     *   "mode": "extend",           // extend（默认）| replace
     *   "categories": {
     *     "fantasy": ["新词1", "新词2"]
     *   }
     * }
     * ```
     *
     * ## 为什么限制成「分类 id + 关键词数组」
     * 不允许 MOD 直接塞一整份 JSON 文件 —— 那样一个坏 MOD 会让整个
     * 书店分类失效（`StoreLexicon.parse` 降级成「全部 other」）。
     * 只允许往已知分类里加词，未知分类 id 直接拒绝。
     */
    fun validateLexicon(
        obj: JSONObject,
        knownCategoryIds: Collection<String>,
    ): ApplyResult {
        val mode = obj.optString("mode", "extend").trim().ifEmpty { "extend" }
        if (mode != "extend" && mode != "replace") {
            return ApplyResult.Reject("lexicon.mode 只能是 extend 或 replace，实际=$mode")
        }
        val cats = obj.optJSONObject("categories")
            ?: return ApplyResult.Reject("lexicon 缺少 categories")

        val payload = mutableMapOf<String, Any>()
        val unknown = mutableListOf<String>()
        val map = mutableMapOf<String, List<String>>()
        cats.keys().forEach { id ->
            if (id !in knownCategoryIds) {
                unknown += id
                return@forEach
            }
            val arr = cats.optJSONArray(id) ?: return@forEach
            val words = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val w = arr.optString(i).trim()
                if (w.isNotEmpty()) words += w
            }
            if (words.isNotEmpty()) map[id] = words
        }
        if (unknown.isNotEmpty()) {
            return ApplyResult.Reject("lexicon 有未知分类：${unknown.joinToString(",")}")
        }
        if (map.isEmpty()) {
            return ApplyResult.Reject("lexicon 没有可用的关键词")
        }
        payload["mode"] = mode
        payload["categories"] = map
        return ApplyResult.Ok(payload)
    }

    // ---------- purify（净化规则） ----------

    /**
     * 净化槽：正文里的**替换规则**（Legado 的 `replaceRule`）。
     *
     * ```json
     * "purify": {
     *   "rules": [
     *     {"name": "去广告", "pattern": "本章未完.*?请收藏", "replacement": ""},
     *     {"name": "去网址", "pattern": "https?://\\S+", "replacement": ""}
     *   ]
     * }
     * ```
     *
     * ## 必须校验正则
     * 一个坏的 `pattern`（如 `"("`）会让引擎在**每次翻页**时抛
     * `PatternSyntaxException`，整本书读不了。所以这里先 `Regex()` 试编译。
     *
     * 同时限制规则数量和单个正则长度 —— 防止 MOD 塞一万条规则拖慢正文渲染。
     */
    fun validatePurify(obj: JSONObject): ApplyResult {
        val arr = obj.optJSONArray("rules")
            ?: return ApplyResult.Reject("purify 缺少 rules")
        if (arr.length() == 0) return ApplyResult.Reject("purify.rules 为空")
        if (arr.length() > MAX_PURIFY_RULES) {
            return ApplyResult.Reject("purify.rules 超过 ${MAX_PURIFY_RULES} 条")
        }

        val rules = ArrayList<Map<String, String>>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i)
                ?: return ApplyResult.Reject("purify.rules[$i] 不是对象")
            val pattern = o.optString("pattern")
            if (pattern.isEmpty()) {
                return ApplyResult.Reject("purify.rules[$i] 缺少 pattern")
            }
            if (pattern.length > MAX_PATTERN_LEN) {
                return ApplyResult.Reject("purify.rules[$i] 正则过长（>${MAX_PATTERN_LEN}）")
            }
            // ★ 试编译：坏正则会在这里被拦住，而不是等到用户翻页时崩
            runCatching { Regex(pattern) }.getOrElse {
                return ApplyResult.Reject("purify.rules[$i] 正则非法：${it.message?.take(60)}")
            }
            rules += mapOf(
                "name" to o.optString("name", "规则${i + 1}"),
                "pattern" to pattern,
                "replacement" to o.optString("replacement", ""),
            )
        }
        return ApplyResult.Ok(mapOf("rules" to rules))
    }

    /** 单个 MOD 最多允许的净化规则数。 */
    private const val MAX_PURIFY_RULES = 50

    /** 单条正则最长长度。 */
    private const val MAX_PATTERN_LEN = 500

    fun normalizeColor(raw: String): String? {
        val s = raw.trim().removePrefix("#")
        // 只接受 3/6/8 位十六进制 —— 与 Android `Color.parseColor` 的接受范围一致，
        // 但**不用** `Color.parseColor`：那是 Android framework 类，
        // 在纯 JVM 单测里是 stub（`RuntimeException: Stub!`），
        // 导致这一层没法测。自己解析反而可测且行为可控。
        if (s.length != 3 && s.length != 6 && s.length != 8) return null
        if (!s.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) return null
        return when (s.length) {
            3 -> {
                // #RGB → #RRGGBB（每位重复）
                val r = s[0].toString().repeat(2)
                val g = s[1].toString().repeat(2)
                val b = s[2].toString().repeat(2)
                "#FF${r}${g}${b}".uppercase()
            }
            6 -> "#FF${s}".uppercase()
            else -> "#${s}".uppercase()
        }
    }
}
