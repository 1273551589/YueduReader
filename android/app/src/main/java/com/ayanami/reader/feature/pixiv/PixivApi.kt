package com.ayanami.reader.feature.pixiv

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 统一的 UA。模板的 AGENTS.md 记录过「HeadlessChrome 会被拒」。 */
internal const val PIXIV_UA = "Mozilla/5.0 (Linux; Android 14; Pixel 7) " +
    "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

/**
 * Pixiv API 客户端（R-PX-1 的公共免登录通道）。
 *
 * ## 请求路径
 * 模板 `consts/index.js`：
 * ```
 * PIXIV_NOW_URL = `${PIXIV_NEXT_URL}/api/pixiv-now/http`
 * ```
 * 但调用处是 `get(`${PIXIV_NOW_URL}/ranking`.replace('/http', ''))` ——
 * **`.replace('/http','')` 把 `/http` 去掉了**，所以真实路径是
 * `{base}/api/pixiv-now/ranking`。
 *
 * ⚠️ 我一开始照字面拼成 `/api/pixiv-now/http/ranking`，多了一段 `http`，
 * 测了两小时 403 都以为是节点问题。**这次是读模板源码才发现的。**
 *
 * ## 为什么节点可配置
 * 规格 R-PX-2：「if the node refuses, say so honestly and offer switchable
 * nodes or the login fallback」。公共节点会挂、会限流、会被 Cloudflare 挑战 ——
 * 单个硬编码地址等于把可用性押在别人身上。
 *
 * ## 实测（2026-11-29，模拟器 emulator-5554）
 * 默认节点 `api.cocomi.eu.org` 返回 **403 + Cloudflare「Attention Required」**。
 * 该结果在真机上复现（不经 Mac 代理），所以**不是网络环境问题**，
 * 是节点需要浏览器环境过 JS 挑战。候选节点逐个探测的逻辑见 [findWorkingNode]。
 */
internal class PixivApi(
    private val baseUrl: String = DEFAULT_BASE,
    private val imageProxyBase: String = DEFAULT_IMG_PROXY,
    private val client: OkHttpClient = sharedClient,
    /**
     * WebView 中转（方案 A）。
     *
     * ## 为什么需要
     * 公共节点有 Cloudflare JS challenge，OkHttp 不执行 JS 永远 403。
     * 传入这个之后，请求会**先尝试 OkHttp，403 就走 WebView 过一次挑战**。
     *
     * null = 纯 OkHttp 模式（单测用，也用于确认「不用 WebView 到底行不行」）。
     */
    private val webFetcher: PixivWebFetcher? = null,
) {

    /** 探测结果。 */
    internal data class ProbeResult(val ok: Boolean, val message: String)

    companion object {
        const val TAG = "PixivApi"

        /** 默认公共节点（模板 `DEF_HIBIAPI_MAIN`）。 */
        const val DEFAULT_BASE = "https://api.cocomi.eu.org"

        /** 默认图片代理（模板 `PXIMG_PROXY_BASE`）。 */
        const val DEFAULT_IMG_PROXY = "https://i.pixiv.re"

        /** 榜单每页条数（R-PX-4 要求 30）。 */
        const val PAGE_SIZE = 30

        /** 共享的 OkHttp 客户端（复用连接池）。 */
        internal val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .followRedirects(true)
                .build()
        }

        /**
         * 图片 URL 重写（R-PX-12）。
         *
         * **在读取时算，不在存储时算** —— 用户改了图片代理后，
         * 已经缓存的 URL 要立刻跟着变。所以模型里存 pximg 原始 URL，
         * 显示时才过这个函数。
         */
        fun proxyImage(url: String, proxyBase: String = DEFAULT_IMG_PROXY): String {
            if (url.isBlank()) return url
            return url
                .replace("https://i.pximg.net", proxyBase)
                .replace("http://i.pximg.net", proxyBase)
        }

        /**
         * 候选节点清单。
         *
         * 只有确认过格式相同的镜像才写进来 —— 宁可少几条，
         * 不要写一堆没验证的域名让用户点。
         */
        fun candidateNodes(): List<String> = listOf(
            "https://api.pxve.cc",
            DEFAULT_BASE,
            "https://hibiapi.cocomi.eu.org",
        )
    }

    // ---------- 探测 ----------

    /**
     * 探测当前节点。
     *
     * @return 人话结论 + 是否可用
     */
    suspend fun probe(): ProbeResult {
        val url = "$baseUrl/api/pixiv-now/ranking?format=json&p=1&mode=day&content=all"
        val direct = probeDirect(url)
        if (direct.ok) return direct
        // OkHttp 失败 → 试 WebView 中转（方案 A）
        if (webFetcher == null) return direct
        Log.i(TAG, "[PROBE] OkHttp 失败，改走 WebView 中转…")
        val text = webFetcher.fetch(url)
        if (text == null) {
            return ProbeResult(false, "${direct.message}；WebView 中转也失败（超时或无 JSON）")
        }
        val n = runCatching { JSONObject(text).optJSONArray("contents")?.length() ?: 0 }
            .getOrDefault(0)
        return if (n > 0) {
            ProbeResult(true, "WebView 中转成功，拿到 $n 条")
        } else {
            ProbeResult(false, "WebView 拿到了内容但不是有效榜单（${text.length} 字）")
        }
    }

    /**
     * 诊断用：用 WebView 打开任意 URL 并原样返回正文。
     *
     * ## 为什么需要
     * `probe()` 只在「拿到 JSON」时返回成功。但如果 WebView 拿到的是
     * 一个报错页面，我需要看到**它到底写了什么**才能判断
     * 「节点挂了」还是「路径不对」。这个方法不做任何判断，原样返回。
     */
    suspend fun debugFetchRaw(url: String): String? = webFetcher?.fetch(url)

    /** 纯 OkHttp 探测（原来的 probe 逻辑）。 */
    private suspend fun probeDirect(url: String): ProbeResult = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", PIXIV_UA)
                .header("Referer", "https://www.pixiv.net/")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                when {
                    resp.code == 200 && body.trimStart().startsWith("{") -> {
                        val n = runCatching {
                            JSONObject(body).optJSONArray("contents")?.length() ?: 0
                        }.getOrDefault(0)
                        if (n > 0) ProbeResult(true, "节点可用，首页拿到 $n 条")
                        else ProbeResult(false, "HTTP 200 但 contents 为空（节点可能限流）")
                    }
                    resp.code == 403 && body.contains("Attention Required", true) ->
                        ProbeResult(false, "Cloudflare JS 挑战拦截（HTTP 403）—— 节点需要浏览器环境")
                    resp.code == 403 ->
                        ProbeResult(false, "HTTP 403（节点拒绝：限流或封 IP）")
                    resp.code in 500..599 ->
                        ProbeResult(false, "HTTP ${resp.code}（节点服务端错误）")
                    body.trimStart().startsWith("{") ->
                        ProbeResult(false, "HTTP ${resp.code}，响应：${body.take(120)}")
                    else ->
                        ProbeResult(false, "HTTP ${resp.code}，非 JSON（前 80 字）：${body.take(80)}")
                }
            }
        }.getOrElse { e ->
            ProbeResult(false, "请求失败：${e.javaClass.simpleName}: ${e.message?.take(100)}")
        }.also { Log.i(TAG, "[PROBE] ${it.message}") }
    }

    /** 逐个探测候选节点，返回第一个可用的。 */
    suspend fun findWorkingNode(): String? {
        for (node in candidateNodes()) {
            val r = PixivApi(node, imageProxyBase, client).probe()
            Log.i(TAG, "[PROBE] $node → ${if (r.ok) "可用" else "不可用"}：${r.message}")
            if (r.ok) return node
        }
        return null
    }

    // ---------- 榜单 ----------

    /**
     * 拉一页榜单。
     *
     * @param mode 榜单类型（见 [PixivRankMode]，枚举值照抄模板 menu 表）
     * @param page 从 1 开始
     * @param date `YYYYMMDD`（pixiv 榜单延迟约 2 天）
     * @param r18Enabled R18 关闭时**根本不发请求**（R-PX-13 的第一道闸）
     */
    suspend fun fetchRank(
        mode: PixivRankMode,
        page: Int = 1,
        date: String,
        r18Enabled: Boolean,
        content: String = "all",
    ): Result<List<PixivArtwork>> = withContext(Dispatchers.IO) {
        if (!r18Enabled && mode.requiresR18) {
            return@withContext Result.success(emptyList())
        }
        val url = "$baseUrl/api/pixiv-now/ranking" +
            "?format=json&p=$page&mode=${mode.io}&date=$date&content=$content"
        runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", PIXIV_UA)
                .header("Referer", "https://www.pixiv.net/")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body.string()
                if (resp.code != 200) error("HTTP ${resp.code}：${body.take(100)}")
                parseRankBody(body, mode)
            }
        }
    }

    // ---------- 解析（纯函数，可单测） ----------

    /** 解析榜单 JSON。 */
    internal fun parseRankBody(body: String, mode: PixivRankMode): List<PixivArtwork> {
        val arr = JSONObject(body).optJSONArray("contents") ?: return emptyList()
        val out = ArrayList<PixivArtwork>(arr.length())
        for (i in 0 until arr.length()) {
            val d = arr.optJSONObject(i) ?: continue
            parseRankItem(d, mode)?.let { out += it }
        }
        return out
    }

    /**
     * 解析单条（照模板 `parseWebRankIllust` 的字段映射）。
     *
     * @return null = 缺 illust_id，这条不合法
     */
    internal fun parseRankItem(d: JSONObject, mode: PixivRankMode): PixivArtwork? {
        val id = d.optLong("illust_id", 0)
        if (id <= 0) return null

        val rawUrl = d.optString("url")
        val full = if (rawUrl.startsWith("http")) rawUrl else "https://i.pximg.net$rawUrl"
        val normalized = full.replace("/-/", "/")

        val images = listOf(
            PixivImage(
                square = proxyImage(
                    normalized.replace("_master1200", "_square1200"),
                    imageProxyBase,
                ),
                medium = proxyImage(normalized, imageProxyBase),
                original = proxyImage(
                    Regex("/c/\\d+x\\d+/", RegexOption.IGNORE_CASE).replace(normalized, "/"),
                    imageProxyBase,
                ),
            ),
        )

        val avatarRaw = d.optString("profile_img")
        val avatar = if (avatarRaw.contains("s.pximg.net")) avatarRaw
        else proxyImage(avatarRaw, imageProxyBase)

        val tagArr = d.optJSONArray("tags")
        val tags: List<PixivTag> = if (tagArr == null) emptyList() else {
            (0 until tagArr.length()).mapNotNull { i ->
                tagArr.optString(i).takeIf { it.isNotBlank() }?.let { PixivTag(it) }
            }
        }

        // x_restrict: 0=全年龄 1=R18 2=R18G
        val xRestrict = d.optInt("x_restrict", 0)

        return PixivArtwork(
            id = id,
            title = d.optString("title"),
            author = PixivUserBrief(
                id = d.optLong("user_id", 0),
                name = d.optString("user_name"),
                avatar = avatar,
            ),
            created = d.optString("date"),
            images = images,
            tags = tags,
            width = d.optInt("width"),
            height = d.optInt("height"),
            count = d.optInt("illust_page_count", 1).coerceAtLeast(1),
            viewCount = d.optInt("view_count"),
            bookmarkCount = d.optInt("bookmark_count"),
            likeCount = d.optInt("rating_count"),
            isR18 = xRestrict >= 1,
            isR18G = xRestrict >= 2,
            isAi = d.optBoolean("illust_ai_type_json", false) || mode.isAi,
            type = d.optString("illust_type", "illust").ifBlank { "illust" },
            rank = d.optInt("rank", 0),
        )
    }
}
