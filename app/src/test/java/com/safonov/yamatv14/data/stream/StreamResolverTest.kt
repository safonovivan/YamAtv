package com.safonov.yamatv14.data.stream

import com.safonov.yamatv14.data.api.NetworkClient
import com.safonov.yamatv14.data.api.StreamVariant
import com.safonov.yamatv14.data.api.YandexApi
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
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit

class StreamResolverTest {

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

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(1, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .callTimeout(3, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun resolver(token: String? = "token"): StreamResolver {
        val network = NetworkClient(
            client = testClient(),
            baseUrl = server.url("/").toString(),
            maxRetries = 0,
            retryDelayMs = 1L
        )
        return StreamResolver(
            api = YandexApi(network),
            tokenProvider = { token },
            network = network
        )
    }

    @Test
    fun chooseStreamVariant_prefersBitrateNonPreviewAndAacTieBreak() {
        val variants = listOf(
            StreamVariant("mp3", 320, "u-mp3-320", false),
            StreamVariant("aac", 192, "u-aac-192", false),
            StreamVariant("aac", 320, "u-aac-320-preview", true),
            StreamVariant("flac", 1000, "u-flac", false),
            StreamVariant("mp3", 192, "u-mp3-192", false)
        )
        assertEquals("u-mp3-320", StreamResolver.chooseStreamVariant(variants)?.downloadInfoUrl)

        val tie = listOf(
            StreamVariant("mp3", 192, "u-mp3", false),
            StreamVariant("aac", 192, "u-aac", false)
        )
        assertEquals("u-aac", StreamResolver.chooseStreamVariant(tie)?.downloadInfoUrl)
    }

    @Test
    fun chooseStreamVariant_fallbackAndEmpty() {
        val previewOnly = listOf(StreamVariant("mp3", 128, "u-preview-only", true))
        assertEquals("u-preview-only", StreamResolver.chooseStreamVariant(previewOnly)?.downloadInfoUrl)

        val unsupported = listOf(StreamVariant("wav", 320, "u-wav", false))
        assertEquals("u-wav", StreamResolver.chooseStreamVariant(unsupported)?.downloadInfoUrl)

        assertNull(StreamResolver.chooseStreamVariant(emptyList()))
    }

    @Test
    fun buildStreamUrl_buildsHashedLinkFromXml() {
        val xml = """
            <download-info>
              <host>strm.yandex.ru</host>
              <path>/path/to/file.mp3</path>
              <ts>1700000000</ts>
              <s>abcdef</s>
            </download-info>
        """.trimIndent()
        val url = StreamResolver.buildStreamUrl(xml, "mp3")
        assertEquals(
            "https://strm.yandex.ru/get-mp3/6c6cb9908f58ec176e46a82ba3dd13f9/1700000000/path/to/file.mp3",
            url
        )
    }

    @Test
    fun buildStreamUrl_missingTagReturnsNull() {
        val xml = "<download-info><host>h</host><path>/p</path><ts>1</ts></download-info>"
        assertNull(StreamResolver.buildStreamUrl(xml, "mp3"))
    }

    @Test
    fun resolve_downloadsInfoAndXml_thenCaches() = runBlocking {
        val xml = "<download-info><host>strm.example</host><path>/x/t.mp3</path>" +
            "<ts>1700000000</ts><s>abcdef</s></download-info>"
        val xmlUrl = server.url("/xml/track-1").toString()
        server.enqueue(
            MockResponse().setBody(
                """{"result":[{"codec":"aac","bitrateInKbps":192,"downloadInfoUrl":"$xmlUrl","preview":false}]}"""
            )
        )
        server.enqueue(MockResponse().setBody(xml))

        val resolver = resolver()
        val first = resolver.resolve("track-1")
        val second = resolver.resolve("track-1")

        assertEquals(first, second)
        assertEquals(StreamResolver.buildStreamUrl(xml, "aac"), first)
        assertEquals(true, first!!.startsWith("https://strm.example/get-aac/"))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun resolve_noTokenAndEmptyVariants_throwIOException() = runBlocking {
        val noToken = runCatching { resolver(token = null).resolve("track-1") }.exceptionOrNull()
        assertTrue(noToken is IOException)

        server.enqueue(MockResponse().setBody("""{"result":[]}"""))
        val empty = runCatching { resolver().resolve("track-1") }.exceptionOrNull()
        assertTrue(empty is IOException)
        assertEquals("Для трека нет доступного потока", empty?.message)
    }
}
