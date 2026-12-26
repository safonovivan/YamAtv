@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.model.WaveTuning
import com.safonov.yamatv14.ui.components.BigActionCard
import com.safonov.yamatv14.ui.components.DemoItem
import com.safonov.yamatv14.ui.components.DemoRow
import com.safonov.yamatv14.ui.components.DemoRowData
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.home.HomeUiState
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

internal const val HOME_ROW_LIMIT = 15

/** Полосы Главной: лайки, плейлисты, новинки (альбомы) и чарт. */
internal fun buildHomeRows(state: HomeUiState): List<DemoRowData> {
    val rows = mutableListOf<DemoRowData>()
    if (state.likedTracks.isNotEmpty()) {
        rows += DemoRowData(
            id = "likes",
            title = "Мне нравится",
            items = state.likedTracks.map { DemoItem(it.id, it.title, it.artist) }
        )
    }
    if (state.playlists.isNotEmpty()) {
        rows += DemoRowData(
            id = "playlists",
            title = "Мои плейлисты",
            items = state.playlists.map {
                DemoItem("${it.ownerUid}_${it.kind}", it.title, tracksLabel(it.trackCount))
            }
        )
    }
    if (state.newAlbums.isNotEmpty()) {
        rows += DemoRowData(
            id = "new",
            title = "Новинки",
            items = state.newAlbums.map {
                DemoItem("album_${it.id}", it.title, albumSubtitle(it.artist, it.year))
            }
        )
    }
    if (state.chartTracks.isNotEmpty()) {
        rows += DemoRowData(
            id = "hits",
            title = "Хиты",
            items = state.chartTracks.map { DemoItem(it.id, it.title, it.artist) }
        )
    }
    return rows
}

internal fun albumSubtitle(artist: String, year: Int?): String {
    val parts = buildList {
        if (artist.isNotBlank()) add(artist)
        if (year != null && year > 0) add(year.toString())
    }
    return parts.joinToString(" · ").ifBlank { "Альбом" }
}

internal fun tracksLabel(count: Int): String {
    val mod10 = count % 10
    val mod100 = count % 100
    val word = when {
        mod10 == 1 && mod100 != 11 -> "трек"
        mod10 in 2..4 && mod100 !in 12..14 -> "трека"
        else -> "треков"
    }
    return "$count $word"
}

@Composable
fun HomeScreen(
    coordinator: FocusCoordinator,
    account: AuthAccount?,
    accountError: String?,
    rows: List<DemoRowData>,
    waveTuning: WaveTuning,
    tuningError: String?,
    homeError: String?,
    onTuningChange: (WaveTuning) -> Unit,
    onOpenGenres: (originKey: String) -> Unit,
    onOpenAll: (rowId: String, originKey: String) -> Unit,
    onOpenItem: (rowId: String, item: DemoItem, originKey: String) -> Unit
) {
    val slot = "content:${AppSection.HOME.id}"
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf(AppSection.HOME.firstFocusKey, "home:genres"),
            coordinator = coordinator,
            listState = listState
        )
    }
    var waveDialogOpen by remember { mutableStateOf(false) }

    BackHandler(enabled = waveDialogOpen) {
        waveDialogOpen = false
        val immediate = coordinator.focusNow(AppSection.HOME.firstFocusKey)
        if (!immediate) coordinator.request(AppSection.HOME.firstFocusKey)
    }

    val headerSubtitle = when {
        account != null -> "${account.login} · ${
            when {
                !account.plusKnown -> "Статус подписки неизвестен"
                account.hasPlus -> "Яндекс Плюс активен"
                else -> "Нет активной подписки Яндекс Плюс"
            }
        }"
        accountError != null -> accountError
        else -> "Данные аккаунта загружаются…"
    }
    val waveSubtitle = waveTuning.summary?.let { "Настройки: $it" }
        ?: "Персональный поток по выбранным настройкам"

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Верхний блок: заголовок + аккаунт + «Моя волна» + «Жанры».
                item(key = "top") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "Главная",
                                color = Yam.TextPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = headerSubtitle,
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                            if (homeError != null) {
                                Text(
                                    text = "Не удалось загрузить данные: $homeError",
                                    color = Yam.Love,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = RowPadding),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            BigActionCard(
                                title = "Моя волна",
                                subtitle = waveSubtitle,
                                icon = Icons.Rounded.Waves,
                                onClick = { waveDialogOpen = true },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusTarget(
                                        key = AppSection.HOME.firstFocusKey,
                                        slot = slot,
                                        coordinator = coordinator,
                                        exitsLeft = true
                                    )
                            )
                            BigActionCard(
                                title = "Жанры",
                                subtitle = "Рок, поп, рэп, электроника и другие",
                                icon = Icons.Rounded.GridView,
                                onClick = { onOpenGenres("home:genres") },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusTarget(
                                        key = "home:genres",
                                        slot = slot,
                                        coordinator = coordinator
                                    )
                            )
                        }
                    }
                }

                items(rows, key = { it.id }) { row ->
                    DemoRow(
                        title = row.title,
                        items = row.items.take(HOME_ROW_LIMIT),
                        rowKey = "home:row:${row.id}",
                        slot = slot,
                        coordinator = coordinator,
                        onSeeAll = { onOpenAll(row.id, "home:row:${row.id}:all") },
                        onItemClick = { item ->
                            onOpenItem(row.id, item, "home:row:${row.id}:${item.id}")
                        }
                    )
                }
            }
        }
        if (waveDialogOpen) {
            WaveTuningDialog(
                tuning = waveTuning,
                error = tuningError,
                coordinator = coordinator,
                onTuningChange = onTuningChange
            )
        }
    }
}
