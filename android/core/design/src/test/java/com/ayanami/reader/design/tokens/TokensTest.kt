package com.ayanami.reader.design.tokens

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设计令牌的守护测试。
 *
 * 这些值全部来自 pixiv-viewer-app 模版，**逐值对过**：
 * - 语义色：`src/assets/style/md.styl` 的 `md-light-tokens()` / `md-dark-tokens()`
 * - 徽章：`src/components/NovelCard.vue:17-22`
 * - 形状：`src/assets/style/md.styl:31-34`
 *
 * 一旦有人「顺手调一下颜色」，这里会立刻红。
 */
class TokensTest {

    // ---------- C2：徽章色必须与 NovelCard.vue 逐值相同 ----------

    @Test
    fun badgeR18IsPixivPink() {
        // NovelCard.vue:17  :color="tagText === 'R-18' ? '#fb7299' : '#ff3f3f'"
        assertEquals(Color(0xFFFB7299), BadgeTokens.RatingR18Background)
        assertEquals(Color(0xFFFFFFFF), BadgeTokens.OnRating)
    }

    @Test
    fun badgeOtherRatingIsFf3f3f() {
        assertEquals(Color(0xFFFF3F3F), BadgeTokens.RatingOtherBackground)
    }

    @Test
    fun badgeAiIs536cb8() {
        // NovelCard.vue:18  color="#536cb8"
        assertEquals(Color(0xFF536CB8), BadgeTokens.AiBackground)
    }

    @Test
    fun badgeWordCountUsesCdeefeOn0b6aaf() {
        // NovelCard.vue:19  color="#cdeefe" text-color="#0b6aaf"
        assertEquals(Color(0xFFCDEEFE), BadgeTokens.WordCountBackground)
        assertEquals(Color(0xFF0B6AAF), BadgeTokens.WordCountForeground)
    }

    @Test
    fun badgeLikeUsesFfe1e1OnAd0000() {
        // NovelCard.vue:20-22  color="#ffe1e1" text-color="#ad0000"
        assertEquals(Color(0xFFFFE1E1), BadgeTokens.LikeBackground)
        assertEquals(Color(0xFFAD0000), BadgeTokens.LikeForeground)
    }

    // ---------- C2：形状必须与 md.styl:31-34 逐值相同 ----------

    @Test
    fun shapeTokensMatchMdStyl() {
        // --md-sys-shape-sm: 8PX / md: 12PX / xl: 28PX / full: 999PX
        assertEquals(8f, ShapeTokens.SmDp.value)
        assertEquals(12f, ShapeTokens.MdDp.value)
        assertEquals(28f, ShapeTokens.XlDp.value)
        assertEquals(999f, ShapeTokens.FullDp.value)
    }

    // ---------- C2：语义色 light 基线必须与 md-light-tokens() 逐值相同 ----------

    @Test
    fun colorLightPrimaryMatchesMdStyl() {
        // --md-sys-color-primary: #6750A4  (md.styl md-light-tokens)
        assertEquals(Color(0xFF6750A4), ColorTokens.LightPrimary)
        assertEquals(Color(0xFFFFFFFF), ColorTokens.LightOnPrimary)
        assertEquals(Color(0xFFEADDFF), ColorTokens.LightPrimaryContainer)
        assertEquals(Color(0xFF21005D), ColorTokens.LightOnPrimaryContainer)
    }

    @Test
    fun colorLightSurfaceScaleMatchesMdStyl() {
        assertEquals(Color(0xFFFEF7FF), ColorTokens.LightSurface)
        assertEquals(Color(0xFF1D1B20), ColorTokens.LightOnSurface)
        assertEquals(Color(0xFFE7E0EC), ColorTokens.LightSurfaceVariant)
        assertEquals(Color(0xFF49454F), ColorTokens.LightOnSurfaceVariant)
        assertEquals(Color(0xFF79747E), ColorTokens.LightOutline)
        assertEquals(Color(0xFFCAC4D0), ColorTokens.LightOutlineVariant)
        // 五级容器阶
        assertEquals(Color(0xFFFFFFFF), ColorTokens.LightSurfaceContainerLowest)
        assertEquals(Color(0xFFF7F2FA), ColorTokens.LightSurfaceContainerLow)
        assertEquals(Color(0xFFF3EDF7), ColorTokens.LightSurfaceContainer)
        assertEquals(Color(0xFFECE6F0), ColorTokens.LightSurfaceContainerHigh)
        assertEquals(Color(0xFFE6E0E9), ColorTokens.LightSurfaceContainerHighest)
    }

    @Test
    fun colorDarkPrimaryMatchesMdStyl() {
        // md.styl md-dark-tokens
        assertEquals(Color(0xFFD0BCFF), ColorTokens.DarkPrimary)
        assertEquals(Color(0xFF381E72), ColorTokens.DarkOnPrimary)
        assertEquals(Color(0xFF4F378B), ColorTokens.DarkPrimaryContainer)
        assertEquals(Color(0xFF141218), ColorTokens.DarkSurface)
        assertEquals(Color(0xFFE6E0E9), ColorTokens.DarkOnSurface)
    }

    // ---------- TagPill：同一个 tag 必须永远同一颜色 ----------

    @Test
    fun tagSameTextAlwaysSameColor() {
        val a = TagTokens.pillFor("战斗")
        val b = TagTokens.pillFor("战斗")
        val c = TagTokens.pillFor("战斗")
        assertEquals(a, b)
        assertEquals(b, c)
    }

    @Test
    fun tagIndexIsStableAcrossCalls() {
        val tags = listOf("战斗", "奇幻", "校园", "恋爱", "悬疑", "科幻", "日常", "治愈")
        val first = tags.map { TagTokens.indexFor(it) }
        val second = tags.map { TagTokens.indexFor(it) }
        assertEquals(first, second)
    }

    @Test
    fun tagIndexAlwaysInRange() {
        // hashCode 可能为负，取模必须落在 [0, size)
        val samples = listOf("", "a", "战斗", "🚬", "R-18", "a-very-long-tag-name-abc", "𠮷")
        for (s in samples) {
            val i = TagTokens.indexFor(s)
            assertTrue("index out of range for '$s': $i", i >= 0 && i < TagTokens.Palette.size)
        }
    }

    @Test
    fun tagDifferentTextUsuallyDiffers() {
        // 只有 6 个色槽，不能保证全部不同；但这几个常用 tag 撞色说明色板或 hash 有问题
        val idx = listOf("战斗", "奇幻", "校园", "恋爱").map { TagTokens.indexFor(it) }
        assertNotEquals(idx[0], idx[1])
        assertNotEquals(idx[1], idx[2])
    }

    // ---------- 强调色 ----------

    @Test
    fun accentDefaultIsPinkNotMd3Purple() {
        // Part 3 §3.1：截图主色是粉色（不是 MD3 默认的 #6750A4 紫）
        assertEquals(Color(0xFFFF6F9F), AccentTokens.DefaultSeed)
        assertNotEquals(Color(0xFF6750A4), AccentTokens.DefaultSeed)
    }

    @Test
    fun accentPresetsContainTemplateColors() {
        val seeds = AccentTokens.Presets.map { it.seed }
        assertTrue("缺少 Miku #39C5BB", seeds.contains(Color(0xFF39C5BB)))
        assertTrue("缺少 Teto #D93A49", seeds.contains(Color(0xFFD93A49)))
        assertTrue("缺少 Luka #FAAFBE", seeds.contains(Color(0xFFFAAFBE)))
        assertTrue("默认粉必须在预设里", seeds.contains(AccentTokens.DefaultSeed))
    }

    @Test
    fun accentPresetsHaveUniqueNames() {
        val names = AccentTokens.Presets.map { it.name }
        assertEquals("预设名不能重复", names.size, names.toSet().size)
    }
}
