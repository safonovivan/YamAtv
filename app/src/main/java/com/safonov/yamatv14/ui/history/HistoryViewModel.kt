package com.safonov.yamatv14.ui.history

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

data class HistoryUiState(
    val tracks: List<Track> = emptyList(),
    val uid: Long = 0L,
    val loaded: Boolean = false
)

/**
 * Локальная история воспроизведения (P10-01): треки, которые играли в приложении
 * под текущим аккаунтом; лимит списка берётся из «Настроек» (50–100).
 */
class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as YamAtvApp).container
    private val _ui = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _ui.asStateFlow()
    private var observeJob: Job? = null

    /** Показывает историю аккаунта [uid] и следит за новыми проигранными треками и лимитом. */
    fun load(uid: Long) {
        if (uid == _ui.value.uid && observeJob?.isActive == true) return
        observeJob?.cancel()
        observeJob = null
        if (uid <= 0) {
            _ui.value = HistoryUiState(tracks = emptyList(), uid = 0L, loaded = true)
            return
        }
        _ui.value = HistoryUiState(
            tracks = container.playHistory.tracks(uid, container.historyLimit.limit.value),
            uid = uid,
            loaded = true
        )
        observeJob = viewModelScope.launch {
            combine(container.playHistory.history, container.historyLimit.limit) { _, limit -> limit }
                .collect { limit ->
                    _ui.value = HistoryUiState(
                        tracks = container.playHistory.tracks(uid, limit),
                        uid = uid,
                        loaded = true
                    )
                }
        }
    }
}
