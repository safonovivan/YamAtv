package com.safonov.yamatv14.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.safonov.yamatv14.data.lyrics.LyricLine
import com.safonov.yamatv14.data.lyrics.activeLyricIndex
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.theme.Yam
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Полноэкранный режим «Текст» (P14-01): синхронный LRC — активная строка подсвечена и
 * держится в центре экрана, список плавно едет за ней. Открывается только по кнопке «Текст»
 * в ряду плеера слева от Prev; Back закрывает (обрабатывает AppRoot). Пока экран открыт,
 * пульт не двигает фокус и не нажимает кнопки под ним (handleDpad гасит стрелки).
 */
@Composable
fun LyricsScreen(
    track: Track?,
    lines: List<LyricLine>,
    positionMs: Long,
    isPlaying: Boolean,
    loading: Boolean
) {
    // Позиция плеера приходит каждые 500 мс; между тиками доводим её сами каждые 100 мс,
    // чтобы подсветка совпадала с воспроизведением (±0,3 с) и строки переключались вовремя.
    var nowElapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying, positionMs) {
        nowElapsed = SystemClock.elapsedRealtime()
        while (isPlaying) {
            delay(100)
            nowElapsed = SystemClock.elapsedRealtime()
        }
    }
    val baseAt = remember(positionMs) { SystemClock.elapsedRealtime() }
    val currentPositionMs = if (isPlaying) {
        positionMs + (nowElapsed - baseAt).coerceAtLeast(0L)
    } else {
        positionMs
    }
    key(track?.id, lines) {
        LyricsContent(
            track = track,
            lines = lines,
            loading = loading,
            activeIndex = activeLyricIndex(lines, currentPositionMs)
        )
    }
}

@Composable
private fun LyricsContent(
    track: Track?,
    lines: List<LyricLine>,
    loading: Boolean,
    activeIndex: Int
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val lineHeightPx = with(density) { 64.dp.roundToPx() }
    var centeredOnce by remember { mutableStateOf(false) }
    LaunchedEffect(activeIndex) {
        if (activeIndex < 0) return@LaunchedEffect
        if (!centeredOnce) {
            val viewport = snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
            listState.scrollToItem(activeIndex, -((viewport - lineHeightPx) / 2).coerceAtLeast(0))
            centeredOnce = true
        } else {
            val viewport = listState.layoutInfo.viewportSize.height
            if (viewport > 0) {
                listState.animateScrollToItem(
                    activeIndex,
                    -((viewport - lineHeightPx) / 2).coerceAtLeast(0)
                )
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Yam.Background)) {
        if (track?.coverUri != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(track.coverUri)
                    .crossfade(true)
                    .build(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(50.dp)
                    .graphicsLayer { alpha = 0.35f }
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0x66000000), Color(0xDD000000))
                        )
                    )
            )
        }
        Column(Modifier.fillMaxSize().padding(vertical = 28.dp)) {
            val caption = if (track == null) {
                "ТЕКСТ"
            } else {
                "ТЕКСТ · ${track.title} — ${track.artist}"
            }
            Text(
                text = caption,
                color = Yam.Accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 40.dp)
            )
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(top = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (loading && lines.isEmpty()) {
                    CircularProgressIndicator(color = Yam.Accent)
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 40.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        itemsIndexed(
                            lines,
                            key = { index, line -> "$index:${line.timeMs}" }
                        ) { index, line ->
                            val active = index == activeIndex
                            Text(
                                text = line.text,
                                color = if (active) Yam.Accent else Yam.TextSecondary,
                                fontSize = if (active) 26.sp else 20.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
            Text(
                text = "Back — назад",
                color = Yam.TextSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 40.dp)
            )
        }
    }
}
