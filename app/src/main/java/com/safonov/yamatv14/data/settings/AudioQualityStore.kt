package com.safonov.yamatv14.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Настройка «Качество воспроизведения» (P10-02): Авто (по умолчанию), Высокое, Стандарт, Эконом.
 * Авто — как было раньше: максимальный не-preview вариант aac/mp3 из download-info.
 * Хранится в SharedPreferences `ui_prefs`.
 */
enum class AudioQuality(val wire: String, val label: String, val hint: String) {
    AUTO("auto", "Авто", "Лучший вариант aac/mp3"),
    HIGH("high", "Высокое", "Ближе к максимуму"),
    STANDARD("standard", "Стандарт", "Средний битрейт"),
    ECONOMY("economy", "Эконом", "Меньший трафик");

    companion object {
        fun fromWire(value: String?): AudioQuality =
            entries.firstOrNull { it.wire == value } ?: AUTO
    }
}

class AudioQualityStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _quality = MutableStateFlow(readQuality())
    val quality: StateFlow<AudioQuality> = _quality.asStateFlow()

    fun setQuality(value: AudioQuality) {
        if (value == _quality.value) return
        prefs.edit().putString(KEY_QUALITY, value.wire).apply()
        _quality.value = value
    }

    private fun readQuality(): AudioQuality =
        AudioQuality.fromWire(prefs.getString(KEY_QUALITY, null))

    companion object {
        const val PREFS_NAME = "ui_prefs"
        val DEFAULT = AudioQuality.AUTO
        private const val KEY_QUALITY = "audio_quality"
    }
}

/** Следующее значение по кругу (OK на карточке): Авто → Высокое → Стандарт → Эконом → Авто. */
internal fun nextAudioQuality(current: AudioQuality): AudioQuality {
    val values = AudioQuality.entries
    return values[(values.indexOf(current) + 1) % values.size]
}

/** Сдвиг по шагу (Left/Right) с упором в края диапазона. */
internal fun shiftAudioQuality(current: AudioQuality, delta: Int): AudioQuality {
    val values = AudioQuality.entries
    return values[(values.indexOf(current) + delta).coerceIn(0, values.lastIndex)]
}

/** Краткое описание качества для строки «Занято»/подсказки. */
internal fun audioQualitySummary(quality: AudioQuality): String =
    "${quality.label} — ${quality.hint.lowercase()}"
