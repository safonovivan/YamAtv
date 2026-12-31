package com.safonov.yamatv14.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Настройки эквалайзера (P10-04, P15-01): включён/выключен, выбранный пресет и ручные уровни полос.
 * Хранится в SharedPreferences `ui_prefs`; по умолчанию эквалайзер выключен (звук как раньше).
 * Уровни — в миллибеллах (100 мБ = 1 дБ). [EqualizerSettings.preset] = [EqualizerSettings.PRESET_CUSTOM] —
 * ручной режим (уровни из bandLevels), иначе — пресет из [EqualizerPresets].
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: Int = PRESET_CUSTOM,
    val bandLevels: List<Int> = emptyList()
) {
    companion object {
        const val PRESET_CUSTOM = -1
    }
}

class EqualizerStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<EqualizerSettings> = _settings.asStateFlow()

    fun setEnabled(enabled: Boolean) {
        val next = _settings.value.copy(enabled = enabled)
        if (next == _settings.value) return
        persist(next)
        _settings.value = next
    }

    fun setPreset(preset: Int) {
        val next = _settings.value.copy(preset = preset)
        if (next == _settings.value) return
        persist(next)
        _settings.value = next
    }

    fun setBandLevels(levels: List<Int>) {
        val next = _settings.value.copy(preset = EqualizerSettings.PRESET_CUSTOM, bandLevels = levels)
        if (next == _settings.value) return
        persist(next)
        _settings.value = next
    }

    private fun persist(value: EqualizerSettings) {
        prefs.edit()
            .putBoolean(KEY_ENABLED, value.enabled)
            .putInt(KEY_PRESET, value.preset)
            .putString(KEY_BANDS, value.bandLevels.joinToString(","))
            .apply()
    }

    private fun read(): EqualizerSettings = EqualizerSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        preset = prefs.getInt(KEY_PRESET, EqualizerSettings.PRESET_CUSTOM).let {
            if (it >= 0) it else EqualizerSettings.PRESET_CUSTOM
        },
        bandLevels = prefs.getString(KEY_BANDS, null)
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            .orEmpty()
    )

    companion object {
        const val PREFS_NAME = "ui_prefs"
        private const val KEY_ENABLED = "eq_enabled"
        private const val KEY_PRESET = "eq_preset"
        private const val KEY_BANDS = "eq_bands"
    }
}

/** Диапазон уровней в миллибеллах: 100 мБ = 1 дБ, ±1500 мБ = ±15 дБ (P15-01). */
const val EQUALIZER_MAX_MILLIBEL: Int = 1500

/** Шаг ручной полосы: 10 мБ = 0,1 дБ (R-086, было 1 дБ). */
const val EQUALIZER_STEP_MILLIBEL: Int = 10

/** Число полос эквалайзера: 10 стандартных полос (P15-01, было 5 у системного эффекта). */
const val EQUALIZER_BAND_COUNT: Int = 10

/** Центральные частоты полос 10-полосного эквалайзера (ISO), в миллигерцах. */
val EQUALIZER_BAND_FREQUENCIES_MILLIHZ: List<Int> = listOf(
    31_500, 63_000, 125_000, 250_000, 500_000,
    1_000_000, 2_000_000, 4_000_000, 8_000_000, 16_000_000
)

/** Уровни для ручного режима: сохранённые, если их ровно столько, сколько полос; иначе нули. */
internal fun equalizerCustomLevels(saved: List<Int>, bandCount: Int): List<Int> =
    saved.takeIf { it.size == bandCount }?.map { it.coerceIn(-EQUALIZER_MAX_MILLIBEL, EQUALIZER_MAX_MILLIBEL) }
        ?: List(bandCount) { 0 }

/** Сдвиг полосы в мБ с ограничением диапазона (Left/Right). */
internal fun shiftBandLevel(level: Int, deltaSteps: Int): Int =
    (level + deltaSteps * EQUALIZER_STEP_MILLIBEL).coerceIn(-EQUALIZER_MAX_MILLIBEL, EQUALIZER_MAX_MILLIBEL)

/** Сдвиг выбранного пресета по списку [presets] (индексы устройства) + «Свой» (PRESET_CUSTOM). */
internal fun shiftEqualizerPreset(current: Int, delta: Int, presetCount: Int): Int {
    if (presetCount <= 0) return EqualizerSettings.PRESET_CUSTOM
    val options = (0 until presetCount).toList() + EqualizerSettings.PRESET_CUSTOM
    val index = options.indexOf(current).let { if (it >= 0) it else options.lastIndex }
    return options[(index + delta).coerceIn(0, options.lastIndex)]
}

/** Следующий пресет по кругу (OK на карточке): пресеты устройства → «Свой» → первый. */
internal fun nextEqualizerPreset(current: Int, presetCount: Int): Int {
    if (presetCount <= 0) return EqualizerSettings.PRESET_CUSTOM
    val options = (0 until presetCount).toList() + EqualizerSettings.PRESET_CUSTOM
    val index = options.indexOf(current).let { if (it >= 0) it else options.lastIndex }
    return options[(index + 1) % options.size]
}

/** Подпись полосы по её центральной частоте в миллигерцах: «60 Гц», «3,6 кГц». */
internal fun bandFrequencyLabel(millihertz: Int): String {
    val hz = millihertz / 1000.0
    return if (hz >= 1000.0) {
        "${formatNumber(hz / 1000.0)} кГц"
    } else {
        "${formatNumber(hz)} Гц"
    }
}

/** Короткая подпись уровня в дБ: «+3 дБ», «−2 дБ», «0 дБ» (100 мБ = 1 дБ). */
internal fun levelDbLabel(millibel: Int): String {
    val db = millibel / 100.0
    val sign = when {
        db > 0 -> "+"
        db < 0 -> "−"
        else -> ""
    }
    return "$sign${formatNumber(kotlin.math.abs(db))} дБ"
}

/** Число с запятой как десятичным разделителем без лишних нулей: 3 → «3», 3.5 → «3,5». */
internal fun formatNumber(value: Number): String {
    val d = value.toDouble()
    val formatted = if (d == d.toLong().toDouble()) {
        d.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", d).trimEnd('0').trimEnd('.').replace('.', ',')
    }
    return formatted
}
