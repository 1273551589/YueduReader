package com.ayanami.reader.core.model

import com.google.gson.annotations.SerializedName

/**
 * 替换/净化规则 —— 对齐 Legado 的 `ReplaceRule` 实体。
 *
 * ### 为什么需要它
 *
 * 书源自带的 `ruleContent.replaceRegex` 只解决「**这个源**的这个坑」。
 * 但「上一章 / 下一章 / 返回目录 / 加入书签 / 记住域名」这类导航文字
 * 是**几乎每个源都有**的，让用户给 34 个源分别写一遍不现实。
 *
 * 所以需要一层**全局可复用的替换规则**：
 * - 内置一份通用导航清洗（可在设置里整体关闭）
 * - 用户能导入 Legado 格式的 `replaceRule` 规则包
 * - 每条可单独启停，作用域能限定到「只作用于正文 / 只作用于标题 / 只作用于某个源」
 *
 * ### 字段与 Legado 对齐
 *
 * 导入导出都直接用这套 `@SerializedName`，因此 Legado 的规则包可以直接吃。
 * 未识别字段在导入时被忽略（不报错）—— 规则包普遍带一堆 UI 字段。
 */
data class ReplaceRule(
    /** 主键。导入时由调用方分配（Legado 用时间戳）。 */
    @SerializedName("id") var id: Long = 0L,

    /** 规则名，给人看，也用于去重。 */
    @SerializedName("name") var name: String = "",

    /** 分组。本 App 不做分组 UI，但保留字段以免导出时丢信息。 */
    @SerializedName("group") var group: String? = null,

    /** 要匹配的内容。`isRegex = true` 时是正则源码。 */
    @SerializedName("pattern") var pattern: String = "",

    /** 替换成什么。空串 = 删除。 */
    @SerializedName("replacement") var replacement: String = "",

    /** 作用范围（Legado 用来限定到某些书/源），本 App 暂不解析，原样保留。 */
    @SerializedName("scope") var scope: String? = null,

    @SerializedName("scopeTitle") var scopeTitle: Boolean = false,
    @SerializedName("scopeSource") var scopeSource: Boolean = false,
    @SerializedName("scopeContent") var scopeContent: Boolean = true,

    /** 排除范围，原样保留。 */
    @SerializedName("excludeScope") var excludeScope: String? = null,

    @SerializedName("isEnabled") var isEnabled: Boolean = true,

    /** `true` = [pattern] 是正则；`false` = 纯文本替换。 */
    @SerializedName("isRegex") var isRegex: Boolean = true,

    /** 单条规则的匹配超时。灾难性回溯靠它兜住。 */
    @SerializedName("timeoutMillisecond") var timeoutMillisecond: Long = 3000L,

    @SerializedName("sortOrder") var order: Int = Int.MIN_VALUE
) {
    /** 是否对正文生效。默认 `scopeContent = true`，与 Legado 一致。 */
    val affectsContent: Boolean get() = scopeContent

    /** 是否会修改正文（启用 + 规则非空）。 */
    val isActive: Boolean get() = isEnabled && pattern.isNotEmpty()

    /**
     * 生成一个**内置规则**。
     *
     * `id` 用固定的负数区间，和用户导入的规则（正数）分开，
     * 这样「重置内置规则」不会误删用户自己的。
     */
    companion object {

        /** 内置规则 id 的起点。用户规则一律 >= 0。 */
        const val BUILTIN_ID_BASE = -1000L

        /**
         * 内置通用导航清洗。
         *
         * 设计原则：**只删确定性极高的整行导航**，不碰正文里可能出现的词。
         *
         * 所以每条都锚定整行（`^…$`）或在行尾/行首，且要求同一行里
         * 出现「上一章」「下一章」这类**只可能来自导航条**的成对词。
         * 宁可漏删（用户还能手加规则）也不能误删正文。
         *
         * 另外「请记住本站域名」这种句子在不同站写法差别很大，
         * 所以只用几组高置信度的模式，覆盖主流的几个模板。
         */
        val BUILTIN: List<ReplaceRule> = listOf(
            ReplaceRule(
                id = BUILTIN_ID_BASE - 1,
                name = "上一章/下一章导航行",
                // 三个细节都必须对，否则「误删正文」或「删不掉」：
                //
                // 1. 行首用 `[ \t]*` 而不是 `\s*` —— `\s` 含换行，
                //    多行模式下会跨行吞掉上一行结尾，把正常段落一起删掉。
                // 2. 导航词必须**紧跟在行首**（允许一个开括号），
                //    这样「他翻到目录页，看到下一章的标题…」这种正文行不会被误杀。
                // 3. 用 `[^\n]*` 而不是 `.*$` —— 同样为了不跨行。
                pattern = """^[ \t]*[（(\[【]?[ \t]*(上一[章页节]|下一[章页节]|上[一1]页|下[一1]页)[^\n]*$""",
                replacement = "",
                isRegex = true,
                order = 10
            ),
            ReplaceRule(
                id = BUILTIN_ID_BASE - 2,
                name = "返回目录/加入书签行",
                pattern = """^[ \t]*(返回目录|回目录|章节目录|加入书签|添加书签|投推荐票|投月票|返回书架|手机阅读|电脑阅读)[ \t]*$""",
                replacement = "",
                isRegex = true,
                order = 20
            ),
            ReplaceRule(
                id = BUILTIN_ID_BASE - 3,
                name = "记住本站域名提示",
                pattern = """^[ \t]*(请)?(记住|收藏)本(站|书)网?[址域名]*[^\n]*$""",
                replacement = "",
                isRegex = true,
                order = 30
            ),
            ReplaceRule(
                id = BUILTIN_ID_BASE - 4,
                name = "最新网址提示",
                pattern = """^[ \t]*(最新|本站|全书)?(网址|域名|地址)[:：][^\n]*$""",
                replacement = "",
                isRegex = true,
                order = 40
            ),
            ReplaceRule(
                id = BUILTIN_ID_BASE - 5,
                name = "本章未完提示",
                pattern = """^[ \t]*(本章未完|未完待续|本章完|全文完)[，,。.]?[^\n]*(下一页|点击|继续)[^\n]*$""",
                replacement = "",
                isRegex = true,
                order = 50
            ),
            ReplaceRule(
                id = BUILTIN_ID_BASE - 6,
                name = "行内页码标记",
                pattern = """[（(][ \t]*第?[ \t]*\d+[ \t]*/[ \t]*\d+[ \t]*[页章]?[ \t]*[)）]""",
                replacement = "",
                isRegex = true,
                order = 60
            )
        )

        /** 内置规则的 id 集合，用于判断某条是不是内置的。 */
        val builtinIds: Set<Long> = BUILTIN.map { it.id }.toSet()

        fun isBuiltin(id: Long): Boolean = id in builtinIds
    }
}
