package com.ayanami.reader.ui

/**
 * 宿主注入的 App 信息。
 *
 * ### 为什么不让设置页直接读 `BuildConfig`
 *
 * `BuildConfig` 只有**应用模块** `:app` 才会生成（library 模块里默认没有
 * `buildConfig` 字段）。设置页已经搬到 `:feature:shelf`，那个包里的
 * `com.ayanami.reader.BuildConfig` 根本不存在。
 *
 * 版本号本来就属于「宿主」的信息，所以由 `:app` 在启动时填进来，
 * 任何模块都能读到，且只有一处真相。
 */
object AppInfo {

    /** 由 `:app` 的 `Application.onCreate` 填入，例如 `"0.8.0"`。 */
    @Volatile
    var versionName: String = "unknown"

    /** `versionCode`，用于升级判断。 */
    @Volatile
    var versionCode: Int = 0

    /**
     * 由宿主注入。
     *
     * 幂等，重复调用无副作用 —— 多进程/热重启场景下可能进来两次。
     */
    fun install(versionName: String, versionCode: Int) {
        if (versionName.isNotBlank()) this.versionName = versionName
        if (versionCode > 0) this.versionCode = versionCode
    }
}
