package com.safonov.yamatv14.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.model.Genre
import com.safonov.yamatv14.data.model.GenreGroup
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class GenresUiState(
    val groups: List<GenreGroup> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val startingGenreId: String? = null,
    val flowError: String? = null
)

class GenresViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as YamAtvApp).container.repository
    private val _state = MutableStateFlow(GenresUiState())
    val state: StateFlow<GenresUiState> = _state.asStateFlow()

    /** Загрузка жанров при входе — один раз за сеанс; force — по кнопке «Повторить». */
    fun load(force: Boolean = false) {
        val current = _state.value
        if (current.loading) return
        if (!force && current.loaded) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                val groups = repository.genres()
                _state.update {
                    it.copy(groups = groups, loading = false, loaded = true, error = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        loaded = true,
                        error = e.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Не удалось загрузить жанры"
                    )
                }
            }
        }
    }

    /** OK на жанре: ротор-сессия + очередь потока; при ошибке — сообщение без подмены поиском. */
    fun startGenre(genre: Genre, onStarted: (List<Track>) -> Unit) {
        if (_state.value.startingGenreId != null) return
        _state.update { it.copy(startingGenreId = genre.id, flowError = null) }
        viewModelScope.launch {
            try {
                val tracks = repository.genreQueue(genre.id)
                _state.update { it.copy(startingGenreId = null, flowError = null) }
                if (tracks.isNotEmpty()) onStarted(tracks)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        startingGenreId = null,
                        flowError = e.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Не удалось запустить поток жанра"
                    )
                }
            }
        }
    }
}
