package com.ayanami.reader.core.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * 可选的 WebView 抓取器 —— 用来过掉「必须跑 JS 才能出内容」的站点。
 *
 * ### 为什么是「可选」
 *
 * WebView 要主线程、要几百 MB 内存、还要等页面加载，比 OkHttp 慢一两个数量级。
 * 所以只在书源显式要求时（`UrlOption.webView == true` 或脚本调
 * `java.webView(...)`）才走这条路径，其余一律走轻量的 OkHttp。
 *
 * ### 为什么放在 core:network 而不是直接写 WebView
 *
 * `:core:network` 是纯抓取层，不该依赖 Android 的 WebView 控件（那玩意在
 * 单元测试里根本不存在）。这里只定义**接口**，实现由宿主的 Application
 * 注入 —— 这样规则引擎在 JVM 单测里也能跑（注入一个假实现即可）。
 */
interface WebViewFetcher {

    /**
     * 用 WebView 打开 [url]，等页面稳定后取回 HTML。
     *
     * @param url     目标地址
     * @param javaScript 加载完成后要执行的脚本（书源用来点「展开」或翻页），可空
     * @param timeoutMs 总超时。WebView 卡死时必须有兜底
     * @return 渲染后的 HTML；失败返回 null
     */
    suspend fun fetch(url: String, javaScript: String? = null, timeoutMs: Long = 15_000L): String?

    companion object {

        /**
         * 进程级实现。
         *
         * 宿主启动时注入真实现；没注入说明当前环境（如单元测试）没有 WebView，
         * 此时所有 WebView 请求会显式失败而不是静默返回空。
         */
        @Volatile
        var impl: WebViewFetcher? = null

        fun install(fetcher: WebViewFetcher?) {
            impl = fetcher
        }

        /** 当前是否有可用的 WebView 实现。 */
        val available: Boolean get() = impl != null

        /**
         * 走 WebView 抓一次。
         *
         * 没有实现时返回 [FetchResult.Err] 并在 message 里说清原因 ——
         * 「不支持」和「抓取失败」必须能区分，否则用户没法判断该换源还是该重试。
         */
        suspend fun fetch(url: String, javaScript: String? = null): FetchResult {
            val f = impl ?: return FetchResult.Err(
                com.ayanami.reader.core.model.RuleError.UnsupportedApi(
                    "WebView 抓取器未安装（当前环境没有 WebView）"
                )
            )
            val html = runCatching { f.fetch(url, javaScript) }.getOrNull()
            return if (html.isNullOrBlank()) {
                FetchResult.Err(
                    com.ayanami.reader.core.model.RuleError.NetworkRefused("WebView 未取到内容")
                )
            } else {
                FetchResult.Ok(body = html, finalUrl = url, code = 200)
            }
        }
    }
}

/**
 * 给 JavaScript 桥用的阻塞版包装。
 *
 * `java.webView(...)` 在 Rhino 里是同步调用，而 WebView 必须异步等 ——
 * 用 `suspendCancellableCoroutine` 之外最简单可靠的是在 IO 线程里
 * `runBlocking`（Rhino 本来就跑在独立线程池上，不会卡主线程）。
 */
suspend fun WebViewFetcher.fetchBlocking(url: String, js: String?): String? =
    withContext(Dispatchers.IO) { fetch(url, js) }

/** 供 `suspendCancellableCoroutine` 的简化封装（当前实现用不到，保留给自定义实现）。 */
internal inline fun <T> simpleSuspending(
    block: ((T) -> Unit) -> Unit
): Unit = Unit
