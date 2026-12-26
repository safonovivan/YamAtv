@file:OptIn(androidx.tv.material3.ExperimentalTvMaterial3Api::class)

package com.safonov.yamatv14.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun PlayerOverlay(
    coordinator: FocusCoordinator,
    currentTrack: Track? = null,
    queueSize: Int = 0,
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
    onOpenWaveSettings: () -> Unit = {}
) {
    val slot = "overlay:player"

    Box(
        modifier = Modifier.fillMaxSize().background(Yam.Background),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (currentTrack != null) {
                Text(
                    text = currentTrack.title,
                    color = Yam.TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = currentTrack.artist,
                    color = Yam.TextSecondary,
                    fontSize = 16.sp
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = progressLabel(positionMs, durationMs),
                    color = Yam.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(6.dp))
                val status = when {
                    isBuffering -> "Загрузка…"
                    !isPlaying -> "Пауза"
                    else -> null
                }
                val queueLine = "Очередь: ${tracksLabel(queueSize)}" +
                    if (status != null) " · $status" else ""
                Text(
                    text = queueLine,
                    color = Yam.TextSecondary,
                    fontSize = 13.sp
                )
            } else {
                Text(
                    text = "Плеер",
                    color = Yam.TextPrimary,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Нет активного трека — выберите трек или запустите Волну",
                    color = Yam.TextSecondary,
                    fontSize = 14.sp
                )
            }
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
            Spacer(Modifier.height(28.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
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
                PlayerRoundButton(
                    icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    description = "Play/Pause",
                    key = AppSection.PLAYER.firstFocusKey,
                    slot = slot,
                    coordinator = coordinator,
                    size = 84,
                    onClick = onTogglePlayPause
                )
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
            Spacer(Modifier.height(28.dp))
            Text(
                text = "Back — закрыть плеер",
                color = Yam.TextSecondary,
                fontSize = 13.sp
            )
        }
    }
}

/** Текущая позиция и длительность (только индикатор, без перемотки). */
internal fun progressLabel(positionMs: Long, durationMs: Long): String =
    if (durationMs > 0L) {
        "${formatPlayerTime(positionMs)} / ${formatPlayerTime(durationMs)}"
    } else {
        formatPlayerTime(positionMs)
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
