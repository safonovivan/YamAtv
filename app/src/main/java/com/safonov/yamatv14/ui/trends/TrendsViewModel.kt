package com.safonov.yamatv14.ui.trends

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.trends.TrendsBlock
import com.safonov.yamatv14.data.trends.TrendsItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Экран «Все» ленты «Трендов»: полный список элементов (не превью из 8). */
data class TrendsAllState(
    val blockId: String,
    val title: String,
    val loading: Boolean = true,
    val items: List<TrendsItem> = emptyList(),
    val error: String? = null
)

data class TrendsUiState(
    val loading: Boolean = false,
    val blocks: List<TrendsBlock> = emptyList(),
    val error: String? = null,
    val all: TrendsAllState? = null
)

class TrendsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = (application as YamAtvApp).container.repository
    private val _state = MutableStateFlow(TrendsUiState())
    val state: StateFlow<TrendsUiState> = _state.asStateFlow()
    private var loadJob: Job? = null
    private var allJob: Job? = null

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

    /** Открыть «Все» ленты: полный список по `/landing/block/{blockId}/entities`. */
    fun openAll(blockId: String) {
        val block = _state.value.blocks.firstOrNull { it.id == blockId } ?: return
        allJob?.cancel()
        _state.update {
            it.copy(all = TrendsAllState(blockId = blockId, title = block.title, loading = true))
        }
        allJob = viewModelScope.launch {
            try {
                val items = repository.trendsBlockEntities(blockId)
                _state.update { current ->
                    val all = current.all
                    if (all?.blockId != blockId) {
                        current
                    } else {
                        current.copy(
                            all = all.copy(
                                loading = false,
                                items = items.ifEmpty { block.items },
                                error = null
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { current ->
                    val all = current.all
                    if (all?.blockId != blockId) {
                        current
                    } else {
                        current.copy(
                            all = all.copy(
                                loading = false,
                                items = block.items,
                                error = e.message?.takeIf { message -> message.isNotBlank() }
                                    ?: "Не удалось загрузить ленту"
                            )
                        )
                    }
                }
            }
        }
    }

    /** Повторить загрузку «Все» для текущей ленты. */
    fun retryAll() {
        val blockId = _state.value.all?.blockId ?: return
        openAll(blockId)
    }

    /** Закрыть экран «Все» ленты. */
    fun closeAll() {
        allJob?.cancel()
        allJob = null
        _state.update { it.copy(all = null) }
    }
}
