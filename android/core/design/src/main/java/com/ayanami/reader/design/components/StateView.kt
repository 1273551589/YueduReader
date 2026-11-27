package com.ayanami.reader.design.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ayanami.reader.design.tokens.ShapeTokens
import com.ayanami.reader.design.theme.AppTheme

/**
 * 三态视图：loading（骨架）/ empty（图标 + 一句话 + 按钮）/ error（原因 + 重试）。
 *
 * 来源：Part 3 §3.4⑪「Universal states」：
 * - **Loading:** card skeletons (grey image block + two text bars) with a thin top progress bar
 * - **Empty:** illustration/icon + one sentence + **an actionable button** ("Import sources"),
 *   never text alone
 * - **Error:** reason (HTTP / rule field / network) + **Retry** + "copy diagnostics"
 *
 * 「never text alone」是硬要求：empty 态的按钮是必填参数，不是可选装饰。
 */
sealed interface StateViewState {
    /** 骨架屏。@param rows 骨架行数 */
    data class Loading(val rows: Int = 3) : StateViewState

    /**
     * 空态。@param title 一句话说明；@param actionLabel **必须有**，空态不许只有文字
     */
    data class Empty(
        val title: String,
        val actionLabel: String,
        val icon: ImageVector? = null,
    ) : StateViewState

    /**
     * 错误态。@param reason 具体原因（HTTP 状态 / 哪个规则字段 / 网络）；
     * @param retryLabel 重试按钮文字
     */
    data class Error(
        val reason: String,
        val retryLabel: String = "重试",
    ) : StateViewState
}

@Composable
fun StateView(
    state: StateViewState,
    modifier: Modifier = Modifier,
    onAction: () -> Unit = {},
) {
    when (state) {
        is StateViewState.Loading -> LoadingSkeleton(rows = state.rows, modifier = modifier)
        is StateViewState.Empty -> EmptyState(
            title = state.title,
            actionLabel = state.actionLabel,
            icon = state.icon,
            onAction = onAction,
            modifier = modifier,
        )
        is StateViewState.Error -> ErrorState(
            reason = state.reason,
            retryLabel = state.retryLabel,
            onAction = onAction,
            modifier = modifier,
        )
    }
}

/** 骨架屏：灰色图片块 + 两条文字条，带呼吸动画（Part 3 §3.4⑪） */
@Composable
private fun LoadingSkeleton(
    rows: Int,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "正在加载" },
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        repeat(rows) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(ShapeTokens.Card)
                    .background(scheme.surfaceContainerLow)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier
                        .size(width = 75.dp, height = 100.dp)
                        .clip(ShapeTokens.Sm)
                        .background(scheme.surfaceVariant.copy(alpha = alpha)),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(16.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(scheme.surfaceVariant.copy(alpha = alpha)),
                    )
                    Box(
                        Modifier
                            .fillMaxWidth(0.45f)
                            .height(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(scheme.surfaceVariant.copy(alpha = alpha)),
                    )
                }
            }
        }
    }
}

/** 空态：图标 + 一句话 + 一个可执行按钮 */
@Composable
private fun EmptyState(
    title: String,
    actionLabel: String,
    icon: ImageVector?,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp)
            .semantics(mergeDescendants = true) { contentDescription = title },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(40.dp),
            )
        }
        Text(
            text = title,
            style = AppTheme.typography.stateTitle,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        OutlinedCapsuleButton(text = actionLabel, onClick = onAction)
    }
}

/** 错误态：原因 + 重试 */
@Composable
private fun ErrorState(
    reason: String,
    retryLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Warning,
            contentDescription = null,
            tint = scheme.error,
            modifier = Modifier.size(36.dp),
        )
        Text(
            text = "加载失败",
            style = AppTheme.typography.stateTitle,
            color = scheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = reason,
            style = AppTheme.typography.stateBody,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        OutlinedCapsuleButton(
            text = retryLabel,
            onClick = onAction,
            icon = Icons.Filled.Refresh,
        )
    }
}

/**
 * 骨架占位的公共卡片（供 Gallery 展示 loading 的“卡片级”形态）。
 */
@Composable
fun SkeletonCard(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 96.dp)
            .shadow(0.dp, ShapeTokens.Card)
            .clip(ShapeTokens.Card)
            .background(scheme.surfaceContainerLow)
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .width(75.dp)
                .height(96.dp)
                .clip(ShapeTokens.Sm)
                .background(scheme.surfaceVariant),
        )
    }
}
