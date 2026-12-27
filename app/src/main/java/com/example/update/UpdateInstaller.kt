package com.example.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.app.PendingIntent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.security.ApkSignatureInspector
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed class InstallStartResult {
    data object Started : InstallStartResult()

    data object NeedsPermission : InstallStartResult()

    data class Rejected(val reason: String) : InstallStartResult()
}

/**
 * Installs a verified APK with the modern `PackageInstaller` session API. The APK bytes are
 * streamed into the installer session directly (no FileProvider or world-readable files needed).
 *
 * The Android system still shows its own confirmation dialog unless the user has explicitly
 * allowed installs from this app; this class never tries to bypass that confirmation.
 */
class UpdateInstaller(
    context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val inspector = ApkSignatureInspector(appContext)

    fun canRequestPackageInstalls(): Boolean =
        if (Build.VERSION.SDK_INT >= 26) appContext.packageManager.canRequestPackageInstalls() else true

    fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appContext.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
            } catch (_: Exception) {
                // Settings screen not available on this device/ROM.
            }
        }
    }

    fun installedVersionCode(): Long {
        return try {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            if (Build.VERSION.SDK_INT >= 28) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        } catch (_: Exception) {
            0L
        }
    }

    suspend fun install(metadata: UpdateMetadata, apkFile: File): InstallStartResult = withContext(ioDispatcher) {
        if (!apkFile.isFile || apkFile.length() <= 0L) {
            return@withContext InstallStartResult.Rejected("File APK tidak ditemukan. Silakan unduh ulang pembaruan.")
        }
        if (!canRequestPackageInstalls()) {
            return@withContext InstallStartResult.NeedsPermission
        }
        val inspection = inspector.inspectApk(apkFile)
            ?: return@withContext InstallStartResult.Rejected("APK rusak atau tidak dapat dibaca oleh sistem.")
        if (inspection.packageName != appContext.packageName || inspection.packageName != metadata.packageName) {
            return@withContext InstallStartResult.Rejected("Nama paket APK tidak cocok dengan aplikasi ini.")
        }
        val installedCode = installedVersionCode()
        if (inspection.versionCode <= installedCode) {
            return@withContext InstallStartResult.Rejected("APK bukan versi yang lebih baru dari aplikasi terpasang (perlindungan downgrade).")
        }
        if (inspection.versionCode.toInt() != metadata.versionCode) {
            return@withContext InstallStartResult.Rejected("Versi APK tidak cocok dengan metadata pembaruan.")
        }
        if (!inspector.isSameSigner(inspection.signerDigests)) {
            return@withContext InstallStartResult.Rejected("Tanda tangan APK tidak cocok dengan aplikasi terpasang.")
        }

        val installer = appContext.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setSize(apkFile.length())
        }
        val sessionId = try {
            installer.createSession(params)
        } catch (e: Exception) {
            return@withContext InstallStartResult.Rejected("Gagal membuat sesi pemasangan: ${e.message ?: "kesalahan tidak dikenal"}.")
        }
        try {
            val session = installer.openSession(sessionId)
            try {
                session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                    apkFile.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
                    session.fsync(output)
                }
                val callback = Intent(appContext, UpdateInstallReceiver::class.java)
                    .setAction(UpdateInstallReceiver.ACTION_INSTALL_STATUS)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pending = PendingIntent.getBroadcast(appContext, sessionId, callback, flags)
                session.commit(pending.intentSender)
            } finally {
                session.close()
            }
            InstallStartResult.Started
        } catch (e: Exception) {
            runCatching { installer.abandonSession(sessionId) }
            InstallStartResult.Rejected("Gagal memulai pemasangan: ${e.message ?: "kesalahan tidak dikenal"}.")
        }
    }
}
