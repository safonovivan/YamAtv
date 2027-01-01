package com.safonov.yamatv14.data.lyrics

/** Одна строка синхронного текста (LRC): время появления и текст (P14-01). */
data class LyricLine(val timeMs: Long, val text: String)

private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)\s*]\s*$""", RegexOption.IGNORE_CASE)

/**
 * Разбирает LRC (P14-01): строки с метками `[mm:ss]`, `[mm:ss.xx]`, `[mm:ss.xxx]`; несколько меток
 * у одной строки — строка повторяется на каждое время; `[offset:мс]` прибавляется ко всем меткам
 * (положительный сдвигает строки позже). Строки без меток времени (обычный текст), пустой текст
 * и метаданные (`[ti:…]`, `[ar:…]`) отбрасываются — показываем только синхронный текст.
 * Результат отсортирован по времени.
 */
fun parseLrc(raw: String): List<LyricLine> {
    val result = mutableListOf<LyricLine>()
    var offsetMs = 0L
    for (rawLine in raw.removePrefix("\uFEFF").split("\r\n", "\n", "\r")) {
        val line = rawLine.trim()
        if (line.isEmpty()) continue
        OFFSET_TAG.matchEntire(line)?.let { match ->
            offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
            return@let
        }
        if (OFFSET_TAG.matches(line)) continue
        val tags = TIME_TAG.findAll(line).toList()
        if (tags.isEmpty()) continue
        val text = line.substring(tags.last().range.last + 1).trim()
        if (text.isEmpty()) continue
        for (tag in tags) {
            val minutes = tag.groupValues[1].toLongOrNull() ?: continue
            val seconds = tag.groupValues[2].toLongOrNull() ?: continue
            val fraction = tag.groupValues[3]
            val fractionMs = when (fraction.length) {
                0 -> 0L
                1 -> fraction.toLong() * 100
                2 -> fraction.toLong() * 10
                3 -> fraction.toLong()
                else -> fraction.take(3).toLong()
            }
            val timeMs = (minutes * 60_000L + seconds * 1_000L + fractionMs + offsetMs).coerceAtLeast(0L)
            result += LyricLine(timeMs, text)
        }
    }
    return result.sortedBy { it.timeMs }
}

/**
 * Индекс активной строки для позиции [positionMs]: последняя строка, время которой уже наступило.
 * До первой метки — -1 (ничего не подсвечено), после последней — последняя строка.
 */
fun activeLyricIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var low = 0
    var high = lines.size - 1
    var active = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= positionMs) {
            active = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return active
}
