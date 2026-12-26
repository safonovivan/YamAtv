package com.safonov.yamatv14.data.update

import com.safonov.yamatv14.data.api.ApiException
import com.safonov.yamatv14.data.api.NetworkClient
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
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

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val releaseJson = """
        {
          "tag_name": "v0.4.35",
          "name": "Обновление",
          "assets": [
            {"name": "readme.txt", "browser_download_url": "https://example.invalid/readme.txt", "size": 10},
            {"name": "YamAtv-0.4.35-95-release.apk", "browser_download_url": "https://example.invalid/YamAtv-0.4.35-95-release.apk", "size": 12345}
          ]
        }
    """.trimIndent()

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

    @Test
    fun parseLatestRelease_picksReleaseApkAndVersion() {
        val release = parseLatestRelease(releaseJson)
        assertEquals("v0.4.35", release.tag)
        assertEquals("0.4.35", release.versionName)
        assertEquals(95, release.versionCode)
        assertEquals("YamAtv-0.4.35-95-release.apk", release.apkName)
        assertEquals("https://example.invalid/YamAtv-0.4.35-95-release.apk", release.apkUrl)
        assertEquals(12345L, release.sizeBytes)
    }

    @Test
    fun parseLatestRelease_withoutReleaseApk_throws() {
        val json = """{"tag_name":"v0.4.35","assets":[{"name":"readme.txt","browser_download_url":"https://example.invalid/readme.txt"}]}"""
        val error = runCatching { parseLatestRelease(json) }.exceptionOrNull()
        assertTrue(error is ApiException)
        assertEquals("В последнем релизе на GitHub не найден APK обновления.", error?.message)
    }

    @Test
    fun parseReleaseApkName_rejectsForeignFiles() {
        assertEquals("0.4.35" to 95, parseReleaseApkName("YamAtv-0.4.35-95-release.apk"))
        assertNull(parseReleaseApkName("YamAtv-0.4.34-94-debug.apk"))
        assertNull(parseReleaseApkName("readme.txt"))
        assertNull(parseReleaseApkName("YamAtv-0.4.35-release.apk"))
    }

    @Test
    fun hasUpdate_comparesVersionCodes() {
        val release = parseLatestRelease(releaseJson)
        assertTrue(hasUpdate(release, 94))
        assertFalse(hasUpdate(release, 95))
        assertFalse(hasUpdate(release, 96))
    }

    @Test
    fun fetchLatestRelease_readsGitHubResponse() = runBlocking {
        server.enqueue(MockResponse().setBody(releaseJson))
        val release = repository().fetchLatestRelease()
        assertEquals(95, release.versionCode)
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
    fun downloadApk_writesFileAndReportsProgress() = runBlocking {
        val payload = ByteArray(64 * 1024) { (it % 251).toByte() }
        server.enqueue(MockResponse().setBody(Buffer().write(payload)))
        val release = UpdateRelease(
            tag = "v0.4.35",
            versionName = "0.4.35",
            versionCode = 95,
            apkName = "YamAtv-0.4.35-95-release.apk",
            apkUrl = server.url("/download/YamAtv-0.4.35-95-release.apk").toString(),
            sizeBytes = payload.size.toLong()
        )
        val dest = File(tempFolder.root, "updates/YamAtv-0.4.35-95-release.apk")
        val progress = mutableListOf<Int?>()
        val file = repository().downloadApk(release, dest) { progress += it }
        assertEquals(dest, file)
        assertTrue(dest.exists())
        assertEquals(payload.size, dest.readBytes().size)
        assertTrue(progress.isNotEmpty())
        assertEquals(100, progress.last())
        assertFalse(File(dest.parentFile, dest.name + ".part").exists())
    }
}
