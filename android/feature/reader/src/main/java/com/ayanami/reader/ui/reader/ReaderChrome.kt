package com.ayanami.reader.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayanami.reader.data.Settings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb

/**
 * 阅读页的配色。
 *
 * 不能直接复用 App 主题色 —— 阅读页需要「近乎纯色的纸」，
 * 而主界面用的是卡片式浅底。护眼模式尤其不能沿用主界面，否则眼睛会累。
 */
data class ReaderPaper(
    val bg: Color,
    val fg: Color,
    val accent: Color
)

fun readerPaper(
    theme: Settings.ReaderTheme,
    /**
     * 自定义前景/背景色。
     *
     * `null` = 跟随主题。用户手选过颜色就整屏用他的配色 ——
     * 「只换背景不换字色」会做出白底白字这种事。
     */
    customFg: Color? = null,
    customBg: Color? = null
): ReaderPaper {
    val base = basePaper(theme)
    if (customFg == null && customBg == null) return base
    return ReaderPaper(
        bg = customBg ?: base.bg,
        fg = customFg ?: base.fg,
        accent = base.accent
    )
}

private fun basePaper(theme: Settings.ReaderTheme): ReaderPaper = when (theme) {
    // 日间：接近纯白，正文用近黑（不是纯 #000，那样对比过强会刺眼）
    Settings.ReaderTheme.DAY -> ReaderPaper(
        bg = Color(0xFFFDFCFA),
        fg = Color(0xFF1C1C1E),
        accent = Color(0xFF3B6FE0)
    )
    // 护眼：米黄纸 + 深棕字，模拟纸质书
    Settings.ReaderTheme.EYE_CARE -> ReaderPaper(
        bg = Color(0xFFF3E9D2),
        fg = Color(0xFF3D3527),
        accent = Color(0xFF8A6A3A)
    )
    // 羊皮纸：比护眼更暖一点，偏旧书的黄褐
    Settings.ReaderTheme.PARCHMENT -> ReaderPaper(
        bg = Color(0xFFE8DCC0),
        fg = Color(0xFF4A3B28),
        accent = Color(0xFF8B6430)
    )
    // 夜间：深灰而非纯黑（纯黑配白字在 OLED 上会有拖影）
    Settings.ReaderTheme.NIGHT -> ReaderPaper(
        bg = Color(0xFF16181C),
        fg = Color(0xFFC9CBD0),
        accent = Color(0xFF6D9CFF)
    )
    // 纯黑：只在 OLED 上省电，对比度也最高 —— "关灯看" 场景用
    Settings.ReaderTheme.PURE_BLACK -> ReaderPaper(
        bg = Color(0xFF000000),
        fg = Color(0xFFB8B8B8),
        accent = Color(0xFF7FA6FF)
    )
}

/**
 * 阅读页底部快捷设置面板。
 *
 * ### 为什么必须在阅读页里
 *
 * v0.6.0 调字号要退出阅读器 → 进设置 Tab → 改 → 再找回来。
 * 中途还会丢失当前读到哪，这是最劝退的交互之一。
 *
 * 这里把四个最常改的东西直接摊开：字号、行距、纸色、翻页方式。
 * 拨一下立刻生效（`onChange` 直接写 Settings + 触发重组），不点确定。
 */
@Composable
fun ReaderQuickPanel(
    settings: Settings,
    paper: ReaderPaper,
    onChange: () -> Unit,
    modifier: Modifier = Modifier,
    /** 目录 Tab 的内容。传 null 则不显示「目录」Tab。 */
    catalog: (@Composable () -> Unit)? = null,
    /** 当前书是否已在书架（交互 Tab 里的按钮文案）。 */
    inShelf: Boolean = false,
    onToggleShelf: (() -> Unit)? = null
) {
    // ⚠️ 面板底色必须是**不透明**的。之前用 paper.fg.copy(alpha = 0.06f)，
    // 结果正文从面板底下透出来，文字叠文字完全没法读（模拟器实测截图确认）。
    // 用纸色和正文色的混合做一个比纸稍深的实色，既区分层次又不刺眼。
    val panelBg = lerp(paper.bg, paper.fg, 0.10f)
    var tab by rememberSaveable { mutableStateOf(PanelTab.TYPO) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(panelBg)
    ) {
        // 顶部一条细分割线，明确"底下是正文、这里是控件"
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(paper.fg.copy(alpha = 0.12f))
        )

        // ---- 分页 Tab ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val tabs = buildList {
                add(PanelTab.TYPO)
                add(PanelTab.APPEARANCE)
                add(PanelTab.INTERACTION)
                if (catalog != null) add(PanelTab.CATALOG)
            }
            tabs.forEach { t ->
                val on = tab == t
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (on) paper.accent else Color.Transparent)
                        .clickable { tab = t }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        t.label,
                        fontSize = 12.sp,
                        color = if (on) Color.White else paper.fg.copy(alpha = 0.65f),
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (tab == PanelTab.CATALOG) Modifier else Modifier.heightIn(max = 300.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 18.dp)
        ) {
            when (tab) {
                PanelTab.TYPO -> TypographyTab(settings, paper, onChange)
                PanelTab.APPEARANCE -> AppearanceTab(settings, paper, onChange)
                PanelTab.INTERACTION -> InteractionTab(
                    settings, paper, onChange, inShelf, onToggleShelf
                )
                PanelTab.CATALOG -> catalog?.invoke()
            }
        }
    }
}

private enum class PanelTab(val label: String) {
    TYPO("排版"),
    APPEARANCE("外观"),
    INTERACTION("交互"),
    CATALOG("目录")
}

// ---------------- 排版 ----------------

@Composable
private fun TypographyTab(settings: Settings, paper: ReaderPaper, onChange: () -> Unit) {
    // 字号
    PanelRow(label = "字号", fg = paper.fg) {
        Stepper(
            value = "${settings.fontSize}",
            enabledMinus = settings.fontSize > Settings.MIN_FONT,
            enabledPlus = settings.fontSize < Settings.MAX_FONT,
            onMinus = { settings.fontSize = settings.fontSize - 1; onChange() },
            onPlus = { settings.fontSize = settings.fontSize + 1; onChange() },
            paper = paper
        )
    }
    // 行距
    PanelRow(label = "行距", fg = paper.fg) {
        Stepper(
            value = "${settings.lineHeightPercent}%",
            enabledMinus = settings.lineHeightPercent > 120,
            enabledPlus = settings.lineHeightPercent < 240,
            onMinus = { settings.lineHeightPercent -= 10; onChange() },
            onPlus = { settings.lineHeightPercent += 10; onChange() },
            paper = paper
        )
    }
    // 段距
    PanelRow(label = "段距", fg = paper.fg) {
        Stepper(
            value = "${settings.paragraphSpacing}",
            enabledMinus = settings.paragraphSpacing > 0,
            enabledPlus = settings.paragraphSpacing < 40,
            onMinus = { settings.paragraphSpacing -= 2; onChange() },
            onPlus = { settings.paragraphSpacing += 2; onChange() },
            paper = paper
        )
    }
    // 字距
    PanelRow(label = "字距", fg = paper.fg) {
        Stepper(
            value = "${settings.letterSpacingPercent / 100f}",
            enabledMinus = settings.letterSpacingPercent > -10,
            enabledPlus = settings.letterSpacingPercent < 40,
            onMinus = { settings.letterSpacingPercent -= 2; onChange() },
            onPlus = { settings.letterSpacingPercent += 2; onChange() },
            paper = paper
        )
    }
    // 页边距
    PanelRow(label = "页边距", fg = paper.fg) {
        Stepper(
            value = "${settings.pagePadding}",
            enabledMinus = settings.pagePadding > 6,
            enabledPlus = settings.pagePadding < 48,
            onMinus = { settings.pagePadding -= 2; onChange() },
            onPlus = { settings.pagePadding += 2; onChange() },
            paper = paper
        )
    }
    // 首行缩进
    PanelRow(label = "首行缩进", fg = paper.fg) {
        TogglePill(
            text = if (settings.indentFirstLine) "开" else "关",
            on = settings.indentFirstLine,
            paper = paper
        ) {
            settings.indentFirstLine = !settings.indentFirstLine
            onChange()
        }
    }
    // 字重
    PanelRow(label = "字重", fg = paper.fg) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf(400 to "常规", 500 to "中等", 700 to "加粗").forEach { (w, label) ->
                ChoicePill(
                    text = label,
                    on = settings.fontWeight == w,
                    paper = paper
                ) { settings.fontWeight = w; onChange() }
            }
        }
    }
    // 字体
    PanelRow(label = "字体", fg = paper.fg) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Settings.FontFamilyChoice.entries.forEach { f ->
                ChoicePill(
                    text = f.label,
                    on = settings.fontFamily == f,
                    paper = paper
                ) { settings.fontFamily = f; onChange() }
            }
        }
    }
}

// ---------------- 外观 ----------------

@Composable
private fun AppearanceTab(settings: Settings, paper: ReaderPaper, onChange: () -> Unit) {
    // 纸色
    PanelRow(label = "纸色", fg = paper.fg) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Settings.ReaderTheme.entries.forEach { th ->
                val on = settings.readerTheme == th
                val swatch = readerPaper(th)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (on) paper.accent else paper.fg.copy(alpha = 0.08f))
                        .clickable {
                            settings.readerTheme = th
                            // 手选主题等于放弃自定义色，否则用户会觉得"点了没反应"
                            settings.customTextColor = null
                            settings.customBackgroundColor = null
                            onChange()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .height(10.dp)
                                .clip(RoundedCornerShape(50))
                                .background(swatch.bg)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            th.label,
                            fontSize = 11.sp,
                            color = if (on) Color.White else paper.fg,
                            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
    // 自定义配色
    PanelRow(label = "自定义", fg = paper.fg) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            CUSTOM_COLORS.forEach { (label, fg, bg) ->
                val on = settings.customTextColor == fg.toArgb() &&
                    settings.customBackgroundColor == bg.toArgb()
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(bg)
                        .clickable {
                            settings.customTextColor = fg.toArgb()
                            settings.customBackgroundColor = bg.toArgb()
                            onChange()
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Text(
                        label,
                        fontSize = 11.sp,
                        color = fg,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
            Text(
                "恢复",
                fontSize = 11.sp,
                color = paper.fg.copy(alpha = 0.6f),
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .clickable {
                        settings.customTextColor = null
                        settings.customBackgroundColor = null
                        onChange()
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
    // 亮度
    PanelRow(label = "亮度", fg = paper.fg) {
        Stepper(
            value = if (settings.screenBrightness < 0) "跟随系统" else "${settings.screenBrightness}%",
            enabledMinus = settings.screenBrightness > -1,
            enabledPlus = settings.screenBrightness < 100,
            onMinus = {
                settings.screenBrightness =
                    if (settings.screenBrightness < 0) -1 else (settings.screenBrightness - 10).coerceAtLeast(0)
                onChange()
            },
            onPlus = {
                settings.screenBrightness =
                    (settings.screenBrightness.coerceAtLeast(0) + 10).coerceAtMost(100)
                onChange()
            },
            paper = paper
        )
    }
}

/** 几个常被用到的极端组合。刻意不做取色器：手机上调色阶太费劲。 */
private val CUSTOM_COLORS = listOf(
    Triple("黑底黄字", Color(0xFFFFD54F), Color(0xFF000000)),
    Triple("墨绿底", Color(0xFF1B5E20), Color(0xFFE8F5E9)),
    Triple("灰底", Color(0xFF424242), Color(0xFFEEEEEE))
)

// ---------------- 交互 ----------------

@Composable
private fun InteractionTab(
    settings: Settings,
    paper: ReaderPaper,
    onChange: () -> Unit,
    inShelf: Boolean,
    onToggleShelf: (() -> Unit)?
) {
    // 翻页模式
    PanelRow(label = "翻页", fg = paper.fg) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Settings.PageMode.entries.forEach { m ->
                ChoicePill(text = m.label, on = settings.pageMode == m, paper = paper) {
                    settings.pageMode = m
                    onChange()
                }
            }
        }
    }
    // 翻页动画（只在翻页模式有意义）
    PanelRow(label = "动画", fg = paper.fg) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Settings.PageAnimation.entries.forEach { a ->
                ChoicePill(
                    text = a.label,
                    on = settings.pageAnimation == a,
                    paper = paper,
                    enabled = settings.pageMode == Settings.PageMode.PAGE
                ) { settings.pageAnimation = a; onChange() }
            }
        }
    }
    // 音量键翻页
    PanelRow(label = "音量键翻页", fg = paper.fg) {
        TogglePill(
            text = if (settings.volumeKeyPaging) "开" else "关",
            on = settings.volumeKeyPaging,
            paper = paper
        ) {
            settings.volumeKeyPaging = !settings.volumeKeyPaging
            onChange()
        }
    }
    // 自动滚屏
    PanelRow(label = "自动滚屏", fg = paper.fg) {
        Stepper(
            value = if (settings.autoScrollSpeed == 0) "关" else "${settings.autoScrollSpeed}",
            enabledMinus = settings.autoScrollSpeed > 0,
            enabledPlus = settings.autoScrollSpeed < 200,
            onMinus = { settings.autoScrollSpeed -= 10; onChange() },
            onPlus = { settings.autoScrollSpeed += 10; onChange() },
            paper = paper
        )
    }
    // 屏幕常亮
    PanelRow(label = "屏幕常亮", fg = paper.fg) {
        TogglePill(
            text = if (settings.keepScreenOn) "开" else "关",
            on = settings.keepScreenOn,
            paper = paper
        ) {
            settings.keepScreenOn = !settings.keepScreenOn
            onChange()
        }
    }
    // 净化规则
    PanelRow(label = "正文净化", fg = paper.fg) {
        TogglePill(
            text = if (settings.replaceRuleEnabled) "开" else "关",
            on = settings.replaceRuleEnabled,
            paper = paper
        ) {
            settings.replaceRuleEnabled = !settings.replaceRuleEnabled
            onChange()
        }
    }
    // 加入书架
    if (onToggleShelf != null) {
        PanelRow(label = "书架", fg = paper.fg) {
            TogglePill(
                text = if (inShelf) "已收藏" else "加入书架",
                on = inShelf,
                paper = paper,
                onClick = onToggleShelf
            )
        }
    }
}

@Composable
private fun PanelRow(label: String, fg: Color, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            fontSize = 13.sp,
            color = fg.copy(alpha = 0.65f),
            modifier = Modifier.width(48.dp)
        )
        content()
    }
}

@Composable
private fun Stepper(
    value: String,
    enabledMinus: Boolean,
    enabledPlus: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    paper: ReaderPaper
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", enabledMinus, paper.accent, paper.fg, onMinus)
        Text(
            value,
            fontSize = 13.sp,
            color = paper.fg,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(52.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        StepButton("+", enabledPlus, paper.accent, paper.fg, onPlus)
    }
}

@Composable
private fun StepButton(
    label: String,
    enabled: Boolean,
    accent: Color,
    fg: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(36.dp)
            .height(30.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (enabled) accent.copy(alpha = 0.14f) else fg.copy(alpha = 0.05f))
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 16.sp,
            color = if (enabled) accent else fg.copy(alpha = 0.25f),
            fontWeight = FontWeight.Medium
        )
    }
}

/** 阅读页顶部进度条（页内百分比）。 */
@Composable
fun ReaderProgressHint(text: String, paper: ReaderPaper) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = paper.fg.copy(alpha = 0.4f),
        modifier = Modifier.fillMaxWidth(),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center
    )
}

/** 单选胶囊。`enabled = false` 时变灰且不可点。 */
@Composable
private fun ChoicePill(
    text: String,
    on: Boolean,
    paper: ReaderPaper,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val fg = if (enabled) paper.fg else paper.fg.copy(alpha = 0.3f)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (on) paper.accent else fg.copy(alpha = 0.08f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            fontSize = 11.sp,
            color = if (on) Color.White else fg,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
        )
    }
}

/** 开关胶囊。 */
@Composable
private fun TogglePill(
    text: String,
    on: Boolean,
    paper: ReaderPaper,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (on) paper.accent else paper.fg.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = if (on) Color.White else paper.fg,
            fontWeight = if (on) FontWeight.Medium else FontWeight.Normal
        )
    }
}
