package com.safonov.yamatv14.data.update

import android.content.Context
import com.safonov.yamatv14.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Checking(val manual: Boolean) : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Available(val release: UpdateRelease, val manual: Boolean) : UpdateState
    data class Downloading(
        val release: UpdateRelease,
        val bytes: Long,
        val total: Long
    ) : UpdateState

    data class Ready(val release: UpdateRelease, val file: File) : UpdateState
    data class Failed(val message: String, val manual: Boolean) : UpdateState
}

private class UpdateException(message: String) : Exception(message)

/**
 * Обновления приложения (как в book-receipts):
 * - автоматическая проверка при запуске не чаще раза в 24 часа (ошибки молчаливые);
 * - ручная проверка из «Настроек» (ошибки показываются);
 * - загрузка APK с проверкой SHA-256, размера и подписи через [ApkVerifier];
 * - состояние в [StateFlow] на всё приложение.
 */
class UpdateManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val repository: UpdateRepository = UpdateRepository(),
    private val currentVersionCode: () -> Int = { BuildConfig.VERSION_CODE },
    private val currentVersionName: () -> String = { BuildConfig.VERSION_NAME }
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private var job: Job? = null

    private fun userAgent(): String = "YamAtv/${currentVersionName()}"

    /** Автопроверка при запуске: не чаще раза в 24 часа; ошибки не показываются на экране. */
    fun autoCheckIfDue() {
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < DAY_MS) return
        check(manual = false)
    }

    fun check(manual: Boolean) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        job?.cancel()
        job = scope.launch {
            _state.value = UpdateState.Checking(manual)
            val currentCode = currentVersionCode()
            val result = withContext(Dispatchers.IO) {
                runCatching { repository.fetchLatestRelease() }
            }
            prefs.edit().putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            _state.value = result.fold(
                onSuccess = { release ->
                    if (hasUpdate(release, currentCode)) {
                        UpdateState.Available(release, manual)
                    } else {
                        UpdateState.UpToDate(System.currentTimeMillis())
                    }
                },
                onFailure = { error ->
                    UpdateState.Failed(
                        error.message?.takeIf { it.isNotBlank() } ?: "Не удалось проверить обновления",
                        manual
                    )
                }
            )
        }
    }

    fun download(release: UpdateRelease) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        job?.cancel()
        job = scope.launch {
            _state.value = UpdateState.Downloading(release, 0L, release.sizeBytes ?: -1L)
            val dir = File(context.applicationContext.filesDir, "updates")
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (!dir.exists() && !dir.mkdirs()) {
                        throw UpdateException("Не удалось создать папку для загрузки")
                    }
                    dir.listFiles()?.forEach { file ->
                        if (file.isFile) file.delete()
                    }
                    val file = File(dir, release.apkName)
                    repository.downloadApk(release, file) { bytes, total ->
                        val state = _state.value
                        if (state is UpdateState.Downloading && state.release == release) {
                            _state.value = state.copy(bytes = bytes, total = total)
                        }
                    }
                    val error = ApkVerifier.verify(context.applicationContext, file)
                    if (error != null) {
                        file.delete()
                        throw UpdateException(error)
                    }
                    file
                }
            }
            _state.value = result.fold(
                onSuccess = { UpdateState.Ready(release, it) },
                onFailure = {
                    UpdateState.Failed(
                        it.message?.takeIf { msg -> msg.isNotBlank() } ?: "Не удалось скачать обновление",
                        manual = true
                    )
                }
            )
        }
    }

    companion object {
        const val KEY_LAST_CHECK = "update_last_check_at"
        private const val PREFS_NAME = "ui_prefs"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}
