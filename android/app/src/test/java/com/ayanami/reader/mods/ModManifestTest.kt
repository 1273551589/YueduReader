package com.ayanami.reader.mods

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MOD 清单解析与槽位校验测试（M0-S9 的 C1/C4）。
 *
 * ## 这一组守的是「坏 MOD 不能拖垮一切」
 * MOD 来自第三方。任何一个坏 MOD 导致 App 启动失败，都是不可接受的。
 * 所以 [ModManifest.parse] **不抛异常**，任何问题都返回 Failure。
 *
 * 前几轮的教训（变异存活、把重启当实时、编造差异解释）说明：
 * 「测试通过」不等于「测试有效」。所以这里每条断言都对着**具体的失败原因**，
 * 而不是只断言「不为 null」。
 */
class ModManifestTest {

    private fun parse(json: String) = ModManifest.parse(json, "test-dir")

    // ---------- 正常 ----------

    @Test
    fun parsesValidManifest() {
        val r = parse(
            """
            {
              "id": "com.example.sepia",
              "name": "护眼米黄",
              "version": "1.0.0",
              "author": "example",
              "slots": { "readingBackground": { "bgStr": "#DDC090" } }
            }
            """.trimIndent(),
        )
        assertTrue("应该解析成功，实际：$r", r is ModManifest.Result.Ok)
        val mod = (r as ModManifest.Result.Ok).mod
        assertEquals("com.example.sepia", mod.id)
        assertEquals("护眼米黄", mod.name)
        assertEquals("1.0.0", mod.version)
        assertEquals(setOf(ModManifest.Slot.READING_BACKGROUND), mod.slots.keys)
    }

    @Test
    fun unknownSlotsAreIgnoredNotFatal() {
        // 未来版本可能加新槽。老加载器遇到新槽应该跳过而不是拒绝整个 MOD
        val r = parse(
            """
            {"id":"a.b","name":"x","slots":{
              "readingBackground":{"bgStr":"#DDC090"},
              "someFutureSlot":{"foo":1}
            }}
            """.trimIndent(),
        )
        assertTrue(r is ModManifest.Result.Ok)
        val mod = (r as ModManifest.Result.Ok).mod
        assertEquals(1, mod.slots.size)   // 只保留已知槽
        assertEquals(
            listOf("someFutureSlot"),
            ModManifest.unknownSlots(
                """{"id":"a.b","name":"x","slots":{"someFutureSlot":{}}}""",
            ),
        )
    }

    // ---------- 五种坏输入（C4 核心） ----------

    @Test
    fun rejectsMalformedJson() {
        val r = parse("{ this is not json")
        assertTrue(r is ModManifest.Result.Failure)
        assertTrue(
            "原因要可读，实际：${(r as ModManifest.Result.Failure).reason}",
            r.reason.contains("不是合法 JSON"),
        )
    }

    @Test
    fun rejectsMissingId() {
        val r = parse("""{"name":"x","slots":{"readingBackground":{"bgStr":"#fff"}}}""")
        assertTrue(r is ModManifest.Result.Failure)
        assertEquals("缺少 id", (r as ModManifest.Result.Failure).reason)
    }

    @Test
    fun rejectsMissingName() {
        val r = parse("""{"id":"a.b","slots":{"readingBackground":{"bgStr":"#fff"}}}""")
        assertTrue(r is ModManifest.Result.Failure)
        assertTrue((r as ModManifest.Result.Failure).reason.contains("缺少 name"))
    }

    @Test
    fun rejectsPathTraversalInId() {
        // id 会当目录名/存储键用，含 .. 或 / 可以穿越
        val r = parse("""{"id":"../../evil","name":"x","slots":{"readingBackground":{"bgStr":"#fff"}}}""")
        assertTrue(r is ModManifest.Result.Failure)
        assertTrue((r as ModManifest.Result.Failure).reason.contains("只能含字母数字"))
    }

    @Test
    fun rejectsEmptySlots() {
        val r = parse("""{"id":"a.b","name":"x","slots":{}}""")
        assertTrue(r is ModManifest.Result.Failure)
        assertTrue((r as ModManifest.Result.Failure).reason.contains("slots 是空的"))
    }

    @Test
    fun rejectsSlotValueThatIsNotObject() {
        // 槽值是字符串而不是对象 —— 解析时要拦，不能等到应用时才崩
        val r = parse("""{"id":"a.b","name":"x","slots":{"readingBackground":"#DDC090"}}""")
        assertTrue(r is ModManifest.Result.Failure)
        assertTrue((r as ModManifest.Result.Failure).reason.contains("必须是对象"))
    }

    @Test
    fun rejectsWhenNoKnownSlots() {
        val r = parse("""{"id":"a.b","name":"x","slots":{"totallyUnknown":{"a":1}}}""")
        assertTrue(r is ModManifest.Result.Failure)
        assertTrue((r as ModManifest.Result.Failure).reason.contains("没有任何已知槽位"))
    }

    // ---------- 颜色校验 ----------

    @Test
    fun acceptsThreeSixAndEightDigitColors() {
        assertEquals("#FFFF0000", ModSlots.normalizeColor("#F00"))
        assertEquals("#FFFF0000", ModSlots.normalizeColor("#FF0000"))
        assertEquals("#80FF0000", ModSlots.normalizeColor("#80FF0000"))
        assertEquals("#FFFF0000", ModSlots.normalizeColor("FF0000"))   // 无 # 也认
    }

    @Test
    fun rejectsInvalidColors() {
        assertEquals(null, ModSlots.normalizeColor("not-a-color"))
        assertEquals(null, ModSlots.normalizeColor("#GGGGGG"))
        assertEquals(null, ModSlots.normalizeColor(""))
    }

    @Test
    fun rejectsWrongLengthColors() {
        // 单独守「长度」这一道 —— 变异测试发现：只放宽长度检查时
        // 之前的用例仍被「十六进制字符」那一关拦住，导致变异存活。
        // 这三条只触发长度问题（字符全合法）：
        assertEquals("2 位不合法", null, ModSlots.normalizeColor("FF"))
        assertEquals("4 位不合法", null, ModSlots.normalizeColor("FF00"))
        assertEquals("5 位不合法", null, ModSlots.normalizeColor("FF000"))
        assertEquals("7 位不合法", null, ModSlots.normalizeColor("FF0000F"))
        assertEquals("9 位不合法", null, ModSlots.normalizeColor("FF000000F"))
    }

    @Test
    fun rejectsNonHexCharsAtValidLength() {
        // 单独守「十六进制字符」这一道（长度合法但含非法字符）
        assertEquals(null, ModSlots.normalizeColor("GGG"))         // 3 位
        assertEquals(null, ModSlots.normalizeColor("GGGGGG"))      // 6 位
        assertEquals(null, ModSlots.normalizeColor("GGGGGGGG"))    // 8 位
        assertEquals("空格不合法", null, ModSlots.normalizeColor("FF 000"))
    }

    @Test
    fun readingBackgroundRejectsBadColor() {
        // 这是「坏 MOD 示例」的核心：bgStr 写错不能写进配置
        val obj = org.json.JSONObject("""{"bgStr":"not-a-color"}""")
        val r = ModSlots.validateReadingBackground(obj)
        assertTrue(r is ModSlots.ApplyResult.Reject)
        assertTrue((r as ModSlots.ApplyResult.Reject).reason.contains("不是合法颜色"))
    }

    @Test
    fun readingBackgroundNormalizesToEightDigit() {
        val obj = org.json.JSONObject("""{"bgStr":"#DDC090","textColor":"#3E3422"}""")
        val r = ModSlots.validateReadingBackground(obj)
        assertTrue(r is ModSlots.ApplyResult.Ok)
        val payload = (r as ModSlots.ApplyResult.Ok).payload
        assertEquals("#FFDDC090", payload["bgStr"])
        assertEquals(0, payload["bgType"])       // 颜色类型
        assertEquals("#FF3E3422", payload["textColor"])
    }

    // ---------- 书源文件路径 ----------

    @Test
    fun sourceRejectsPathTraversal() {
        val obj = org.json.JSONObject("""{"files":["../../../etc/passwd"]}""")
        val r = ModSlots.validateSource(obj)
        assertTrue(r is ModSlots.ApplyResult.Reject)
        assertTrue((r as ModSlots.ApplyResult.Reject).reason.contains("不能是绝对路径或含 .."))
    }

    @Test
    fun sourceRejectsAbsolutePath() {
        val obj = org.json.JSONObject("""{"files":["/sdcard/evil.json"]}""")
        assertTrue(ModSlots.validateSource(obj) is ModSlots.ApplyResult.Reject)
    }

    @Test
    fun sourceAcceptsRelativePath() {
        val obj = org.json.JSONObject("""{"files":["sources/extra.json"]}""")
        assertTrue(ModSlots.validateSource(obj) is ModSlots.ApplyResult.Ok)
    }

    @Test
    fun sourceRejectsEmptyFiles() {
        assertTrue(
            ModSlots.validateSource(org.json.JSONObject("""{"files":[]}"""))
                is ModSlots.ApplyResult.Reject,
        )
    }

    // ---------- 未接的槽 ----------

    @Test
    fun notYetImplementedSlotsAreExplicit() {
        // 明确列出没接的槽，不许假装支持。
        // M0-S9 后续把 LAYOUT 实现后，它从集合里移除了 ——
        // 这条断言原本红过一次（测试在守护「不假装支持」这件事）。
        assertTrue(ModManifest.Slot.PURIFY in ModSlots.notYetImplemented)
        assertTrue(ModManifest.Slot.LEXICON in ModSlots.notYetImplemented)
        assertTrue(ModManifest.Slot.THEME in ModSlots.notYetImplemented)

        // 已接的三个**不能**在里面
        assertTrue(ModManifest.Slot.READING_BACKGROUND !in ModSlots.notYetImplemented)
        assertTrue(ModManifest.Slot.SOURCE !in ModSlots.notYetImplemented)
        assertTrue("layout 已实现，不该再算未接", ModManifest.Slot.LAYOUT !in ModSlots.notYetImplemented)
    }
}
