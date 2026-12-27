package com.safonov.yamatv14.data.api

import com.safonov.yamatv14.data.model.Album
import com.safonov.yamatv14.data.model.Genre
import com.safonov.yamatv14.data.model.Playlist
import com.safonov.yamatv14.data.model.WaveDiversity
import com.safonov.yamatv14.data.model.WaveLanguage
import com.safonov.yamatv14.data.model.WaveMood
import com.safonov.yamatv14.data.model.WaveTuning
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Proxy
import java.util.concurrent.TimeUnit

class YandexApiParsingTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api(): YandexApi = YandexApi(
        NetworkClient(
            client = OkHttpClient.Builder()
                .proxy(Proxy.NO_PROXY)
                .connectTimeout(1, TimeUnit.SECONDS)
                .readTimeout(2, TimeUnit.SECONDS)
                .callTimeout(3, TimeUnit.SECONDS)
                .retryOnConnectionFailure(false)
                .build(),
            baseUrl = server.url("/").toString(),
            maxRetries = 0,
            retryDelayMs = 1
        )
    )

    @Test
    fun waveInfo_parsesSettings2() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":[{"settings2":{"diversity":"favorite","moodEnergy":"fun","language":"russian"}}]}"""
            )
        )
        val tuning = api().waveInfo("token")
        assertEquals(WaveDiversity.FAVORITE, tuning.diversity)
        assertEquals(WaveMood.FUN, tuning.mood)
        assertEquals(WaveLanguage.RUSSIAN, tuning.language)
        assertEquals("/rotor/station/user:onyourwave/info", server.takeRequest().path)
    }

    @Test
    fun setWaveTuning_postsSettings2Json() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{}}"""))
        api().setWaveTuning(
            "token",
            WaveTuning(WaveDiversity.DISCOVER, WaveMood.CALM, WaveLanguage.FOREIGN)
        )
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/rotor/station/user:onyourwave/settings2", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("discover", body.getString("diversity"))
        assertEquals("calm", body.getString("moodEnergy"))
        assertEquals("not-russian", body.getString("language"))
        assertEquals("rotor", body.getString("type"))
    }

    @Test
    fun userPlaylists_parsesList() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"title":"Дорога","kind":3,"owner":{"uid":42},"trackCount":12},
                    {"title":"Утро","kind":5,"uid":42,"trackCount":2}
                ]}"""
            )
        )
        val playlists = api().userPlaylists("token", 42)
        assertEquals(
            listOf(Playlist(42, 3, "Дорога", 12), Playlist(42, 5, "Утро", 2)),
            playlists
        )
        assertEquals("/users/42/playlists/list", server.takeRequest().path)
    }

    @Test
    fun likedPlaylists_parsesWrappedPlaylistsWithOwnerAndCover() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"timestamp":"2026-11-01","playlist":{"uid":555,"kind":1003,"title":"Чужой","trackCount":7,"cover":{"itemsUri":["avatars.mds.yandex.net/get-music-content/1/a/%%"]}}},
                    {"timestamp":"2026-11-02","playlist":{"uid":556,"kind":2,"title":"С мозаикой","trackCount":3,"ogImage":"https://avatars.mds.yandex.net/get-music-content/2/b/%%"}},
                    {"timestamp":"2026-11-03","playlist":{"uid":0,"kind":1,"title":"Без владельца","trackCount":1}}
                ]}"""
            )
        )
        val playlists = api().likedPlaylists("token", 42)
        assertEquals(2, playlists.size)
        assertEquals(555L, playlists[0].ownerUid)
        assertEquals(1003, playlists[0].kind)
        assertEquals("Чужой", playlists[0].title)
        assertEquals(7, playlists[0].trackCount)
        assertEquals(
            "https://avatars.mds.yandex.net/get-music-content/1/a/600x600",
            playlists[0].coverUri
        )
        assertEquals(556L, playlists[1].ownerUid)
        assertEquals(
            "https://avatars.mds.yandex.net/get-music-content/2/b/600x600",
            playlists[1].coverUri
        )
        assertEquals("/users/42/likes/playlists", server.takeRequest().path)
    }

    @Test
    fun likedTracks_refsThenTracksByIds() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"library":{"tracks":[{"track":{"id":"1"}},{"id":"2"}]}}}"""
            )
        )
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"id":"1","title":"Первый","artists":[{"name":"Артист 1"}],"durationMs":180000},
                    {"id":"2","title":"Второй","artists":[{"name":"Артист 2"}]}
                ]}"""
            )
        )
        val tracks = api().likedTracks("token", 42)
        assertEquals(2, tracks.size)
        assertEquals("Первый", tracks[0].title)
        assertEquals("Артист 1", tracks[0].artist)
        assertEquals(180000L, tracks[0].durationMs)
        assertEquals("Второй", tracks[1].title)
        assertEquals("/users/42/likes/tracks?rich-tracks=true", server.takeRequest().path)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals("/tracks", post.path)
    }

    @Test
    fun chart_parsesTracksFromResultChart() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"chart":{"tracks":[
                    {"track":{"id":"10","title":"Хит 1","artists":[{"name":"Артист 1"}]}},
                    {"track":{"id":"11","title":"Хит 2","artists":[{"name":"Артист 2"}]}}
                ]}}}"""
            )
        )
        val tracks = api().chart("token")
        assertEquals(2, tracks.size)
        assertEquals("Хит 1", tracks[0].title)
        assertEquals("Артист 2", tracks[1].artist)
        assertEquals("/landing3/chart", server.takeRequest().path)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun newReleaseAlbums_getsIdsThenPostsAlbums() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"result":{"newReleases":["100","200"]}}""")
        )
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"id":"100","title":"Альбом 1","artists":[{"name":"Артист 1"}],"year":2026,"trackCount":10},
                    {"id":200,"title":"Альбом 2","artists":[{"name":"Артист 2"}]}
                ]}"""
            )
        )
        val albums = api().newReleaseAlbums("token")
        assertEquals(
            listOf(
                Album("100", "Альбом 1", "Артист 1", 2026, 10),
                Album("200", "Альбом 2", "Артист 2", null, 0)
            ),
            albums
        )
        val first = server.takeRequest()
        assertEquals("/landing3/new-releases", first.path)
        val second = server.takeRequest()
        assertEquals("POST", second.method)
        assertEquals("/albums", second.path)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun playlistTracks_parsesNestedTracks() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"tracks":[
                    {"track":{"id":"1","title":"Трек 1","artists":[{"name":"А1"}]}},
                    {"track":{"id":"2","title":"Трек 2","artists":[{"name":"А2"}]}}
                ]}}"""
            )
        )
        val tracks = api().playlistTracks("token", 42, 3)
        assertEquals(2, tracks.size)
        assertEquals("Трек 1", tracks[0].title)
        assertEquals("А2", tracks[1].artist)
        assertEquals("/users/42/playlists/3", server.takeRequest().path)
    }

    @Test
    fun albumTracks_parsesVolumes() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"volumes":[
                    [{"id":"1","title":"Альбомный 1","artists":[{"name":"Х"}]}],
                    [{"id":"2","title":"Альбомный 2","artists":[{"name":"Y"}]}]
                ]}}"""
            )
        )
        val tracks = api().albumTracks("token", "555")
        assertEquals(2, tracks.size)
        assertEquals("Альбомный 1", tracks[0].title)
        assertEquals("Y", tracks[1].artist)
        assertEquals("/albums/555/with-tracks", server.takeRequest().path)
    }

    @Test
    fun likedTracks_richFullTracksWithoutPreviousRequest() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"library":{"tracks":[
                    {"track":{"id":"1","title":"Богатый","artists":[{"name":"Артист А"}]}}
                ]}}}"""
            )
        )
        val tracks = api().likedTracks("token", 42)
        assertEquals(1, tracks.size)
        assertEquals("Богатый", tracks[0].title)
        assertEquals("Артист А", tracks[0].artist)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun setTrackLiked_likePostsAddMultipleForm() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{}}"""))
        api().setTrackLiked("token", 42, "12345", liked = true)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/users/42/likes/tracks/add-multiple", request.path)
        assertEquals("OAuth token", request.getHeader("Authorization"))
        assertEquals("track-ids=12345", request.body.readUtf8())
    }

    @Test
    fun setTrackLiked_unlikePostsRemoveForm() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{}}"""))
        api().setTrackLiked("token", 42, "777", liked = false)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/users/42/likes/tracks/remove", request.path)
        assertEquals("track-ids=777", request.body.readUtf8())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun setTrackLiked_serverError_throwsWithoutRetry() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("oops"))
        var failed = false
        try {
            api().setTrackLiked("token", 42, "12345", liked = true)
        } catch (e: ApiException) {
            failed = true
            assertEquals(500, e.statusCode)
        }
        assertTrue(failed)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun searchTracks_parsesResultsAndEncodesQuery() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"tracks":{"results":[
                    {"id":"1","title":"Найденный 1","artists":[{"name":"Артист 1"}],"durationMs":120000},
                    {"track":{"id":"2","title":"Найденный 2","artists":[{"name":"Артист 2"}]}}
                ]}}}"""
            )
        )
        val tracks = api().searchTracks("token", "кино")
        assertEquals(2, tracks.size)
        assertEquals("Найденный 1", tracks[0].title)
        assertEquals("Артист 1", tracks[0].artist)
        assertEquals(120000L, tracks[0].durationMs)
        assertEquals("Найденный 2", tracks[1].title)
        val request = server.takeRequest()
        assertEquals("/search?text=%D0%BA%D0%B8%D0%BD%D0%BE&type=track&page=0", request.path)
    }

    @Test
    fun searchTracks_parsesTrackCoverFromCoverUriAndAlbums() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"tracks":{"results":[
                    {"id":"1","title":"Прямая обложка","coverUri":"avatars.mds.yandex.net/get-music-content/1/a/%%"},
                    {"id":"2","title":"Из альбома","albums":[{"coverUri":"avatars.mds.yandex.net/get-music-content/2/b/%%"}]},
                    {"id":"3","title":"Из cover.uri","albums":[{"cover":{"uri":"https://avatars.mds.yandex.net/get-music-content/3/c/%%"}}]},
                    {"id":"4","title":"Без обложки"}
                ]}}}"""
            )
        )
        val tracks = api().searchTracks("token", "обложка")
        assertEquals(
            "https://avatars.mds.yandex.net/get-music-content/1/a/600x600",
            tracks[0].coverUri
        )
        assertEquals(
            "https://avatars.mds.yandex.net/get-music-content/2/b/600x600",
            tracks[1].coverUri
        )
        assertEquals(
            "https://avatars.mds.yandex.net/get-music-content/3/c/600x600",
            tracks[2].coverUri
        )
        assertEquals(null, tracks[3].coverUri)
    }

    @Test
    fun newReleaseAlbums_parsesAlbumCover() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{"newReleases":["100","200"]}}"""))
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"id":"100","title":"Альбом 1","artists":[{"name":"А1"}],"coverUri":"avatars.mds.yandex.net/a/%%"},
                    {"id":"200","title":"Альбом 2","artists":[{"name":"А2"}],"cover":{"uri":"avatars.mds.yandex.net/b/600x600"}}
                ]}"""
            )
        )
        val albums = api().newReleaseAlbums("token")
        assertEquals("https://avatars.mds.yandex.net/a/600x600", albums[0].coverUri)
        assertEquals("https://avatars.mds.yandex.net/b/600x600", albums[1].coverUri)
    }

    @Test
    fun userPlaylists_parsesPlaylistCoverFromOgImageAndCover() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"title":"С ogImage","kind":3,"uid":42,"ogImage":"avatars.mds.yandex.net/p/%%"},
                    {"title":"С cover.uri","kind":5,"owner":{"uid":42},"cover":{"uri":"avatars.mds.yandex.net/q/%%"}},
                    {"title":"Без обложки","kind":7,"owner":{"uid":42}}
                ]}"""
            )
        )
        val playlists = api().userPlaylists("token", 42)
        assertEquals("https://avatars.mds.yandex.net/p/600x600", playlists[0].coverUri)
        assertEquals("https://avatars.mds.yandex.net/q/600x600", playlists[1].coverUri)
        assertEquals(null, playlists[2].coverUri)
    }

    @Test
    fun searchTracks_serverError_throwsApiException() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503).setBody("oops"))
        var failed = false
        try {
            api().searchTracks("token", "test")
        } catch (e: ApiException) {
            failed = true
            assertEquals(503, e.statusCode)
        }
        assertTrue(failed)
    }

    @Test
    fun historyTracks_parsesFullModelsFromFirstTab() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"historyTabs":[{"items":[
                    {"tracks":[{"data":{"fullModel":{"id":"1","title":"Историчный 1","artists":[{"name":"Артист 1"}],"durationMs":240000}}}]},
                    {"tracks":[{"data":{"fullModel":{"id":"2","title":"Историчный 2","artists":[{"name":"Артист 2"}]}}},{"data":{"other":true}}]}
                ]}]}}"""
            )
        )
        val tracks = api().historyTracks("token")
        assertEquals(2, tracks.size)
        assertEquals("Историчный 1", tracks[0].title)
        assertEquals("Артист 1", tracks[0].artist)
        assertEquals(240000L, tracks[0].durationMs)
        assertEquals("Историчный 2", tracks[1].title)
        assertEquals("/music-history?fullModelsCount=100", server.takeRequest().path)
    }

    @Test
    fun historyTracks_emptyTabs_returnsEmptyList() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{"historyTabs":[]}}"""))
        val tracks = api().historyTracks("token")
        assertEquals(0, tracks.size)
    }

    @Test
    fun genres_parsesGroupsAndSubgenres() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"title":"Жанры","subGenres":[{"id":"pop","title":"Поп"},{"id":"rock","name":"Рок"}]},
                    {"title":"Электроника","id":"electro"},
                    {"name":"Пустой"}
                ]}"""
            )
        )
        val groups = api().genres("token")
        assertEquals(2, groups.size)
        assertEquals("Жанры", groups[0].title)
        assertEquals(listOf(Genre("pop", "Поп"), Genre("rock", "Рок")), groups[0].genres)
        assertEquals("Электроника", groups[1].title)
        assertEquals(listOf(Genre("electro", "Электроника")), groups[1].genres)
        assertEquals("/genres?lang=ru", server.takeRequest().path)
    }

    @Test
    fun genreSession_postsSeedsAndParsesSequence() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{
                    "radioSessionId":"sess-1",
                    "batchId":"batch-1",
                    "sequence":[
                        {"track":{"id":"1","title":"Рок 1","artists":[{"name":"А1"}]}},
                        {"track":{"id":"2","title":"Рок 2","artists":[{"name":"А2"}]}}
                    ]
                }}"""
            )
        )
        val session = api().genreSession("token", "rock")
        assertEquals("sess-1", session.sessionId)
        assertEquals(listOf("Рок 1", "Рок 2"), session.tracks.map { it.title })
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/rotor/session/new", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("genre:rock", body.getJSONArray("seeds").getString(0))
        assertEquals(true, body.getBoolean("includeTracksInResponse"))
    }

    @Test
    fun sessionTracks_postsQueueAndParsesSequence() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{"sequence":[
                    {"track":{"id":"3","title":"Рок 3","artists":[{"name":"А3"}]}}
                ]}}"""
            )
        )
        val tracks = api().sessionTracks("token", "sess-1", listOf("2"))
        assertEquals(1, tracks.size)
        assertEquals("Рок 3", tracks[0].title)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/rotor/session/sess-1/tracks", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("2", body.getJSONArray("queue").getString(0))
    }

    @Test
    fun waveTracks_parsesSequenceAndBatchId() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":{
                    "batchId":"batch-w-1",
                    "sequence":[
                        {"track":{"id":"11","title":"Волна 1","artists":[{"name":"А1"}]}},
                        {"track":{"id":"12","title":"Волна 2","artists":[{"name":"А2"}]}}
                    ]
                }}"""
            )
        )
        val batch = api().waveTracks("token")
        assertEquals("batch-w-1", batch.batchId)
        assertEquals(listOf("11", "12"), batch.tracks.map { it.id })
        assertEquals(listOf("Волна 1", "Волна 2"), batch.tracks.map { it.title })
        assertEquals("/rotor/station/user:onyourwave/tracks?settings2=true", server.takeRequest().path)
    }

    @Test
    fun waveTracks_withQueueParam_encodesTrackId() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{"batchId":"batch-w-2","sequence":[]}}"""))
        val batch = api().waveTracks("token", queueTrackId = "trk 1")
        assertTrue(batch.tracks.isEmpty())
        assertEquals("batch-w-2", batch.batchId)
        assertEquals(
            "/rotor/station/user:onyourwave/tracks?settings2=true&queue=trk+1",
            server.takeRequest().path
        )
    }

    @Test
    fun waveFeedback_postsSkipJsonAndBatchId() = runBlocking {
        server.enqueue(MockResponse().setBody("\"ok\""))
        api().waveFeedback(
            token = "token",
            batchId = "batch-w-1",
            trackId = "11",
            type = "skip",
            timestamp = "2026-12-26T10:00:00+05:00",
            totalPlayedSeconds = 0.1
        )
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/rotor/station/user:onyourwave/feedback?batch-id=batch-w-1", request.path)
        val body = JSONObject(request.body.readUtf8())
        assertEquals("skip", body.getString("type"))
        assertEquals("11", body.getString("trackId"))
        assertEquals("2026-12-26T10:00:00+05:00", body.getString("timestamp"))
        assertEquals(0.1, body.getDouble("totalPlayedSeconds"), 0.0001)
    }

    @Test
    fun downloadInfo_parsesVariants() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"result":[
                    {"codec":"aac","bitrateInKbps":192,"downloadInfoUrl":"https://example.invalid/a","preview":false},
                    {"codec":"mp3","bitrateInKbps":128,"downloadInfoUrl":"https://example.invalid/m","preview":true}
                ]}"""
            )
        )
        val variants = api().downloadInfo("token", "123")
        assertEquals(2, variants.size)
        assertEquals(StreamVariant("aac", 192, "https://example.invalid/a", false), variants[0])
        assertEquals(StreamVariant("mp3", 128, "https://example.invalid/m", true), variants[1])
        assertEquals("/tracks/123/download-info", server.takeRequest().path)
    }
}
