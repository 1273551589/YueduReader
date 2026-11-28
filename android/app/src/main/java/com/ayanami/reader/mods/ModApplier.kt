package com.ayanami.reader.mods

import android.content.Context
import android.graphics.Color
import android.util.Log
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
                    else -> false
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
