package com.ayanami.reader.feature.source

import io.legado.app.data.entities.BookSourceCheckState

/**
 * 书源列表的一行 —— **纯数据**，不含 Compose / Room 类型。
 *
 * 数据来源只有一个：`BookSourceDao.flowAll()`（`book_sources_part` 视图），
 * 它已经把 `book_source_check_states` 左连接进来，所以
 * [checkStatus] / [checkDetail] / [checkedAt] **是真实设备数据**，不是猜的。
 */
internal data class SourceItem(
    val bookSourceUrl: String,
    val name: String,
    /** 原始分组串，可能是逗号分隔多组（`AppPattern.splitGroupRegex` = `[,;，；]`）。 */
    val groupRaw: String?,
    val enabled: Boolean,
    val enabledExplore: Boolean,
    val respondTimeMs: Long,
    val checkStatus: String,
    val checkDetail: String,
    val checkedAt: Long,
    val hasExploreUrl: Boolean,
    val hasJs: Boolean,
) {
    val groups: List<String> get() = SourceGroupParser.parse(groupRaw)
}

/**
 * 分组串 → 分组列表。
 *
 * ## 为什么在这里重写一遍拆分
 * 引擎的 `BookSourceDao.dealGroups` 是**私有**的，而 `flowGroups()` 只给
 * 「去重排序后的分组名」，拿不到「这条源属于哪些组」。本页要同时画
 * 分组胶囊和每行的分组标签，所以自己按**同一个正则**拆。
 *
 * 正则与引擎 `AppPattern.splitGroupRegex` 逐字相同：`[,;，；]`
 * —— 半角逗号、分号 + 全角逗号、分号。用别的东西（比如只 split(",")）会把
 * 「🔞中文R18；轻小说」这种源算成一个组。有单测锁住这四种分隔符。
 */
internal object SourceGroupParser {

    /** 与 `io.legado.app.constant.AppPattern.splitGroupRegex` 的值逐字相同。 */
    private val SEPARATORS = Regex("[,;，；]")

    /** 「未分组」的判定集合 —— 空串与引擎的 `BOOK_SOURCE_NO_GROUP_FILTER` 一致。 */
    private const val UNGROUPED_LABEL = "未分组"

    fun parse(raw: String?): List<String> =
        raw.orEmpty()
            .split(SEPARATORS)
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != UNGROUPED_LABEL }
            .distinct()

    /**
     * 从全部书源聚合出胶囊列表。
     *
     * 规则：
     * - 第一个永远是「全部」（不依赖数据）
     * - 之后是**真实存在的**分组，按首次出现顺序（= `customOrder` 顺序），不排序
     *   也不补空组 —— 一个组都没有的源不进胶囊（它的行里显示「未分组」）
     * - 不做「失效」「R18」这类**推测性**胶囊：本页没有校验数据可以支撑它们，
     *   猜出来就是编造（见 C3 的红线）
     */
    fun aggregate(items: List<SourceItem>): List<String> {
        val groups = linkedSetOf<String>()
        items.forEach { groups.addAll(it.groups) }
        return groups.toList()
    }
}

/**
 * 状态徽章的**唯一口径**。
 *
 * ## 红线：没有校验数据就显示「未校验」
 * 引擎的 `book_sources_part` 视图对没有校验行的源给 `checkStatus = 'NEEDS_CHECK'`，
 * 那正是「没校验过」。本页把它显示成**未校验**，绝不推测成「正常」或「失效」。
 *
 * ## 为什么不套 M0-S3c 的五桶标签（READABLE / rule-parse failure / site dead…）
 * 那五桶是**离线对账脚本**跑出来的结论（`docs/parity/source-ledger-ledger43.md`），
 * 记在文档里，**不是设备数据**：
 * - 它只覆盖 43 条（当时导入的那批），与设备上这 44 条的 key 集合不完全一致；
 * - 它不进数据库，App 里读不到；
 * - 若把文档里的结论硬编码进 App，就变成「编造状态」—— 书源变了它也不会跟着变。
 *
 * 所以徽章只反映**设备上真实存在的校验状态**，五桶口径留给离线对账文档。
 * 这条决定登记在 `docs/parity/DEVIATIONS.md`。
 */
internal enum class SourceStatus(val label: String) {
    /** `NEEDS_CHECK` 或任何未知值 —— 一律未校验，不猜 */
    UNCHECKED("未校验"),
    PASSED("正常"),
    FAILED("失效"),
    UNCHECKABLE("无法校验"),
}

internal object SourceStatusText {

    /** 引擎的 `checkStatus` 字符串 → 徽章。未知值不抛异常、不猜，落回「未校验」。 */
    fun of(checkStatus: String?): SourceStatus = when (checkStatus) {
        BookSourceCheckState.PASSED -> SourceStatus.PASSED
        BookSourceCheckState.FAILED -> SourceStatus.FAILED
        BookSourceCheckState.UNCHECKABLE -> SourceStatus.UNCHECKABLE
        else -> SourceStatus.UNCHECKED
    }

    fun badge(item: SourceItem): SourceStatus = of(item.checkStatus)

    /**
     * 徽章右边的补充信息（可空）。
     *
     * - `PASSED` → 响应时间（**只有校验过才显示**）
     * - `FAILED` / `UNCHECKABLE` → 点名具体失败字段（R-CHK-2：`ruleToc.chapterList 为空` 这种）
     * - `UNCHECKED` → `null`
     *
     * ## 为什么响应时间只在 PASSED 时显示
     * `book_sources.respondTime` 的默认值是 **180000**（未测过）。设备上 44 条源里
     * 恰好有 12 条就停在这个默认值。若照直显示成「180.0 秒」，用户会以为
     * 「这条源测过、很慢」，实际是**从没测过** —— 那是另一种编造。
     */
    fun detail(item: SourceItem): String? = when (badge(item)) {
        // 即使状态是 PASSED，也要 `checkedAt > 0` 才显示响应时间 ——
        // 否则「状态被写成 PASSED 但从未真正测过」时仍会编造一个耗时。
        SourceStatus.PASSED -> formatRespondTime(item.respondTimeMs, checked = item.checkedAt > 0L)
        SourceStatus.FAILED, SourceStatus.UNCHECKABLE ->
            item.checkDetail.takeIf { it.isNotBlank() }
        SourceStatus.UNCHECKED -> null
    }

    /** `3266ms → "3.3 秒"`；`>= 60s → "3 分 6 秒"`。 */
    /**
     * 响应时间文案。
     *
     * @param checked 这条源**是否真的被校验过**（`checkedAt > 0`）。
     *   引擎给未校验的源填的是默认值 `respondTime = 180000`，照直显示「3 分」
     *   等于编造「测过、但是很慢」。没测过就返回 `null`，UI 不显示这一段。
     */
    fun formatRespondTime(ms: Long, checked: Boolean): String? {
        if (!checked) return null
        if (ms <= 0L) return null
        if (ms < 60_000L) return String.format(java.util.Locale.CHINA, "%.1f 秒", ms / 1000.0)
        val minutes = ms / 60_000L
        val seconds = (ms % 60_000L) / 1000L
        return if (seconds == 0L) "$minutes 分" else "$minutes 分 $seconds 秒"
    }

    /** 行内分组的展示文案：`未分组` 或 `组A · 组B`。 */
    fun groupLabel(item: SourceItem): String =
        item.groups.joinToString(" · ").ifBlank { "未分组" }
}

/**
 * 多选状态机（C4 的核心，纯逻辑、可单测）。
 *
 * ## 为什么要一个类而不是几个 `mutableStateOf`
 * 多选有三个容易写错的地方，写散在 UI 里必然出错：
 * 1. **筛选变化后选中的项可能已经不可见** —— 此时底部操作栏的「删除 3 条」
 *    会删掉用户看不见的源。用 [retainVisible] 在筛选变化时收口。
 * 2. 全选必须**只选当前可见的**（不是全库 44 条）。
 * 3. 选满 0 条时必须退出多选态（否则底部栏一直挂着，看着像卡住）。
 *
 * 内部容器是 Compose 的 `mutableStateListOf`（见下方 `selected` 的注释）——
 * **不能用普通 `linkedSetOf`**，那样改集合不会触发重组，多选 UI 永远打不开。
 * 选中顺序仍按点击顺序（SnapshotStateList 保序），可重复执行同一批操作。
 */
internal class SourceSelection {

    /**
     * **必须是 Compose 的 `SnapshotStateList`**，不能是普通的 `linkedSetOf`。
     *
     * ## M0-S6b 审核抓到的真 bug
     * 第一版用的是 `linkedSetOf<String>()`，配合 UI 里的
     * `val selectedUrls = remember(selection) { selection.urls }`，
     * 结果**多选根本进不去**：
     * 1. `toggle()` 改的是普通集合 → 不触发重组
     * 2. `remember(selection)` 的 key 是同一个对象引用 → 永不失效
     * 两个问题叠加，`multi` 永远是 `false`，长按毫无反应。
     *
     * 换成 `SnapshotStateList` 后，对它的读写都在 Compose 快照系统里，
     * `size` / `isSelected` / `urls` 的读取会自动建立订阅。
     *
     * ## 为什么仍然叫 `SourceSelection` 而不是直接用 `mutableStateListOf`
     * `retainVisible` / `toggleAll` / `isActive` 这些语义在 UI 里写一遍必然出错，
     * 收在一个类里才好测（18 个单测覆盖）。内部容器换成 snapshot 版即可。
     */
    private val selected = androidx.compose.runtime.mutableStateListOf<String>()

    val urls: List<String> get() = selected.toList()

    val size: Int get() = selected.size

    val isActive: Boolean get() = selected.isNotEmpty()

    fun isSelected(url: String): Boolean = selected.contains(url)

    /** 长按 / 点击进入或退出多选。返回是否进入了多选态。 */
    fun toggle(url: String): Boolean {
        if (!selected.remove(url)) selected.add(url)
        return isActive
    }

    /** 选中（不切换）。用于长按进入多选后立刻带上长按的那一条。 */
    fun add(url: String) {
        selected.add(url)
    }

    /** 全选 / 全不选**当前可见**的项。 */
    fun toggleAll(visibleUrls: List<String>) {
        if (visibleUrls.isNotEmpty() && visibleUrls.all { selected.contains(it) }) {
            val drop = visibleUrls.toSet()
            selected.removeAll { it in drop }
        } else {
            visibleUrls.forEach { if (!selected.contains(it)) selected.add(it) }
        }
    }

    /** 筛选 / 搜索变化后，把已不可见的选中项丢掉 —— 防止「删掉看不见的源」。 */
    fun retainVisible(visibleUrls: Collection<String>) {
        val keep = visibleUrls.toSet()
        selected.removeAll { it !in keep }
    }

    fun clear() {
        selected.clear()
    }
}

/** 书源页顶部的筛选胶囊。 */
internal sealed interface SourceFilter {
    val label: String

    /** 「全部」—— 不做任何过滤 */
    data object All : SourceFilter {
        override val label: String = "全部"
    }

    /** 只看已启用 / 已禁用（对应 `enabled` 字段，真实列） */
    data class EnabledOnly(val enabled: Boolean) : SourceFilter {
        override val label: String = if (enabled) "已启用" else "已禁用"
    }

    /** 按真实的 `bookSourceGroup` 过滤（一组一个胶囊） */
    data class Group(val name: String) : SourceFilter {
        override val label: String = name
    }
}

internal object SourceFilters {

    /**
     * 胶囊顺序：全部 → 已启用 → 已禁用 → 真实分组。
     *
     * 「已启用/已禁用」放在分组前面，因为它们是**状态**而非分类，
     * 且两者都是真实列，不是推测。
     */
    fun build(items: List<SourceItem>): List<SourceFilter> =
        listOf(
            SourceFilter.All,
            SourceFilter.EnabledOnly(true),
            SourceFilter.EnabledOnly(false),
        ) + SourceGroupParser.aggregate(items).map { SourceFilter.Group(it) }

    fun apply(items: List<SourceItem>, filter: SourceFilter): List<SourceItem> = when (filter) {
        SourceFilter.All -> items
        is SourceFilter.EnabledOnly -> items.filter { it.enabled == filter.enabled }
        is SourceFilter.Group -> items.filter { filter.name in it.groups }
    }

    /**
     * 搜索 + 筛选 + 排序一次做完。
     *
     * 搜索口径与引擎 `BookSourceDao.flowSearch` 对齐：名称 / 分组 / URL **任一**包含关键词。
     * 排序用 `customOrder`（引擎视图已按它 asc 返回，这里保持稳定顺序不重排）。
     */
    fun query(items: List<SourceItem>, keyword: String, filter: SourceFilter): List<SourceItem> {
        val byFilter = apply(items, filter)
        val key = keyword.trim()
        if (key.isEmpty()) return byFilter
        return byFilter.filter {
            it.name.contains(key, ignoreCase = true) ||
                it.bookSourceUrl.contains(key, ignoreCase = true) ||
                (it.groupRaw?.contains(key, ignoreCase = true) == true)
        }
    }
}
