@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.safonov.yamatv14.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import com.safonov.yamatv14.AppContainer
import com.safonov.yamatv14.YamAtvApp
import com.safonov.yamatv14.data.api.UnauthorizedException
import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.model.Track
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
import com.safonov.yamatv14.ui.navigation.AppSection
import com.safonov.yamatv14.ui.screens.AllItemsScreen
import com.safonov.yamatv14.ui.screens.DetailScreen
import com.safonov.yamatv14.ui.screens.HomeScreen
import com.safonov.yamatv14.ui.screens.PlayerOverlay
import com.safonov.yamatv14.ui.screens.SectionScreen
import com.safonov.yamatv14.ui.screens.WaveTuningDialog
import com.safonov.yamatv14.ui.screens.GENRES_TOP_KEY
import com.safonov.yamatv14.ui.screens.buildHomeRows
import com.safonov.yamatv14.ui.screens.detailTopKey
import com.safonov.yamatv14.ui.screens.detailTrackKey
import com.safonov.yamatv14.ui.theme.Yam

/** За сколько треков до конца очереди Волны догружается следующая порция. */
private const val WAVE_PRELOAD_THRESHOLD = 2

@Composable
fun AppRoot() {
    val context = LocalContext.current
    val container = (context.applicationContext as YamAtvApp).container
    val startup = remember {
        val token = container.authStore.getToken()
        val savedAccount = container.authStore.getAccount()
        val notice = container.authStore.takeNotice()
        Triple(token, savedAccount, notice)
    }
    var authorized by remember { mutableStateOf(startup.first != null) }
    var account by remember { mutableStateOf(if (startup.first != null) startup.second else null) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var authNotice by remember { mutableStateOf(startup.third) }

    LaunchedEffect(authorized) {
        if (authorized) {
            val token = container.authStore.getToken()
            if (token == null) {
                authorized = false
                return@LaunchedEffect
            }
            runCatching { container.api.accountStatus(token) }
                .onSuccess {
                    account = it
                    accountError = null
                    container.authStore.saveAccount(it)
                }
                .onFailure { error ->
                    if (error is UnauthorizedException) {
                        container.authStore.clear()
                        container.focus.reset()
                        account = null
                        accountError = null
                        authNotice = "Сессия истекла. Войдите снова."
                        authorized = false
                    } else {
                        accountError = error.message?.takeIf { it.isNotBlank() }
                            ?: "Не удалось выполнить запрос. Проверьте подключение."
                    }
                }
        }
    }

    if (!authorized) {
        AuthScreen(
            storageError = container.authStore.initError,
            notice = authNotice,
            onToken = { token -> container.authStore.saveToken(token) },
            onAuthorized = {
                authNotice = null
                account = container.authStore.getAccount()
                accountError = null
                authorized = true
            }
        )
    } else {
        AuthorizedRoot(
            container = container,
            account = account,
            accountError = accountError,
            onLogout = {
                container.authStore.clear()
                container.focus.reset()
                account = null
                accountError = null
                authNotice = null
                authorized = false
            }
        )
    }
}

@Composable
private fun AuthorizedRoot(
    container: AppContainer,
    account: AuthAccount?,
    accountError: String?,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val coordinator = container.focus
    val token = remember { container.authStore.getToken().orEmpty() }
    val homeViewModel: HomeViewModel = viewModel(key = "home-$token")
    val homeState by homeViewModel.state.collectAsStateWithLifecycle()
    val tuningError by homeViewModel.tuningError.collectAsStateWithLifecycle()
    val likeError by homeViewModel.likeError.collectAsStateWithLifecycle()
    val homeRows = remember(homeState) { buildHomeRows(homeState) }
    val detailViewModel: DetailViewModel = viewModel()
    val detailState by detailViewModel.state.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        onDispose { detailViewModel.close() }
    }

    LaunchedEffect(account?.uid) {
        val uid = account?.uid ?: 0L
        if (uid > 0) homeViewModel.load(uid)
    }

    var section by rememberSaveable { mutableStateOf(AppSection.HOME) }
    var nestedPage by rememberSaveable { mutableStateOf<String?>(null) }
    var allRowId by rememberSaveable { mutableStateOf<String?>(null) }
    var originOnBack by rememberSaveable { mutableStateOf<String?>(null) }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var playerOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    var detailKey by remember { mutableStateOf<String?>(null) }
    var detailOrigin by remember { mutableStateOf<String?>(null) }
    var queue by remember { mutableStateOf<List<Track>>(emptyList()) }
    var queueIndex by remember { mutableIntStateOf(0) }
    var queueIsWave by remember { mutableStateOf(false) }
    var waveLoading by remember { mutableStateOf(false) }
    var waveLoadingMore by remember { mutableStateOf(false) }
    var waveError by remember { mutableStateOf<String?>(null) }
    var waveNotice by remember { mutableStateOf<String?>(null) }
    var waveSettingsOpen by remember { mutableStateOf(false) }
    val currentTrack = queue.getOrNull(queueIndex)
    val queueSize = queue.size
    val repository = container.repository
    val scope = rememberCoroutineScope()
    val stateHolder = rememberSaveableStateHolder()

    val nestedSection = nestedPage?.let { id -> AppSection.entries.firstOrNull { it.id == id } }
    val contentSection = nestedSection ?: section
    val allRow: DemoRowData? = allRowId?.let { id -> homeRows.firstOrNull { it.id == id } }
    val detailTarget = detailState.target
    val activeDetailKey = detailKey?.takeIf { it == detailTarget?.key }
    val detailOpen = activeDetailKey != null
    val detailFirstKey = activeDetailKey?.let { key ->
        detailState.tracks.firstOrNull()?.let { track -> detailTrackKey(key, 0, track.id) }
    }
    val contentId = when {
        activeDetailKey != null -> "detail:$activeDetailKey"
        allRow != null -> "all:${allRow.id}"
        else -> contentSection.id
    }
    val contentFirstKey = when {
        activeDetailKey != null -> detailFirstKey ?: detailTopKey(activeDetailKey)
        allRow != null -> "all:${allRow.id}:${allRow.items.first().id}"
        else -> contentSection.firstFocusKey
    }

    val marginPx = with(LocalDensity.current) { 24.dp.toPx() }
    val bringIntoViewSpec = remember(marginPx) { MarginBringIntoViewSpec(marginPx) }

    CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
        FocusRequestHost(coordinator)

        fun focusContent(page: AppSection) {
            val slot = "content:${page.id}"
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
            if (!immediate) coordinator.request(origin)
        }

        fun openTrack(track: Track, tracks: List<Track>, originKey: String) {
            val list = if (tracks.isEmpty()) listOf(track) else tracks
            val index = list.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: 0
            queue = list
            queueIndex = index
            queueIsWave = false
            waveNotice = null
            waveSettingsOpen = false
            openPlayer(originKey)
        }

        fun closeWaveSettings() {
            waveSettingsOpen = false
            val immediate = coordinator.focusNow("player:waveSettings")
            if (!immediate) coordinator.request("player:waveSettings")
        }

        fun preloadWaveIfNeeded() {
            if (!queueIsWave || waveLoadingMore) return
            if (queue.lastIndex - queueIndex > WAVE_PRELOAD_THRESHOLD) return
            waveLoadingMore = true
            scope.launch {
                val result = runCatching { repository.waveMore() }
                waveLoadingMore = false
                result.onSuccess { fresh ->
                    if (fresh.isNotEmpty()) {
                        queue = queue + fresh
                        waveNotice = null
                    }
                }.onFailure { error ->
                    waveNotice = error.message?.takeIf { it.isNotBlank() }
                        ?: "Не удалось догрузить Волну"
                }
            }
        }

        fun startWave() {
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
                        queue = tracks
                        queueIndex = 0
                        queueIsWave = true
                        waveNotice = null
                        waveSettingsOpen = false
                        openPlayer(AppSection.HOME.firstFocusKey)
                    }
                }.onFailure { error ->
                    waveError = error.message?.takeIf { it.isNotBlank() }
                        ?: "Не удалось запустить Волну. Попробуйте ещё раз."
                }
            }
        }

        fun playerPrev() {
            waveNotice = null
            if (queueIndex > 0) queueIndex -= 1
        }

        fun playerNext() {
            if (queue.isEmpty()) return
            val current = queue.getOrNull(queueIndex) ?: return
            waveNotice = null
            if (queueIsWave) {
                scope.launch {
                    runCatching { repository.waveSkip(current.id) }.onFailure { error ->
                        waveNotice = error.message?.takeIf { it.isNotBlank() }
                            ?: "Не удалось отправить пропуск"
                    }
                }
            }
            when {
                queueIndex < queue.lastIndex -> {
                    queueIndex += 1
                    preloadWaveIfNeeded()
                }
                queueIsWave && !waveLoadingMore -> {
                    waveLoadingMore = true
                    scope.launch {
                        val result = runCatching { repository.waveMore() }
                        waveLoadingMore = false
                        result.onSuccess { fresh ->
                            if (fresh.isNotEmpty()) {
                                queue = queue + fresh
                                queueIndex = (queueIndex + 1).coerceAtMost(queue.lastIndex)
                            }
                        }.onFailure { error ->
                            waveNotice = error.message?.takeIf { it.isNotBlank() }
                                ?: "Не удалось догрузить Волну"
                        }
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

        fun openSection(target: AppSection, originKey: String) {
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
                waveSettingsOpen -> closeWaveSettings()
                playerOpen -> closePlayer()
                detailOpen -> closeDetail()
                nestedPage != null || allRowId != null || section != AppSection.HOME -> goHomeByBack()
                current != null && current.startsWith("sidebar:") -> activity?.finish()
                else -> coordinator.request("sidebar:${section.id}")
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Yam.Background)
                .onPreviewKeyEvent { event ->
                    if (waveSettingsOpen) {
                        false
                    } else {
                        val overlayLastKey = when {
                            currentTrack == null -> "player:next"
                            queueIsWave -> "player:waveSettings"
                            else -> "player:like"
                        }
                        handleDpad(
                            event,
                            section,
                            contentId,
                            contentFirstKey,
                            coordinator,
                            playerOpen,
                            overlayLastKey
                        )
                    }
                }
        ) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(
                    selected = if (playerOpen) AppSection.PLAYER else section,
                    coordinator = coordinator,
                    onSelect = { target -> openSection(target, "sidebar:${target.id}") }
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
                                    openTrack(track, detailState.tracks, originKey)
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
                            contentSection == AppSection.PLAYER -> Unit
                            else -> SectionScreen(
                                section = contentSection,
                                coordinator = coordinator,
                                account = account,
                                accountError = accountError,
                                onLogout = onLogout,
                                onOpenSearchTrack = { track, queue, originKey ->
                                    openTrack(track, queue, originKey)
                                },
                                onOpenHistoryTrack = { track, queue, originKey ->
                                    openTrack(track, queue, originKey)
                                },
                                onOpenGenreFlow = { queue, originKey ->
                                    if (queue.isNotEmpty()) openTrack(queue.first(), queue, originKey)
                                },
                                overlayOpen = playerOpen
                            )
                        }
                    }
                }
            }
            if (playerOpen) {
                PlayerOverlay(
                    coordinator = coordinator,
                    currentTrack = currentTrack,
                    queueSize = queueSize,
                    liked = currentTrack?.let { track ->
                        homeState.likedTracks.any { it.id == track.id }
                    } ?: false,
                    likeError = likeError,
                    notice = waveNotice,
                    showWaveSettings = queueIsWave && currentTrack != null,
                    onToggleLike = {
                        currentTrack?.let { track ->
                            homeViewModel.toggleLike(account?.uid ?: 0L, track)
                        }
                    },
                    onPrev = { playerPrev() },
                    onNext = { playerNext() },
                    onOpenWaveSettings = { waveSettingsOpen = true }
                )
            }
            if (playerOpen && waveSettingsOpen) {
                WaveTuningDialog(
                    tuning = homeState.waveTuning,
                    error = tuningError,
                    coordinator = coordinator,
                    onTuningChange = homeViewModel::setTuning
                )
            }
        }
    }
}

/**
 * D-pad правила R3/R4:
 * - Left с первого элемента контента уводит в сайдбар на активный пункт;
 * - Right из сайдбара возвращает в контент: на запомненный элемент, если он в композиции,
 *   иначе на первый видимый элемент контента (защита от «застрявшего» Right);
 * - в оверлее плеера фокус не выходит за пределы кнопок плеера.
 */
private fun handleDpad(
    event: KeyEvent,
    section: AppSection,
    contentId: String,
    contentFirstKey: String,
    coordinator: FocusCoordinator,
    overlayOpen: Boolean,
    overlayLastKey: String
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    val current = coordinator.currentKey ?: return false
    if (overlayOpen) {
        return when {
            event.key == Key.DirectionUp || event.key == Key.DirectionDown -> true
            event.key == Key.DirectionLeft && current == "player:prev" -> true
            event.key == Key.DirectionRight && current == overlayLastKey -> true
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
