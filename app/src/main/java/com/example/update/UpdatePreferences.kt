package com.example.update

import android.content.Context

/** Persistent update preferences and bookkeeping stored in app-private SharedPreferences. */
class UpdatePreferences(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var channel: UpdateChannel
        get() = try {
            UpdateChannel.valueOf(prefs.getString(KEY_CHANNEL, UpdateChannel.STABLE.name) ?: UpdateChannel.STABLE.name)
        } catch (_: Exception) {
            UpdateChannel.STABLE
        }
        set(value) {
            prefs.edit().putString(KEY_CHANNEL, value.name).apply()
        }

    /** Non-mandatory version the user chose "Later" for; auto-check stays quiet for it. */
    var skippedVersionCode: Int
        get() = prefs.getInt(KEY_SKIPPED_VERSION, 0)
        set(value) {
            prefs.edit().putInt(KEY_SKIPPED_VERSION, value).apply()
        }

    var lastNotifiedVersionCode: Int
        get() = prefs.getInt(KEY_LAST_NOTIFIED, 0)
        set(value) {
            prefs.edit().putInt(KEY_LAST_NOTIFIED, value).apply()
        }

    var lastCheckedAtMs: Long
        get() = prefs.getLong(KEY_LAST_CHECKED_AT, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECKED_AT, value).apply()
        }

    private var lastRunVersionCode: Int
        get() = prefs.getInt(KEY_LAST_RUN_VERSION, 0)
        set(value) {
            prefs.edit().putInt(KEY_LAST_RUN_VERSION, value).apply()
        }

    /**
     * Detects that the app was just updated (the previous run used an older versionCode than the
     * currently installed one). Returns one-shot info for the "Update Completed" status screen.
     */
    fun consumeCompletedUpdate(currentVersionCode: Int, currentVersionName: String): UpdateCompletedInfo? {
        val previous = lastRunVersionCode
        if (previous != currentVersionCode) {
            lastRunVersionCode = currentVersionCode
        }
        return if (previous > 0 && currentVersionCode > previous) {
            UpdateCompletedInfo(currentVersionName, currentVersionCode)
        } else {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "kroma_update_prefs"
        private const val KEY_CHANNEL = "channel"
        private const val KEY_SKIPPED_VERSION = "skipped_version_code"
        private const val KEY_LAST_NOTIFIED = "last_notified_version_code"
        private const val KEY_LAST_CHECKED_AT = "last_checked_at_ms"
        private const val KEY_LAST_RUN_VERSION = "last_run_version_code"
    }
}
