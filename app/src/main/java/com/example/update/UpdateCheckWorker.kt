package com.example.update

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import java.util.concurrent.TimeUnit

/** Periodic background update check via WorkManager (no APK download in the background). */
class UpdateCheckWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        return try {
            val ok = UpdateManager.getInstance(applicationContext).checkForBackgroundNotification()
            if (ok) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}

object UpdateWorkScheduler {
    private const val UNIQUE_WORK_NAME = "kroma_periodic_update_check"

    fun schedule(context: Context) {
        try {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(30, TimeUnit.MINUTES, 5, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        } catch (_: Exception) {
            // WorkManager is unavailable in some JVM test environments; checks still work in-app.
        }
    }
}

internal object UpdateNotifier {
    private const val CHANNEL_ID = "kroma_updates"
    const val DOWNLOAD_CHANNEL_ID = "kroma_update_download"
    private const val NOTIFICATION_ID = 2001

    /** Creates the update notification channels (safe to call many times). */
    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Pembaruan Aplikasi", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        if (manager.getNotificationChannel(DOWNLOAD_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(DOWNLOAD_CHANNEL_ID, "Unduhan Pembaruan", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    /** Shows the update notification. Returns true when the notification was actually posted. */
    @SuppressLint("MissingPermission")
    fun notifyUpdateAvailable(context: Context, version: String): Boolean {
        try {
            if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
            ensureChannels(context)
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val downloadIntent = Intent(context, UpdateDownloadService::class.java)
                .setAction(UpdateDownloadService.ACTION_DOWNLOAD_LATEST)
            val downloadPending = if (Build.VERSION.SDK_INT >= 26) {
                PendingIntent.getForegroundService(
                    context,
                    NOTIFICATION_ID + 1,
                    downloadIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    context,
                    NOTIFICATION_ID + 1,
                    downloadIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Pembaruan KromaReverse tersedia")
                .setContentText("Versi $version siap diunduh. Ketuk untuk membuka atau tekan Unduh.")
                .setAutoCancel(true)
                .setContentIntent(pending)
                .addAction(0, "Unduh", downloadPending)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            return true
        } catch (_: Exception) {
            // Notifications are best-effort; the in-app check still shows the update.
            return false
        }
    }
}
