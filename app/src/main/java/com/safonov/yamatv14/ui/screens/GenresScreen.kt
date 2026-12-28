@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.model.Genre
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

internal const val GENRES_TOP_KEY = "genres:top"
internal const val GENRES_RETRY_KEY = "genres:retry"
internal const val GENRES_FIRST_KEY = "genres:first"

private sealed interface GenreGridItem {
    data class Header(val title: String) : GenreGridItem
    data class Item(val genre: Genre, val firstColumn: Boolean, val focusKey: String) : GenreGridItem
}

private const val GRID_COLUMNS = 2

private fun genreFocusKey(isFirst: Boolean, genre: Genre): String =
    if (isFirst) GENRES_FIRST_KEY else "genres:${genre.id}"

/**
 * «Жанры» — сетка карточек с заголовками групп, как в эталоне YamAtv14.
 * Данные — реальные `GET /genres?lang=ru`; OK на жанре запускает ротор-сессию и открывает
 * поток в оверлее плеера-заглушки (звук — P5). Якорь в шапке держит фокус, пока идёт загрузка.
 */
@Composable
fun GenresScreen(
    coordinator: FocusCoordinator,
    onGenreStarted: (List<Track>, String, String) -> Unit,
    viewModel: GenresViewModel = viewModel()
) {
    val slot = "content:${AppSection.GENRES.id}"
    val state by viewModel.state.collectAsStateWithLifecycle()
    val groups = remember(state.groups) {
        state.groups.mapNotNull { group ->
            val items = group.genres.filterNot { it.title.trim().equals("Микс", ignoreCase = true) }
            if (items.isEmpty()) null else group.copy(genres = items)
        }
    }
    val flatItems = remember(groups) {
        if (groups.isEmpty()) {
            emptyList()
        } else {
            buildList {
                var column = 0
                groups.first().genres.drop(GRID_COLUMNS).forEach { genre ->
                    add(GenreGridItem.Item(genre, firstColumn = column == 0, focusKey = "genres:${genre.id}"))
                    column = (column + 1) % GRID_COLUMNS
                }
                groups.drop(1).forEach { group ->
                    add(GenreGridItem.Header(group.title))
                    column = 0
                    group.genres.forEach { genre ->
                        add(GenreGridItem.Item(genre, firstColumn = column == 0, focusKey = "genres:${genre.id}"))
                        column = (column + 1) % GRID_COLUMNS
                    }
                }
            }
        }
    }
    val gridState = rememberLazyGridState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val firstGroup = groups.firstOrNull()
    val topGenres = firstGroup?.genres?.take(GRID_COLUMNS).orEmpty()
    val topKeys = remember(topGenres) {
        topGenres.mapIndexed { index, genre -> genreFocusKey(index == 0, genre) }.toSet()
    }
    val bringSpec = remember(marginPx, gridState, coordinator, topKeys) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = topKeys,
            coordinator = coordinator,
            gridState = gridState
        )
    }
    var sawLoading by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.load() }

    LaunchedEffect(state.loading, state.loaded, groups.size) {
        if (state.loading) {
            sawLoading = true
            return@LaunchedEffect
        }
        if (sawLoading && state.loaded) {
            sawLoading = false
            if (groups.isNotEmpty()) {
                coordinator.request(GENRES_FIRST_KEY)
            } else {
                coordinator.request(GENRES_RETRY_KEY)
            }
        }
    }

    fun startGenre(genre: Genre, focusKey: String) {
        viewModel.startGenre(genre) { tracks ->
            if (tracks.isNotEmpty()) onGenreStarted(tracks, focusKey, genre.title)
        }
    }

    if (groups.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = 24.dp, bottom = 28.dp)
        ) {
            Column(Modifier.padding(horizontal = RowPadding)) {
                GenresHeader(
                    modifier = Modifier
                        .focusTarget(
                            key = GENRES_TOP_KEY,
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = true
                        )
                        .focusable()
                )
                Spacer(Modifier.height(10.dp))
                when {
                    state.loading -> Text(
                        text = "Загрузка…",
                        color = Yam.TextSecondary,
                        fontSize = 14.sp
                    )
                    state.error != null -> Text(
                        text = state.error.orEmpty(),
                        color = Yam.Love,
                        fontSize = 14.sp
                    )
                    state.loaded -> Text(
                        text = "Жанры не загрузились",
                        color = Yam.TextSecondary,
                        fontSize = 14.sp
                    )
                }
            }
            if (!state.loading && state.loaded) {
                Spacer(Modifier.height(14.dp))
                RetryButton(
                    onClick = { viewModel.load(force = true) },
                    modifier = Modifier
                        .padding(horizontal = RowPadding)
                        .focusTarget(
                            key = GENRES_RETRY_KEY,
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = true
                        )
                        .focusProperties { up = FocusRequester.Cancel }
                )
            }
        }
        return
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(GRID_COLUMNS),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = RowPadding,
                end = RowPadding,
                top = 24.dp,
                bottom = 28.dp
            ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Верхний блок: заголовок экрана + первая группа + первый ряд жанров.
            item(key = "top", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth()) {
                    GenresHeader(
                        modifier = Modifier
                            .focusTarget(
                                key = GENRES_TOP_KEY,
                                slot = slot,
                                coordinator = coordinator,
                                exitsLeft = true
                            )
                            .focusable()
                    )
                    if (state.startingGenreId != null) {
                        Text(
                            text = "Запускаю поток…",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    if (state.flowError != null) {
                        Text(
                            text = state.flowError.orEmpty(),
                            color = Yam.Love,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    Text(
                        text = firstGroup?.title.orEmpty(),
                        color = Yam.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 18.dp, bottom = 4.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        topGenres.forEachIndexed { index, genre ->
                            val focusKey = genreFocusKey(index == 0, genre)
                            GenreCard(
                                title = genre.title,
                                onClick = { startGenre(genre, focusKey) },
                                modifier = Modifier
                                    .weight(1f)
                                    .focusTarget(
                                        key = focusKey,
                                        slot = slot,
                                        coordinator = coordinator,
                                        exitsLeft = index == 0
                                    )
                                    // Up с первого ряда не должен уводить на невидимый якорь шапки.
                                    .focusProperties { up = FocusRequester.Cancel }
                            )
                        }
                    }
                }
            }
            itemsIndexed(
                items = flatItems,
                key = { _, item ->
                    when (item) {
                        is GenreGridItem.Header -> "header_${item.title}"
                        is GenreGridItem.Item -> "genre_${item.focusKey}"
                    }
                },
                span = { _, item ->
                    when (item) {
                        is GenreGridItem.Header -> GridItemSpan(maxLineSpan)
                        is GenreGridItem.Item -> GridItemSpan(1)
                    }
                }
            ) { _, item ->
                when (item) {
                    is GenreGridItem.Header -> Text(
                        text = item.title,
                        color = Yam.TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp)
                    )
                    is GenreGridItem.Item -> GenreCard(
                        title = item.genre.title,
                        onClick = { startGenre(item.genre, item.focusKey) },
                        modifier = Modifier.focusTarget(
                            key = item.focusKey,
                            slot = slot,
                            coordinator = coordinator,
                            exitsLeft = item.firstColumn
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun GenresHeader(modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            text = "Жанры",
            color = Yam.TextPrimary,
            fontSize = 30.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Выберите жанр — запустится станция из него",
            color = Yam.TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun RetryButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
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
                text = "Повторить",
                color = Yam.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun GenreCard(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isFocused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(84.dp)
            .onFocusChanged { isFocused = it.isFocused },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.Accent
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
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = title,
                color = if (isFocused) Color.Black else Yam.TextPrimary,
                fontSize = 18.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
