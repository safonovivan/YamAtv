@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.player.RepeatMode
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.RowAnchorBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

/** Префикс focusKey карточек очереди на экране плеера (`player:queue:<index>`). */
internal const val PLAYER_QUEUE_KEY_PREFIX = "player:queue:"

/** Якорная колонка ленты очереди: 3-я видимая (0-based 2), как у полос Главной. */
internal const val QUEUE_ANCHOR_COLUMN_INDEX = 2
private val QUEUE_CARD_WIDTH = 190.dp
private val QUEUE_CARD_SPACING = 12.dp
private val QUEUE_ROW_PADDING = 24.dp

/**
 * Номер первого видимого элемента ленты очереди, при котором текущий трек стоит в якорной
 * 3-й колонке (если слева есть хотя бы 2 трека; у начала — 0, без сдвига).
 */
internal fun queueScrollTarget(
    currentIndex: Int,
    anchorColumnIndex: Int = QUEUE_ANCHOR_COLUMN_INDEX
): Int = (currentIndex - anchorColumnIndex).coerceAtLeast(0)

/**
 * Экран плеера в эталонном виде YamAtv14: обложка 260 dp слева от трека и исполнителя,
 * фон-обложка с размытием, горизонтальная лента очереди с обложками, круглые кнопки
 * с белыми иконками и акцентной заливкой в фокусе. Навигация и пульт — наша логика (R-043):
 * ключи focusTarget и порядок обхода задаёт `overlayControlKeys` в AppRoot.
 */
@Composable
fun PlayerOverlay(
    coordinator: FocusCoordinator,
    currentTrack: Track? = null,
    queue: List<Track> = emptyList(),
    currentIndex: Int = 0,
    liked: Boolean = false,
    likeError: String? = null,
    notice: String? = null,
    playerError: String? = null,
    showWaveSettings: Boolean = false,
    showRepeatShuffle: Boolean = false,
    isPlaying: Boolean = false,
    isBuffering: Boolean = false,
    positionMs: Long = 0L,
    durationMs: Long = 0L,
    repeatMode: RepeatMode = RepeatMode.OFF,
    shuffleEnabled: Boolean = false,
    /** Источник очереди для строки статуса: «Моя волна», «Жанры: Рок», «Плейлист «…»» и т.п. */
    source: String? = null,
    /** Фон-обложка как в эталоне (по умолчанию включена; переключатель — в P6-02). */
    backgroundEnabled: Boolean = true,
    onTogglePlayPause: () -> Unit = {},
    onToggleLike: () -> Unit = {},
    onPrev: () -> Unit = {},
    onNext: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onOpenWaveSettings: () -> Unit = {},
    onSelectQueue: (Int) -> Unit = {}
) {
    val slot = "overlay:player"
    val queueState = rememberLazyListState()
    val hasQueue = currentTrack != null && queue.isNotEmpty()
    val density = LocalDensity.current
    val queueMarginPx = with(density) { QUEUE_ROW_PADDING.toPx() }
    val queueAnchorPx = with(density) {
        (QUEUE_ROW_PADDING + (QUEUE_CARD_WIDTH + QUEUE_CARD_SPACING) * QUEUE_ANCHOR_COLUMN_INDEX).toPx()
    }
    val queueSpec = remember(queueMarginPx, queueAnchorPx) {
        RowAnchorBringIntoViewSpec(queueMarginPx, queueAnchorPx)
    }
    LaunchedEffect(currentIndex) {
        if (hasQueue && currentIndex in queue.indices) {
            // Вариант B (P8-01): текущий трек — в якорной 3-й колонке, если слева есть 2 трека.
            queueState.scrollToItem(queueScrollTarget(currentIndex))
        }
    }

    Box(Modifier.fillMaxSize().background(Yam.Background)) {
        // Фон-обложка как в эталоне: размытие 50 dp, прозрачность 0.5 и затемняющий градиент.
        if (currentTrack != null && backgroundEnabled && currentTrack.coverUri != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(currentTrack.coverUri)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(50.dp)
                    .graphicsLayer { alpha = 0.5f }
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x33000000), Color(0x99000000))
                        )
                    )
            )
        }

        Column(Modifier.fillMaxSize().padding(vertical = 28.dp)) {
            val status = when {
                currentTrack == null -> null
                isBuffering -> "ЗАГРУЗКА…"
                isPlaying -> "СЕЙЧАС ИГРАЕТ"
                else -> "ПАУЗА"
            }
            if (status != null) {
                val statusText = if (source.isNullOrBlank()) status else "$status · $source"
                Text(
                    text = statusText,
                    color = Yam.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }

            if (currentTrack != null) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 40.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Cover(
                        uri = currentTrack.coverUri,
                        modifier = Modifier
                            .size(260.dp)
                            .clip(RoundedCornerShape(20.dp))
                    )
                    Spacer(Modifier.width(34.dp))
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = currentTrack.title,
                            color = Yam.TextPrimary,
                            fontSize = 30.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = currentTrack.artist,
                            color = Yam.TextSecondary,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        if (likeError != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = likeError,
                                color = Yam.Love,
                                fontSize = 13.sp
                            )
                        }
                        if (notice != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = notice,
                                color = Yam.Love,
                                fontSize = 13.sp
                            )
                        }
                        if (playerError != null) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = playerError,
                                color = Yam.Love,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(22.dp))
                        ProgressIndicator(positionMs = positionMs, durationMs = durationMs)
                        Spacer(Modifier.height(18.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            PlayerRoundButton(
                                icon = Icons.Rounded.SkipPrevious,
                                description = "Previous",
                                key = "player:prev",
                                slot = slot,
                                coordinator = coordinator,
                                size = 58,
                                onClick = onPrev
                            )
                            Spacer(Modifier.width(18.dp))
                            Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                                PlayerRoundButton(
                                    icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    description = "Play/Pause",
                                    key = AppSection.PLAYER.firstFocusKey,
                                    slot = slot,
                                    coordinator = coordinator,
                                    size = 78,
                                    onClick = onTogglePlayPause,
                                    focusedScale = 1f
                                )
                                if (isBuffering) {
                                    CircularProgressIndicator(
                                        color = Yam.Accent,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(92.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(18.dp))
                            PlayerRoundButton(
                                icon = Icons.Rounded.SkipNext,
                                description = "Next",
                                key = "player:next",
                                slot = slot,
                                coordinator = coordinator,
                                size = 58,
                                onClick = onNext
                            )
                            Spacer(Modifier.width(18.dp))
                            PlayerRoundButton(
                                icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                description = if (liked) "Убрать лайк" else "Поставить лайк",
                                key = "player:like",
                                slot = slot,
                                coordinator = coordinator,
                                size = 58,
                                onClick = onToggleLike
                            )
                            if (showRepeatShuffle) {
                                Spacer(Modifier.width(18.dp))
                                PlayerRoundButton(
                                    icon = if (repeatMode == RepeatMode.ONE) {
                                        Icons.Rounded.RepeatOne
                                    } else {
                                        Icons.Rounded.Repeat
                                    },
                                    description = "Повтор: ${repeatMode.label}",
                                    key = "player:repeat",
                                    slot = slot,
                                    coordinator = coordinator,
                                    size = 58,
                                    onClick = onCycleRepeat,
                                    active = repeatMode != RepeatMode.OFF
                                )
                                Spacer(Modifier.width(18.dp))
                                PlayerRoundButton(
                                    icon = Icons.Rounded.Shuffle,
                                    description = if (shuffleEnabled) "Перемешивание: вкл" else "Перемешивание: выкл",
                                    key = "player:shuffle",
                                    slot = slot,
                                    coordinator = coordinator,
                                    size = 58,
                                    onClick = onToggleShuffle,
                                    active = shuffleEnabled
                                )
                            }
                            if (showWaveSettings) {
                                Spacer(Modifier.width(18.dp))
                                PlayerPillButton(
                                    text = "Настройки волны",
                                    key = "player:waveSettings",
                                    slot = slot,
                                    coordinator = coordinator,
                                    onClick = onOpenWaveSettings
                                )
                            }
                        }
                    }
                }
            } else {
                Column(Modifier.padding(horizontal = 40.dp)) {
                    Text(
                        text = "Плеер",
                        color = Yam.TextPrimary,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Нет активного трека — выберите трек или запустите Волну",
                        color = Yam.TextSecondary,
                        fontSize = 14.sp
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.padding(horizontal = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PlayerRoundButton(
                        icon = Icons.Rounded.SkipPrevious,
                        description = "Previous",
                        key = "player:prev",
                        slot = slot,
                        coordinator = coordinator,
                        size = 58,
                        onClick = onPrev
                    )
                    Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                        PlayerRoundButton(
                            icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            description = "Play/Pause",
                            key = AppSection.PLAYER.firstFocusKey,
                            slot = slot,
                            coordinator = coordinator,
                            size = 78,
                            onClick = onTogglePlayPause,
                            focusedScale = 1f
                        )
                        if (isBuffering) {
                            CircularProgressIndicator(
                                color = Yam.Accent,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(92.dp)
                            )
                        }
                    }
                    PlayerRoundButton(
                        icon = Icons.Rounded.SkipNext,
                        description = "Next",
                        key = "player:next",
                        slot = slot,
                        coordinator = coordinator,
                        size = 58,
                        onClick = onNext
                    )
                }
            }

            if (hasQueue) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Очередь: ${tracksLabel(queue.size)}",
                    color = Yam.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(LocalBringIntoViewSpec provides queueSpec) {
                    LazyRow(
                        state = queueState,
                        modifier = Modifier.fillMaxWidth().height(112.dp),
                        contentPadding = PaddingValues(horizontal = QUEUE_ROW_PADDING),
                        horizontalArrangement = Arrangement.spacedBy(QUEUE_CARD_SPACING)
                    ) {
                        itemsIndexed(queue, key = { index, item -> "$index:${item.id}" }) { index, item ->
                            QueueCard(
                                track = item,
                                selected = index == currentIndex,
                                onClick = { onSelectQueue(index) },
                                modifier = Modifier.focusTarget(
                                    key = "$PLAYER_QUEUE_KEY_PREFIX$index",
                                    slot = slot,
                                    coordinator = coordinator
                                )
                            )
                        }
                    }
                }
            } else {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Back — закрыть плеер",
                    color = Yam.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
        }
    }
}

/** Обложка как в эталоне: AsyncImage с crossfade, заглушка — цвет поверхности. */
@Composable
private fun Cover(uri: String?, modifier: Modifier = Modifier) {
    Box(modifier.background(Yam.SurfaceHigh)) {
        if (uri != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(uri)
                    .crossfade(true)
                    .size(480)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Прогресс-бар и время трека как в эталоне; только индикатор, не фокусируется и не перематывает. */
@Composable
private fun ProgressIndicator(positionMs: Long, durationMs: Long) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = formatPlayerTime(positionMs),
                color = Yam.TextSecondary,
                fontSize = 12.sp
            )
            Text(
                text = formatPlayerTime(durationMs),
                color = Yam.TextSecondary,
                fontSize = 12.sp
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(30.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction(positionMs, durationMs))
                    .height(4.dp)
                    .background(Color.White, RoundedCornerShape(4.dp))
            )
        }
    }
}

/** Карточка ленты очереди как в эталоне: 190×108 dp, обложка 64 dp, название и исполнитель. */
@Composable
private fun QueueCard(
    track: Track,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Card(
        onClick = onClick,
        modifier = modifier.width(QUEUE_CARD_WIDTH).height(108.dp),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = if (selected) Yam.Accent.copy(alpha = 0.13f) else Yam.Surface,
            focusedContainerColor = if (selected) Yam.Accent.copy(alpha = 0.24f) else Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(
                    1.dp,
                    if (selected) Yam.Accent.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.06f)
                ),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Cover(
                uri = track.coverUri,
                modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = if (selected) Yam.Accent else Yam.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = Yam.TextSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Доля прогресса трека для индикатора (0..1); только отображение, без перемотки. */
internal fun progressFraction(positionMs: Long, durationMs: Long): Float {
    if (durationMs <= 0L) return 0f
    return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
}

internal fun formatPlayerTime(ms: Long): String {
    val totalSeconds = ms.coerceAtLeast(0L) / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    val two = { value: Long -> value.toString().padStart(2, '0') }
    return if (hours > 0L) {
        "$hours:${two(minutes)}:${two(seconds)}"
    } else {
        "$minutes:${two(seconds)}"
    }
}

/** Круглая кнопка как в эталоне: белая иконка, акцентная заливка в фокусе, масштаб 1.08. */
@Composable
private fun PlayerRoundButton(
    icon: ImageVector,
    description: String,
    key: String,
    slot: String,
    coordinator: FocusCoordinator,
    size: Int,
    onClick: () -> Unit = {},
    active: Boolean = false,
    focusedScale: Float = 1.08f
) {
    val shape = CircleShape
    var focused by remember { mutableStateOf(false) }
    // P9-05: включённый параметр в фокусе — чёрная иконка на акцентной заливке,
    // без фокуса — акцентная на тёмной; выключенный всегда белый.
    val tint = when {
        active && focused -> Color.Black
        active -> Yam.Accent
        else -> Color.White
    }
    Card(
        onClick = onClick,
        modifier = Modifier
            .size(size.dp)
            .onFocusChanged { focused = it.isFocused }
            .focusTarget(key = key, slot = slot, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.Accent
        ),
        scale = CardDefaults.scale(focusedScale = focusedScale),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = tint,
                modifier = Modifier.size((size * 0.42f).dp)
            )
        }
    }
}

/** Кнопка «Настройки волны» в стиле WaveChip эталона. */
@Composable
private fun PlayerPillButton(
    text: String,
    key: String,
    slot: String,
    coordinator: FocusCoordinator,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .height(44.dp)
            .focusTarget(key = key, slot = slot, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = Yam.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = TextStyle(
                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                ),
                maxLines = 1
            )
        }
    }
}
