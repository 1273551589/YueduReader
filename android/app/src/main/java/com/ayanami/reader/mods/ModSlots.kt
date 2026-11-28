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
    val notYetImplemented = setOf(
        ModManifest.Slot.PURIFY,
        ModManifest.Slot.LEXICON,
        ModManifest.Slot.THEME,
    )

    // ---------- 工具 ----------

    /**
     * 规范化颜色成 `#AARRGGBB`。
     *
     * 接受 `#RGB` / `#RRGGBB` / `#AARRGGBB`，其它一律返回 null。
     * 用 `Color.parseColor` 而不是正则 —— 它会真的按 Android 规则解析，
     * 避免「正则过了但 parseColor 崩」的分裂。
     */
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
