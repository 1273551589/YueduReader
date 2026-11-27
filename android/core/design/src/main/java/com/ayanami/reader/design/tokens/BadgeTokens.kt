package com.ayanami.reader.design.tokens

import androidx.compose.ui.graphics.Color

/**
 * 徽章色令牌 —— **逐值**来自模版 `src/components/NovelCard.vue:17-22`：
 *
 * ```vue
 * <van-tag v-if="tagText" :color="tagText === 'R-18' ? '#fb7299' : '#ff3f3f'">{{ tagText }}</van-tag>
 * <van-tag v-if="isAiIllust" color="#536cb8">&nbsp;AI&nbsp;</van-tag>
 * <van-tag color="#cdeefe" text-color="#0b6aaf">{{ convertToK(artwork.text_length) }}</van-tag>
 * <van-tag color="#ffe1e1" text-color="#ad0000">…{{ artwork.like }}</van-tag>
 * ```
 *
 * 这些是**语义色**（分级/内容属性），不随强调色或明暗主题变化 —— 与模版一致。
 */
object BadgeTokens {

    /** R-18 分级：模版 `#fb7299` + 白字 */
    val RatingR18Background = Color(0xFFFB7299)

    /** 其他分级（R-18G / 敏感等）：模版 `#ff3f3f` + 白字 */
    val RatingOtherBackground = Color(0xFFFF3F3F)

    /** AI 生成标识：模版 `#536cb8` + 白字 */
    val AiBackground = Color(0xFF536CB8)

    /** 字数：模版 bg `#cdeefe` / fg `#0b6aaf` */
    val WordCountBackground = Color(0xFFCDEEFE)

    /** 字数前景 */
    val WordCountForeground = Color(0xFF0B6AAF)

    /** 点赞：模版 bg `#ffe1e1` / fg `#ad0000` */
    val LikeBackground = Color(0xFFFFE1E1)

    /** 点赞前景 */
    val LikeForeground = Color(0xFFAD0000)

    /** 所有「白字」徽章共用的前景 */
    val OnRating = Color(0xFFFFFFFF)
}
