package com.safonov.yamatv14.data.update

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.NetworkClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.Proxy
import java.util.concurrent.TimeUnit

class UpdateRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var server: MockWebServer
    private val sha = "a".repeat(64)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun releaseJson(
        tag: String = "v0.12.0",
        apkName: String? = "YamAtv-0.12.0-123-release.apk",
        digest: String? = "sha256:$sha",
        draft: Boolean = false,
        prerelease: Boolean = false
    ): String {
        val assets = JSONArray()
        if (apkName != null) {
            val apk = JSONObject()
                .put("name", apkName)
                .put(
                    "browser_download_url",
                    "https://github.com/safonovivan/YamAtv/releases/download/$tag/$apkName"
                )
                .put("size", 12345L)
            if (digest != null) apk.put("digest", digest)
            assets.put(apk)
        }
        assets.put(
            JSONObject()
                .put("name", "readme.txt")
                .put("browser_download_url", "https://example.invalid/readme.txt")
                .put("size", 10L)
        )
        return JSONObject()
            .put("tag_name", tag)
            .put("name", "Обновление $tag")
            .put("html_url", "https://github.com/safonovivan/YamAtv/releases/tag/$tag")
            .put("draft", draft)
            .put("prerelease", prerelease)
            .put("assets", assets)
            .toString()
    }

    private fun testClient(): OkHttpClient = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY)
        .connectTimeout(1, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .callTimeout(3, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private fun repository() = UpdateRepository(
        network = NetworkClient(
            client = testClient(),
            baseUrl = server.url("/").toString(),
            maxRetries = 0,
            retryDelayMs = 1L
        ),
        latestReleaseUrl = server.url("/releases/latest").toString(),
        downloadClient = testClient()
    )

    private fun release(
        apkUrl: String,
        sha256: String = sha,
        sizeBytes: Long? = null
    ) = UpdateRelease(
        tag = "v0.12.0",
        versionName = "0.12.0",
        versionCode = 123,
        apkName = "YamAtv-0.12.0-123-release.apk",
        apkUrl = apkUrl,
        sizeBytes = sizeBytes,
        sha256 = sha256,
        releaseName = "Обновление v0.12.0",
        htmlUrl = "https://github.com/safonovivan/YamAtv/releases/tag/v0.12.0"
    )

    @Test
    fun parseLatestRelease_picksReleaseApkVersionDigestAndFields() {
        val release = parseLatestRelease(releaseJson())
        assertEquals("v0.12.0", release.tag)
        assertEquals("0.12.0", release.versionName)
        assertEquals(123, release.versionCode)
        assertEquals("YamAtv-0.12.0-123-release.apk", release.apkName)
        assertEquals(
            "https://github.com/safonovivan/YamAtv/releases/download/v0.12.0/YamAtv-0.12.0-123-release.apk",
            release.apkUrl
        )
        assertEquals(12345L, release.sizeBytes)
        assertEquals(sha, release.sha256)
        assertEquals("Обновление v0.12.0", release.releaseName)
        assertEquals("https://github.com/safonovivan/YamAtv/releases/tag/v0.12.0", release.htmlUrl)
    }

    @Test
    fun parseLatestRelease_prefersAssetMatchingTagVersion() {
        val wrongTag = JSONObject()
            .put("name", "YamAtv-0.12.1-124-release.apk")
            .put("browser_download_url", "https://example.invalid/newer.apk")
            .put("size", 100L)
            .put("digest", "sha256:$sha")
        val matchTag = JSONObject()
            .put("name", "YamAtv-0.12.0-123-release.apk")
            .put("browser_download_url", "https://example.invalid/match.apk")
            .put("size", 200L)
            .put("digest", "sha256:$sha")
        val json = JSONObject()
            .put("tag_name", "v0.12.0")
            .put("assets", JSONArray().put(wrongTag).put(matchTag))
            .toString()
        val release = parseLatestRelease(json)
        assertEquals("YamAtv-0.12.0-123-release.apk", release.apkName)
        assertEquals("https://example.invalid/match.apk", release.apkUrl)
    }

    @Test
    fun parseLatestRelease_withoutReleaseApk_throws() {
        val error = runCatching {
            parseLatestRelease(releaseJson(apkName = null))
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("В последнем релизе на GitHub не найден APK обновления.", error?.message)
    }

    @Test
    fun parseLatestRelease_withoutDigest_throws() {
        val error = runCatching {
            parseLatestRelease(releaseJson(digest = null))
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertTrue(error?.message.orEmpty().contains("контрольная сумма"))
    }

    @Test
    fun parseLatestRelease_unpublishedRelease_throws() {
        assertTrue(runCatching { parseLatestRelease(releaseJson(draft = true)) }.isFailure)
        assertTrue(runCatching { parseLatestRelease(releaseJson(prerelease = true)) }.isFailure)
    }

    @Test
    fun parseReleaseApkName_rejectsForeignFiles() {
        assertEquals("0.12.0" to 123, parseReleaseApkName("YamAtv-0.12.0-123-release.apk"))
        assertNull(parseReleaseApkName("YamAtv-0.12.0-123-debug.apk"))
        assertNull(parseReleaseApkName("readme.txt"))
        assertNull(parseReleaseApkName("YamAtv-0.12.0-release.apk"))
    }

    @Test
    fun hasUpdate_comparesVersionCodes() {
        val release = parseLatestRelease(releaseJson())
        assertTrue(hasUpdate(release, 122))
        assertFalse(hasUpdate(release, 123))
        assertFalse(hasUpdate(release, 124))
    }

    @Test
    fun fetchLatestRelease_readsGitHubResponse() = runBlocking {
        server.enqueue(MockResponse().setBody(releaseJson()))
        val release = repository().fetchLatestRelease()
        assertEquals(123, release.versionCode)
        assertEquals(sha, release.sha256)
        val request = server.takeRequest()
        assertEquals("/releases/latest", request.path)
        assertEquals("application/vnd.github+json", request.getHeader("Accept"))
    }

    @Test
    fun fetchLatestRelease_http404_friendlyMessage() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        val error = runCatching { repository().fetchLatestRelease() }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Релизы обновлений на GitHub не найдены.", error?.message)
    }

    @Test
    fun downloadApk_writesFileVerifiesDigestAndReportsProgress() = runBlocking {
        val payload = ByteArray(64 * 1024) { (it % 251).toByte() }
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val release = release(
            apkUrl = server.url("/download/YamAtv-0.12.0-123-release.apk").toString(),
            sha256 = sha256Hex(payload),
            sizeBytes = payload.size.toLong()
        )
        val dest = File(tempFolder.root, "updates/YamAtv-0.12.0-123-release.apk")
        val progress = mutableListOf<Pair<Long, Long>>()
        val file = repository().downloadApk(release, dest) { bytes, total ->
            progress += bytes to total
        }
        assertEquals(dest, file)
        assertTrue(dest.exists())
        assertEquals(payload.size, dest.readBytes().size)
        assertTrue(progress.isNotEmpty())
        assertEquals(payload.size.toLong() to payload.size.toLong(), progress.last())
        assertFalse(File(dest.parentFile, dest.name + ".part").exists())
    }

    @Test
    fun downloadApk_digestMismatch_deletesPartAndFails() = runBlocking {
        val payload = ByteArray(16 * 1024) { 1 }
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val release = release(
            apkUrl = server.url("/download/YamAtv-0.12.0-123-release.apk").toString(),
            sha256 = "b".repeat(64),
            sizeBytes = payload.size.toLong()
        )
        val dest = File(tempFolder.root, "updates/YamAtv-0.12.0-123-release.apk")
        val error = runCatching {
            repository().downloadApk(release, dest) { _, _ -> }
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Контрольная сумма APK не совпала.", error?.message)
        assertFalse(dest.exists())
        assertFalse(File(dest.parentFile, dest.name + ".part").exists())
    }

    @Test
    fun downloadApk_sizeMismatch_fails() = runBlocking {
        val payload = ByteArray(8 * 1024) { 2 }
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val release = release(
            apkUrl = server.url("/download/YamAtv-0.12.0-123-release.apk").toString(),
            sha256 = sha256Hex(payload),
            sizeBytes = payload.size + 1L
        )
        val dest = File(tempFolder.root, "updates/YamAtv-0.12.0-123-release.apk")
        val error = runCatching {
            repository().downloadApk(release, dest) { _, _ -> }
        }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("Размер скачанного файла не совпал.", error?.message)
        assertFalse(dest.exists())
    }

    @Test
    fun sha256Hex_matchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }
}
