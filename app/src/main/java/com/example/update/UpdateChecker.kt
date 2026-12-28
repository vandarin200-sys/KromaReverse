package com.example.update

import com.example.security.SignatureVerifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException

/**
 * Fetches update metadata for the selected channel, validates it, verifies the digital
 * signature, and compares the remote `versionCode` with the installed version.
 *
 * Rules:
 * - Never offer a version whose `versionCode` is lower than or equal to the installed one
 *   (downgrade prevention).
 * - Stable channel only accepts `stable` metadata; beta channel accepts beta and stable.
 * - Signature must verify with the embedded public key or with the app's own signing
 *   certificate (same key that signs the APK and the metadata in CI).
 */
class UpdateChecker(
    private val config: UpdateConfig,
    private val fetcher: UpdateMetadataFetcher,
    private val embeddedPublicKeyBase64: String,
    private val appSignerKeyProvider: () -> String?,
    private val installedVersionCode: Int = config.currentVersionCode,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun check(channel: UpdateChannel): UpdateCheckResult = withContext(ioDispatcher) {
        try {
            val candidates = buildList {
                if (channel == UpdateChannel.BETA) {
                    resolveBetaMetadataUrl()?.let { add(it) }
                }
                if (none { it == config.latestMetadataUrl }) add(config.latestMetadataUrl)
            }
            var lastFailure: UpdateCheckResult.Failed? = null
            for (url in candidates) {
                val raw = try {
                    String(fetcher.fetchBytes(url, UpdateMetadataParser.MAX_METADATA_BYTES), Charsets.UTF_8)
                } catch (e: IOException) {
                    lastFailure = UpdateCheckResult.Failed(fetchErrorMessage(e), fetchErrorRetryable(e))
                    continue
                }
                when (val parsed = UpdateMetadataParser.parse(raw, config.packageName)) {
                    is MetadataParseResult.Invalid -> return@withContext UpdateCheckResult.Failed(
                        "Metadata pembaruan tidak valid: ${parsed.reason}.",
                        retryable = false
                    )

                    is MetadataParseResult.Valid -> {
                        val metadata = parsed.metadata
                        if (!verifySignature(metadata)) {
                            return@withContext UpdateCheckResult.Failed(
                                "Tanda tangan digital metadata tidak valid. Pembaruan ditolak.",
                                retryable = false
                            )
                        }
                        if (!channel.accepts(metadata.releaseType)) {
                            return@withContext UpdateCheckResult.UpToDate(
                                latest = metadata,
                                note = "Rilis ${metadata.version} adalah rilis beta. Pilih kanal Beta di Pengaturan untuk mendapatkannya."
                            )
                        }
                        if (metadata.versionCode <= installedVersionCode) {
                            return@withContext UpdateCheckResult.UpToDate(latest = metadata)
                        }
                        return@withContext UpdateCheckResult.Available(metadata)
                    }
                }
            }
            lastFailure ?: UpdateCheckResult.Failed("Gagal memeriksa pembaruan.", retryable = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName.ifBlank { "kesalahan tidak dikenal" }
            UpdateCheckResult.Failed("Gagal memeriksa pembaruan: $detail.", retryable = true)
        }
    }

    private fun verifySignature(metadata: UpdateMetadata): Boolean {
        val payload = UpdateSigningPayload.build(metadata)
        if (SignatureVerifier.verify(payload, metadata.signatureBase64, embeddedPublicKeyBase64)) return true
        val runtimeKey = try {
            appSignerKeyProvider()
        } catch (_: Exception) {
            null
        }
        if (!runtimeKey.isNullOrBlank() && runtimeKey != embeddedPublicKeyBase64) {
            return SignatureVerifier.verify(payload, metadata.signatureBase64, runtimeKey)
        }
        return false
    }

    private fun resolveBetaMetadataUrl(): String? {
        return try {
            val bytes = fetcher.fetchBytes(config.releasesApiUrl, UpdateMetadataParser.MAX_METADATA_BYTES)
            val releases = JSONArray(String(bytes, Charsets.UTF_8))
            for (i in 0 until releases.length()) {
                val release = releases.optJSONObject(i) ?: continue
                val assets = release.optJSONArray("assets") ?: continue
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    if (asset.optString("name") == "update.json") {
                        val url = asset.optString("browser_download_url", "")
                        if (url.startsWith("https://")) return url
                    }
                }
            }
            null
        } catch (_: Exception) {
            // Fall back to the latest stable release asset.
            null
        }
    }

    private fun fetchErrorMessage(e: IOException): String {
        val status = (e as? HttpStatusException)?.status
        return when (status) {
            404 -> "Belum ada metadata pembaruan di GitHub Releases."
            403, 429 -> "Batas permintaan GitHub tercapai. Coba lagi nanti."
            else -> e.message?.takeIf { it.isNotBlank() } ?: "Gagal terhubung ke server pembaruan."
        }
    }

    private fun fetchErrorRetryable(e: IOException): Boolean {
        val status = (e as? HttpStatusException)?.status ?: return true
        return status == 408 || status == 429 || status >= 500
    }
}
