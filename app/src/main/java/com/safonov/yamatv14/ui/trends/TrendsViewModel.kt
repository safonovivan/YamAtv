package com.safonov.yamatv14.ui.trends

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.trends.TrendsBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrendsUiState(
    val loading: Boolean = false,
    val blocks: List<TrendsBlock> = emptyList(),
    val error: String? = null
)

class TrendsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as YamAtvApp).container.repository
    private val _state = MutableStateFlow(TrendsUiState())
    val state: StateFlow<TrendsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null

    /** Свежий запрос скелетона «Трендов» и содержимого лент при каждом открытии экрана. */
    fun load() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val blocks = repository.trendsBlocks().filter { it.items.isNotEmpty() }
                _state.update {
                    it.copy(
                        loading = false,
                        blocks = blocks,
                        error = if (blocks.isEmpty()) "В «Трендах» пока нет лент" else null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        loading = false,
                        error = e.message?.takeIf { message -> message.isNotBlank() }
                            ?: "Не удалось загрузить «Тренды»"
                    )
                }
            }
        }
    }
}
