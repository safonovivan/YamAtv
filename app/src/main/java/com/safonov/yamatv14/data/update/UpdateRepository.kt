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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Доступное обновление из последнего релиза на GitHub. */
data class UpdateRelease(
    val tag: String,
    val versionName: String,
    val versionCode: Int,
    val apkName: String,
    val apkUrl: String,
    val sizeBytes: Long?,
    val sha256: String,
    val releaseName: String,
    val htmlUrl: String
)

internal val RELEASE_APK_REGEX = Regex("""^YamAtv-(\d+(?:\.\d+)+)-(\d+)-release\.apk$""")
private val SHA256_REGEX = Regex("""^[0-9a-fA-F]{64}$""")

/** Разбирает имя APK релиза вида `YamAtv-<versionName>-<versionCode>-release.apk`. */
fun parseReleaseApkName(fileName: String): Pair<String, Int>? {
    val match = RELEASE_APK_REGEX.matchEntire(fileName) ?: return null
    val versionName = match.groupValues[1].takeIf { it.isNotBlank() } ?: return null
    val versionCode = match.groupValues[2].toIntOrNull() ?: return null
    return versionName to versionCode
}

/**
 * Разбирает ответ GitHub `releases/latest`: берёт release-APK из вложений релиза,
 * требует контрольную сумму `digest: sha256:…` и HTTPS-ссылку (как в book-receipts).
 */
fun parseLatestRelease(json: String): UpdateRelease {
    val root = try {
        JSONObject(json)
    } catch (e: Exception) {
        throw ApiException("Неожиданный ответ GitHub при проверке обновлений.", cause = e)
    }
    if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
        throw ApiException("Релиз ещё не опубликован.")
    }
    val tag = root.optString("tag_name").trim()
    val expectedVersion = tag.trimStart('v', 'V')
    val assets: JSONArray = root.optJSONArray("assets") ?: JSONArray()
    data class Candidate(
        val name: String,
        val versionName: String,
        val versionCode: Int,
        val url: String,
        val size: Long?,
        val digest: String
    )
    val candidates = mutableListOf<Candidate>()
    for (i in 0 until assets.length()) {
        val asset = assets.optJSONObject(i) ?: continue
        val name = asset.optString("name").trim()
        val parsed = parseReleaseApkName(name) ?: continue
        val url = asset.optString("browser_download_url").trim()
        val size = asset.optLong("size", 0L).takeIf { it > 0L }
        candidates += Candidate(
            name = name,
            versionName = parsed.first,
            versionCode = parsed.second,
            url = url,
            size = size,
            digest = asset.optString("digest").trim()
        )
    }
    val asset = candidates.firstOrNull { it.versionName == expectedVersion }
        ?: candidates.firstOrNull()
        ?: throw ApiException("В последнем релизе на GitHub не найден APK обновления.")
    if (!asset.url.startsWith("https://")) {
        throw ApiException("В релизе указана небезопасная ссылка на APK.")
    }
    val sha256 = if (asset.digest.startsWith("sha256:", ignoreCase = true)) {
        asset.digest.substring(7).trim()
    } else {
        ""
    }
    if (!SHA256_REGEX.matches(sha256)) {
        throw ApiException("В релизе не указана корректная контрольная сумма APK.")
    }
    return UpdateRelease(
        tag = tag,
        versionName = asset.versionName,
        versionCode = asset.versionCode,
        apkName = asset.name,
        apkUrl = asset.url,
        sizeBytes = asset.size,
        sha256 = sha256.lowercase(),
        releaseName = root.optString("name").trim().ifBlank { "Версия ${asset.versionName}" },
        htmlUrl = root.optString("html_url").trim()
    )
}

/** Обновление доступно, если versionCode релиза больше установленного. */
fun hasUpdate(release: UpdateRelease, currentVersionCode: Int): Boolean =
    release.versionCode > currentVersionCode

internal fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

/**
 * Проверка и скачивание обновлений по публичным релизам GitHub.
 * Проверка идёт через общий [NetworkClient] (таймауты, ретраи GET),
 * скачивание — отдельным клиентом с увеличенным таймаутом чтения.
 * Загруженный APK сверяется по SHA-256 и размеру (digest из ответа GitHub).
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
     * [onProgress] получает скачанные байты и общий размер (или -1, если размер неизвестен).
     * После загрузки проверяются размер и SHA-256; при ошибке временный файл удаляется.
     */
    suspend fun downloadApk(
        release: UpdateRelease,
        destFile: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): File = withContext(Dispatchers.IO) {
        if (!SHA256_REGEX.matches(release.sha256)) {
            throw ApiException("В релизе не указана корректная контрольная сумма APK.")
        }
        val request = Request.Builder()
            .url(release.apkUrl)
            .header("User-Agent", NetworkClient.USER_AGENT)
            .header("Accept", "application/octet-stream")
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
            if (part.exists()) part.delete()
            val response = call.execute()
            response.use { r ->
                if (!r.isSuccessful) {
                    throw ApiException("Не удалось скачать обновление (HTTP ${r.code}).", r.code)
                }
                val body = r.body
                    ?: throw ApiException("Сервер вернул пустой ответ при скачивании обновления.")
                val total = release.sizeBytes ?: body.contentLength().takeIf { it > 0L } ?: -1L
                onProgress(0L, total)
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                body.byteStream().use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                    }
                }
                val sizeOk = if (release.sizeBytes != null) {
                    downloaded == release.sizeBytes
                } else {
                    total <= 0L || downloaded == total
                }
                if (!sizeOk) {
                    throw ApiException("Размер скачанного файла не совпал.")
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(release.sha256, ignoreCase = true)) {
                    throw ApiException("Контрольная сумма APK не совпала.")
                }
                if (destFile.exists()) destFile.delete()
                if (!part.renameTo(destFile)) {
                    part.copyTo(destFile, overwrite = true)
                    part.delete()
                }
                onProgress(downloaded, total)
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
