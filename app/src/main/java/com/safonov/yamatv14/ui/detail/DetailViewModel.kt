package com.safonov.yamatv14.ui.detail

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DetailKind { PLAYLIST, ALBUM }

data class DetailTarget(
    val key: String,
    val kind: DetailKind,
    val title: String,
    val subtitle: String,
    val ownerUid: Long = 0L,
    val playlistKind: Int = 0,
    val albumId: String = ""
)

data class DetailUiState(
    val target: DetailTarget? = null,
    val tracks: List<Track> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null
)

class DetailViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as YamAtvApp).container.repository
    private val _state = MutableStateFlow(DetailUiState())
    val state: StateFlow<DetailUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    fun open(target: DetailTarget) {
        loadJob?.cancel()
        _state.value = DetailUiState(target = target, loading = true)
        loadJob = viewModelScope.launch {
            val result = runCatching {
                when (target.kind) {
                    DetailKind.PLAYLIST -> repository.playlistTracks(target.ownerUid, target.playlistKind)
                    DetailKind.ALBUM -> repository.albumTracks(target.albumId)
                }
            }
            _state.update { current ->
                if (current.target?.key != target.key) {
                    current
                } else {
                    current.copy(
                        tracks = result.getOrElse { emptyList() },
                        loading = false,
                        error = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                    )
                }
            }
        }
    }

    fun close() {
        loadJob?.cancel()
        loadJob = null
        _state.value = DetailUiState()
    }
}
