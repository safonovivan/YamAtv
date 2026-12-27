package com.safonov.yamatv14.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.settings.nextEqualizerPreset
import com.safonov.yamatv14.data.settings.shiftEqualizerPreset
import com.safonov.yamatv14.player.EqualizerUiState
import kotlinx.coroutines.flow.StateFlow

/** Состояние и действия экрана «Эквалайзер» (P10-04). */
class EqualizerViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = (application as YamAtvApp).container.equalizer
    val state: StateFlow<EqualizerUiState> = controller.state

    fun toggleEnabled() {
        controller.setEnabled(!controller.state.value.enabled)
    }

    fun setEnabled(value: Boolean) {
        controller.setEnabled(value)
    }

    fun nextPreset() {
        val s = controller.state.value
        controller.setPreset(nextEqualizerPreset(s.preset, s.presetNames.size))
    }

    fun shiftPreset(delta: Int) {
        val s = controller.state.value
        controller.setPreset(shiftEqualizerPreset(s.preset, delta, s.presetNames.size))
    }

    fun shiftBand(index: Int, delta: Int) {
        controller.shiftBand(index, delta)
    }

    fun resetBand(index: Int) {
        controller.resetBand(index)
    }
}
