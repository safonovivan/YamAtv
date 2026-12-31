package com.safonov.yamatv14.player

import com.safonov.yamatv14.data.settings.EQUALIZER_BAND_COUNT
import com.safonov.yamatv14.data.settings.EQUALIZER_BAND_FREQUENCIES_MILLIHZ
import com.safonov.yamatv14.data.settings.EQUALIZER_MAX_MILLIBEL
import com.safonov.yamatv14.data.settings.EQUALIZER_STEP_MILLIBEL
import com.safonov.yamatv14.data.settings.EqualizerPresets
import com.safonov.yamatv14.data.settings.EqualizerSettings
import com.safonov.yamatv14.data.settings.EqualizerStore
import com.safonov.yamatv14.data.settings.bandFrequencyLabel
import com.safonov.yamatv14.data.settings.equalizerCustomLevels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
    val minMillibel: Int = -EQUALIZER_MAX_MILLIBEL,
    val maxMillibel: Int = EQUALIZER_MAX_MILLIBEL
)

/**
 * Эквалайзер (P10-04 → P15-01): 10 полос в аудиотракте ExoPlayer ([EqualizerAudioProcessor]),
 * пресеты [EqualizerPresets] и ручные полосы. Системный `android.media.audiofx.Equalizer`
 * больше не используется: звук меняется только у нашего плеера, без просадки громкости.
 * Настройки живут в [EqualizerStore]; при пересоздании ExoPlayer процессор тот же.
 */
class EqualizerController(
    private val processor: EqualizerAudioProcessor,
    private val store: EqualizerStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(buildUiState(store.settings.value))
    val state: StateFlow<EqualizerUiState> = _state.asStateFlow()

    init {
        apply(store.settings.value)
        scope.launch {
            store.settings.collect { apply(it) }
        }
    }

    /** Уровни (миллибеллы) по числу полос: из пресета или сохранённые ручные. */
    private fun levelsFor(settings: EqualizerSettings): List<Int> {
        val presetLevels = EqualizerPresets.levelsFor(settings.preset)
        return presetLevels ?: equalizerCustomLevels(settings.bandLevels, EQUALIZER_BAND_COUNT)
    }

    private fun buildUiState(settings: EqualizerSettings): EqualizerUiState {
        val levels = levelsFor(settings)
        return EqualizerUiState(
            supported = true,
            error = null,
            enabled = settings.enabled,
            preset = normalPreset(settings.preset),
            presetNames = EqualizerPresets.names,
            bands = bandsWithLevels(levels),
            minMillibel = -EQUALIZER_MAX_MILLIBEL,
            maxMillibel = EQUALIZER_MAX_MILLIBEL
        )
    }

    private fun normalPreset(preset: Int): Int =
        if (EqualizerPresets.levelsFor(preset) != null) preset else EqualizerSettings.PRESET_CUSTOM

    private fun bandsWithLevels(levels: List<Int>): List<EqualizerBand> =
        EQUALIZER_BAND_FREQUENCIES_MILLIHZ.mapIndexed { index, centerFreqMilliHz ->
            EqualizerBand(
                index = index,
                centerFreqMilliHz = centerFreqMilliHz,
                label = bandFrequencyLabel(centerFreqMilliHz),
                levelMillibel = levels.getOrElse(index) { 0 }
            )
        }

    private fun apply(settings: EqualizerSettings) {
        val levels = levelsFor(settings)
        processor.setEnabled(settings.enabled)
        processor.setBandGainsDb(
            FloatArray(EQUALIZER_BAND_COUNT) { index -> levels.getOrElse(index) { 0 } / 100f }
        )
        _state.value = buildUiState(settings)
    }

    fun setEnabled(enabled: Boolean) {
        store.setEnabled(enabled)
    }

    fun setPreset(preset: Int) {
        store.setPreset(normalPreset(preset))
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
        scope.cancel()
    }
}
