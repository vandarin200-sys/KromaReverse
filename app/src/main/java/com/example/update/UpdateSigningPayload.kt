package com.example.update

/**
 * Canonical byte representation of the metadata fields covered by the digital signature.
 *
 * The format is shared with `scripts/generate-update-metadata.py`. Field order is fixed;
 * `releaseNotes` is placed last because it may contain newlines:
 *
 * ```
 * UPDATE_METADATA_V1
 * version=...
 * versionCode=...
 * releaseType=stable|beta
 * mandatory=true|false
 * packageName=...
 * downloadUrl=...
 * sha256=<lowercase hex>
 * apkSize=<bytes>
 * publishedAt=YYYY-MM-DD
 * releaseNotes:
 * <notes>
 * ```
 */
object UpdateSigningPayload {
    private const val HEADER = "UPDATE_METADATA_V1"

    fun build(metadata: UpdateMetadata): ByteArray {
        val text = buildString {
            append(HEADER).append('\n')
            append("version=").append(metadata.version).append('\n')
            append("versionCode=").append(metadata.versionCode).append('\n')
            append("releaseType=").append(metadata.releaseType.wireName).append('\n')
            append("mandatory=").append(if (metadata.mandatory) "true" else "false").append('\n')
            append("packageName=").append(metadata.packageName).append('\n')
            append("downloadUrl=").append(metadata.downloadUrl).append('\n')
            append("sha256=").append(metadata.sha256).append('\n')
            append("apkSize=").append(metadata.apkSize).append('\n')
            append("publishedAt=").append(metadata.publishedAt).append('\n')
            append("releaseNotes:\n")
            append(metadata.releaseNotes)
        }
        return text.toByteArray(Charsets.UTF_8)
    }
}
