@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.safonov.yamatv14.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.components.TrackListItem
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

internal const val HISTORY_FIRST_KEY = "history:first"
internal const val HISTORY_REFRESH_KEY = "history:refresh"

internal fun historyTrackKey(index: Int, trackId: String): String =
    if (index == 0) HISTORY_FIRST_KEY else "history:track:$index:$trackId"

/**
 * Экран «История»: реальная серверная история прослушивания.
 * OK на треке → очередь = список истории и оверлей плеера-заглушки (звук — P5).
 */
@Composable
fun HistoryScreen(
    coordinator: FocusCoordinator,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    viewModel: HistoryViewModel = viewModel()
) {
    val slot = "content:${AppSection.HISTORY.id}"
    val state by viewModel.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf(HISTORY_FIRST_KEY),
            coordinator = coordinator,
            listState = listState
        )
    }
    var sawLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    LaunchedEffect(state.loading, state.loaded) {
        if (state.loading) {
            sawLoading = true
            return@LaunchedEffect
        }
        if (sawLoading && state.loaded) {
            sawLoading = false
            if (state.tracks.isNotEmpty()) {
                coordinator.request(HISTORY_FIRST_KEY)
            } else {
                coordinator.request(HISTORY_REFRESH_KEY)
            }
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
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.padding(horizontal = RowPadding)) {
                        Text(
                            text = AppSection.HISTORY.label,
                            color = Yam.TextPrimary,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Последние прослушанные треки",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    when {
                        state.loading && state.tracks.isEmpty() -> Text(
                            text = "Загрузка…",
                            color = Yam.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        state.error != null && state.tracks.isEmpty() -> Text(
                            text = state.error.orEmpty(),
                            color = Yam.Love,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        state.loaded && state.tracks.isEmpty() -> Text(
                            text = "История пуста",
                            color = Yam.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                }
            }
            if (state.tracks.isEmpty() && !state.loading && state.loaded) {
                item(key = "refresh") {
                    RefreshButton(
                        onClick = { viewModel.load(force = true) },
                        modifier = Modifier
                            .padding(horizontal = RowPadding)
                            .focusTarget(
                                key = HISTORY_REFRESH_KEY,
                                slot = slot,
                                coordinator = coordinator,
                                exitsLeft = true
                            )
                    )
                }
            } else {
                if (state.error != null && state.tracks.isNotEmpty()) {
                    item(key = "error") {
                        Text(
                            text = state.error.orEmpty(),
                            color = Yam.Love,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                }
                itemsIndexed(
                    state.tracks,
                    key = { index, track -> "$index:${track.id}" }
                ) { index, track ->
                    val key = historyTrackKey(index, track.id)
                    TrackListItem(
                        title = track.title,
                        artist = track.artist,
                        coverUri = track.coverUri,
                        onClick = { onTrackClick(track, state.tracks, key) },
                        modifier = Modifier
                            .padding(horizontal = RowPadding)
                            .focusTarget(
                                key = key,
                                slot = slot,
                                coordinator = coordinator,
                                exitsLeft = true
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun RefreshButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.03f),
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
        Row(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = Yam.Accent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = "Обновить",
                color = Yam.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
