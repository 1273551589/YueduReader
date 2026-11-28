package com.ayanami.reader.feature.read

/**
 * `ReadView.CallBack` 的 13 个成员 —— **逐个登记**「谁触发、本步怎么处置」。
 *
 * ## 为什么要有这张表
 * 三个理由，都不是为了好看：
 *
 * 1. **防漏实现**：`CallBack` 是接口，漏一个方法编译就红。但「实现了」不等于「实现了」——
 *    写个 `= Unit` 也能编译。这张表强制给每个成员写明**处置等级**，
 *    `DEFERRED` 的必须同时出现在 `docs/parity/DEVIATIONS.md`（单测守着这条）。
 *
 * 2. **防假实现**：S7b 才做的菜单如果在这里写 `IMPLEMENTED`，单测会红 ——
 *    因为 `deferredInS7b` 是一个常量集合，界面代码只能引用它，不能自己声明。
 *
 * 3. **防误解触发点**：`screenOffTimerStart` 看着像「关屏定时器」，其实是
 *    **`ReadView.upContent()` 每次刷新正文都会调**（`ReadView.kt` 里 3 处调用点）。
 *    不写清触发点，验收时会误以为「没触发 = 没实现」。
 *
 * ## 与引擎的对应关系
 * 触发点全部来自引擎源码（`ReadView.kt` / `PageDelegate.kt` / `ContentTextView.kt`），
 * 不是猜的。行号见 `docs/parity/steps/M0-S7a-evidence.md` 的对照表。
 */
internal enum class ReaderCallbackStatus {
    /** 本步真做事（有可观察效果：UI / DB / 系统栏）。 */
    IMPLEMENTED,

    /** 本步只留接口 + 用户可见的「未实现」提示，真功能在 S7b。 */
    DEFERRED_S7B,
}

/**
 * 一个 `ReadView.CallBack` 成员。
 *
 * @param name 必须与 `ReadView.CallBack` 里的成员名**完全一致**（单测核对清单）
 * @param trigger 引擎里谁会调它 —— 写清触发路径，验收时才知道怎么造证据
 * @param status 处置等级
 */
internal data class ReaderCallbackEntry(
    val name: String,
    val trigger: String,
    val status: ReaderCallbackStatus,
)

internal object ReaderCallbacks {

    /**
     * 13 个成员，顺序与 `ReadView.kt` 的 `interface CallBack` 声明一致。
     * 单测断言 `size == 13` 且名字集合完全相等 —— 引擎升级加了方法，测试会红。
     */
    val entries: List<ReaderCallbackEntry> = listOf(
        ReaderCallbackEntry(
            name = "isInitFinish",
            trigger = "ReadView.currentChapter / nextChapter / prevChapter 的 getter " +
                "（ReadView.kt:1220/1226/1232）—— 为 false 时三章都返回 null，正文不出来",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "showActionMenu",
            trigger = "点击区域动作 0（默认中区 AppConfig.clickActionMC=0）" +
                "→ ReadView.click() → ReadView.kt:816",
            // 状态 B 的菜单是 S7b；本步点击中区给出明确的「未实现」提示，不留死点击
            status = ReaderCallbackStatus.DEFERRED_S7B,
        ),
        ReaderCallbackEntry(
            name = "screenOffTimerStart",
            trigger = "ReadView.upContent()（ReadView.kt:1024）+ 触摸抬起（:334/:403）" +
                "—— **每次刷新正文都会调**，是最容易拿到的证据",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "showTextActionMenu",
            trigger = "长按选中文字后抬手（ReadView.kt:434/456）",
            status = ReaderCallbackStatus.DEFERRED_S7B,
        ),
        ReaderCallbackEntry(
            name = "autoPageStop",
            trigger = "自动翻页被打断时由 PageDelegate 调（PageDelegate.kt:179）",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "openChapterList",
            trigger = "点击区域动作 10 → ReadView.kt:830",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "addBookmark",
            trigger = "点击区域动作 7 → ReadView.kt:825",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "toggleBookmark",
            trigger = "下拉书签手势（ReadView.kt:417）",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "changeReplaceRuleState",
            trigger = "点击区域动作 9 → ReadView.kt:829",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "setReplacePreview",
            trigger = "净化预览手势开始/结束（ReadView.kt:193 / :540）",
            status = ReaderCallbackStatus.DEFERRED_S7B,
        ),
        ReaderCallbackEntry(
            name = "openSearchActivity",
            trigger = "点击区域动作 11 → ReadView.kt:831",
            status = ReaderCallbackStatus.DEFERRED_S7B,
        ),
        ReaderCallbackEntry(
            name = "upSystemUiVisibility",
            trigger = "ReadView.onSizeChanged()（ReadView.kt:264）—— 尺寸一变就调，" +
                "是状态 A 沉浸策略的入口",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
        ReaderCallbackEntry(
            name = "sureNewProgress",
            trigger = "云端进度比本地新时（ReadView.kt:833 动作 12 + ReadBookViewModel.kt:189）",
            status = ReaderCallbackStatus.IMPLEMENTED,
        ),
    )

    /** 名字集合 —— 单测拿它和「引擎接口应有成员」清单比对。 */
    val names: Set<String> = entries.map { it.name }.toSet()

    /** S7b 欠账：这些必须在 `DEVIATIONS.md` 里有条目，单测守这条不变量。 */
    val deferredInS7b: Set<String> = entries
        .filter { it.status == ReaderCallbackStatus.DEFERRED_S7B }
        .map { it.name }
        .toSet()

    val implementedInS7a: Set<String> = entries
        .filter { it.status == ReaderCallbackStatus.IMPLEMENTED }
        .map { it.name }
        .toSet()

    fun statusOf(name: String): ReaderCallbackStatus? =
        entries.firstOrNull { it.name == name }?.status

    /**
     * 点击区域动作表 —— 镜像 `ReadView.click(action)` 的 `when (action)` 分支。
     *
     * 列在这里是为了回答一个具体问题：**「哪些点击动作会落到我没实现的回调上？」**
     * 用户可以把任意一个 3×3 区域配成 0..13 中任一动作（`ClickActionConfigDialog`），
     * 配到 5/6（朗读段落）或 8（编辑正文）在本步都没有对应行为 ——
     * 那两个动作不走 `CallBack`，是 ReadView 直接调引擎（`ReadAloud` / `ContentEditDialog`），
     * 属于 S7b/S8 范围。
     */
    val clickActions: Map<Int, String> = linkedMapOf(
        0 to "showActionMenu",
        1 to "nextPage",
        2 to "prevPage",
        3 to "nextChapter",
        4 to "prevChapter",
        5 to "readAloudPrevParagraph",
        6 to "readAloudNextParagraph",
        7 to "addBookmark",
        8 to "editContent",
        9 to "changeReplaceRuleState",
        10 to "openChapterList",
        11 to "openSearchActivity",
        12 to "syncProgress",
        13 to "readAloudPlayPause",
    )

    /** 某个点击动作会不会走到 [deferredInS7b] 里的回调。 */
    fun isDeferredClickAction(action: Int): Boolean =
        clickActions[action]?.let { it in deferredInS7b } == true
}
