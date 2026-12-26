package com.safonov.yamatv14.data.update

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Доступное обновление из последнего релиза на GitHub. */
data class UpdateRelease(
    val tag: String,
    val versionName: String,
    val versionCode: Int,
    val apkName: String,
    val apkUrl: String,
    val sizeBytes: Long?
)

internal val RELEASE_APK_REGEX = Regex("""^YamAtv-(\d+(?:\.\d+)+)-(\d+)-release\.apk$""")

/** Разбирает имя APK релиза вида `YamAtv-<versionName>-<versionCode>-release.apk`. */
fun parseReleaseApkName(fileName: String): Pair<String, Int>? {
    val match = RELEASE_APK_REGEX.matchEntire(fileName) ?: return null
    val versionName = match.groupValues[1].takeIf { it.isNotBlank() } ?: return null
    val versionCode = match.groupValues[2].toIntOrNull() ?: return null
    return versionName to versionCode
}

/** Разбирает ответ GitHub `releases/latest`: берёт release-APK из вложений релиза. */
fun parseLatestRelease(json: String): UpdateRelease {
    val root = try {
        JSONObject(json)
    } catch (e: Exception) {
        throw ApiException("Неожиданный ответ GitHub при проверке обновлений.", cause = e)
    }
    val tag = root.optString("tag_name").trim()
    val assets: JSONArray = root.optJSONArray("assets") ?: JSONArray()
    for (i in 0 until assets.length()) {
        val asset = assets.optJSONObject(i) ?: continue
        val name = asset.optString("name")
        val parsed = parseReleaseApkName(name) ?: continue
        val url = asset.optString("browser_download_url").trim()
        if (url.isBlank()) continue
        val size = asset.optLong("size", 0L).takeIf { it > 0L }
        return UpdateRelease(
            tag = tag,
            versionName = parsed.first,
            versionCode = parsed.second,
            apkName = name,
            apkUrl = url,
            sizeBytes = size
        )
    }
    throw ApiException("В последнем релизе на GitHub не найден APK обновления.")
}

/** Обновление доступно, если versionCode релиза больше установленного. */
fun hasUpdate(release: UpdateRelease, currentVersionCode: Int): Boolean =
    release.versionCode > currentVersionCode

/**
 * Проверка и скачивание обновлений по публичным релизам GitHub.
 * Проверка идёт через общий [NetworkClient] (таймауты, ретраи GET),
 * скачивание — отдельным клиентом с увеличенным таймаутом чтения.
 */
class UpdateRepository(
    private val network: NetworkClient = NetworkClient(),
    private val latestReleaseUrl: String = LATEST_RELEASE_URL,
    private val downloadClient: OkHttpClient = defaultDownloadClient()
) {
    suspend fun fetchLatestRelease(): UpdateRelease {
        val request = network.newRequest(latestReleaseUrl, token = null)
            .header("Accept", "application/vnd.github+json")
            .get()
            .build()
        return try {
            parseLatestRelease(network.execute(request))
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            throw mapGitHubError(e)
        } catch (e: Exception) {
            throw ApiException("Не удалось проверить обновления. Попробуйте позже.", cause = e)
        }
    }

    /**
     * Скачивает APK в [destFile] (сначала во временный `.part`, затем переименование).
     * [onProgress] получает процент 0..100, если размер известен, иначе null.
     */
    suspend fun downloadApk(
        release: UpdateRelease,
        destFile: File,
        onProgress: (Int?) -> Unit = {}
    ): File = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(release.apkUrl)
            .header("User-Agent", NetworkClient.USER_AGENT)
            .get()
            .build()
        val call = downloadClient.newCall(request)
        val job = currentCoroutineContext()[Job]
        val cancelHandle = job?.invokeOnCompletion { cause ->
            if (cause != null) runCatching { call.cancel() }
        }
        destFile.parentFile?.mkdirs()
        val part = File(destFile.parentFile, destFile.name + ".part")
        try {
            val response = call.execute()
            response.use { r ->
                if (!r.isSuccessful) {
                    throw ApiException("Не удалось скачать обновление (HTTP ${r.code}).", r.code)
                }
                val body = r.body
                    ?: throw ApiException("Сервер вернул пустой ответ при скачивании обновления.")
                val total = body.contentLength().takeIf { it > 0L } ?: release.sizeBytes ?: -1L
                onProgress(if (total > 0L) 0 else null)
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var downloaded = 0L
                        var lastPercent = -1
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (total > 0L) {
                                val percent = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress(percent)
                                }
                            }
                        }
                    }
                }
                if (destFile.exists()) destFile.delete()
                if (!part.renameTo(destFile)) {
                    part.copyTo(destFile, overwrite = true)
                    part.delete()
                }
                onProgress(100)
                destFile
            }
        } catch (e: CancellationException) {
            runCatching { call.cancel() }
            runCatching { part.delete() }
            throw e
        } catch (e: ApiException) {
            runCatching { part.delete() }
            throw e
        } catch (e: IOException) {
            runCatching { part.delete() }
            throw ApiException("Не удалось скачать обновление. Проверьте подключение.", cause = e)
        } finally {
            cancelHandle?.dispose()
        }
    }

    private fun mapGitHubError(e: ApiException): ApiException {
        val message = when (e.statusCode) {
            in 500..599 -> "Сервер GitHub временно недоступен. Попробуйте позже."
            403, 429 -> "GitHub временно ограничил запросы. Попробуйте позже."
            404 -> "Релизы обновлений на GitHub не найдены."
            else -> return e
        }
        return ApiException(message, e.statusCode, e)
    }

    companion object {
        const val REPO = "safonovivan/YamAtv"
        const val LATEST_RELEASE_URL = "https://api.github.com/repos/$REPO/releases/latest"

        fun defaultDownloadClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
