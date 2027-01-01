@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.safonov.yamatv14.data.lyrics.KaraokePhase
import com.safonov.yamatv14.data.lyrics.KaraokeStage
import com.safonov.yamatv14.data.lyrics.LyricLine
import com.safonov.yamatv14.data.lyrics.karaokeStage
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.components.CoverBackdrop
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.RowAnchorBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.theme.Yam
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

/** P14-02: префикс focusKey карточек очереди на экране караоке (`lyrics:queue:<index>`). */
internal const val LYRICS_QUEUE_KEY_PREFIX = "lyrics:queue:"
private const val LYRICS_SLOT = "overlay:lyrics"

/** P14-04: длительность прокрутки строк при смене — плавно и быстро (референс — Кинопоиск). */
private const val KARAOKE_SCROLL_MS = 280
/** P14-04: у всех строк один размер и жирность; активная отличается только цветом. */
private val KARAOKE_LINE_FONT = 36.sp
private val KARAOKE_LINE_HEIGHT = 44.sp
private val KARAOKE_LINE_SPACING = 40.dp
/** Верхний отступ окна строк в блоке караоке (активная строка — наверху окна). */
private val KARAOKE_LINE_ANCHOR_TOP = 44.dp
/** Высота окна строк: ровно 3 строки (активная + 2 приглушённые ниже), лишние обрезаются. */
private val KARAOKE_LINE_WINDOW = 212.dp
/** Яркость приглушённых строк (белый с альфой ~0.36), как в референсе. */
private const val KARAOKE_LINE_DIM_ALPHA = 0.36f

/**
 * Полноэкранное караоке (P14-02/P14-03/P14-04): фон как у экрана плеера (размытая обложка +
 * затемнение), блок караоке по центру экрана по высоте, внизу — лента очереди с фокусом и
 * переключением трека. Фазы: интро (3 закрашенных круга волной + 2 «растворённые» строки —
 * первые две строки текста) → отсчёт 3-2-1 (цифры плавно появляются и растворяются; отсчёт
 * заканчивается за 1 с до первой строки) → пауза 1 с → строки строго по таймингу (P14-04,
 * референс — Кинопоиск): все строки одного размера и жирности, активная — белая, две
 * следующие — приглушённые; при смене строки список плавно и быстро прокручивается вверх:
 * пропетая строка уходит за верхнюю границу окна и исчезает, следующая поднимается на её
 * место. На паузе всё стоит. Back закрывает экран (обрабатывает AppRoot); пока экран открыт,
 * пульт ходит только по очереди.
 */
@Composable
fun LyricsScreen(
    track: Track?,
    lines: List<LyricLine>,
    positionMs: Long,
    isPlaying: Boolean,
    loading: Boolean,
    queue: List<Track>,
    currentIndex: Int,
    coordinator: FocusCoordinator,
    onSelectQueue: (Int) -> Unit
) {
    // Позиция плеера приходит каждые 500 мс; между тиками доводим её сами каждые 33 мс
    // (≈30 кадров/с — плавные цифры отсчёта и смена строк), чтобы всё шло по позиции трека;
    // на паузе всё стоит.
    var nowElapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isPlaying, positionMs) {
        nowElapsed = SystemClock.elapsedRealtime()
        while (isPlaying) {
            delay(33)
            nowElapsed = SystemClock.elapsedRealtime()
        }
    }
    val baseAt = remember(positionMs) { SystemClock.elapsedRealtime() }
    val currentPositionMs = if (isPlaying) {
        positionMs + (nowElapsed - baseAt).coerceAtLeast(0L)
    } else {
        positionMs
    }
    val stage = karaokeStage(lines, currentPositionMs)

    // Экран открылся — фокус на текущий трек очереди, чтобы пульт сразу управлял лентой.
    LaunchedEffect(Unit) {
        if (queue.isNotEmpty()) {
            val target = currentIndex.coerceIn(0, queue.lastIndex)
            coordinator.request("$LYRICS_QUEUE_KEY_PREFIX$target")
        }
    }

    Box(Modifier.fillMaxSize().background(Yam.Background)) {
        // Фон как у экрана плеера (размытая обложка + затемнение; фолбэк для API < 31 внутри).
        CoverBackdrop(coverUri = track?.coverUri)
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
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 40.dp, vertical = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (loading && lines.isEmpty()) {
                    CircularProgressIndicator(color = Yam.Accent)
                } else if (lines.isNotEmpty()) {
                    KaraokeStageView(stage = stage, lines = lines)
                }
            }
            if (queue.isNotEmpty()) {
                LyricsQueue(
                    queue = queue,
                    currentIndex = currentIndex,
                    coordinator = coordinator,
                    onSelectQueue = onSelectQueue
                )
            }
        }
    }
}

@Composable
private fun KaraokeStageView(stage: KaraokeStage, lines: List<LyricLine>) {
    when (stage.phase) {
        KaraokePhase.INTRO -> IntroStage(stage)
        KaraokePhase.COUNTDOWN -> CountdownStage(stage)
        // P14-03: секунда между отсчётом и первой строкой — пусто, строка строго по таймингу.
        KaraokePhase.GAP -> Unit
        KaraokePhase.LINES -> LinesStage(stage = stage, lines = lines)
    }
}

/** Интро: 3 закрашенных круга, двигаются волной; под ними 2 «растворённые» строки текста. */
@Composable
private fun IntroStage(stage: KaraokeStage) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        WaveDots()
        if (stage.fadedLines.isNotEmpty()) {
            Spacer(Modifier.height(44.dp))
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                stage.fadedLines.forEach { line ->
                    Text(
                        text = line,
                        color = Yam.TextPrimary.copy(alpha = 0.32f),
                        fontSize = 38.sp,
                        lineHeight = 46.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 80.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WaveDots() {
    val transition = rememberInfiniteTransition(label = "karaoke-wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1_300, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "karaoke-wave-phase"
    )
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until 3) {
            val y = (sin(phase * 2.0 * PI + i * 2.0 * PI / 3.0) * 14.0).toFloat().dp
            Box(
                modifier = Modifier
                    .offset(y = y)
                    .size(30.dp)
                    .background(Yam.TextPrimary, CircleShape)
            )
        }
    }
}

/**
 * Отсчёт 3-2-1 (P14-03): цифра плавно появляется в первые ~0.18 с (альфа 0→1), растёт,
 * «вылетая на слушателя» (0.55→1.7), и плавно растворяется к концу своей секунды (альфа→0).
 * Прогресс берётся от позиции трека — на паузе анимация стоит.
 */
@Composable
private fun CountdownStage(stage: KaraokeStage) {
    val progress = stage.countdownProgress.coerceIn(0f, 1f)
    val appear = (progress / 0.18f).coerceIn(0f, 1f)
    val fade = ((1f - progress) / 0.45f).coerceIn(0f, 1f)
    val alpha = if (appear < fade) appear else fade
    val scale = 0.55f + 1.15f * progress
    Text(
        text = stage.countdownDigit?.toString() ?: "",
        color = Yam.TextPrimary,
        fontSize = 200.sp,
        lineHeight = 200.sp,
        fontWeight = FontWeight.Black,
        textAlign = TextAlign.Center,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            this.alpha = alpha
        }
    )
}

/**
 * Строки (P14-04, референс — Кинопоиск): все строки одного размера и жирности, активная —
 * белая, две следующие — приглушённые (белый с альфой ~0.36); без увеличения строки.
 * Активная строка стоит на верхней позиции окна; при смене строки список плавно и быстро
 * прокручивается вверх: пропетая строка уходит за верхнюю границу окна и исчезает, следующая
 * поднимается на её место. При перемотке/прыжке — мгновенная установка на нужную строку.
 */
@Composable
private fun LinesStage(stage: KaraokeStage, lines: List<LyricLine>) {
    val listState = rememberLazyListState()
    var shownIndex by remember(lines) { mutableIntStateOf(-1) }
    LaunchedEffect(stage.currentIndex, lines) {
        val index = stage.currentIndex
        if (index !in lines.indices) return@LaunchedEffect
        val previous = shownIndex
        when {
            previous == -1 -> listState.scrollToItem(index)
            index == previous -> return@LaunchedEffect
            index == previous + 1 -> {
                // Следующая строка уже видима ниже — берём её смещение от верхней границы
                // окна и прокручиваем список вверх на эту величину (плавно и быстро).
                val offset = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.index == index }?.offset
                if (offset != null && offset > 0) {
                    listState.animateScrollBy(
                        value = offset.toFloat(),
                        animationSpec = tween(KARAOKE_SCROLL_MS, easing = FastOutSlowInEasing)
                    )
                } else {
                    listState.animateScrollToItem(index)
                }
            }
            else -> listState.scrollToItem(index)
        }
        shownIndex = index
    }
    Column(Modifier.fillMaxSize()) {
        Spacer(Modifier.height(KARAOKE_LINE_ANCHOR_TOP))
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth().height(KARAOKE_LINE_WINDOW),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(KARAOKE_LINE_SPACING)
        ) {
            itemsIndexed(lines, key = { index, line -> "$index:${line.timeMs}" }) { index, line ->
                Text(
                    text = line.text,
                    color = if (index == stage.currentIndex) {
                        Color.White
                    } else {
                        Color.White.copy(alpha = KARAOKE_LINE_DIM_ALPHA)
                    },
                    fontSize = KARAOKE_LINE_FONT,
                    lineHeight = KARAOKE_LINE_HEIGHT,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Очередь внизу экрана караоке: лента как в плеере, с фокусом и переключением трека. */
@Composable
private fun LyricsQueue(
    queue: List<Track>,
    currentIndex: Int,
    coordinator: FocusCoordinator,
    onSelectQueue: (Int) -> Unit
) {
    val queueState = rememberLazyListState()
    val density = LocalDensity.current
    val queueMarginPx = with(density) { QUEUE_ROW_PADDING.toPx() }
    val queueAnchorPx = with(density) {
        (QUEUE_ROW_PADDING + (QUEUE_CARD_WIDTH + QUEUE_CARD_SPACING) * QUEUE_ANCHOR_COLUMN_INDEX).toPx()
    }
    val queueSpec = remember(queueMarginPx, queueAnchorPx) {
        RowAnchorBringIntoViewSpec(queueMarginPx, queueAnchorPx)
    }
    LaunchedEffect(currentIndex) {
        if (currentIndex in queue.indices) {
            queueState.scrollToItem(queueScrollTarget(currentIndex))
        }
    }
    Column(Modifier.fillMaxWidth()) {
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
                            key = "$LYRICS_QUEUE_KEY_PREFIX$index",
                            slot = LYRICS_SLOT,
                            coordinator = coordinator
                        )
                    )
                }
            }
        }
    }
}
