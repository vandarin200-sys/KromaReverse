package com.example.update

import org.json.JSONException
import org.json.JSONObject
import java.net.URI

/**
 * Strict parser/validator for `update.json`. Rejects malformed or unsafe metadata before it
 * can influence a download or install (bad version, non-HTTPS or foreign download host,
 * wrong package name, malformed SHA-256, missing signature, oversized notes).
 */
object UpdateMetadataParser {
    const val MAX_METADATA_BYTES = 256 * 1024
    const val MAX_RELEASE_NOTES_LENGTH = 20_000
    const val MAX_APK_BYTES = 512L * 1024 * 1024

    private val VERSION_REGEX = Regex("^\\d+\\.\\d+(\\.\\d+)?([-.][0-9A-Za-z]+([.-][0-9A-Za-z]+)*)?$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private val DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private val ALLOWED_DOWNLOAD_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
    )

    fun parse(raw: String, expectedPackageName: String? = null): MetadataParseResult {
        if (raw.length > MAX_METADATA_BYTES) return MetadataParseResult.Invalid("ukuran metadata terlalu besar")
        val obj = try {
            JSONObject(raw)
        } catch (_: JSONException) {
            return MetadataParseResult.Invalid("format JSON tidak valid")
        }

        val version = stringField(obj, "version")?.trim() ?: return invalid("field version tidak ada")
        if (version.isEmpty() || version.length > 40 || !VERSION_REGEX.matches(version)) {
            return invalid("format version tidak valid")
        }

        val versionCodeNumber = obj.opt("versionCode") as? Number ?: return invalid("field versionCode tidak ada")
        val versionCodeLong = versionCodeNumber.toLong()
        if (versionCodeNumber.toDouble() != versionCodeLong.toDouble() || versionCodeLong <= 0 || versionCodeLong > Int.MAX_VALUE) {
            return invalid("versionCode tidak valid")
        }

        val releaseType = ReleaseType.fromWire(stringField(obj, "releaseType"))
            ?: return invalid("releaseType harus stable atau beta")

        val mandatory = obj.opt("mandatory") as? Boolean ?: return invalid("field mandatory tidak ada")

        val packageName = stringField(obj, "packageName")?.trim() ?: return invalid("field packageName tidak ada")
        if (packageName.isEmpty() || packageName.length > 200) return invalid("packageName tidak valid")
        if (expectedPackageName != null && packageName != expectedPackageName) {
            return invalid("nama paket metadata tidak cocok dengan aplikasi")
        }

        val downloadUrl = stringField(obj, "downloadUrl")?.trim() ?: return invalid("field downloadUrl tidak ada")
        if (downloadUrl.length > 500 || !isAllowedDownloadUrl(downloadUrl)) {
            return invalid("downloadUrl harus HTTPS dari GitHub Releases")
        }

        val sha256 = stringField(obj, "sha256")?.trim()?.lowercase() ?: return invalid("field sha256 tidak ada")
        if (!SHA256_REGEX.matches(sha256)) return invalid("format sha256 tidak valid")

        val apkSize = when (val rawSize = obj.opt("apkSize")) {
            null -> 0L
            is Number -> rawSize.toLong()
            else -> return invalid("apkSize tidak valid")
        }
        if (apkSize < 0 || apkSize > MAX_APK_BYTES) return invalid("apkSize di luar batas aman")

        val releaseNotes = stringField(obj, "releaseNotes") ?: ""
        if (releaseNotes.length > MAX_RELEASE_NOTES_LENGTH) return invalid("catatan rilis terlalu panjang")

        val publishedAt = stringField(obj, "publishedAt")?.trim() ?: return invalid("field publishedAt tidak ada")
        if (!DATE_REGEX.matches(publishedAt)) return invalid("format publishedAt harus YYYY-MM-DD")

        val signature = stringField(obj, "signature")?.trim() ?: return invalid("tanda tangan metadata tidak ada")
        if (signature.isEmpty() || signature.length > 4096) return invalid("tanda tangan metadata tidak valid")

        return MetadataParseResult.Valid(
            UpdateMetadata(
                version = version,
                versionCode = versionCodeLong.toInt(),
                releaseType = releaseType,
                mandatory = mandatory,
                packageName = packageName,
                downloadUrl = downloadUrl,
                sha256 = sha256,
                apkSize = apkSize,
                releaseNotes = releaseNotes,
                publishedAt = publishedAt,
                signatureBase64 = signature,
            )
        )
    }

    fun isAllowedDownloadUrl(url: String): Boolean {
        return try {
            val uri = URI(url)
            if (!"https".equals(uri.scheme, ignoreCase = true)) return false
            if (uri.userInfo != null) return false
            val host = uri.host?.lowercase() ?: return false
            host in ALLOWED_DOWNLOAD_HOSTS
        } catch (_: Exception) {
            false
        }
    }

    private fun stringField(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) return null
        return obj.opt(key) as? String
    }

    private fun invalid(reason: String): MetadataParseResult.Invalid = MetadataParseResult.Invalid(reason)
}
