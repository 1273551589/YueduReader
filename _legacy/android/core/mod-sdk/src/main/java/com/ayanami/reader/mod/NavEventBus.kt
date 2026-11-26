package com.ayanami.reader.mod

/**
 * 极简事件总线：模块 → 宿主的导航请求。
 *
 * 用「一次性订阅」而不是 `SharedFlow`：导航是**命令**不是状态，
 * 重放会导致「回到 App 又跳一次阅读器」。
 */
object NavEventBus {

    sealed class Event {
        object OpenReader : Event()
        object OpenBookshelf : Event()
        object OpenSources : Event()
    }

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(Event) -> Unit>()

    fun subscribe(listener: (Event) -> Unit): () -> Unit {
        listeners.add(listener)
        return { listeners.remove(listener) }
    }

    fun emit(event: Event) {
        // 广播给所有订阅者（通常只有一个宿主），异常不能影响其他订阅者
        listeners.toList().forEach { runCatching { it(event) } }
    }

    fun clear() = listeners.clear()
}
