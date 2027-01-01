package com.safonov.yamatv14.data.api

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Proxy
import java.util.concurrent.TimeUnit

class LyricsApiTest {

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
                .build(),
            baseUrl = server.url("/").toString(),
            maxRetries = 0,
            retryDelayMs = 10L
        )
    )

    @Test
    fun lyrics_requestsSignedLrcThenDownloadsIt() = runBlocking {
        val lrcUrl = server.url("/lrc/12345678.txt").toString()
        server.enqueue(MockResponse().setBody("""{"result":{"downloadUrl":"$lrcUrl"}}"""))
        server.enqueue(MockResponse().setBody("[00:01.00]Привет"))
        val text = api().lyrics("token", "12345678", 210_000L)
        assertEquals("[00:01.00]Привет", text)
        val meta = server.takeRequest()
        val path = meta.path.orEmpty()
        assertTrue(path, path.startsWith("/tracks/12345678/lyrics?"))
        assertTrue(path, path.contains("format=LRC"))
        assertTrue(path, path.contains("durationMs=210000"))
        assertTrue(path, path.contains("&sign="))
        assertEquals("OAuth token", meta.getHeader("Authorization"))
        val download = server.takeRequest()
        assertEquals("/lrc/12345678.txt", download.path)
    }

    @Test
    fun lyrics_withoutDownloadUrl_returnsNull() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{}}"""))
        assertNull(api().lyrics("token", "1", 0L))
    }
}
