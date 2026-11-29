package com.ayanami.reader.feature.store

import android.content.Context

/**
 * 书店偏好：目前只有 R18 开关。
 *
 * ## 为什么单独一个类
 * R18 开关是**安全边界**（R-CLS-4：「R18 关闭时什么都不泄露 ——
 * 快照、搜索、Pixiv 都不能有」）。它必须只有**一个**读写口，
 * 散落在各个 UI 里各读各的，迟早会出现「某处忘了判断」的漏洞。
 *
 * 默认值 **false**：宁可少显示，不可默认泄露。
 */
internal class StorePrefs(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    companion object {
        private const val PREFS = "store_prefs"
        private const val KEY_R18 = "r18_enabled"
        private const val KEY_BLUR = "r18_blurred"
    }

    /** R18 是否开启。默认 false。 */
    var r18Enabled: Boolean
        get() = prefs.getBoolean(KEY_R18, false)
        set(value) = prefs.edit().putBoolean(KEY_R18, value).apply()

    /**
     * R18 打开时是否用「模糊」而不是「完整显示」。
     *
     * 默认 false（用户主动开了 R18 就是想看）。
     * 但公共场合可以先开 R18 + 模糊，事后逐个决定。
     */
    var r18Blurred: Boolean
        get() = prefs.getBoolean(KEY_BLUR, false)
        set(value) = prefs.edit().putBoolean(KEY_BLUR, value).apply()

    /** 当前实际显示模式（三态）。 */
    fun displayMode(): R18DisplayMode = R18DisplayMode.of(r18Enabled, r18Blurred)
}
