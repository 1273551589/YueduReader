package com.ayanami.reader.mod

/**
 * 音量键拦截的宿主槽位。
 *
 * ### 为什么放内核而不是让 feature 直接找 Activity
 *
 * `:feature:reader` 不能依赖 `:app`（方向反了），所以它没法把
 * `(activity as MainActivity).volumeKeyHandler = …`。这里定义一个接口，
 * 宿主实现后注册进来，阅读页只跟接口打交道。
 *
 * ### 为什么不用 Compose 的按键事件
 *
 * 音量键会被系统音频通道先消费（弹音量条），`Modifier.onKeyEvent`
 * 根本收不到。只能在 `Activity.dispatchKeyEvent` 这一步拦。
 */
object VolumeKeyInterceptor {

    /**
     * 安装拦截器。返回一个「卸载」函数，离开阅读页时调用。
     *
     * @param handler `keyCode -> 是否已消费`。返回 true 表示这次按键
     *        用于翻页，不再往下传（因此不会弹音量条）。
     */
    fun install(handler: (Int) -> Boolean): () -> Unit {
        current = handler
        return {
            // 只有当前装的还是自己时才卸，避免两个页面来回切时互相抹掉
            if (current === handler) current = null
        }
    }

    /** 当前拦截器。宿主在 `dispatchKeyEvent` 里读它。 */
    @Volatile
    @JvmStatic
    var current: ((Int) -> Boolean)? = null
}
