package com.ayanami.reader.mods

import org.json.JSONArray
import org.json.JSONObject

/**
 * 回滚记录的纯逻辑（不依赖 Android，可单测）。
 *
 * 抽出来是因为 [ModApplier] 需要 `Context`，纯 JVM 测不了 ——
 * 而这段逻辑修的恰恰是**最隐蔽的 bug**（DEV-051）：
 * 重复 apply 时若覆盖 `previous`，回滚会变成「回滚到 MOD 的值」= 没回滚。
 */
internal object ModRecords {

    /**
     * 把一条新记录合并进已有记录数组，**保留最初的 previous**（DEV-051 的核心）。
     *
     * 抽成纯函数是为了能单测 —— 这段逻辑修的是一个很隐蔽的 bug：
     * App 每次启动都 apply，第二次读到的「当前值」已经是 MOD 值，
     * 若直接覆盖 previous 就会「回滚到 MOD 的值」= 没回滚。
     *
     * @param existing 已有记录数组（可为空）
     * @return 合并后的数组（**新对象**，不修改入参）
     */
    fun merge(
        existing: JSONArray,
        slot: String,
        previous: String?,
        applied: String,
        inserted: List<String> = emptyList(),
    ): JSONArray {
        val out = JSONArray()
        var found = false
        for (i in 0 until existing.length()) {
            val old = existing.optJSONObject(i) ?: continue
            if (!found && old.optString("slot") == slot) {
                found = true
                val oldInserted = old.optJSONArray("inserted")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }
                } ?: emptyList()
                val merged = JSONObject(old.toString())
                merged.put("applied", applied)                       // 更新
                merged.put("inserted", JSONArray((oldInserted + inserted).distinct()))
                out.put(merged)                                       // previous 保持原样
            } else {
                out.put(old)
            }
        }
        if (!found) {
            out.put(
                JSONObject().apply {
                    put("slot", slot)
                    put("previous", previous ?: JSONObject.NULL)
                    put("applied", applied)
                    put("inserted", JSONArray(inserted))
                },
            )
        }
        return out
    }

}
