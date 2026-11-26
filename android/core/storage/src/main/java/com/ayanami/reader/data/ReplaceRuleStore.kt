package com.ayanami.reader.data

import com.ayanami.reader.core.model.ReplaceRule
import com.ayanami.reader.core.rule.LenientJson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * 替换/净化规则的持久化。
 *
 * ### 与 [Settings] 的分工
 *
 * `Settings` 只存一个**总开关**（`replaceRuleEnabled`）。规则本身体积可能很大
 * （用户导入 Legado 规则包动辄上百条），塞进 SharedPreferences 会让
 * 每次读设置都反序列化一遍 JSON —— 首屏明显卡。所以规则单独落文件。
 *
 * ### 内置规则的处理
 *
 * 内置规则**不进文件**。它由 [ReplaceRule.BUILTIN] 在读取时并进来：
 * - 用户「删除规则」只能删自己导入的那些，删不掉内置的
 * - 用户「启用/禁用」内置规则时，只把**被改过状态的内置 id** 记进文件
 *
 * 这样升级版本时新增的内置规则会自动出现，不需要数据迁移。
 */
class ReplaceRuleStore(private val dir: File) {

    private val gson = LenientJson.lenient
    private val file: File get() = File(dir, FILE_NAME).also { dir.mkdirs() }

    /** 文件里存的是「用户规则 + 内置规则的覆盖状态」。 */
    private data class Persisted(
        /** 用户自己导入/新增的规则。 */
        val userRules: List<ReplaceRule> = emptyList(),
        /**
         * 被用户改过启用状态的内置规则 id。
         *
         * 只记录改动，不记录原始值 —— 内置规则的默认状态定义在代码里，
         * 用户只表达「和我默认的不一样」。
         */
        val builtinDisabled: Set<Long> = emptySet()
    )

    /**
     * 读取**全部生效规则**（内置 + 用户），已按 [ReplaceRule.order] 排序。
     *
     * @param applyBuiltinDisabled 是否尊重用户对内置规则的禁用。
     *        传 false 用于「恢复默认」的预览。
     */
    fun load(applyBuiltinDisabled: Boolean = true): List<ReplaceRule> {
        val p = read()
        val builtin = ReplaceRule.BUILTIN.map { r ->
            if (applyBuiltinDisabled && r.id in p.builtinDisabled) {
                r.copy(isEnabled = false)
            } else r
        }
        return (builtin + p.userRules)
            .sortedWith(compareBy({ it.order }, { it.name }))
    }

    /** 只取用户规则（用于设置页列表里区分来源）。 */
    fun userRules(): List<ReplaceRule> = read().userRules

    /** 只取内置规则（带当前启用状态）。 */
    fun builtinRules(): List<ReplaceRule> {
        val disabled = read().builtinDisabled
        return ReplaceRule.BUILTIN.map { if (it.id in disabled) it.copy(isEnabled = false) else it }
    }

    /**
     * 新增/更新一条**用户**规则。
     *
     * 内置规则的编辑会被忽略（返回 false）—— 它们由代码定义，
     * 用户能改的只有启用状态。
     */
    fun upsert(rule: ReplaceRule): Boolean {
        if (ReplaceRule.isBuiltin(rule.id)) return false
        val p = read()
        val id = if (rule.id <= 0) nextId(p.userRules) else rule.id
        val next = p.userRules.filterNot { it.id == id } + rule.copy(id = id)
        write(p.copy(userRules = next))
        return true
    }

    /** 启用/禁用。内置规则只记录覆盖状态。 */
    fun setEnabled(id: Long, enabled: Boolean): Boolean {
        val p = read()
        if (ReplaceRule.isBuiltin(id)) {
            val related = if (enabled) p.builtinDisabled - id else p.builtinDisabled + id
            if (related == p.builtinDisabled) return false
            write(p.copy(builtinDisabled = related))
            return true
        }
        val target = p.userRules.firstOrNull { it.id == id } ?: return false
        write(
            p.copy(
                userRules = p.userRules.map {
                    if (it.id == id) target.copy(isEnabled = enabled) else it
                }
            )
        )
        return true
    }

    /** 删除。内置规则**删不掉**（返回 false）。 */
    fun delete(id: Long): Boolean {
        if (ReplaceRule.isBuiltin(id)) return false
        val p = read()
        val next = p.userRules.filterNot { it.id == id }
        if (next.size == p.userRules.size) return false
        write(p.copy(userRules = next))
        return true
    }

    /** 恢复默认：清空用户规则 + 清空内置的禁用覆盖。 */
    fun resetToDefault() {
        write(Persisted())
    }

    /** 清空用户规则，保留内置。 */
    fun clearUserRules() {
        write(read().copy(userRules = emptyList()))
    }

    /**
     * 导入 Legado 格式的规则包。
     *
     * 接受形态：
     * - `[规则, 规则]`
     * - `{"规则名": [规则...]}`（Legado 的分组导出）
     * - 单条 `{规则}`
     *
     * 按 `name` 去重（同名视为同一条，用新内容覆盖）—— Legado 的 id 是
     * 时间戳，直接拿来用会和已有规则撞车。
     *
     * @return 导入结果
     */
    fun import(json: String): ImportResult {
        val text = json.trim().removePrefix("\uFEFF").trim()
        if (text.isEmpty()) return ImportResult(0, 0, listOf("内容为空"))

        val root = runCatching { LenientJson.parseElement(text) }.getOrNull()
            ?: return ImportResult(0, 0, listOf("JSON 解析失败"))

        val objects = ArrayList<com.google.gson.JsonObject>()
        when {
            root.isJsonArray -> root.asJsonArray.forEach {
                if (it.isJsonObject) objects.add(it.asJsonObject)
            }
            root.isJsonObject -> {
                val obj = root.asJsonObject
                // 单条规则有 pattern 字段；分组导出是 名字 -> 数组
                if (obj.has("pattern") || obj.has("name")) {
                    objects.add(obj)
                } else {
                    obj.entrySet().forEach { (_, v) ->
                        if (v.isJsonArray) v.asJsonArray.forEach {
                            if (it.isJsonObject) objects.add(it.asJsonObject)
                        }
                    }
                }
            }
        }

        if (objects.isEmpty()) return ImportResult(0, 0, listOf("未找到规则条目"))

        val errors = ArrayList<String>()
        val parsed = ArrayList<ReplaceRule>()
        objects.forEachIndexed { idx, obj ->
            val rule = runCatching {
                gson.fromJson(obj, ReplaceRule::class.java)
            }.getOrNull()
            when {
                rule == null -> errors.add("第 ${idx + 1} 条反序列化失败")
                rule.pattern.isBlank() -> errors.add("第 ${idx + 1} 条缺少 pattern")
                else -> parsed.add(rule)
            }
        }

        if (parsed.isEmpty()) return ImportResult(0, 0, errors)

        val p = read()
        // 按 name 去重；无名规则用 pattern 当键
        val keyOf = { r: ReplaceRule -> r.name.ifBlank { r.pattern } }
        val existing = p.userRules.associateBy(keyOf).toMutableMap()
        var added = 0
        var updated = 0
        parsed.forEach { incoming ->
            val key = keyOf(incoming)
            val old = existing[key]
            if (old == null) {
                existing[key] = incoming.copy(id = nextId(existing.values.toList()))
                added++
            } else {
                // 保留原 id（引用稳定性），内容用新的
                existing[key] = incoming.copy(id = old.id)
                updated++
            }
        }
        write(p.copy(userRules = existing.values.toList()))
        return ImportResult(added, updated, errors)
    }

    /** 导出用户规则（内置的不导出 —— 对方版本可能没有这批 id）。 */
    fun export(): String = gson.toJson(userRules())

    data class ImportResult(
        val added: Int,
        val updated: Int,
        val errors: List<String>
    ) {
        val ok: Boolean get() = added + updated > 0
        val summary: String
            get() = buildString {
                if (added > 0) append("新增 $added 条")
                if (updated > 0) {
                    if (isNotEmpty()) append("，")
                    append("更新 $updated 条")
                }
                if (errors.isNotEmpty()) {
                    if (isNotEmpty()) append("；")
                    append("${errors.size} 条失败")
                }
                if (isEmpty()) append("没有可用规则")
            }
    }

    // ---------------- 内部 ----------------

    private fun read(): Persisted {
        if (!file.exists()) return Persisted()
        val text = runCatching { file.readText() }.getOrNull() ?: return Persisted()
        return runCatching {
            gson.fromJson<Persisted>(text, object : TypeToken<Persisted>() {}.type)
        }.getOrNull() ?: Persisted()
    }

    private fun write(p: Persisted) {
        file.writeText(gson.toJson(p))
    }

    /**
     * 分配新 id。
     *
     * 从 1 开始递增，跳过已被占用的 —— 用户的 id 是正数，
     * 内置的是负数，两个区间天然不重叠。
     */
    private fun nextId(existing: List<ReplaceRule>): Long {
        val used = existing.map { it.id }.toSet()
        var candidate = 1L
        while (candidate in used) candidate++
        return candidate
    }

    companion object {
        const val FILE_NAME = "replaceRules.json"
    }
}
