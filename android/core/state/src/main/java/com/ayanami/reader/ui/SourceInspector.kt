package com.ayanami.reader.ui

import androidx.lifecycle.viewModelScope
import com.ayanami.reader.core.net.HostGate
import com.ayanami.reader.core.pipeline.SourceChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 书源后台自动巡检。
 *
 * ### 三条硬约束（都是「不打扰阅读」）
 *
 * 1. **正在阅读时完全暂停**
 *    阅读是前台交互，一次体检会并发打几十个站，正好抢带宽和 CPU。
 *    用户翻页时页面加载变慢，比体检结果晚出几分钟糟糕得多。
 *
 * 2. **低并发 + 礼貌间隔**
 *    巡检不是搜索，没有"用户正等着"的压力，所以比搜索更保守：
 *    并发更低、间隔更长。被站点封了是永久的，慢几分钟是暂时的。
 *
 * 3. **TTL 内不重复**
 *    上次体检到现在没过期就不跑。App 每次冷启动都全量体检等于
 *    用户一点开就在偷偷打几十个请求。
 *
 * ### 触发时机
 *
 * - 导入书源后（新源最可能是坏的，值得立刻抽检）
 * - 用户手动刷新
 * - 距上次检查超过 TTL
 *
 * 每次触发都先过 [shouldRun] 这一关。
 */
class SourceInspector(
    private val vm: ReaderViewModel,
    /** 上次体检完成的时间戳。 */
    private val lastRunAt: () -> Long,
    private val markRun: (Long) -> Unit
) {

    companion object {
        /** 默认 6 小时。太短会频繁打站点，太长则失效源一直不被发现。 */
        const val DEFAULT_TTL_MS = 6 * 60 * 60 * 1000L

        /** 巡检并发上限。比搜索更保守 —— 后台任务不该抢前台资源。 */
        const val INSPECT_CONCURRENCY = 2

        /** 每次巡检抽检的源数上限。全量体检交给用户手动触发。 */
        const val SAMPLE_SIZE = 8
    }

    private var job: Job? = null

    /** 是否正在巡检（UI 可显示角标）。 */
    @Volatile
    var running: Boolean = false
        private set

    /**
     * 该不该跑。
     *
     * @param force 手动触发时忽略 TTL
     */
    fun shouldRun(force: Boolean = false, ttlMs: Long = DEFAULT_TTL_MS): Boolean {
        if (running) return false
        // 正在阅读 = 立刻让路，连判断 TTL 都不做
        if (vm.isReading) return false
        if (vm.state.value.sources.isEmpty()) return false
        if (vm.state.value.checkingAll) return false
        if (force) return true
        val since = System.currentTimeMillis() - lastRunAt()
        return since >= ttlMs
    }

    /** 让路原因，便于调试面板显示「为什么没跑」。 */
    fun skipReason(): String? = when {
        running -> "已在巡检中"
        vm.isReading -> "正在阅读，巡检暂停"
        vm.state.value.sources.isEmpty() -> "没有书源"
        vm.state.value.checkingAll -> "手动体检进行中"
        else -> null
    }

    /**
     * 启动一次后台巡检。
     *
     * @param force      忽略 TTL
     * @param sourceUrls 指定要检查的源（导入后只查新的）；null = 从全部里抽检
     */
    fun start(force: Boolean = false, sourceUrls: Collection<String>? = null) {
        if (!shouldRun(force)) return
        job?.cancel()
        job = vm.viewModelScope.launch {
            running = true
            try {
                val all = vm.state.value.sources.filter { it.bookSourceEnabled }
                val targets = when {
                    sourceUrls != null -> all.filter { it.bookSourceUrl in sourceUrls }
                    // 抽检：优先没体检过的，其次按上次响应时间从慢到快
                    // （慢的更容易已经挂掉，查它收益最高）
                    else -> all
                        .sortedWith(
                            compareByDescending<com.ayanami.reader.core.model.BookSource> {
                                vm.state.value.checks[it.bookSourceUrl] == null
                            }.thenByDescending { it.respondTime }
                        )
                        .take(SAMPLE_SIZE)
                }
                if (targets.isEmpty()) return@launch

                // 低并发巡检：每批 INSPECT_CONCURRENCY 个
                targets.chunked(INSPECT_CONCURRENCY).forEach { batch ->
                    if (!isActive) return@launch
                    // 每个批次之前再看一眼：用户可能中途打开了一本书
                    if (vm.isReading) return@launch

                    batch.forEach { src ->
                        val r = withContext(Dispatchers.IO) {
                            HostGate.pace(src.bookSourceUrl, HostGate.checkIntervalMs) {
                                SourceChecker.check(src, polite = true)
                            }
                        }
                        // 逐条落盘 —— 中途被打断时已完成的结果不能丢
                        withContext(Dispatchers.IO) { vm.repo.saveCheckResult(r) }
                        vm.refreshChecks()
                    }
                    // 批次之间喘口气，别把站点当靶子
                    delay(1200)
                }
                markRun(System.currentTimeMillis())
            } finally {
                running = false
            }
        }
    }

    fun cancel() {
        job?.cancel()
        running = false
    }
}
