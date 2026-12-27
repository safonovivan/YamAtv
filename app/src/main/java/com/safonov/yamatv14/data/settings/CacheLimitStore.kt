package com.safonov.yamatv14.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs

/**
 * Настройка «Объём аудио-кэша»: 0,5 / 1 / 1,5 / 2 ГБ (512 / 1024 / 1536 / 2048 МБ).
 * Хранится в SharedPreferences `ui_prefs`; по умолчанию 512 МБ (0,5 ГБ).
 */
class CacheLimitStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _limitMb = MutableStateFlow(readLimit())
    val limitMb: StateFlow<Int> = _limitMb.asStateFlow()

    fun setLimitMb(value: Int) {
        val normalized = normalizeCacheLimitMb(value)
        if (normalized == _limitMb.value) return
        prefs.edit().putInt(KEY_LIMIT_MB, normalized).apply()
        _limitMb.value = normalized
    }

    private fun readLimit(): Int = normalizeCacheLimitMb(prefs.getInt(KEY_LIMIT_MB, DEFAULT_LIMIT_MB))

    companion object {
        val LIMITS_MB: List<Int> = listOf(512, 1024, 1536, 2048)
        const val DEFAULT_LIMIT_MB = 512
        const val PREFS_NAME = "ui_prefs"
        private const val KEY_LIMIT_MB = "audio_cache_limit_mb"
    }
}

/** Ближайшее допустимое значение из 512 / 1024 / 1536 / 2048 МБ. */
internal fun normalizeCacheLimitMb(value: Int): Int =
    CacheLimitStore.LIMITS_MB.minByOrNull { abs(it - value) } ?: CacheLimitStore.DEFAULT_LIMIT_MB

/** Следующее значение по кругу (OK на карточке): 0,5 → 1 → 1,5 → 2 → 0,5 ГБ. */
internal fun nextCacheLimitMb(current: Int): Int {
    val limits = CacheLimitStore.LIMITS_MB
    val index = limits.indexOf(normalizeCacheLimitMb(current))
    return limits[(index + 1) % limits.size]
}

/** Сдвиг по шагу (Left/Right) с упором в край диапазона. */
internal fun shiftCacheLimitMb(current: Int, delta: Int): Int {
    val limits = CacheLimitStore.LIMITS_MB
    val index = limits.indexOf(normalizeCacheLimitMb(current))
    return limits[(index + delta).coerceIn(0, limits.lastIndex)]
}

/** Подпись объёма: «0,5 ГБ», «1 ГБ», «1,5 ГБ», «2 ГБ». */
internal fun cacheLimitLabel(limitMb: Int): String = when (normalizeCacheLimitMb(limitMb)) {
    512 -> "0,5 ГБ"
    1024 -> "1 ГБ"
    1536 -> "1,5 ГБ"
    else -> "2 ГБ"
}
