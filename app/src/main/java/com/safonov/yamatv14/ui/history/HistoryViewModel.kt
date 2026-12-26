package com.safonov.yamatv14.ui.history

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HistoryUiState(
    val tracks: List<Track> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null
)

class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as YamAtvApp).container.repository
    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()

    /** Загрузка при входе в раздел — один раз за сеанс; force — по кнопке «Обновить». */
    fun load(force: Boolean = false) {
        val current = _state.value
        if (current.loading) return
        if (!force && current.loaded) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val tracks = repository.historyTracks()
                _state.update {
                    it.copy(tracks = tracks, loading = false, loaded = true, error = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        loaded = true,
                        error = e.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Не удалось загрузить историю"
                    )
                }
            }
        }
    }
}
