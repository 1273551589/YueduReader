package com.ayanami.reader.core.pipeline

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.ayanami.reader.core.rule.LenientJson

/**
 * 书源 JSON 的字段兼容层。
 *
 * ### 为什么需要它（「34 个书源读不到」的一个真实成因）
 *
 * Legado 的 `BookSource` 实体里字段叫 `enabled`，但**导出的 JSON 里叫
 * `bookSourceEnabled`**（`@SerializedName` 历史遗留）。社区流传的书源包
 * 两种写法都有，还有不少是 `bookSourceEnabled` + 老版本 `enabled` 并存。
 *
 * 我们的 `BookSource` 用 `@SerializedName("bookSourceEnabled")`，
 * 于是拿到 `"enabled": false` 的包时 —— **Gson 看不到这个键**，
 * 字段保持默认值 `true`。后果：
 *
 * - 用户明确关掉的源，导入后又变成启用
 * - 更糟的是「只写了 `enabled: false` 的源」被当成启用，搜索时疯狂超时
 *
 * 所以导入走这里做一次规范化：两个键都读，任一为 `false` 就视为禁用。
 * 导出则**两个键都写**，这样无论导入到 Legado 哪个版本都认。
 */
object BookSourceCompat {

    /** 布尔字段的两套键名。 */
    private val BOOL_ALIASES = mapOf(
        "bookSourceEnabled" to listOf("bookSourceEnabled", "enabled"),
        "enabledExplore" to listOf("enabledExplore", "exploreEnabled"),
        "enabledCookieJar" to listOf("enabledCookieJar", "cookieJarEnabled")
    )

    /** 字符串字段的别名。 */
    private val STRING_ALIASES = mapOf(
        "bookSourceComment" to listOf("bookSourceComment", "comment"),
        "bookSourceGroup" to listOf("bookSourceGroup", "group"),
        "bookSourceName" to listOf("bookSourceName", "name"),
        "bookSourceUrl" to listOf("bookSourceUrl", "url"),
        "bookSourceType" to listOf("bookSourceType", "type"),
        "lastUpdateTime" to listOf("lastUpdateTime", "updateTime")
    )

    /**
     * 规范化一个书源对象的 JSON。
     *
     * 只补齐**缺失**的规范键，不删除原键 —— 原键留着，
     * 导出时才能原样还原用户那份包的写法。
     */
    fun normalize(obj: JsonObject): JsonObject {
        BOOL_ALIASES.forEach { (canonical, aliases) ->
            // ⚠️ 不能写成 `if (obj.has(canonical)) return@forEach`。
            //
            // 真实冲突：包里 `enabled: false` 与 `bookSourceEnabled: true` 并存，
            // 用户的意思是「关掉」。规范键存在就跳过的话，`false` 会被无视，
            // 源又变成启用 —— 这正是「用户关掉的源导入后自己开了」。
            //
            // 所以规则是：**所有键里只要有一个明确的 false，结果就是 false**；
            // 否则取第一个读得出的值。
            val all = aliases.mapNotNull { k -> readBool(obj.get(k)) }
            if (all.isEmpty()) return@forEach
            val value = if (all.any { !it }) false else true
            obj.addProperty(canonical, value)
        }

        STRING_ALIASES.forEach { (canonical, aliases) ->
            if (obj.has(canonical)) return@forEach
            val value = aliases.asSequence()
                .mapNotNull { k -> readString(obj.get(k)) }
                .firstOrNull()
                ?: return@forEach
            obj.addProperty(canonical, value)
        }

        return obj
    }

    /**
     * 导出前扩充：给几个关键布尔键补上别名写法。
     *
     * 这样导出的包拿到旧版 Legado 也认。
     */
    fun expandForExport(obj: JsonObject): JsonObject {
        val enabled = readBool(obj.get("bookSourceEnabled"))
        if (enabled != null && !obj.has("enabled")) {
            obj.addProperty("enabled", enabled)
        }
        return obj
    }

    /**
     * 解析一段 JSON 文本，容忍单对象 / 数组 / 带 BOM。
     *
     * @return 规范化后的对象列表；完全解析不出来时返回空列表。
     */
    fun parse(text: String): List<JsonObject> {
        val clean = text.trim().removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) return emptyList()

        val el: JsonElement = LenientJson.parseElement(clean) ?: return emptyList()

        val objects = ArrayList<JsonObject>()
        if (el.isJsonArray) {
            el.asJsonArray.forEach { item ->
                if (item.isJsonObject) objects.add(normalize(item.asJsonObject))
            }
        } else if (el.isJsonObject) {
            val obj = el.asJsonObject
            // 兼容 `{"data": [...]}` 这种包装过的包
            val nested = listOf("data", "sources", "bookSources")
                .firstNotNullOfOrNull { key ->
                    obj.get(key)?.takeIf { it.isJsonArray }?.asJsonArray
                }
            if (nested != null) {
                nested.forEach { item ->
                    if (item.isJsonObject) objects.add(normalize(item.asJsonObject))
                }
            } else {
                objects.add(normalize(obj))
            }
        }
        return objects
    }

    private fun readBool(el: JsonElement?): Boolean? {
        if (el == null || el.isJsonNull) return null
        return runCatching {
            if (el.isJsonPrimitive && el.asJsonPrimitive.isBoolean) el.asBoolean
            // 有些包写成 "true" / 1
            else el.asString.trim().let {
                when (it.lowercase()) {
                    "true", "1", "yes" -> true
                    "false", "0", "no" -> false
                    else -> null
                }
            }
        }.getOrNull()
    }

    private fun readString(el: JsonElement?): String? {
        if (el == null || el.isJsonNull) return null
        return runCatching { el.asString }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}
