package com.safonov.yamatv14.player

import com.safonov.yamatv14.data.settings.AudioQuality

/**
 * URI трека для медиа-элемента, кэша и резолвера потока.
 * Качество входит в URI, поэтому кэш аудио хранит варианты разного качества отдельно (P10-02).
 */
internal fun trackUri(
    trackId: String,
    qualityWire: String = AudioQuality.AUTO.wire
): String = "yamatv://track/$trackId?q=$qualityWire"

/**
 * Индекс следующего трека для предзагрузки в кэш: вперёд по очереди; на последнем —
 * по кругу только при повторе «вся очередь»; иначе null (конец очереди / один трек).
 */
internal fun nextIndexForPrefetch(currentIndex: Int, queueSize: Int, repeatMode: RepeatMode): Int? {
    if (currentIndex !in 0 until queueSize) return null
    return nextIndexAfterError(currentIndex, queueSize, repeatMode)
}
