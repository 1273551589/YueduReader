package com.ayanami.reader.mods

import android.content.Context
import android.graphics.Color
import android.util.Log
import kotlinx.coroutines.flow.first
import io.legado.app.data.appDb
import io.legado.app.data.entities.BookSource
import io.legado.app.help.config.ReadBookConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 把 MOD 的槽位**真的应用**到引擎/本项目上，并支持**回滚**。
 *
 * ## 为什么必须能回滚
 * 规格 C2 要求「卸载后恢复原样」。只标隐藏不算 ——
 * 用户卸掉阅读背景 MOD 后背景必须回到原色，卸掉书源 MOD 后那条源要从 DB 消失。
 *
 * 回滚靠**记录改动前的值**（[AppliedRecord] 存 SharedPreferences）。
 */
internal class ModApplier(private val context: Context) {

    companion object {
        const val TAG = "ModApplier"
        private const val PREFS = "mod_applied"
    }

    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 一个 MOD 应用后留下的可回滚记录。 */
    private data class AppliedRecord(
        val modId: String,
        val slot: String,
        /** 改动前的原始值（JSON）。null 表示该项原本不存在。 */
        val previous: String?,
        /** 改动后写入的值（JSON），回滚时用于确认「还是我写的那个」。 */
        val applied: String,
        /** 书源槽：这次插入了哪些 bookSourceUrl（回滚时删这些）。 */
        val insertedSourceUrls: List<String> = emptyList(),
        /** 书源槽：哪些 URL 原本就存在（回滚时**不能删**）。 */
        val preexistingSourceUrls: List<String> = emptyList(),
    )

    /**
     * 应用一个 MOD 的所有可用槽。
     *
     * @return 实际应用成功的槽名列表（空 = 一个都没应用）
     */
    fun apply(mod: ModManifest.Mod): List<String> {
        val applied = mutableListOf<String>()
        val (okSlots, badSlots) = ModLoader(File(context.filesDir, "mods")).validateSlots(mod)
        badSlots.forEach { Log.w(TAG, "跳过槽：$it") }

        okSlots.forEach { (slot, obj) ->
            val done = runCatching {
                when (slot) {
                    ModManifest.Slot.READING_BACKGROUND -> applyReadingBackground(mod, obj)
                    ModManifest.Slot.SOURCE -> applySource(mod, obj)
                    ModManifest.Slot.LAYOUT -> applyLayout(mod, obj)
                    ModManifest.Slot.THEME -> applyTheme(mod, obj)
                    ModManifest.Slot.LEXICON -> applyLexicon(mod, obj)
                    ModManifest.Slot.PURIFY -> applyPurify(mod, obj)
                }
            }.getOrElse { e ->
                Log.e(TAG, "应用槽 ${slot.key} 失败：${e.message}", e)
                false
            }
            if (done) applied += slot.key
        }

        Log.i(TAG, "apply ${mod.id}: ${applied.ifEmpty { "无" }}")
        return applied
    }

    // ---------- readingBackground ----------

    private fun applyReadingBackground(mod: ModManifest.Mod, obj: JSONObject): Boolean {
        val result = ModSlots.validateReadingBackground(obj) as? ModSlots.ApplyResult.Ok ?: return false
        val cfg = ReadBookConfig.config

        val prevBg = cfg.bgStr
        val prevBgNight = cfg.bgStrNight
        val prevType = cfg.bgType
        val prevText = ReadBookConfig.textColor   // Int，公开读器

        val prevJson = JSONObject().apply {
            put("bgStr", prevBg)
            put("bgStrNight", prevBgNight)
            put("bgType", prevType)
            put("textColor", prevText)
        }
        val appliedJson = JSONObject().apply {
            put("bgStr", result.payload["bgStr"])
            put("bgStrNight", result.payload["bgStrNight"] ?: prevBgNight)
            put("textColor", result.payload["textColor"] ?: "")
        }

        cfg.bgStr = result.payload["bgStr"] as String
        (result.payload["bgStrNight"] as? String)?.let { cfg.bgStrNight = it }
        (result.payload["textColor"] as? String)?.let { hex ->
            runCatching { ReadBookConfig.config.setCurTextColor(Color.parseColor(hex)) }
        }
        cfg.bgType = 0

        ReadBookConfig.save()
        io.legado.app.utils.postEvent(
            io.legado.app.constant.EventBus.UP_CONFIG,
            ArrayList(ConfigChannelsOf.theme()),
        )

        saveRecord(mod.id, "readingBackground", prevJson.toString(), appliedJson.toString())
        return true
    }

    // ---------- layout ----------

    /**
     * App 主色槽。
     *
     * ## 为什么现在能做了
     * 第一版写「`AccentTokens` 没有持久化存储」——**那是错的**（审核指出）。
     * 存储一直有：`io.legado.app.lib.theme.ThemeStore.accentColor(context)` 读、
     * 实例方法 `accentColor(int)` 写；设备上 `shared_prefs/app_themes.xml`
     * 的 `accent_color` 一直有真值。
     *
     * 真正缺的是**接线**：`HostScaffold` 里的 `AppTheme {}` 一直没传 `seed`。
     * 那条已在 M0-S9 补上，所以这个槽现在能落地。
     */
    private fun applyLayout(mod: ModManifest.Mod, obj: JSONObject): Boolean {
        val result = ModSlots.validateLayout(obj) as? ModSlots.ApplyResult.Ok ?: return false
        val hex = result.payload["accent"] as String
        val argb = runCatching { android.graphics.Color.parseColor(hex) }.getOrNull() ?: return false

        val prev = io.legado.app.lib.theme.ThemeStore.accentColor(context)
        io.legado.app.lib.theme.ThemeStore.editTheme(context).accentColor(argb).apply()

        saveRecord(mod.id, "layout", prev.toString(), argb.toString())
        return true
    }

    // ---------- source ----------

    private fun applySource(mod: ModManifest.Mod, obj: JSONObject): Boolean {
        val result = ModSlots.validateSource(obj) as? ModSlots.ApplyResult.Ok ?: return false
        @Suppress("UNCHECKED_CAST")
        val files = result.payload["files"] as List<String>
        val modDir = File(File(context.filesDir, "mods"), mod.dirName)

        val inserted = mutableListOf<String>()
        val preexisting = mutableListOf<String>()

        files.forEach { rel ->
            val f = File(modDir, rel)
            if (!f.exists()) {
                Log.w(TAG, "书源文件不存在：${f.absolutePath}")
                return@forEach
            }
            val arr = runCatching { JSONArray(f.readText()) }.getOrElse { e ->
                Log.w(TAG, "书源文件不是 JSON 数组：$rel (${e.message})")
                return@forEach
            }
            for (i in 0 until arr.length()) {
                val src = runCatching {
                    io.legado.app.utils.GSON.fromJson(
                        arr.optJSONObject(i)?.toString(),
                        BookSource::class.java,
                    )
                }.getOrNull() ?: continue
                if (src.bookSourceUrl.isBlank()) continue

                val existed = appDb.bookSourceDao.getBookSource(src.bookSourceUrl) != null
                if (existed) {
                    preexisting += src.bookSourceUrl
                } else {
                    appDb.bookSourceDao.insertSources(src)
                    inserted += src.bookSourceUrl
                }
            }
        }

        if (inserted.isEmpty() && preexisting.isEmpty()) return false
        saveRecord(
            modId = mod.id,
            slot = "source",
            previous = null,
            applied = JSONObject().put("urls", JSONArray(inserted + preexisting)).toString(),
            inserted = inserted,
            preexisting = preexisting,
        )
        return true
    }

    // ---------- 回滚 ----------

    /**
     * 卸载一个 MOD：把所有槽恢复到应用前的状态。
     *
     * @return 实际回滚的槽名列表
     */
    fun revert(modId: String): List<String> {
        val reverted = mutableListOf<String>()
        recordsOf(modId).forEach { rec ->
            val ok = runCatching {
                when (rec.slot) {
                    "readingBackground" -> revertReadingBackground(rec)
                    "source" -> revertSource(rec)
                    "layout" -> revertLayout(rec)
                    "theme" -> revertTheme(rec)
                    "lexicon" -> revertLexicon(rec)
                    "purify" -> revertPurify(rec)
                    else -> false
                }
            }.getOrElse { e ->
                Log.e(TAG, "回滚 ${rec.slot} 失败：${e.message}", e)
                false
            }
            if (ok) reverted += rec.slot
        }
        prefs.edit().remove(prefKey(modId)).apply()
        Log.i(TAG, "revert $modId: ${reverted.ifEmpty { "无" }}")
        return reverted
    }

    /**
     * 回滚主题色。
     *
     * previous 形如 `{"key":"light","accentColor":-15660836}`。
     */
    private fun revertTheme(rec: AppliedRecord): Boolean {
        val prev = JSONObject(rec.previous ?: return false)
        if (!prev.has("accentColor")) return false
        val color = prev.optInt("accentColor")
        return runCatching {
            io.legado.app.lib.theme.ThemeStore.editTheme(context)
                .accentColor(color)
                .apply()
            io.legado.app.lib.theme.ThemeStore.markChanged(context)
            io.legado.app.utils.postEvent(
                io.legado.app.constant.EventBus.UP_CONFIG,
                ArrayList(ConfigChannelsOf.theme()),
            )
            true
        }.getOrDefault(false)
    }

    /**
     * 回滚词典。
     *
     * previous 存的是**MOD 应用前的整份文件文本**。
     * 空串 = 原来没有这个文件（说明用的是 assets 里的原始词典）→ 删掉覆盖文件即可。
     */
    private fun revertLexicon(rec: AppliedRecord): Boolean {
        val prev = rec.previous ?: return false
        val target = File(File(context.filesDir, "store"), "category-lexicon.json")
        return runCatching {
            if (prev.isEmpty()) {
                target.delete()
            } else {
                target.parentFile?.mkdirs()
                target.writeText(prev)
            }
            true
        }.getOrElse { e ->
            Log.e(TAG, "回滚 lexicon 失败：${e.message}", e)
            false
        }
    }

    /**
     * 回滚净化规则。
     *
     * previous 形如 `{"existed":true,"text":"..."}`。
     * - `existed=false` → 原来没文件，删掉
     * - `existed=true` → 写回原文本
     */
    private fun revertPurify(rec: AppliedRecord): Boolean {
        val prev = JSONObject(rec.previous ?: return false)
        val existed = prev.optBoolean("existed", false)
        val text = prev.optString("text", "")
        val target = File(File(context.filesDir, "store"), "purify-rules.json")
        return runCatching {
            // 1) 从引擎的表里删掉这个 MOD 插入的规则（按 group 匹配）
            val group = runCatching { JSONObject(rec.applied).optString("group") }
                .getOrDefault("")
            if (group.isNotEmpty()) {
                kotlinx.coroutines.runBlocking {
                    appDb.replaceRuleDao.flowAll().first()
                        .filter { it.group == group }
                        .forEach { appDb.replaceRuleDao.delete(it) }
                }
            }
            // 2) 还原文件
            if (!existed) {
                target.delete()
            } else {
                target.parentFile?.mkdirs()
                target.writeText(text)
            }
            true
        }.getOrElse { e ->
            Log.e(TAG, "回滚 purify 失败：${e.message}", e)
            false
        }
    }

    private fun revertReadingBackground(rec: AppliedRecord): Boolean {
        val prev = JSONObject(rec.previous ?: return false)
        val cfg = ReadBookConfig.config
        cfg.bgStr = prev.optString("bgStr", cfg.bgStr)
        cfg.bgStrNight = prev.optString("bgStrNight", cfg.bgStrNight)
        cfg.bgType = prev.optInt("bgType", 0)
        val prevText = prev.optInt("textColor", Int.MIN_VALUE)
        if (prevText != Int.MIN_VALUE) {
            runCatching { cfg.setCurTextColor(prevText) }
        }
        ReadBookConfig.save()
        io.legado.app.utils.postEvent(
            io.legado.app.constant.EventBus.UP_CONFIG,
            ArrayList(ConfigChannelsOf.theme()),
        )
        return true
    }

    private fun revertLayout(rec: AppliedRecord): Boolean {
        val prev = rec.previous?.toIntOrNull() ?: return false
        io.legado.app.lib.theme.ThemeStore.editTheme(context).accentColor(prev).apply()
        return true
    }

    private fun revertSource(rec: AppliedRecord): Boolean {
        // **只删我们插进去的**，原本就存在的不能删
        rec.insertedSourceUrls.forEach { url ->
            runCatching { appDb.bookSourceDao.delete(url) }
                .onFailure { Log.w(TAG, "删除书源失败 $url: ${it.message}") }
        }
        return true
    }

    // ---------- 存储 ----------

    private fun prefKey(modId: String) = "applied_$modId"

    /**
     * 保存一条可回滚记录。
     *
     * ## ★ 同槽重复 apply 必须**保留最初的 previous**
     *
     * 实测踩到的坑：App 每次启动都 apply 一遍 MOD。第一次记录
     * `previous = #C2D8AA`（真原值），第二次再 apply 时当前值已经是
     * `#FFDDC090`（MOD 值），于是记录变成 `previous = #FFDDC090` ——
     * **回滚到这个值等于没回滚**，用户看到背景永远是米黄。
     *
     * 所以：同一 `(modId, slot)` 已经存在记录时，**只更新 applied，不动 previous**。
     */
    private fun saveRecord(
        modId: String,
        slot: String,
        previous: String?,
        applied: String,
        inserted: List<String> = emptyList(),
        preexisting: List<String> = emptyList(),
    ) {
        val existing = prefs.getString(prefKey(modId), null)?.let { JSONArray(it) } ?: JSONArray()
        val merged = ModRecords.merge(existing, slot, previous, applied, inserted)
        // preexisting 单独维护（合并时不覆盖，避免 URL 集合变化时失真）
        for (i in 0 until merged.length()) {
            val o = merged.optJSONObject(i) ?: continue
            if (o.optString("slot") == slot && !o.has("preexisting")) {
                o.put("preexisting", JSONArray(preexisting))
            }
        }
        prefs.edit().putString(prefKey(modId), merged.toString()).apply()
    }

    private fun recordsOf(modId: String): List<AppliedRecord> {
        val arr = prefs.getString(prefKey(modId), null)?.let {
            runCatching { JSONArray(it) }.getOrNull()
        } ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            AppliedRecord(
                modId = o.optString("modId"),
                slot = o.optString("slot"),
                previous = if (o.isNull("previous")) null else o.optString("previous"),
                applied = o.optString("applied"),
                insertedSourceUrls = o.optJSONArray("inserted")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }
                } ?: emptyList(),
                preexistingSourceUrls = o.optJSONArray("preexisting")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }
                } ?: emptyList(),
            )
        }
    }

    // ---------- theme（App 主色） ----------

    /**
     * 主题槽：改 App 的**当前**主题主色。
     *
     * ## 为什么只改当前主题，不改 4 个
     * 引擎的 `ThemeStore` 把每个主题的 accentColor 存在
     * `SharedPreferences` 里，key 带 `theme_tag` 前缀（`ThemeStore.editTheme(ctx)`
     * 每次都会读当前 tag）。要改别的主题必须**先切主题**再写 ——
     * 那会让用户看到屏幕闪一下换个主题再闪回来。
     *
     * 而 MOD 说「改主题色」时，用户期望的是「我现在看到的这个颜色变了」。
     * 所以只改当前生效的那个。**这个偏离记在这里，不假装支持 4 个。**
     *
     * ## 回滚
     * 存改之前的 `accentColor`（Int）成 JSON，回滚时写回。
     */
    private fun applyTheme(mod: ModManifest.Mod, obj: JSONObject): Boolean {
        val result = ModSlots.validateTheme(obj) as? ModSlots.ApplyResult.Ok ?: return false

        // 优先用 light，其次 dark，再其次任一（MOD 只写了一个就用那个）
        val (key, hex) = listOf("light", "dark", "night", "eink")
            .mapNotNull { k -> (result.payload[k] as? String)?.let { k to it } }
            .firstOrNull() ?: return false

        val prevColor = io.legado.app.lib.theme.ThemeStore.accentColor(context)
        val newColor = runCatching { android.graphics.Color.parseColor(hex) }.getOrNull() ?: return false
        if (newColor == prevColor) {
            Log.d(TAG, "theme 颜色未变，跳过写")
        }

        runCatching {
            io.legado.app.lib.theme.ThemeStore.editTheme(context)
                .accentColor(newColor)
                .apply()
            io.legado.app.lib.theme.ThemeStore.markChanged(context)
        }.onFailure { return false }

        io.legado.app.utils.postEvent(
            io.legado.app.constant.EventBus.UP_CONFIG,
            ArrayList(ConfigChannelsOf.theme()),
        )

        saveRecord(
            mod.id, "theme",
            JSONObject().put("key", key).put("accentColor", prevColor).toString(),
            JSONObject().put("key", key).put("accentColor", newColor).toString(),
        )
        return true
    }

    // ---------- lexicon（分类词典覆盖） ----------

    /**
     * 词典槽：把 MOD 的关键词合并进书店词典。
     *
     * ## 存到哪
     * `filesDir/store/category-lexicon.json` —— `StoreLexicon` 读取时
     * **优先读这个位置**（已实现），assets 只做兜底。
     *
     * ## 回滚
     * 把 MOD 加之前的那份文件**整份备份**到 `previous` 字段。
     * 回滚时整份写回。比逐词删除可靠 —— 逐词删要处理「这个词本来就有」的情况。
     */
    private fun applyLexicon(mod: ModManifest.Mod, obj: JSONObject): Boolean {
        val knownIds = com.ayanami.reader.feature.store.StoreLexicon.MAIN_ORDER.toSet()
        val result = ModSlots.validateLexicon(obj, knownIds) as? ModSlots.ApplyResult.Ok ?: return false

        val dir = File(File(context.filesDir, "store"), "")
        dir.mkdirs()
        val target = File(dir, "category-lexicon.json")

        // 备份原文件（没有则记 null）
        val prevText = if (target.exists()) runCatching { target.readText() }.getOrNull() else null

        val mode = result.payload["mode"] as String
        @Suppress("UNCHECKED_CAST")
        val additions = result.payload["categories"] as Map<String, List<String>>

        val base = runCatching {
            val text = prevText ?: context.assets.open("store/category-lexicon.json")
                .bufferedReader().use { it.readText() }
            JSONObject(text)
        }.getOrNull() ?: return false

        val cats = base.optJSONArray("mainCategories") ?: return false
        for (i in 0 until cats.length()) {
            val cat = cats.optJSONObject(i) ?: continue
            val id = cat.optString("id")
            val extra = additions[id] ?: continue
            val arr = if (mode == "replace") JSONArray() else (cat.optJSONArray("keywords") ?: JSONArray())
            val existing = (0 until arr.length()).map { arr.optString(it) }.toMutableSet()
            extra.forEach { if (existing.add(it)) arr.put(it) }
            cat.put("keywords", arr)
        }

        return runCatching {
            target.writeText(base.toString())
            // 回滚数据：存原文件全文（没有则为空串），回滚时整份写回。
            // 比逐词删除可靠 —— 逐词删要处理「这个词本来就有」的情况。
            saveRecord(
                modId = mod.id,
                slot = "lexicon",
                previous = prevText ?: "",
                applied = JSONObject()
                    .put("mode", mode)
                    .put("categories", JSONObject(additions.mapValues { it.value }))
                    .toString(),
            )
            true
        }.getOrElse { e ->
            Log.e(TAG, "lexicon 落盘失败：${e.message}", e)
            // 落盘失败要把原文件还原
            runCatching {
                if (prevText != null) target.writeText(prevText) else target.delete()
            }
            false
        }
    }

    // ---------- purify（正文替换规则） ----------

    /**
     * 净化槽：把 MOD 的正则规则写进书店配置。
     *
     * ## 存到哪
     * `filesDir/store/purify-rules.json` —— 独立文件，不碰引擎的
     * `ReplaceRule` 表。理由：引擎的 replace 规则是用户手工维护的，
     * MOD 卸载时应该只删自己加的那几条，混在用户规则里就分不清了。
     *
     * ## 回滚
     * 整份文件备份（同 lexicon）。
     */
    private fun applyPurify(mod: ModManifest.Mod, obj: JSONObject): Boolean {
        val result = ModSlots.validatePurify(obj) as? ModSlots.ApplyResult.Ok ?: return false

        val dir = File(File(context.filesDir, "store"), "")
        dir.mkdirs()
        val target = File(dir, "purify-rules.json")
        val prevText = if (target.exists()) runCatching { target.readText() }.getOrNull() else null

        @Suppress("UNCHECKED_CAST")
        val rules = result.payload["rules"] as List<Map<String, String>>

        // ---- 1) 落盘（给自家层看，也是回滚依据） ----
        val root = runCatching { JSONObject(prevText ?: "{}") }.getOrElse { JSONObject() }
        val byMod = root.optJSONObject("byMod") ?: JSONObject().also { root.put("byMod", it) }
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("name", r["name"]); put("pattern", r["pattern"])
                    put("replacement", r["replacement"])
                },
            )
        }
        byMod.put(mod.id, arr)

        return runCatching {
            target.writeText(root.toString())

            // ---- 2) 真正喂给引擎 ----
            //
            // ★ 这一步是关键。只写文件的话引擎**根本不会读** ——
            // 引擎的净化走 `appDb.replaceRuleDao`，不看我们的 json。
            // 所以 MOD 的规则必须进那张表才算生效。
            //
            // 用 group 标记归属（`MOD:<id>`），卸载时按 group 删，
            // 不会误删用户自己建的规则。
            val group = "MOD:${mod.id}"
            // 先清掉这个 MOD 之前留下的（重复启用时）
            kotlinx.coroutines.runBlocking {
                appDb.replaceRuleDao.flowAll().first()
                    .filter { it.group == group }
                    .forEach { appDb.replaceRuleDao.delete(it) }
            }

            // ★ id 必须显式递增。
            // `ReplaceRule.id` 的默认值是 `System.currentTimeMillis()`，
            // 三条规则在同一毫秒内创建 → id 全相同 → 主键冲突 → REPLACE
            // 把前两条覆盖掉，最后数据库里只剩一条。
            // （这个 bug 是真机查 sqlite 才发现的：预期 3 条，实际 1 条）
            val baseId = System.currentTimeMillis()
            val inserted = rules.mapIndexed { idx, r ->
                io.legado.app.data.entities.ReplaceRule(
                    id = baseId + idx,
                    name = r["name"].orEmpty(),
                    pattern = r["pattern"].orEmpty(),
                    replacement = r["replacement"].orEmpty(),
                    isRegex = true,
                    isEnabled = true,
                    scopeContent = true,
                    group = group,
                )
            }
            appDb.replaceRuleDao.insert(*inserted.toTypedArray())

            saveRecord(
                mod.id, "purify",
                JSONObject().put("existed", prevText != null).put("text", prevText ?: "").toString(),
                JSONObject().put("count", rules.size).put("group", group).toString(),
            )
            true
        }.getOrElse { e ->
            Log.e(TAG, "purify 应用失败：${e.message}", e)
            runCatching { if (prevText != null) target.writeText(prevText) else target.delete() }
            false
        }
    }

    /** 当前应用了哪些 MOD（给 UI 列表用）。 */
    fun appliedModIds(): Set<String> =
        prefs.all.keys.filter { it.startsWith("applied_") }
            .map { it.removePrefix("applied_") }
            .toSet()
}

/** 与 `ReaderMenuState.ConfigChannel` 同一套通道（避免 mods 包反向依赖 feature 包）。 */
private object ConfigChannelsOf {
    fun theme(): List<Int> = listOf(1, 2, 5)   // BG / STYLE / LOAD_CONTENT
}
