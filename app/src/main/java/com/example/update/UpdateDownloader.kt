package com.example.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Resumable APK downloader with real-time progress, speed reporting, retries, cancellation,
 * storage pre-check, SHA-256 verification (Rust engine with Kotlin fallback), and a cheap
 * ZIP/APK container check (C++ helper with Kotlin fallback).
 *
 * The partial file is kept as `<target>.part` so a failed or cancelled download resumes with
 * an HTTP Range request instead of starting over.
 */
class UpdateDownloader(
    private val transport: UpdateTransport,
    private val maxRetries: Int = 3,
    private val retryDelayMs: Long = 600L,
    private val progressIntervalMs: Long = 120L,
    private val verifyFile: (File, String, Long) -> Boolean = { file, sha, size ->
        NativeUpdateCore.verifyFile(file, sha, size)
    },
    private val hashFile: (File) -> String = { NativeUpdateCore.sha256File(it) },
    private val freeBytes: (String) -> Long = { NativeUpdateHelper.availableBytes(it) },
    private val apkContainerCheck: (File) -> Boolean = { NativeUpdateHelper.looksLikeApk(it) },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Safe to call from the main thread: network and file I/O run on [ioDispatcher]. */
    suspend fun download(
        metadata: UpdateMetadata,
        targetFile: File,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): DownloadResult = withContext(ioDispatcher) {
        downloadWithRetries(metadata, targetFile, onProgress)
    }

    private suspend fun downloadWithRetries(
        metadata: UpdateMetadata,
        targetFile: File,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): DownloadResult {
        val parent = targetFile.parentFile
        parent?.mkdirs()
        val partFile = File(parent, targetFile.name + ".part")
        val directory = parent?.absolutePath ?: "/data"

        if (metadata.apkSize > 0) {
            val free = freeBytes(directory)
            val needed = metadata.apkSize + metadata.apkSize / 10 + 8L * 1024 * 1024
            if (free in 1 until needed) {
                return DownloadResult.Failed(
                    "Ruang penyimpanan tidak cukup untuk mengunduh pembaruan.",
                    retryable = false
                )
            }
        }

        var lastError = "Unduhan gagal."
        var attempt = 0
        while (attempt < maxRetries) {
            val result: DownloadResult = try {
                downloadOnce(metadata, partFile, targetFile, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                DownloadResult.Failed(
                    e.message?.takeIf { it.isNotBlank() } ?: "Koneksi terputus saat mengunduh.",
                    retryable = true
                )
            } catch (e: Exception) {
                val detail = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName.ifBlank { "kesalahan tidak dikenal" }
                DownloadResult.Failed(
                    "Unduhan gagal: $detail",
                    retryable = true
                )
            }
            when (result) {
                is DownloadResult.Success -> return result
                is DownloadResult.Failed -> {
                    // Checksum mismatches are reported to the user (Unduh Ulang) instead of auto-retrying the same bytes.
                    if (!result.retryable || result.checksumMismatch) return result
                    lastError = result.message
                }
            }
            attempt++
            if (attempt < maxRetries) delay(retryDelayMs * attempt)
        }
        return DownloadResult.Failed(
            "$lastError Ketuk Coba Lagi untuk melanjutkan unduhan.",
            retryable = true
        )
    }

    private suspend fun downloadOnce(
        metadata: UpdateMetadata,
        partFile: File,
        targetFile: File,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): DownloadResult {
        if (targetFile.exists()) targetFile.delete()
        var existing = if (partFile.exists()) partFile.length() else 0L
        if (existing > 0 && metadata.apkSize > 0 && existing >= metadata.apkSize) {
            partFile.delete()
            existing = 0L
        }
        val connection = transport.open(metadata.downloadUrl, existing)
        try {
            val append = connection.resumed && existing > 0
            var downloaded = if (append) existing else 0L
            val total = when {
                metadata.apkSize > 0 -> metadata.apkSize
                connection.totalLength > 0 -> connection.totalLength
                connection.contentLength > 0 -> connection.contentLength
                else -> -1L
            }
            val startBytes = downloaded
            val startedNs = System.nanoTime()
            var lastEmitMs = 0L

            FileOutputStream(partFile, append).use { output ->
                connection.inputStream.use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (downloaded > MAX_APK_BYTES) {
                            partFile.delete()
                            return DownloadResult.Failed("Ukuran APK melebihi batas aman.", retryable = false)
                        }
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= progressIntervalMs) {
                            lastEmitMs = now
                            onProgress(
                                UpdateDownloadProgress(
                                    downloadedBytes = downloaded,
                                    totalBytes = total,
                                    bytesPerSecond = computeSpeed(startBytes, downloaded, startedNs),
                                )
                            )
                        }
                    }
                    output.flush()
                    try {
                        output.fd.sync()
                    } catch (_: IOException) {
                        // fsync is best-effort on some file systems.
                    }
                }
            }

            onProgress(
                UpdateDownloadProgress(
                    downloadedBytes = downloaded,
                    totalBytes = total,
                    bytesPerSecond = computeSpeed(startBytes, downloaded, startedNs),
                )
            )

            if (total > 0 && downloaded < total) {
                return DownloadResult.Failed(
                    "Unduhan terputus (${downloaded}/${total} byte).",
                    retryable = true
                )
            }
            if (metadata.apkSize > 0 && partFile.length() != metadata.apkSize) {
                partFile.delete()
                return DownloadResult.Failed("Ukuran APK tidak sesuai metadata.", retryable = true)
            }
            if (!verifyFile(partFile, metadata.sha256, metadata.apkSize)) {
                val actual = runCatching { hashFile(partFile) }.getOrDefault("?")
                partFile.delete()
                return DownloadResult.Failed(
                    "SHA-256 APK tidak cocok (diharapkan ${metadata.sha256.take(12)}…, didapat ${actual.take(12)}…). File rusak atau dimodifikasi.",
                    retryable = true,
                    checksumMismatch = true
                )
            }
            if (!apkContainerCheck(partFile)) {
                partFile.delete()
                return DownloadResult.Failed("File yang diunduh bukan APK yang valid.", retryable = true)
            }
            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            return DownloadResult.Success(targetFile, metadata.sha256)
        } finally {
            connection.close()
        }
    }

    private fun computeSpeed(startBytes: Long, currentBytes: Long, startedNs: Long): Long {
        val elapsedSec = ((System.nanoTime() - startedNs) / 1_000_000_000.0).coerceAtLeast(0.001)
        return ((currentBytes - startBytes) / elapsedSec).toLong().coerceAtLeast(0L)
    }

    companion object {
        const val MAX_APK_BYTES = 512L * 1024 * 1024
    }
}
