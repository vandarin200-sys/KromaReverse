package com.example.update

/** Release type published in update metadata. */
enum class ReleaseType(val wireName: String) {
    STABLE("stable"),
    BETA("beta");

    companion object {
        fun fromWire(value: String?): ReleaseType? =
            entries.firstOrNull { it.wireName.equals(value?.trim(), ignoreCase = true) }
    }
}

/** Update channel selected by the user. Beta accepts both beta and stable releases. */
enum class UpdateChannel(val label: String) {
    STABLE("Stable"),
    BETA("Beta");

    fun accepts(type: ReleaseType): Boolean = this == BETA || type == ReleaseType.STABLE
}

data class UpdateMetadata(
    val version: String,
    val versionCode: Int,
    val releaseType: ReleaseType,
    val mandatory: Boolean,
    val packageName: String,
    val downloadUrl: String,
    val sha256: String,
    val apkSize: Long,
    val releaseNotes: String,
    val publishedAt: String,
    val signatureBase64: String,
)

data class UpdateConfig(
    val repoOwner: String,
    val repoName: String,
    val packageName: String,
    val currentVersionName: String,
    val currentVersionCode: Int,
) {
    /** Always resolves to the newest non-prerelease GitHub Release that has `update.json`. */
    val latestMetadataUrl: String
        get() = "https://github.com/$repoOwner/$repoName/releases/latest/download/update.json"

    val releasesApiUrl: String
        get() = "https://api.github.com/repos/$repoOwner/$repoName/releases?per_page=15"

    val userAgent: String
        get() = "KromaReverse-Updater/$currentVersionName"
}

data class UpdateDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val bytesPerSecond: Long,
) {
    val fraction: Float
        get() = if (totalBytes > 0) {
            (downloadedBytes.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0).toFloat()
        } else {
            0f
        }

    val percent: Int
        get() = (fraction * 100f).toInt().coerceIn(0, 100)
}

data class UpdateCompletedInfo(val versionName: String, val versionCode: Int)

sealed class UpdateUiState {
    data object Idle : UpdateUiState()

    data object Checking : UpdateUiState()

    data class Available(
        val metadata: UpdateMetadata,
        val currentVersionName: String,
        val currentVersionCode: Int,
    ) : UpdateUiState() {
        val isMandatory: Boolean get() = metadata.mandatory
    }

    data class Downloading(
        val metadata: UpdateMetadata,
        val progress: UpdateDownloadProgress,
    ) : UpdateUiState()

    data class Verifying(val metadata: UpdateMetadata) : UpdateUiState()

    data class ReadyToInstall(val metadata: UpdateMetadata, val apkPath: String) : UpdateUiState()

    data class NeedInstallPermission(val metadata: UpdateMetadata, val apkPath: String) : UpdateUiState()

    data class Installing(val metadata: UpdateMetadata) : UpdateUiState()

    data class Completed(val versionName: String) : UpdateUiState()

    data class UpToDate(val currentVersionName: String, val note: String? = null) : UpdateUiState()

    data class Error(
        val message: String,
        val retryable: Boolean,
        val metadata: UpdateMetadata? = null,
    ) : UpdateUiState()
}

sealed class DownloadResult {
    data class Success(val file: java.io.File, val sha256: String) : DownloadResult()

    data class Failed(
        val message: String,
        val retryable: Boolean,
        val checksumMismatch: Boolean = false,
    ) : DownloadResult()
}

sealed class UpdateCheckResult {
    data class Available(val metadata: UpdateMetadata) : UpdateCheckResult()

    data class UpToDate(val latest: UpdateMetadata? = null, val note: String? = null) : UpdateCheckResult()

    data class Failed(val message: String, val retryable: Boolean) : UpdateCheckResult()
}

sealed class MetadataParseResult {
    data class Valid(val metadata: UpdateMetadata) : MetadataParseResult()

    data class Invalid(val reason: String) : MetadataParseResult()
}
