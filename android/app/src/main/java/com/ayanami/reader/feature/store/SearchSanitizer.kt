package com.ayanami.reader.feature.store

import io.legado.app.data.entities.SearchBook

/**
 * 搜索结果清洗。
 *
 * ## 为什么需要
 * 实测发现源会把**错误页当成书**解析出来：
 *
 * | 源 | 被当书名的内容 |
 * |---|---|
 * | 🔞 肉书屋 | `You do not have permission to view this directory or page using the credentials that you supplied.` |
 * | 🚬 烟锁重楼 | `1` |
 *
 * 原因是站点返回了 403/404 页，而 `ruleSearch` 的选择器在错误页上
 * 恰好匹配到了某些节点。这些脏数据如果直接进 UI，用户会看到一堆
 * 明显不是书名的东西，比"搜不到"更糟。
 *
 * ## 判定策略（宁可错杀，不可放过）
 * 三条独立规则，任一命中即丢弃：
 * 1. **书名像 HTTP 错误信息**：含 permission / denied / not found / error 等
 * 2. **书名太短且不是汉字**：纯数字/单字符（如 `1`）—— 真实中文书名极少只有一个数字
 * 3. **书名里没有中文**：纯 ASCII 长句（bookUrl 也存在但 name 是英文错误页）
 */
internal object SearchSanitizer {

    /**
     * 明显的错误页文案特征。**全小写比较**。
     */
    private val ERROR_MARKERS = listOf(
        "permission",
        "denied",
        "not found",
        "forbidden",
        "unauthorized",
        "you do not have",
        "access denied",
        "server error",
        "service unavailable",
        "bad gateway",
        "404",
        "403",
        "500",
        "502",
        "503",
        "域名",
        "已过期",
        "无法访问",
        "网站维护",
        "cloudflare",
    )

    private val HAN = Regex("[\\u4e00-\\u9fff]")

    /**
     * 这本书的名字是否可信。
     *
     * @return true = 看起来是真书名
     */
    fun looksLikeRealBook(book: SearchBook): Boolean {
        val name = book.name.trim()
        if (name.isEmpty()) return false
        if (name.length > 80) return false          // 书名不会有 80 字

        val lower = name.lowercase()
        // 规则 1：错误页文案
        if (ERROR_MARKERS.any { lower.contains(it) }) return false

        // 规则 2：没有中文的书名
        val hasHan = HAN.containsMatchIn(name)
        if (!hasHan) {
            val hasLetter = name.any { it.isLetter() }
            if (hasLetter) {
                // 有字母（英文原著等）：长度 2..60
                return name.length in 2..60
            }
            // 纯数字/符号：`1` 是脏数据（实测抓到过），
            // 但 `1984` 是真实书名 —— 用长度 3 作为分界。
            // 阈值选 3 而不是 2，是因为实测里被污染的书名是单字符数字。
            val digitsOnly = name.all { it.isDigit() }
            return digitsOnly && name.length >= 3
        }

        // 规则 3：有中文但全是符号混一个汉字（如 `1` 之外的一两个字符）
        // —— 中文书名至少 2 个字符才算
        if (hasHan && name.length < 2) return false

        return true
    }

    /** 过滤一批结果。 */
    fun filter(books: List<SearchBook>): List<SearchBook> =
        books.filter { looksLikeRealBook(it) }
}
