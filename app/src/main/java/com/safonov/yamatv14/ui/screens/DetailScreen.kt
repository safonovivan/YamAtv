@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.focusable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.components.TrackListItem
import com.safonov.yamatv14.ui.detail.DetailTarget
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam

internal fun detailTrackKey(detailKey: String, index: Int, trackId: String): String =
    "detail:$detailKey:track:$index:$trackId"

/**
 * Якорь фокуса в шапке экрана плейлиста/альбома. Существует сразу, ещё до загрузки треков,
 * чтобы при входе на экран фокус не падал на сайдбар («Главная»), пока грузятся данные.
 */
internal fun detailTopKey(detailKey: String): String = "detail:$detailKey:top"

@Composable
fun DetailScreen(
    target: DetailTarget,
    tracks: List<Track>,
    loading: Boolean,
    error: String?,
    coordinator: FocusCoordinator,
    onTrackClick: (Track, String) -> Unit
) {
    val slot = "content:detail:${target.key}"
    val topKey = detailTopKey(target.key)
    val firstKey = tracks.firstOrNull()?.let { detailTrackKey(target.key, 0, it.id) }
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator, firstKey) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOfNotNull(firstKey),
            coordinator = coordinator,
            listState = listState
        )
    }
    LaunchedEffect(firstKey) {
        if (firstKey != null) coordinator.request(firstKey)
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
                        .focusable()
                ) {
                    Text(
                        text = target.title,
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = target.subtitle,
                        color = Yam.TextSecondary,
                        fontSize = 13.sp
                    )
                    if (error != null) {
                        Text(text = error, color = Yam.Love, fontSize = 13.sp)
                    } else if (loading) {
                        Text(text = "Загрузка…", color = Yam.TextSecondary, fontSize = 14.sp)
                    } else if (tracks.isEmpty()) {
                        Text(text = "Треков нет", color = Yam.TextSecondary, fontSize = 14.sp)
                    }
                }
            }
            itemsIndexed(tracks, key = { index, track -> "$index:${track.id}" }) { index, track ->
                val key = detailTrackKey(target.key, index, track.id)
                TrackListItem(
                    title = track.title,
                    artist = track.artist,
                    coverUri = track.coverUri,
                    onClick = { onTrackClick(track, key) },
                    modifier = Modifier
                        .padding(horizontal = RowPadding)
                        .focusTarget(
                            key = key,
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = true
                        )
                        .then(
                            // Up с первого трека не должен уводить фокус на невидимый якорь шапки.
                            if (index == 0) {
                                Modifier.focusProperties { up = FocusRequester.Cancel }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}
