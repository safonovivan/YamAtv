@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.safonov.yamatv14.AppContainer
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.api.UnauthorizedException
import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.data.model.WaveTuning
import com.safonov.yamatv14.data.rotor.RotorTheme
import com.safonov.yamatv14.data.settings.WaveMode
import com.safonov.yamatv14.data.trends.TrendsItem
import com.safonov.yamatv14.data.trends.TrendsItemKind
import com.safonov.yamatv14.data.update.UpdateRelease
import com.safonov.yamatv14.data.update.UpdateState
import com.safonov.yamatv14.player.QueueKind
import com.safonov.yamatv14.ui.auth.AuthScreen
import com.safonov.yamatv14.ui.components.DemoItem
import com.safonov.yamatv14.ui.components.DemoRowData
import com.safonov.yamatv14.ui.components.Sidebar
import com.safonov.yamatv14.ui.detail.DetailKind
import com.safonov.yamatv14.ui.detail.DetailTarget
import com.safonov.yamatv14.ui.detail.DetailViewModel
import com.safonov.yamatv14.ui.focus.FocusCoordinator
import com.safonov.yamatv14.ui.focus.FocusRequestHost
import com.safonov.yamatv14.ui.focus.MarginBringIntoViewSpec
import com.safonov.yamatv14.ui.home.HomeViewModel
import com.safonov.yamatv14.ui.trends.TrendsViewModel
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.screens.AllItemsScreen
import com.safonov.yamatv14.ui.screens.DetailScreen
import com.safonov.yamatv14.ui.screens.HomeScreen
import com.safonov.yamatv14.ui.screens.LyricsScreen
import com.safonov.yamatv14.ui.screens.PlayerOverlay
import com.safonov.yamatv14.ui.screens.SectionScreen
import com.safonov.yamatv14.ui.screens.TrendsAllScreen
import com.safonov.yamatv14.ui.screens.TrendsMixScreen
import com.safonov.yamatv14.ui.screens.TrendsScreen
import com.safonov.yamatv14.ui.screens.WaveTuningDialog
import com.safonov.yamatv14.ui.screens.GENRES_TOP_KEY
import com.safonov.yamatv14.ui.screens.LYRICS_QUEUE_KEY_PREFIX
import com.safonov.yamatv14.ui.screens.PLAYER_LYRICS_KEY
import com.safonov.yamatv14.ui.screens.PLAYER_QUEUE_KEY_PREFIX
import com.safonov.yamatv14.ui.screens.PLAYER_SLOT
import com.safonov.yamatv14.ui.screens.buildHomeRows
import com.safonov.yamatv14.ui.screens.detailTopKey
import com.safonov.yamatv14.ui.screens.detailTrackKey
import com.safonov.yamatv14.ui.theme.Yam
import com.safonov.yamatv14.ui.update.AutoUpdateDialog

/** За сколько треков до конца очереди Волны догружается следующая порция. */
private const val WAVE_PRELOAD_THRESHOLD = 2

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as YamAtvApp).container
    val scope = rememberCoroutineScope()
    val authState by container.authStore.state.collectAsStateWithLifecycle()
    val startup = remember {
        val token = container.authStore.getToken()
        val notice = container.authStore.takeNotice()
        Pair(token, notice)
    }
    var authorized by remember { mutableStateOf(startup.first != null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var authNotice by remember { mutableStateOf(startup.second) }
    var addAccountOpen by remember { mutableStateOf(false) }

    // Автопроверка обновлений при запуске: не чаще раза в 24 часа, ошибки молчаливые.
    LaunchedEffect(Unit) {
        container.updateManager.autoCheckIfDue()
    }

    // P10-07: после входа (или истечения токена) получаем профиль активного аккаунта и аватар.
    LaunchedEffect(authorized) {
        if (!authorized) return@LaunchedEffect
        val pending = container.authStore.getPendingToken()
        val token = pending ?: container.authStore.getToken()
        if (token == null) {
            authorized = false
            return@LaunchedEffect
        }
        val fallbackAvatar = container.authStore.getAccount()?.avatarUrl
        runCatching { container.api.accountProfile(token, fallbackAvatar) }
            .onSuccess { profile ->
                accountError = null
                if (pending != null) {
                    if (!container.authStore.completeLogin(token, profile)) {
                        container.authStore.clearPendingToken()
                        accountError = "Можно добавить не больше 3 аккаунтов."
                    }
                } else {
                    container.authStore.updateActiveAccount(profile)
                }
            }
            .onFailure { error ->
                if (error is UnauthorizedException) {
                    container.player.stopAndClear()
                    if (pending != null) {
                        container.authStore.clearPendingToken()
                    } else {
                        container.authStore.getActiveUid()?.let { uid ->
                            container.authStore.removeAccount(uid)
                        }
                    }
                    if (container.authStore.getToken() == null) {
                        container.focus.reset()
                        accountError = null
                        authNotice = "Сессия истекла. Войдите снова."
                        authorized = false
                    } else {
                        accountError = "Сессия аккаунта истекла. Открыт другой аккаунт."
                    }
                } else {
                    accountError = error.message?.takeIf { it.isNotBlank() }
                        ?: "Не удалось выполнить запрос. Проверьте подключение."
                }
            }
    }

    fun finishAddAccount() {
        addAccountOpen = false
        scope.launch {
            val token = container.authStore.getPendingToken()
            if (token == null) {
                accountError = "Не удалось получить токен. Попробуйте снова."
                container.focus.request("settings:account:add", fallback = "settings:logout")
                return@launch
            }
            runCatching { container.api.accountProfile(token) }
                .onSuccess { profile ->
                    if (container.authStore.completeLogin(token, profile)) {
                        accountError = null
                        container.player.stopAndClear()
                        container.focus.request("settings:account:${profile.uid}", fallback = "settings:logout")
                    } else {
                        container.authStore.clearPendingToken()
                        accountError = "Можно добавить не больше 3 аккаунтов."
                        container.focus.request("settings:account:add", fallback = "settings:logout")
                    }
                }
                .onFailure { error ->
                    container.authStore.clearPendingToken()
                    accountError = if (error is UnauthorizedException) {
                        "Не удалось войти. Попробуйте снова."
                    } else {
                        error.message?.takeIf { it.isNotBlank() } ?: "Не удалось войти в аккаунт."
                    }
                    container.focus.request("settings:account:add", fallback = "settings:logout")
                }
        }
    }

    val account = authState.activeAccount
    if (!authorized) {
        AuthScreen(
            storageError = container.authStore.initError,
            notice = authNotice,
            onToken = { token -> container.authStore.storePendingToken(token) },
            onAuthorized = {
                authNotice = null
                accountError = null
                authorized = true
            }
        )
    } else {
        Box(Modifier.fillMaxSize()) {
            AuthorizedRoot(
                container = container,
                account = account,
                accounts = authState.accounts,
                accountError = accountError,
                onSelectAccount = { uid ->
                    if (uid != container.authStore.getActiveUid() &&
                        container.authStore.setActiveAccount(uid)
                    ) {
                        container.player.stopAndClear()
                        accountError = null
                    }
                },
                onAddAccount = { addAccountOpen = true },
                onLogout = {
                    val uid = container.authStore.getActiveUid()
                    if (uid != null) {
                        container.player.stopAndClear()
                        container.authStore.removeAccount(uid)
                        accountError = null
                        if (container.authStore.getAccounts().isEmpty()) {
                            container.focus.reset()
                            authNotice = null
                            authorized = false
                        }
                    }
                }
            )
            if (addAccountOpen) {
                AuthScreen(
                    storageError = container.authStore.initError,
                    notice = null,
                    onToken = { token -> container.authStore.storePendingToken(token) },
                    onAuthorized = { finishAddAccount() },
                    onCancel = {
                        addAccountOpen = false
                        container.authStore.clearPendingToken()
                        container.focus.request("settings:account:add", fallback = "settings:logout")
                    }
                )
            }
        }
    }
}

@Composable
private fun AuthorizedRoot(
    container: AppContainer,
    account: AuthAccount?,
    accounts: List<AuthAccount>,
    accountError: String?,
    onSelectAccount: (Long) -> Unit,
    onAddAccount: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    RequestNotificationsPermissionOnce()
    val coordinator = container.focus
    val token = container.authStore.getToken().orEmpty()
    val homeViewModel: HomeViewModel = viewModel(key = "home-$token")
    val homeState by homeViewModel.state.collectAsStateWithLifecycle()
    val trendsViewModel: TrendsViewModel = viewModel(key = "trends-$token")
    val trendsState by trendsViewModel.state.collectAsStateWithLifecycle()
    val tuningError by homeViewModel.tuningError.collectAsStateWithLifecycle()
    val likeError by homeViewModel.likeError.collectAsStateWithLifecycle()
    val homeToast by homeViewModel.toast.collectAsStateWithLifecycle()
    val homeRows = remember(homeState) { buildHomeRows(homeState) }
    val rowLimit by container.rowLimit.limit.collectAsStateWithLifecycle()
    val waveMode by container.waveMode.mode.collectAsStateWithLifecycle()
    val rotorSelection by container.rotorSelection.selection.collectAsStateWithLifecycle()
    val updateState by container.updateManager.state.collectAsStateWithLifecycle()
    val detailViewModel: DetailViewModel = viewModel()
    val detailState by detailViewModel.state.collectAsStateWithLifecycle()
    val player = container.player
    // P14-01: состояние экрана «Текст» (тексты песен).
    val lyricsState by container.lyrics.state.collectAsStateWithLifecycle()
    // Позиция обновляется каждые 500 мс; навигации и оверлею она не нужна — отсекаем тики,
    // а живую позицию для индикатора собирает сам оверлей.
    val playerState by remember(player) {
        player.state
            .map { it.copy(positionMs = 0L, durationMs = 0L) }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(
        initialValue = player.state.value.copy(positionMs = 0L, durationMs = 0L)
    )

    DisposableEffect(Unit) {
        onDispose { detailViewModel.close() }
    }

    LaunchedEffect(Unit) {
        player.connect()
    }

    LaunchedEffect(account?.uid, token) {
        val uid = account?.uid ?: 0L
        if (uid > 0) homeViewModel.load(uid)
    }

    // Тост с результатом ручного обновления Главной (долгий OK на «Главная» в сайдбаре).
    LaunchedEffect(homeToast) {
        val message = homeToast ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        homeViewModel.consumeToast()
    }

    // Если после обновления полос Главной исчез элемент (полоса или карточка), на котором был
    // фокус, — возвращаем фокус на первый элемент Главной (N-07).
    LaunchedEffect(homeRows) {
        val key = coordinator.currentKey ?: return@LaunchedEffect
        if (!key.startsWith("home:row:")) return@LaunchedEffect
        val rowId = key.removePrefix("home:row:").substringBefore(":")
        val row = homeRows.firstOrNull { it.id == rowId }
        val exists = row != null && (
            key == "home:row:$rowId:all" || row.items.any { "home:row:$rowId:${it.id}" == key }
            )
        if (!exists) coordinator.request(AppSection.HOME.firstFocusKey)
    }

    var section by rememberSaveable { mutableStateOf(AppSection.HOME) }
    var nestedPage by rememberSaveable { mutableStateOf<String?>(null) }
    var allRowId by rememberSaveable { mutableStateOf<String?>(null) }
    var originOnBack by rememberSaveable { mutableStateOf<String?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var playerOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    var detailKey by remember { mutableStateOf<String?>(null) }
    var detailOrigin by remember { mutableStateOf<String?>(null) }
    var trendsMixOrigin by remember { mutableStateOf<String?>(null) }
    var trendsMixAllOrigin by remember { mutableStateOf<String?>(null) }
    // R-083: «Настройки» открываются всегда с начала — счётчик открытий заставляет экран
    // сбросить прокрутку к шапке и поставить фокус на первый кружок аккаунта.
    var settingsResetSignal by remember { mutableStateOf(0) }
    var waveLoading by remember { mutableStateOf(false) }
    var waveLoadingMore by remember { mutableStateOf(false) }
    var waveRefreshInFlight by remember { mutableStateOf(false) }
    var waveError by remember { mutableStateOf<String?>(null) }
    var waveNotice by remember { mutableStateOf<String?>(null) }
    var waveSettingsOpen by remember { mutableStateOf(false) }
    var rotorThemes by remember { mutableStateOf<List<RotorTheme>>(emptyList()) }
    var dismissedUpdateVersion by rememberSaveable { mutableStateOf<String?>(null) }
    var updateFlowRelease by remember { mutableStateOf<UpdateRelease?>(null) }
    // Замечание к 1.0.1: после долгого OK на «Главная» фокус уходил в контент сразу, и отпускание
    // OK срабатывало как нажатие на новую карточку. Поэтому переход на Главную откладывается до
    // KeyUp: отпускание обрабатывает сама карточка сайдбара (сбрасывает свой isLongClick, без
    // onClick), а фокус переводится уже после события.
    var homeLongPressAwaitingRelease by remember { mutableStateOf(false) }
    val currentTrack = playerState.currentTrack
    val queueIsWave = playerState.kind == QueueKind.WAVE || playerState.kind == QueueKind.ROTOR
    val repository = container.repository

    // P10-06: каталог тем ротора загружается в IO-потоке при включённом режиме «Ротор».
    LaunchedEffect(waveMode) {
        if (waveMode == WaveMode.ROTOR) {
            rotorThemes = container.rotorCatalog.themes()
        }
    }
    val scope = rememberCoroutineScope()
    val stateHolder = rememberSaveableStateHolder()

    val nestedSection = nestedPage?.let { id -> AppSection.entries.firstOrNull { it.id == id } }
    val contentSection = nestedSection ?: section
    // «Тренды»: свежий запрос серверных лент при каждом входе в раздел.
    LaunchedEffect(contentSection) {
        if (contentSection == AppSection.TRENDS) trendsViewModel.load()
    }
    val allRow: DemoRowData? = allRowId?.let { id -> homeRows.firstOrNull { it.id == id } }
    val trendsAll = trendsState.all
    val trendsMix = trendsState.mix
    val trendsMixAll = trendsState.mixAll
    val detailTarget = detailState.target
    val activeDetailKey = detailKey?.takeIf { it == detailTarget?.key }
    val detailOpen = activeDetailKey != null
    val detailFirstKey = activeDetailKey?.let { key ->
        detailState.tracks.firstOrNull()?.let { track -> detailTrackKey(key, 0, track.id) }
    }
    val contentId = when {
        activeDetailKey != null -> "detail:$activeDetailKey"
        trendsMixAll != null -> "trendsall:${trendsMixAll.blockKey}"
        trendsMix != null -> "trendsmix:${trendsMix.key}"
        trendsAll != null -> "trendsall:${trendsAll.blockId}"
        allRow != null -> "all:${allRow.id}"
        else -> contentSection.id
    }
    val contentFirstKey = when {
        activeDetailKey != null -> detailFirstKey ?: detailTopKey(activeDetailKey)
        trendsMixAll != null -> "trendsall:${trendsMixAll.blockKey}:top"
        trendsMix != null -> "trendsmix:${trendsMix.key}:top"
        trendsAll != null -> "trendsall:${trendsAll.blockId}:top"
        allRow != null -> "all:${allRow.id}:${allRow.items.first().id}"
        else -> contentSection.entryFocusKey(accounts)
    }

    val marginPx = with(LocalDensity.current) { 24.dp.toPx() }
    val bringIntoViewSpec = remember(marginPx) { MarginBringIntoViewSpec(marginPx) }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
        FocusRequestHost(coordinator)

        fun focusContent(page: AppSection) {
            val slot = "content:${page.id}"
            // «Настройки» всегда открываются с начала (R-083): экран сам прокрутит список
            // к шапке и поставит фокус на первый кружок аккаунта.
            if (page == AppSection.SETTINGS) {
                settingsResetSignal += 1
                return
            }
            val saved = coordinator.recall(slot)
            val target = when {
                coordinator.isAttached(saved) -> saved
                else -> coordinator.firstAttached(slot) ?: page.firstFocusKey
            }
            coordinator.request(target, fallback = page.firstFocusKey)
        }

        fun openPlayer(originKey: String) {
            playerOrigin = originKey
            playerOpen = true
            coordinator.request(AppSection.PLAYER.firstFocusKey)
        }

        fun closePlayer() {
            val origin = playerOrigin ?: "sidebar:player"
            val immediate = coordinator.focusNow(origin)
            playerOpen = false
            playerOrigin = null
            waveSettingsOpen = false
            container.lyrics.close()
            if (!immediate) coordinator.request(origin)
        }

        fun openTrack(
            track: Track,
            tracks: List<Track>,
            originKey: String,
            kind: QueueKind,
            source: String? = null
        ) {
            val list = if (tracks.isEmpty()) listOf(track) else tracks
            val index = list.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: 0
            waveNotice = null
            waveSettingsOpen = false
            player.play(list, index, kind, source)
            openPlayer(originKey)
        }

        fun closeWaveSettings() {
            waveSettingsOpen = false
            val immediate = coordinator.focusNow("player:waveSettings")
            if (!immediate) coordinator.request("player:waveSettings")
        }

        fun preloadWaveIfNeeded() {
            val st = player.state.value
            val isWaveLike = st.kind == QueueKind.WAVE || st.kind == QueueKind.ROTOR
            if (!isWaveLike || waveLoadingMore || waveRefreshInFlight) return
            if (st.queue.lastIndex - st.currentIndex > WAVE_PRELOAD_THRESHOLD) return
            waveLoadingMore = true
            val kind = st.kind
            scope.launch {
                val result = runCatching {
                    if (kind == QueueKind.ROTOR) repository.rotorMore() else repository.waveMore()
                }
                waveLoadingMore = false
                result.onSuccess { fresh ->
                    if (fresh.isNotEmpty() && !waveRefreshInFlight) {
                        player.appendTracks(fresh)
                        waveNotice = null
                    }
                }.onFailure { error ->
                    waveNotice = error.message?.takeIf { it.isNotBlank() }
                        ?: if (kind == QueueKind.ROTOR) "Не удалось догрузить Ротор" else "Не удалось догрузить Волну"
                }
            }
        }

        fun refreshWaveAfterTuning() {
            val st = player.state.value
            if (st.kind != QueueKind.WAVE || st.queue.isEmpty() || st.currentTrack == null) return
            if (waveRefreshInFlight) return
            waveRefreshInFlight = true
            scope.launch {
                val result = runCatching { repository.waveQueue() }
                waveRefreshInFlight = false
                result.onSuccess { tracks ->
                    if (tracks.isNotEmpty() && player.state.value.kind == QueueKind.WAVE) {
                        player.replaceWaveQueue(tracks)
                        waveNotice = null
                    }
                }.onFailure { error ->
                    waveNotice = error.message?.takeIf { it.isNotBlank() }
                        ?: "Настройки сохранены, но обновить Волну не удалось"
                }
            }
        }

        /**
         * Применение настроек Волны (P9-02): сохранение на сервере, закрытие диалога и
         * немедленное обновление очереди уже играющей Волны под новые настройки.
         */
        fun applyWaveTuning(tuning: WaveTuning) {
            homeViewModel.applyTuning(tuning) {
                closeWaveSettings()
                refreshWaveAfterTuning()
            }
        }

        fun startClassicWave(openOverlay: Boolean) {
            if (waveLoading) return
            waveLoading = true
            waveError = null
            scope.launch {
                val result = runCatching { repository.waveQueue() }
                waveLoading = false
                result.onSuccess { tracks ->
                    if (tracks.isEmpty()) {
                        waveError = "Не удалось получить треки Волны. Попробуйте ещё раз."
                    } else {
                        waveNotice = null
                        waveSettingsOpen = false
                        player.play(tracks, 0, QueueKind.WAVE, "Моя волна")
                        if (openOverlay) openPlayer(AppSection.HOME.firstFocusKey)
                    }
                }.onFailure { error ->
                    waveError = error.message?.takeIf { it.isNotBlank() }
                        ?: "Не удалось запустить Волну. Попробуйте ещё раз."
                }
            }
        }

        /** Запуск Ротор-волны по выбранной теме (P10-06): seeds → очередь → воспроизведение. */
        fun startRotorWave(theme: RotorTheme, openOverlay: Boolean) {
            if (waveLoading) return
            waveLoading = true
            waveError = null
            scope.launch {
                val result = runCatching { repository.rotorQueue(theme.seeds) }
                waveLoading = false
                result.onSuccess { tracks ->
                    if (tracks.isEmpty()) {
                        waveError = "Не удалось запустить Ротор. Попробуйте ещё раз."
                    } else {
                        waveNotice = null
                        waveSettingsOpen = false
                        player.play(tracks, 0, QueueKind.ROTOR, "Моя волна: ${theme.title}")
                        if (openOverlay) openPlayer(AppSection.HOME.firstFocusKey)
                    }
                }.onFailure { error ->
                    waveNotice = error.message?.takeIf { it.isNotBlank() }
                        ?: "Не удалось запустить Ротор. Попробуйте ещё раз."
                }
            }
        }

        fun startWave() {
            val theme = if (waveMode == WaveMode.ROTOR) rotorSelection.activeRotorTheme else null
            if (theme != null) {
                startRotorWave(theme, openOverlay = true)
            } else {
                startClassicWave(openOverlay = true)
            }
        }

        /** Выбор темы в списке ротора: закрепляем тему и сразу запускаем её в плеере. */
        fun selectRotorTheme(theme: RotorTheme) {
            container.rotorSelection.selectTheme(theme)
            closeWaveSettings()
            startRotorWave(theme, openOverlay = false)
        }

        /** «Классика волны» (разнообразие/настроение/язык — любое) из списка ротора. */
        fun selectClassicWave() {
            container.rotorSelection.selectClassic()
            homeViewModel.applyTuning(WaveTuning()) {
                closeWaveSettings()
                startClassicWave(openOverlay = false)
            }
        }

        fun playerPrev() {
            waveNotice = null
            player.previous()
        }

        fun playerNext() {
            val st = player.state.value
            if (st.queue.isEmpty()) return
            val current = st.currentTrack ?: return
            waveNotice = null
            val isWaveLike = st.kind == QueueKind.WAVE || st.kind == QueueKind.ROTOR
            if (!isWaveLike) {
                player.next()
                return
            }
            if (st.kind == QueueKind.WAVE) {
                scope.launch {
                    runCatching { repository.waveSkip(current.id) }.onFailure { error ->
                        waveNotice = error.message?.takeIf { it.isNotBlank() }
                            ?: "Не удалось отправить пропуск"
                    }
                }
            }
            if (st.currentIndex < st.queue.lastIndex) {
                player.next()
                preloadWaveIfNeeded()
            } else if (!waveLoadingMore) {
                waveLoadingMore = true
                val kind = st.kind
                scope.launch {
                    val result = runCatching {
                        if (kind == QueueKind.ROTOR) repository.rotorMore() else repository.waveMore()
                    }
                    waveLoadingMore = false
                    result.onSuccess { fresh ->
                        if (fresh.isNotEmpty()) {
                            player.appendTracks(fresh)
                            player.next()
                        }
                    }.onFailure { error ->
                        waveNotice = error.message?.takeIf { it.isNotBlank() }
                            ?: if (kind == QueueKind.ROTOR) "Не удалось догрузить Ротор" else "Не удалось догрузить Волну"
                    }
                }
            }
        }

        fun closeDetail() {
            val origin = detailOrigin
            detailKey = null
            detailOrigin = null
            detailViewModel.close()
            if (origin != null) coordinator.request(origin)
        }

        fun openItem(rowId: String, item: DemoItem, originKey: String) {
            if (rowId == "likes") {
                val tracks = homeState.likedTracks
                val track = tracks.firstOrNull { it.id == item.id } ?: return
                openTrack(track, tracks, originKey, QueueKind.LIKES, "Мне нравится")
                return
            }
            if (rowId == "hits") {
                val tracks = homeState.chartTracks
                val track = tracks.firstOrNull { it.id == item.id } ?: return
                openTrack(track, tracks, originKey, QueueKind.HITS, "Хиты")
                return
            }
            val target = when (rowId) {
                "playlists" -> {
                    val ownerUid = item.id.substringBefore('_').toLongOrNull() ?: return
                    val kind = item.id.substringAfter('_', "").toIntOrNull() ?: return
                    DetailTarget(
                        key = "playlist:$ownerUid:$kind",
                        kind = DetailKind.PLAYLIST,
                        title = item.title,
                        subtitle = item.subtitle,
                        ownerUid = ownerUid,
                        playlistKind = kind
                    )
                }
                "new" -> {
                    val prefix = "album_"
                    if (!item.id.startsWith(prefix)) return
                    val albumId = item.id.removePrefix(prefix)
                    if (albumId.isBlank()) return
                    DetailTarget(
                        key = "album:$albumId",
                        kind = DetailKind.ALBUM,
                        title = item.title,
                        subtitle = item.subtitle,
                        albumId = albumId
                    )
                }
                else -> null
            } ?: return
            detailViewModel.open(target)
            detailKey = target.key
            detailOrigin = originKey
            // Сразу переводим фокус на якорь в шапке детального экрана: пока грузятся
            // треки, в контенте нет других фокусируемых элементов, и без этого фокус
            // на кадр падал бы на «Главную» в сайдбаре.
            coordinator.request(detailTopKey(target.key))
        }

        fun openDetail(target: DetailTarget, originKey: String) {
            detailViewModel.open(target)
            detailKey = target.key
            detailOrigin = originKey
            coordinator.request(detailTopKey(target.key))
        }

        /** Открытие карточки ленты «Трендов»: плейлист/альбом — детальный экран, трек — очередь. */
        fun openTrendsItem(blockId: String, item: TrendsItem, originKey: String) {
            when (item.kind) {
                TrendsItemKind.PLAYLIST -> {
                    if (item.ownerUid <= 0L || item.playlistKind <= 0) return
                    openDetail(
                        target = DetailTarget(
                            key = "playlist:${item.ownerUid}:${item.playlistKind}",
                            kind = DetailKind.PLAYLIST,
                            title = item.title,
                            subtitle = item.subtitle,
                            ownerUid = item.ownerUid,
                            playlistKind = item.playlistKind
                        ),
                        originKey = originKey
                    )
                }
                TrendsItemKind.ALBUM -> {
                    if (item.albumId.isBlank()) return
                    openDetail(
                        target = DetailTarget(
                            key = "album:${item.albumId}",
                            kind = DetailKind.ALBUM,
                            title = item.title,
                            subtitle = item.subtitle,
                            albumId = item.albumId
                        ),
                        originKey = originKey
                    )
                }
                TrendsItemKind.TRACK -> {
                    val track = item.track ?: return
                    val block = trendsState.blocks.firstOrNull { it.id == blockId }
                    val tracks = block?.items
                        ?.mapNotNull { if (it.kind == TrendsItemKind.TRACK) it.track else null }
                        ?.ifEmpty { null }
                        ?: listOf(track)
                    openTrack(track, tracks, originKey, QueueKind.HITS, "Тренды")
                }
                TrendsItemKind.MIX -> {
                    if (item.deeplink.isBlank()) return
                    trendsMixOrigin = originKey
                    trendsViewModel.openMix(item)
                    val key = "trendsmix:${item.id}:top"
                    coordinator.request(key, fallback = key)
                }
                else -> Unit
            }
        }

        fun closeTrendsMix() {
            val origin = trendsMixOrigin
            trendsMixOrigin = null
            trendsViewModel.closeMix()
            if (origin != null) coordinator.request(origin, fallback = origin)
        }

        /** «Все» полосы подборки: полный список по `source.uri` блока с `?count=`. */
        fun openTrendsMixAll(blockId: String) {
            val mix = trendsState.mix ?: return
            val blockKey = "${mix.key}/$blockId"
            trendsMixAllOrigin = "trendsmix:${mix.key}:$blockId:all"
            trendsViewModel.openMixAll(mix.key, blockId)
            val key = "trendsall:$blockKey:top"
            coordinator.request(key, fallback = key)
        }

        fun closeTrendsMixAll() {
            val origin = trendsMixAllOrigin
            trendsMixAllOrigin = null
            trendsViewModel.closeMixAll()
            if (origin != null) coordinator.request(origin, fallback = origin)
        }

        /** «Все» ленты «Трендов»: полный список по `/landing/block/{blockId}/entities`. */
        fun openTrendsAll(blockId: String) {
            trendsViewModel.openAll(blockId)
            val key = "trendsall:$blockId:top"
            coordinator.request(key, fallback = key)
        }

        fun closeTrendsAll() {
            val blockId = trendsState.all?.blockId
            trendsViewModel.closeAll()
            val origin = blockId?.let { "trends:row:$it:all" }
            if (origin != null) coordinator.request(origin, fallback = origin)
        }

        fun openSection(target: AppSection, originKey: String) {
            if (trendsState.all != null) trendsViewModel.closeAll()
            if (trendsState.mix != null) trendsViewModel.closeMix()
            trendsMixOrigin = null
            trendsMixAllOrigin = null
            if (target == AppSection.PLAYER) {
                openPlayer(originKey)
                return
            }
            if (detailKey == null && target == section && nestedPage == null && allRowId == null) {
                focusContent(target)
                return
            }
            detailKey = null
            detailOrigin = null
            detailViewModel.close()
            originOnBack = if (target == AppSection.HOME) null else originKey
            nestedPage = null
            allRowId = null
            section = target
            val slot = "content:${target.id}"
            // «Настройки» всегда открываются с начала (R-083): сбрасываем сохранённую
            // прокрутку списка и ставим фокус на первый кружок аккаунта.
            if (target == AppSection.SETTINGS) {
                stateHolder.removeState(target.id)
                settingsResetSignal += 1
                val entry = target.entryFocusKey(accounts)
                coordinator.request(entry, fallback = target.firstFocusKey)
                return
            }
            coordinator.request(coordinator.recall(slot) ?: target.firstFocusKey, fallback = target.firstFocusKey)
        }

        fun openNested(page: AppSection, originKey: String) {
            // Без фокуса на «Главной»: целевой элемент нового экрана получает фокус
            // через штатный FocusRequestHost (LaunchedEffect).
            detailKey = null
            detailOrigin = null
            detailViewModel.close()
            originOnBack = originKey
            nestedPage = page.id
            allRowId = null
            val slot = "content:${page.id}"
            // «Жанры» сначала держат фокус на якоре в шапке (жанры грузятся с API),
            // затем экран сам переводит фокус на первый жанр.
            val entryKey = if (page == AppSection.GENRES) GENRES_TOP_KEY else page.firstFocusKey
            coordinator.request(coordinator.recall(slot) ?: entryKey, fallback = page.firstFocusKey)
        }

        fun openAll(row: DemoRowData, originKey: String) {
            detailKey = null
            detailOrigin = null
            detailViewModel.close()
            originOnBack = originKey
            nestedPage = null
            allRowId = row.id
            // P9-01: при каждом входе в «Все» с Главной начинаем список с первого элемента.
            // Сбрасываем только сохранённое состояние списка; возврат из открытого из «Все»
            // плейлиста/плеера идёт без openAll и по-прежнему возвращает фокус на исходный элемент.
            stateHolder.removeState("all:${row.id}")
            val firstKey = "all:${row.id}:${row.items.first().id}"
            coordinator.request(firstKey, fallback = firstKey)
        }

        fun goHomeByBack() {
            val origin = originOnBack
            originOnBack = null
            nestedPage = null
            allRowId = null
            detailKey = null
            detailOrigin = null
            detailViewModel.close()
            if (trendsState.mix != null) trendsViewModel.closeMix()
            trendsMixOrigin = null
            trendsMixAllOrigin = null
            section = AppSection.HOME
            val homeSlot = "content:${AppSection.HOME.id}"
            val homeFallback = coordinator.recall(homeSlot) ?: AppSection.HOME.firstFocusKey
            val target = origin ?: homeFallback
            if (origin != null && origin.startsWith("sidebar:")) {
                // Возврат в раздел с сайдбара: фокус сразу на постоянный пункт-инициатор.
                if (!coordinator.focusNow(origin)) {
                    coordinator.request(target, fallback = homeFallback)
                }
            } else {
                // Возврат с вложенной страницы (Жанры / Все): целевой элемент получит фокус
                // через штатный FocusRequestHost, без промежуточного фокуса на «Главной».
                coordinator.request(target, fallback = homeFallback)
            }
        }

        // Автообновление (как в book-receipts): показываем диалог на Главной без оверлеев.
        val updateMainVisible = section == AppSection.HOME && nestedPage == null && allRowId == null &&
            !detailOpen && !playerOpen && !waveSettingsOpen
        val autoAvailable = (updateState as? UpdateState.Available)
            ?.takeIf { !it.manual && it.release.versionName != dismissedUpdateVersion }
        val autoRelease: UpdateRelease? = when {
            updateFlowRelease != null &&
                (updateState is UpdateState.Downloading || updateState is UpdateState.Ready ||
                    updateState is UpdateState.Failed || updateState is UpdateState.Available) ->
                updateFlowRelease
            autoAvailable != null && updateFlowRelease == null -> autoAvailable.release
            else -> null
        }
        val showAutoDialog = updateMainVisible && autoRelease != null
        val autoDialogReturnKey = remember(showAutoDialog) {
            if (showAutoDialog) coordinator.currentKey else null
        }
        fun restoreFocusAfterUpdateDialog() {
            val returnKey = autoDialogReturnKey
            if (returnKey != null && returnKey != "update:primary" && returnKey != "update:secondary") {
                coordinator.request(returnKey, fallback = AppSection.HOME.firstFocusKey)
            } else {
                coordinator.request(AppSection.HOME.firstFocusKey)
            }
        }
        fun dismissAutoDialog() {
            val release = autoRelease ?: return
            dismissedUpdateVersion = release.versionName
            updateFlowRelease = null
            restoreFocusAfterUpdateDialog()
        }

        // Волна/Ротор: догружаем порцию заранее, в том числе при автопереходе между треками.
        LaunchedEffect(playerState.kind, playerState.currentIndex) {
            if ((playerState.kind == QueueKind.WAVE || playerState.kind == QueueKind.ROTOR) &&
                playerState.queue.isNotEmpty()
            ) {
                preloadWaveIfNeeded()
            }
        }

        // R1: стартовый фокус — первый элемент контента Главной.
        LaunchedEffect(Unit) {
            coordinator.request(
                coordinator.recall("content:${AppSection.HOME.id}") ?: AppSection.HOME.firstFocusKey
            )
        }

        // Back: плеер → детальный экран → вложенные/разделы → (на Главной) из контента в сайдбар → выход
        // только если фокус стоит на любой кнопке сайдбара.
        BackHandler(enabled = true) {
            val current = coordinator.currentKey
            when {
                showAutoDialog -> dismissAutoDialog()
                waveSettingsOpen -> closeWaveSettings()
                // P14-03: Back закрывает караоке; фокус возвращается на элемент плеера, где он
                // был до открытия караоке (эффект ниже), без жёсткой привязки к кнопке.
                lyricsState.visible -> container.lyrics.close()
                playerOpen -> closePlayer()
                detailOpen -> closeDetail()
                trendsMixAll != null -> closeTrendsMixAll()
                trendsMix != null -> closeTrendsMix()
                trendsAll != null -> closeTrendsAll()
                nestedPage != null || allRowId != null || section != AppSection.HOME -> goHomeByBack()
                current != null && current.startsWith("sidebar:") -> activity?.finish()
                else -> coordinator.request("sidebar:${section.id}")
            }
        }

        // Видимые кнопки ряда плеера в порядке слева направо: пульт ходит по этому списку
        // явно, а не автотрассировкой Compose (иначе Left с Play/Pause уходил в сайдбар за оверлеем).
        val overlayControlKeys = buildList {
            // P14-01: кнопка «Текст» — слева от Prev.
            if (currentTrack != null) add(PLAYER_LYRICS_KEY)
            add("player:prev")
            add(AppSection.PLAYER.firstFocusKey)
            add("player:next")
            if (currentTrack != null) add("player:like")
            if (currentTrack != null && playerState.supportsRepeatShuffle) {
                add("player:repeat")
                add("player:shuffle")
            }
            if (currentTrack != null && queueIsWave) add("player:waveSettings")
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Yam.Background)
                .onPreviewKeyEvent { event ->
                    if (homeLongPressAwaitingRelease &&
                        event.type == KeyEventType.KeyUp &&
                        (event.key == Key.DirectionCenter || event.key == Key.Enter)
                    ) {
                        homeLongPressAwaitingRelease = false
                        // Переход на Главную — после KeyUp; событие не гасим, чтобы карточка
                        // сайдбара сама сбросила isLongClick и не вызвала onClick.
                        openSection(AppSection.HOME, "sidebar:home")
                        false
                    } else if (waveSettingsOpen || showAutoDialog) {
                        false
                    } else {
                        handleDpad(
                            event,
                            section,
                            contentId,
                            contentFirstKey,
                            coordinator,
                            playerOpen,
                            overlayControlKeys,
                            playerState.queue.size,
                            playerState.currentIndex,
                            lyricsVisible = lyricsState.visible,
                            reopenLyrics = { container.lyrics.reopenCurrent() }
                        )
                    }
                }
        ) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(
                    selected = if (playerOpen) AppSection.PLAYER else section,
                    coordinator = coordinator,
                    onSelect = { target -> openSection(target, "sidebar:${target.id}") },
                    onHomeLongClick = {
                        homeLongPressAwaitingRelease = true
                        homeViewModel.refreshHome(account?.uid ?: 0L)
                    }
                )
                Box(Modifier.weight(1f).fillMaxSize()) {
                    stateHolder.SaveableStateProvider(contentId) {
                        when {
                            detailOpen && detailTarget != null -> DetailScreen(
                                target = detailTarget,
                                tracks = detailState.tracks,
                                loading = detailState.loading,
                                error = detailState.error,
                                coordinator = coordinator,
                                onTrackClick = { track, originKey ->
                                    val kind = if (detailTarget.kind == DetailKind.ALBUM) {
                                        QueueKind.ALBUM
                                    } else {
                                        QueueKind.PLAYLIST
                                    }
                                    val title = detailTarget.title.trim()
                                    val source = when {
                                        title.isEmpty() && kind == QueueKind.ALBUM -> "Альбом"
                                        title.isEmpty() -> "Плейлист"
                                        kind == QueueKind.ALBUM -> "Альбом «$title»"
                                        else -> "Плейлист «$title»"
                                    }
                                    openTrack(track, detailState.tracks, originKey, kind, source)
                                }
                            )
                            trendsMixAll != null -> TrendsAllScreen(
                                blockId = trendsMixAll.blockKey,
                                title = trendsMixAll.title,
                                items = trendsMixAll.items,
                                loading = trendsMixAll.loading,
                                error = trendsMixAll.error,
                                coordinator = coordinator,
                                onRetry = { trendsViewModel.retryMixAll() },
                                onItemClick = { item, key ->
                                    openTrendsItem(trendsMixAll.blockId, item, key)
                                }
                            )
                            trendsMix != null -> TrendsMixScreen(
                                mixKey = trendsMix.key,
                                title = trendsMix.title,
                                blocks = trendsMix.blocks,
                                loading = trendsMix.loading,
                                error = trendsMix.error,
                                coordinator = coordinator,
                                onRetry = { trendsViewModel.retryMix() },
                                onSeeAll = { blockId -> openTrendsMixAll(blockId) },
                                onItemClick = { blockId, item, key ->
                                    openTrendsItem(blockId, item, key)
                                }
                            )
                            trendsAll != null -> TrendsAllScreen(
                                blockId = trendsAll.blockId,
                                title = trendsAll.title,
                                items = trendsAll.items,
                                loading = trendsAll.loading,
                                error = trendsAll.error,
                                coordinator = coordinator,
                                onRetry = { trendsViewModel.retryAll() },
                                onItemClick = { item, key ->
                                    openTrendsItem(trendsAll.blockId, item, key)
                                }
                            )
                            allRow != null -> AllItemsScreen(
                                row = allRow,
                                coordinator = coordinator,
                                onItemClick = { item ->
                                    openItem(allRow.id, item, "all:${allRow.id}:${item.id}")
                                }
                            )
                            contentSection == AppSection.HOME -> HomeScreen(
                                coordinator = coordinator,
                                account = account,
                                accountError = accountError,
                                rows = homeRows,
                                rowLimit = rowLimit,
                                waveTuning = homeState.waveTuning,
                                waveLoading = waveLoading,
                                waveError = waveError,
                                homeError = homeState.error,
                                onStartWave = { startWave() },
                                onOpenGenres = { origin -> openNested(AppSection.GENRES, origin) },
                                onOpenAll = { rowId, origin ->
                                    val row = homeRows.firstOrNull { it.id == rowId }
                                    if (row != null) openAll(row, origin)
                                },
                                onOpenItem = { rowId, item, originKey ->
                                    openItem(rowId, item, originKey)
                                }
                            )
                            contentSection == AppSection.TRENDS -> TrendsScreen(
                                coordinator = coordinator,
                                blocks = trendsState.blocks,
                                loading = trendsState.loading,
                                error = trendsState.error,
                                onRetry = { trendsViewModel.load() },
                                onOpenAll = { blockId -> openTrendsAll(blockId) },
                                onOpenItem = { blockId, item, originKey ->
                                    openTrendsItem(blockId, item, originKey)
                                }
                            )
                            contentSection == AppSection.PLAYER -> Unit
                            else -> SectionScreen(
                                section = contentSection,
                                coordinator = coordinator,
                                account = account,
                                accounts = accounts,
                                accountError = accountError,
                                onSelectAccount = onSelectAccount,
                                onAddAccount = onAddAccount,
                                onLogout = onLogout,
                                onOpenSearchTrack = { track, queue, originKey ->
                                    openTrack(track, queue, originKey, QueueKind.SEARCH, "Поиск")
                                },
                                onOpenHistoryTrack = { track, queue, originKey ->
                                    openTrack(track, queue, originKey, QueueKind.HISTORY, "История")
                                },
                                onOpenGenreFlow = { queue, originKey, genreTitle ->
                                    if (queue.isNotEmpty()) {
                                        val name = genreTitle.trim()
                                        val source = if (name.isEmpty()) "Жанры" else "Жанры: $name"
                                        openTrack(queue.first(), queue, originKey, QueueKind.GENRE, source)
                                    }
                                },
                                overlayOpen = playerOpen,
                                settingsResetSignal = settingsResetSignal
                            )
                        }
                    }
                }
            }
            if (playerOpen) {
                // Живая позицию/длительность собирает оверлей, а не AppRoot — чтобы
                // тиках 500 мс не перерисовывался весь экран.
                val livePlayerState by player.state.collectAsStateWithLifecycle()
                val liveTrack = livePlayerState.currentTrack
                // P14-01/P14-02: смена трека — отмена запроса; если караоке открыто или кнопка
                // «Текст» зафиксирована — загрузка текста нового трека и автопоказ при наличии.
                LaunchedEffect(liveTrack?.id) {
                    container.lyrics.onTrackChanged(liveTrack)
                }
                // P14-03: после закрытия караоке (Back или автозакрытие на треке без текста) фокус
                // возвращается на тот элемент плеера, где он был до открытия караоке — кнопка
                // «Текст», play/pause, next/prev, карточка очереди и т.п.; без жёсткой привязки
                // и без запасного варианта.
                var lyricsWasVisible by remember { mutableStateOf(false) }
                LaunchedEffect(lyricsState.visible) {
                    if (lyricsState.visible) {
                        lyricsWasVisible = true
                    } else if (lyricsWasVisible) {
                        lyricsWasVisible = false
                        val target = coordinator.recall(PLAYER_SLOT)
                        if (target != null && coordinator.isAttached(target)) {
                            coordinator.request(target)
                        }
                    }
                }
                PlayerOverlay(
                    coordinator = coordinator,
                    currentTrack = liveTrack,
                    queue = livePlayerState.queue,
                    currentIndex = livePlayerState.currentIndex,
                    liked = liveTrack?.let { track ->
                        homeState.likedTracks.any { it.id == track.id }
                    } ?: false,
                    likeError = likeError,
                    notice = waveNotice,
                    playerError = livePlayerState.error,
                    showWaveSettings = (livePlayerState.kind == QueueKind.WAVE ||
                        livePlayerState.kind == QueueKind.ROTOR) && liveTrack != null,
                    showRepeatShuffle = livePlayerState.supportsRepeatShuffle && liveTrack != null,
                    isPlaying = livePlayerState.isPlaying,
                    isBuffering = livePlayerState.isBuffering,
                    positionMs = livePlayerState.positionMs,
                    durationMs = livePlayerState.durationMs,
                    repeatMode = livePlayerState.repeatMode,
                    shuffleEnabled = livePlayerState.shuffleEnabled,
                    lyricsPinned = lyricsState.pinned,
                    source = livePlayerState.source,
                    onTogglePlayPause = { player.togglePlayPause() },
                    onToggleLike = {
                        liveTrack?.let { track ->
                            homeViewModel.toggleLike(account?.uid ?: 0L, track)
                        }
                    },
                    onPrev = { playerPrev() },
                    onNext = { playerNext() },
                    onCycleRepeat = { player.cycleRepeat() },
                    onToggleShuffle = { player.toggleShuffle() },
                    onOpenWaveSettings = { waveSettingsOpen = true },
                    onOpenLyrics = { liveTrack?.let { track -> container.lyrics.togglePin(track) } },
                    onSelectQueue = { index -> player.selectQueueItem(index) }
                )
                if (lyricsState.visible) {
                    // P14-02: полноэкранное караоке поверх плеера: фазы (круги/строки → отсчёт
                    // 3-2-1 → крупные строки), фон плеера и очередь внизу (Back — назад).
                    LyricsScreen(
                        track = liveTrack,
                        lines = lyricsState.lines,
                        positionMs = livePlayerState.positionMs,
                        isPlaying = livePlayerState.isPlaying,
                        loading = lyricsState.loading,
                        queue = livePlayerState.queue,
                        currentIndex = livePlayerState.currentIndex,
                        coordinator = coordinator,
                        onSelectQueue = { index -> player.selectQueueItem(index) }
                    )
                }
            }
            if (playerOpen && waveSettingsOpen) {
                WaveTuningDialog(
                    tuning = homeState.waveTuning,
                    error = tuningError,
                    mode = waveMode,
                    rotorSelection = rotorSelection,
                    rotorThemes = rotorThemes,
                    coordinator = coordinator,
                    onApply = { tuning -> applyWaveTuning(tuning) },
                    onSelectClassic = { selectClassicWave() },
                    onSelectRotorTheme = { theme -> selectRotorTheme(theme) },
                    onClearError = homeViewModel::clearTuningError
                )
            }
            if (showAutoDialog && autoRelease != null) {
                AutoUpdateDialog(
                    manager = container.updateManager,
                    release = autoRelease,
                    state = updateState,
                    coordinator = coordinator,
                    onStartDownload = { release ->
                        updateFlowRelease = release
                        container.updateManager.download(release)
                    },
                    onDismiss = { dismissAutoDialog() },
                    onFinished = { dismissAutoDialog() }
                )
            }
        }
    }
}

/**
 * Однократный запрос разрешения на уведомления (Android 13+): нужно для уведомления-плеера
 * Media3. Отказ не ломает воспроизведение и медиа-кнопки; повторно не спрашиваем.
 */
@Composable
private fun RequestNotificationsPermissionOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) return@LaunchedEffect
        val prefs = context.getSharedPreferences(NOTIFICATIONS_PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)) return@LaunchedEffect
        prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, true).apply()
        runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}

private const val NOTIFICATIONS_PREFS = "ui_prefs"
private const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"

/**
 * D-pad правила R3/R4:
 * - Left с первого элемента контента уводит в сайдбар на активный пункт;
 * - Right из сайдбара возвращает в контент: на запомненный элемент, если он в композиции,
 *   иначе на первый видимый элемент контента (защита от «застрявшего» Right);
 * - в плеере (P5-04): Up/Down не выводят фокус из плеера; Down из ряда кнопок переводит
 *   в ленту очереди на текущий трек, Left/Right по ленте упираются в первый/последний трек,
 *   Up из ленты возвращает фокус на Play/Pause.
 */
private fun handleDpad(
    event: KeyEvent,
    section: AppSection,
    contentId: String,
    contentFirstKey: String,
    coordinator: FocusCoordinator,
    overlayOpen: Boolean,
    overlayControlKeys: List<String>,
    overlayQueueCount: Int = 0,
    overlayQueueIndex: Int = -1,
    lyricsVisible: Boolean = false,
    reopenLyrics: () -> Unit = {}
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val current = coordinator.currentKey ?: return false
    if (lyricsVisible) {
        // P14-02: экран «Текст» — фокус ходит только по очереди внизу; стрелки не трогают
        // плеер под экраном, Back закрывает экран (BackHandler выше).
        if (current.startsWith(LYRICS_QUEUE_KEY_PREFIX)) {
            val index = current.removePrefix(LYRICS_QUEUE_KEY_PREFIX).toIntOrNull() ?: return true
            return when (event.key) {
                Key.DirectionLeft -> {
                    if (index > 0) coordinator.request("$LYRICS_QUEUE_KEY_PREFIX${index - 1}")
                    true
                }
                Key.DirectionRight -> {
                    if (index < overlayQueueCount - 1) {
                        coordinator.request("$LYRICS_QUEUE_KEY_PREFIX${index + 1}")
                    }
                    true
                }
                Key.DirectionUp, Key.DirectionDown -> true
                else -> false
            }
        }
        return when (event.key) {
            Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight,
            Key.DirectionCenter, Key.Enter -> true
            else -> false
        }
    }
    if (overlayOpen) {
        if (current.startsWith(PLAYER_QUEUE_KEY_PREFIX)) {
            return when {
                event.key == Key.DirectionUp -> {
                    coordinator.request(AppSection.PLAYER.firstFocusKey)
                    true
                }
                event.key == Key.DirectionDown -> {
                    // P14-03: вниз из очереди плеера — снова караоке, если у трека есть текст.
                    reopenLyrics()
                    true
                }
                event.key == Key.DirectionLeft && current == "${PLAYER_QUEUE_KEY_PREFIX}0" -> true
                event.key == Key.DirectionRight &&
                    current == "${PLAYER_QUEUE_KEY_PREFIX}${overlayQueueCount - 1}" -> true
                else -> false
            }
        }
        val controlIndex = overlayControlKeys.indexOf(current)
        return when {
            event.key == Key.DirectionUp -> true
            event.key == Key.DirectionDown -> {
                if (overlayQueueCount > 0 && overlayQueueIndex in 0 until overlayQueueCount) {
                    coordinator.request("$PLAYER_QUEUE_KEY_PREFIX$overlayQueueIndex")
                }
                true
            }
            event.key == Key.DirectionLeft -> {
                if (controlIndex > 0) {
                    coordinator.request(overlayControlKeys[controlIndex - 1])
                } else if (controlIndex < 0) {
                    coordinator.request(AppSection.PLAYER.firstFocusKey)
                }
                true
            }
            event.key == Key.DirectionRight -> {
                if (controlIndex in 0 until overlayControlKeys.lastIndex) {
                    coordinator.request(overlayControlKeys[controlIndex + 1])
                } else if (controlIndex < 0) {
                    coordinator.request(AppSection.PLAYER.firstFocusKey)
                }
                true
            }
            else -> false
        }
    }
    return when {
        event.key == Key.DirectionLeft && coordinator.isLeftExit(current) -> {
            coordinator.request("sidebar:${section.id}")
            true
        }
        event.key == Key.DirectionRight && current.startsWith("sidebar:") -> {
            val slot = "content:$contentId"
            val saved = coordinator.recall(slot)
            val target = when {
                coordinator.isAttached(saved) -> saved
                else -> coordinator.firstAttached(slot) ?: contentFirstKey
            }
            coordinator.request(target, fallback = contentFirstKey)
            true
        }
        else -> false
    }
}
