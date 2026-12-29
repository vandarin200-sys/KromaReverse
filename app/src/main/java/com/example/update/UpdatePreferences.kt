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

    /** True after the app asked for notification permission once (Android 13+). */
    var notificationPermissionAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATION_ASKED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_NOTIFICATION_ASKED, value).apply()
        }

    /** Metadata of the update whose APK was already downloaded and verified (survives process death). */
    var pendingMetadata: UpdateMetadata?
        get() {
            val raw = prefs.getString(KEY_PENDING_METADATA, null) ?: return null
            return (UpdateMetadataParser.parse(raw) as? MetadataParseResult.Valid)?.metadata
        }
        set(value) {
            if (value == null) {
                prefs.edit().remove(KEY_PENDING_METADATA).remove(KEY_PENDING_APK_PATH).apply()
                return
            }
            val json = org.json.JSONObject().apply {
                put("version", value.version)
                put("versionCode", value.versionCode)
                put("releaseType", value.releaseType.wireName)
                put("mandatory", value.mandatory)
                put("packageName", value.packageName)
                put("downloadUrl", value.downloadUrl)
                put("sha256", value.sha256)
                put("apkSize", value.apkSize)
                put("releaseNotes", value.releaseNotes)
                put("publishedAt", value.publishedAt)
                put("signature", value.signatureBase64)
            }
            prefs.edit().putString(KEY_PENDING_METADATA, json.toString()).apply()
        }

    /** Absolute path of the verified APK for [pendingMetadata], or null. */
    var pendingApkPath: String?
        get() = prefs.getString(KEY_PENDING_APK_PATH, null)
        set(value) {
            prefs.edit().putString(KEY_PENDING_APK_PATH, value).apply()
        }

    fun clearPendingUpdate() {
        prefs.edit().remove(KEY_PENDING_METADATA).remove(KEY_PENDING_APK_PATH).apply()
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
        private const val KEY_NOTIFICATION_ASKED = "notification_permission_asked"
        private const val KEY_PENDING_METADATA = "pending_update_metadata"
        private const val KEY_PENDING_APK_PATH = "pending_update_apk_path"
    }
}
