package com.safonov.yamatv14.player

/** URI трека для медиа-элемента, кэша и резолвера потока. */
internal fun trackUri(trackId: String): String = "yamatv://track/$trackId"

/**
 * Индекс следующего трека для предзагрузки в кэш: вперёд по очереди; на последнем —
 * по кругу только при повторе «вся очередь»; иначе null (конец очереди / один трек).
 */
internal fun nextIndexForPrefetch(currentIndex: Int, queueSize: Int, repeatMode: RepeatMode): Int? {
    if (currentIndex !in 0 until queueSize) return null
    return nextIndexAfterError(currentIndex, queueSize, repeatMode)
}
