package com.ayanami.reader.feature.source

/**
 * 五桶分类（R-SRC-9）。
 *
 * ## 为什么需要这一层
 * 规格要求报 **五桶**：`READABLE / needs webView / needs Packages.* / rule-parse failure / site dead`，
 * 但引擎只落 4 个状态（`PASSED` / `FAILED` / `UNCHECKABLE` / `NEEDS_CHECK`）。
 * 所以必须从 `FAILED` 的 `detail` 文本里判阶段。
 *
 * 这是**我自己的判断逻辑**，不是引擎给的 —— 所以有单测 + 变异守着。
 */
internal enum class SourceBucket(val label: String) {
    /** 四阶段全过 */
    READABLE("可读"),

    /** 需要 WebView（部分站点必须渲染 JS 才能拿目录/正文） */
    NEEDS_WEBVIEW("需 WebView"),

    /** 需要 `Packages.*`（Android 原生能力，纯 HTTP 拿不到） */
    NEEDS_PACKAGES("需 Packages.*"),

    /** 规则解析失败（能连上，但 `ruleSearch` / `ruleToc` 等取不到东西） */
    RULE_PARSE_FAILURE("规则解析失败"),

    /** 站点侧问题（连接超时 / DNS / 404 / 5xx），不是规则的问题 */
    SITE_DEAD("站点不可达"),

    /** 引擎自己放弃（依赖缺失等），不算失败也不算可读 */
    UNCHECKABLE("无法校验"),

    /**
     * **还没查过**。
     *
     * 规格 R-SRC-9 的五桶里没有这一类，但现实中必有一批源没跑过。
     * 把它单列而不混进任何失败桶 —— 「没查」和「查了失败」是两件事，
     * 混在一起会让台账看起来像 44 条全挂了。
     */
    UNCHECKED("未校验"),
    ;

    /** 是否算「失败」（台账里要统计的那些） */
    val isFailure: Boolean
        get() = this == NEEDS_WEBVIEW || this == NEEDS_PACKAGES ||
            this == RULE_PARSE_FAILURE || this == SITE_DEAD
}

internal object SourceBuckets {

    // 引擎的四个状态常量（与 BookSourceCheckState 逐字一致）
    private const val NEEDS_CHECK = "NEEDS_CHECK"
    private const val PASSED = "PASSED"
    private const val FAILED = "FAILED"
    private const val UNCHECKABLE = "UNCHECKABLE"

    /**
     * 从引擎落库的 `(status, detail)` 判桶。
     *
     * @param status `book_source_check_states.status`
     * @param detail `book_source_check_states.detail`（引擎 `CheckSourceService:223` 拼的）
     */
    fun of(status: String, detail: String): SourceBucket = when (status) {
        PASSED -> SourceBucket.READABLE
        UNCHECKABLE -> SourceBucket.UNCHECKABLE
        NEEDS_CHECK -> SourceBucket.UNCHECKED
        FAILED -> failureBucketOf(detail)
        // 引擎将来加新状态 → 不能崩，也不能假装可读
        else -> SourceBucket.UNCHECKED
    }

    /**
     * `FAILED` 的细分。
     *
     * ## 判定顺序（两块都要，不冲突）
     *
     * 1. **具体失效组名（搜索失效/发现失效/目录失效）最先判** —— 它们是硬事实
     *    （引擎的 detail 结构是「组名 | 附加说明」，组名在前）
     * 2. **站点侧关键词（dns/timeout/connect）在通用「解析」之前判** ——
     *    「DNS 解析失败」含「解析」两个字，若让通用解析先跑，网络问题会被误报成规则问题
     *
     * 两条各自解决不同问题，不是互相矛盾。单测
     * `mixedFailurePrefersRuleParse` / `dnsParseFailureIsSiteDeadNotRuleParse` 锁死。
     *
     * ⚠️ 第一版这两处的注释互相矛盾（一处说「先判规则」，一处说「站点必须先判」），
     * 审核指出后已统一。
     *
     * ## 关键词来源
     * 引擎 `CheckSourceService:223` 拼的 detail 形如：
     * `分组名非法 | 搜索失败 | // Error: ruleSearch.bookList 为空`
     * - WebView：引擎消息含 `webView` / `WebView`
     * - Packages：含 `Packages.`（Android 原生类引用）
     * - 规则：含 `rule`（ruleSearch/ruleToc/ruleContent）、`解析`、`为空`、`选择器`
     * - 其余：连接/超时/DNS/HTTP 状态码
     */
    private fun failureBucketOf(detail: String): SourceBucket {
        if (detail.isBlank()) {
            // 引擎对 PASSED 才清空 detail；FAILED 却空 detail 说明是
            // 「校验结果未写回」之类的内部问题 —— 不能猜成站点挂了
            return SourceBucket.UNCHECKABLE
        }
        val d = detail.lowercase()
        return when {
            d.contains("webview") -> SourceBucket.NEEDS_WEBVIEW
            d.contains("packages.") -> SourceBucket.NEEDS_PACKAGES

            // ---- 引擎的真实失败文案（实测 44 源校验后归纳）----
            //
            // `CheckSourceService` 落库的 detail 形如：
            //   搜索失效 | 校验失败:搜索失效 | // Error: 搜索失效
            //   发现失效
            //   搜索目录失效 / 发现目录失效
            //   搜索目录失效, 发现目录失效 | ...
            //
            // 这些是**规则层面**取不到东西（站是活的，但规则没匹配到），
            // 所以归 RULE_PARSE_FAILURE。**不能归 site dead** ——
            // 那会把「规则要修」误报成「站点挂了」，是两种完全不同的处置。
            detail.contains("搜索失效") ||
                detail.contains("发现失效") ||
                detail.contains("目录失效") ||
                // 审核指出的盲区：这些也是规则/正文层失败，不是站点挂
                detail.contains("js失效") ||
                detail.contains("搜索正文失效") ||
                detail.contains("发现正文失效") -> SourceBucket.RULE_PARSE_FAILURE

            // 域名层失败（`checkDomain` 开启时才会出现）
            detail.contains("域名失效") -> SourceBucket.SITE_DEAD

            // ---- 站点侧必须先判，否则会被下面的「解析」错杀 ----
            //
            // 实测陷阱：「DNS 解析失败」里含「解析」两个字，
            // 如果先判规则就会把**网络问题**误报成**规则问题**，处置完全不同。
            // 同理「connect timeout」里的 timeout 也必须在规则之前判。
            d.contains("timeout") || detail.contains("超时") ||
                d.contains("unreachable") || d.contains("dns") ||
                d.contains("connect") || d.contains("ssl") ||
                Regex("\\bhttp\\s*[45]\\d\\d", RegexOption.IGNORE_CASE).containsMatchIn(detail) ||
                d.contains("http 5") || d.contains("http 4") -> SourceBucket.SITE_DEAD

            // 规则字段名（ruleSearch/ruleToc/...）、解析类文案
            d.contains("rule") ||
                detail.contains("为空") ||
                detail.contains("选择器") ||
                detail.contains("解析") -> SourceBucket.RULE_PARSE_FAILURE

            // 认不出来的，宁可说「无法校验」也不瞎猜
            else -> SourceBucket.UNCHECKABLE
        }
    }

    /** 五桶台账的汇总行。 */
    internal data class Summary(
        val total: Int,
        val byBucket: Map<SourceBucket, Int>,
    ) {
        fun count(b: SourceBucket): Int = byBucket[b] ?: 0

        /** 一行可读的分布，如 `可读 9 · 规则解析失败 20 · 站点不可达 14 · 未校验 1` */
        fun format(): String = SourceBucket.entries
            .filter { count(it) > 0 }
            .joinToString(" · ") { "${it.label} ${count(it)}" }
    }

    fun summarize(statuses: List<Pair<String, String>>): Summary {
        val counts = mutableMapOf<SourceBucket, Int>()
        statuses.forEach { (status, detail) ->
            val b = of(status, detail)
            counts[b] = (counts[b] ?: 0) + 1
        }
        return Summary(total = statuses.size, byBucket = counts)
    }
}
