@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.player.RepeatMode
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

/** Префикс focusKey карточек очереди на экране плеера (`player:queue:<index>`). */
internal const val PLAYER_QUEUE_KEY_PREFIX = "player:queue:"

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
    LaunchedEffect(currentIndex) {
        if (hasQueue && currentIndex in queue.indices) {
            queueState.scrollToItem(currentIndex)
        }
    }

    Box(Modifier.fillMaxSize().background(Yam.Background)) {
        Column(Modifier.fillMaxSize().padding(top = 16.dp, bottom = 12.dp)) {
            val status = when {
                currentTrack == null -> null
                isBuffering -> "ЗАГРУЗКА…"
                isPlaying -> "СЕЙЧАС ИГРАЕТ"
                else -> "ПАУЗА"
            }
            if (status != null) {
                Text(
                    text = status,
                    color = Yam.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
                Spacer(Modifier.height(6.dp))
            }
            if (currentTrack != null) {
                Column(Modifier.padding(horizontal = 40.dp)) {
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
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    ProgressIndicator(positionMs = positionMs, durationMs = durationMs)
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
            }
            if (likeError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = likeError,
                    color = Yam.Love,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
            if (notice != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = notice,
                    color = Yam.Love,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
            if (playerError != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = playerError,
                    color = Yam.Love,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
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
                    size = 64,
                    onClick = onPrev
                )
                Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
                    PlayerRoundButton(
                        icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        description = "Play/Pause",
                        key = AppSection.PLAYER.firstFocusKey,
                        slot = slot,
                        coordinator = coordinator,
                        size = 84,
                        onClick = onTogglePlayPause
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
                    size = 64,
                    onClick = onNext
                )
                if (currentTrack != null) {
                    PlayerRoundButton(
                        icon = if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        description = if (liked) "Убрать лайк" else "Поставить лайк",
                        key = "player:like",
                        slot = slot,
                        coordinator = coordinator,
                        size = 64,
                        onClick = onToggleLike,
                        tint = if (liked) Yam.Love else Yam.TextPrimary
                    )
                }
                if (currentTrack != null && showRepeatShuffle) {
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
                        size = 64,
                        onClick = onCycleRepeat,
                        tint = if (repeatMode != RepeatMode.OFF) Yam.Accent else Yam.TextPrimary
                    )
                    PlayerRoundButton(
                        icon = Icons.Rounded.Shuffle,
                        description = if (shuffleEnabled) "Перемешивание: вкл" else "Перемешивание: выкл",
                        key = "player:shuffle",
                        slot = slot,
                        coordinator = coordinator,
                        size = 64,
                        onClick = onToggleShuffle,
                        tint = if (shuffleEnabled) Yam.Accent else Yam.TextPrimary
                    )
                }
                if (showWaveSettings) {
                    PlayerPillButton(
                        text = "Настройки волны",
                        key = "player:waveSettings",
                        slot = slot,
                        coordinator = coordinator,
                        onClick = onOpenWaveSettings
                    )
                }
            }
            if (hasQueue) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Очередь: ${tracksLabel(queue.size)}",
                    color = Yam.TextSecondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
                Spacer(Modifier.height(6.dp))
                LazyRow(
                    state = queueState,
                    modifier = Modifier.fillMaxWidth().height(112.dp),
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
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
            } else {
                Spacer(Modifier.weight(1f))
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

/** Прогресс-бар и время трека: только индикатор, не фокусируется и не перематывает. */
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
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(Color.White.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction(positionMs, durationMs))
                    .height(6.dp)
                    .background(Yam.Accent, RoundedCornerShape(4.dp))
            )
        }
    }
}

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
        modifier = modifier.width(190.dp).height(108.dp),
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
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Yam.Accent.copy(alpha = 0.30f), Yam.SurfaceHigh)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = track.title.take(1),
                    color = Yam.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.width(8.dp))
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

@Composable
private fun PlayerRoundButton(
    icon: ImageVector,
    description: String,
    key: String,
    slot: String,
    coordinator: FocusCoordinator,
    size: Int,
    onClick: () -> Unit = {},
    tint: Color = Yam.TextPrimary
) {
    val shape = CircleShape
    Card(
        onClick = onClick,
        modifier = Modifier
            .size(size.dp)
            .focusTarget(key = key, slot = slot, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.Accent
        ),
        scale = CardDefaults.scale(focusedScale = 1.08f),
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

@Composable
private fun PlayerPillButton(
    text: String,
    key: String,
    slot: String,
    coordinator: FocusCoordinator,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .height(56.dp)
            .focusTarget(key = key, slot = slot, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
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
        Box(
            modifier = Modifier.fillMaxHeight().padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                color = Yam.TextPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
