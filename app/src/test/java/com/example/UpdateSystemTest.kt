package com.example

import android.content.Context
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.security.SignatureVerifier
import com.example.update.DownloadConnection
import com.example.update.DownloadResult
import com.example.update.HttpStatusException
import com.example.update.MetadataParseResult
import com.example.update.NativeUpdateCore
import com.example.update.NativeUpdateHelper
import com.example.update.ReleaseType
import com.example.update.UpdateChannel
import com.example.update.UpdateCheckResult
import com.example.update.UpdateChecker
import com.example.update.UpdateConfig
import com.example.update.UpdateDownloadProgress
import com.example.update.UpdateDownloader
import com.example.update.UpdateManager
import com.example.update.UpdateMetadata
import com.example.update.UpdateMetadataFetcher
import com.example.update.UpdateMetadataParser
import com.example.update.UpdatePreferences
import com.example.update.UpdateSigningPayload
import com.example.update.UpdateTransport
import com.example.update.UpdateUiState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UpdateSystemTest {

    private lateinit var context: Context

    companion object {
        private const val PACKAGE = "com.aistudio.kromareverse.vkqmtr"
        private const val VALID_SHA = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        private const val DOWNLOAD_URL =
            "https://github.com/vandarin200-sys/KromaReverse/releases/download/v2.0.0/app-release.apk"

        private val keyPair: KeyPair by lazy {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"))
            generator.generateKeyPair()
        }

        private val otherKeyPair: KeyPair by lazy {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"))
            generator.generateKeyPair()
        }

        private val publicKeyB64: String by lazy {
            Base64.encodeToString(keyPair.public.encoded, Base64.NO_WRAP)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("kroma_update_prefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private fun metadata(
        version: String = "2.0.0",
        versionCode: Int = 20,
        releaseType: ReleaseType = ReleaseType.STABLE,
        mandatory: Boolean = false,
        packageName: String = PACKAGE,
        downloadUrl: String = DOWNLOAD_URL,
        sha256: String = VALID_SHA,
        apkSize: Long = 2048L,
        releaseNotes: String = "Performance improvements and bug fixes",
        publishedAt: String = "2026-12-28",
    ): UpdateMetadata = UpdateMetadata(
        version = version,
        versionCode = versionCode,
        releaseType = releaseType,
        mandatory = mandatory,
        packageName = packageName,
        downloadUrl = downloadUrl,
        sha256 = sha256,
        apkSize = apkSize,
        releaseNotes = releaseNotes,
        publishedAt = publishedAt,
        signatureBase64 = "",
    )

    private fun sign(metadata: UpdateMetadata, pair: KeyPair = keyPair): UpdateMetadata {
        val payload = UpdateSigningPayload.build(metadata)
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(pair.private)
        signer.update(payload)
        val signature = Base64.encodeToString(signer.sign(), Base64.NO_WRAP)
        return metadata.copy(signatureBase64 = signature)
    }

    private fun toJson(metadata: UpdateMetadata): String = JSONObject().apply {
        put("version", metadata.version)
        put("versionCode", metadata.versionCode)
        put("releaseType", metadata.releaseType.wireName)
        put("mandatory", metadata.mandatory)
        put("packageName", metadata.packageName)
        put("downloadUrl", metadata.downloadUrl)
        put("sha256", metadata.sha256)
        put("apkSize", metadata.apkSize)
        put("releaseNotes", metadata.releaseNotes)
        put("publishedAt", metadata.publishedAt)
        put("signature", metadata.signatureBase64)
    }.toString()

    private fun config(installedCode: Int = 10, installedName: String = "1.0") = UpdateConfig(
        repoOwner = "vandarin200-sys",
        repoName = "KromaReverse",
        packageName = PACKAGE,
        currentVersionName = installedName,
        currentVersionCode = installedCode,
    )

    private class FakeFetcher(private val responses: Map<String, () -> ByteArray>) : UpdateMetadataFetcher {
        var calls = 0
        override fun fetchBytes(url: String, maxBytes: Int): ByteArray {
            calls++
            val provider = responses[url] ?: throw HttpStatusException(404, "not found")
            return provider()
        }
    }

    private fun checker(
        json: String,
        installedCode: Int = 10,
        io: CoroutineDispatcher = Dispatchers.Unconfined,
        signerKey: String? = null,
    ): UpdateChecker {
        val cfg = config(installedCode)
        val fetcher = FakeFetcher(mapOf(cfg.latestMetadataUrl to { json.toByteArray() }))
        return UpdateChecker(cfg, fetcher, publicKeyB64, { signerKey }, installedCode, io)
    }

    private fun newManager(
        json: String,
        installedCode: Int = 10,
        transport: UpdateTransport = object : UpdateTransport {
            override fun open(url: String, rangeStart: Long): DownloadConnection = throw IOException("not used")
        },
    ): UpdateManager {
        val cfg = config(installedCode)
        val fetcher = FakeFetcher(mapOf(cfg.latestMetadataUrl to { json.toByteArray() }))
        return UpdateManager(
            context = context,
            config = cfg,
            preferences = UpdatePreferences(context),
            fetcher = fetcher,
            transport = transport,
            embeddedPublicKeyBase64 = publicKeyB64,
            appSignerKeyProvider = { null },
            ioDispatcher = Dispatchers.Unconfined,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
        )
    }

    // ------------------------------------------------------------------
    // Checker: version comparison, channels, signature, invalid metadata
    // ------------------------------------------------------------------

    @Test
    fun newerVersionAvailable_isOfferedAfterSignatureCheck() = runBlocking {
        val signed = sign(metadata(version = "2.0.0", versionCode = 20))
        val result = checker(toJson(signed)).check(UpdateChannel.STABLE)
        assertTrue("Expected Available, got $result", result is UpdateCheckResult.Available)
        val available = result as UpdateCheckResult.Available
        assertEquals("2.0.0", available.metadata.version)
        assertEquals(20, available.metadata.versionCode)
        assertEquals(VALID_SHA, available.metadata.sha256)
        assertEquals(PACKAGE, available.metadata.packageName)
    }

    @Test
    fun noUpdateWhenRemoteVersionIsEqualOrLower_downgradePrevention() = runBlocking {
        val equal = sign(metadata(version = "2.0.0", versionCode = 10))
        val equalResult = checker(toJson(equal), installedCode = 10).check(UpdateChannel.STABLE)
        assertTrue("Equal version must not update, got $equalResult", equalResult is UpdateCheckResult.UpToDate)

        val older = sign(metadata(version = "1.9.0", versionCode = 9))
        val olderResult = checker(toJson(older), installedCode = 10).check(UpdateChannel.STABLE)
        assertTrue("Lower version must not update, got $olderResult", olderResult is UpdateCheckResult.UpToDate)
    }

    @Test
    fun mandatoryUpdate_isParsedAndCannotBeDismissed() {
        val signed = sign(metadata(versionCode = 21, mandatory = true))
        val parsed = UpdateMetadataParser.parse(toJson(signed), PACKAGE)
        assertTrue(parsed is MetadataParseResult.Valid)
        assertTrue((parsed as MetadataParseResult.Valid).metadata.mandatory)

        val manager = newManager(toJson(signed), installedCode = 10)
        manager.checkManually()
        val state = manager.state.value
        assertTrue("Expected Available, got $state", state is UpdateUiState.Available)
        assertTrue((state as UpdateUiState.Available).isMandatory)
        manager.dismiss()
        assertTrue("Mandatory update must stay visible after dismiss", manager.state.value is UpdateUiState.Available)
    }

    @Test
    fun optionalUpdate_laterSkipsVersionInAutoCheck() {
        val signed = sign(metadata(versionCode = 22, mandatory = false))
        val json = toJson(signed)
        val manager = newManager(json, installedCode = 10)
        manager.checkManually()
        assertTrue(manager.state.value is UpdateUiState.Available)
        manager.dismiss()
        assertTrue(manager.state.value is UpdateUiState.Idle)
        assertEquals(22, UpdatePreferences(context).skippedVersionCode)

        // Next app open: auto-check must stay quiet for the skipped version.
        val secondManager = newManager(json, installedCode = 10)
        secondManager.onAppOpened()
        assertTrue("Skipped version must not prompt again, got ${secondManager.state.value}", secondManager.state.value is UpdateUiState.Idle)
    }

    @Test
    fun stableAndBetaChannels_filterReleaseTypes() = runBlocking {
        val beta = sign(metadata(version = "2.1.0-beta.1", versionCode = 20100, releaseType = ReleaseType.BETA))
        val betaJson = toJson(beta)

        // Stable channel refuses a beta-only metadata document.
        val stableChannelResult = checker(betaJson).check(UpdateChannel.STABLE)
        assertTrue("Stable channel must not offer beta release, got $stableChannelResult", stableChannelResult is UpdateCheckResult.UpToDate)
        assertNotNull((stableChannelResult as UpdateCheckResult.UpToDate).note)

        // Beta channel resolves the beta asset from the GitHub releases API and accepts it.
        val cfg = config(installedCode = 10)
        val stableOld = sign(metadata(version = "1.0.0", versionCode = 10, releaseType = ReleaseType.STABLE))
        val betaUrl = "https://github.com/vandarin200-sys/KromaReverse/releases/download/v2.1.0-beta.1/update.json"
        val releasesJson = JSONArray().put(
            JSONObject().put(
                "assets",
                JSONArray().put(
                    JSONObject().put("name", "update.json").put("browser_download_url", betaUrl)
                )
            )
        ).toString()
        val fetcher = FakeFetcher(
            mapOf(
                cfg.releasesApiUrl to { releasesJson.toByteArray() },
                betaUrl to { betaJson.toByteArray() },
                cfg.latestMetadataUrl to { toJson(stableOld).toByteArray() },
            )
        )
        val betaChecker = UpdateChecker(cfg, fetcher, publicKeyB64, { null }, 10, Dispatchers.Unconfined)
        val betaResult = betaChecker.check(UpdateChannel.BETA)
        assertTrue("Beta channel should offer beta release, got $betaResult", betaResult is UpdateCheckResult.Available)
        assertEquals(ReleaseType.BETA, (betaResult as UpdateCheckResult.Available).metadata.releaseType)

        // Beta channel also accepts stable releases.
        val stableNew = sign(metadata(version = "2.0.0", versionCode = 20, releaseType = ReleaseType.STABLE))
        val stableOnBeta = checker(toJson(stableNew)).check(UpdateChannel.BETA)
        assertTrue(stableOnBeta is UpdateCheckResult.Available)
    }

    @Test
    fun invalidMetadata_isRejected() {
        val valid = sign(metadata())
        val invalidCases = listOf(
            "not json at all" to "JSON",
            toJson(valid.copy(version = "abc")) to "version",
            toJson(valid.copy(versionCode = 0)) to "versionCode",
            toJson(valid.copy(packageName = "com.other.app")) to "paket",
            toJson(valid.copy(downloadUrl = "http://github.com/vandarin200-sys/KromaReverse/releases/download/v2.0.0/app-release.apk")) to "downloadUrl",
            toJson(valid.copy(downloadUrl = "https://evil.example.com/app-release.apk")) to "downloadUrl",
            toJson(valid.copy(sha256 = "xyz")) to "sha256",
            toJson(valid.copy(publishedAt = "28-12-2026")) to "publishedAt",
            toJson(valid.copy(signatureBase64 = "")) to "tanda tangan",
            toJson(valid.copy(releaseNotes = "x".repeat(UpdateMetadataParser.MAX_RELEASE_NOTES_LENGTH + 1))) to "catatan",
            "{\"version\":\"2.0.0\"}" to "versionCode",
        )
        for ((json, expectedFragment) in invalidCases) {
            val result = UpdateMetadataParser.parse(json, PACKAGE)
            assertTrue("Expected invalid for ${expectedFragment}: $json", result is MetadataParseResult.Invalid)
            val reason = (result as MetadataParseResult.Invalid).reason
            assertTrue("Reason '$reason' should mention '$expectedFragment'", reason.contains(expectedFragment, ignoreCase = true))
        }
    }

    @Test
    fun invalidMetadata_checkerRejectsWithoutRetry() = runBlocking {
        val result = checker("{ broken json").check(UpdateChannel.STABLE)
        assertTrue(result is UpdateCheckResult.Failed)
        result as UpdateCheckResult.Failed
        assertFalse(result.retryable)
        assertTrue(result.message.contains("tidak valid", ignoreCase = true))
    }

    @Test
    fun tamperedMetadata_failsSignatureVerification() = runBlocking {
        val signed = sign(metadata(versionCode = 30))
        val tamperedJson = toJson(signed.copy(sha256 = "f".repeat(64)))
        val result = checker(tamperedJson).check(UpdateChannel.STABLE)
        assertTrue("Tampered metadata must be rejected, got $result", result is UpdateCheckResult.Failed)
        result as UpdateCheckResult.Failed
        assertFalse(result.retryable)
        assertTrue(result.message.contains("Tanda tangan", ignoreCase = true))
    }

    @Test
    fun metadataSignedByDifferentKey_failsVerification() = runBlocking {
        val signedByOther = sign(metadata(versionCode = 31), otherKeyPair)
        val result = checker(toJson(signedByOther)).check(UpdateChannel.STABLE)
        assertTrue(result is UpdateCheckResult.Failed)
        assertTrue((result as UpdateCheckResult.Failed).message.contains("Tanda tangan", ignoreCase = true))
    }

    @Test
    fun signatureVerifier_rejectsWrongKeyBadSignatureAndTamperedPayload() {
        val signed = sign(metadata(versionCode = 40))
        val payload = UpdateSigningPayload.build(metadata(versionCode = 40))
        assertTrue(SignatureVerifier.verify(payload, signed.signatureBase64, publicKeyB64))
        val otherPublic = Base64.encodeToString(otherKeyPair.public.encoded, Base64.NO_WRAP)
        assertFalse("Wrong public key must fail", SignatureVerifier.verify(payload, signed.signatureBase64, otherPublic))
        assertFalse("Tampered payload must fail", SignatureVerifier.verify(payload + "x".toByteArray(), signed.signatureBase64, publicKeyB64))
        assertFalse("Garbage signature must fail", SignatureVerifier.verify(payload, "!!!not-base64!!!", publicKeyB64))
        assertFalse("Empty key must fail", SignatureVerifier.verify(payload, signed.signatureBase64, ""))
    }

    @Test
    fun networkFailure_isReportedAsRetryableError() = runBlocking {
        val cfg = config(10)
        val fetcher = FakeFetcher(mapOf(cfg.latestMetadataUrl to { throw IOException("Koneksi terputus") }))
        val failingChecker = UpdateChecker(cfg, fetcher, publicKeyB64, { null }, 10, Dispatchers.Unconfined)
        val result = failingChecker.check(UpdateChannel.STABLE)
        assertTrue(result is UpdateCheckResult.Failed)
        assertTrue((result as UpdateCheckResult.Failed).retryable)
    }

    // ------------------------------------------------------------------
    // Downloader: resume, retry, failure, checksum mismatch, invalid APK
    // ------------------------------------------------------------------

    private class FakeConnection(
        override val inputStream: InputStream,
        override val contentLength: Long,
        override val totalLength: Long,
        override val resumed: Boolean,
    ) : DownloadConnection {
        override fun close() = Unit
    }

    private class InterruptingInputStream(
        private val data: ByteArray,
        start: Int,
        private val failAfter: Int,
    ) : InputStream() {
        private var position = start
        private val limit = minOf(data.size, start + failAfter)

        override fun read(): Int {
            if (position >= limit) throw IOException("Koneksi terputus")
            return data[position++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (position >= limit) throw IOException("Koneksi terputus")
            val count = minOf(len, limit - position)
            System.arraycopy(data, position, b, off, count)
            position += count
            return count
        }
    }

    private fun tempDir(): File = Files.createTempDirectory("kroma-update-test").toFile()

    private fun downloader(
        transport: UpdateTransport,
        containerCheck: (File) -> Boolean = { true },
    ) = UpdateDownloader(
        transport = transport,
        maxRetries = 3,
        retryDelayMs = 1L,
        progressIntervalMs = 0L,
        verifyFile = { file, sha, size -> NativeUpdateCore.verifyFile(file, sha, size) },
        hashFile = { file -> NativeUpdateCore.sha256File(file) },
        freeBytes = { Long.MAX_VALUE },
        apkContainerCheck = containerCheck,
    )

    @Test
    fun download_opensConnectionOffTheCallerThread() = runBlocking {
        val dir = tempDir()
        try {
            val caller = Thread.currentThread()
            var openedOn: Thread? = null
            val transport = object : UpdateTransport {
                override fun open(url: String, rangeStart: Long): DownloadConnection {
                    openedOn = Thread.currentThread()
                    throw IOException("Server tidak tersedia")
                }
            }
            val meta = metadata(sha256 = VALID_SHA, apkSize = 100L)
            downloader(transport).download(meta, File(dir, "update.apk")) { }
            assertTrue("Network must not run on the caller (UI) thread", openedOn != null && openedOn !== caller)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun download_resumesAfterInterruption_andReportsProgress() = runBlocking {
        val dir = tempDir()
        try {
            val content = ByteArray(3000) { (it % 251).toByte() }
            val sha = NativeUpdateCore.sha256Bytes(content)
            val meta = metadata(sha256 = sha, apkSize = content.size.toLong())
            val ranges = mutableListOf<Long>()
            val transport = object : UpdateTransport {
                override fun open(url: String, rangeStart: Long): DownloadConnection {
                    ranges.add(rangeStart)
                    return if (rangeStart == 0L) {
                        FakeConnection(
                            inputStream = InterruptingInputStream(content, 0, 1000),
                            contentLength = content.size.toLong(),
                            totalLength = content.size.toLong(),
                            resumed = false,
                        )
                    } else {
                        FakeConnection(
                            inputStream = ByteArrayInputStream(content, rangeStart.toInt(), content.size - rangeStart.toInt()),
                            contentLength = content.size - rangeStart,
                            totalLength = content.size.toLong(),
                            resumed = true,
                        )
                    }
                }
            }
            val progress = mutableListOf<UpdateDownloadProgress>()
            val target = File(dir, "update.apk")
            val result = downloader(transport).download(meta, target) { progress.add(it) }
            assertTrue("Expected success, got $result", result is DownloadResult.Success)
            assertEquals(listOf(0L, 1000L), ranges)
            assertTrue(target.isFile)
            assertTrue(content.contentEquals(target.readBytes()))
            assertEquals(content.size.toLong(), progress.last().downloadedBytes)
            assertEquals(content.size.toLong(), progress.last().totalBytes)
            assertEquals(100, progress.last().percent)
            assertFalse(File(dir, "update.apk.part").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun download_failsWhenServerAlwaysFails_andRetriesBounded() = runBlocking {
        val dir = tempDir()
        try {
            var attempts = 0
            val transport = object : UpdateTransport {
                override fun open(url: String, rangeStart: Long): DownloadConnection {
                    attempts++
                    throw IOException("Server tidak tersedia")
                }
            }
            val meta = metadata(sha256 = VALID_SHA, apkSize = 100L)
            val result = downloader(transport).download(meta, File(dir, "update.apk")) { }
            assertTrue(result is DownloadResult.Failed)
            result as DownloadResult.Failed
            assertTrue(result.retryable)
            assertEquals(3, attempts)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun download_checksumMismatchDeletesCorruptFile() = runBlocking {
        val dir = tempDir()
        try {
            val content = ByteArray(512) { 7 }
            val wrongSha = "b".repeat(64)
            val meta = metadata(sha256 = wrongSha, apkSize = content.size.toLong())
            val transport = object : UpdateTransport {
                override fun open(url: String, rangeStart: Long): DownloadConnection = FakeConnection(
                    inputStream = ByteArrayInputStream(content),
                    contentLength = content.size.toLong(),
                    totalLength = content.size.toLong(),
                    resumed = false,
                )
            }
            val target = File(dir, "update.apk")
            val result = downloader(transport).download(meta, target) { }
            assertTrue("Expected checksum failure, got $result", result is DownloadResult.Failed)
            result as DownloadResult.Failed
            assertTrue(result.checksumMismatch)
            assertTrue(result.message.contains("SHA-256", ignoreCase = true))
            assertFalse(target.exists())
            assertFalse(File(dir, "update.apk.part").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun download_rejectsNonApkContainerEvenWithMatchingHash() = runBlocking {
        val dir = tempDir()
        try {
            val content = "bukan apk".toByteArray()
            val sha = NativeUpdateCore.sha256Bytes(content)
            val meta = metadata(sha256 = sha, apkSize = content.size.toLong())
            val transport = object : UpdateTransport {
                override fun open(url: String, rangeStart: Long): DownloadConnection = FakeConnection(
                    inputStream = ByteArrayInputStream(content),
                    contentLength = content.size.toLong(),
                    totalLength = content.size.toLong(),
                    resumed = false,
                )
            }
            val result = downloader(transport, containerCheck = { false }).download(meta, File(dir, "update.apk")) { }
            assertTrue(result is DownloadResult.Failed)
            assertTrue((result as DownloadResult.Failed).message.contains("APK", ignoreCase = true))
            assertFalse(File(dir, "update.apk").exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    // ------------------------------------------------------------------
    // Preferences
    // ------------------------------------------------------------------

    @Test
    fun completedUpdate_isDetectedOnceAfterVersionIncrease() {
        val prefs = UpdatePreferences(context)
        assertNull("First run must not show completed update", prefs.consumeCompletedUpdate(20000, "2.0.0"))
        assertNull("Same version must not show completed update", prefs.consumeCompletedUpdate(20000, "2.0.0"))
        val completed = prefs.consumeCompletedUpdate(20010, "2.1.0")
        assertNotNull(completed)
        assertEquals("2.1.0", completed!!.versionName)
        assertNull("Completed status must be consumed once", prefs.consumeCompletedUpdate(20010, "2.1.0"))
        assertNull("Downgrade must not show completed update", prefs.consumeCompletedUpdate(19900, "1.9.0"))

        prefs.channel = UpdateChannel.BETA
        assertEquals(UpdateChannel.BETA, UpdatePreferences(context).channel)
    }

    // ------------------------------------------------------------------
    // JNI bridges (Rust + C++) with Kotlin fallbacks on JVM
    // ------------------------------------------------------------------

    @Test
    fun nativeUpdateCore_hashesAndVerifiesFilesAndBytes() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            NativeUpdateCore.sha256Bytes("abc".toByteArray())
        )
        assertTrue(NativeUpdateCore.engineVersion.isNotBlank())

        val dir = tempDir()
        try {
            val file = File(dir, "sample.bin")
            file.writeBytes("kroma-update-apk-payload".toByteArray())
            val expected = "38c0a132a6b68263866bbd3c84c6a3e326bdaa4ee49905c10b6e303b8ccaf1d0"
            assertEquals(expected, NativeUpdateCore.sha256File(file))
            assertTrue(NativeUpdateCore.verifyFile(file, expected, file.length()))
            assertTrue(NativeUpdateCore.verifyFile(file, expected, 0L))
            assertTrue(NativeUpdateCore.verifyFile(file, expected.uppercase(), file.length()))
            assertFalse("Wrong size must fail", NativeUpdateCore.verifyFile(file, expected, file.length() + 1))
            assertFalse("Wrong digest must fail", NativeUpdateCore.verifyFile(file, "0".repeat(64), file.length()))
            assertFalse("Malformed digest must fail", NativeUpdateCore.verifyFile(file, "xyz", 0L))
            assertFalse("Missing file must fail", NativeUpdateCore.verifyFile(File(dir, "missing.bin"), expected, 0L))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun nativeUpdateHelper_checksStorageAndApkContainer() {
        assertTrue(NativeUpdateHelper.abiTag.isNotBlank())
        val dir = tempDir()
        try {
            assertTrue(NativeUpdateHelper.availableBytes(dir.absolutePath) > 0L)

            val apkLike = File(dir, "valid.apk")
            ZipOutputStream(apkLike.outputStream()).use { zip ->
                for (name in listOf("AndroidManifest.xml", "classes.dex", "resources.arsc")) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(byteArrayOf(1, 2, 3))
                    zip.closeEntry()
                }
            }
            assertTrue("APK-like zip must pass container check", NativeUpdateHelper.looksLikeApk(apkLike))

            val incomplete = File(dir, "incomplete.apk")
            ZipOutputStream(incomplete.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
                zip.write(byteArrayOf(1))
                zip.closeEntry()
            }
            assertFalse("Zip without dex/resources must fail", NativeUpdateHelper.looksLikeApk(incomplete))

            val garbage = File(dir, "garbage.apk")
            garbage.writeBytes(ByteArray(64) { 0x7F })
            assertFalse("Random bytes must fail container check", NativeUpdateHelper.looksLikeApk(garbage))
            assertFalse("Missing file must fail container check", NativeUpdateHelper.looksLikeApk(File(dir, "nope.apk")))
        } finally {
            dir.deleteRecursively()
        }
    }
}
