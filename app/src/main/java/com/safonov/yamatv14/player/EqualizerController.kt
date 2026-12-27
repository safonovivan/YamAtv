package com.safonov.yamatv14.player

import android.content.Context
import android.media.audiofx.Equalizer
import com.safonov.yamatv14.data.settings.EqualizerSettings
import com.safonov.yamatv14.data.settings.EqualizerStore
import com.safonov.yamatv14.data.settings.EQUALIZER_STEP_MILLIBEL
import com.safonov.yamatv14.data.settings.bandFrequencyLabel
import com.safonov.yamatv14.data.settings.equalizerCustomLevels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class EqualizerBand(
    val index: Int,
    val centerFreqMilliHz: Int,
    val label: String,
    val levelMillibel: Int
)

data class EqualizerUiState(
    val supported: Boolean = true,
    val error: String? = null,
    val enabled: Boolean = false,
    val preset: Int = EqualizerSettings.PRESET_CUSTOM,
    val presetNames: List<String> = emptyList(),
    val bands: List<EqualizerBand> = emptyList(),
    val minMillibel: Int = -1500,
    val maxMillibel: Int = 1500
)

/**
 * Эквалайзер (P10-04) на фиксированной аудиосессии ExoPlayer ([audioSessionId]):
 * системный `android.media.audiofx.Equalizer`, пресеты устройства и ручные полосы.
 * Настройки живут в [EqualizerStore]; при пересоздании ExoPlayer сессия та же,
 * поэтому эффект продолжает действовать без перепривязки.
 */
class EqualizerController(
    context: Context,
    private val audioSessionId: Int,
    private val store: EqualizerStore
) {
    private val appContext = context.applicationContext
    private var equalizer: Equalizer? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(EqualizerUiState())
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    init {
        openEffect()
        scope.launch {
            store.settings.collect { applySettings(it) }
        }
    }

    private fun openEffect() {
        val eq = try {
            Equalizer(0, audioSessionId)
        } catch (e: Exception) {
            _state.value = EqualizerUiState(
                supported = false,
                error = "Эквалайзер не поддерживается на этом устройстве"
            )
            return
        }
        equalizer = eq
        runCatching {
            val bandCount = eq.numberOfBands.toInt()
            val range = eq.bandLevelRange
            val presetCount = eq.numberOfPresets.toInt()
            val presetNames = (0 until presetCount).map { index ->
                presetDisplayName(eq.getPresetName(index.toShort()))
            }
            val bands = (0 until bandCount).map { index ->
                val freq = eq.getCenterFreq(index.toShort())
                EqualizerBand(index = index, centerFreqMilliHz = freq, label = bandFrequencyLabel(freq), levelMillibel = 0)
            }
            _state.value = EqualizerUiState(
                supported = true,
                error = null,
                enabled = eq.enabled,
                preset = EqualizerSettings.PRESET_CUSTOM,
                presetNames = presetNames,
                bands = bands,
                minMillibel = range.getOrNull(0)?.toInt() ?: -1500,
                maxMillibel = range.getOrNull(1)?.toInt() ?: 1500
            )
        }.onFailure {
            runCatching { eq.release() }
            equalizer = null
            _state.value = EqualizerUiState(
                supported = false,
                error = "Эквалайзер не поддерживается на этом устройстве"
            )
        }
    }

    private fun applySettings(settings: EqualizerSettings) {
        val eq = equalizer
        if (eq == null) {
            _state.value = _state.value.copy(enabled = settings.enabled, preset = settings.preset)
            return
        }
        runCatching {
            val bandCount = eq.numberOfBands.toInt()
            val presetCount = eq.numberOfPresets.toInt()
            val levels: List<Int>
            if (settings.preset == EqualizerSettings.PRESET_CUSTOM || presetCount <= 0) {
                levels = equalizerCustomLevels(settings.bandLevels, bandCount)
                levels.forEachIndexed { index, level ->
                    val clamped = level.coerceIn(-1500, 1500)
                    eq.setBandLevel(index.toShort(), clamped.toShort())
                }
            } else {
                val presetIndex = settings.preset.coerceIn(0, presetCount - 1)
                eq.usePreset(presetIndex.toShort())
                levels = (0 until bandCount).map { index -> eq.getBandLevel(index.toShort()).toInt() }
            }
            eq.enabled = settings.enabled
            _state.value = _state.value.copy(
                supported = true,
                error = null,
                enabled = settings.enabled,
                preset = if (presetCount <= 0) EqualizerSettings.PRESET_CUSTOM else settings.preset,
                bands = _state.value.bands.mapIndexed { index, band ->
                    band.copy(levelMillibel = levels.getOrElse(index) { 0 })
                }
            )
        }.onFailure {
            _state.value = _state.value.copy(error = "Не удалось применить настройки эквалайзера")
        }
    }

    fun setEnabled(enabled: Boolean) {
        store.setEnabled(enabled)
    }

    fun setPreset(preset: Int) {
        store.setPreset(preset)
    }

    /** Меняет уровень одной полосы на [deltaSteps] шагов по 1 дБ и переводит в ручной режим. */
    fun shiftBand(bandIndex: Int, deltaSteps: Int) {
        val current = _state.value.bands.getOrNull(bandIndex) ?: return
        val state = _state.value
        val next = (current.levelMillibel + deltaSteps * EQUALIZER_STEP_MILLIBEL)
            .coerceIn(state.minMillibel, state.maxMillibel)
        applyCustomLevels(bandIndex, next)
    }

    /** Сбрасывает полосу в 0 дБ (ручной режим). */
    fun resetBand(bandIndex: Int) {
        if (_state.value.bands.getOrNull(bandIndex) == null) return
        applyCustomLevels(bandIndex, 0)
    }

    private fun applyCustomLevels(changedIndex: Int, newLevel: Int) {
        val state = _state.value
        if (!state.supported) return
        val levels = state.bands.mapIndexed { index, band ->
            if (index == changedIndex) newLevel else band.levelMillibel
        }
        store.setBandLevels(levels)
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
    }

    private fun presetDisplayName(raw: String): String = when (raw.trim().lowercase()) {
        "normal" -> "Обычный"
        "classical" -> "Классика"
        "dance" -> "Танцы"
        "flat" -> "Плоский"
        "folk" -> "Фолк"
        "heavy metal" -> "Хэви-метал"
        "hip hop" -> "Хип-хоп"
        "jazz" -> "Джаз"
        "pop" -> "Поп"
        "rock" -> "Рок"
        else -> raw.trim()
    }
}
