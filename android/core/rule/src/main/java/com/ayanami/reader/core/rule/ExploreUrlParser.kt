package com.ayanami.reader.core.rule

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * `exploreUrl` 解析 —— 对齐 Legado `BookSourceExtensions.exploreKinds()`。
 *
 * ### Legado 支持的全部写法
 *
 * 1. **纯文本**（最常见）
 *    ```
 *    玄幻::https://a.com/xhuan.html
 *    都市::https://a.com/dushi.html
 *    ```
 *    分隔符既可以是 `\n` 也可以是 `&&`（正则 `(&&|\n)+`），两者可混用。
 *
 * 2. **JSON 数组**
 *    ```json
 *    [{"title":"玄幻","url":"/list/xhuan.html"}]
 *    ```
 *    早期书源用 `name` 而不是 `title`，两个都得认。
 *
 * 3. **`@js:` / `<js>…</js>` 动态生成**
 *    脚本返回上面两种字符串之一。脚本里可以调 `java.ajax` 拿远端配置，
 *    所以解析必须发生在**网络/Js 可用之后**，不能构造时就算好。
 *
 * ### 为什么要独立成对象
 *
 * v0.7.x 只在 `SourceSession.exploreCategories()` 里实现第 1 种，
 * 于是「书城发现页一片空白」在 JSON/JS 源上必然发生。
 * 抽出来之后，`JsRuntime` 与 `SourceSession` 都能用，且能脱离 Android 单测。
 */
object ExploreUrlParser {

    /** 一条分类。[url] 为 null 表示这只是个标题分组（Legado 里叫「二级分类」）。 */
    data class Kind(val title: String, val url: String?)

    /** 解析结果。区分「成功但为空」和「脚本/JSON 出错」—— UI 要能说清。 */
    sealed class Result {
        data class Ok(val kinds: List<Kind>) : Result()
        data class Failed(val reason: String) : Result()
    }

    /**
     * 解析。
     *
     * @param raw        原始 `exploreUrl`
     * @param evalJs     执行 `@js:` / `<js>` 脚本的函数。传 null 表示没有 JS 环境，
     *                   遇到脚本规则返回 [Result.Failed]（不静默返回空 ——
     *                   否则用户会以为「这个源本来就没分类」）。
     */
    fun parse(raw: String?, evalJs: ((String) -> String?)? = null): Result {
        if (raw.isNullOrBlank()) return Result.Ok(emptyList())
        val trimmed = raw.trim()

        // ---- 3. 脚本形态 ----
        val script = when {
            trimmed.startsWith("@js:", ignoreCase = true) -> trimmed.substring(4)
            trimmed.startsWith("<js>", ignoreCase = true) -> {
                val close = trimmed.lastIndexOf("</js>", ignoreCase = true)
                if (close < 0) return Result.Failed("<js> 缺少 </js> 闭合")
                trimmed.substring(4, close)
            }
            else -> null
        }
        if (script != null) {
            if (evalJs == null) return Result.Failed("exploreUrl 是脚本，但当前上下文没有 JS 运行时")
            val out = evalJs(script)
                ?: return Result.Failed("exploreUrl 脚本执行失败")
            val text = out.trim()
            if (text.isEmpty()) return Result.Failed("exploreUrl 脚本返回空")
            // 脚本一般返回 JSON 数组或纯文本，递归解一次
            return parse(text, null)
        }

        // ---- 2. JSON 数组 ----
        if (trimmed.startsWith("[")) {
            return parseJsonArray(trimmed)
        }

        // ---- 1. 纯文本 ----
        return Result.Ok(parseLines(trimmed))
    }

    /**
     * 纯文本解析。
     *
     * 分隔符 `(&&|\n)+`。用正则而不是先 split("&&") 再 split('\n')：
     * 后者在 `a&&b\nc` 这类混写里会吃掉空段，且 `a&&&&b` 会切出空串。
     */
    private fun parseLines(text: String): List<Kind> {
        val out = ArrayList<Kind>()
        text.split(Regex("(&&|\\r?\\n)+"))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .forEach { line ->
                // `::` 分隔 名称 与 地址。只切第一个 —— 地址里可能出现 `::`
                // （IPv6 字面量、或者规则里带 `::` 的 js），切多了地址就残了。
                val idx = line.indexOf("::")
                if (idx > 0) {
                    val title = line.substring(0, idx).trim()
                    val url = line.substring(idx + 2).trim()
                    if (title.isNotEmpty()) {
                        out.add(Kind(title, url.ifEmpty { null }))
                    }
                } else if (line.startsWith("http", ignoreCase = true) || line.startsWith("/")) {
                    // 裸地址：没有分类名，归到「全部」
                    out.add(Kind("全部", line))
                }
                // 认不出的行跳过 —— 不污染分类列表
            }
        return out
    }

    /**
     * JSON 数组解析。
     *
     * 字段容错：`title` / `name` 都当分类名（Legado 两个时期的写法），
     * `url` / `link` 都当地址。缺失 `url` 的项当「纯分组标题」保留 ——
     * Legado 的二级分类就是这个形态，丢掉会让分类树断掉。
     */
    private fun parseJsonArray(text: String): Result {
        val el: JsonElement = runCatching { LenientJson.parseElement(text) }.getOrNull()
            ?: return Result.Failed("exploreUrl JSON 解析失败")
        val arr = runCatching { el.asJsonArray }.getOrNull()
            ?: return Result.Failed("exploreUrl 不是 JSON 数组")

        val out = ArrayList<Kind>()
        arr.forEach { item ->
            val obj: JsonObject = runCatching { item.asJsonObject }.getOrNull() ?: return@forEach
            val title = obj.str("title") ?: obj.str("name") ?: obj.str("kind") ?: ""
            val url = obj.str("url") ?: obj.str("link") ?: obj.str("href")
            if (title.isNotBlank()) {
                out.add(Kind(title.trim(), url?.trim()?.ifEmpty { null }))
            } else if (!url.isNullOrBlank()) {
                out.add(Kind("全部", url.trim()))
            }
        }
        return if (out.isEmpty()) Result.Failed("exploreUrl JSON 数组里没有可用分类") else Result.Ok(out)
    }

    private fun JsonObject.str(key: String): String? {
        val v = get(key) ?: return null
        if (v.isJsonNull) return null
        return runCatching { v.asString }.getOrNull()
    }

    /**
     * 把解析结果转成 `名称 to 地址` 的扁平列表。
     *
     * 纯分组标题（url == null）**进不了这个列表** —— 它没有可抓的地址。
     * 需要树形结构的调用方直接用 [Result.Ok.kinds]。
     */
    fun flatPairs(result: Result): List<Pair<String, String>> = when (result) {
        is Result.Ok -> result.kinds.mapNotNull { k -> k.url?.let { k.title to it } }
        is Result.Failed -> emptyList()
    }
}
