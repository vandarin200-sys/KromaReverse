package com.example.update

import android.os.Build
import java.io.File
import java.util.zip.ZipFile

/**
 * JNI bridge to the small C++ NDK helper (`app/src/main/cpp/update_native.cpp`,
 * `libkroma_update_jni.so`).
 *
 * C++ provides only helpers that do not duplicate the Rust engine:
 * - compile-time ABI tag of the loaded helper,
 * - free storage check via `statvfs` before downloading,
 * - cheap ZIP/APK container validation (End-Of-Central-Directory + required entries).
 *
 * Hashing and digest verification stay in [NativeUpdateCore] (Rust).
 */
object NativeUpdateHelper {
    val isLoaded: Boolean = try {
        System.loadLibrary("kroma_update_jni")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    } catch (_: SecurityException) {
        false
    }

    private external fun nativeAbiTag(): String
    private external fun nativeAvailableBytes(path: String): Long
    private external fun nativeHasZipEntries(path: String, names: Array<String>): Boolean

    val APK_REQUIRED_ENTRIES: Array<String> = arrayOf("AndroidManifest.xml", "classes.dex", "resources.arsc")

    val abiTag: String
        get() {
            if (isLoaded) {
                try {
                    val native = nativeAbiTag()
                    if (native.isNotBlank() && native != "unknown") return native
                } catch (_: Exception) {
                    // Fall through to the platform value.
                }
            }
            return try {
                Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
            } catch (_: Throwable) {
                "unknown"
            }
        }

    /** Free bytes available to the app for [path], or -1 when unknown. */
    fun availableBytes(path: String): Long {
        if (isLoaded) {
            try {
                val native = nativeAvailableBytes(path)
                if (native > 0) return native
            } catch (_: Exception) {
                // Fall through to the standard library implementation.
            }
        }
        return try {
            File(path).usableSpace
        } catch (_: Exception) {
            -1L
        }
    }

    fun looksLikeApk(file: File): Boolean = hasZipEntries(file, APK_REQUIRED_ENTRIES)

    fun hasZipEntries(file: File, names: Array<String>): Boolean {
        if (!file.isFile || names.isEmpty()) return false
        if (isLoaded) {
            try {
                return nativeHasZipEntries(file.absolutePath, names)
            } catch (_: Exception) {
                // Fall through to java.util.zip.
            }
        }
        return try {
            ZipFile(file).use { zip -> names.all { name -> zip.getEntry(name) != null } }
        } catch (_: Exception) {
            false
        }
    }
}
