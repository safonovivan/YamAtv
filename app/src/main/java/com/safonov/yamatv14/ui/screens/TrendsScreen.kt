@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.trends.TrendsBlock
import com.safonov.yamatv14.data.trends.TrendsItem
import com.safonov.yamatv14.ui.components.DemoItem
import com.safonov.yamatv14.ui.components.DemoRow
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.components.TrackListItem
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

internal const val TRENDS_RETRY_KEY = "trends:retry"
internal const val TRENDS_TOP_KEY = "trends:top"
/** Сколько карточек ленты показывается в полосе (остальное — на экране «Все»). */
internal const val TRENDS_ROW_LIMIT = 5

/** Up с карточки не уходит на невидимый якорь шапки экрана «Трендов». */
internal fun Modifier.focusUpBlocked(): Modifier =
    focusProperties { up = FocusRequester.Cancel }

/**
 * «Тренды»: серверные ленты скелетона mobile_popular (кроме «Топ концертов» и
 * «Альбомов с видеошотами»). Ленты приходят с сервера при каждом открытии экрана.
 * В полосе — карточка «Все» и до [TRENDS_ROW_LIMIT] позиций ленты.
 */
@Composable
fun TrendsScreen(
    coordinator: FocusCoordinator,
    blocks: List<TrendsBlock>,
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
    onOpenAll: (blockId: String) -> Unit,
    onOpenItem: (blockId: String, item: TrendsItem, originKey: String) -> Unit
) {
    val slot = "content:${AppSection.TRENDS.id}"
    val topKey = TRENDS_TOP_KEY
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    // Верхняя полоса (и «Повторить» при ошибке) — в topKeys: при фокусе на ней список
    // докручивается до самого верха с заголовком (как верхний блок Главной). Сам заголовок —
    // только якорь на время загрузки, Up с первой полосы на него не ведёт (focusUpBlocked).
    val firstBlock = blocks.firstOrNull { it.items.isNotEmpty() } ?: blocks.firstOrNull()
    val showRetry = !loading && blocks.isEmpty() && error != null
    val topKeys = remember(blocks, showRetry, topKey) {
        buildSet {
            add(topKey)
            if (showRetry) add(TRENDS_RETRY_KEY)
            if (firstBlock != null) {
                add("trends:row:${firstBlock.id}:all")
                firstBlock.items.take(TRENDS_ROW_LIMIT).forEach {
                    add("trends:row:${firstBlock.id}:${it.id}")
                }
            }
        }
    }
    val bringSpec = remember(marginPx, listState, coordinator, topKeys) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = topKeys,
            coordinator = coordinator,
            listState = listState
        )
    }

    // После загрузки переводим фокус на первую карточку «Трендов», если фокус в сайдбаре или на шапке.
    LaunchedEffect(loading, blocks) {
        if (loading) return@LaunchedEffect
        val current = coordinator.currentKey
        if (current == null || current.startsWith("sidebar:") || current == topKey) {
            val target = firstBlock ?: return@LaunchedEffect
            coordinator.request("trends:row:${target.id}:${target.items.first().id}")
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
                        .focusUpBlocked()
                        .focusable()
                ) {
                    Text(
                        text = AppSection.TRENDS.label,
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (loading) {
                        Text(
                            text = "Загружаем «Тренды»…",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp
                        )
                    } else if (error != null) {
                        Text(
                            text = "Не удалось загрузить «Тренды»: $error",
                            color = Yam.Love,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            if (showRetry) {
                item(key = "retry") {
                    TrendsRetryCard(
                        coordinator = coordinator,
                        slot = slot,
                        key = TRENDS_RETRY_KEY,
                        onRetry = onRetry
                    )
                }
            }
            items(blocks, key = { it.id }) { block ->
                DemoRow(
                    title = block.title,
                    items = block.items.take(TRENDS_ROW_LIMIT)
                        .map { DemoItem(it.id, it.title, it.subtitle, it.coverUri) },
                    rowKey = "trends:row:${block.id}",
                    slot = slot,
                    coordinator = coordinator,
                    blockUp = block.id == firstBlock?.id,
                    onSeeAll = { onOpenAll(block.id) },
                    onItemClick = { demoItem ->
                        val trendsItem = block.items.firstOrNull { it.id == demoItem.id }
                            ?: return@DemoRow
                        onOpenItem(block.id, trendsItem, "trends:row:${block.id}:${demoItem.id}")
                    }
                )
            }
        }
    }
}

/**
 * Экран «Все» ленты «Трендов»: полный список ленты по `/landing/block/{blockId}/entities`
 * (в полосе показывается только превью из 5 позиций).
 */
@Composable
fun TrendsAllScreen(
    blockId: String,
    title: String,
    items: List<TrendsItem>,
    loading: Boolean,
    error: String?,
    coordinator: FocusCoordinator,
    onRetry: () -> Unit,
    onItemClick: (TrendsItem, String) -> Unit
) {
    val slot = "content:trendsall:$blockId"
    val topKey = "trendsall:$blockId:top"
    val retryKey = "trendsall:$blockId:retry"
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val showRetry = !loading && error != null
    val firstItemKey = items.firstOrNull()?.let { "trendsall:$blockId:${it.id}" }
    val topKeys = remember(showRetry, firstItemKey, topKey) {
        buildSet {
            add(topKey)
            if (showRetry) add(retryKey)
            if (firstItemKey != null) add(firstItemKey)
        }
    }
    val bringSpec = remember(marginPx, listState, coordinator, topKeys) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = topKeys,
            coordinator = coordinator,
            listState = listState
        )
    }

    // После загрузки полного списка — фокус на первую строку (если фокус на шапке).
    LaunchedEffect(loading, items) {
        if (loading) return@LaunchedEffect
        if (coordinator.currentKey == topKey) {
            val first = items.firstOrNull() ?: return@LaunchedEffect
            coordinator.request("trendsall:$blockId:${first.id}")
        }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                        .focusUpBlocked()
                        .focusable()
                ) {
                    Text(
                        text = "Все",
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = title,
                        color = Yam.TextSecondary,
                        fontSize = 13.sp
                    )
                    if (loading) {
                        Text(
                            text = "Загружаем…",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp
                        )
                    } else if (error != null) {
                        Text(
                            text = "Не удалось загрузить ленту: $error",
                            color = Yam.Love,
                            fontSize = 13.sp
                        )
                    }
                }
            }
            if (showRetry) {
                item(key = "retry") {
                    TrendsRetryCard(
                        coordinator = coordinator,
                        slot = slot,
                        key = retryKey,
                        onRetry = onRetry
                    )
                }
            }
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                val key = "trendsall:$blockId:${item.id}"
                TrackListItem(
                    title = item.title,
                    artist = item.subtitle,
                    coverUri = item.coverUri,
                    onClick = { onItemClick(item, key) },
                    modifier = Modifier
                        .padding(horizontal = RowPadding)
                        .focusTarget(
                            key = key,
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = true
                        )
                        .then(
                            // Up с первой строки не должен уводить на невидимый якорь шапки
                            // (если над строками нет видимой карточки «Повторить»).
                            if (index == 0 && !showRetry) {
                                Modifier.focusUpBlocked()
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}

@Composable
internal fun TrendsRetryCard(
    coordinator: FocusCoordinator,
    slot: String,
    key: String,
    onRetry: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onRetry,
        modifier = Modifier
            .padding(horizontal = RowPadding)
            .fillMaxWidth()
            .height(52.dp)
            .focusTarget(
                key = key,
                slot = slot,
                coordinator = coordinator,
                exitsLeft = true
            )
            .focusUpBlocked(),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(text = "Повторить", color = Yam.TextPrimary, fontSize = 16.sp)
        }
    }
}
