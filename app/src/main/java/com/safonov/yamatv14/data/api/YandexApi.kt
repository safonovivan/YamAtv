package com.safonov.yamatv14.data.api

import com.safonov.yamatv14.data.auth.AuthAccount
import com.safonov.yamatv14.data.model.Album
import com.safonov.yamatv14.data.model.Genre
import com.safonov.yamatv14.data.model.GenreGroup
import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.data.model.Track
import com.safonov.yamatv14.data.model.WaveTuning
import com.safonov.yamatv14.data.trends.TRENDS_MIXES_MUSIC_PATH
import com.safonov.yamatv14.data.trends.TRENDS_SKELETON_PATH
import com.safonov.yamatv14.data.trends.TRENDS_TYPE_MIXES
import com.safonov.yamatv14.data.trends.TrendsBlock
import com.safonov.yamatv14.data.trends.TrendsItem
import com.safonov.yamatv14.data.trends.TrendsItemKind
import com.safonov.yamatv14.data.trends.TrendsMixBlock
import com.safonov.yamatv14.data.trends.TrendsMixLink
import com.safonov.yamatv14.data.trends.parseTrendsItems
import com.safonov.yamatv14.data.trends.parseTrendsMixLink
import com.safonov.yamatv14.data.trends.parseTrendsPromo
import com.safonov.yamatv14.data.trends.parseTrendsSkeleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import com.safonov.yamatv14.data.lyrics.lyricsPath
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

/** Результат создания ротор-сессии жанра: стартовая последовательность треков и id сессии. */
data class GenreSession(val tracks: List<Track>, val sessionId: String?)

/** Результат порции Волны: треки последовательности и batchId для фидбека станции. */
data class WaveBatch(val tracks: List<Track>, val batchId: String?)

/** Вариант потока из download-info: кодек, битрейт, URL XML-дескриптора, признак превью. */
data class StreamVariant(
    val codec: String,
    val bitrateKbps: Int,
    val downloadInfoUrl: String,
    val preview: Boolean
)

/**
 * API-клиент Яндекс Музыки: статус аккаунта, Волна, лайкнутые треки, плейлисты,
 * чарт и новинки. Все запросы идут через общий NetworkClient.
 */
class YandexApi(
    private val network: NetworkClient = NetworkClient()
) {
    suspend fun accountStatus(token: String): AuthAccount {
        val root = parseObject(network.get("/account/status", token))
        val result = root.optJSONObject("result")
            ?: throw ApiException("Неожиданный ответ сервера.")
        val account = result.optJSONObject("account")
        val uid = if (account != null && account.has("uid") && !account.isNull("uid")) {
            account.optLong("uid", 0L)
        } else {
            result.optLong("uid", 0L)
        }
        val login = account?.optString("login")?.takeIf { it.isNotBlank() }
            ?: account?.optString("displayName")?.takeIf { it.isNotBlank() }
            ?: "Яндекс Аккаунт"
        val plus = result.optJSONObject("plus")
        val avatarUrl = account?.optString("avatarUrl")
            ?.takeIf { it.isNotBlank() && it != "null" && it.startsWith("http") }
        return AuthAccount(
            uid = uid,
            login = login,
            hasPlus = plus?.optBoolean("hasPlus", false) == true,
            plusKnown = plus != null,
            avatarUrl = avatarUrl
        )
    }

    /**
     * Профиль для входа/добавления аккаунта: статус аккаунта и попытка получить аватар
     * из Яндекс ID (если сервис недоступен — остаётся сохранённый или пустой аватар).
     */
    suspend fun accountProfile(token: String, fallbackAvatar: String? = null): AuthAccount {
        val base = accountStatus(token)
        val avatar = runCatching { accountAvatarUrl(token) }.getOrNull()
            ?: base.avatarUrl
            ?: fallbackAvatar
        return base.copy(avatarUrl = avatar)
    }

    /** Аватар из `GET https://login.yandex.ru/info?format=json` (default_avatar_id). */
    suspend fun accountAvatarUrl(token: String): String? {
        val raw = network.get(AVATAR_INFO_URL, token)
        return parseYandexAvatarUrl(raw)
    }

    suspend fun waveInfo(token: String): WaveTuning {
        val root = parseObject(network.get("/rotor/station/user:onyourwave/info", token))
        val settings = root.optJSONArray("result")?.optJSONObject(0)?.optJSONObject("settings2")
        return WaveTuning.fromWire(
            diversity = settings?.optString("diversity")?.takeIf { it.isNotBlank() },
            mood = settings?.optString("moodEnergy")?.takeIf { it.isNotBlank() },
            language = settings?.optString("language")?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun setWaveTuning(token: String, tuning: WaveTuning) {
        val body = JSONObject()
            .put("diversity", tuning.diversity.wire)
            .put("moodEnergy", tuning.mood.wire)
            .put("language", tuning.language.wire)
            .put("type", "rotor")
        network.execute(
            network.newRequest("/rotor/station/user:onyourwave/settings2", token)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    /**
     * Треки Волны: GET /rotor/station/user:onyourwave/tracks?settings2=true
     * -> result.sequence[].track + result.batchId (нужен для фидбека станции).
     * [queueTrackId] — id трека для продолжения цепочки (необязателен).
     */
    suspend fun waveTracks(token: String, queueTrackId: String? = null): WaveBatch {
        val queuePart = queueTrackId?.takeIf { it.isNotBlank() }
            ?.let { "&queue=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        val root = parseObject(
            network.get("/rotor/station/user:onyourwave/tracks?settings2=true$queuePart", token)
        )
        val result = root.optJSONObject("result")
        val batchId = result?.optString("batchId")?.takeIf { it.isNotBlank() }
        return WaveBatch(parseSequence(root), batchId)
    }

    /**
     * Фидбек станции Волна: POST /rotor/station/user:onyourwave/feedback?batch-id=...
     * Тело: {"type":"skip","timestamp":"...","trackId":"...","totalPlayedSeconds":0.1}.
     */
    suspend fun waveFeedback(
        token: String,
        batchId: String?,
        trackId: String,
        type: String = "skip",
        timestamp: String = feedbackTimestamp(),
        totalPlayedSeconds: Double = 0.1
    ) {
        val batchPart = batchId?.takeIf { it.isNotBlank() }
            ?.let { "?batch-id=${URLEncoder.encode(it, "UTF-8")}" }.orEmpty()
        val body = JSONObject()
            .put("type", type)
            .put("timestamp", timestamp)
            .put("trackId", trackId)
            .put("totalPlayedSeconds", totalPlayedSeconds)
        network.execute(
            network.newRequest("/rotor/station/user:onyourwave/feedback$batchPart", token)
                .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
        )
    }

    private fun feedbackTimestamp(): String =
        OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    suspend fun userPlaylists(token: String, uid: Long): List<Playlist> {
        val root = parseObject(network.get("/users/$uid/playlists/list", token))
        val arr = root.optJSONArray("result") ?: return emptyList()
        return arr.objects().mapNotNull { parsePlaylist(it) }
    }

    /**
     * Сохранённые чужие плейлисты («Вам понравились»):
     * GET /users/{uid}/likes/playlists -> result[].playlist (владелец — uid плейлиста).
     * Записи без владельца/номера отбрасываются: открыть такой плейлист нельзя.
     */
    suspend fun likedPlaylists(token: String, uid: Long): List<Playlist> {
        val root = parseObject(network.get("/users/$uid/likes/playlists", token))
        val arr = root.optJSONArray("result") ?: return emptyList()
        return arr.objects().mapNotNull { item ->
            val playlist = item.optJSONObject("playlist") ?: item
            parsePlaylist(playlist)?.takeIf { it.ownerUid > 0L && it.kind > 0 }
        }
    }

    suspend fun playlistTracks(token: String, ownerUid: Long, kind: Int): List<Track> {
        val root = parseObject(network.get("/users/$ownerUid/playlists/$kind", token))
        val items = root.optJSONObject("result")?.optJSONArray("tracks") ?: return emptyList()
        return resolveTracks(token, items)
    }

    suspend fun albumTracks(token: String, albumId: String): List<Track> {
        val root = parseObject(network.get("/albums/$albumId/with-tracks", token))
        val volumes = root.optJSONObject("result")?.optJSONArray("volumes") ?: return emptyList()
        val tracks = mutableListOf<Track>()
        for (i in 0 until volumes.length()) {
            val volume = volumes.optJSONArray(i) ?: continue
            volume.objects().forEach { obj -> parseTrack(obj)?.let(tracks::add) }
        }
        return tracks
    }

    /** Поиск треков: GET /search?text=...&type=track&page=0 -> result.tracks.results. */
    suspend fun searchTracks(token: String, query: String, page: Int = 0): List<Track> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val root = parseObject(network.get("/search?text=$encoded&type=track&page=$page", token))
        val results = root.optJSONObject("result")
            ?.optJSONObject("tracks")
            ?.optJSONArray("results")
            ?: return emptyList()
        return results.objects().mapNotNull { item ->
            parseTrack(item.optJSONObject("track") ?: item)
        }
    }

    /** История прослушивания: GET /music-history?fullModelsCount=100 -> result.historyTabs[0].items[].tracks[].data.fullModel. */
    suspend fun historyTracks(token: String): List<Track> {
        val root = parseObject(network.get("/music-history?fullModelsCount=100", token))
        val tabs = root.optJSONObject("result")?.optJSONArray("historyTabs") ?: return emptyList()
        val items = tabs.objects().firstOrNull()?.optJSONArray("items") ?: return emptyList()
        val tracks = mutableListOf<Track>()
        for (item in items.objects()) {
            val itemTracks = item.optJSONArray("tracks") ?: continue
            for (trackItem in itemTracks.objects()) {
                val fullModel = trackItem.optJSONObject("data")?.optJSONObject("fullModel") ?: continue
                parseTrack(fullModel)?.let(tracks::add)
            }
        }
        return tracks
    }

    /** Варианты потока трека: GET /tracks/{id}/download-info -> result[]. */
    suspend fun downloadInfo(token: String, trackId: String): List<StreamVariant> {
        val encoded = URLEncoder.encode(trackId, "UTF-8")
        val root = parseObject(network.get("/tracks/$encoded/download-info", token))
        val arr = root.optJSONArray("result") ?: return emptyList()
        return arr.objects().mapNotNull { item ->
            val codec = item.optString("codec").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val url = item.optString("downloadInfoUrl").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            StreamVariant(
                codec = codec,
                bitrateKbps = item.optInt("bitrateInKbps", 0),
                downloadInfoUrl = url,
                preview = item.optBoolean("preview", false)
            )
        }
    }

    /** Жанры: GET /genres?lang=ru -> группы (title/name + subGenres/children) или одиночные жанры. */
    suspend fun genres(token: String): List<GenreGroup> {
        val root = parseObject(network.get("/genres?lang=ru", token))
        val result = root.optJSONArray("result") ?: return emptyList()
        val groups = mutableListOf<GenreGroup>()
        for (item in result.objects()) {
            val title = item.optString("title").takeIf { it.isNotBlank() }
                ?: item.optString("name").takeIf { it.isNotBlank() } ?: continue
            val subItems = item.optJSONArray("subGenres") ?: item.optJSONArray("children")
            val genres = mutableListOf<Genre>()
            if (subItems != null) {
                for (sub in subItems.objects()) {
                    val id = sub.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val subTitle = sub.optString("title").takeIf { it.isNotBlank() }
                        ?: sub.optString("name").takeIf { it.isNotBlank() } ?: id
                    genres += Genre(id, subTitle)
                }
            }
            if (genres.isEmpty()) {
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: continue
                genres += Genre(id, title)
            }
            groups += GenreGroup(title, genres)
        }
        return groups
    }

    /** Ротор-сессия по произвольным seeds (P10-06): POST /rotor/session/new. */
    suspend fun rotorSession(token: String, seeds: List<String>): GenreSession {
        val seedsArray = JSONArray()
        seeds.forEach { seedsArray.put(it) }
        val body = JSONObject()
            .put("seeds", seedsArray)
            .put("includeTracksInResponse", true)
        val root = parseObject(
            network.execute(
                network.newRequest("/rotor/session/new", token)
                    .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
        )
        val result = root.optJSONObject("result")
        val sessionId = result?.optString("radioSessionId")?.takeIf { it.isNotBlank() }
        return GenreSession(parseSequence(root), sessionId)
    }

    /** Ротор-сессия жанра: POST /rotor/session/new (seeds: genre:<id>, includeTracksInResponse). */
    suspend fun genreSession(token: String, genreId: String): GenreSession =
        rotorSession(token, listOf("genre:$genreId"))

    /**
     * Следующая порция треков ротор-сессии: POST /rotor/session/{radioSessionId}/tracks
     * с телом {"queue": ["<id первого трека текущей последовательности>"]}.
     */
    suspend fun sessionTracks(token: String, sessionId: String, queueTrackIds: List<String>): List<Track> {
        val encoded = URLEncoder.encode(sessionId, "UTF-8")
        val body = JSONObject().put("queue", JSONArray(queueTrackIds))
        val root = parseObject(
            network.execute(
                network.newRequest("/rotor/session/$encoded/tracks", token)
                    .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()
            )
        )
        return parseSequence(root)
    }

    private fun parseSequence(root: JSONObject): List<Track> {
        val sequence = root.optJSONObject("result")?.optJSONArray("sequence") ?: return emptyList()
        return sequence.objects().mapNotNull { item ->
            val track = item.optJSONObject("track") ?: return@mapNotNull null
            parseTrack(track)
        }
    }

    suspend fun likedTracks(token: String, uid: Long): List<Track> {
        val root = parseObject(network.get("/users/$uid/likes/tracks?rich-tracks=true", token))
        val result = root.optJSONObject("result") ?: return emptyList()
        val items = result.optJSONObject("library")?.optJSONArray("tracks")
            ?: result.optJSONArray("tracks")
            ?: return emptyList()
        return resolveTracks(token, items)
    }

    /** Лайк/снятие лайка: POST /users/{uid}/likes/tracks/add-multiple | remove (форма track-ids). */
    suspend fun setTrackLiked(token: String, uid: Long, trackId: String, liked: Boolean) {
        val action = if (liked) "add-multiple" else "remove"
        val form = FormBody.Builder().add("track-ids", trackId).build()
        network.execute(
            network.newRequest("/users/$uid/likes/tracks/$action", token).post(form).build()
        )
    }

    /** Чарт: GET /landing3/chart -> result.chart.tracks. */
    suspend fun chart(token: String): List<Track> {
        val root = parseObject(network.get("/landing3/chart", token))
        val chart = root.optJSONObject("result")?.optJSONObject("chart") ?: return emptyList()
        val items = chart.optJSONArray("tracks") ?: return emptyList()
        return resolveTracks(token, items)
    }

    /** Новинки: GET /landing3/new-releases -> id альбомов -> POST /albums. */
    suspend fun newReleaseAlbums(token: String): List<Album> {
        val root = parseObject(network.get("/landing3/new-releases", token))
        val arr = root.optJSONObject("result")?.optJSONArray("newReleases") ?: return emptyList()
        val ids = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val element = arr.opt(i)) {
                is String -> if (element.isNotBlank()) ids += element
                is Number -> ids += element.toString()
                is JSONObject -> element.optString("id").takeIf { it.isNotBlank() }?.let(ids::add)
            }
        }
        if (ids.isEmpty()) return emptyList()
        val form = FormBody.Builder().add("album-ids", ids.joinToString(",")).build()
        val body = network.execute(
            network.newRequest("/albums", token).post(form).build()
        )
        val albums = parseObject(body).optJSONArray("result") ?: return emptyList()
        return albums.objects().mapNotNull { parseAlbum(it) }
    }

    /**
     * «Тренды»: скелетон `GET /landing/skeleton/mobile_popular` (TABS → вкладки → ленты)
     * и содержимое каждой ленты по её `data.source.uri` (параллельно).
     */
    suspend fun trendsBlocks(token: String): List<TrendsBlock> = coroutineScope {
        val blocks = parseTrendsSkeleton(network.get(TRENDS_SKELETON_PATH, token))
        blocks.map { block ->
            async {
                // «Подборки» (MIXES): в официальной вкладке «Тренды» (лендинг main) это блок
                // `mixes_music` (`/landing/block/mixes/mixes_music`) — сезонный список карточек
                // («Новый год», «Настроения», …), а не устаревший `/landing/block/mixes`.
                val uri = if (block.type == TRENDS_TYPE_MIXES) TRENDS_MIXES_MUSIC_PATH else block.sourceUri
                val items = uri?.let { u ->
                    runCatching { trendsBlockItems(token, u) }.getOrDefault(emptyList())
                }.orEmpty()
                block.copy(items = items)
            }
        }.awaitAll()
    }

    private suspend fun trendsBlockItems(token: String, uri: String): List<TrendsItem> {
        val body = network.get(uri, token)
        val items = runCatching { parseTrendsItems(body) }.getOrDefault(emptyList())
        if (items.isNotEmpty()) return items
        // Чарт: /landing/block/chart → { chart: { tracks: [...] } }
        val chart = runCatching { JSONObject(body).optJSONObject("chart") }.getOrNull()
            ?: return emptyList()
        val tracks = chart.optJSONArray("tracks") ?: return emptyList()
        return resolveTracks(token, tracks).map { track ->
            TrendsItem(
                id = "track:${track.id}",
                kind = TrendsItemKind.TRACK,
                title = track.title,
                subtitle = track.artist,
                coverUri = track.coverUri,
                track = track
            )
        }
    }

    /**
     * Полный список ленты «Трендов»: `GET /landing/block/{blockId}/entities`;
     * для «Подборок» (MIXES) — блок «Подборки музыки» `/landing/block/mixes/mixes_music`
     * (сезонный список карточек: «Новый год», «Настроения», … до 10; entities для mixes рвёт соединение).
     */
    suspend fun trendsBlockEntities(
        token: String,
        blockId: String,
        mixesMusic: Boolean = false
    ): List<TrendsItem> {
        val path = if (mixesMusic) {
            TRENDS_MIXES_MUSIC_PATH
        } else {
            "/landing/block/$blockId/entities"
        }
        return parseTrendsItems(network.get(path, token))
    }

    /**
     * Содержимое подборки (карточка `mix`): по `action.deeplink` карточки —
     * скелетон метатега/тега (`/landing/skeleton/{id}`) с блоками `source.uri`,
     * для тегов без скелетона — `/landing-blocks/metatags/{tag}/playlists`,
     * для редакционных постов — `GET /feed/promotions/{id}`.
     */
    suspend fun trendsMixBlocks(token: String, deeplink: String): List<TrendsMixBlock> {
        val blocks = when (val link = parseTrendsMixLink(deeplink)) {
            is TrendsMixLink.Skeleton -> {
                val fromSkeleton = loadTrendsMixSkeleton(token, link.id)
                if (fromSkeleton.isNotEmpty()) fromSkeleton
                else link.fallbackTag?.let { listOfNotNull(loadTrendsMixTagBlock(token, it)) }.orEmpty()
            }
            is TrendsMixLink.Tag -> {
                val fromSkeleton = loadTrendsMixSkeleton(token, "tag_${link.id}")
                if (fromSkeleton.isNotEmpty()) fromSkeleton
                else listOfNotNull(loadTrendsMixTagBlock(token, link.id))
            }
            is TrendsMixLink.Promo -> listOfNotNull(loadTrendsPromoBlock(token, link.id))
            TrendsMixLink.Unsupported -> emptyList()
        }
        return blocks.filter { it.items.isNotEmpty() }
    }

    private suspend fun loadTrendsMixSkeleton(token: String, skeletonId: String): List<TrendsMixBlock> =
        coroutineScope {
            val blocks = runCatching {
                parseTrendsSkeleton(network.get("/landing/skeleton/$skeletonId", token))
            }.getOrNull() ?: return@coroutineScope emptyList()
            blocks.map { block ->
                async {
                    val items = block.sourceUri?.let { uri ->
                        runCatching { parseTrendsItems(network.get(uri, token)) }.getOrDefault(emptyList())
                    }.orEmpty()
                    TrendsMixBlock(
                        id = block.id,
                        title = block.title,
                        items = items,
                        sourceUri = block.sourceUri
                    )
                }
            }.awaitAll()
        }

    private suspend fun loadTrendsMixTagBlock(token: String, tagId: String): TrendsMixBlock? {
        val uri = "/landing-blocks/metatags/$tagId/playlists"
        val body = network.get(uri, token)
        return TrendsMixBlock(
            id = "tag_$tagId",
            title = "Популярные плейлисты",
            items = parseTrendsItems(body),
            sourceUri = uri
        )
    }

    private suspend fun loadTrendsPromoBlock(token: String, promoId: String): TrendsMixBlock? {
        val body = network.get("/feed/promotions/$promoId", token)
        return parseTrendsPromo(body)
    }

    /**
     * Полный список полосы подборки: тот же `source.uri` блока с `?count=N`
     * (без параметра блок отдаёт превью из 8 элементов).
     */
    suspend fun trendsMixBlockItems(token: String, uri: String, count: Int): List<TrendsItem> {
        val body = network.get(appendQuery(uri, "count=$count"), token)
        return parseTrendsItems(body)
    }

    private fun appendQuery(uri: String, param: String): String {
        val separator = if (uri.contains('?')) '&' else '?'
        return "$uri$separator$param"
    }

    private suspend fun resolveTracks(token: String, items: JSONArray): List<Track> {
        val objects = items.objects()
        if (objects.isEmpty()) return emptyList()
        // Если пришли полные треки — второй запрос не нужен.
        val direct = objects.mapNotNull { item ->
            val trackObject = item.optJSONObject("track") ?: item
            parseTrack(trackObject, requireTitle = true)
        }
        if (direct.size == objects.size) return direct
        val ids = objects.mapNotNull { item ->
            val trackObject = item.optJSONObject("track")
            trackObject?.optString("id")?.takeIf { it.isNotBlank() }
                ?: item.optString("id").takeIf { it.isNotBlank() }
                ?: item.optString("trackId").takeIf { it.isNotBlank() }
        }
        if (ids.isEmpty()) return emptyList()
        val tracks = tracksByIds(token, ids)
        val byId = tracks.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    private suspend fun tracksByIds(token: String, ids: List<String>): List<Track> {
        val result = mutableListOf<Track>()
        for (chunk in ids.chunked(200)) {
            val form = FormBody.Builder()
            chunk.forEach { form.add("track-ids", it) }
            val body = network.execute(
                network.newRequest("/tracks", token).post(form.build()).build()
            )
            parseObject(body).optJSONArray("result")?.objects()?.forEach { obj ->
                parseTrack(obj)?.let(result::add)
            }
        }
        return result
    }

    /**
     * Текст трека (P14-01): синхронный LRC по `GET /tracks/{id}/lyrics` с подписью
     * `timeStamp`/`sign`, затем скачивание по `result.downloadUrl`. Возвращает null, если
     * сервер не дал ссылку; для формата TEXT (без таймкодов) — null: обычный текст не показываем.
     */
    suspend fun lyrics(token: String, trackId: String, durationMs: Long): String? {
        val timeStamp = System.currentTimeMillis() / 1000L
        val metaBody = network.get(lyricsPath(trackId, durationMs, timeStamp), token)
        val meta = parseObject(metaBody).optJSONObject("result") ?: return null
        val url = meta.strOrNull("downloadUrl") ?: return null
        return network.get(url, token = null)
    }

    private fun parseObject(body: String): JSONObject = try {
        JSONObject(body)
    } catch (e: Exception) {
        throw ApiException("Неожиданный ответ сервера.", cause = e)
    }

    private fun parseTrack(item: JSONObject?, requireTitle: Boolean = false): Track? {
        item ?: return null
        val id = item.optString("id").takeIf { it.isNotBlank() } ?: return null
        val title = item.optString("title").takeIf { it.isNotBlank() }
        if (title == null && requireTitle) return null
        val artists = item.optJSONArray("artists")?.objects()
            ?.mapNotNull { it.optString("name").takeIf { name -> name.isNotBlank() } }
            .orEmpty()
        val album = item.optJSONArray("albums")?.objects()?.firstOrNull()
        val cover = item.strOrNull("coverUri")
            ?: album?.strOrNull("coverUri")
            ?: album?.optJSONObject("cover")?.strOrNull("uri")
        return Track(
            id = id,
            title = title ?: "Без названия",
            artist = artists.joinToString(", ").ifBlank { "Неизвестный исполнитель" },
            durationMs = item.optLong("durationMs", 0L),
            coverUri = coverUrl(cover)
        )
    }

    private fun parseAlbum(item: JSONObject?): Album? {
        item ?: return null
        val id = item.optString("id").takeIf { it.isNotBlank() } ?: return null
        val title = item.optString("title").takeIf { it.isNotBlank() } ?: return null
        val artists = item.optJSONArray("artists")?.objects()
            ?.mapNotNull { it.optString("name").takeIf { name -> name.isNotBlank() } }
            .orEmpty()
        val year = if (item.has("year") && !item.isNull("year")) item.optInt("year") else null
        val cover = item.strOrNull("coverUri") ?: item.optJSONObject("cover")?.strOrNull("uri")
        return Album(
            id = id,
            title = title,
            artist = artists.joinToString(", ").ifBlank { "Неизвестный исполнитель" },
            year = year,
            trackCount = item.optInt("trackCount", 0),
            coverUri = coverUrl(cover)
        )
    }

    private fun parsePlaylist(item: JSONObject?): Playlist? {
        item ?: return null
        val title = item.optString("title").takeIf { it.isNotBlank() } ?: return null
        val kind = item.optInt("kind", 0)
        val owner = item.optJSONObject("owner")
        val ownerUid = if (owner != null && owner.has("uid")) {
            owner.optLong("uid", 0L)
        } else {
            item.optLong("uid", 0L)
        }
        val coverObject = item.optJSONObject("cover")
        val cover = item.strOrNull("coverUri")
            ?: coverObject?.strOrNull("uri")
            ?: coverObject?.optJSONArray("itemsUri")?.optString(0)
                ?.takeIf { it.isNotBlank() && it != "null" }
            ?: item.strOrNull("ogImage")
        return Playlist(
            ownerUid = ownerUid,
            kind = kind,
            title = title,
            trackCount = item.optInt("trackCount", 0),
            coverUri = coverUrl(cover)
        )
    }

    /** Ссылка на обложку: пусто → null, `%%` → 600x600, без схемы → https://. */
    private fun coverUrl(uri: String?): String? {
        val value = uri?.takeIf { it.isNotBlank() && it != "null" } ?: return null
        val sized = value.replace("%%", "600x600")
        return if (sized.startsWith("http")) sized else "https://$sized"
    }

    private fun JSONObject.strOrNull(key: String): String? =
        optString(key).takeIf { it.isNotBlank() && it != "null" }

    private fun JSONArray.objects(): List<JSONObject> =
        (0 until length()).mapNotNull { optJSONObject(it) }

    private companion object {
        val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val AVATAR_INFO_URL = "https://login.yandex.ru/info?format=json"
    }
}

/**
 * URL аватара из ответа login.yandex.ru/info: default_avatar_id → avatars.yandex.net/get-yapic/…/islands-200.
 * Пустой/недоступный аватар или некорректный JSON → null (в UI будет буква логина).
 */
internal fun parseYandexAvatarUrl(json: String?): String? {
    if (json.isNullOrBlank()) return null
    val obj = runCatching { JSONObject(json) }.getOrNull() ?: return null
    if (obj.optBoolean("is_avatar_empty", false)) return null
    val avatarId = obj.optString("default_avatar_id").takeIf { it.isNotBlank() && it != "null" }
    if (avatarId != null) return "https://avatars.yandex.net/get-yapic/$avatarId/islands-200"
    return obj.optString("avatar_url")
        .takeIf { it.isNotBlank() && it != "null" && it.startsWith("http") }
}
