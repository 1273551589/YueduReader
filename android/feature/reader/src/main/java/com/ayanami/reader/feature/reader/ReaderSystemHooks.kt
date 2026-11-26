package com.ayanami.reader.feature.reader

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.KeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import android.view.View

/**
 * 从 Compose 的 `Context` 里捞 Activity。
 *
 * `LocalContext.current` 在 Compose 里可能是 `ContextThemeWrapper`，
 * 直接强转 `Activity` 会 `ClassCastException` —— 必须逐层解包。
 */
internal fun Context.findActivity(): Activity? {
    var ctx: Context? = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

/**
 * 音量键翻页的拦截器。
 *
 * ### 为什么不能靠 Compose 的按键事件
 *
 * `Modifier.onKeyEvent` 只拿得到**送到焦点控件**的按键，而音量键会被
 * 系统音频通道先消费（弹出音量条）。要「翻页且不弹音量条」，只能在
 * `Activity.dispatchKeyEvent` 这一步拦。
 *
 * ### 为什么挂在 Activity 上而不是重写 Activity
 *
 * 这里只有一个 `MainActivity`，而阅读页是它内部的一个路由。
 * 用「可插拔的 handler」比在 Activity 里写死 `if (isReaderPage)`
 * 干净得多：进阅读页装上、离开时摘掉，其他页面完全不受影响。
 */
internal class VolumeKeyHandler(
    /** @param up true = 音量+（上一页），false = 音量-（下一页） */
    private val onKey: (up: Boolean) -> Boolean
) {
    fun handle(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> onKey(true)
        KeyEvent.KEYCODE_VOLUME_DOWN -> onKey(false)
        else -> false
    }
}

/**
 * 滚动模式「一屏」的高度。
 *
 * 用视口高度的 85% —— 和点击翻屏的比例保持一致，
 * 否则点一下和按一下音量键挪的距离不一样，手感很怪。
 */
internal fun scrollPageHeight(scroll: ScrollState, view: View): Float =
    (view.height * 0.85f).coerceAtLeast(200f)

/**
 * 翻页模式的「目标页」桥。
 *
 * 翻页动画进行中 `pagerState.currentPage` 还没更新，连按音量键会算出
 * 同一个目标页而吞掉一半输入。所以维护一个独立的「想去的页」，
 * 按完立刻更新，动画慢慢追。
 */
internal class PagerBridge(initial: Int = 0) {
    val last = mutableIntStateOf(initial)

    /**
     * 本章真实总页数，由 PagedReader 在分页结果更新时同步。
     *
     * v0.8.1 用 `last` 同时当「当前页」和「末页」，`value + 1 > last` 恒成立，
     * 音量下键永远被判成越界 → 直接切下一章，页内翻页成了死代码。
     */
    val pageCount = mutableIntStateOf(1)

    /** 当前目标页（可读）。 */
    val value: Int get() = last.intValue

    /** 请求跳到某页；越界由调用方处理。 */
    fun request(page: Int) {
        if (page >= 0) last.intValue = page
    }

    fun reset(page: Int) {
        last.intValue = page
    }

    /** 音量键一次按下的去向。 */
    sealed interface Step {
        data object PrevChapter : Step
        data object NextChapter : Step
        data class Go(val page: Int) : Step
    }

    /** 从当前目标页往前/往后走一步：页内就翻页，越过首末页才切章。 */
    fun step(forward: Boolean): Step {
        val target = if (forward) value + 1 else value - 1
        return when {
            target < 0 -> Step.PrevChapter
            target >= pageCount.intValue.coerceAtLeast(1) -> Step.NextChapter
            else -> Step.Go(target)
        }
    }
}
