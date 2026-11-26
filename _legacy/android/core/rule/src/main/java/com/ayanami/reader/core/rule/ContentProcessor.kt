package com.ayanami.reader.core.rule

import com.ayanami.reader.core.model.ReplaceRule

/**
 * 正文/标题净化 —— 对齐 Legado 的 `ContentProcessor`。
 *
 * ### 职责边界（很重要）
 *
 * 这里**只**做「拿到一串文本之后」的清洗，不抓网络、不解析规则。
 * 所以它既能被书源链路调，也能被 Pixiv 小说链路调 —— 后者不需要
 * 任何 Legado 规则，但同样需要去掉「上一章/下一章」。
 *
 * ### 三步
 *
 * 1. **书源自带的 `replaceRegex`** —— 只在有值时执行，是源作者写的
 *    `##正则##替换`。这是修复「正文有上一章/下一章」的第一顺位，因为
 *    源作者最清楚自家站点的导航文字长什么样。
 * 2. **用户/内置的 [ReplaceRule] 链** —— 通用清洗，逐条 apply。
 * 3. **收尾规整** —— 去掉多余空行、行尾空白。
 *
 * ### 正则安全
 *
 * 每条规则都走 [RegexGuard]（带超时的替换）。书源规则包是**用户导入的**，
 * 一个 `(a+)+$` 就能把主线程挂死；净化链里规则数量又多，
 * 不设超时等于给一个卡死入口。
 */
object ContentProcessor {

    /**
     * 执行净化。
     *
     * @param text        原始正文（可能是 HTML，也可能是纯文本）
     * @param sourceReplaceRegex 书源自带的 `ruleContent.replaceRegex`
     * @param rules       用户启用 + 内置的替换规则
     * @param isHtml      `true` 时先走 [HtmlFormatter] 把 HTML 转成带换行的纯文本
     * @param applyBuiltinFallback 规则链为空时是否仍执行「导航行清场」
     *                    （内置规则被用户整体关闭时传 false）
     */
    fun process(
        text: String,
        sourceReplaceRegex: String? = null,
        rules: List<ReplaceRule> = emptyList(),
        isHtml: Boolean = true,
        applyBuiltinFallback: Boolean = true,
        /**
         * `@js:` / `<js>` 形态 replaceRegex 的执行器：(脚本, 当前正文) → 替换结果。
         * 由 SourceSession 注入（这里不持有 JS 运行时）；为 null 时脚本规则跳过。
         */
        jsExecutor: ((script: String, text: String) -> String?)? = null
    ): String {
        if (text.isEmpty()) return text

        // ---- 1. HTML → 文本 ----
        var out = if (isHtml) HtmlFormatter.formatKeepImg(text) else text

        // ---- 2. 书源自带的 replaceRegex ----
        // Legado 的执行顺序：先按行 trim，再整体应用规则。
        // trim 这一步不能省：导航行常带大量缩进空白，不 trim 正则的 `^\\s*` 会失效。
        if (!sourceReplaceRegex.isNullOrBlank()) {
            out = out.split('\n').joinToString("\n") { it.trim() }
            out = applyReplaceRegexField(out, sourceReplaceRegex, jsExecutor)
        }

        // ---- 3. 规则链 ----
        val effective = rules.filter { it.isActive && it.affectsContent }
        if (effective.isNotEmpty()) {
            // 逐行 trim 一次 —— Legado 的 ContentProcessor 也是先做这一步，
            // 否则 `^\\s*上一章` 这类锚定规则匹配不到（行首有全角空格）
            out = out.split('\n').joinToString("\n") { it.trim() }
            for (rule in effective.sortedBy { it.order }) {
                out = applyRule(out, rule)
            }
        } else if (applyBuiltinFallback) {
            // 用户没启用任何规则（或全删了）：仍然清掉最典型的导航行。
            // 这是「默认可用」的兜底，不等于偷偷改用户设置 —— 只是不让
            // 用户第一次打开就看见「上一章 返回目录」。
            out = out.split('\n').joinToString("\n") { it.trim() }
            for (rule in ReplaceRule.BUILTIN) {
                out = applyRule(out, rule)
            }
        }

        return tidy(out)
    }

    /**
     * 只清洗标题（不做 HTML 转换 —— 标题是纯文本）。
     *
     * 标题上的净化只跑 `scopeTitle = true` 的规则，避免把正文规则
     * 误用到章名上（比如「行内页码标记」会把《第1/3章》删掉）。
     */
    fun processTitle(title: String, rules: List<ReplaceRule> = emptyList()): String {
        if (title.isEmpty()) return title
        var out = title
        rules.filter { it.isActive && it.scopeTitle }.sortedBy { it.order }.forEach { rule ->
            out = applyRule(out, rule)
        }
        return out.trim()
    }

    /** 应用单条规则。[RegexGuard] 保证不会因为灾难性回溯卡死。 */
    private fun applyRule(text: String, rule: ReplaceRule): String =
        if (rule.isRegex) {
            // 规则链是**行导向**的（`^上一章…$`），必须开多行锚定，
            // 否则 `^` 只匹配全文开头，一条导航行都删不掉。
            applyRuleText(text, rule.pattern, rule.replacement, multiline = true)
        } else {
            // 纯文本替换：不需要超时保护
            text.replace(rule.pattern, rule.replacement)
        }

    /**
     * 执行书源 `ruleContent.replaceRegex` 字段。
     *
     * ### 这个字段不是裸正则
     *
     * Legado 的写法是 `##正则##替换##`（与规则串里的 `##` 后缀语法同源）：
     *
     * | 写法 | 含义 |
     * |---|---|
     * | `a##b` | 正则 `b` → 空串 |
     * | `a##b##c` | 正则 `b` → `c` |
     * | `a##b##c###` | 同上，但只替换第一个匹配 |
     *
     * 旧实现把这个串**整串**当正则编译，于是 `##<div>…</div>####` 这种
     * 根本匹配不到任何东西 —— 这就是「正文里上一章/下一章一直删不掉」的
     * 直接原因（规则写了、也执行了，但执行的是错的串）。
     *
     * 以 `@js:` / `<js>` 开头的则交给脚本：脚本的返回值是**完整的替换结果**。
     */
    private fun applyReplaceRegexField(
        text: String,
        field: String,
        jsExecutor: ((String, String) -> String?)?
    ): String {
        val trimmed = field.trim()
        if (isScript(trimmed)) {
            val script = if (trimmed.startsWith("@js:", ignoreCase = true)) {
                trimmed.substring(4)
            } else {
                val close = trimmed.lastIndexOf("</js>", ignoreCase = true)
                if (close < 0) return text
                trimmed.substring(4, close)
            }
            // 脚本失败或返回空：保留原文，宁可多几行杂讯也不能把正文清空
            return jsExecutor?.invoke(script, text)?.takeIf { it.isNotBlank() } ?: text
        }

        val split = RuleAnalyzer.splitRegex(trimmed) ?: return text
        return RegexGuard.replaceTimeout(
            input = text,
            pattern = split.pattern,
            replacement = split.replacement,
            onlyFirst = split.onlyFirst
        ) ?: text
    }

    private fun isScript(rule: String): Boolean =
        rule.startsWith("@js:", ignoreCase = true) ||
            rule.startsWith("<js>", ignoreCase = true)

    private fun applyRuleText(
        text: String,
        pattern: String,
        replacement: String,
        multiline: Boolean = false
    ): String {
        if (pattern.isEmpty()) return text
        val guarded = RegexGuard.replaceTimeout(
            input = text,
            pattern = pattern,
            replacement = replacement,
            onlyFirst = false,
            multiline = multiline
        )
        // null = 超时。保留原文比丢内容好 —— 用户至少还能读到正文，
        // 只是没被净化干净。编译失败也走这条（RegexGuard 内部已记录）。
        return guarded ?: text
    }

    /**
     * 收尾：合并多余空行、去首尾空白。
     *
     * 不做「每段加缩进」—— 那是排版层（阅读器）的事，
     * 在这里加会让「用户关掉首行缩进」的设置失效。
     */
    private fun tidy(text: String): String = text
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        // 3 个以上连续换行 → 2 个（保留段落分隔，不保留大片空白）
        .replace(Regex("\n{3,}"), "\n\n")
        .replace(Regex("[ \t\u00A0\u3000]+\n"), "\n")
        .trim()
}
