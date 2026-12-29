package com.safonov.yamatv14.ui.search

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val results: List<Track> = emptyList(),
    val searching: Boolean = false,
    val searched: Boolean = false,
    val error: String? = null
)

class SearchViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as YamAtvApp).container
    private val repository = container.repository
    private val historyStore = container.searchHistory
    val history: StateFlow<List<String>> = historyStore.history

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()
    private var searchJob: Job? = null
    private var observedUid: Long? = null

    init {
        // P10-07: история поиска у каждого аккаунта своя; при смене аккаунта сбрасываем экран.
        viewModelScope.launch {
            container.authStore.state.collect { auth ->
                val uid = auth.activeUid ?: 0L
                historyStore.setAccount(uid)
                if (observedUid != uid) {
                    observedUid = uid
                    searchJob?.cancel()
                    _state.value = SearchUiState()
                }
            }
        }
    }

    /** Живой поиск при вводе: задержка 350 мс, от 2 символов; историю не пишет. */
    fun onQueryChange(value: String) {
        searchJob?.cancel()
        _state.update { it.copy(query = value, error = null) }
        val query = value.trim()
        if (query.length < 2) {
            _state.update { it.copy(results = emptyList(), searching = false, searched = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            runSearch(query, saveHistory = false)
        }
    }

    /** Явный запуск поиска (IME «Найти», выбор из истории): запрос пишется в историю. */
    fun submit(query: String = _state.value.query) {
        val q = query.trim()
        if (q.length < 2) return
        searchJob?.cancel()
        _state.update {
            it.copy(
                query = q,
                results = emptyList(),
                searching = true,
                searched = false,
                error = null
            )
        }
        searchJob = viewModelScope.launch {
            runSearch(q, saveHistory = true)
        }
    }

    /** OK на результате: запрос сохраняется в историю. */
    fun selectResult() {
        val q = _state.value.query.trim()
        if (q.length >= 2) historyStore.add(q)
    }

    fun clearQuery() {
        searchJob?.cancel()
        _state.value = SearchUiState()
    }

    fun clearHistory() = historyStore.clear()

    private suspend fun runSearch(query: String, saveHistory: Boolean) {
        if (saveHistory) historyStore.add(query)
        _state.update { it.copy(searching = true, error = null) }
        try {
            val tracks = repository.searchTracks(query)
            _state.update { current ->
                if (current.query.trim() == query) {
                    current.copy(results = tracks, searching = false, searched = true, error = null)
                } else {
                    current
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { current ->
                if (current.query.trim() == query) {
                    current.copy(
                        results = emptyList(),
                        searching = false,
                        searched = true,
                        error = e.message?.takeIf { it.isNotBlank() } ?: "Поиск не сработал"
                    )
                } else {
                    current
                }
            }
        }
    }

    private companion object {
        const val DEBOUNCE_MS = 350L
    }
}
