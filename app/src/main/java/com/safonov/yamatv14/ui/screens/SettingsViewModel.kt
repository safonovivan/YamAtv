package com.safonov.yamatv14.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.BuildConfig
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.settings.AudioQuality
import com.safonov.yamatv14.data.settings.WaveMode
import com.safonov.yamatv14.data.update.UpdateRelease
import com.safonov.yamatv14.data.update.UpdateState
import com.safonov.yamatv14.player.AudioCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Состояние экрана «Настройки»: общие настройки, размер кэша и обновления приложения.
 * Проверка/загрузка обновлений живёт в UpdateManager (общий для автопроверки и «Настроек»).
 */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as YamAtvApp).container
    private val rowLimitStore = container.rowLimit
    val rowLimit: StateFlow<Int> = rowLimitStore.limit

    fun setRowLimit(value: Int) {
        rowLimitStore.setLimit(value)
    }

    private val historyLimitStore = container.historyLimit
    val historyLimit: StateFlow<Int> = historyLimitStore.limit

    /** Меняет лимит локальной истории (50–100, шаг 10) и подрезает уже сохранённые записи. */
    fun setHistoryLimit(value: Int) {
        historyLimitStore.setLimit(value)
        container.playHistory.trim(historyLimitStore.limit.value)
    }

    private val audioQualityStore = container.audioQuality
    val audioQuality: StateFlow<AudioQuality> = audioQualityStore.quality

    fun setAudioQuality(value: AudioQuality) {
        audioQualityStore.setQuality(value)
    }

    private val waveModeStore = container.waveMode
    val waveMode: StateFlow<WaveMode> = waveModeStore.mode

    fun setWaveMode(value: WaveMode) {
        waveModeStore.setMode(value)
    }

    private val cacheLimitStore = container.cacheLimit
    val cacheLimitMb: StateFlow<Int> = cacheLimitStore.limitMb

    fun setCacheLimitMb(value: Int) {
        cacheLimitStore.setLimitMb(value)
    }

    private val updateManager = container.updateManager
    val updateState: StateFlow<UpdateState> = updateManager.state

    fun checkUpdates() {
        updateManager.check(manual = true)
    }

    fun downloadUpdate(release: UpdateRelease) {
        updateManager.download(release)
    }

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    val currentVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    /** Перечитывает занятый размер аудио-кэша (в IO-потоке). */
    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheSizeBytes.value = AudioCache.sizeBytes(getApplication())
        }
    }
}
