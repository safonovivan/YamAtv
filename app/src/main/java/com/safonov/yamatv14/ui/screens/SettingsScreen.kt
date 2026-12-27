@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.safonov.yamatv14.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.history.clampHistoryLimit
import com.safonov.yamatv14.data.history.nextHistoryLimit
import com.safonov.yamatv14.data.history.shiftHistoryLimit
import com.safonov.yamatv14.data.settings.AudioQuality
import com.safonov.yamatv14.data.settings.RowLimitStore
import com.safonov.yamatv14.data.settings.WaveMode
import com.safonov.yamatv14.data.settings.nextAudioQuality
import com.safonov.yamatv14.data.settings.shiftAudioQuality
import com.safonov.yamatv14.data.settings.cacheLimitLabel
import com.safonov.yamatv14.data.settings.nextCacheLimitMb
import com.safonov.yamatv14.data.settings.nextRowLimit
import com.safonov.yamatv14.data.settings.nextWaveMode
import com.safonov.yamatv14.data.settings.normalizeCacheLimitMb
import com.safonov.yamatv14.data.settings.shiftCacheLimitMb
import com.safonov.yamatv14.data.settings.shiftWaveMode
import com.safonov.yamatv14.player.AudioCache
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam

private const val KEY_UPDATE = "settings:update"
private const val KEY_CACHE_LIMIT = "settings:cacheLimit"
private const val KEY_ROW_LIMIT = "settings:rowLimit"
private const val KEY_HISTORY_LIMIT = "settings:historyLimit"
private const val KEY_AUDIO_QUALITY = "settings:audioQuality"
private const val KEY_WAVE_MODE = "settings:waveMode"
private const val KEY_LOGOUT = "settings:logout"
private const val KEY_DIALOG_CANCEL = "settings:logout:cancel"
private const val KEY_DIALOG_CONFIRM = "settings:logout:confirm"
private const val SLOT_CONTENT = "content:settings"
private const val SLOT_DIALOG = "overlay:logout"

@Composable
fun SettingsScreen(
    coordinator: FocusCoordinator,
    account: AuthAccount?,
    accountError: String?,
    onLogout: () -> Unit
) {
    var dialogOpen by remember { mutableStateOf(false) }
    val viewModel: SettingsViewModel = viewModel()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val rowLimit by viewModel.rowLimit.collectAsStateWithLifecycle()
    val historyLimit by viewModel.historyLimit.collectAsStateWithLifecycle()
    val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle()
    val waveMode by viewModel.waveMode.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshCacheSize() }

    fun onUpdateAction() {
        when (val state = updateState) {
            is UpdateUiState.Idle, is UpdateUiState.UpToDate -> viewModel.checkUpdates()
            is UpdateUiState.Checking, is UpdateUiState.Downloading -> Unit
            is UpdateUiState.Available -> viewModel.downloadUpdate()
            is UpdateUiState.Downloaded -> viewModel.installUpdate()
            is UpdateUiState.Failed ->
                if (state.release != null) viewModel.downloadUpdate() else viewModel.checkUpdates()
        }
    }

    fun openDialog() {
        dialogOpen = true
        coordinator.request(KEY_DIALOG_CANCEL)
    }

    fun closeDialog() {
        dialogOpen = false
        val immediate = coordinator.focusNow(KEY_LOGOUT)
        if (!immediate) coordinator.request(KEY_LOGOUT)
    }

    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val marginPx = with(density) { RowPadding.toPx() }
    // Под «Выйти из аккаунта» есть подпись: при фокусе на карточке снизу держим запас,
    // чтобы подпись и нижний отступ списка оставались видны (замечание P9-03).
    val logoutBottomPx = with(density) { (RowPadding + 28.dp).toPx() }
    val bringSpec = remember(marginPx, logoutBottomPx, listState, coordinator) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = setOf(KEY_CACHE_LIMIT),
            coordinator = coordinator,
            listState = listState,
            bottomMarginByKey = mapOf(KEY_LOGOUT to logoutBottomPx)
        )
    }
    LaunchedEffect(Unit) {
        // Первый вход в «Настройки»: фокус по умолчанию — на «Выйти из аккаунта» (конец списка).
        // В LazyColumn элемент должен попасть в композицию, поэтому докручиваем список до конца.
        val requested = coordinator.pending?.key
        if (requested == KEY_LOGOUT && !coordinator.isAttached(KEY_LOGOUT)) {
            listState.scrollBy(100_000f)
        }
    }

    BackHandler(enabled = dialogOpen) { closeDialog() }

    Box(Modifier.fillMaxSize().background(Yam.Background)) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides bringSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 24.dp, bottom = 28.dp)
            ) {
                item(key = "top") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = AppSection.SETTINGS.label,
                                color = Yam.TextPrimary,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Аккаунт и выход",
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(24.dp))
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "АККАУНТ",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = account?.login?.takeIf { it.isNotBlank() } ?: "Яндекс Аккаунт",
                                color = Yam.TextPrimary,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = when {
                                    account?.plusKnown != true -> "Статус подписки неизвестен"
                                    account.hasPlus -> "Яндекс Плюс активен"
                                    else -> "Нет активной подписки Яндекс Плюс"
                                },
                                color = if (account?.plusKnown == true && account.hasPlus) Yam.Accent else Yam.TextSecondary,
                                fontSize = 15.sp
                            )
                            if (accountError != null) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = accountError,
                                    color = Yam.TextSecondary,
                                    fontSize = 13.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "cacheInfo") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "КЭШ АУДИО",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Занято ${AudioCache.formatSize(cacheSizeBytes)} из ${cacheLimitLabel(cacheLimitMb)}",
                                color = Yam.TextPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Объём кеша: 0,5 / 1 / 1,5 / 2 ГБ; новый объём применяется сразу",
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "cacheCard") {
                    Column {
                        CacheLimitCard(
                            limitMb = cacheLimitMb,
                            onClick = { viewModel.setCacheLimitMb(nextCacheLimitMb(cacheLimitMb)) },
                            onDecrease = { viewModel.setCacheLimitMb(shiftCacheLimitMb(cacheLimitMb, -1)) },
                            onIncrease = { viewModel.setCacheLimitMb(shiftCacheLimitMb(cacheLimitMb, 1)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_CACHE_LIMIT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "◀ ▶ — изменить, OK — следующее значение",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "audioQualityInfo") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "КАЧЕСТВО ЗВУКА",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Качество воспроизведения",
                                color = Yam.TextPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Авто — лучший вариант; Высокое, Стандарт и Эконом — ниже битрейт",
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "audioQuality") {
                    Column {
                        AudioQualityCard(
                            quality = audioQuality,
                            onClick = { viewModel.setAudioQuality(nextAudioQuality(audioQuality)) },
                            onDecrease = { viewModel.setAudioQuality(shiftAudioQuality(audioQuality, -1)) },
                            onIncrease = { viewModel.setAudioQuality(shiftAudioQuality(audioQuality, 1)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_AUDIO_QUALITY,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "◀ ▶ — изменить, OK — следующее значение",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "waveModeInfo") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "МОЯ ВОЛНА",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Режим «Моей волны»",
                                color = Yam.TextPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Классика — настройки разнообразия, настроения и языка; Ротор — случайные темы в диалоге «Настройки Волны»",
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "waveMode") {
                    Column {
                        WaveModeCard(
                            mode = waveMode,
                            onClick = { viewModel.setWaveMode(nextWaveMode(waveMode)) },
                            onDecrease = { viewModel.setWaveMode(shiftWaveMode(waveMode, -1)) },
                            onIncrease = { viewModel.setWaveMode(shiftWaveMode(waveMode, 1)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_WAVE_MODE,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "◀ ▶ — изменить, OK — следующее значение",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "mainInfo") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "ГЛАВНАЯ",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Количество объектов в полосе",
                                color = Yam.TextPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "10–20, включая «Все»; остальное — на экране «Все»",
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "rowLimit") {
                    Column {
                        RowLimitCard(
                            limit = rowLimit,
                            onClick = { viewModel.setRowLimit(nextRowLimit(rowLimit)) },
                            onDecrease = { viewModel.setRowLimit(rowLimit - 1) },
                            onIncrease = { viewModel.setRowLimit(rowLimit + 1) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_ROW_LIMIT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "◀ ▶ — уменьшить / увеличить, OK — следующее значение",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "historyInfo") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "ИСТОРИЯ",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Локальная история воспроизведения",
                                color = Yam.TextPrimary,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "Только треки, которые играли в приложении; 50–100, шаг 10",
                                color = Yam.TextSecondary,
                                fontSize = 13.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "historyLimit") {
                    Column {
                        HistoryLimitCard(
                            limit = historyLimit,
                            onClick = { viewModel.setHistoryLimit(nextHistoryLimit(historyLimit)) },
                            onDecrease = { viewModel.setHistoryLimit(shiftHistoryLimit(historyLimit, -1)) },
                            onIncrease = { viewModel.setHistoryLimit(shiftHistoryLimit(historyLimit, 1)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_HISTORY_LIMIT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "◀ ▶ — уменьшить / увеличить, OK — следующее значение",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "updatesInfo") {
                    Column {
                        Column(Modifier.padding(horizontal = RowPadding)) {
                            Text(
                                text = "ОБНОВЛЕНИЯ",
                                color = Yam.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Установлена версия ${viewModel.currentVersion}",
                                color = Yam.TextPrimary,
                                fontSize = 15.sp
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "update") {
                    Column {
                        UpdateCard(
                            label = updateActionLabel(updateState),
                            onClick = { onUpdateAction() },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_UPDATE,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(6.dp))
                        val status = updateStatusText(updateState)
                        if (status != null) {
                            Text(
                                text = status,
                                color = if (updateState is UpdateUiState.Failed) Yam.Love else Yam.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = RowPadding)
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
                item(key = "logout") {
                    Column {
                        LogoutCard(
                            onClick = { openDialog() },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_LOGOUT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = "Выход очищает токен и возвращает экран входа",
                            color = Yam.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = RowPadding)
                        )
                    }
                }
            }
        }

        if (dialogOpen) {
            LogoutConfirmDialog(
                coordinator = coordinator,
                onCancel = { closeDialog() },
                onConfirm = {
                    dialogOpen = false
                    onLogout()
                }
            )
        }
    }
}

@Composable
private fun LogoutCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(64.dp),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Logout,
                contentDescription = null,
                tint = Yam.Love,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "Выйти из аккаунта",
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun CacheLimitCard(
    limitMb: Int,
    onClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val normalized = normalizeCacheLimitMb(limitMb)
    val canDecrease = shiftCacheLimitMb(normalized, -1) != normalized
    val canIncrease = shiftCacheLimitMb(normalized, 1) != normalized
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onDecrease()
                        true
                    }
                    Key.DirectionRight -> {
                        onIncrease()
                        true
                    }
                    else -> false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Объём кеша",
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = if (canDecrease) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = cacheLimitLabel(normalized),
                color = Yam.Accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(96.dp)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (canIncrease) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun RowLimitCard(
    limit: Int,
    onClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onDecrease()
                        true
                    }
                    Key.DirectionRight -> {
                        onIncrease()
                        true
                    }
                    else -> false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Количество объектов в полосе",
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = if (limit > RowLimitStore.MIN_LIMIT) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = limit.toString(),
                color = Yam.Accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(48.dp)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (limit < RowLimitStore.MAX_LIMIT) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

private val HISTORY_LIMIT_MIN = 50
private val HISTORY_LIMIT_MAX = 100

@Composable
private fun AudioQualityCard(
    quality: AudioQuality,
    onClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onDecrease()
                        true
                    }
                    Key.DirectionRight -> {
                        onIncrease()
                        true
                    }
                    else -> false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Качество звука",
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = if (quality != AudioQuality.entries.first()) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = quality.label,
                color = Yam.Accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(110.dp)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (quality != AudioQuality.entries.last()) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun WaveModeCard(
    mode: WaveMode,
    onClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onDecrease()
                        true
                    }
                    Key.DirectionRight -> {
                        onIncrease()
                        true
                    }
                    else -> false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Моя волна",
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = if (mode != WaveMode.entries.first()) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = mode.label,
                color = Yam.Accent,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(130.dp)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (mode != WaveMode.entries.last()) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun HistoryLimitCard(
    limit: Int,
    onClick: () -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val normalized = clampHistoryLimit(limit)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> {
                        onDecrease()
                        true
                    }
                    Key.DirectionRight -> {
                        onIncrease()
                        true
                    }
                    else -> false
                }
            },
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Лимит истории",
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowLeft,
                contentDescription = null,
                tint = if (normalized > HISTORY_LIMIT_MIN) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
            Text(
                text = normalized.toString(),
                color = Yam.Accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(64.dp)
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = if (normalized < HISTORY_LIMIT_MAX) Yam.TextPrimary else Yam.TextSecondary.copy(alpha = 0.4f),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

@Composable
private fun UpdateCard(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(64.dp),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.Surface,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Download,
                contentDescription = null,
                tint = Yam.Accent,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = label,
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private fun updateActionLabel(state: UpdateUiState): String = when (state) {
    is UpdateUiState.Idle, is UpdateUiState.UpToDate -> "Проверить обновления"
    is UpdateUiState.Checking -> "Проверка обновлений…"
    is UpdateUiState.Available -> "Скачать обновление ${state.release.versionName}"
    is UpdateUiState.Downloading -> state.progress?.let { "Скачивание… $it%" } ?: "Скачивание…"
    is UpdateUiState.Downloaded -> "Установить обновление ${state.release.versionName}"
    is UpdateUiState.Failed ->
        state.release?.let { "Скачать обновление ${it.versionName}" } ?: "Проверить обновления"
}

private fun updateStatusText(state: UpdateUiState): String? = when (state) {
    is UpdateUiState.Idle -> "Проверка и скачивание — только по кнопке"
    is UpdateUiState.Checking -> "Запрашиваем последний релиз на GitHub…"
    is UpdateUiState.UpToDate -> "Установлена последняя версия"
    is UpdateUiState.Available ->
        "Доступно обновление ${state.release.versionName} (${state.release.versionCode})"
    is UpdateUiState.Downloading -> "Скачиваем APK с GitHub…"
    is UpdateUiState.Downloaded -> state.hint ?: "Файл скачан — нажмите «Установить»"
    is UpdateUiState.Failed -> state.message
}

@Composable
private fun LogoutConfirmDialog(
    coordinator: FocusCoordinator,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .onPreviewKeyEvent { event -> handleDialogDpad(event, coordinator) },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(720.dp)
                .background(Yam.Surface, RoundedCornerShape(18.dp))
                .padding(horizontal = 32.dp, vertical = 28.dp)
        ) {
            Text(
                text = "Выйти из аккаунта?",
                color = Yam.TextPrimary,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Токен и данные аккаунта будут удалены. Понадобится войти заново.",
                color = Yam.TextSecondary,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth()) {
                DialogButton(
                    text = "Отмена",
                    key = KEY_DIALOG_CANCEL,
                    coordinator = coordinator,
                    onClick = onCancel
                )
                Spacer(Modifier.width(16.dp))
                DialogButton(
                    text = "Выйти",
                    key = KEY_DIALOG_CONFIRM,
                    coordinator = coordinator,
                    onClick = onConfirm,
                    danger = true
                )
            }
        }
    }
}

private fun handleDialogDpad(event: KeyEvent, coordinator: FocusCoordinator): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val current = coordinator.currentKey
    return when (event.key) {
        Key.DirectionUp, Key.DirectionDown -> true
        Key.DirectionLeft -> {
            if (current == KEY_DIALOG_CONFIRM) coordinator.focusNow(KEY_DIALOG_CANCEL)
            true
        }
        Key.DirectionRight -> {
            if (current == KEY_DIALOG_CANCEL) coordinator.focusNow(KEY_DIALOG_CONFIRM)
            true
        }
        else -> false
    }
}

@Composable
private fun DialogButton(
    text: String,
    key: String,
    coordinator: FocusCoordinator,
    onClick: () -> Unit,
    danger: Boolean = false
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = Modifier
            .height(56.dp)
            .width(220.dp)
            .focusTarget(key = key, slot = SLOT_DIALOG, coordinator = coordinator),
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = Yam.SurfaceHigh,
            focusedContainerColor = Yam.SurfaceHigh
        ),
        scale = CardDefaults.scale(focusedScale = 1.04f),
        border = CardDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                shape = shape
            ),
            focusedBorder = Border(
                border = BorderStroke(3.dp, Yam.Accent),
                shape = shape
            )
        )
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = text,
                color = if (danger) Yam.Love else Yam.TextPrimary,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
