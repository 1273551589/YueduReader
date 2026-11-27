package com.ayanami.reader.design.tokens

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 字体令牌。
 *
 * 模版侧的事实：`NovelCard.vue` 的标题 `font-size: 28px` / `font-weight 600`、
 * 作者 `23px` / `400`、系列名 `20px` / `#faa200`、tag 行 `13px`，
 * 都在 750 宽设计稿上，`pxtorem rootValue 75`：28px → 28/75 rem ≈ 0.373rem，
 * 375dp 视口 rem≈50dp → ≈ **18.7dp**。模版没有 sp 概念（Web），
 * 因此本项目的 sp 值按 Part 3 §3.2 的 advice 落定，并保证与模版**层级关系**一致
 * （标题 > 卡片标题 > meta > 徽章）。
 */
object TypographyTokens {

    /** 区块标题：20sp / SemiBold（Part 3 §3.2 advice） */
    val SectionTitle = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
    )

    /** 卡片标题：15–16sp / Medium（advice 区间取 16sp）；模版对应 `28px/600` */
    val CardTitle = TextStyle(
        fontSize = 16.sp,
        lineHeight = 21.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 系列名：模版 `NovelCard.vue` 的 `.series` 是 20px 且橙色（比标题小、独立色） */
    val SeriesName = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 作者 / 次级信息：模版 `23px/400` */
    val Author = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    )

    /** meta 文本（字数、更新等）：12–13sp */
    val Meta = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Normal,
    )

    /** 徽章文本：11–12sp */
    val Badge = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 胶囊 tab 文本 */
    val Tab = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 底栏标签 */
    val NavLabel = TextStyle(
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 按钮文本（描边胶囊） */
    val Button = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 搜索栏输入/占位 */
    val SearchInput = TextStyle(
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal,
    )

    /** 空态/错误态的标题 */
    val StateTitle = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
    )

    /** 状态页正文/错误原因 */
    val StateBody = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        fontWeight = FontWeight.Normal,
    )
}
