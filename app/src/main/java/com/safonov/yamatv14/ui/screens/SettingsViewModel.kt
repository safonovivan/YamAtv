package com.safonov.yamatv14.ui.screens

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.BuildConfig
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.player.AudioCache
import com.safonov.yamatv14.data.settings.AudioQuality
import com.safonov.yamatv14.data.settings.WaveMode
import com.safonov.yamatv14.data.update.UpdateRelease
import com.safonov.yamatv14.data.update.hasUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data object UpToDate : UpdateUiState
    data class Available(val release: UpdateRelease) : UpdateUiState
    data class Downloading(val release: UpdateRelease, val progress: Int?) : UpdateUiState
    data class Downloaded(val release: UpdateRelease, val hint: String? = null) : UpdateUiState
    data class Failed(val message: String, val release: UpdateRelease? = null) : UpdateUiState
}

/**
 * Состояние экрана «Настройки»: ручная проверка обновлений на GitHub и скачивание APK.
 * Автопроверок нет — только по нажатию кнопки.
 */
class SettingsViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as YamAtvApp).container
    private val repository = container.updates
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

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()
    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    val currentVersion: String = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    /** Перечитывает занятый размер аудио-кэша (в IO-потоке). */
    fun refreshCacheSize() {
        viewModelScope.launch(Dispatchers.IO) {
            _cacheSizeBytes.value = AudioCache.sizeBytes(getApplication())
        }
    }

    fun checkUpdates() {
        val current = _updateState.value
        if (current is UpdateUiState.Checking || current is UpdateUiState.Downloading) return
        _updateState.value = UpdateUiState.Checking
        viewModelScope.launch {
            try {
                val release = repository.fetchLatestRelease()
                _updateState.value = if (hasUpdate(release, BuildConfig.VERSION_CODE)) {
                    UpdateUiState.Available(release)
                } else {
                    UpdateUiState.UpToDate
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _updateState.value = UpdateUiState.Failed(
                    e.message?.takeIf { it.isNotBlank() } ?: "Не удалось проверить обновления"
                )
            }
        }
    }

    fun downloadUpdate() {
        val release = when (val state = _updateState.value) {
            is UpdateUiState.Available -> state.release
            is UpdateUiState.Failed -> state.release
            else -> null
        } ?: return
        _updateState.value = UpdateUiState.Downloading(release, 0)
        viewModelScope.launch {
            try {
                val file = updateFile(release.apkName)
                repository.downloadApk(release, file) { progress ->
                    val state = _updateState.value
                    if (state is UpdateUiState.Downloading && state.release == release) {
                        _updateState.value = state.copy(progress = progress)
                    }
                }
                _updateState.value = UpdateUiState.Downloaded(release)
                launchInstaller(release)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _updateState.value = UpdateUiState.Failed(
                    e.message?.takeIf { it.isNotBlank() } ?: "Не удалось скачать обновление",
                    release
                )
            }
        }
    }

    fun installUpdate() {
        val state = _updateState.value as? UpdateUiState.Downloaded ?: return
        launchInstaller(state.release)
    }

    private fun launchInstaller(release: UpdateRelease) {
        val context = getApplication<Application>()
        val file = updateFile(release.apkName)
        if (!file.exists()) {
            _updateState.value = UpdateUiState.Failed(
                "Файл обновления не найден. Скачайте обновление ещё раз.",
                release
            )
            return
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            _updateState.value = UpdateUiState.Downloaded(
                release,
                hint = "Разрешите установку из неизвестных источников и нажмите «Установить» ещё раз."
            )
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(intent) }
            return
        }
        _updateState.value = UpdateUiState.Downloaded(release)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            _updateState.value = UpdateUiState.Failed(
                "Не удалось открыть установщик APK. Файл: ${file.absolutePath}",
                release
            )
        }
    }

    private fun updateFile(apkName: String): File {
        val dir = File(getApplication<Application>().filesDir, "updates")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, apkName)
    }
}
