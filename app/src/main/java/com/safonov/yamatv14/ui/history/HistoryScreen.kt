@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.tv.material3.ExperimentalTvMaterial3Api::class
)

package com.safonov.yamatv14.ui.history

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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

internal fun historyTrackKey(index: Int, trackId: String): String =
    if (index == 0) HISTORY_FIRST_KEY else "history:track:$index:$trackId"

/**
 * Экран «История»: локальная история воспроизведения (P10-01) — только треки,
 * которые играли в приложении под текущим аккаунтом, не больше лимита из «Настроек».
 * OK на треке → очередь = список истории и оверлей плеера.
 */
@Composable
fun HistoryScreen(
    coordinator: FocusCoordinator,
    uid: Long,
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

    LaunchedEffect(uid) { viewModel.load(uid) }

    LaunchedEffect(uid, state.loaded) {
        if (state.loaded) coordinator.request(HISTORY_FIRST_KEY)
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
                        text = AppSection.HISTORY.label,
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Треки, которые играли в приложении",
                        color = Yam.TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }
            if (state.loaded && state.tracks.isEmpty()) {
                item(key = "empty") {
                    val shape = RoundedCornerShape(12.dp)
                    Card(
                        onClick = { },
                        modifier = Modifier
                            .padding(horizontal = RowPadding)
                            .fillMaxWidth()
                            .height(52.dp)
                            .focusTarget(
                                key = HISTORY_FIRST_KEY,
                                slot = slot,
                                coordinator = coordinator,
                                exitsLeft = true
                            ),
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
                            Text(
                                text = "История пуста — здесь появятся прослушанные треки",
                                color = Yam.TextSecondary,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            } else {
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
