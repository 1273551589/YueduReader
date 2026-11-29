package com.ayanami.reader.feature.store

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 跨源去重合并测试（R-STR-2 / R-CLS-4）。
 *
 * 核心是**归一化**：不同源的书名写法差异很大（书名号、全角括号、间隔号、尾随空格），
 * 不归一化 → 同一本书拆成多张卡片，去重完全失效。
 */
class StoreBookMergerTest {

    private val lexicon: StoreLexicon by lazy {
        val f = listOf(
            File("src/main/assets/store/category-lexicon.json"),
            File("app/src/main/assets/store/category-lexicon.json"),
        ).firstOrNull { it.exists() }!!
        StoreLexicon.parse(f.readText())
    }

    private fun raw(
        name: String,
        author: String,
        source: String = "源A",
        sourceUrl: String = "https://a.com",
        kind: String? = "玄幻",
        intro: String? = null,
        cover: String? = null,
        wordCount: String? = null,
        groups: String? = null,
    ) = StoreBookMerger.Raw(
        name = name, author = author, rawKind = kind, intro = intro,
        coverUrl = cover, wordCount = wordCount, latestChapterTitle = "第1章",
        latestChapterTime = 1000L, sourceUrl = sourceUrl, sourceName = source,
        bookUrl = "$sourceUrl/book/1", sourceGroups = groups,
    )

    // ---------- 归一化 ----------

    @Test
    fun normalizeStripsBookTitleMarks() {
        assertEquals("修真", StoreBookMerger.normalizeForIdentity("《修真》"))
        assertEquals("修真", StoreBookMerger.normalizeForIdentity("「修真」"))
    }

    @Test
    fun normalizeUnifiesFullWidth() {
        assertEquals("修真(全本)", StoreBookMerger.normalizeForIdentity("修真（全本）"))
        assertEquals("a b", StoreBookMerger.normalizeForIdentity("a·b"))
    }

    @Test
    fun normalizeCollapsesWhitespace() {
        assertEquals("修真", StoreBookMerger.normalizeForIdentity("  修真  "))
        assertEquals("修 真", StoreBookMerger.normalizeForIdentity("修\u3000真"))
        assertEquals("修真", StoreBookMerger.normalizeForIdentity("修真"))
    }

    @Test
    fun normalizeIsCaseInsensitive() {
        assertEquals("abc", StoreBookMerger.normalizeForIdentity("ABC"))
    }

    @Test
    fun identityKeyCombinesNameAndAuthor() {
        assertEquals("修真|某人", StoreBookMerger.identityKey("《修真》", " 某人 "))
        // 同名不同作者 = 不同书
        assertFalse(
            StoreBookMerger.identityKey("修真", "作者A") ==
                StoreBookMerger.identityKey("修真", "作者B"),
        )
    }

    // ---------- 合并 ----------

    @Test
    fun mergesSameBookFromTwoSources() {
        val merged = StoreBookMerger.merge(
            listOf(
                raw("修真", "千幻冰云", source = "源A", sourceUrl = "https://a.com"),
                raw("《修真》", "千幻冰云 ", source = "源B", sourceUrl = "https://b.com"),
            ),
            lexicon, r18Enabled = true,
        )
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].sources.size)
        assertEquals(1, merged[0].extraSourceCount)   // +1
    }

    @Test
    fun differentAuthorIsDifferentBook() {
        val merged = StoreBookMerger.merge(
            listOf(
                raw("修真", "作者A"),
                raw("修真", "作者B"),
            ),
            lexicon, r18Enabled = true,
        )
        assertEquals(2, merged.size)
    }

    @Test
    fun metadataFilledFromSiblingSource() {
        // 源A 没封面没简介，源B 有 → 合并后应该有
        val merged = StoreBookMerger.merge(
            listOf(
                raw("修真", "某人", source = "源A", cover = null, intro = null),
                raw("修真", "某人", source = "源B", cover = "https://img/x.jpg", intro = "很好看"),
            ),
            lexicon, r18Enabled = true,
        )
        assertEquals(1, merged.size)
        assertEquals("https://img/x.jpg", merged[0].coverUrl)
        assertEquals("很好看", merged[0].intro)
    }

    @Test
    fun primaryIsFirstSeen() {
        val merged = StoreBookMerger.merge(
            listOf(
                raw("修真", "某人", source = "源A"),
                raw("修真", "某人", source = "源B"),
            ),
            lexicon, r18Enabled = true,
        )
        assertEquals("源A", merged[0].primary.sourceName)
    }

    @Test
    fun emptyNameAndAuthorIsSkipped() {
        val merged = StoreBookMerger.merge(
            listOf(raw("", ""), raw("修真", "某人")),
            lexicon, r18Enabled = true,
        )
        assertEquals(1, merged.size)
    }

    // ---------- R-CLS-4：R18 关闭时的隔离 ----------

    @Test
    fun r18OffDropsAdultBooks() {
        val merged = StoreBookMerger.merge(
            listOf(
                raw("正常书", "某人"),
                raw("成人小说", "某人", groups = "🔞中文R18"),
            ),
            lexicon, r18Enabled = false,
        )
        assertEquals("R18 关闭时成人书应被丢弃", 1, merged.size)
        assertEquals("正常书", merged[0].name)
    }

    @Test
    fun r18OnKeepsAdultBooks() {
        val merged = StoreBookMerger.merge(
            listOf(
                raw("正常书", "某人"),
                raw("成人小说", "某人", groups = "🔞中文R18"),
            ),
            lexicon, r18Enabled = true,
        )
        assertEquals(2, merged.size)
        assertTrue(merged.any { it.isAdult })
    }

    @Test
    fun adultSubCategoriesOnlyPopulatedWhenAdult() {
        val merged = StoreBookMerger.merge(
            listOf(raw("普通书", "某人", intro = "一个学生的故事")),
            lexicon, r18Enabled = true,
        )
        assertEquals(1, merged.size)
        assertFalse(merged[0].isAdult)
        assertEquals(
            "非成人书不该有子分类（R-CLS-3 的结构保证）",
            emptyList<String>(),
            merged[0].adultSubCategories,
        )
    }

    @Test
    fun oneSourceMarkedR18MakesMergedBookAdult() {
        // 同一本书，源A 没标 R18 分组，源B 标了 → 合并后仍是成人
        val merged = StoreBookMerger.merge(
            listOf(
                raw("某书", "某人", source = "源A", groups = "轻小说"),
                raw("某书", "某人", source = "源B", groups = "🔞中文R18"),
            ),
            lexicon, r18Enabled = true,
        )
        assertEquals(1, merged.size)
        assertTrue("任一兄弟源标 R18 就应算成人", merged[0].isAdult)
    }

    // ---------- 主分类 ----------

    @Test
    fun mainCategoryFromRawKind() {
        val merged = StoreBookMerger.merge(
            listOf(raw("修真世界", "某人", kind = "仙侠")),
            lexicon, r18Enabled = true,
        )
        assertEquals("wuxia-xianxia", merged[0].mainCategory)
    }

    @Test
    fun unknownKindFallsToOther() {
        val merged = StoreBookMerger.merge(
            listOf(raw("书", "某人", kind = "奇怪分类")),
            lexicon, r18Enabled = true,
        )
        assertEquals("other", merged[0].mainCategory)
    }
}
