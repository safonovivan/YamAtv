@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.safonov.yamatv14.ui.search

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.components.TrackListItem
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

internal fun searchResultKey(index: Int, trackId: String): String =
    "search:result:$index:$trackId"

internal fun searchHistoryKey(index: Int): String = "search:history:$index"

/** Язык распознавания речи (P10-05). */
private const val VOICE_LANGUAGE = "ru-RU"
private const val VOICE_UNAVAILABLE = "Голосовой ввод недоступен на этом устройстве"
private const val VOICE_FAILED = "Не удалось запустить голосовой ввод"

/** Первый осмысленный результат распознавания: trim, без пустых строк. */
internal fun firstRecognizedQuery(results: List<String>?): String? =
    results?.firstOrNull { it.isNotBlank() }?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Экран «Поиск»: поле ввода (OK → экранная клавиатура), живой поиск с задержкой,
 * результаты, недавние запросы; OK на результате открывает очередь в оверлее плеера.
 */
@Composable
fun SearchScreen(
    coordinator: FocusCoordinator,
    onTrackClick: (Track, List<Track>, String) -> Unit,
    backEnabled: Boolean = true,
    viewModel: SearchViewModel = viewModel()
) {
    val slot = "content:${AppSection.SEARCH.id}"
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val marginPx = with(LocalDensity.current) { RowPadding.toPx() }
    val bringSpec = remember(marginPx, listState, coordinator) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf("search:input"),
            coordinator = coordinator,
            listState = listState
        )
    }
    var editing by remember { mutableStateOf(false) }
    var fieldFocused by remember { mutableStateOf(false) }
    var focusResultsOnReady by remember { mutableStateOf(false) }

    // P10-05: системное распознавание речи (RecognizerIntent); результат подставляется
    // в поиск и сразу запускает поиск треков, отмена/ошибка ничего не ломают.
    val voiceLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        val spoken = firstRecognizedQuery(
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        )
        if (spoken == null) {
            Toast.makeText(context, "Не удалось распознать речь", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        editing = false
        keyboard?.hide()
        if (spoken.length >= 2) {
            focusResultsOnReady = true
            viewModel.submit(spoken)
        } else {
            viewModel.onQueryChange(spoken)
        }
    }

    fun startVoiceInput() {
        editing = false
        keyboard?.hide()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, VOICE_LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, VOICE_LANGUAGE)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Скажите название трека или исполнителя")
        }
        try {
            voiceLauncher.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, VOICE_UNAVAILABLE, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(context, VOICE_FAILED, Toast.LENGTH_SHORT).show()
        }
    }

    // Пока открыт оверлей плеера, Back обрабатывает AppRoot (закрытие плеера и возврат фокуса на результат).
    BackHandler(enabled = backEnabled && (editing || state.query.isNotEmpty())) {
        if (editing) {
            editing = false
        } else {
            viewModel.clearQuery()
            coordinator.request("search:input")
        }
    }

    LaunchedEffect(editing) {
        if (editing) keyboard?.show() else keyboard?.hide()
    }

    LaunchedEffect(state.results, state.searching, state.searched) {
        if (focusResultsOnReady && state.searched && !state.searching && state.results.isNotEmpty()) {
            focusResultsOnReady = false
            coordinator.request(searchResultKey(0, state.results.first().id))
        }
    }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "top") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.padding(horizontal = RowPadding)) {
                        Text(
                            text = AppSection.SEARCH.label,
                            color = Yam.TextPrimary,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Поиск треков по каталогу Яндекс Музыки",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = RowPadding),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        VoiceButton(
                            onClick = { startVoiceInput() },
                            onRight = { coordinator.request("search:input") },
                            modifier = Modifier.focusTarget(
                                key = "search:voice",
                                slot = slot,
                                coordinator = coordinator,
                                exitsLeft = true
                            )
                        )
                        SearchField(
                            query = state.query,
                            editing = editing,
                            focused = fieldFocused,
                            onFieldFocusChanged = { focused ->
                                fieldFocused = focused
                                if (!focused) editing = false
                            },
                            onQueryChange = viewModel::onQueryChange,
                            onStartEditing = {
                                editing = true
                                keyboard?.show()
                            },
                            onSubmit = {
                                focusResultsOnReady = true
                                editing = false
                                viewModel.submit()
                                keyboard?.hide()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .focusTarget(
                                    key = "search:input",
                                    slot = slot,
                                    coordinator = coordinator
                                )
                        )
                        ClearButton(
                            onClick = {
                                if (state.query.isBlank()) {
                                    viewModel.clearHistory()
                                } else {
                                    editing = false
                                    viewModel.clearQuery()
                                    coordinator.request("search:input")
                                }
                            },
                            modifier = Modifier.focusTarget(
                                key = "search:clear",
                                slot = slot,
                                coordinator = coordinator
                            )
                        )
                    }
                }
            }
            if (state.query.isBlank()) {
                item(key = "history-title") {
                    ListTitle("Недавние запросы")
                }
                if (history.isEmpty()) {
                    item(key = "history-empty") {
                        Text(
                            text = "Введите запрос — здесь появится история поиска",
                            color = Yam.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                } else {
                    itemsIndexed(history, key = { _, query -> "history:$query" }) { index, query ->
                        HistoryRow(
                            query = query,
                            onClick = {
                                focusResultsOnReady = true
                                editing = false
                                viewModel.submit(query)
                                coordinator.request("search:input")
                            },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = searchHistoryKey(index),
                                    slot = slot,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                    }
                }
            } else {
                item(key = "results-title") {
                    ListTitle("Результаты")
                }
                val trimmed = state.query.trim()
                when {
                    state.error != null -> item(key = "error") {
                        Text(
                            text = state.error.orEmpty(),
                            color = Yam.Love,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                    trimmed.length < 2 -> item(key = "short") {
                        Text(
                            text = "Введите минимум 2 символа",
                            color = Yam.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                    state.searching || (!state.searched && state.results.isEmpty()) -> item(key = "loading") {
                        Text(
                            text = "Загрузка…",
                            color = Yam.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                    state.results.isEmpty() -> item(key = "empty") {
                        Text(
                            text = "Ничего не найдено",
                            color = Yam.TextSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                    else -> itemsIndexed(
                        state.results,
                        key = { index, track -> "result:$index:${track.id}" }
                    ) { index, track ->
                        val key = searchResultKey(index, track.id)
                        TrackListItem(
                            title = track.title,
                            artist = track.artist,
                            coverUri = track.coverUri,
                            onClick = {
                                viewModel.selectResult()
                                editing = false
                                onTrackClick(track, state.results, key)
                            },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = key,
                                    slot = slot,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ListTitle(text: String) {
    Text(
        text = text,
        color = Yam.TextPrimary,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = RowPadding, top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun SearchField(
    query: String,
    editing: Boolean,
    focused: Boolean,
    onFieldFocusChanged: (Boolean) -> Unit,
    onQueryChange: (String) -> Unit,
    onStartEditing: () -> Unit,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    val borderColor = if (focused) Yam.Accent else Color.White.copy(alpha = 0.08f)
    val borderWidth = if (focused) 2.5.dp else 1.dp
    val focusManager = LocalFocusManager.current
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        readOnly = !editing,
        singleLine = true,
        textStyle = TextStyle(color = Yam.TextPrimary, fontSize = 18.sp),
        cursorBrush = SolidColor(Yam.Accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = modifier
            .onFocusChanged { onFieldFocusChanged(it.isFocused) }
            .onPreviewKeyEvent { event ->
                when {
                    event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter) -> {
                        onStartEditing()
                        true
                    }
                    // В режиме просмотра BasicTextField забирает стрелки себе — переводим фокус вручную.
                    event.type == KeyEventType.KeyDown && !editing && event.key == Key.DirectionDown -> {
                        focusManager.moveFocus(FocusDirection.Down)
                        true
                    }
                    event.type == KeyEventType.KeyDown && !editing && event.key == Key.DirectionUp -> {
                        focusManager.moveFocus(FocusDirection.Up)
                        true
                    }
                    event.type == KeyEventType.KeyDown && !editing && event.key == Key.DirectionRight -> {
                        focusManager.moveFocus(FocusDirection.Right)
                        true
                    }
                    // Слева от поля — кнопка «Голос» (P10-05), затем уже сайдбар.
                    event.type == KeyEventType.KeyDown && !editing && event.key == Key.DirectionLeft -> {
                        focusManager.moveFocus(FocusDirection.Left)
                        true
                    }
                    else -> false
                }
            },
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(Yam.Surface, shape)
                    .border(BorderStroke(borderWidth, borderColor), shape)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = Yam.TextSecondary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Поиск треков",
                            color = Yam.TextSecondary,
                            fontSize = 16.sp
                        )
                    }
                    innerTextField()
                }
            }
        }
    )
}

@Composable
private fun VoiceButton(
    onClick: () -> Unit,
    onRight: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = CircleShape
    Card(
        onClick = onClick,
        modifier = modifier
            .size(56.dp)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.DirectionRight) {
                    onRight()
                    true
                } else {
                    false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.Accent
        ),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = "Голосовой ввод",
                tint = Yam.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun ClearButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = CircleShape
    Card(
        onClick = onClick,
        modifier = modifier.size(56.dp),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.Accent
        ),
        scale = CardDefaults.scale(focusedScale = 1.06f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.DeleteSweep,
                contentDescription = "Очистить",
                tint = Yam.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun HistoryRow(query: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(52.dp),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.01f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.History,
                contentDescription = null,
                tint = Yam.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = query,
                color = Yam.TextPrimary,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
