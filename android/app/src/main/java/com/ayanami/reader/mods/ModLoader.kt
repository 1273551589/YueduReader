package com.ayanami.reader.mods

import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * MOD 加载器：扫目录 → 解析 → 校验槽 → 应用。
 *
 * ## 目录结构
 * ```
 * <filesDir>/mods/<dir-name>/
 *   ├── mod.json
 *   └── sources 目录下的 json（可选）
 * ```
 *
 * ## 隔离原则
 * **一个 MOD 出错不影响其它 MOD，也不影响 App 启动。**
 * 每一步都 `runCatching`，失败就记进 [ModLoadReport.failures] 然后继续下一个。
 */
internal class ModLoader(private val modsRoot: File) {

    companion object {
        const val TAG = "ModLoader"
        const val MOD_FILE = "mod.json"
    }

    /** 一次加载的完整报告（给 UI / 日志看）。 */
    internal data class ModLoadReport(
        val loaded: List<ModManifest.Mod>,
        val failures: List<Failure>,
    ) {
        internal data class Failure(val dirName: String, val reason: String)

        val isEmpty: Boolean get() = loaded.isEmpty() && failures.isEmpty()
    }

    /**
     * 扫描并解析所有 MOD（**不应用**）。
     *
     * 只做「读 + 解析 + 校验」，不改任何全局状态 —— 这样单测不需要 Android 环境。
     */
    fun scan(): ModLoadReport {
        if (!modsRoot.exists() || !modsRoot.isDirectory) {
            return ModLoadReport(emptyList(), emptyList())
        }
        val loaded = mutableListOf<ModManifest.Mod>()
        val failures = mutableListOf<ModLoadReport.Failure>()

        val dirs = modsRoot.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }
            ?: return ModLoadReport(emptyList(), emptyList())

        dirs.forEach { dir ->
            val file = File(dir, MOD_FILE)
            if (!file.exists()) {
                failures += ModLoadReport.Failure(dir.name, "缺少 $MOD_FILE")
                return@forEach
            }
            val json = runCatching { file.readText() }.getOrElse { e ->
                failures += ModLoadReport.Failure(dir.name, "读取失败：${e.message?.take(60)}")
                return@forEach
            }
            when (val r = ModManifest.parse(json, dir.name)) {
                is ModManifest.Result.Ok -> {
                    // 槽位校验也放到 scan 阶段：坏的槽直接算这个 MOD 失败？
                    // 不 —— 一个 MOD 可以有多个槽，坏的槽跳过、好的槽保留，
                    // 但要在日志里说出来。见 validateSlots。
                    val (okSlots, badSlots) = validateSlots(r.mod)
                    if (badSlots.isNotEmpty()) {
                        Log.w(TAG, "MOD ${r.mod.id} 有槽位校验失败：$badSlots")
                    }
                    if (okSlots.isEmpty()) {
                        failures += ModLoadReport.Failure(
                            dir.name,
                            "所有槽位都校验失败：${badSlots.joinToString("; ")}",
                        )
                    } else {
                        loaded += r.mod.copy(slots = r.mod.slots)
                    }
                }
                is ModManifest.Result.Failure -> failures += ModLoadReport.Failure(dir.name, r.reason)
            }
        }

        Log.i(TAG, "scan: loaded=${loaded.size} failed=${failures.size}")
        failures.forEach { Log.w(TAG, "  失败 ${it.dirName}: ${it.reason}") }
        return ModLoadReport(loaded, failures)
    }

    /**
     * 校验一个 MOD 的所有槽。
     *
     * @return (能用的槽, [(槽名, 拒绝原因)])
     */
    fun validateSlots(mod: ModManifest.Mod): Pair<Map<ModManifest.Slot, JSONObject>, List<String>> {
        val ok = mutableMapOf<ModManifest.Slot, JSONObject>()
        val bad = mutableListOf<String>()
        mod.slots.forEach { (slot, obj) ->
            // 未接的槽先挡掉（它们没有 validator）
            if (slot in ModSlots.notYetImplemented) {
                bad += "${slot.key}: 本版本尚未支持该槽"
                return@forEach
            }
            val result = when (slot) {
                ModManifest.Slot.READING_BACKGROUND -> ModSlots.validateReadingBackground(obj)
                ModManifest.Slot.SOURCE -> ModSlots.validateSource(obj)
                ModManifest.Slot.LAYOUT -> ModSlots.validateLayout(obj)
                ModManifest.Slot.THEME -> ModSlots.validateTheme(obj)
                ModManifest.Slot.PURIFY -> ModSlots.validatePurify(obj)
                ModManifest.Slot.LEXICON -> ModSlots.validateLexicon(
                    obj,
                    // 书店的主分类 id —— lexicon 只能往已知分类里加词
                    com.ayanami.reader.feature.store.StoreLexicon.MAIN_ORDER.toSet(),
                )
            }
            when (result) {
                is ModSlots.ApplyResult.Ok -> ok[slot] = obj
                is ModSlots.ApplyResult.Reject -> bad += "${slot.key}: ${result.reason}"
            }
        }
        return ok to bad
    }
}
