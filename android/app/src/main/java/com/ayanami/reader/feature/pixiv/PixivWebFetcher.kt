package com.ayanami.reader.feature.pixiv

import android.annotation.SuppressLint
import android.content.Context
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * WebView 请求中转（M3 方案 A）。
 *
 * ## 为什么需要这个
 * 公共节点 `api.cocomi.eu.org` 挂了 **Cloudflare JS challenge**。
 * OkHttp/curl 不执行 JS，永远拿 403。WebView 是真实浏览器环境，
 * 能跑完挑战拿 cookie，再把结果交给我们。
 *
 * ## 工作流程
 * ```
 * 1. 隐藏 WebView 加载 API URL
 * 2. CF 挑战自动执行（WebView 就是浏览器）
 * 3. 页面加载完成后，用 JS 读出 document.body.innerText
 * 4. 若结果是 JSON → 解析；若是 HTML 挑战页 → 等待重试
 * 5. Cookie 交给 CookieManager 持久化，后续 OkHttp 可直接带 cookie
 * ```
 *
 * ## 两个必须遵守的约束
 * 1. **WebView 必须在主线程创建和操作** —— 否则 `Looper.prepare` 崩溃
 * 2. **必须复用一个 WebView 实例** —— 每次新建要 50-100ms 且占内存，
 *    连续翻页会卡死
 *
 * ## 与 OkHttp 的分工
 * - **首次请求**：走 WebView 过挑战，拿到 cookie 和 JSON
 * - **后续请求**：OkHttp 带 cookie 直接发（快得多）
 * - **cookie 失效**：回到 WebView 重过一次
 *
 * 这样只在前几次付 WebView 的性能代价。
 */
@SuppressLint("SetJavaScriptEnabled")
internal class PixivWebFetcher(private val context: Context) {

    companion object {
        const val TAG = "PixivWebFetcher"

        /** 页面加载完后再等多久（给 CF 挑战留执行时间）。 */
        private const val POST_LOAD_DELAY_MS = 2500L

        /** 整体超时。CF 挑战通常 2-5 秒，给到 20 秒。 */
        private const val TOTAL_TIMEOUT_MS = 20_000L

        /** 判断响应是否像 JSON。 */
        fun looksLikeJson(text: String): Boolean {
            val t = text.trimStart()
            return t.startsWith("{") || t.startsWith("[")
        }
    }

    /** 复用的 WebView。null = 还没创建或已销毁。 */
    private var webView: WebView? = null

    /** 上一次请求拿到的 cookie（供 OkHttp 复用）。 */
    @Volatile
    var lastCookie: String? = null
        private set

    /**
     * 用 WebView 抓一个 URL 的文本内容。
     *
     * @return 页面 body 的 innerText；超时或失败返回 null
     */
    suspend fun fetch(url: String): String? = withContext(Dispatchers.Main) {
        withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val wv = obtainWebView()
                var resumed = false

                fun finish(value: String?) {
                    if (resumed) return
                    resumed = true
                    wv.webViewClient = WebViewClient()
                    // 收集 cookie，供后续 OkHttp 复用
                    lastCookie = CookieManager.getInstance().getCookie(url)
                    if (cont.isActive) cont.resume(value)
                }

                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        // CF 挑战通过后页面会自己刷新，所以这里延迟再读，
                        // 并且**不立即 finish** —— 先看看拿到的是不是 JSON。
                        view?.postDelayed({
                            view.evaluateJavascript("document.body.innerText") { raw ->
                                val text = unescapeJsString(raw)
                                if (looksLikeJson(text)) {
                                    Log.i(TAG, "[WEBVIEW] 拿到 JSON ${text.length} 字")
                                    finish(text)
                                } else {
                                    // 还是挑战页/HTML 骨架 —— 再等一下
                                    view.postDelayed({
                                        view.evaluateJavascript("document.body.innerText") { raw2 ->
                                            val t2 = unescapeJsString(raw2)
                                            Log.i(
                                                TAG,
                                                "[WEBVIEW] 二次读取 ${t2.length} 字，" +
                                                    "isJson=${looksLikeJson(t2)}",
                                            )
                                            finish(t2.takeIf { looksLikeJson(it) })
                                        }
                                    }, POST_LOAD_DELAY_MS)
                                }
                            }
                        }, POST_LOAD_DELAY_MS)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        Log.w(TAG, "[WEBVIEW] 加载错误：${error?.description}")
                        finish(null)
                    }
                }

                Log.i(TAG, "[WEBVIEW] 加载 $url")
                wv.loadUrl(url)

                cont.invokeOnCancellation { finish(null) }
            }
        }
    }

    /** 创建或复用 WebView。 */
    private fun obtainWebView(): WebView {
        webView?.let { return it }
        val wv = WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                // CF 挑战需要真实 UA；用默认 UA 即可（WebView 自带完整 Chrome UA）
                userAgentString = PIXIV_UA
                cacheMode = WebSettings.LOAD_DEFAULT
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        }
        webView = wv
        Log.i(TAG, "[WEBVIEW] 创建实例")
        return wv
    }

    /** 释放 WebView（退出 Pixiv 页时调用，避免内存泄漏）。 */
    fun release() {
        webView?.let {
            it.stopLoading()
            it.destroy()
        }
        webView = null
        Log.i(TAG, "[WEBVIEW] 已释放")
    }

    /**
     * WebView 的 `evaluateJavascript` 返回的是 JSON 编码的字符串
     * （带引号和转义），需要还原。
     */
    private fun unescapeJsString(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return runCatching {
            org.json.JSONTokener(raw).nextValue() as? String ?: raw
        }.getOrElse { raw }
    }
}
