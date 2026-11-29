package com.ayanami.reader.feature.store

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 三行筛选 + 排序（R-STR-3 / R-STR-6）。
 *
 * ```
 * ┌ 分类：全部 玄幻 武侠仙侠 都市言情 科幻末世 … （横向滚动）
 * ├ 分级：全部 全年龄 成人          ← R18 关时「成人」不出现
 * ├ 源：  全部 源A 源B …
 * └ 排序：默认 最近更新 字数最多 字数最少  + 「共 N 本」提示
 * ```
 *
 * ## 为什么每行独立横向滚动
 * 分类有 11 个、源可能有 50 个，竖着排会吃掉整个屏幕。
 * 横向 LazyRow 让每行只占一行高度，用户滑动就能看到全部。
 */
@Composable
internal fun StoreFilterBar(
    filter: StoreFilterState,
    onChange: (StoreFilterState) -> Unit,
    categories: List<Pair<String, String>>,   // (id, label)
    sources: List<Pair<String, String>>,      // (url, name)
    r18Enabled: Boolean,
    totalCount: Int,
    /** 当前排序对应的字段整批缺失时给的提示 */
    hint: String? = null,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        // ---- ① 主分类 ----
        FilterRow(
            label = "分类",
            options = listOf(null to "全部") + categories,
            selected = filter.mainCategory,
            onSelect = { onChange(filter.copy(mainCategory = it)) },
        )

        // ---- ② 分级（成人只在 R18 开时出现） ----
        val adultOptions = buildList {
            add(StoreFilterState.AdultMode.All to "全部")
            add(StoreFilterState.AdultMode.Safe to "全年龄")
            // R-STR-3 / R-CLS-4：R18 关时「成人」这一项**不存在**
            if (r18Enabled) add(StoreFilterState.AdultMode.Adult to "成人")
        }
        FilterRow(
            label = "分级",
            options = adultOptions,
            selected = filter.adultMode,
            onSelect = { onChange(filter.copy(adultMode = it)) },
        )

        // ---- ③ 源 ----
        if (sources.isNotEmpty()) {
            FilterRow(
                label = "源",
                options = listOf(null to "全部") + sources,
                selected = filter.sourceUrl,
                onSelect = { onChange(filter.copy(sourceUrl = it)) },
            )
        }

        // ---- ④ 排序 + 数量 ----
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LazyRow(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(StoreFilterState.StoreSort.entries.toList()) { sort ->
                    Capsule(
                        text = sort.label,
                        selected = filter.sort == sort,
                        onClick = { onChange(filter.copy(sort = sort)) },
                    )
                }
            }
            Text(
                text = "$totalCount 本",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- 提示（R-STR-6：整批缺该字段时） ----
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
    }
}

@Composable
private fun <T> FilterRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 14.dp, end = 8.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(options) { (value, text) ->
                Capsule(
                    text = text,
                    selected = value == selected,
                    onClick = { onSelect(value) },
                )
            }
        }
    }
}

@Composable
private fun Capsule(text: String, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) scheme.primary else scheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) scheme.onPrimary else scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
