package com.ayanami.reader.feature.shelf

import io.legado.app.constant.BookType
import io.legado.app.data.entities.BookGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 书架两条核心规则（未读徽章 / 副标题）的机器化判定。
 *
 * ## 为什么必须单独测
 * 这两条规则是**页面里唯一有业务判断的地方**，其余都是排版。
 * 而且它们都有一个「差一」陷阱：
 * - 徽章 `totalChapterNum - durChapterIndex - 1`，少减 1 就把正读的那章算成未读
 * - 「未读」不是 `durChapterIndex == 0`（那是「停在第一章」，可能已经读完了）
 *
 * 规则一旦写错，界面上只是数字差一点，肉眼 review 极难发现。
 */
class ShelfTextTest {

    private fun item(
        totalChapterNum: Int = 0,
        durChapterIndex: Int = 0,
        durChapterPos: Int = 0,
        durChapterTime: Long = 0L,
        latestChapterTime: Long = 0L,
        type: Int = BookType.text,
        groupId: Long = 0L,
    ) = ShelfItem(
        bookUrl = "https://example.com/book/1",
        name = "修真",
        author = "千幻冰云",
        coverUrl = null,
        groupId = groupId,
        type = type,
        totalChapterNum = totalChapterNum,
        durChapterIndex = durChapterIndex,
        durChapterPos = durChapterPos,
        durChapterTitle = null,
        latestChapterTitle = null,
        latestChapterTime = latestChapterTime,
        durChapterTime = durChapterTime,
        order = 0,
    )

    // ---------------- 未读徽章 ----------------

    @Test
    fun `unread excludes the chapter currently being read`() {
        // 105 章、正读第 1 章（index 0）→ 未读 104（105 - 0 - 1）
        assertEquals(104, ShelfText.unreadCount(totalChapterNum = 105, durChapterIndex = 0))
        // 105 章、正读第 12 章（index 11）→ 未读 93
        assertEquals(93, ShelfText.unreadCount(totalChapterNum = 105, durChapterIndex = 11))
        // 读到最后一章 → 0
        assertEquals(0, ShelfText.unreadCount(totalChapterNum = 105, durChapterIndex = 104))
    }

    @Test
    fun `unread never goes negative when the toc shrinks`() {
        // 书源把目录改短了：totalChapterNum 暂时小于 durChapterIndex。
        // 显示 "-3" 是明显的 bug，必须归零。
        assertEquals(0, ShelfText.unreadCount(totalChapterNum = 10, durChapterIndex = 13))
        assertEquals(0, ShelfText.unreadCount(totalChapterNum = 0, durChapterIndex = 5))
        assertEquals(0, ShelfText.unreadCount(totalChapterNum = -1, durChapterIndex = 0))
    }

    @Test
    fun `badge is hidden when nothing is unread`() {
        assertNull(ShelfText.badgeLabel(item(totalChapterNum = 20, durChapterIndex = 19)))
        assertNull(ShelfText.badgeLabel(item(totalChapterNum = 0, durChapterIndex = 0)))
        // 有一条未读就要显示
        assertEquals("1", ShelfText.badgeLabel(item(totalChapterNum = 20, durChapterIndex = 18)))
        // 三位数原样显示，不折叠成 99+
        assertEquals("104", ShelfText.badgeLabel(item(totalChapterNum = 105, durChapterIndex = 0)))
    }

    @Test
    fun `badge label matches the real dev-device book`() {
        // 装机数据：修真 / 105 章 / durChapterIndex=0 / durChapterPos=0
        // 这条断言是 C1「不是 mock」的镜像：如果真实库里那本书变了，
        // 这里不会红（它是固定输入），但徽章算法一定是对的。
        val real = item(totalChapterNum = 105, durChapterIndex = 0)
        assertEquals("104", ShelfText.badgeLabel(real))
    }

    // ---------------- 副标题 ----------------

    @Test
    fun `subtitle says 未读 only when the book was never opened`() {
        // 三个条件全满足才算未读
        assertEquals("未读", ShelfText.progressLabel(item()))
        // 有阅读时间 → 不再是未读
        assertEquals(
            "读到第1章",
            ShelfText.progressLabel(item(durChapterTime = 1_000L)),
        )
        // 停在第一章但已经往下滚过（durChapterPos > 0）→ 读过
        assertEquals(
            "读到第1章",
            ShelfText.progressLabel(item(durChapterPos = 42)),
        )
    }

    @Test
    fun `subtitle uses one based chapter numbers`() {
        // index 11 是「第12章」—— 规格里的示例文案就是「读到第12章」
        assertEquals(
            "读到第12章",
            ShelfText.progressLabel(item(durChapterIndex = 11, durChapterTime = 1L)),
        )
    }

    @Test
    fun `update suffix appears only when latest chapter is newer`() {
        val base = item(durChapterIndex = 11, durChapterTime = 1_000L)

        // 最新章节更新 → 加后缀
        assertEquals("读到第12章 · 有更新", ShelfText.subtitle(base.copy(latestChapterTime = 2_000L)))
        // 时间戳相同 → 不加（引擎也是严格大于）
        assertEquals("读到第12章", ShelfText.subtitle(base.copy(latestChapterTime = 1_000L)))
        // 更旧（比如换了书源）→ 不加
        assertEquals("读到第12章", ShelfText.subtitle(base.copy(latestChapterTime = 500L)))
    }

    @Test
    fun `update suffix combines with 未读`() {
        // 一本从没打开过、但作者更过新的书：两个状态同时成立
        assertEquals(
            "未读 · 有更新",
            ShelfText.subtitle(item(durChapterTime = 0L, latestChapterTime = 5_000L)),
        )
    }

    @Test
    fun `hasUpdate uses strict greater than`() {
        assertFalse(ShelfText.hasUpdate(item(durChapterTime = 100L, latestChapterTime = 100L)))
        assertTrue(ShelfText.hasUpdate(item(durChapterTime = 100L, latestChapterTime = 101L)))
        assertFalse(ShelfText.hasUpdate(item(durChapterTime = 100L, latestChapterTime = 99L)))
    }

    // ---------------- 与引擎常量对齐 ----------------

    /**
     * 本地复制的 `BookType` / `BookGroup` 常量必须与引擎**逐值相同**。
     *
     * `ShelfModels.kt` 故意不 import 引擎常量（单测要能在纯 JVM 跑、
     * 也不想让「读引擎公开常量」看起来像「依赖引擎内部」）。
     * 代价是值可能漂移 —— 这条测试就是防漂移的锁。
     */
    @Test
    fun `local book type constants match engine`() {
        assertEquals(BookType.video, TYPE_VIDEO)
        assertEquals(BookType.updateError, TYPE_UPDATE_ERROR)
        assertEquals(BookType.audio, TYPE_AUDIO)
        assertEquals(BookType.local, TYPE_LOCAL)
    }

    @Test
    fun `local group id constants match engine`() {
        assertEquals(BookGroup.IdAll, GROUP_ID_ALL)
        assertEquals(BookGroup.IdLocal, GROUP_ID_LOCAL)
        assertEquals(BookGroup.IdAudio, GROUP_ID_AUDIO)
        assertEquals(BookGroup.IdNetNone, GROUP_ID_NET_NONE)
        assertEquals(BookGroup.IdLocalNone, GROUP_ID_LOCAL_NONE)
        assertEquals(BookGroup.IdVideo, GROUP_ID_VIDEO)
        assertEquals(BookGroup.IdError, GROUP_ID_ERROR)
    }

    // ---------------- 分组过滤 ----------------

    @Test
    fun `group filter matches the engine sql semantics`() {
        val sumOfUserGroups = 0b111L // 假设有三个用户分组（1 | 2 | 4）

        // 「全部」永远匹配
        assertTrue(item(totalChapterNum = 1).matchesGroup(GROUP_ID_ALL, sumOfUserGroups))

        // 用户分组用位掩码：group = 0b010（属于第 2 个分组）
        assertTrue(item(groupId = 0b010L).matchesGroup(0b010L, sumOfUserGroups))
        assertFalse(item(groupId = 0b010L).matchesGroup(0b100L, sumOfUserGroups))
        // 不属于任何用户分组 → 命中「网络未分组」
        assertTrue(item(groupId = 0L).matchesGroup(GROUP_ID_NET_NONE, sumOfUserGroups))
        assertFalse(item(groupId = 0b010L).matchesGroup(GROUP_ID_NET_NONE, sumOfUserGroups))

        // 本地书才命中「本地」
        assertTrue(item(type = BookType.local or BookType.text).matchesGroup(GROUP_ID_LOCAL, sumOfUserGroups))
        assertFalse(item(type = BookType.text).matchesGroup(GROUP_ID_LOCAL, sumOfUserGroups))

        // 音频 / 视频 / 更新失败各按位判定
        assertTrue(item(type = BookType.audio).matchesGroup(GROUP_ID_AUDIO, sumOfUserGroups))
        assertTrue(item(type = BookType.video).matchesGroup(GROUP_ID_VIDEO, sumOfUserGroups))
        assertTrue(
            item(type = BookType.text or BookType.updateError)
                .matchesGroup(GROUP_ID_ERROR, sumOfUserGroups),
        )
    }

    @Test
    fun `user group id sum mirrors the engine bitmask trick`() {
        val groups = listOf(
            BookGroup(groupId = 1L, groupName = "玄幻"),
            BookGroup(groupId = 2L, groupName = "都市"),
            BookGroup(groupId = 4L, groupName = "科幻"),
            // 内置分组的负 id 不参与求和（引擎的 SQL 也是 `groupId >= 0`）
            BookGroup(groupId = BookGroup.IdAll, groupName = "全部"),
            BookGroup(groupId = BookGroup.IdLocal, groupName = "本地"),
        )
        assertEquals(7L, userGroupIdsSumOf(groups))
        // 一本书同时属于「玄幻 + 科幻」→ group = 1 or 4 = 5
        assertTrue(item(groupId = 5L).matchesGroup(0b101L, 7L))
    }
}
