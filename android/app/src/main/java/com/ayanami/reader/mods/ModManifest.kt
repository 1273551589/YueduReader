package com.ayanami.reader.mods

import org.json.JSONObject

/**
 * MOD 清单（`mod.json`）的解析与校验。
 *
 * ## 为什么是声明式 JSON 而不是 APK/dex 插件
 * 规格 R-ARC-4 明确写「**declarative** MODs」。另外：
 * - 执行代码的插件在 GPL-3.0 项目里是法律 + 安全双重负担
 * - 声明式可以**静态校验**，坏了就是坏了，不会崩到一半
 *
 * ## 解析策略：能坏就坏在解析层
 * [parse] **不抛异常**，任何问题都返回 [Result.Failure] 并带可读原因。
 * 调用方把坏的跳过、记日志、继续加载下一个 —— 一个坏 MOD 不能拖垮全部。
 */
internal object ModManifest {

    /** 槽位名（与规格 R-ARC-4 的六槽对齐）。 */
    internal enum class Slot(val key: String) {
        READING_BACKGROUND("readingBackground"),
        LAYOUT("layout"),
        SOURCE("source"),
        PURIFY("purify"),
        LEXICON("lexicon"),
        THEME("theme"),
        ;

        companion object {
            fun ofKey(key: String): Slot? = entries.firstOrNull { it.key == key }
        }
    }

    /** 一个可用的 MOD。 */
    internal data class Mod(
        val id: String,
        val name: String,
        val version: String,
        val author: String,
        val description: String,
        /** 槽位名 → 该槽的原始 JSON 对象。值由各槽的 applier 自己解析。 */
        val slots: Map<Slot, JSONObject>,
        /** MOD 所在目录名（用于读它自带的资源，如背景图 / 书源 json）。 */
        val dirName: String,
    ) {
        /** 这个 MOD 声明了哪些槽（给 UI 展示用）。 */
        val slotLabels: List<String> get() = slots.keys.map { it.key }
    }

    /** 解析结果。 */
    internal sealed interface Result {
        data class Ok(val mod: Mod) : Result
        data class Failure(val reason: String) : Result
    }

    /**
     * 解析一份 `mod.json`。
     *
     * @param json    文件内容
     * @param dirName MOD 目录名（`filesDir/mods/` 下的一级目录名）
     */
    fun parse(json: String, dirName: String): Result {
        val root = try {
            JSONObject(json)
        } catch (e: Exception) {
            return Result.Failure("mod.json 不是合法 JSON：${e.message?.take(80)}")
        }

        val id = root.optString("id").trim()
        if (id.isEmpty()) return Result.Failure("缺少 id")
        // id 要当目录名/存储键用，限制字符集防止路径穿越
        if (!id.matches(Regex("^[A-Za-z0-9._-]{1,64}$"))) {
            return Result.Failure("id 只能含字母数字 . _ -，且 ≤64 字符：$id")
        }

        val name = root.optString("name").trim()
        if (name.isEmpty()) return Result.Failure("缺少 name（$id）")

        val slotsObj = root.optJSONObject("slots")
            ?: return Result.Failure("缺少 slots 对象（$id）")
        if (slotsObj.length() == 0) return Result.Failure("slots 是空的（$id）")

        val slots = mutableMapOf<Slot, JSONObject>()
        val unknown = mutableListOf<String>()
        slotsObj.keys().forEach { key ->
            val slot = Slot.ofKey(key)
            if (slot == null) {
                unknown += key
            } else {
                val value = slotsObj.optJSONObject(key)
                if (value == null) {
                    // 槽值必须是对象，不能是字符串/数组
                    return Result.Failure("槽 `$key` 的值必须是对象（$id）")
                }
                slots[slot] = value
            }
        }
        if (slots.isEmpty()) {
            return Result.Failure("没有任何已知槽位（未知：${unknown.joinToString(",")}）")
        }

        return Result.Ok(
            Mod(
                id = id,
                name = name,
                version = root.optString("version", "0.0.0"),
                author = root.optString("author", "unknown"),
                description = root.optString("description", ""),
                slots = slots,
                dirName = dirName,
            ),
        )
    }

    /**
     * 未知槽位是「忽略」还是「失败」？
     *
     * ## 选择：忽略，但记下来
     * 未来版本可能加新槽。老加载器遇到新槽应该**跳过而不是拒绝整个 MOD** ——
     * 否则用户装了一个「部分可用」的 MOD 会莫名其妙整包失效。
     * 但要在日志里说出来，免得用户以为它生效了。
     */
    fun unknownSlots(json: String): List<String> = runCatching {
        val slots = JSONObject(json).optJSONObject("slots") ?: return emptyList()
        slots.keys().asSequence().filter { Slot.ofKey(it) == null }.toList()
    }.getOrDefault(emptyList())
}
