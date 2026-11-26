package com.ayanami.reader.core.rule

import com.ayanami.reader.core.model.RuleError
import org.mozilla.javascript.Context
import org.mozilla.javascript.Scriptable
import org.mozilla.javascript.ScriptableObject
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/**
 * `@js` 的 JS 宿主 —— 对应 Legado 的 `JsExtensions` + `RhinoExtensions`。
 *
 * 三个刻意的设计决定（都来自实测，不是猜的）：
 *
 * 1. **只绑定 62 条样本里真实用到的 API**
 *    `java.base64`(25) `java.ajax`(14) `java.get`(14) `java.getString`(6)
 *    `java.encodeURI`(6) `java.put`(4) `java.getElements`(3) `java.log`(10)
 *    → 这 8 个覆盖了全部真实调用。`Packages.*` 仍禁用（安全策略，只损失 1/62 源）。
 *
 * 2. **超时靠 `observeInstructionCount` 真中断，不是丢弃线程**
 *    实测过：`Thread.interrupt()` 对 `while(true){}` **无效**（线程一直 RUNNABLE），
 *    单纯 `future.cancel(true)` 也只是把 Future 标记成已取消，脚本仍在跑。
 *    真正管用的是重写 `Context.observeInstructionCount()` 并抛异常
 *    —— 见 [InterruptibleContextFactory]，实测能拿到 `TERMINATED`。
 *    仍保留外层 `future.get(timeout)` 作为双保险（覆盖 JS 之外的长耗时）。
 *
 * 3. **编译结果要缓存**
 *    `CompiledScript` 复用能把 3000 章的重复编译开销降下来。
 *    方案 §4.5 提到「每章新实例 = 缓存归零」，这里的缓存按实例存。
 */
class JsRuntime(
    private val bridge: JsBridge,
    private val timeoutMs: Long = 5000L,
    /**
     * 书源的 `jsLib`：公共函数库，每次执行前先在同一 scope 里跑一遍，
     * 规则脚本才能直接调用其中定义的函数（Legado `SharedJsScope` 的语义）。
     *
     * v0.8.1 只把字段读进来、从不执行 —— 依赖它的源全部 `ReferenceError`。
     * Legado 也支持 `{"名字":"url"}` 形式的远程库，这里不下载远程脚本，直接跳过。
     */
    private val jsLib: String? = null
) {

    /** 编译缓存：同一段脚本串只编译一次。 */
    private val scriptCache = HashMap<String, org.mozilla.javascript.Script>()

    /** `java.get/@put` 共享的变量表。 */
    private val vars = HashMap<String, Any?>()

    /** 记录本次执行是否命中了不支持的 API。 */
    var lastUnsupported: String? = null

    fun bindVar(key: String, value: Any?) {
        vars[key] = value
    }

    fun getVar(key: String): Any? = vars[key]

    /**
     * 执行一段脚本。
     * @return 结果字符串；抛异常或超时时返回 null 并把原因写进 [lastError]
     */
    fun eval(script: String, content: Any? = null, baseUrl: String = ""): String? {
        lastError = null
        lastUnsupported = null

        // 让外层超时能真的打断内层 —— 存下这次执行用的 context
        val runningCtx = java.util.concurrent.atomic.AtomicReference<
            InterruptibleContextFactory.InterruptibleContext?>(null)

        val future = pool.submit<Result<String>> {
            try {
                Result.success(runInScope(script, content, baseUrl, runningCtx))
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

        return try {
            val r = future.get(timeoutMs, TimeUnit.MILLISECONDS)
            r.fold(
                onSuccess = { it },
                onFailure = { e ->
                    lastError = when {
                        e is StackOverflowError -> RuleError.JsThrown("脚本递归过深")
                        e.message?.contains("script timeout") == true ->
                            RuleError.JsTimeout
                        e.message?.contains("script cancelled") == true ->
                            RuleError.JsTimeout
                        else -> RuleError.JsThrown(e.message ?: e.javaClass.simpleName)
                    }
                    null
                }
            )
        } catch (e: TimeoutException) {
            // 外层兜底：说明脚本卡在 JS 之外（比如 java.ajax 长阻塞），
            // 或者内层预算被设得比这里更大。直接打断那个 context。
            InterruptibleContextFactory.cancel(runningCtx.get())
            future.cancel(true)
            aborted.incrementAndGet()
            lastError = RuleError.JsTimeout
            null
        }
    }

    var lastError: RuleError? = null

    /** 被放弃的线程数，用于监控泄漏。 */
    val abandoned: AtomicInteger get() = aborted
    private val aborted = AtomicInteger(0)

    private fun runInScope(
        script: String,
        content: Any?,
        baseUrl: String,
        ctxHolder: java.util.concurrent.atomic.AtomicReference<InterruptibleContextFactory.InterruptibleContext?>
    ): String {
        // 预算跟着这次执行走，不用工厂上的全局值（v0.3.0 的 bug）
        val ctx = InterruptibleContextFactory.enterWithBudget(timeoutMs)
        ctxHolder.set(ctx)
        try {
            ctx.optimizationLevel = -1          // 解释模式：Android 上不需要生成字节码
            ctx.languageVersion = Context.VERSION_ES6

            val scope = ctx.initSafeStandardObjects()
            val binder = JsBinder(ctx, scope, bridge, vars, this, content, baseUrl)
            ScriptableObject.putProperty(scope, "java", binder.buildJavaObject())

            // Legado 脚本的三个隐式全局：上一步结果 `result`、原始内容 `src`、`baseUrl`。
            // 以前只放进了 java.get 能读的 vars，脚本里直接写 `result.replace(...)`
            // 会 ReferenceError —— 大量书源的 @js 规则因此静默返回空。
            val initialResult: Any? = Context.javaToJS(vars["result"] ?: content ?: "", scope)
            ScriptableObject.putProperty(scope, "result", initialResult)
            ScriptableObject.putProperty(scope, "src", Context.javaToJS(content ?: "", scope))
            ScriptableObject.putProperty(scope, "baseUrl", (vars["baseUrl"] as? String) ?: baseUrl)

            val lib = jsLib?.trim()
            if (!lib.isNullOrEmpty() && !lib.startsWith("{")) {
                scriptCache.getOrPut(lib) { ctx.compileString(lib, "jsLib", 1, null) }
                    .exec(ctx, scope)
            }

            val compiled = scriptCache.getOrPut(script) {
                ctx.compileString(script, "rule", 1, null)
            }
            val result = compiled.exec(ctx, scope)
            // 脚本里裸写 `result = 'x'` 是挂到 scope 上的全局，不是返回值。
            // 只有被**重新赋值**过才算：没动过的 result 是我们注入的输入，不是输出。
            val scopeResult = ScriptableObject.getProperty(scope, "result")
            if (scopeResult != null && scopeResult !== Scriptable.NOT_FOUND && scopeResult !== initialResult) {
                val s = stringify(scopeResult)
                if (s.isNotEmpty()) return s
            }
            return stringify(result)
        } finally {
            InterruptibleContextFactory.exitClean()
        }
    }

    private fun stringify(v: Any?): String = when (v) {
        null -> ""
        is org.mozilla.javascript.Undefined -> ""
        is org.mozilla.javascript.NativeJavaObject -> {
            val u = v.unwrap()
            if (u == null) "" else u.toString()
        }
        is org.mozilla.javascript.NativeArray -> {
            val n = v.length.toInt()
            (0 until n).joinToString("\n") { i ->
                stringify(ScriptableObject.getProperty(v, i))
            }
        }
        is org.mozilla.javascript.Scriptable -> Context.toString(v)
        else -> v.toString()
    }

    private companion object {
        /**
         * 有界线程池：同时最多 2 个脚本，超时后线程会被放弃但不会无限增长。
         * 用 daemon 线程，进程退出不被拖住。
         */
        val pool: java.util.concurrent.ExecutorService = Executors.newFixedThreadPool(2) { r ->
            Thread(r, "js-rule").apply { isDaemon = true }
        }
    }
}

/**
 * 抓取能力注入点 —— 让 JsRuntime 不直接依赖网络层，
 * 这样纯 JVM 单测里可以喂假响应。
 */
interface JsBridge {
    /** `java.ajax(url)` */
    fun ajax(url: String, headers: Map<String, String>? = null): String?

    /** `java.connect(url)` 返回可读文本（首版与 ajax 同实现） */
    fun connect(url: String, headers: Map<String, String>? = null): String? = ajax(url, headers)

    /** `java.log(msg)` */
    fun log(msg: String)

    /** `java.toast` / `java.longToast` —— 首版落到 log */
    fun toast(msg: String) = log(msg)

    /** `java.base64Encode` / `Decode` */
    fun base64Encode(data: String, flags: Int = 0): String
    fun base64Decode(data: String, flags: Int = 0): String

    /** `java.encodeURI` */
    fun encodeUri(s: String, enc: String = "UTF-8"): String

    /** 当前阶段的内容（供 `java.getString(rule)` 用） */
    fun currentContent(): Any?

    /** `java.getElement(rule)` / `getElements(rule)` —— 返回 jsoup Element 列表 */
    fun getElements(rule: String): List<org.jsoup.nodes.Element>

    /** `java.getStringList(rule)` —— 多命中时的列表形态。 */
    fun getStringList(rule: String): List<String> = emptyList()

    /** `java.get/post(url, body)` —— 带方法/请求体的请求。默认退化成 GET。 */
    fun request(url: String, method: String, body: String?, headers: Map<String, String>?): String? =
        ajax(url, headers)

    /**
     * `java.ajaxAll([url1, url2])` —— 并发抓取。
     *
     * 默认实现串行（接口约束里不引入协程），由 Android 侧覆写成并发版。
     */
    fun ajaxAll(urls: List<String>): List<String> = urls.map { ajax(it) ?: "" }

    /** `java.setContent(html)` —— 把 HTML 挂成当前内容，供后续 `getString` 用。 */
    fun setContent(html: String, baseUrl: String) {}

    /** `cookie.getCookie(url)` / `cookie.setCookie` —— 按域名 CookieJar。 */
    fun getCookie(url: String): String = ""
    fun setCookie(url: String, cookie: String) {}

    /** `cache.put/get` —— 跨请求的键值缓存（书源常用于存 token）。 */
    fun cachePut(key: String, value: String) {}
    fun cacheGet(key: String): String? = null

    /**
     * `java.webView(html, url, js)` —— 用 WebView 渲染后取回 HTML。
     *
     * 默认实现返回 null（表示当前环境没有 WebView），由 Android 侧覆写。
     */
    fun webView(html: String?, url: String, js: String?): String? = null

    /** `source.*` / `book.*` / `chapter.*` 这些上下文对象的字段。 */
    fun contextObject(name: String): Map<String, String>? = null

    /** 让 java.put 写的变量能回到规则引擎 */
    fun putVar(key: String, value: String)
    fun getVar(key: String): String?
}

/** 把 `java.*` 组装成一个 Rhino 对象。 */
private class JsBinder(
    private val ctx: Context,
    private val scope: Scriptable,
    private val bridge: JsBridge,
    private val vars: MutableMap<String, Any?>,
    private val runtime: JsRuntime,
    private val content: Any?,
    private val baseUrl: String
) {

    fun buildJavaObject(): ScriptableObject {
        val obj = ctx.newObject(scope) as ScriptableObject

        fun fn(name: String, impl: (Array<Any?>) -> Any?) {
            val f = object : org.mozilla.javascript.BaseFunction() {
                override fun call(
                    cx: Context,
                    scope: Scriptable,
                    thisObj: Scriptable,
                    args: Array<out Any?>
                ): Any? = impl(args.toList().toTypedArray())
            }
            ScriptableObject.putProperty(obj, name, f)
        }

        // ---- 网络 ----
        fn("ajax") { args -> bridge.ajax(str(args, 0), headersArg(args, 1)) ?: "" }
        fn("connect") { args -> bridge.connect(str(args, 0), headersArg(args, 1)) ?: "" }

        // `java.get(url, headers)` / `java.post(url, body, headers)`
        // Legado 里这两个是 ajax 的语法糖，参数顺序不同罢了
        fn("get") { args -> bridge.request(str(args, 0), "GET", null, headersArg(args, 1)) ?: "" }
        fn("post") { args ->
            val url = str(args, 0)
            val body = str(args, 1)
            bridge.request(url, "POST", body, headersArg(args, 2)) ?: ""
        }

        // `java.ajaxAll([url, url])` → 结果数组。
        // 书源常用它一次性拉多个目录页，串行实现会慢十几倍。
        fn("ajaxAll") { args ->
            val urls = stringListArg(args, 0)
            if (urls.isEmpty()) {
                ctx.newArray(scope, 0)
            } else {
                val results = bridge.ajaxAll(urls)
                ctx.newArray(scope, results.map { it as Any? }.toTypedArray())
            }
        }

        // ---- 日志 ----
        fn("log") { args ->
            bridge.log(
                (args.indices).joinToString(" ") { i -> str(args, i) }
            )
            ""
        }
        fn("toast") { args -> bridge.toast(str(args, 0)); "" }
        fn("longToast") { args -> bridge.toast(str(args, 0)); "" }

        // ---- 编解码 ----
        fn("base64Encode") { args -> bridge.base64Encode(str(args, 0), int(args, 1, 0)) }
        fn("base64Decode") { args -> bridge.base64Decode(str(args, 0), int(args, 1, 0)) }
        fn("encodeURI") { args ->
            bridge.encodeUri(str(args, 0), strOr(args, 1, "UTF-8"))
        }
        fn("encodeURIComponent") { args ->
            bridge.encodeUri(str(args, 0), strOr(args, 1, "UTF-8"))
        }

        // ---- 变量 ----
        fn("put") { args ->
            val k = str(args, 0)
            val v = str(args, 1)
            vars[k] = v
            bridge.putVar(k, v)
            ""
        }
        fn("get") { args ->
            val k = str(args, 0)
            vars[k] ?: bridge.getVar(k) ?: ""
        }

        // ---- 规则取值 ----
        fn("getString") { args ->
            val rule = str(args, 0)
            val analyzer = AnalyzeRule().apply {
                val c = content ?: bridge.currentContent()
                when (c) {
                    is String -> setContent(c, baseUrl)
                    is org.jsoup.nodes.Element -> setContent(c, baseUrl)
                    is org.jsoup.nodes.Document -> setContent(c, baseUrl)
                    else -> Unit
                }
            }
            analyzer.getString(rule) ?: ""
        }
        fn("getElement") { args ->
            val list = bridge.getElements(str(args, 0))
            list.firstOrNull()
        }
        fn("getElements") { args ->
            val list = bridge.getElements(str(args, 0))
            ctx.newArray(scope, list.toTypedArray())
        }
        fn("getStringList") { args ->
            val list = bridge.getStringList(str(args, 0))
            ctx.newArray(scope, list.map { it as Any? }.toTypedArray())
        }

        // `java.setContent(html)` —— 把一段新的 HTML 变成「当前内容」，
        // 之后的 java.getString 都作用在它上面。
        // 书源常见用法：先 ajax 拿 JSON，再 setContent 转成 HTML 片段继续解析。
        fn("setContent") { args ->
            bridge.setContent(str(args, 0), baseUrl)
            ""
        }

        // ---- 明确不支持的 API ----
        // 显式报出来，不静默返回空（方案 §3.2 的要求）
        fn("startBrowser") { _ ->
            runtime.lastUnsupported = "startBrowser"
            throw RuntimeException("不支持 java.startBrowser（首版无 WebView）")
        }
        // `java.webView(html, url, js)` —— 书源里用它过掉「必须跑 JS 才出内容」的页面
        fn("webView") { args ->
            val html = str(args, 0).ifBlank { null }
            val url = str(args, 1)
            val js = str(args, 2).ifBlank { null }
            if (!com.ayanami.reader.core.net.WebViewFetcher.available) {
                // 环境没有 WebView：显式上报，不静默返回空 ——
                // 用户要能分清「这个源需要 WebView」和「这个源挂了」
                runtime.lastUnsupported = "webView"
                return@fn ""
            }
            bridge.webView(html, url, js) ?: ""
        }
        fn("startBrowserAwait") { _ ->
            runtime.lastUnsupported = "startBrowserAwait"
            throw RuntimeException("不支持 java.startBrowserAwait")
        }

        // ---- Cookie / 缓存 ----
        val cookieObj = ctx.newObject(scope) as ScriptableObject
        fun cookieFn(name: String, impl: (Array<Any?>) -> Any?) {
            val f = object : org.mozilla.javascript.BaseFunction() {
                override fun call(
                    cx: Context,
                    scope: Scriptable,
                    thisObj: Scriptable,
                    args: Array<out Any?>
                ): Any? = impl(args.toList().toTypedArray())
            }
            ScriptableObject.putProperty(cookieObj, name, f)
        }
        cookieFn("getCookie") { args -> bridge.getCookie(str(args, 0)) }
        cookieFn("setCookie") { args ->
            bridge.setCookie(str(args, 0), str(args, 1)); ""
        }
        ScriptableObject.putProperty(obj, "cookie", cookieObj)

        // `cache.put(key, value)` / `cache.get(key)`
        // 书源用它跨请求存 token / 临时变量。
        val cacheObj = ctx.newObject(scope) as ScriptableObject
        val cachePut = object : org.mozilla.javascript.BaseFunction() {
            override fun call(
                cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>
            ): Any? {
                bridge.cachePut(str(args, 0), str(args, 1)); return ""
            }
        }
        val cacheGet = object : org.mozilla.javascript.BaseFunction() {
            override fun call(
                cx: Context, scope: Scriptable, thisObj: Scriptable, args: Array<out Any?>
            ): Any? = bridge.cacheGet(str(args, 0)) ?: ""
        }
        ScriptableObject.putProperty(cacheObj, "put", cachePut)
        ScriptableObject.putProperty(cacheObj, "get", cacheGet)
        ScriptableObject.putProperty(obj, "cache", cacheObj)

        // ---- 上下文对象：source / book / chapter ----
        // 书源里大量出现 `source.getKey()`、`book.name`、`chapter.title`。
        // 没有它们，一大批源在目录/正文阶段直接抛 "source is not defined"。
        listOf("source", "book", "chapter").forEach { ctxName ->
            bridge.contextObject(ctxName)?.let { fields ->
                val o = ctx.newObject(scope) as ScriptableObject
                fields.forEach { (k, v) ->
                    ScriptableObject.putProperty(o, k, v)
                }
                // Legado 的常见写法 `source.getKey()` / `source.getTag()`
                val getKey = object : org.mozilla.javascript.BaseFunction() {
                    override fun call(
                        cx: Context, s: Scriptable, t: Scriptable, a: Array<out Any?>
                    ): Any? = fields["key"] ?: fields["bookSourceUrl"] ?: ""
                }
                val getTag = object : org.mozilla.javascript.BaseFunction() {
                    override fun call(
                        cx: Context, s: Scriptable, t: Scriptable, a: Array<out Any?>
                    ): Any? = fields["tag"] ?: fields["bookSourceName"] ?: ""
                }
                ScriptableObject.putProperty(o, "getKey", getKey)
                ScriptableObject.putProperty(o, "getTag", getTag)
                ScriptableObject.putProperty(scope, ctxName, o)
            }
        }

        // ---- 常量 ----
        ScriptableObject.putProperty(obj, "base64FlagDefault", 0)
        ScriptableObject.putProperty(obj, "base64FlagNoWrap", 2)
        ScriptableObject.putProperty(obj, "base64FlagUrlSafe", 8)
        ScriptableObject.putProperty(obj, "base64FlagNoPadding", 1)

        return obj
    }

    private fun str(args: Array<out Any?>, i: Int): String {
        val v = args.getOrNull(i) ?: return ""
        return when (v) {
            is org.mozilla.javascript.Undefined -> ""
            is org.mozilla.javascript.NativeJavaObject -> v.unwrap()?.toString() ?: ""
            else -> v.toString()
        }
    }

    /** 读一个 JS 数组参数成 `List<String>`。 */
    private fun stringListArg(args: Array<out Any?>, i: Int): List<String> {
        val v = args.getOrNull(i) ?: return emptyList()
        if (v is org.mozilla.javascript.Undefined) return emptyList()
        val len = runCatching {
            (Context.toNumber(ScriptableObject.getProperty(v as Scriptable, "length"))).toInt()
        }.getOrNull() ?: return emptyList()
        if (len <= 0) return emptyList()
        val out = ArrayList<String>(len)
        for (idx in 0 until len) {
            val item = ScriptableObject.getProperty(v as Scriptable, idx)
            out.add(Context.toString(item))
        }
        return out
    }

    private fun strOr(args: Array<out Any?>, i: Int, def: String): String =
        str(args, i).ifBlank { def }

    private fun int(args: Array<out Any?>, i: Int, def: Int): Int =
        str(args, i).toDoubleOrNull()?.toInt() ?: def

    @Suppress("UNCHECKED_CAST")
    private fun headersArg(args: Array<out Any?>, i: Int): Map<String, String>? {
        val v = args.getOrNull(i) ?: return null
        if (v is org.mozilla.javascript.Undefined || v is org.mozilla.javascript.NativeJavaObject) return null
        if (v !is Scriptable) return null
        val out = HashMap<String, String>()
        for (id in v.ids) {
            val key = id.toString()
            out[key] = Context.toString(ScriptableObject.getProperty(v, key))
        }
        return out.ifEmpty { null }
    }
}
