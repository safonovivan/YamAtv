package com.safonov.yamatv14.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Режим «Моей волны» (P10-06): классика (user:onyourwave + настройки2) или ротор
 * (случайные темы-seeds, список в диалоге «Настройки волны»). Хранится в `ui_prefs`.
 */
enum class WaveMode(val wire: String, val label: String) {
    CLASSIC("classic", "Классика"),
    ROTOR("rotor", "Ротор");

    companion object {
        fun fromWire(value: String?): WaveMode =
            entries.firstOrNull { it.wire == value } ?: CLASSIC
    }
}

class WaveModeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _mode = MutableStateFlow(readMode())
    val mode: StateFlow<WaveMode> = _mode.asStateFlow()

    fun setMode(value: WaveMode) {
        if (value == _mode.value) return
        prefs.edit().putString(KEY_MODE, value.wire).apply()
        _mode.value = value
    }

    private fun readMode(): WaveMode = WaveMode.fromWire(prefs.getString(KEY_MODE, null))

    companion object {
        const val PREFS_NAME = "ui_prefs"
        private const val KEY_MODE = "wave_mode"
    }
}

/** Следующее значение по кругу (OK на карточке): Классика → Ротор → Классика. */
internal fun nextWaveMode(current: WaveMode): WaveMode =
    if (current == WaveMode.CLASSIC) WaveMode.ROTOR else WaveMode.CLASSIC

/** Сдвиг по шагу (Left/Right) с упором в край диапазона. */
internal fun shiftWaveMode(current: WaveMode, delta: Int): WaveMode {
    val values = WaveMode.entries
    return values[(values.indexOf(current) + delta).coerceIn(0, values.lastIndex)]
}
