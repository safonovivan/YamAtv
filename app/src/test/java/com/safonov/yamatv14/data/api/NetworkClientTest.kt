package com.safonov.yamatv14.data.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.Proxy
import java.util.concurrent.TimeUnit

class NetworkClientTest {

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

    private fun testClient(
        readTimeoutMs: Long = 2000,
        callTimeoutMs: Long = 3000
    ): OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(1, TimeUnit.SECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .callTimeout(callTimeoutMs, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun api(
        retries: Int = 2,
        retryDelayMs: Long = 10L,
        client: OkHttpClient = testClient()
    ) = YandexApi(
        NetworkClient(
            client = client,
            baseUrl = server.url("/").toString(),
            maxRetries = retries,
            retryDelayMs = retryDelayMs
        )
    )

    private val okBody =
        """{"result":{"account":{"uid":42,"login":"tester"},"plus":{"hasPlus":true}}}"""

    @Test
    fun unauthorized_isNotRetried() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        val error = runCatching { api().accountStatus("token") }.exceptionOrNull()
        assertTrue(error is UnauthorizedException)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun serverError_retriedThreeTimes_thenFriendlyMessage() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(500)) }
        val error = runCatching { api().accountStatus("token") }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Сервер Яндекс Музыки временно недоступен. Попробуйте позже.", error?.message)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun serverError_thenSuccess_returnsAccount() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setBody(okBody))
        val account = api().accountStatus("token")
        assertEquals(42L, account.uid)
        assertEquals("tester", account.login)
        assertTrue(account.hasPlus)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rateLimit_retried_thenFriendlyMessage() = runBlocking {
        repeat(3) { server.enqueue(MockResponse().setResponseCode(429)) }
        val error = runCatching { api().accountStatus("token") }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Слишком много запросов. Попробуйте позже.", error?.message)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun timeout_retried_thenFriendlyMessage() = runBlocking {
        repeat(3) {
            server.enqueue(MockResponse().setBody(okBody).setBodyDelay(500, TimeUnit.MILLISECONDS))
        }
        val client = testClient(readTimeoutMs = 100, callTimeoutMs = 300)
        val error = runCatching {
            api(retries = 2, client = client).accountStatus("token")
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Сервер не ответил вовремя. Попробуйте ещё раз.", error?.message)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun connectionRefused_mapsToNoInternet() = runBlocking {
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(300, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
        val network = NetworkClient(
            client = client,
            baseUrl = "http://127.0.0.1:1",
            maxRetries = 0,
            retryDelayMs = 1
        )
        val error = runCatching { network.get("/account/status", "token") }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Нет подключения к интернету. Проверьте сеть.", error?.message)
    }

    @Test
    fun parseError_notRetried_friendlyMessage() = runBlocking {
        server.enqueue(MockResponse().setBody("not json"))
        val error = runCatching { api().accountStatus("token") }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Неожиданный ответ сервера.", error?.message)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun cancellation_abortsRequest() = runBlocking {
        server.enqueue(MockResponse().setBody(okBody).setBodyDelay(2, TimeUnit.SECONDS))
        val job = launch(Dispatchers.Default) {
            runCatching { api(retries = 0).accountStatus("token") }
        }
        delay(150)
        val started = System.currentTimeMillis()
        job.cancelAndJoin()
        val elapsed = System.currentTimeMillis() - started
        assertTrue(job.isCancelled)
        assertTrue("cancel took ${elapsed}ms", elapsed < 1000)
    }
}
