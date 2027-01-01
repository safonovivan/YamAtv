package com.safonov.yamatv14.data.lyrics

/** Фаза экрана караоке (P14-02/P14-03): интро → отсчёт 3-2-1 → пауза → строки. */
enum class KaraokePhase { INTRO, COUNTDOWN, GAP, LINES }

/** Отсчёт 3-2-1 длится 3 секунды (по цифре на секунду). */
const val KARAOKE_COUNTDOWN_MS: Long = 3_000L

/**
 * Отсчёт заканчивается за 1 с до первой строки (P14-03): последняя цифра растворяется,
 * затем секунда паузы — и первая строка появляется точно по таймингу.
 */
const val KARAOKE_COUNTDOWN_GAP_MS: Long = 1_000L

/**
 * Кадр караоке для позиции трека (P14-02/P14-03):
 * - INTRO — до отсчёта: 3 круга волной и 2 «растворённые» строки (первые две строки текста);
 * - COUNTDOWN — окно [первая строка − 4 с, первая строка − 1 с): цифра 3, 2 или 1 и прогресс
 *   внутри секунды [countdownProgress] 0..1 (для плавного появления и растворения);
 * - GAP — секунда между отсчётом и первой строкой: пусто;
 * - LINES — караоке: строки строго по таймингу (P14-03, без показа заранее), в центре
 *   [currentIndex] — последняя строка, чьё время уже наступило.
 */
data class KaraokeStage(
    val phase: KaraokePhase = KaraokePhase.INTRO,
    val fadedLines: List<String> = emptyList(),
    val countdownDigit: Int? = null,
    val countdownProgress: Float = 0f,
    val currentIndex: Int = -1
)

fun karaokeStage(lines: List<LyricLine>, positionMs: Long): KaraokeStage {
    if (lines.isEmpty()) return KaraokeStage(KaraokePhase.INTRO)
    val firstLineMs = lines.first().timeMs
    val countdownEndMs = firstLineMs - KARAOKE_COUNTDOWN_GAP_MS
    val countdownStartMs = countdownEndMs - KARAOKE_COUNTDOWN_MS
    if (positionMs < countdownStartMs) {
        return KaraokeStage(
            phase = KaraokePhase.INTRO,
            fadedLines = lines.take(2).map { it.text }
        )
    }
    if (positionMs < countdownEndMs) {
        // elapsed ∈ [0, 3000): 3 → 2 → 1; внутри секунды progress 0..1.
        val elapsed = positionMs - countdownStartMs
        val digit = 3 - (elapsed / 1_000L).toInt().coerceIn(0, 2)
        return KaraokeStage(
            phase = KaraokePhase.COUNTDOWN,
            countdownDigit = digit,
            countdownProgress = ((elapsed % 1_000L) / 1_000f).coerceIn(0f, 1f)
        )
    }
    if (positionMs < firstLineMs) return KaraokeStage(KaraokePhase.GAP)
    return KaraokeStage(
        phase = KaraokePhase.LINES,
        currentIndex = activeLyricIndex(lines, positionMs)
    )
}
