package com.example.engine.retouch

import android.graphics.Bitmap

/**
 * Reconstruction strategy for Remove & Object Removal tools.
 * Maps 1:1 to Rust `RemoveMode` codes in `native/kroma_remove_rs/`.
 */
enum class RemoveAlgorithmMode(val code: Int, val label: String, val subtitle: String) {
    AUTO(0, "Otomatis", "Pakai LaMa bila model terpasang; tanpa model pilih mesin otomatis"),
    LAMA_ONNX(1, "LaMa AI", "Model ONNX lokal (512×512) untuk objek besar & latar kompleks"),
    HYBRID(2, "Hybrid AI", "LaMa / Neural prior dipadu penyempurnaan tekstur PatchMatch"),
    PATCH_MATCH(3, "PatchMatch", "Rekonstruksi tekstur, pola berulang & screentone"),
    MANGA_LINE(4, "Manga/Teks", "Pertahankan line art, balon dialog & tepi tajam"),
    SPOT_FAST(5, "Cepat", "Kilat untuk debu & noda kecil; area lebih besar otomatis menjaga tekstur")
}

/** Adaptive processing budget preset tuned for low-end vs flagship devices. */
enum class RetouchQualityPreset(val code: Int, val label: String, val maxContextDim: Int, val pmPasses: Int) {
    PREVIEW(0, "Cepat", 640, 2),
    BALANCED(1, "Seimbang", 1024, 4),
    MAX(2, "Maksimal", 1600, 6)
}

enum class LocalAiModelKind(val label: String) {
    LAMA_ONNX("LaMa ONNX"),
    KRM_NEURAL("KRM Neural (Rust)"),
    BUILTIN_RUST_HYBRID("Hybrid AI Lokal")
}

data class LocalAiModelInfo(
    val id: String,
    val name: String,
    val kind: LocalAiModelKind,
    val filePath: String? = null,
    val sizeBytes: Long = 0L,
    val available: Boolean = false,
    val description: String = ""
)

/** Live UI progress emitted while Remove / Inpainting executes off the main thread. */
data class RemoveProcessingState(
    val active: Boolean = false,
    val stageLabel: String = "",
    val progress: Float = 0f,
    val engineBadge: String = "",
    val canCancel: Boolean = true,
    val indeterminate: Boolean = false
)

/** Heuristic scene classification driving automatic hybrid engine routing. */
data class RegionMetrics(
    val holePixels: Int,
    val holeFraction: Float,
    val edgeDensity: Float,
    val lowChromaRatio: Float,
    val isMangaLike: Boolean,
    val isHalftoneLike: Boolean,
    val isSmallSpot: Boolean,
    val isGradientOrFlat: Boolean,
    val recommendedMode: RemoveAlgorithmMode
)

/** Non-destructive pending preview so users can inspect Before/After or re-run before saving. */
data class RemovePreviewState(
    val layerId: String,
    val layerName: String,
    val originalBitmap: Bitmap,
    val resultBitmap: Bitmap,
    val engineUsed: String,
    val elapsedMs: Long,
    val metrics: RegionMetrics,
    val showBefore: Boolean = false
)

/** Controls non-destructive Remove mask & tool behavior. */
data class RemoveToolSettings(
    val algorithmMode: RemoveAlgorithmMode = RemoveAlgorithmMode.AUTO,
    val qualityPreset: RetouchQualityPreset = RetouchQualityPreset.BALANCED,
    val featherPx: Int = 4,
    val expandPx: Int = 0, // positive = expand, negative = shrink
    val eraseMaskMode: Boolean = false,
    val useNnapi: Boolean = false,
    val sampleAllLayers: Boolean = true,
    val cloneFlow: Float = 1.0f,
    val cloneAligned: Boolean = true,
    val autoPreviewBeforeCommit: Boolean = false
)

/** Verified, directly downloadable offline neural inpainting model compatible with [OnnxLamaEngine]. */
data class DownloadableAiModel(
    val id: String,
    val fileName: String,
    val displayName: String,
    val kind: LocalAiModelKind,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val description: String,
    /** Expected SHA-256 of the file; the download is rejected when it differs. */
    val sha256: String? = null
)

/** Live progress state emitted while downloading a local AI model file over HTTPS. */
data class ModelDownloadState(
    val active: Boolean = false,
    val modelId: String? = null,
    val fileName: String = "",
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val statusText: String = "",
    val errorMessage: String? = null
)

/** Curated catalog of verified open-weight models matching OnnxLamaEngine's 512x512 float32 contract. */
object LocalAiModelCatalog {
    val ANIME_MANGA_LAMA = DownloadableAiModel(
        id = "catalog:anime_manga_lama_fp32",
        fileName = "anime_manga_lama_fp32.onnx",
        displayName = "AnimeMangaInpainting (512×512)",
        kind = LocalAiModelKind.LAMA_ONNX,
        downloadUrl = "https://pub-bd2b219973a54863906cd992614406ee.r2.dev/anime_manga_lama_fp32.onnx",
        approxSizeMb = 196,
        description = "LaMa khusus anime & manga (dreMaz, lisensi MIT) · hapus teks & objek secara offline",
        sha256 = "fc7dd2fedd1c0279bf390c596ec3708673e348a78b3515da925061a3c5b00208"
    )

    val entries: List<DownloadableAiModel> = listOf(ANIME_MANGA_LAMA)
}
