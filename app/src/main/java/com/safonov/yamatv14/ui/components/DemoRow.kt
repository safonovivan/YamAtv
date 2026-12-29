@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.components

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.RowAnchorBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam

data class DemoItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val coverUri: String? = null
)

data class DemoRowData(val id: String, val title: String, val items: List<DemoItem>)

/** Номер колонки-якоря в полосе (0-based): 2 = третья видимая колонка. */
private const val ANCHOR_COLUMN_INDEX = 2
val RowPadding = 24.dp
private val ROW_SPACING = 16.dp

/**
 * Полоса — горизонтальный ряд карточек (LazyRow).
 * Первая позиция полосы — карточка «Все» (если передан onSeeAll), открывает отдельный экран
 * со всем списком. Фокус свободно ходит по первым колонкам до якорной, дальше остаётся
 * в якорной колонке, а полоса прокручивается под ним (см. RowAnchorBringIntoViewSpec).
 */
@Composable
fun DemoRow(
    title: String,
    items: List<DemoItem>,
    rowKey: String,
    slot: String,
    coordinator: FocusCoordinator,
    modifier: Modifier = Modifier,
    blockUp: Boolean = false,
    onSeeAll: (() -> Unit)? = null,
    onItemClick: (DemoItem) -> Unit = {}
) {
    val density = LocalDensity.current
    val marginPx = with(density) { RowPadding.toPx() }
    val anchorDp = RowPadding + (DemoCardWidth + ROW_SPACING) * ANCHOR_COLUMN_INDEX
    val anchorPx = with(density) { anchorDp.toPx() }
    val rowSpec = remember(marginPx, anchorPx) { RowAnchorBringIntoViewSpec(marginPx, anchorPx) }
    // Первая полоса «Трендов»: Up с её карточек не должен уводить фокус на невидимый якорь шапки.
    val upGuard = if (blockUp) {
        Modifier.focusProperties { up = FocusRequester.Cancel }
    } else {
        Modifier
    }

    Column(modifier.fillMaxWidth()) {
        Text(
            text = title,
            color = Yam.TextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = RowPadding, bottom = 8.dp)
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
            LazyRow(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(horizontal = RowPadding),
                horizontalArrangement = Arrangement.spacedBy(ROW_SPACING)
            ) {
                if (onSeeAll != null) {
                    item(key = "see-all") {
                        SeeAllCard(
                            onClick = onSeeAll,
                            modifier = Modifier
                                .focusTarget(
                                    key = "$rowKey:all",
                                    slot = slot,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                                .then(upGuard)
                        )
                    }
                }
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    DemoCard(
                        title = item.title,
                        subtitle = item.subtitle,
                        coverUri = item.coverUri,
                        onClick = { onItemClick(item) },
                        modifier = Modifier
                            .focusTarget(
                                key = "$rowKey:${item.id}",
                                slot = slot,
                                coordinator = coordinator,
                                exitsLeft = onSeeAll == null && index == 0
                            )
                            .then(upGuard)
                    )
                }
            }
        }
    }
}
