package com.example.security

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import android.util.Base64
import java.io.File
import java.security.MessageDigest
import java.security.cert.X509Certificate

data class ApkInspection(
    val packageName: String,
    val versionCode: Long,
    val signerDigests: Set<String>,
)

/**
 * Reads package name, version code, and signing certificates from an APK archive and from the
 * installed app. Used to reject APKs with a wrong package name, a downgraded version, or a
 * different signing certificate before the Android Package Installer is opened.
 */
class ApkSignatureInspector(private val context: Context) {

    fun inspectApk(apkFile: File): ApkInspection? {
        if (!apkFile.isFile || apkFile.length() <= 0L) return null
        val info = try {
            if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
        } catch (_: Exception) {
            null
        } ?: return null
        val packageName = info.packageName ?: return null
        val versionCode = if (Build.VERSION.SDK_INT >= 28) {
            info.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            info.versionCode.toLong()
        }
        val digests = signingDigests(info)
        if (digests.isEmpty()) return null
        return ApkInspection(packageName, versionCode, digests)
    }

    fun installedSignerDigests(): Set<String> {
        val info = try {
            if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
        } catch (_: Exception) {
            null
        } ?: return emptySet()
        return signingDigests(info)
    }

    /** Base64 DER public key of the installed app's signing certificate, or null if unavailable. */
    fun installedPublicKeyBase64(): String? {
        val info = try {
            if (Build.VERSION.SDK_INT >= 28) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
        } catch (_: Exception) {
            null
        } ?: return null
        val cert = installedCertificates(info).firstOrNull() ?: return null
        return try {
            Base64.encodeToString(cert.publicKey.encoded, Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    /** True when the APK's current signer matches one of the installed app's signing certificates. */
    fun isSameSigner(apkDigests: Set<String>): Boolean {
        if (apkDigests.isEmpty()) return false
        val own = installedSignerDigests()
        if (own.isEmpty()) return false
        return apkDigests.any { it in own }
    }

    private fun signingDigests(info: PackageInfo): Set<String> = certificates(info)
        .map { sig -> sha256Hex(sig.toByteArray()) }
        .toSet()

    private fun installedCertificates(info: PackageInfo): List<X509Certificate> =
        certificates(info).mapNotNull { runCatching { it as? X509Certificate }.getOrNull() }

    private fun certificates(info: PackageInfo): List<Signature> {
        val signatures: List<Signature> = if (Build.VERSION.SDK_INT >= 28) {
            val signingInfo = info.signingInfo
            when {
                signingInfo == null -> emptyList()
                signingInfo.hasMultipleSigners() -> signingInfo.apkContentsSigners?.toList() ?: emptyList()
                else -> signingInfo.signingCertificateHistory?.toList() ?: emptyList()
            }
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.toList() ?: emptyList()
        }
        return signatures
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = StringBuilder(digest.size * 2)
        for (byte in digest) {
            val v = byte.toInt() and 0xFF
            out.append("0123456789abcdef"[v ushr 4])
            out.append("0123456789abcdef"[v and 0x0F])
        }
        return out.toString()
    }
}
