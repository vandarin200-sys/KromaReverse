package com.example.update

import java.io.File
import java.security.MessageDigest

/**
 * JNI bridge to the Rust update engine (`native/kroma_update_rs`, `libkroma_update_rs.so`).
 *
 * Rust handles streaming SHA-256 hashing and file integrity verification (size + digest,
 * constant-time compare). On JVM unit tests or builds without the `.so`, callers transparently
 * fall back to `MessageDigest` so the updater stays functional everywhere.
 */
object NativeUpdateCore {
    val isLoaded: Boolean = try {
        System.loadLibrary("kroma_update_rs")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    val engineVersion: String
        get() = if (isLoaded) {
            try {
                nativeUpdateEngineVersion()
            } catch (_: Throwable) {
                "Kotlin Fallback"
            }
        } else {
            "Kotlin Fallback"
        }

    private external fun nativeSha256File(path: String): String?
    private external fun nativeSha256Bytes(data: ByteArray): String?
    private external fun nativeVerifyFile(path: String, expectedHex: String, expectedSize: Long): Boolean
    private external fun nativeUpdateEngineVersion(): String

    fun sha256File(file: File): String {
        if (isLoaded) {
            try {
                val native = nativeSha256File(file.absolutePath)
                if (!native.isNullOrBlank()) return native.lowercase()
            } catch (_: Exception) {
                // Fall through to the Kotlin implementation.
            }
        }
        return fallbackSha256File(file)
    }

    fun sha256Bytes(data: ByteArray): String {
        if (isLoaded) {
            try {
                val native = nativeSha256Bytes(data)
                if (!native.isNullOrBlank()) return native.lowercase()
            } catch (_: Exception) {
                // Fall through to the Kotlin implementation.
            }
        }
        return hex(MessageDigest.getInstance("SHA-256").digest(data))
    }

    /**
     * Verifies [file] against an expected lowercase/uppercase SHA-256 hex digest and an optional
     * byte size ([expectedSize] <= 0 skips the size check).
     */
    fun verifyFile(file: File, expectedSha256: String, expectedSize: Long = 0L): Boolean {
        if (!file.isFile) return false
        if (expectedSize > 0 && file.length() != expectedSize) return false
        val expected = expectedSha256.trim().lowercase()
        if (expected.length != 64 || !expected.all { it in "0123456789abcdef" }) return false
        if (isLoaded) {
            try {
                return nativeVerifyFile(file.absolutePath, expected, expectedSize)
            } catch (_: Exception) {
                // Fall through to the Kotlin implementation.
            }
        }
        val actual = fallbackSha256File(file)
        return MessageDigest.isEqual(actual.toByteArray(Charsets.US_ASCII), expected.toByteArray(Charsets.US_ASCII))
    }

    private fun fallbackSha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray): String {
        val chars = "0123456789abcdef"
        val out = StringBuilder(bytes.size * 2)
        for (byte in bytes) {
            val v = byte.toInt() and 0xFF
            out.append(chars[v ushr 4])
            out.append(chars[v and 0x0F])
        }
        return out.toString()
    }
}
