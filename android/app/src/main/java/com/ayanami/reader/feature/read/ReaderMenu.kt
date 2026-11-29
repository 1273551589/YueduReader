package com.ayanami.reader.feature.read

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayanami.reader.design.components.CapsuleTabRow
import com.ayanami.reader.design.theme.AppTheme

/**
 * 阅读器菜单 —— 状态 B（顶栏+底栏）与状态 C（显示抽屉）。
 *
 * ## 视觉
 * 阶段的视觉是「圆角胶囊 + 半透明」（借鉴 pixiv 的视觉语言），
 * 但**结构与入口集合**照 Legado（Part 3 §3.4 ⑧「but keep the structure and
 * the exact set of entries」）。
 *
 * ## 颜色为什么不用 MaterialTheme
 * 阅读界面用**阅读主题**（`ReadBookConfig` 的 bgStr/textColor），
 * 与 App 的 MD3 动态色**互相独立**（R-RDR-4）。
 * 所以这里所有颜色都由调用方从当前阅读主题算好传进来，不读 `colorScheme`。
 */
internal object ReaderMenuColors {
    /**
     * 栏底色。
     *
     * ## 为什么不能 `MaterialTheme.colorScheme.surface.copy(alpha = 0.92f)`
     * App 的 MD3 深色 surface 本身就很暗，再叠 92% 透明度在深色阅读主题上
     * 几乎等于没有底 —— 实测截图里正文直接穿透到栏上，文字互相糊住。
     *
     * 正确做法：用**阅读主题自己的背景色**做底（它就是为了让文字可读而选的），
     * 加到 96% 不透明，只留一点点层次感。
     */
    fun bar(bgColor: Long): Color = Color(bgColor).copy(alpha = 0.96f)

    /** 栏上的文字/图标色 —— 用阅读主题的正文色。 */
    fun content(textColor: Long): Color = Color(textColor)
}

/**
 * 状态 B：顶栏 + 底栏。
 *
 * 布局照 Part 3 §3.4 ⑧ State B：
 * ```
 * ‹  章节名                    ⋮      ← 顶栏
 * (正文)
 * ‹prev ━━━●━━━━━━ next›              ← 进度条
 * 目录  朗读  字体  设置               ← 四个入口
 * ```
 */
@Composable
internal fun ReaderMenuOverlay(
    chapterTitle: String,
    chapterIndex: Int,
    chapterCount: Int,
    progressInChapter: Float,
    textColor: Long,
    bgColor: Long,
    onBack: () -> Unit,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSeekChapter: (Float) -> Unit,
    onOpenChapterList: () -> Unit,
    onOpenStyle: () -> Unit,
    onOpenSettings: () -> Unit,
    showStyleSheet: Boolean,
    modifier: Modifier = Modifier,
) {
    val fg = ReaderMenuColors.content(textColor)

    // 栏底用半透明 surface（92%），保证正文在下面仍隐约可见 —— 视觉参照 pixiv
    Box(modifier = modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            // ---------- 顶栏 ----------
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ReaderMenuColors.bar(bgColor),
                shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "‹",
                        fontSize = 26.sp,
                        color = fg,
                        modifier = Modifier
                            .size(48.dp)
                            .clickable(onClick = onBack)
                            .padding(start = 12.dp),
                    )
                    Text(
                        text = chapterTitle,
                        style = AppTheme.typography.cardTitle,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    )
                    Text(
                        text = "目录",
                        style = AppTheme.typography.meta,
                        color = fg,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onOpenChapterList)
                            .padding(horizontal = 12.dp, vertical = 14.dp),
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            // ---------- 底栏 ----------
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = ReaderMenuColors.bar(bgColor),
                shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    // ★ 拖动中只更新预览，**松手才真跳**。
                    // 在 onValueChange 里直接 loadContent 会每帧重排 105 章，界面卡死。
                    var preview by remember { mutableStateOf<Float?>(null) }
                    val shown = preview ?: progressInChapter

                    // 章节进度：‹prev ━━●━━ next›
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "‹ 上一章",
                            style = AppTheme.typography.meta,
                            color = fg,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onPrevChapter)
                                .padding(horizontal = 8.dp, vertical = 14.dp),
                        )
                        Slider(
                            value = shown.coerceIn(0f, 1f),
                            onValueChange = { preview = it },
                            onValueChangeFinished = {
                                preview?.let(onSeekChapter)
                                preview = null
                            },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = fg,
                                activeTrackColor = fg,
                                inactiveTrackColor = fg.copy(alpha = 0.24f),
                            ),
                        )
                        Text(
                            text = "下一章 ›",
                            style = AppTheme.typography.meta,
                            color = fg,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .clickable(onClick = onNextChapter)
                                .padding(horizontal = 8.dp, vertical = 14.dp),
                        )
                    }

                    // 章号 / 进度气泡（常驻，比「拖动才显示」更容易验证）
                    Text(
                        text = buildString {
                            append("第 ").append(chapterIndex + 1).append(" / ").append(chapterCount).append(" 章")
                            append(" · ").append((shown.coerceIn(0f, 1f) * 100).toInt()).append('%')
                        },
                        style = AppTheme.typography.meta,
                        color = fg.copy(alpha = 0.8f),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    )

                    // 四个入口：目录 / 朗读 / 字体 / 设置
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        MenuEntry("目录", fg, onOpenChapterList)
                        // TTS 是 R-RDR-8 的 P1，本版本没做 —— 灰显而不是留个空点击
                        MenuEntry("朗读", fg, enabled = false, onClick = {})
                        MenuEntry("字体", fg, onOpenStyle)
                        MenuEntry("设置", fg, onOpenSettings)
                    }
                }
            }
        }
    }
}

/**
 * 底部四入口之一。
 *
 * ## `enabled = false` 的用途（1.7 死点击审计）
 * 「朗读」在本版本**没做**（TTS 是 R-RDR-8 的 P1）。
 * 第一版给了一个空 lambda —— 属于 1.7 定义的**死点击**（有 UI 无行为）。
 * 现在改成**灰显 + 不可点**：用户看得见但知道它不可用，
 * 比点下去没反应诚实。
 */
@Composable
private fun MenuEntry(
    label: String,
    color: Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Text(
        text = if (enabled) label else "$label（暂未支持）",
        style = AppTheme.typography.meta,
        color = if (enabled) color else color.copy(alpha = 0.35f),
        modifier = Modifier
            .heightIn(min = 48.dp)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

/**
 * 状态 C：显示抽屉。
 *
 * 每一项都**真的写回** `ReadBookConfig` 并发 `EventBus.UP_CONFIG`
 * （由调用方传入的 lambda 做），这里只负责画。
 */
@Composable
internal fun ReaderStyleSheet(
    fontSize: Float,
    letterSpacing: Float,
    lineSpacing: Float,
    paragraphSpacing: Float,
    pageAnim: Int,
    themeIndex: Int,
    textColor: Long,
    bgColor: Long,
    onFontSize: (Float) -> Unit,
    onLetterSpacing: (Float) -> Unit,
    onLineSpacing: (Float) -> Unit,
    onParagraphSpacing: (Float) -> Unit,
    onPageAnim: (Int) -> Unit,
    onTheme: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fg = ReaderMenuColors.content(textColor)
    val m = ReaderStyleModels

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ReaderMenuColors.bar(bgColor),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            MetricRow(m.fontSize, fontSize, fg, onFontSize)
            MetricRow(m.letterSpacing, letterSpacing, fg, onLetterSpacing)
            MetricRow(m.lineSpacing, lineSpacing, fg, onLineSpacing)
            MetricRow(m.paragraphSpacing, paragraphSpacing, fg, onParagraphSpacing)

            Spacer(Modifier.height(12.dp))

            // 翻页动画（五种）
            Text("翻页", style = AppTheme.typography.meta, color = fg.copy(alpha = 0.7f))
            Spacer(Modifier.height(6.dp))
            CapsuleTabRow(
                tabs = m.pageTurns.map { it.label },
                selectedIndex = m.pageTurns.indexOfFirst { it.value == pageAnim }.coerceAtLeast(0),
                onSelect = { idx -> m.pageTurns.getOrNull(idx)?.let { onPageAnim(it.value) } },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(12.dp))

            // 阅读主题（六种，独立于 App 主题）
            Text("主题", style = AppTheme.typography.meta, color = fg.copy(alpha = 0.7f))
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                m.themes.forEachIndexed { idx, theme ->
                    val selected = idx == themeIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.clickable { onTheme(idx) },
                    ) {
                        Box(
                            modifier = Modifier
                                .size(if (selected) 46.dp else 40.dp)
                                .background(
                                    Color(theme.bgColor),
                                    RoundedCornerShape(12.dp),
                                ),
                        )
                        Text(
                            text = theme.name,
                            style = AppTheme.typography.badge,
                            color = if (selected) fg else fg.copy(alpha = 0.6f),
                            maxLines = 1,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricRow(
    metric: ReaderStyleModels.Metric,
    value: Float,
    color: Color,
    onChange: (Float) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = metric.label,
            style = AppTheme.typography.meta,
            color = color,
            modifier = Modifier.size(width = 44.dp, height = 24.dp),
        )
        Slider(
            value = value.coerceIn(metric.min, metric.max),
            onValueChange = { onChange(ReaderStyleModels.snap(it, metric)) },
            valueRange = metric.min..metric.max,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            colors = SliderDefaults.colors(
                thumbColor = color,
                activeTrackColor = color,
                inactiveTrackColor = color.copy(alpha = 0.24f),
            ),
        )
        Text(
            text = ReaderStyleModels.format(value),
            style = AppTheme.typography.meta,
            color = color,
            modifier = Modifier.size(width = 36.dp, height = 24.dp),
        )
    }
}
