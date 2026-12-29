@file:OptIn(
    androidx.tv.material3.ExperimentalTvMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)

package com.safonov.yamatv14.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.auth.MAX_AUTH_ACCOUNTS
import com.safonov.yamatv14.data.history.clampHistoryLimit
import com.safonov.yamatv14.data.history.nextHistoryLimit
import com.safonov.yamatv14.data.settings.AudioQuality
import com.safonov.yamatv14.data.settings.WaveMode
import com.safonov.yamatv14.data.settings.nextAudioQuality
import com.safonov.yamatv14.data.settings.cacheLimitLabel
import com.safonov.yamatv14.data.settings.nextCacheLimitMb
import com.safonov.yamatv14.data.settings.nextRowLimit
import com.safonov.yamatv14.data.settings.nextWaveMode
import com.safonov.yamatv14.data.settings.normalizeCacheLimitMb
import com.safonov.yamatv14.data.update.UpdateState
import com.safonov.yamatv14.player.AudioCache
import com.safonov.yamatv14.ui.components.RowPadding
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.VerticalBringIntoViewSpec
import com.safonov.yamatv14.ui.focus.focusTarget
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.theme.Yam
import com.safonov.yamatv14.ui.update.canRequestPackageInstalls
import com.safonov.yamatv14.ui.update.launchInstaller
import com.safonov.yamatv14.ui.update.unknownSourcesSettingsIntent

private const val KEY_UPDATE = "settings:update"
private const val KEY_CACHE_LIMIT = "settings:cacheLimit"
private const val KEY_ROW_LIMIT = "settings:rowLimit"
private const val KEY_HISTORY_LIMIT = "settings:historyLimit"
private const val KEY_AUDIO_QUALITY = "settings:audioQuality"
private const val KEY_WAVE_MODE = "settings:waveMode"
private const val KEY_ACCOUNT_PREFIX = "settings:account:"
private const val KEY_ADD_ACCOUNT = "settings:account:add"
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
    onLogout: () -> Unit,
    accounts: List<AuthAccount> = listOfNotNull(account),
    onSelectAccount: (Long) -> Unit = {},
    onAddAccount: () -> Unit = {},
    /** Счётчик входов в «Настройки» (R-083): при каждом изменении список начинается с шапки. */
    resetSignal: Int = 0
) {
    var dialogOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val cacheSizeBytes by viewModel.cacheSizeBytes.collectAsStateWithLifecycle()
    val cacheLimitMb by viewModel.cacheLimitMb.collectAsStateWithLifecycle()
    val rowLimit by viewModel.rowLimit.collectAsStateWithLifecycle()
    val historyLimit by viewModel.historyLimit.collectAsStateWithLifecycle()
    val audioQuality by viewModel.audioQuality.collectAsStateWithLifecycle()
    val waveMode by viewModel.waveMode.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.refreshCacheSize() }

    var installError by remember { mutableStateOf<String?>(null) }
    var installRequested by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val current = viewModel.updateState.value
        if (current is UpdateState.Ready && canRequestPackageInstalls(context)) {
            installError = launchInstaller(context, current.file)
        }
    }

    fun tryInstall(ready: UpdateState.Ready) {
        if (canRequestPackageInstalls(context)) {
            installError = launchInstaller(context, ready.file)
        } else {
            installError = null
            runCatching { permissionLauncher.launch(unknownSourcesSettingsIntent(context)) }
                .onFailure { installError = "Не удалось открыть настройки разрешения" }
        }
    }

    LaunchedEffect(updateState) {
        val current = updateState
        if (installRequested && current is UpdateState.Ready) {
            installRequested = false
            tryInstall(current)
        }
    }

    fun onUpdateAction() {
        installError = null
        when (val state = updateState) {
            is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Failed -> {
                installRequested = false
                viewModel.checkUpdates()
            }
            is UpdateState.Checking, is UpdateState.Downloading -> Unit
            is UpdateState.Available -> {
                installRequested = true
                viewModel.downloadUpdate(state.release)
            }
            is UpdateState.Ready -> {
                installRequested = false
                tryInstall(state)
            }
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

    // «Настройки» всегда открываются с начала (R-083): список создаётся с нулевой позиции.
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val marginPx = with(density) { RowPadding.toPx() }
    // Под «Выйти из аккаунта» есть подпись: при фокусе на карточке снизу держим запас,
    // чтобы подпись и нижний отступ списка оставались видны (замечание P9-03).
    val logoutBottomPx = with(density) { (RowPadding + 28.dp).toPx() }
    val accountTopKeys = remember(accounts) {
        buildSet {
            accounts.forEach { add("$KEY_ACCOUNT_PREFIX${it.uid}") }
            add(KEY_ADD_ACCOUNT)
        }
    }
    val bringSpec = remember(marginPx, logoutBottomPx, listState, coordinator, accountTopKeys) {
        VerticalBringIntoViewSpec(
            marginPx = marginPx,
            topKeys = accountTopKeys,
            coordinator = coordinator,
            listState = listState,
            bottomMarginByKey = mapOf(KEY_LOGOUT to logoutBottomPx)
        )
    }
    LaunchedEffect(Unit, resetSignal) {
        // «Настройки» всегда открываются с начала (R-083): при каждом входе поднимаем список
        // к шапке (это закрывает и повторный выбор уже открытых «Настроек» из сайдбара).
        // Верхняя строка с первым кружком аккаунта после этого снова в композиции.
        if (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0) {
            listState.scrollToItem(0)
        }
        // Если фокус на «Настройках» не был запрошен явно (повторный вход из сайдбара),
        // ставим его на первый кружок аккаунта — как при первом открытии.
        if (resetSignal > 0 && coordinator.currentKey?.startsWith("sidebar:") == true) {
            coordinator.request(AppSection.SETTINGS.entryFocusKey(accounts), fallback = KEY_LOGOUT)
        }
        // Явный запрос фокуса на «Выйти из аккаунта» (например, возврат после сброса)
        // по-прежнему докручивает список до конца.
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
                            Spacer(Modifier.height(10.dp))
                            AccountRow(
                                accounts = accounts,
                                activeUid = account?.uid,
                                coordinator = coordinator,
                                onSelectAccount = onSelectAccount,
                                onAddAccount = onAddAccount
                            )
                            Spacer(Modifier.height(8.dp))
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
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "cacheCard") {
                    Column {
                        CacheLimitCard(
                            limitMb = cacheLimitMb,
                            onClick = { viewModel.setCacheLimitMb(nextCacheLimitMb(cacheLimitMb)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_CACHE_LIMIT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "audioQualityInfo") {
                    Column(Modifier.padding(horizontal = RowPadding)) {
                        Text(
                            text = "КАЧЕСТВО ЗВУКА",
                            color = Yam.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "audioQuality") {
                    Column {
                        AudioQualityCard(
                            quality = audioQuality,
                            onClick = { viewModel.setAudioQuality(nextAudioQuality(audioQuality)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_AUDIO_QUALITY,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "waveModeInfo") {
                    Column(Modifier.padding(horizontal = RowPadding)) {
                        Text(
                            text = "МОЯ ВОЛНА",
                            color = Yam.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "waveMode") {
                    Column {
                        WaveModeCard(
                            mode = waveMode,
                            onClick = { viewModel.setWaveMode(nextWaveMode(waveMode)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_WAVE_MODE,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "mainInfo") {
                    Column(Modifier.padding(horizontal = RowPadding)) {
                        Text(
                            text = "ГЛАВНАЯ",
                            color = Yam.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "rowLimit") {
                    Column {
                        RowLimitCard(
                            limit = rowLimit,
                            onClick = { viewModel.setRowLimit(nextRowLimit(rowLimit)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_ROW_LIMIT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                }
                item(key = "historyInfo") {
                    Column(Modifier.padding(horizontal = RowPadding)) {
                        Text(
                            text = "ИСТОРИЯ",
                            color = Yam.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                }
                item(key = "historyLimit") {
                    Column {
                        HistoryLimitCard(
                            limit = historyLimit,
                            onClick = { viewModel.setHistoryLimit(nextHistoryLimit(historyLimit)) },
                            modifier = Modifier
                                .padding(horizontal = RowPadding)
                                .focusTarget(
                                    key = KEY_HISTORY_LIMIT,
                                    slot = SLOT_CONTENT,
                                    coordinator = coordinator,
                                    exitsLeft = true
                                )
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
                                color = if (updateState is UpdateState.Failed) Yam.Love else Yam.TextSecondary,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = RowPadding)
                            )
                        }
                        installError?.let { message ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = message,
                                color = Yam.Love,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = RowPadding)
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
                item(key = "logout") {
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
                }
            }
        }

        if (dialogOpen) {
            LogoutConfirmDialog(
                coordinator = coordinator,
                login = account?.login,
                onCancel = { closeDialog() },
                onConfirm = {
                    val remaining = accounts.any { it.uid != account?.uid }
                    dialogOpen = false
                    onLogout()
                    if (remaining) {
                        val immediate = coordinator.focusNow(KEY_LOGOUT)
                        if (!immediate) coordinator.request(KEY_LOGOUT)
                    }
                }
            )
        }
    }
}

@Composable
private fun AccountRow(
    accounts: List<AuthAccount>,
    activeUid: Long?,
    coordinator: FocusCoordinator,
    onSelectAccount: (Long) -> Unit,
    onAddAccount: () -> Unit
) {
    val visible = accounts.take(MAX_AUTH_ACCOUNTS)
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        visible.forEachIndexed { index, account ->
            AccountCircle(
                login = account.login,
                avatarUrl = account.avatarUrl,
                active = account.uid == activeUid,
                isAdd = false,
                key = "$KEY_ACCOUNT_PREFIX${account.uid}",
                exitsLeft = index == 0,
                coordinator = coordinator,
                onClick = { if (account.uid != activeUid) onSelectAccount(account.uid) }
            )
        }
        if (visible.size < MAX_AUTH_ACCOUNTS) {
            AccountCircle(
                login = null,
                avatarUrl = null,
                active = false,
                isAdd = true,
                key = KEY_ADD_ACCOUNT,
                exitsLeft = visible.isEmpty(),
                coordinator = coordinator,
                onClick = onAddAccount
            )
        }
    }
}

@Composable
private fun AccountCircle(
    login: String?,
    avatarUrl: String?,
    active: Boolean,
    isAdd: Boolean,
    key: String,
    exitsLeft: Boolean,
    coordinator: FocusCoordinator,
    onClick: () -> Unit
) {
    val shape = CircleShape
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(108.dp)
    ) {
        Card(
            onClick = onClick,
            modifier = Modifier
                .size(84.dp)
                .focusTarget(
                    key = key,
                    slot = SLOT_CONTENT,
                    coordinator = coordinator,
                    exitsLeft = exitsLeft
                ),
            shape = CardDefaults.shape(shape),
            colors = CardDefaults.colors(
                containerColor = if (active) Yam.Accent.copy(alpha = 0.2f) else Yam.Surface,
                focusedContainerColor = if (active) Yam.Accent.copy(alpha = 0.3f) else Yam.SurfaceHigh
            ),
            scale = CardDefaults.scale(focusedScale = 1.05f),
            border = CardDefaults.border(
                border = Border(
                    border = BorderStroke(
                        if (active) 3.dp else 1.dp,
                        if (active) Yam.Accent else Color.White.copy(alpha = 0.12f)
                    ),
                    shape = shape
                ),
                focusedBorder = Border(
                    border = BorderStroke(3.dp, Yam.Accent),
                    shape = shape
                )
            )
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (isAdd) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Добавить аккаунт",
                        tint = Yam.Accent,
                        modifier = Modifier.size(36.dp)
                    )
                } else {
                    AccountAvatar(
                        login = login.orEmpty(),
                        avatarUrl = avatarUrl,
                        modifier = Modifier.fillMaxSize().clip(CircleShape)
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = if (isAdd) "Добавить" else login?.takeIf { it.isNotBlank() } ?: "Аккаунт",
            color = if (active) Yam.Accent else Yam.TextSecondary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AccountAvatar(
    login: String,
    avatarUrl: String?,
    modifier: Modifier = Modifier
) {
    var failed by remember(avatarUrl) { mutableStateOf(false) }
    val url = avatarUrl?.takeIf { it.isNotBlank() && !failed }
    if (url != null) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = modifier
        )
    } else {
        Box(
            modifier = modifier.background(Yam.Accent.copy(alpha = 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = login.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = Yam.TextPrimary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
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
private fun SettingValueCard(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    Card(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp),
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
                text = title,
                color = Yam.TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = value,
                color = Yam.Accent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun CacheLimitCard(
    limitMb: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingValueCard(
        title = "Объём кеша",
        value = cacheLimitLabel(normalizeCacheLimitMb(limitMb)),
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun RowLimitCard(
    limit: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingValueCard(
        title = "Количество объектов в полосе",
        value = limit.toString(),
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun AudioQualityCard(
    quality: AudioQuality,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingValueCard(
        title = "Качество звука",
        value = quality.label,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun WaveModeCard(
    mode: WaveMode,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingValueCard(
        title = "Моя волна",
        value = mode.label,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun HistoryLimitCard(
    limit: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    SettingValueCard(
        title = "Лимит истории",
        value = clampHistoryLimit(limit).toString(),
        onClick = onClick,
        modifier = modifier
    )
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

private fun downloadProgressLabel(state: UpdateState.Downloading): String? =
    if (state.total > 0L) {
        "Скачивание… ${((state.bytes * 100L) / state.total).coerceIn(0L, 100L)}%"
    } else {
        null
    }

private fun updateActionLabel(state: UpdateState): String = when (state) {
    is UpdateState.Idle, is UpdateState.UpToDate, is UpdateState.Failed -> "Проверить обновления"
    is UpdateState.Checking -> "Проверка обновлений…"
    is UpdateState.Available -> "Скачать обновление ${state.release.versionName}"
    is UpdateState.Downloading -> downloadProgressLabel(state) ?: "Скачивание…"
    is UpdateState.Ready -> "Установить обновление ${state.release.versionName}"
}

private fun updateStatusText(state: UpdateState): String? = when (state) {
    is UpdateState.Idle -> null
    is UpdateState.Checking -> "Запрашиваем последний релиз на GitHub…"
    is UpdateState.UpToDate -> "Установлена последняя версия"
    is UpdateState.Available ->
        "Доступно обновление ${state.release.versionName} (${state.release.versionCode})"
    is UpdateState.Downloading -> "Скачиваем и проверяем APK с GitHub…"
    is UpdateState.Ready -> "Файл скачан и проверен — нажмите «Установить»"
    is UpdateState.Failed -> state.message
}

@Composable
private fun LogoutConfirmDialog(
    coordinator: FocusCoordinator,
    login: String?,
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
                text = if (!login.isNullOrBlank()) {
                    "Аккаунт «$login» будет удалён с устройства. Понадобится войти заново."
                } else {
                    "Токен и данные аккаунта будут удалены. Понадобится войти заново."
                },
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
