package com.ayanami.reader.feature.shelf

/**
 * 书架上的一本书 —— **纯数据**，不含任何 Android / Room 类型。
 *
 * ## 为什么要这层拷贝
 * 1. 单元测试要能在纯 JVM 上跑「未读徽章」「副标题」这两条规则（C8 要求），
 *    而引擎的 `Book` 是 `Parcelable`，纯 JVM 测试里构造不了。
 * 2. 页面的渲染规则（徽章数字、副标题文案）全部由本文件的纯函数决定，
 *    修改规则时只改这一处，且改错了测试会红。
 *
 * 数据**来源**必须是真实的 Room（`BookDao.flowAll()` → [ShelfRepository]），
 * 本类只是把 `Book` 的字段搬过来，不产生任何假数据。
 */
internal data class ShelfItem(
    val bookUrl: String,
    val name: String,
    val author: String,
    val coverUrl: String?,
    val groupId: Long,
    val type: Int,
    val totalChapterNum: Int,
    val durChapterIndex: Int,
    val durChapterPos: Int,
    val durChapterTitle: String?,
    val latestChapterTitle: String?,
    val latestChapterTime: Long,
    val durChapterTime: Long,
    val order: Int,
)

/**
 * 未读徽章与副标题的唯一计算口径（C2）。
 *
 * 两条规则直接抄自本步规格：
 * - 徽章：`totalChapterNum - durChapterIndex - 1 > 0` 时显示该数字，`<= 0` 不显示
 * - 副标题：`读到第N章`（从未打开过则是 `未读`）；`latestChapterTime > durChapterTime` 加 ` · 有更新`
 */
internal object ShelfText {

    /**
     * 未读章节数。
     *
     * 为什么是 `- 1`：`durChapterIndex` 是**当前正在读的那一章**的索引，它本身算已读。
     * 所以 105 章、读到索引 0（第一章）→ 未读 104。
     *
     * 负数一律归零：目录刷新后 `totalChapterNum` 可能临时小于 `durChapterIndex`
     * （书源把目录改短了），此时不该显示 `-3 章未读`。
     */
    fun unreadCount(totalChapterNum: Int, durChapterIndex: Int): Int {
        if (totalChapterNum <= 0) return 0
        return (totalChapterNum - durChapterIndex - 1).coerceAtLeast(0)
    }

    /**
     * 徽章文案；`null` = 不显示徽章。
     *
     * 三位数以上原样显示 —— 规格要求「显示该数字」，不做 `99+` 折叠
     * （折叠会让「104 章未读」和「900 章未读」看起来一样，对追更读者是无用信息）。
     */
    fun badgeLabel(item: ShelfItem): String? {
        val n = unreadCount(item.totalChapterNum, item.durChapterIndex)
        return if (n > 0) n.toString() else null
    }

    /**
     * 这本书是否有新章节（有更新）。
     *
     * 引擎自己的口径就是比时间戳（`BookshelfBook.latestChapterTime` vs `durChapterTime`），
     * 这里保持同一口径，不额外掺 `lastCheckCount`（那个字段只在「本次刷新发现几章」时有值，
     * App 重启后就不可靠了）。
     */
    fun hasUpdate(item: ShelfItem): Boolean =
        item.latestChapterTime > item.durChapterTime

    /**
     * 是否「从未读过」。
     *
     * 三个条件同时成立才算：没有阅读时间、停在第一章、章内偏移为 0。
     * 只看 `durChapterIndex == 0` 会把「已读完第一章、正要去第二章」的书误判成未读。
     */
    fun neverOpened(item: ShelfItem): Boolean =
        item.durChapterTime <= 0L && item.durChapterIndex == 0 && item.durChapterPos == 0

    /**
     * 副标题第一段：`读到第N章` / `未读`。
     *
     * `N = durChapterIndex + 1`：索引 0 是第一章，显示「第1章」而不是「第0章」。
     */
    fun progressLabel(item: ShelfItem): String =
        if (neverOpened(item)) "未读" else "读到第${item.durChapterIndex + 1}章"

    /**
     * 完整副标题：`读到第12章 · 有更新`。
     *
     * ` · ` 用的是中文间隔点（U+00B7 两侧带空格），与 Part 3 截图里的排版一致；
     * 不用 `|` 也不用全角 `｜`（后者在 12sp 下过粗）。
     */
    fun subtitle(item: ShelfItem): String =
        if (hasUpdate(item)) "${progressLabel(item)} · 有更新" else progressLabel(item)
}

/**
 * 分组匹配 —— 与引擎 `BookDao.flowByGroup` 的 SQL 语义保持一致。
 *
 * 之所以在内存里做而不是每个 tab 换一个 query：书架通常几十本，
 * 一次 `flowAll()` + 内存过滤比切 tab 就重订阅一次 Flow 更稳（也不会因为切太快而闪）。
 * **读的仍然是真实 Room 数据**，只是过滤位置不同。
 *
 * @param userGroupIdsSum 所有 `groupId >= 0` 的分组 id 之和（引擎用同一个技巧：
 *   把分组当位掩码，`sum & book.group == 0` 就是「不属于任何用户分组」）
 */
internal fun ShelfItem.matchesGroup(groupId: Long, userGroupIdsSum: Long): Boolean {
    val isLocal = (type and TYPE_LOCAL) != 0
    val isAudio = (type and TYPE_AUDIO) != 0
    val isVideo = (type and TYPE_VIDEO) != 0
    val isUpdateError = (type and TYPE_UPDATE_ERROR) != 0
    return when (groupId) {
        GROUP_ID_ALL -> true
        GROUP_ID_LOCAL -> isLocal
        GROUP_ID_AUDIO -> isAudio
        GROUP_ID_VIDEO -> isVideo
        GROUP_ID_ERROR -> isUpdateError
        GROUP_ID_NET_NONE -> !isLocal && !isAudio && !isVideo && (this.groupId and userGroupIdsSum) == 0L
        GROUP_ID_LOCAL_NONE -> isLocal && (this.groupId and userGroupIdsSum) == 0L
        else -> (this.groupId and groupId) != 0L
    }
}

// 与 `io.legado.app.constant.BookType` / `BookGroup` 的常量逐值一致。
// 这里**重复一遍而不直接引用**：引用会把「不改引擎」的边界搞模糊（看起来像依赖引擎内部常量），
// 而且单测要能在没有 Android 依赖的纯 JVM 环境跑。值由 `ShelfTextTest` 与引擎对齐校验兜底。
internal const val TYPE_VIDEO = 0b100
internal const val TYPE_UPDATE_ERROR = 0b10000
internal const val TYPE_AUDIO = 0b100000
internal const val TYPE_LOCAL = 0b1_0000_0000

internal const val GROUP_ID_ALL = -1L
internal const val GROUP_ID_LOCAL = -2L
internal const val GROUP_ID_AUDIO = -3L
internal const val GROUP_ID_NET_NONE = -4L
internal const val GROUP_ID_LOCAL_NONE = -5L
internal const val GROUP_ID_VIDEO = -6L
internal const val GROUP_ID_ERROR = -11L
