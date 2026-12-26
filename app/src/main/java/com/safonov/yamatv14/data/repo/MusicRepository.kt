package com.safonov.yamatv14.data.repo

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.GenreSession
import com.safonov.yamatv14.data.api.YandexApi
import com.safonov.yamatv14.data.auth.AuthStore
import com.safonov.yamatv14.data.model.Album
import com.safonov.yamatv14.data.model.GenreGroup
import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.data.model.WaveTuning
import kotlinx.coroutines.CancellationException

class MusicRepository(
    private val api: YandexApi,
    private val authStore: AuthStore
) {
    /** Кэш ротор-сессий жанров на сеанс: id сессии и стартовый трек для запроса продолжений. */
    private val genreFlows = mutableMapOf<String, GenreFlow>()

    suspend fun waveInfo(): WaveTuning = api.waveInfo(requireToken())

    suspend fun setWaveTuning(tuning: WaveTuning) {
        api.setWaveTuning(requireToken(), tuning)
    }

    suspend fun likedTracks(uid: Long): List<Track> =
        if (uid <= 0) emptyList() else api.likedTracks(requireToken(), uid)

    suspend fun setTrackLiked(uid: Long, trackId: String, liked: Boolean) {
        if (uid <= 0 || trackId.isBlank()) return
        api.setTrackLiked(requireToken(), uid, trackId, liked)
    }

    suspend fun userPlaylists(uid: Long): List<Playlist> =
        if (uid <= 0) emptyList() else api.userPlaylists(requireToken(), uid)

    suspend fun chart(): List<Track> = api.chart(requireToken())

    suspend fun newReleaseAlbums(): List<Album> = api.newReleaseAlbums(requireToken())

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
