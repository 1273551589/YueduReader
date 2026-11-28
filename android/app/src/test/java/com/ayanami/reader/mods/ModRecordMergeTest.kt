package com.ayanami.reader.mods

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 回滚记录的合并逻辑（M0-S9 的 C6「卸载回滚」要求）。
 *
 * ## 为什么这块必须有单测
 * DEV-051 是这个项目里**最隐蔽的一个 bug**：
 * App 每次启动都 apply 一遍 MOD。第一次记录 `previous = 真原值`，
 * 第二次 apply 时「当前值」已经是 MOD 值，若覆盖 previous，
 * 回滚就变成「回滚到 MOD 的值」= 没回滚。
 *
 * 这个 bug 在设备上表现为「卸载后背景还是米黄」，排查花了三轮。
 * 修它的那行代码（`mergeRecord` 的 `found` 分支）如果没测试守着，
 * 下次有人「顺手改成直接覆盖」就又会复发。
 *
 * `ModApplier` 本身依赖 Android `Context`，纯 JVM 测不了 ——
 * 所以把这段纯逻辑抽成了 `mergeRecord`。
 */
class ModRecordMergeTest {

    private fun merge(
        existing: JSONArray,
        slot: String,
        previous: String?,
        applied: String,
        inserted: List<String> = emptyList(),
    ) = ModRecords.merge(existing, slot, previous, applied, inserted)

    // ---------- 第一次记录 ----------

    @Test
    fun firstRecordStoresPrevious() {
        val out = merge(JSONArray(), "readingBackground", "#FFC2D8AA", "#FFDDC090")
        assertEquals(1, out.length())
        val rec = out.optJSONObject(0)!!
        assertEquals("readingBackground", rec.optString("slot"))
        assertEquals("#FFC2D8AA", rec.optString("previous"))
        assertEquals("#FFDDC090", rec.optString("applied"))
    }

    // ---------- ★ DEV-051 的核心：第二次 apply 不能覆盖 previous ----------

    @Test
    fun secondApplyKeepsOriginalPrevious() {
        // 第一次：原值 #C2D8AA → 写成 #DDC090
        val afterFirst = merge(JSONArray(), "readingBackground", "#FFC2D8AA", "#FFDDC090")
        // 第二次（重启后再次 apply）：现在「当前值」已经是 #DDC090，
        // 但**绝对不能**把 previous 改成 #DDC090
        val afterSecond = merge(afterFirst, "readingBackground", "#FFDDC090", "#FFDDC090")

        assertEquals("记录条数不能增加", 1, afterSecond.length())
        val rec = afterSecond.optJSONObject(0)!!
        assertEquals(
            "★ 必须保留最初的 previous，否则回滚等于没回滚",
            "#FFC2D8AA",
            rec.optString("previous"),
        )
        assertEquals("#FFDDC090", rec.optString("applied"))
    }

    @Test
    fun manyAppliesStillKeepOriginalPrevious() {
        var acc = JSONArray()
        repeat(5) {
            acc = merge(acc, "readingBackground", "#FFDDC090", "#FFDDC090")
            if (acc.length() == 0) acc = merge(acc, "readingBackground", "#FFC2D8AA", "#FFDDC090")
        }
        // 简化：直接构造「第一次正确、之后都传 MOD 值」的场景
        var cur = merge(JSONArray(), "readingBackground", "#FFC2D8AA", "#FFDDC090")
        repeat(5) { cur = merge(cur, "readingBackground", "#FFDDC090", "#FFDDC090") }
        assertEquals(1, cur.length())
        assertEquals("#FFC2D8AA", cur.optJSONObject(0)!!.optString("previous"))
    }

    // ---------- 不同槽互不干扰 ----------

    @Test
    fun differentSlotsCoexist() {
        var acc = merge(JSONArray(), "readingBackground", "#AA0000", "#BB0000")
        acc = merge(acc, "layout", "#CC0000", "#DD0000")
        assertEquals(2, acc.length())

        val bySlot = (0 until acc.length()).associate {
            acc.optJSONObject(it)!!.optString("slot") to acc.optJSONObject(it)!!
        }
        assertEquals("#AA0000", bySlot["readingBackground"]!!.optString("previous"))
        assertEquals("#CC0000", bySlot["layout"]!!.optString("previous"))
    }

    @Test
    fun reApplyingOneSlotDoesNotTouchOtherSlot() {
        var acc = merge(JSONArray(), "readingBackground", "#AA0000", "#BB0000")
        acc = merge(acc, "layout", "#CC0000", "#DD0000")
        // 再 apply 一次 readingBackground
        acc = merge(acc, "readingBackground", "#BB0000", "#BB0000")
        assertEquals(2, acc.length())
        val bySlot = (0 until acc.length()).associate {
            acc.optJSONObject(it)!!.optString("slot") to acc.optJSONObject(it)!!
        }
        assertEquals("#AA0000", bySlot["readingBackground"]!!.optString("previous"))
        assertEquals(
            "别的槽不能被影响",
            "#CC0000",
            bySlot["layout"]!!.optString("previous"),
        )
    }

    // ---------- inserted 并集 ----------

    @Test
    fun insertedUrlsAreUnioned() {
        var acc = merge(JSONArray(), "source", null, "a", listOf("url1"))
        acc = merge(acc, "source", null, "b", listOf("url2", "url1"))
        val rec = acc.optJSONObject(0)!!
        val urls = rec.optJSONArray("inserted")!!.let { a ->
            (0 until a.length()).map { a.optString(it) }
        }
        assertEquals("必须去重", setOf("url1", "url2"), urls.toSet())
        assertEquals(2, urls.size)
    }

    @Test
    fun nullPreviousIsStoredAsNull() {
        val out = merge(JSONArray(), "source", null, "x")
        val rec = out.optJSONObject(0)!!
        assertTrue("previous 为 null 时要存 JSON null", rec.isNull("previous"))
    }

    // ---------- 不修改入参 ----------

    @Test
    fun doesNotMutateInput() {
        val input = merge(JSONArray(), "readingBackground", "#AA0000", "#BB0000")
        val before = input.toString()
        merge(input, "readingBackground", "#BB0000", "#CCCCCC")
        assertEquals("入参不能被修改", before, input.toString())
    }
}
