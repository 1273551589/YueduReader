package com.ayanami.reader.modsdk

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 宿主的「内容区控制」契约 —— 通过 CompositionLocal 暴露给模块页面。
 *
 * 为什么不用外加参数：[ModuleRoute.content] 的签名是
 * `@Composable (HostServices) -> Unit`（规格固定），再加一个参数就改了契约。
 * 而「回到顶部」是**内容区自己**要执行的滚动动作，宿主只能发信号。
 * CompositionLocal 正好表达这种「单向信号」，且模块可以完全不理会它（拿到的可能是 null）。
 *
 * 典型用法（模块页面）：
 * ```kotlin
 * val control = LocalHostContentController.current
 * val listState = rememberLazyListState()
 * LaunchedEffect(control?.scrollToTopSignal) {
 *     if ((control?.scrollToTopSignal ?: 0) > 0) listState.animateScrollToItem(0)
 * }
 * ```
 */
interface HostContentController {

    /**
     * 「再点当前 tab，回到顶部」的信号。
     *
     * 每次用户**再次点中**已选中的 tab 就自增一次；模块页面把它的变化当作
     * 「滚回顶部」的指令。初始值为 0（不代表任何请求）。
     */
    val scrollToTopSignal: Int
}

/** 宿主提供；宿主之外（例如模块自己的单元测试）为 `null`。 */
val LocalHostContentController = staticCompositionLocalOf<HostContentController?> { null }
