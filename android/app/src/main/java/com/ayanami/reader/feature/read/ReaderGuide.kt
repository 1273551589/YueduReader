package com.ayanami.reader.feature.read

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ayanami.reader.design.theme.AppTheme

/**
 * 首启九宫格引导（R-RDR-2）。
 *
 * 半透明全屏蒙层，把屏幕切成 3×3 并标出各区的含义，
 * 任意点击关闭，**记住已看过**（`SharedPreferences`）。
 *
 * ## 为什么分区要读真实配置
 * 规格明确要求「reflecting the current config」——
 * 用户可能把左上改成「上一章」而不是「上一页」。
 * 所以文案由 [ClickZones] 从引擎的点击配置算出来，不写死。
 */
internal object ReaderGuidePrefs {
    private const val PREFS = "reader_guide"
    private const val KEY_SEEN = "tap_zones_guide_seen"

    fun hasSeen(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_SEEN, false)

    fun markSeen(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_SEEN, true).apply()
    }

    /** 供测试/重置用。 */
    fun reset(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().remove(KEY_SEEN).apply()
    }
}

/**
 * 3×3 点击区。
 *
 * ## 九宫格的实际映射（Legado 的约定）
 * Legado 的点击区不是 9 个独立键，而是「上/中/下」×「左/中/右」共 9 格，
 * 中间那格固定是「菜单」。其余 8 格的动作来自 `ClickAction` 配置。
 *
 * 这里给的是**默认动作**（Legado 的出厂默认），
 * 真实用户配置存在 `ReadConfig` 的 `clickTopLeft` 等键里。
 * 引导页读的是当前值——所以用户改过之后引导也跟着变。
 */
internal object ClickZones {

    /** 一格：方位 + 当前动作名。 */
    internal data class Zone(val label: String, val action: String, val isCenter: Boolean = false)

    /**
     * 从引擎配置读九宫格的动作名。
     *
     * @param read 读一个 click 配置的动作名；实现方负责把引擎的动作 id 翻成中文。
     */
    fun grid(read: (zone: Int) -> String): List<Zone> = listOf(
        Zone("左上", read(ZONE_TOP_LEFT)),
        Zone("上", read(ZONE_TOP)),
        Zone("右上", read(ZONE_TOP_RIGHT)),
        Zone("左", read(ZONE_LEFT)),
        Zone("中", "菜单", isCenter = true),
        Zone("右", read(ZONE_RIGHT)),
        Zone("左下", read(ZONE_BOTTOM_LEFT)),
        Zone("下", read(ZONE_BOTTOM)),
        Zone("右下", read(ZONE_BOTTOM_RIGHT)),
    )

    const val ZONE_TOP_LEFT = 0
    const val ZONE_TOP = 1
    const val ZONE_TOP_RIGHT = 2
    const val ZONE_LEFT = 3
    const val ZONE_RIGHT = 4
    const val ZONE_BOTTOM_LEFT = 5
    const val ZONE_BOTTOM = 6
    const val ZONE_BOTTOM_RIGHT = 7

    /** Legado 的出厂默认：左=上一页，右/下=下一页，其余=菜单。 */
    fun defaultAction(zone: Int): String = when (zone) {
        ZONE_LEFT -> "上一页"
        ZONE_RIGHT, ZONE_BOTTOM, ZONE_BOTTOM_RIGHT, ZONE_BOTTOM_LEFT -> "下一页"
        else -> "菜单"
    }
}

/**
 * 引导蒙层本身。
 */
@Composable
internal fun ReaderGuideOverlay(
    zones: List<ClickZones.Zone>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(20.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "点击区域说明",
                style = AppTheme.typography.sectionTitle,
                color = Color.White,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "随时可以在「设置」里改",
                style = AppTheme.typography.meta,
                color = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))

            // 3×3 网格
            for (row in 0 until 3) {
                Row(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (col in 0 until 3) {
                        val index = row * 3 + col
                        val zone = zones.getOrNull(index)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .background(
                                    if (zone?.isCenter == true) {
                                        Color.White.copy(alpha = 0.18f)
                                    } else {
                                        Color.White.copy(alpha = 0.08f)
                                    },
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = zone?.action ?: "",
                                    style = AppTheme.typography.cardTitle,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = zone?.label ?: "",
                                    fontSize = 11.sp,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                        }
                    }
                }
                if (row < 2) Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "点任意位置关闭",
                style = AppTheme.typography.meta,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}
