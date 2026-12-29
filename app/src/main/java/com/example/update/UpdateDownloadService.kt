package com.example.update

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Keeps the update download running in the background and shows its progress in the
 * notification shade. The download itself is owned by [UpdateManager]; this service keeps the
 * process alive and posts progress notifications until the APK is verified or fails.
 */
class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null
    private var checkPending = false
    private var lastPercent = -1
    private var lastNotifyMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        UpdateNotifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            UpdateManager.getInstance(this).cancelDownload()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val fromNotification = intent?.action == ACTION_DOWNLOAD_LATEST
        val manager = UpdateManager.getInstance(this)
        val metadata = (manager.state.value as? UpdateUiState.Available)?.metadata
            ?: (manager.state.value as? UpdateUiState.Downloading)?.metadata
        val version = metadata?.version ?: "terbaru"

        try {
            val notification = buildNotification(version, null, verifying = false)
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // If the system rejects the foreground notification, the download still runs in-process.
        }

        checkPending = fromNotification
        if (!fromNotification) {
            manager.startDownload()
        }
        observeJob?.cancel()
        observeJob = scope.launch {
            manager.state.collect { state ->
                when (state) {
                    is UpdateUiState.Downloading -> updateProgress(state)
                    is UpdateUiState.Verifying -> notifyProgress(
                        buildNotification(state.metadata.version, null, verifying = true)
                    )
                    is UpdateUiState.ReadyToInstall -> {
                        finishWithReadyNotification(state.metadata.version)
                    }
                    is UpdateUiState.Error -> {
                        checkPending = false
                        stopForegroundCompat()
                        stopSelf()
                    }
                    is UpdateUiState.Available, is UpdateUiState.Idle -> {
                        if (!checkPending) {
                            stopForegroundCompat()
                            stopSelf()
                        }
                    }
                    else -> {
                        checkPending = false
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
            }
        }

        if (fromNotification) {
            // Launched from the notification "Unduh" button: check the release, then download.
            scope.launch {
                val available = manager.checkAndStartDownloadFromNotification()
                checkPending = false
                if (available) {
                    manager.startDownload()
                } else {
                    val cur = manager.state.value
                    if (cur !is UpdateUiState.Downloading && cur !is UpdateUiState.Verifying) {
                        stopForegroundCompat()
                        stopSelf()
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun updateProgress(state: UpdateUiState.Downloading) {
        val progress = state.progress
        val now = System.currentTimeMillis()
        if (progress.percent == lastPercent && now - lastNotifyMs < 500L) return
        lastPercent = progress.percent
        lastNotifyMs = now
        notifyProgress(buildNotification(state.metadata.version, progress, verifying = false))
    }

    private fun notifyProgress(notification: android.app.Notification) {
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {
            // Notification updates are best-effort.
        }
    }

    private fun finishWithReadyNotification(version: String) {
        stopForegroundCompat()
        try {
            if (NotificationManagerCompat.from(this).areNotificationsEnabled()) {
                val notification = NotificationCompat.Builder(this, UpdateNotifier.DOWNLOAD_CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Pembaruan siap dipasang")
                    .setContentText("Versi $version sudah terunduh. Ketuk untuk memasang.")
                    .setAutoCancel(true)
                    .setContentIntent(openAppIntent(READY_NOTIFICATION_ID))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                NotificationManagerCompat.from(this).notify(READY_NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            // Best-effort.
        }
        stopSelf()
    }

    private fun buildNotification(
        version: String,
        progress: UpdateDownloadProgress?,
        verifying: Boolean,
    ): android.app.Notification {
        val builder = NotificationCompat.Builder(this, UpdateNotifier.DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Mengunduh pembaruan v$version")
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setContentIntent(openAppIntent(NOTIFICATION_ID))
            .setPriority(NotificationCompat.PRIORITY_LOW)
        if (verifying) {
            builder.setContentText("Memverifikasi APK…")
            builder.setProgress(0, 0, true)
        } else if (progress != null) {
            builder.setContentText(
                String.format(
                    Locale.US,
                    "%d%% · %s / %s",
                    progress.percent,
                    formatBytes(progress.downloadedBytes),
                    if (progress.totalBytes > 0) formatBytes(progress.totalBytes) else "?",
                )
            )
            builder.setProgress(100, progress.percent, progress.totalBytes <= 0)
        } else {
            builder.setContentText("Menyiapkan unduhan…")
            builder.setProgress(0, 0, true)
        }
        val cancelIntent = PendingIntent.getService(
            this,
            CANCEL_REQUEST_CODE,
            Intent(this, UpdateDownloadService::class.java).setAction(ACTION_CANCEL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        builder.addAction(0, "Batalkan", cancelIntent)
        return builder.build()
    }

    private fun openAppIntent(requestCode: Int): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= 24) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
            // Ignore.
        }
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB", mb)
    }

    companion object {
        const val ACTION_START = "com.example.update.DOWNLOAD_START"
        const val ACTION_DOWNLOAD_LATEST = "com.example.update.DOWNLOAD_LATEST"
        const val ACTION_CANCEL = "com.example.update.DOWNLOAD_CANCEL"
        private const val NOTIFICATION_ID = 2003
        private const val READY_NOTIFICATION_ID = 2004
        private const val CANCEL_REQUEST_CODE = 2005

        /** Starts (or re-attaches to) the foreground download service. */
        fun start(context: Context) {
            val appContext = context.applicationContext
            val intent = Intent(appContext, UpdateDownloadService::class.java).setAction(ACTION_START)
            try {
                ContextCompat.startForegroundService(appContext, intent)
            } catch (_: Exception) {
                // Fall back to an in-process download when the service cannot start.
                UpdateManager.getInstance(appContext).startDownload()
            }
        }
    }
}
