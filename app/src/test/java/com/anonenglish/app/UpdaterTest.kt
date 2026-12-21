package com.anonenglish.app.updater

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdaterTest {

    private val appContext: Context
        get() = ApplicationProvider.getApplicationContext()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(Locale.ROOT, it) }

    private fun fakeValidApkBytes(seedByte: Int = 0x41, size: Int = 2048): ByteArray {
        val data = ByteArray(size) { seedByte.toByte() }
        data[0] = 0x50 // 'P'
        data[1] = 0x4B // 'K'
        data[2] = 0x03
        data[3] = 0x04
        return data
    }

    @Test
    fun versionUtilsAndCandidateUrlsCoverAllEdgeCases() {
        assertEquals("v1.0.0", VersionUtils.normalizeVersion("1.0.0"))
        assertEquals("v1.2.3", VersionUtils.normalizeVersion("V1.2.3"))
        assertEquals("", VersionUtils.normalizeVersion("   "))

        assertTrue(VersionUtils.compareVersions("v1.10.0", "v1.9.0") > 0)
        assertEquals(0, VersionUtils.compareVersions("v2.5", "v2.5.0"))
        assertEquals(0, VersionUtils.compareVersions("v1.2.0-beta.1", "1.2.0+build42"))
        assertTrue(VersionUtils.compareVersions("v1.0.1", "v1.0.0") > 0)
        assertTrue(VersionUtils.compareVersions("v1.0.0", "v1.0.1") < 0)

        val validSha = "A".repeat(64)
        assertEquals("a".repeat(64), VersionUtils.normalizeSha256("  $validSha  "))
        assertNull(VersionUtils.normalizeSha256("1234"))
        assertNull(VersionUtils.normalizeSha256("g".repeat(64)))

        assertTrue(VersionUtils.shouldPromptUpdate("v1.1.0", "v1.0.0", skippedVersion = null, isManual = false))
        assertFalse(VersionUtils.shouldPromptUpdate("v1.0.0", "v1.0.0", skippedVersion = null, isManual = true))
        assertFalse(VersionUtils.shouldPromptUpdate("v1.1.0", "v1.0.0", skippedVersion = "v1.1.0", isManual = false))
        assertTrue(VersionUtils.shouldPromptUpdate("v1.2.0", "v1.0.0", skippedVersion = "v1.1.0", isManual = false))
        assertTrue(VersionUtils.shouldPromptUpdate("v1.1.0", "v1.0.0", skippedVersion = "v1.1.0", isManual = true))

        val updater = GithubUpdater(appContext, currentVersionRaw = "1.0.0")
        val githubOrigin = "https://github.com/doralt233/Anon-English/releases/download/v1.1.0/Anon-English-1.1.0.apk"

        // Empty mirrors -> falls back to default mirror prefixes + origin at tail.
        val defaultUrls = updater.buildApkCandidateUrls(
            ReleaseInfo("v1.1.0", "v1.1.0", "notes", "https://github.com/doralt233/Anon-English/releases", apkUrl = githubOrigin)
        )
        assertEquals(GithubUpdater.DEFAULT_MIRROR_PREFIXES.size + 1, defaultUrls.size)
        assertEquals("https://gh-proxy.org/$githubOrigin", defaultUrls.first())
        assertEquals(githubOrigin, defaultUrls.last())

        // Custom mirrors support both prefixes and direct .apk URLs with deduplication + origin fallback.
        val customUrls = updater.buildApkCandidateUrls(
            ReleaseInfo(
                version = "v1.1.0",
                name = "v1.1.0",
                body = "notes",
                htmlUrl = "https://github.com/doralt233/Anon-English/releases",
                apkUrl = githubOrigin,
                apkMirrors = listOf(
                    "https://custom-proxy.example.com",
                    "https://custom-proxy.example.com/",
                    "https://cdn.example.com/Anon-English-1.1.0.apk",
                    githubOrigin,
                ),
            )
        )
        assertEquals(
            listOf(
                "https://custom-proxy.example.com/$githubOrigin",
                "https://cdn.example.com/Anon-English-1.1.0.apk",
                githubOrigin,
            ),
            customUrls,
        )
    }

    @Test
    fun wave1ConcurrentRacePicksHighestVersionAndFallsBackToWave2() = runBlocking {
        // 1. Wave 1: one mirror returns stale v1.0.0, another returns fresh v1.2.0, another times out.
        val wave1Updater = GithubUpdater(
            context = appContext,
            currentVersionRaw = "1.0.0",
            networkChecker = { true },
            textFetcher = { url, _, _ ->
                when {
                    url.startsWith("https://gh-proxy.org/") ->
                        HttpTextResponse(200, """{"version":"v1.0.0","body":"stale"}""")
                    url.startsWith("https://edgeone.gh-proxy.org/") -> {
                        delay(40)
                        HttpTextResponse(200, """{"version":"v1.2.0","body":"fresh release"}""")
                    }
                    url.startsWith("https://wget.la/") ->
                        HttpTextResponse(0, timedOut = true)
                    else -> HttpTextResponse(502, "<html>Bad Gateway</html>")
                }
            },
        )
        val res1 = wave1Updater.checkForUpdates()
        assertTrue(res1 is UpdateCheckResult.UpdateAvailable)
        val avail1 = res1 as UpdateCheckResult.UpdateAvailable
        assertEquals("v1.2.0", avail1.release.version)
        assertEquals("fresh release", avail1.release.body)
        assertEquals(UpdateSource.MIRROR, avail1.source)

        // 2. Wave 1 all fail -> Wave 2 races jsDelivr CDN (stale v1.0.0) vs GitHub API (v1.3.0) and picks v1.3.0.
        val wave2Updater = GithubUpdater(
            context = appContext,
            currentVersionRaw = "1.0.0",
            networkChecker = { true },
            textFetcher = { url, _, _ ->
                when {
                    url.contains("fastly.jsdelivr.net") ->
                        HttpTextResponse(200, """{"version":"v1.0.0","body":"cached"}""")
                    url.contains("api.github.com/repos/") ->
                        HttpTextResponse(
                            200,
                            """{"tag_name":"v1.3.0","name":"Anon English v1.3.0","body":"api release","html_url":"https://github.com/doralt233/Anon-English/releases/tag/v1.3.0","assets":[{"name":"Anon-English-1.3.0.apk","size":123456,"browser_download_url":"https://github.com/doralt233/Anon-English/releases/download/v1.3.0/Anon-English-1.3.0.apk"}]}""",
                        )
                    else -> HttpTextResponse(503, "")
                }
            },
        )
        val res2 = wave2Updater.checkForUpdates()
        assertTrue(res2 is UpdateCheckResult.UpdateAvailable)
        val avail2 = res2 as UpdateCheckResult.UpdateAvailable
        assertEquals("v1.3.0", avail2.release.version)
        assertEquals(UpdateSource.API, avail2.source)
        assertEquals("Anon-English-1.3.0.apk", avail2.release.apkName)
    }

    @Test
    fun downloadFallbackSkipsHtmlErrorAndBadSha256ThenSucceeds() = runBlocking {
        val goodBytes = fakeValidApkBytes(seedByte = 0x55, size = 4096)
        val expectedSha = sha256Hex(goodBytes)
        val badShaBytes = fakeValidApkBytes(seedByte = 0x66, size = 4096)
        val htmlErrorBytes = "<html><body>502 Bad Gateway</body></html>".repeat(40).toByteArray()

        val attemptedUrls = mutableListOf<String>()
        val updater = GithubUpdater(
            context = appContext,
            currentVersionRaw = "1.0.0",
            networkChecker = { true },
            streamOpener = { url ->
                attemptedUrls += url
                val bytes = when {
                    url.contains("mirror-html.invalid") -> htmlErrorBytes
                    url.contains("mirror-badsha.invalid") -> badShaBytes
                    else -> goodBytes
                }
                OpenedDownloadStream(ByteArrayInputStream(bytes), bytes.size.toLong()) {}
            },
            installerInvoker = { GithubUpdater.InstallLaunchResult.INSTALLING },
        )

        val release = ReleaseInfo(
            version = "v1.1.0",
            name = "Anon English v1.1.0",
            body = "update",
            htmlUrl = "https://github.com/doralt233/Anon-English/releases/tag/v1.1.0",
            apkUrl = "https://github.com/doralt233/Anon-English/releases/download/v1.1.0/Anon-English-1.1.0.apk",
            apkMirrors = listOf("https://mirror-html.invalid/", "https://mirror-badsha.invalid/"),
            apkSha256 = expectedSha,
            apkName = "Anon-English-1.1.0.apk",
        )

        val states = mutableListOf<UpdateDownloadState>()
        val finalState = updater.downloadAndInstall(release) { states += it }

        assertEquals(3, attemptedUrls.size)
        assertTrue(finalState is UpdateDownloadState.ReadyToInstall)
        val ready = finalState as UpdateDownloadState.ReadyToInstall
        assertTrue(ready.verifiedSha256)
        assertTrue(ready.usedUrl.startsWith("https://github.com/"))
        val saved = File(ready.apkFilePath)
        assertTrue(saved.exists())
        assertEquals(goodBytes.size.toLong(), saved.length())
        assertFalse(File(saved.parentFile, "${saved.name}.part").exists())
    }

    @Test
    fun downloadCancellationStopsImmediatelyAndDeletesPartFile() = runBlocking {
        val openedCount = AtomicInteger(0)
        val firstChunkDelivered = CountDownLatch(1)
        val updater = GithubUpdater(
            context = appContext,
            currentVersionRaw = "1.0.0",
            networkChecker = { true },
            streamOpener = { _ ->
                openedCount.incrementAndGet()
                val slowStream = object : InputStream() {
                    private var chunks = 0
                    override fun read(): Int = -1
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (chunks == 0) {
                            chunks++
                            b[off] = 0x50
                            b[off + 1] = 0x4B
                            firstChunkDelivered.countDown()
                            return 2
                        }
                        try {
                            Thread.sleep(50)
                        } catch (_: InterruptedException) {
                            return -1
                        }
                        return 2
                    }
                }
                OpenedDownloadStream(slowStream, 10_000_000L) {}
            },
            installerInvoker = { GithubUpdater.InstallLaunchResult.INSTALLING },
        )

        val release = ReleaseInfo(
            version = "v1.1.0",
            name = "v1.1.0",
            body = "update",
            htmlUrl = "https://github.com/doralt233/Anon-English/releases/tag/v1.1.0",
            apkUrl = "https://github.com/doralt233/Anon-English/releases/download/v1.1.0/cancel-test.apk",
            apkMirrors = listOf("https://m1.invalid/", "https://m2.invalid/"),
            apkName = "cancel-test.apk",
        )

        var sawCancellation = false
        val job = launch(kotlinx.coroutines.Dispatchers.Default) {
            try {
                updater.downloadAndInstall(release) {}
            } catch (_: CancellationException) {
                sawCancellation = true
            }
        }
        assertTrue(firstChunkDelivered.await(3, TimeUnit.SECONDS))
        job.cancel()
        job.join()

        assertTrue(sawCancellation)
        assertEquals(1, openedCount.get())
        val updatesDir = File(appContext.cacheDir, "updates")
        assertFalse(File(updatesDir, "cancel-test.apk.part").exists())
    }

    @Test
    fun updatePrefsCooldownAndSkipPersistence() {
        val prefs = UpdatePrefs(appContext)
        prefs.skippedVersion = null
        prefs.autoCheckEnabled = true
        val t0 = 1_700_000_000_000L
        prefs.markAutoCheckDone(t0)
        assertFalse(prefs.isAutoCheckDue(t0 + 1_000L))
        assertTrue(prefs.isAutoCheckDue(t0 + UpdatePrefs.AUTO_CHECK_COOLDOWN_MS))

        prefs.autoCheckEnabled = false
        assertFalse(prefs.isAutoCheckDue(t0 + UpdatePrefs.AUTO_CHECK_COOLDOWN_MS * 2))

        prefs.skippedVersion = "1.2.0"
        assertEquals("v1.2.0", prefs.skippedVersion)
        prefs.skippedVersion = null
        assertNull(prefs.skippedVersion)
    }
}
