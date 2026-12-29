@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.data.trends.TrendsItem
import com.safonov.yamatv14.data.trends.TrendsMixBlock
import com.safonov.yamatv14.ui.components.DemoItem
import com.safonov.yamatv14.ui.components.DemoRow
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam

/**
 * Экран подборки «Трендов» (карточка `mix`): блоки, полученные по `action.deeplink` карточки
 * (скелетоны метатегов/тегов, блоки `/landing-blocks/metatags/...`, промо-пост). Содержимое
 * блоков неоднородно: плейлисты, альбомы, исполнители — карточки открываются штатными экранами.
 * В каждой полосе — карточка «Все» и до [TRENDS_ROW_LIMIT] позиций; «Все» открывает полный список.
 */
@Composable
fun TrendsMixScreen(
    mixKey: String,
    title: String,
    blocks: List<TrendsMixBlock>,
    loading: Boolean,
    error: String?,
    coordinator: FocusCoordinator,
    onRetry: () -> Unit,
    onSeeAll: (blockId: String) -> Unit,
    onItemClick: (blockId: String, item: TrendsItem, originKey: String) -> Unit
) {
    val slot = "content:trendsmix:$mixKey"
    val topKey = "trendsmix:$mixKey:top"
    val retryKey = "trendsmix:$mixKey:retry"
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator, topKey) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf(topKey),
            coordinator = coordinator,
            listState = listState
        )
    }

    // После загрузки — фокус на первую карточку подборки (если фокус остался на шапке).
    LaunchedEffect(loading, blocks) {
        if (loading) return@LaunchedEffect
        if (coordinator.currentKey == topKey) {
            val firstBlock = blocks.firstOrNull { it.items.isNotEmpty() } ?: return@LaunchedEffect
            coordinator.request("trendsmix:$mixKey:${firstBlock.id}:${firstBlock.items.first().id}")
        }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "top") {
                Column(
                    Modifier
                        .padding(horizontal = RowPadding)
                        .focusTarget(
                            key = topKey,
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = true
                        )
                        .focusable()
                ) {
                    Text(
                        text = title,
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Подборка",
                        color = Yam.TextSecondary,
                        fontSize = 13.sp
                    )
                    if (loading) {
                        Text(
                            text = "Загружаем подборку…",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp
                        )
                    } else if (error != null) {
                        Text(
                            text = "Не удалось загрузить подборку: $error",
                            color = Yam.Love,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            if (!loading && error != null) {
                item(key = "retry") {
                    TrendsRetryCard(
                        coordinator = coordinator,
                        slot = slot,
                        key = retryKey,
                        onRetry = onRetry
                    )
                }
            }
            items(blocks, key = { it.id }) { block ->
                DemoRow(
                    title = block.title,
                    items = block.items.take(TRENDS_ROW_LIMIT)
                        .map { DemoItem(it.id, it.title, it.subtitle, it.coverUri) },
                    rowKey = "trendsmix:$mixKey:${block.id}",
                    slot = slot,
                    coordinator = coordinator,
                    onSeeAll = { onSeeAll(block.id) },
                    onItemClick = { demoItem ->
                        val trendsItem = block.items.firstOrNull { it.id == demoItem.id }
                            ?: return@DemoRow
                        onItemClick(block.id, trendsItem, "trendsmix:$mixKey:${block.id}:${demoItem.id}")
                    }
                )
            }
        }
    }
}
