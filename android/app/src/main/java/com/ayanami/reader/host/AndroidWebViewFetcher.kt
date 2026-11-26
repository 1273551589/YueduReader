package com.ayanami.reader.host

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import com.ayanami.reader.core.net.WebViewFetcher
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

/**
 * 真 [WebViewFetcher] 实现 —— 用隐藏的 WebView 渲染页面后取回 HTML。
 *
 * ### 为什么必须存在
 *
 * 有一批站点（尤其是带 Cloudflare / 需要先跑 JS 组装内容的）用 OkHttp
 * 只能拿到一具空壳 `<div id="app"></div>`。书源作者会在这类源的
 * `UrlOption.webView` 上报 `true`，或在脚本里调 `java.webView(...)`。
 * 不实现它，这些源对用户就是「永远搜不到」。
 *
 * ### 代价与纪律
 *
 * WebView 要主线程、内存大、加载慢，所以：
 * - **不预建**：每次请求现建、用完 `destroy()`
 * - **总超时 15s**：页面卡住时必须有兜底，否则整条搜索链被它拖死
 * - **只取 HTML**：不截图、不注入 UI，保持最小
 */
class AndroidWebViewFetcher(private val context: Context) : WebViewFetcher {

    private val main = Handler(Looper.getMainLooper())

    @SuppressLint("SetJavaScriptEnabled")
    override suspend fun fetch(
        url: String,
        javaScript: String?,
        timeoutMs: Long
    ): String? = suspendCancellableCoroutine { cont ->

        val resumed = AtomicBoolean(false)
        var webView: WebView? = null

        fun finish(result: String?) {
            if (!resumed.compareAndSet(false, true)) return
            // WebView 必须在主线程销毁，否则泄漏整个 Activity 的 Context
            main.post {
                runCatching {
                    webView?.stopLoading()
                    webView?.destroy()
                }
                webView = null
            }
            if (cont.isActive) cont.resume(result)
        }

        main.post {
            try {
                val wv = WebView(context)
                webView = wv

                wv.settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    // 不少站点按 UA 决定给不给内容，用桌面版更容易拿到正文
                    userAgentString = com.ayanami.reader.core.net.HttpFetcher.DEFAULT_UA
                    // 不加载图片：只要 HTML，省带宽和时间
                    blockNetworkImage = true
                }

                wv.addJavascriptInterface(object {
                    /** 页面脚本可以调 `YDR.finish(html)` 主动交回内容。 */
                    @JavascriptInterface
                    fun finish(html: String) = finish(html)
                }, "YDR")

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        // 有自定义脚本就先跑脚本，再取 DOM —— 脚本常用来「点展开」
                        if (!javaScript.isNullOrBlank()) {
                            view.evaluateJavascript(javaScript) { _ ->
                                view.evaluateJavascript("document.documentElement.outerHTML") { html ->
                                    finish(unescapeJsString(html))
                                }
                            }
                        } else {
                            view.evaluateJavascript("document.documentElement.outerHTML") { html ->
                                finish(unescapeJsString(html))
                            }
                        }
                    }

                    override fun onReceivedError(
                        view: WebView,
                        request: WebResourceRequest,
                        error: WebResourceError
                    ) {
                        // 主文档失败才算失败；子资源（图片/广告）失败忽略
                        if (request.isForMainFrame) finish(null)
                    }
                }

                wv.loadUrl(url)

                // 兜底超时：页面一直不 finished 也不能让调用方永远等
                main.postDelayed({ finish(null) }, timeoutMs)
            } catch (e: Throwable) {
                finish(null)
            }
        }
    }

    /**
     * `evaluateJavascript` 返回的是 JS 字面量（带引号、`\n` 转义），
     * 这里还原成真正的 HTML 串。
     */
    private fun unescapeJsString(raw: String?): String? {
        if (raw.isNullOrBlank() || raw == "null") return null
        var s = raw
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length - 1)
        }
        return s
            .replace("\\\"", "\"")
            .replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\r", "\r")
            .replace("\\\\", "\\")
            .replace("\\u003C", "<")
            .replace("\\u003E", ">")
            .replace("\\u0026", "&")
    }
}
