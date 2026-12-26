@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.ui.components.DemoItem
import com.safonov.yamatv14.ui.components.DemoRowData
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.components.TrackListItem
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam

/**
 * Экран «Все» — полный список полосы, открывается с первой карточки полосы.
 * Оформлен как вертикальный список (заголовок + строки).
 */
@Composable
fun AllItemsScreen(
    row: DemoRowData,
    coordinator: FocusCoordinator,
    onItemClick: (DemoItem) -> Unit = {}
) {
    val slot = "content:all:${row.id}"
    val firstKey = "all:${row.id}:${row.items.first().id}"
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator, firstKey) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf(firstKey),
            coordinator = coordinator,
            listState = listState
        )
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "top") {
                Column(Modifier.padding(horizontal = RowPadding)) {
                    Text(
                        text = "Все",
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = row.title,
                        color = Yam.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            itemsIndexed(row.items, key = { _, item -> item.id }) { _, item ->
                TrackListItem(
                    title = item.title,
                    artist = item.subtitle,
                    coverUri = item.coverUri,
                    onClick = { onItemClick(item) },
                    modifier = Modifier
                        .padding(horizontal = RowPadding)
                        .focusTarget(
                            key = "all:${row.id}:${item.id}",
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = true
                        )
                )
            }
        }
    }
}
