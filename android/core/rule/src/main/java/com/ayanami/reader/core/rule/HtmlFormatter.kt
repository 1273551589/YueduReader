package com.ayanami.reader.core.rule

/**
 * HTML → 纯文本 —— 对齐 Legado 的 `HtmlFormatter`。
 *
 * ### 为什么必须有一个统一实现
 *
 * v0.7.x 在 `SourceSession.cleanHtml` 里手写了一串 `replace`：
 * ```
 * <br> → \n、</p> → \n、<[^>]+> → ""、&nbsp; → 空格 …
 * ```
 * 问题有三个：
 *
 * 1. **`</div>` / `</h1>` / `</li>` 不换行** —— 小段落用 div 分行的站点
 *    会挤成一整坨，读起来像没有分段。
 * 2. **`<script>` / `<style>` 的内容会被当成正文留下** ——
 *    `<[^>]+>` 只吃标签本身，标签里的 JS/CSS 代码原样变成"正文"。
 * 3. **实体只认 5 个** —— `&#12288;`（全角空格）、`&hellip;`、`&ldquo;`
 *    全部原样留在文本里。
 *
 * 现在统一走这里，并且**保留 `<img>` 标签**（图片型书源靠它抽图）。
 */
object HtmlFormatter {

    /** 会产生换行的块级标签（开头和结尾都要换）。 */
    private val BLOCK_TAGS = setOf(
        "p", "div", "br", "hr", "h1", "h2", "h3", "h4", "h5", "h6",
        "li", "tr", "dd", "dt", "blockquote", "section", "article",
        "header", "footer", "table", "ul", "ol", "dl", "figure", "figcaption"
    )

    /** 整段丢弃（连同内容）。 */
    private val DROP_WITH_CONTENT = Regex(
        "<(script|style|noscript|iframe|svg)\\b[^>]*>[\\s\\S]*?</\\1\\s*>",
        RegexOption.IGNORE_CASE
    )

    /** 注释。 */
    private val COMMENT = Regex("<!--[\\s\\S]*?-->")

    /**
     * 转成纯文本，**保留 `<img>` 标签**（图片型源要用）。
     *
     * @param html 原始 HTML 片段，也可以是纯文本（无标签时原样返回）
     * @param baseUrl 用于把 `<img src>` 补齐成绝对地址；空串则不处理
     */
    fun formatKeepImg(html: String?, baseUrl: String = ""): String {
        // `var s = html ?: return` —— 不能先 `html ?: return` 再 `var s = html`：
        // 单独一句 elvis 不会让编译器 smart-cast 参数，`s` 会被推断成 String?。
        var s: String = html ?: return ""
        if (s.isEmpty()) return ""

        // 1) 先丢掉整段不需要的内容（顺序很重要：必须在剥标签之前，
        //    否则脚本内容已经被当成文本混进来了）
        s = DROP_WITH_CONTENT.replace(s, "")
        s = COMMENT.replace(s, "")

        // 2) `<img>` 先换成占位符保起来，避免下面的剥标签把它一起吃掉。
        //    用不可见私用区字符包住，正文里不会自然出现。
        val images = ArrayList<String>()
        s = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE).replace(s) { m ->
            val src = extractImgSrc(m.value)
            if (src.isEmpty()) {
                ""     // 没有 src 的 img 直接丢掉（懒加载占位图常见）
            } else {
                val abs = if (baseUrl.isBlank()) src else UrlHelper.resolve(baseUrl, src)
                val idx = images.size
                images.add(abs)
                "\u0000IMG$idx\u0000"
            }
        }

        // 3) 块级标签 → 换行。`<br>` 单独给一个换行，其余块前后各一个。
        s = Regex("</?(${BLOCK_TAGS.joinToString("|")})\\b[^>]*>", RegexOption.IGNORE_CASE)
            .replace(s, "\n")

        // 4) 剩下的所有标签剥掉
        s = Regex("<[^>]+>").replace(s, "")

        // 5) 实体反转义（覆盖命名实体 + 数字实体）
        s = unescapeEntities(s)

        // 6) 还原图片
        images.forEachIndexed { i, url ->
            s = s.replace("\u0000IMG$i\u0000", "<img src=\"$url\">")
        }

        return s
    }

    /** 转成纯文本，**去掉图片**（简介、标题、搜索结果这类不要图）。 */
    fun format(html: String?): String {
        val withImg = formatKeepImg(html)
        return Regex("<img\\b[^>]*>").replace(withImg, "")
    }

    /** 简介专用：不缩进、不保留图片、压成单行。 */
    fun formatIntro(html: String?): String = format(html)
        .replace(Regex("\\s*\\n+\\s*"), " ")
        .trim()

    /**
     * 实体反转义。
     *
     * 不用 `org.jsoup.parser.Parser.unescapeEntities` 是因为这里可能收到
     * 纯文本（没有经过 jsoup），而 `android.text.Html` 在单元测试里没有实现。
     * 手写一组够用且确定：
     *
     * - 命名实体走一张表（常见的那几十个）
     * - `&#123;` / `&#x1F600;` 走数字解析
     */
    fun unescapeEntities(s: String): String {
        if (!s.contains('&')) return s
        var out = s

        // 数字实体：&#12288; / &#x3000;
        out = Regex("&#(x?)([0-9a-fA-F]+);").replace(out) { m ->
            val hex = m.groupValues[1].isNotEmpty()
            val code = m.groupValues[2].toLongOrNull(if (hex) 16 else 10)
            when {
                code == null -> m.value
                code in 0..0x10FFFF -> String(Character.toChars(code.toInt()))
                else -> m.value
            }
        }

        // 命名实体
        out = Regex("&([a-zA-Z][a-zA-Z0-9]{1,10});").replace(out) { m ->
            NAMED[m.groupValues[1].lowercase()] ?: m.value
        }

        // 少数不带分号的写法（`&nbsp` 在脏 HTML 里很常见）
        out = out.replace("&nbsp", " ").replace("&amp", "&")
        return out
    }

    /** 取 `<img>` 的 src。优先 `data-src`（懒加载图集真实地址常在它上面）。 */
    private fun extractImgSrc(tag: String): String {
        val attrs = listOf("data-src", "data-original", "data-lazy-src", "src")
        for (name in attrs) {
            val m = Regex("\\s$name\\s*=\\s*['\"]([^'\"]+)['\"]", RegexOption.IGNORE_CASE)
                .find(tag)
            val v = m?.groupValues?.get(1)?.trim()
            if (!v.isNullOrEmpty() && !v.startsWith("data:")) return v
        }
        return ""
    }

    /** 常见命名实体表。 */
    private val NAMED: Map<String, String> = mapOf(
        "nbsp" to " ", "ensp" to " ", "emsp" to "　", "thinsp" to " ",
        "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "ldquo" to "“", "rdquo" to "”", "lsquo" to "‘", "rsquo" to "’",
        "mdash" to "—", "ndash" to "–", "hellip" to "…", "middot" to "·",
        "bull" to "•", "copy" to "©", "reg" to "®", "trade" to "™",
        "deg" to "°", "plusmn" to "±", "times" to "×", "divide" to "÷",
        "laquo" to "«", "raquo" to "»", "zwj" to "", "zwnj" to "",
        "shy" to "", "yen" to "¥", "euro" to "€", "pound" to "£", "cent" to "¢",
        "sect" to "§", "para" to "¶", "dagger" to "†", "permil" to "‰"
    )
}
