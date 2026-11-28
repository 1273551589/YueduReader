package com.ayanami.reader.feature.read

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.legado.app.ui.book.read.page.ReadView

/**
 * 阅读器的 Compose 根：正文（引擎的 `ReadView`）+ 自己的菜单层。
 *
 * ## 层级
 * ```
 * Box
 *  ├─ AndroidView { readView }        ← 正文，永远在最底
 *  ├─ ReaderMenuOverlay               ← 状态 B（点中间出现）
 *  └─ ReaderStyleSheet                ← 状态 C（抽屉，盖在 B 之上）
 * ```
 *
 * ## 为什么正文用 `AndroidView`
 * `ReadView` 是 View 体系（`FrameLayout` 子类），几十万行排版逻辑全在里面。
 * 重写成 Compose 等于重写整个排版引擎 —— 规格 R-RDR-1 要的是
 * **「typography/pagination/animations 来自引擎，menus/panels 用 Compose 重写」**，
 * 所以正文保持 `AndroidView`，菜单用 Compose。这正是规格要求的边界。
 */
@Composable
internal fun ReaderRoot(
    activity: ReadActivity,
    readView: ReadView,
    modifier: Modifier = Modifier,
) {
    var chrome by remember { mutableStateOf(activity.chrome) }

    // 首启九宫格引导（R-RDR-2）：只在第一次进阅读器时出现
    var showGuide by remember { mutableStateOf(activity.shouldShowGuide()) }

    // chrome 状态由 Activity 驱动（showActionMenu 回调会改它），
    // 这里每帧同步一次 —— Compose 没有直接的「监听普通字段」能力。
    if (chrome != activity.chrome) chrome = activity.chrome

    val styleState = activity.styleState

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { readView },
            modifier = Modifier.fillMaxSize(),
        )

        // ---------- 状态 B：菜单 ----------
        AnimatedVisibility(
            visible = chrome.hasChrome,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center),
        ) {
            ReaderMenuOverlay(
                chapterTitle = styleState.chapterTitle,
                chapterIndex = styleState.chapterIndex,
                chapterCount = styleState.chapterCount,
                progressInChapter = styleState.progressInChapter,
                textColor = styleState.textColor,
                bgColor = styleState.bgColor,
                onBack = { activity.finish() },
                onPrevChapter = { activity.prevChapter() },
                onNextChapter = { activity.nextChapter() },
                onSeekChapter = { activity.seekToProgress(it) },
                onOpenChapterList = { activity.openChapterListPage() },
                onOpenStyle = { activity.showStyleSheet() },
                onOpenSettings = { activity.openReaderSettings() },
                showStyleSheet = chrome == ReaderChrome.STYLE,
            )
        }

        // ---------- 首启引导（最上层，盖住一切） ----------
        if (showGuide) {
            ReaderGuideOverlay(
                zones = activity.tapZones(),
                onDismiss = {
                    showGuide = false
                    activity.markGuideSeen()
                },
            )
        }

        // ---------- 目录页（全屏抽屉） ----------
        AnimatedVisibility(
            visible = chrome == ReaderChrome.CHAPTERS,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderChapterList(
                chapters = activity.chapterItems,
                textColor = styleState.textColor,
                bgColor = styleState.bgColor,
                onSelect = { activity.jumpToChapter(it) },
                onDismiss = { activity.closeChapterList() },
            )
        }

        // ---------- 状态 C：显示抽屉 ----------
        AnimatedVisibility(
            visible = chrome == ReaderChrome.STYLE,
            enter = slideInVertically { it },
            exit = slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ReaderStyleSheet(
                fontSize = styleState.fontSize,
                letterSpacing = styleState.letterSpacing,
                lineSpacing = styleState.lineSpacing,
                paragraphSpacing = styleState.paragraphSpacing,
                pageAnim = styleState.pageAnim,
                themeIndex = styleState.themeIndex,
                textColor = styleState.textColor,
                bgColor = styleState.bgColor,
                onFontSize = { activity.setFontSize(it) },
                onLetterSpacing = { activity.setLetterSpacing(it) },
                onLineSpacing = { activity.setLineSpacing(it) },
                onParagraphSpacing = { activity.setParagraphSpacing(it) },
                onPageAnim = { activity.setPageAnim(it) },
                onTheme = { activity.applyReaderTheme(it) },
            )
        }
    }
}

/**
 * 阅读器当前要展示的样式快照。
 *
 * 从 `ReadBookConfig` 读**当前真实值**（不是 UI 自己的状态）——
 * 这样「改了配置但没生效」会立刻在面板上暴露成「滑杆弹回去」，
 * 而不是 UI 显示 24、实际还是 20。
 */
internal data class ReaderStyleState(
    val chapterTitle: String = "",
    val chapterIndex: Int = 0,
    val chapterCount: Int = 0,
    val progressInChapter: Float = 0f,
    val fontSize: Float = 20f,
    val letterSpacing: Float = 0.1f,
    val lineSpacing: Float = 12f,
    val paragraphSpacing: Float = 2f,
    val pageAnim: Int = 0,
    val themeIndex: Int = 0,
    val textColor: Long = 0xff000000,
    val bgColor: Long = 0xffffffff,
)
