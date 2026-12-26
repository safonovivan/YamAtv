package com.safonov.yamatv14.data.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class UnauthorizedException : IOException("HTTP 401")

class ApiException(
    val userMessage: String,
    val statusCode: Int? = null,
    cause: Throwable? = null
) : IOException(userMessage, cause)

private class HttpStatusException(val code: Int) : IOException("HTTP $code")

/**
 * Единый сетевой слой приложения: один OkHttpClient с таймаутами и общими заголовками,
 * ретраи только для идемпотентных GET при сетевых сбоях, 5xx и 429, понятные тексты ошибок.
 */
class NetworkClient(
    private val client: OkHttpClient = defaultHttpClient(),
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
) {
    fun newRequest(path: String, token: String?): Request.Builder {
        val url = if (path.startsWith("http")) path else baseUrl.trimEnd('/') + path
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("X-Yandex-Music-Client", CLIENT_HEADER)
        if (!token.isNullOrBlank()) builder.header("Authorization", "OAuth $token")
        return builder
    }

    suspend fun get(path: String, token: String?): String =
        execute(newRequest(path, token).get().build())

    suspend fun execute(request: Request): String {
        var retries = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val result = runCatching { callOnce(request) }
            val error = result.exceptionOrNull()
            if (error == null) return result.getOrThrow()
            if (error is CancellationException) throw error
            if (canRetry(request, error) && retries < maxRetries) {
                retries += 1
                delay(retryDelayMs * (1L shl (retries - 1)))
                continue
            }
            throw mapError(error)
        }
    }

    private suspend fun callOnce(request: Request): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(request)
        cont.invokeOnCancellation { runCatching { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isActive) return
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                val bodyResult = runCatching {
                    response.use { r ->
                        val body = r.body?.string().orEmpty()
                        if (r.isSuccessful) body else throw HttpStatusException(r.code)
                    }
                }
                if (!cont.isActive) return
                bodyResult.fold(
                    onSuccess = { cont.resume(it) },
                    onFailure = { cont.resumeWithException(it) }
                )
            }
        })
    }

    private fun canRetry(request: Request, error: Throwable): Boolean {
        if (request.method != "GET") return false
        return when (error) {
            is HttpStatusException -> error.code == 429 || error.code in 500..599
            is SocketTimeoutException, is InterruptedIOException -> true
            is UnknownHostException, is ConnectException -> true
            is IOException -> true
            else -> false
        }
    }

    private fun mapError(error: Throwable): Throwable = when (error) {
        is UnauthorizedException -> error
        is ApiException -> error
        is HttpStatusException -> when (error.code) {
            401 -> UnauthorizedException()
            403 -> ApiException("Доступ запрещён.", 403, error)
            404 -> ApiException("Запрошенные данные не найдены.", 404, error)
            429 -> ApiException("Слишком много запросов. Попробуйте позже.", 429, error)
            in 500..599 -> ApiException(
                "Сервер Яндекс Музыки временно недоступен. Попробуйте позже.",
                error.code,
                error
            )
            else -> ApiException("Не удалось выполнить запрос. Проверьте подключение.", error.code, error)
        }
        is SocketTimeoutException, is InterruptedIOException ->
            ApiException("Сервер не ответил вовремя. Попробуйте ещё раз.", cause = error)
        is UnknownHostException, is ConnectException ->
            ApiException("Нет подключения к интернету. Проверьте сеть.", cause = error)
        else -> ApiException("Не удалось выполнить запрос. Проверьте подключение.", cause = error)
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.music.yandex.net"
        const val CLIENT_HEADER = "YandexMusicAndroid/24023621"
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) YAMATV/0.1"
        const val DEFAULT_MAX_RETRIES = 2
        const val DEFAULT_RETRY_DELAY_MS = 400L

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(40, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
