package com.safonov.yamatv14.data.repo

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.GenreSession
import com.safonov.yamatv14.data.api.WaveBatch
import com.safonov.yamatv14.data.api.YandexApi
import com.safonov.yamatv14.data.auth.AuthStore
import com.safonov.yamatv14.data.model.Album
import com.safonov.yamatv14.data.model.GenreGroup
import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.data.model.WaveTuning
import com.safonov.yamatv14.data.rotor.parseRotorSeeds
import com.safonov.yamatv14.data.trends.TrendsBlock
import com.safonov.yamatv14.data.trends.TrendsItem
import com.safonov.yamatv14.data.trends.TrendsMixBlock
import kotlinx.coroutines.CancellationException

class MusicRepository(
    private val api: YandexApi,
    private val authStore: AuthStore
) {
    /** Кэш ротор-сессий жанров на сеанс: id сессии и стартовый трек для запроса продолжений. */
    private val genreFlows = mutableMapOf<String, GenreFlow>()

    /** Состояние Волны на сеанс: виденные треки, batchId их порций, последний batchId. */
    private val waveSeen = linkedSetOf<String>()
    private val waveTrackBatches = mutableMapOf<String, String?>()
    private var waveBatchId: String? = null

    /** Состояние Ротора (P10-06): сессия выбранной темы, якорь и виденные треки в порядке очереди. */
    private var rotorFlow: GenreFlow? = null
    private val rotorSeen = linkedSetOf<String>()

    suspend fun waveInfo(): WaveTuning = api.waveInfo(requireToken())

    suspend fun setWaveTuning(tuning: WaveTuning) {
        api.setWaveTuning(requireToken(), tuning)
    }

    /**
     * Старт Волны: порции `GET /rotor/station/user:onyourwave/tracks?settings2=true`
     * до [WAVE_QUEUE_TARGET] треков (не более [WAVE_QUEUE_MAX_BATCHES] запросов), дедуп по id.
     * Пустой ответ — ошибка, без подмены поиском.
     */
    suspend fun waveQueue(): List<Track> {
        val token = requireToken()
        waveSeen.clear()
        waveTrackBatches.clear()
        waveBatchId = null
        val (tracks, batches) = loadWaveQueue(fetchBatch = { api.waveTracks(token) })
        tracks.forEach { waveSeen.add(it.id) }
        waveTrackBatches.putAll(batches)
        waveBatchId = batches.values.lastOrNull { it != null }
        return tracks
    }

    /**
     * Старт Ротор-волны по теме-seeds (P10-06): POST /rotor/session/new с seeds темы
     * + до [WAVE_QUEUE_MAX_BATCHES] порций /rotor/session/{id}/tracks до [WAVE_QUEUE_TARGET]
     * треков; сессия хранится для догрузки. Пустой результат — ошибка.
     */
    suspend fun rotorQueue(seeds: String): List<Track> {
        val token = requireToken()
        val seedIds = parseRotorSeeds(seeds)
        if (seedIds.isEmpty()) throw ApiException("Не заданы параметры темы Ротора.")
        rotorFlow = null
        rotorSeen.clear()
        val (tracks, flow) = buildGenreQueue(
            genreId = seeds,
            cachedSessionId = null,
            cachedAnchorTrackId = null,
            fetchSession = { api.rotorSession(token, seedIds) },
            fetchNextTracks = { sessionId, queue -> api.sessionTracks(token, sessionId, queue) },
            target = WAVE_QUEUE_TARGET,
            maxBatches = WAVE_QUEUE_MAX_BATCHES
        )
        rotorFlow = flow
        tracks.forEach { rotorSeen.add(it.id) }
        return tracks
    }

    /** Следующая порция Ротор-волны: продолжаем ту же сессию; только новые треки. */
    suspend fun rotorMore(): List<Track> {
        val token = requireToken()
        val flow = rotorFlow ?: return emptyList()
        val queue = (listOf(flow.anchorTrackId) + rotorSeen).distinct()
        val batch = api.sessionTracks(token, flow.sessionId, queue)
        return batch.filter { rotorSeen.add(it.id) }
    }

    /** Следующая порция Волны для бесконечной подгрузки: только новые треки (дедуп по id). */
    suspend fun waveMore(): List<Track> {
        val token = requireToken()
        val batch = api.waveTracks(token)
        val fresh = mergeWaveBatch(batch, waveSeen, waveTrackBatches)
        if (batch.batchId != null) waveBatchId = batch.batchId
        return fresh
    }

    /** Пропуск трека Волны: feedback `skip` с batchId его порции (если он известен). */
    suspend fun waveSkip(trackId: String) {
        if (trackId.isBlank()) return
        api.waveFeedback(
            token = requireToken(),
            batchId = waveTrackBatches[trackId] ?: waveBatchId,
            trackId = trackId,
            type = "skip",
            totalPlayedSeconds = 0.1
        )
    }

    suspend fun likedTracks(uid: Long): List<Track> =
        if (uid <= 0) emptyList() else api.likedTracks(requireToken(), uid)

    suspend fun setTrackLiked(uid: Long, trackId: String, liked: Boolean) {
        if (uid <= 0 || trackId.isBlank()) return
        api.setTrackLiked(requireToken(), uid, trackId, liked)
    }

    suspend fun userPlaylists(uid: Long): List<Playlist> =
        if (uid <= 0) emptyList() else api.userPlaylists(requireToken(), uid)

    /** Сохранённые чужие плейлисты («Вам понравились»). */
    suspend fun likedPlaylists(uid: Long): List<Playlist> =
        if (uid <= 0) emptyList() else api.likedPlaylists(requireToken(), uid)

    suspend fun chart(): List<Track> = api.chart(requireToken())

    suspend fun newReleaseAlbums(): List<Album> = api.newReleaseAlbums(requireToken())

    /** «Тренды»: серверные ленты скелетона mobile_popular (кроме «Топ концертов» и «Альбомов с видеошотами»). */
    suspend fun trendsBlocks(): List<TrendsBlock> = api.trendsBlocks(requireToken())

    /**
     * Полный список ленты «Трендов» (для экрана «Все»). Для «Подборок» (MIXES)
     * используется блок «Подборки музыки» `/landing/block/mixes/mixes_music`
     * (сезонный список карточек; entities для mixes рвёт соединение).
     */
    suspend fun trendsBlockEntities(blockId: String, mixesMusic: Boolean = false): List<TrendsItem> =
        if (blockId.isBlank()) emptyList() else api.trendsBlockEntities(requireToken(), blockId, mixesMusic)

    /** Содержимое подборки (карточка `mix`) по её `action.deeplink`. */
    suspend fun trendsMixBlocks(deeplink: String): List<TrendsMixBlock> =
        if (deeplink.isBlank()) emptyList() else api.trendsMixBlocks(requireToken(), deeplink)

    /** Полный список полосы подборки: `source.uri` блока с `?count=`. */
    suspend fun trendsMixBlockItems(uri: String, count: Int): List<TrendsItem> =
        if (uri.isBlank()) emptyList() else api.trendsMixBlockItems(requireToken(), uri, count)

    suspend fun playlistTracks(ownerUid: Long, kind: Int): List<Track> =
        if (ownerUid <= 0) emptyList() else api.playlistTracks(requireToken(), ownerUid, kind)

    suspend fun albumTracks(albumId: String): List<Track> =
        if (albumId.isBlank()) emptyList() else api.albumTracks(requireToken(), albumId)

    suspend fun searchTracks(query: String, page: Int = 0): List<Track> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        return api.searchTracks(requireToken(), q, page)
    }

    suspend fun historyTracks(): List<Track> = api.historyTracks(requireToken())

    suspend fun genres(): List<GenreGroup> = api.genres(requireToken())

    /**
     * Очередь жанрового потока: ротор-сессия `genre:<id>` + до 3 порций
     * `POST /rotor/session/{radioSessionId}/tracks`, дедуп по id, ориентир ~20 треков;
     * сессия кэшируется в памяти на сеанс. Без подмены поиском.
     */
    suspend fun genreQueue(genreId: String): List<Track> {
        val token = requireToken()
        val cached = genreFlows[genreId]
        val result = try {
            buildGenreQueue(
                genreId = genreId,
                cachedSessionId = cached?.sessionId,
                cachedAnchorTrackId = cached?.anchorTrackId,
                fetchSession = { api.genreSession(token, it) },
                fetchNextTracks = { sessionId, queue -> api.sessionTracks(token, sessionId, queue) }
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (cached == null) throw e
            genreFlows.remove(genreId)
            buildGenreQueue(
                genreId = genreId,
                cachedSessionId = null,
                cachedAnchorTrackId = null,
                fetchSession = { api.genreSession(token, it) },
                fetchNextTracks = { sessionId, queue -> api.sessionTracks(token, sessionId, queue) }
            )
        }
        val (tracks, flow) = result
        if (flow != null) genreFlows[genreId] = flow
        return tracks
    }

    private fun requireToken(): String =
        authStore.getToken() ?: throw ApiException("Требуется вход в аккаунт.")
}

internal data class GenreFlow(val sessionId: String, val anchorTrackId: String)

internal const val GENRE_QUEUE_TARGET = 20
internal const val GENRE_QUEUE_MAX_BATCHES = 4

/**
 * Сборка очереди жанра без сети: стартовая выдача сессии (если сессии ещё нет в кэше)
 * + до [maxBatches] порций продолжения, пока очередь меньше [target]; дубли по id
 * отбрасываются, порядок сохраняется. В queue каждой порции передаётся стартовый трек
 * сессии и вся уже собранная очередь, чтобы ротор продолжал поток после неё.
 * Если сессии нет — только стартовая выдача.
 */
internal suspend fun buildGenreQueue(
    genreId: String,
    cachedSessionId: String?,
    cachedAnchorTrackId: String?,
    fetchSession: suspend (String) -> GenreSession,
    fetchNextTracks: suspend (String, List<String>) -> List<Track>,
    target: Int = GENRE_QUEUE_TARGET,
    maxBatches: Int = GENRE_QUEUE_MAX_BATCHES
): Pair<List<Track>, GenreFlow?> {
    val collected = LinkedHashMap<String, Track>()
    fun addAll(list: List<Track>) {
        list.forEach { collected.putIfAbsent(it.id, it) }
    }
    var resolvedSessionId = cachedSessionId?.takeIf { it.isNotBlank() }
    var resolvedAnchor = cachedAnchorTrackId?.takeIf { it.isNotBlank() }
    if (resolvedSessionId == null) {
        val session = fetchSession(genreId)
        addAll(session.tracks)
        resolvedSessionId = session.sessionId?.takeIf { it.isNotBlank() }
        resolvedAnchor = session.tracks.firstOrNull()?.id
    }
    val sessionId = resolvedSessionId
    val initialAnchor = resolvedAnchor
    if (sessionId != null && initialAnchor != null) {
        var batches = 0
        // Порция может повторять уже собранные треки — не прерываемся на «без прироста»:
        // делаем до maxBatches запросов, пока не наберём target. В queue передаём стартовый
        // трек и всю уже собранную очередь, чтобы ротор продолжал поток после неё.
        while (collected.size < target && batches < maxBatches) {
            batches += 1
            val queue = (listOf(initialAnchor) + collected.keys).distinct()
            addAll(fetchNextTracks(sessionId, queue))
        }
    }
    if (collected.isEmpty()) throw ApiException("Не удалось запустить поток жанра.")
    val flow = if (sessionId != null && initialAnchor != null) GenreFlow(sessionId, initialAnchor) else null
    return collected.values.toList() to flow
}

internal const val WAVE_QUEUE_TARGET = 15
internal const val WAVE_QUEUE_MAX_BATCHES = 3

/** Добавляет треки порции [batch] к «виденным»: возвращает только новые, дубли отбрасывает. */
internal fun mergeWaveBatch(
    batch: WaveBatch,
    seen: MutableSet<String>,
    batchByTrack: MutableMap<String, String?>
): List<Track> {
    val fresh = mutableListOf<Track>()
    for (track in batch.tracks) {
        batchByTrack[track.id] = batch.batchId
        if (seen.add(track.id)) fresh.add(track)
    }
    return fresh
}

/**
 * Старт Волны без сети: до [maxBatches] порций [fetchBatch], пока не набрано [target] треков;
 * дубли по id отбрасываются. Пустая порция или порция без новых треков останавливает добор.
 */
internal suspend fun buildWaveQueue(
    fetchBatch: suspend () -> WaveBatch,
    target: Int = WAVE_QUEUE_TARGET,
    maxBatches: Int = WAVE_QUEUE_MAX_BATCHES
): Pair<List<Track>, Map<String, String?>> {
    val collected = LinkedHashMap<String, Track>()
    val batches = mutableMapOf<String, String?>()
    val seen = linkedSetOf<String>()
    var requests = 0
    while (collected.size < target && requests < maxBatches) {
        requests += 1
        val batch = fetchBatch()
        if (batch.tracks.isEmpty()) break
        val fresh = mergeWaveBatch(batch, seen, batches)
        fresh.forEach { collected[it.id] = it }
        if (fresh.isEmpty()) break
    }
    return collected.values.toList() to batches
}

/** Загрузка стартовой очереди Волны: пустой результат — ошибка (поиск не подменяет). */
internal suspend fun loadWaveQueue(
    fetchBatch: suspend () -> WaveBatch,
    target: Int = WAVE_QUEUE_TARGET,
    maxBatches: Int = WAVE_QUEUE_MAX_BATCHES
): Pair<List<Track>, Map<String, String?>> {
    val result = buildWaveQueue(fetchBatch, target, maxBatches)
    if (result.first.isEmpty()) {
        throw ApiException("Не удалось получить треки Волны. Попробуйте ещё раз.")
    }
    return result
}
