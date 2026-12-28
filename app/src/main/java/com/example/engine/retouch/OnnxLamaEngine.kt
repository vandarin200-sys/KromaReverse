package com.example.engine.retouch

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Offline On-Device LaMa / Neural Inpainting engine powered by ONNX Runtime (`com.microsoft.onnxruntime`).
 *
 * Fully compatible with standard `Carve/LaMa-ONNX` (`lama_fp32.onnx`, `lama_fp16.onnx`, `lama_int8.onnx`):
 * - `image`: `[1, 3, 512, 512]` float32 normalized `[0.0, 1.0]` (CHW)
 * - `mask`:  `[1, 1, 512, 512]` float32 binary `{0.0, 1.0}` (1.0 = hole to fill)
 * - `output`: `[1, 3, 512, 512]` float32 in `[0.0, 255.0]` (or `[0.0, 1.0]`, auto-detected)
 *
 * Zero cloud calls, zero storage permissions: models live in app-private `filesDir/ai_models/`
 * or optional bundled `assets/models/`. Uses reusable direct FloatBuffers and supports clean
 * cancellation, NNAPI fallback to XNNPACK/CPU, and memory-pressure session eviction.
 */
object OnnxLamaEngine {
    const val MODEL_INPUT_SIZE = 512
    private const val MODELS_DIR = "ai_models"
    private const val ASSETS_MODELS_DIR = "models"
    private const val MAX_MODEL_BYTES = 450L * 1024L * 1024L // 450 MB safety cap

    private val lock = Any()
    private var ortEnv: OrtEnvironment? = null
    private var activeSession: OrtSession? = null
    private var activeModelPath: String? = null
    private var activeUseNnapi: Boolean = false
    private var activeRequestedNnapi: Boolean = false
    private var activeInputImageName: String = "image"
    private var activeInputMaskName: String = "mask"
    private var activeOutputName: String = "output"
    private var activeModelSize: Int = MODEL_INPUT_SIZE

    // Reusable direct buffers to minimize GC churn during repeated Remove strokes
    private var reusableImageBuf: FloatBuffer? = null
    private var reusableMaskBuf: FloatBuffer? = null

    fun modelsDir(context: Context): File =
        File(context.filesDir, MODELS_DIR).apply { if (!exists()) mkdirs() }

    /** Discovers all usable offline models (imported `.onnx`, `.krm`, optional bundled assets, plus built-in hybrid). */
    fun listAvailableModels(context: Context): List<LocalAiModelInfo> {
        val list = mutableListOf<LocalAiModelInfo>()

        // 1. User-imported models in app-private storage
        val dir = modelsDir(context)
        dir.listFiles()?.sortedBy { it.name.lowercase() }?.forEach { file ->
            if (!file.isFile || file.length() <= 16L) return@forEach
            val lower = file.name.lowercase()
            when {
                lower.endsWith(".onnx") -> list += LocalAiModelInfo(
                    id = "file:${file.name}",
                    name = file.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                    kind = LocalAiModelKind.LAMA_ONNX,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    available = true,
                    description = "Model LaMa / Inpainting ONNX lokal offline"
                )
                lower.endsWith(".krm") -> list += LocalAiModelInfo(
                    id = "file:${file.name}",
                    name = file.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                    kind = LocalAiModelKind.KRM_NEURAL,
                    filePath = file.absolutePath,
                    sizeBytes = file.length(),
                    available = true,
                    description = "Model bobot ringan KRM1 untuk inti Rust"
                )
            }
        }

        // 2. Optional bundled asset models in assets/models/
        runCatching {
            val assets = context.assets.list(ASSETS_MODELS_DIR).orEmpty()
            assets.sorted().forEach { assetName ->
                val lower = assetName.lowercase()
                if (lower.endsWith(".onnx") || lower.endsWith(".krm")) {
                    val target = File(dir, assetName)
                    if (!target.exists()) {
                        context.assets.open("$ASSETS_MODELS_DIR/$assetName").use { input ->
                            FileOutputStream(target).use { out -> input.copyTo(out) }
                        }
                    }
                    if (target.exists() && list.none { it.filePath == target.absolutePath }) {
                        val kind = if (lower.endsWith(".onnx")) LocalAiModelKind.LAMA_ONNX else LocalAiModelKind.KRM_NEURAL
                        list += LocalAiModelInfo(
                            id = "asset:$assetName",
                            name = target.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                            kind = kind,
                            filePath = target.absolutePath,
                            sizeBytes = target.length(),
                            available = true,
                            description = "Model bawaan aplikasi (offline)"
                        )
                    }
                }
            }
        }

        // 3. Always-available built-in offline engine
        list += LocalAiModelInfo(
            id = "builtin:hybrid",
            name = if (NativeRustRemoveEngine.isLoaded) "AI Rust · Neural+PatchMatch" else "Hybrid Offline (Kontur+PatchMatch)",
            kind = LocalAiModelKind.BUILTIN_RUST_HYBRID,
            filePath = null,
            sizeBytes = 0L,
            available = true,
            description = "Selalu siap offline · cepat & hemat RAM untuk manga, teks & foto"
        )
        return list
    }

    /** Safely copies a user-selected `.onnx` or `.krm` file via SAF Uri into app-private storage. */
    fun importModelFromUri(
        context: Context,
        uri: Uri,
        displayName: String?
    ): Result<LocalAiModelInfo> = runCatching {
        val rawName = (displayName ?: "model.onnx").trim()
        val safeBase = rawName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val finalName = when {
            safeBase.lowercase().endsWith(".onnx") -> safeBase
            safeBase.lowercase().endsWith(".krm") -> safeBase
            else -> "$safeBase.onnx"
        }
        val dir = modelsDir(context)
        val tempFile = File(dir, ".import_${System.currentTimeMillis()}.tmp")
        val destFile = File(dir, finalName)
        var total = 0L
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Tidak dapat membuka file model.")
            stream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_MODEL_BYTES) {
                            error("Ukuran model melebihi batas aman 450 MB.")
                        }
                        output.write(buf, 0, read)
                    }
                }
            }
            if (total < 64L) error("File model terlalu kecil atau rusak.")
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
            // Validate KRM immediately via Rust core when applicable
            val isKrm = finalName.lowercase().endsWith(".krm")
            if (isKrm && NativeRustRemoveEngine.isLoaded) {
                if (!NativeRustRemoveEngine.loadModelPack(destFile.absolutePath)) {
                    destFile.delete()
                    error("Format bobot KRM1 tidak valid.")
                }
            }
            LocalAiModelInfo(
                id = "file:${destFile.name}",
                name = destFile.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                kind = if (isKrm) LocalAiModelKind.KRM_NEURAL else LocalAiModelKind.LAMA_ONNX,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                available = true,
                description = if (isKrm) "Model bobot ringan KRM1" else "Model LaMa / Inpainting ONNX lokal"
            )
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }
    }

    fun deleteModel(info: LocalAiModelInfo): Boolean {
        val path = info.filePath ?: return false
        synchronized(lock) {
            if (activeModelPath == path) releaseLocked()
        }
        val f = File(path)
        return f.exists() && f.delete()
    }

    /**
     * Streams a verified HTTPS `.onnx` model directly into app-private `filesDir/ai_models/`
     * using a fixed 64 KB buffer (zero large heap allocation), enforces HTTPS across redirects,
     * validates non-HTML content and minimum payload size, and swaps atomically on completion.
     */
    fun downloadModel(
        context: Context,
        spec: DownloadableAiModel,
        cancelled: AtomicBoolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, statusText: String) -> Unit
    ): Result<LocalAiModelInfo> = runCatching {
        val safeName = spec.fileName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
        if (!safeName.lowercase().endsWith(".onnx")) {
            error("Hanya format model .onnx yang didukung untuk unduhan langsung.")
        }
        if (!spec.downloadUrl.startsWith("https://", ignoreCase = true)) {
            error("URL unduhan harus menggunakan HTTPS.")
        }

        val dir = modelsDir(context)
        val destFile = File(dir, safeName)
        val tempFile = File(dir, ".dl_${System.currentTimeMillis()}_$safeName.tmp")
        var conn: java.net.HttpURLConnection? = null
        try {
            onProgress(0L, spec.approxSizeMb.toLong() * 1024L * 1024L, "Menghubungkan ke server model…")

            // Manually follow up to 5 HTTPS redirects so cross-host CDN links (e.g. Hugging Face) work reliably
            var currentUrl = spec.downloadUrl
            var redirectCount = 0
            while (true) {
                if (cancelled.get()) error("Unduhan dibatalkan.")
                val url = java.net.URL(currentUrl)
                if (!url.protocol.equals("https", ignoreCase = true)) {
                    error("Redirect non-HTTPS ditolak demi keamanan.")
                }
                val c = (url.openConnection() as java.net.HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "KromaReverse-Android/1.0")
                }
                conn = c
                val code = c.responseCode
                if (code in 301..308 && code != 304) {
                    val loc = c.getHeaderField("Location")
                        ?: error("Server mengirim redirect tanpa alamat tujuan (HTTP $code).")
                    c.disconnect()
                    conn = null
                    redirectCount++
                    if (redirectCount > 5) error("Terlalu banyak pengalihan URL.")
                    currentUrl = java.net.URL(url, loc).toString()
                    continue
                }
                if (code != java.net.HttpURLConnection.HTTP_OK) {
                    error("Gagal mengunduh model (HTTP $code).")
                }
                break
            }

            val activeConn = conn ?: error("Koneksi tidak tersedia.")
            val contentType = activeConn.contentType.orEmpty().lowercase()
            if (contentType.contains("text/html")) {
                error("Tautan mengembalikan halaman web, bukan file model .onnx.")
            }

            val reportedTotal = activeConn.contentLengthLong.takeIf { it > 0L }
                ?: (spec.approxSizeMb.toLong() * 1024L * 1024L)
            if (reportedTotal > MAX_MODEL_BYTES) {
                error("Ukuran model melebihi batas aman 450 MB.")
            }

            var downloaded = 0L
            var lastEmitNs = 0L
            val buf = ByteArray(64 * 1024)
            activeConn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        if (cancelled.get()) error("Unduhan dibatalkan.")
                        val read = input.read(buf)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > MAX_MODEL_BYTES) {
                            error("Ukuran unduhan melebihi batas aman 450 MB.")
                        }
                        output.write(buf, 0, read)
                        val now = System.nanoTime()
                        if (now - lastEmitNs >= 120_000_000L) {
                            lastEmitNs = now
                            onProgress(downloaded, max(reportedTotal, downloaded), "Mengunduh ${spec.displayName}…")
                        }
                    }
                    output.flush()
                }
            }

            if (cancelled.get()) error("Unduhan dibatalkan.")
            val minExpectedBytes = 1024L * 1024L // Reject tiny truncated/error payloads (<1 MB)
            if (downloaded < minExpectedBytes) {
                error("File unduhan terlalu kecil atau terpotong (${downloaded / 1024L} KB).")
            }

            onProgress(downloaded, downloaded, "Menyimpan model ke perangkat…")
            if (destFile.exists()) destFile.delete()
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }

            LocalAiModelInfo(
                id = "file:${destFile.name}",
                name = destFile.nameWithoutExtension.replace('_', ' ').replace('-', ' '),
                kind = spec.kind,
                filePath = destFile.absolutePath,
                sizeBytes = destFile.length(),
                available = true,
                description = spec.description
            )
        } finally {
            runCatching { conn?.disconnect() }
            if (tempFile.exists()) tempFile.delete()
        }
    }

    fun isUsingNnapi(): Boolean = synchronized(lock) { activeSession != null && activeUseNnapi }

    fun hasActiveOnnxModelLoaded(): Boolean = synchronized(lock) {
        activeSession != null && activeModelPath != null
    }

    fun activeOnnxFileName(): String? = synchronized(lock) {
        activeModelPath?.let { File(it).nameWithoutExtension }
    }

    /** Ensures the ONNX Runtime session is loaded for [modelPath]. Thread-safe & lazy. */
    fun ensureSessionLoaded(modelPath: String, useNnapi: Boolean): Boolean = synchronized(lock) {
        val file = File(modelPath)
        if (!file.isFile || file.length() < 64L) return false
        if (activeSession != null && activeModelPath == modelPath && activeRequestedNnapi == useNnapi) {
            return true
        }
        releaseLocked()
        val env = ortEnv ?: try {
            OrtEnvironment.getEnvironment().also { ortEnv = it }
        } catch (_: Throwable) {
            return false
        }

        fun tryOpen(withNnapi: Boolean): Pair<OrtSession, Boolean>? {
            val opts = OrtSession.SessionOptions()
            var nnapiEnabled = false
            return try {
                opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                // A small intra-op pool avoids oversubscribing mobile CPUs and limits heat/RAM.
                val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 3)
                opts.setIntraOpNumThreads(cores)
                opts.setInterOpNumThreads(1)
                opts.setMemoryPatternOptimization(true)
                if (withNnapi && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    try { opts.addNnapi(); nnapiEnabled = true } catch (_: Throwable) { nnapiEnabled = false }
                }
                env.createSession(modelPath, opts)?.let { it to nnapiEnabled }
            } catch (_: Throwable) { null } finally { runCatching { opts.close() } }
        }

        // Prefer NNAPI when available; safely fall back to CPU otherwise.
        val opened = if (useNnapi) tryOpen(true) ?: tryOpen(false) else tryOpen(false)
        val sessionInfo = opened ?: return false
        val session = sessionInfo.first
        val sessionUsesNnapi = sessionInfo.second

        // Introspect tensor names (handles Carve/LaMa-ONNX, MI-GAN, MAT/ZITS exports cleanly)
        val inputNames = session.inputNames.toList()
        if (inputNames.size < 2) {
            runCatching { session.close() }
            return false
        }
        activeInputMaskName = inputNames.firstOrNull { it.contains("mask", ignoreCase = true) } ?: inputNames[1]
        activeInputImageName = inputNames.firstOrNull { it != activeInputMaskName } ?: inputNames[0]
        activeOutputName = session.outputNames.firstOrNull() ?: "output"
        activeModelSize = MODEL_INPUT_SIZE
        activeSession = session
        activeModelPath = modelPath
        activeUseNnapi = sessionUsesNnapi
        activeRequestedNnapi = useNnapi
        return true
    }

    /** Releases native ONNX session & reusable buffers immediately on memory pressure / teardown. */
    fun release() = synchronized(lock) {
        releaseLocked()
    }

    private fun releaseLocked() {
        runCatching { activeSession?.close() }
        activeSession = null
        activeModelPath = null
        reusableImageBuf = null
        reusableMaskBuf = null
    }

    /**
     * Runs optimized local LaMa ONNX inference strictly inside the cropped ROI (`rw x rh`).
     * Automatically pads/crops a square context window, dilates the mask slightly to remove halo
     * artifacts, executes 512×512 inference, harmonizes boundary luminance/color shift, and writes
     * ONLY masked pixels back into [colR]/[colG]/[colB]/[colA].
     */
    fun inpaintRoi(
        rw: Int,
        rh: Int,
        holeMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        featherPx: Int = 4,
        cancelled: AtomicBoolean? = null,
        excludedContext: BooleanArray? = null,
        onProgress: ((Float, String) -> Unit)? = null
    ): Boolean {
        val roiPixels = rw.toLong() * rh.toLong()
        if (rw <= 0 || rh <= 0 || roiPixels <= 0L || roiPixels > 2_359_296L) return false
        val n = roiPixels.toInt()
        if (holeMask.size < n || colR.size < n || colG.size < n || colB.size < n || colA.size < n) return false
        // Avoid quadratic temporary bitmap allocation for very long, thin selections.
        if (max(rw, rh) > 1536) return false
        if (cancelled?.get() == true) return false

        val session: OrtSession
        val env: OrtEnvironment
        val imgName: String
        val maskName: String
        val outName: String
        val netSize: Int
        synchronized(lock) {
            session = activeSession ?: return false
            env = ortEnv ?: return false
            imgName = activeInputImageName
            maskName = activeInputMaskName
            outName = activeOutputName
            netSize = activeModelSize
        }

        onProgress?.invoke(0.22f, "Menyiapkan input LaMa ${netSize}×${netSize}…")

        // Estimate a clean fill colour from unmasked context.
        var sumR = 0L; var sumG = 0L; var sumB = 0L; var cnt = 0
        for (i in 0 until n) {
            if (!holeMask[i] && excludedContext?.get(i) != true && colA[i] > 16) {
                sumR += colR[i]; sumG += colG[i]; sumB += colB[i]; cnt++
            }
        }
        val fillR = if (cnt > 0) (sumR / cnt).toInt() else 128
        val fillG = if (cnt > 0) (sumG / cnt).toInt() else 128
        val fillB = if (cnt > 0) (sumB / cnt).toInt() else 128

        // Keep geometry undistorted. Build the 512px tensor directly: no temporary ARGB
        // bitmaps, scaled bitmaps, or full-size pixel/mask arrays.
        val cropSide = max(rw, rh)
        val padX = (cropSide - rw) / 2
        val padY = (cropSide - rh) / 2
        val planeSize = netSize * netSize
        val imgBuf = ensureBuffer(reusableImageBuf, 3 * planeSize).also { reusableImageBuf = it }
        val maskBuf = ensureBuffer(reusableMaskBuf, planeSize).also { reusableMaskBuf = it }
        imgBuf.clear()
        maskBuf.clear()

        // One compact source plane is cheaper than several Bitmap/scale/getPixels copies,
        // and lets the resampler use direct array reads in its hot loop.
        val srcPixels = IntArray(cropSide * cropSide)
        for (sy in 0 until cropSide) {
            val ry = (sy - padY).coerceIn(0, rh - 1)
            val srcRow = ry * rw
            val dstRow = sy * cropSide
            for (sx in 0 until cropSide) {
                val rx = (sx - padX).coerceIn(0, rw - 1)
                val ri = srcRow + rx
                srcPixels[dstRow + sx] = if (holeMask[ri] || excludedContext?.get(ri) == true) {
                    Color.rgb(fillR, fillG, fillB)
                } else {
                    Color.rgb(
                        colR[ri].coerceIn(0, 255),
                        colG[ri].coerceIn(0, 255),
                        colB[ri].coerceIn(0, 255)
                    )
                }
            }
        }

        val inv255 = 1f / 255f
        for (y in 0 until netSize) {
            val sy = ((y + 0.5f) * cropSide / netSize - 0.5f).coerceIn(0f, (cropSide - 1).toFloat())
            val sy0 = sy.toInt()
            val sy1 = min(cropSide - 1, sy0 + 1)
            val fy = sy - sy0
            val insideY = sy >= padY && sy < padY + rh
            for (x in 0 until netSize) {
                val sx = ((x + 0.5f) * cropSide / netSize - 0.5f).coerceIn(0f, (cropSide - 1).toFloat())
                val sx0 = sx.toInt()
                val sx1 = min(cropSide - 1, sx0 + 1)
                val fx = sx - sx0
                val c00 = srcPixels[sy0 * cropSide + sx0]
                val c10 = srcPixels[sy0 * cropSide + sx1]
                val c01 = srcPixels[sy1 * cropSide + sx0]
                val c11 = srcPixels[sy1 * cropSide + sx1]
                val p = y * netSize + x
                val sxNearest = (sx + 0.5f).toInt()
                val syNearest = (sy + 0.5f).toInt()
                val rx = (sxNearest - padX).coerceIn(0, rw - 1)
                val ry = (syNearest - padY).coerceIn(0, rh - 1)
                val ri = ry * rw + rx
                val insideX = sxNearest >= padX && sxNearest < padX + rw
                val insideYNearest = syNearest >= padY && syNearest < padY + rh
                val masked = (insideX && insideYNearest && holeMask[ri]) || excludedContext?.get(ri) == true

                val invFx = 1f - fx
                val invFy = 1f - fy
                val r0 = ((c00 ushr 16) and 255) * invFx + ((c10 ushr 16) and 255) * fx
                val r1 = ((c01 ushr 16) and 255) * invFx + ((c11 ushr 16) and 255) * fx
                val g0 = ((c00 ushr 8) and 255) * invFx + ((c10 ushr 8) and 255) * fx
                val g1 = ((c01 ushr 8) and 255) * invFx + ((c11 ushr 8) and 255) * fx
                val b0 = (c00 and 255) * invFx + (c10 and 255) * fx
                val b1 = (c01 and 255) * invFx + (c11 and 255) * fx
                imgBuf.put(p, if (masked) 0f else (r0 * invFy + r1 * fy) * inv255)
                imgBuf.put(planeSize + p, if (masked) 0f else (g0 * invFy + g1 * fy) * inv255)
                imgBuf.put(planeSize * 2 + p, if (masked) 0f else (b0 * invFy + b1 * fy) * inv255)
                maskBuf.put(p, if (masked) 1f else 0f)
            }
        }
        imgBuf.rewind()
        maskBuf.rewind()

        if (cancelled?.get() == true) return false
        onProgress?.invoke(0.45f, if (isUsingNnapi()) "AI sedang merekonstruksi dengan akselerasi perangkat…" else "AI sedang merekonstruksi di CPU…")

        var imgTensor: OnnxTensor? = null
        var maskTensor: OnnxTensor? = null
        var results: OrtSession.Result? = null
        val outNetPixels = IntArray(planeSize)
        val ok = try {
            val imgShape = longArrayOf(1L, 3L, netSize.toLong(), netSize.toLong())
            val maskShape = longArrayOf(1L, 1L, netSize.toLong(), netSize.toLong())
            imgTensor = OnnxTensor.createTensor(env, imgBuf, imgShape)
            maskTensor = OnnxTensor.createTensor(env, maskBuf, maskShape)
            val inputs = mapOf(imgName to imgTensor, maskName to maskTensor)
            results = session.run(inputs)
            if (cancelled?.get() == true) return false

            val rawOpt = results.get(outName)
            val tensor = (if (rawOpt.isPresent) rawOpt.get() else results.get(0)) as? OnnxTensor
                ?: return false
            val outBuf = tensor.floatBuffer ?: return false
            outBuf.rewind()
            val totalFloats = outBuf.remaining()
            if (totalFloats < 3 * planeSize) return false

            // Auto-detect [0..255] (Carve/LaMa-ONNX) vs [0..1] normalized output range
            var maxSample = 0f
            val step = max(1, planeSize / 1024)
            var idx = 0
            while (idx < planeSize) {
                val v = outBuf.get(idx)
                if (v > maxSample) maxSample = v
                idx += step
            }
            val scaleOut = if (maxSample <= 1.5f) 255f else 1f

            for (p in 0 until planeSize) {
                val r = (outBuf.get(p) * scaleOut).roundToInt().coerceIn(0, 255)
                val g = (outBuf.get(planeSize + p) * scaleOut).roundToInt().coerceIn(0, 255)
                val b = (outBuf.get(planeSize * 2 + p) * scaleOut).roundToInt().coerceIn(0, 255)
                outNetPixels[p] = Color.rgb(r, g, b)
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { results?.close() }
            runCatching { imgTensor?.close() }
            runCatching { maskTensor?.close() }
        }

        if (!ok || cancelled?.get() == true) {
            if (cancelled?.get() != true) {
                synchronized(lock) {
                    if (activeSession === session) releaseLocked()
                }
            }
            return false
        }
        onProgress?.invoke(0.82f, "Menyatukan tekstur, warna, dan tepi hasil rekonstruksi…")

        // Bilinear sample the network output directly back into the ROI. This mirrors
        // Bitmap's filtered resize while avoiding two more temporary native bitmaps.
        val outRoiPx = IntArray(n)
        val netScale = netSize.toFloat() / cropSide.toFloat()
        for (y in 0 until rh) {
            val ny = ((padY + y + 0.5f) * netScale - 0.5f).coerceIn(0f, (netSize - 1).toFloat())
            val y0 = ny.toInt()
            val y1 = min(netSize - 1, y0 + 1)
            val fy = ny - y0
            for (x in 0 until rw) {
                val nx = ((padX + x + 0.5f) * netScale - 0.5f).coerceIn(0f, (netSize - 1).toFloat())
                val x0 = nx.toInt()
                val x1 = min(netSize - 1, x0 + 1)
                val fx = nx - x0
                val c00 = outNetPixels[y0 * netSize + x0]
                val c10 = outNetPixels[y0 * netSize + x1]
                val c01 = outNetPixels[y1 * netSize + x0]
                val c11 = outNetPixels[y1 * netSize + x1]
                val invFx = 1f - fx
                val invFy = 1f - fy
                val r0 = ((c00 ushr 16) and 255) * invFx + ((c10 ushr 16) and 255) * fx
                val r1 = ((c01 ushr 16) and 255) * invFx + ((c11 ushr 16) and 255) * fx
                val g0 = ((c00 ushr 8) and 255) * invFx + ((c10 ushr 8) and 255) * fx
                val g1 = ((c01 ushr 8) and 255) * invFx + ((c11 ushr 8) and 255) * fx
                val b0 = (c00 and 255) * invFx + (c10 and 255) * fx
                val b1 = (c01 and 255) * invFx + (c11 and 255) * fx
                val r = (r0 * invFy + r1 * fy).roundToInt().coerceIn(0, 255)
                val g = (g0 * invFy + g1 * fy).roundToInt().coerceIn(0, 255)
                val b = (b0 * invFy + b1 * fy).roundToInt().coerceIn(0, 255)
                outRoiPx[y * rw + x] = Color.rgb(r, g, b)
            }
        }

        // Gentle boundary collar color harmonization so resized output matches exact original exposure
        var drSum = 0.0; var dgSum = 0.0; var dbSum = 0.0; var collarCnt = 0
        for (y in 1 until rh - 1) {
            val row = y * rw
            for (x in 1 until rw - 1) {
                val i = row + x
                if (holeMask[i] || excludedContext?.get(i) == true || colA[i] <= 16) continue
                val nearHole = holeMask[i - 1] || holeMask[i + 1] || holeMask[i - rw] || holeMask[i + rw]
                if (!nearHole) continue
                val pred = outRoiPx[i]
                drSum += (colR[i] - Color.red(pred))
                dgSum += (colG[i] - Color.green(pred))
                dbSum += (colB[i] - Color.blue(pred))
                collarCnt++
            }
        }
        val biasR = if (collarCnt >= 8) (drSum / collarCnt).toFloat().coerceIn(-18f, 18f) else 0f
        val biasG = if (collarCnt >= 8) (dgSum / collarCnt).toFloat().coerceIn(-18f, 18f) else 0f
        val biasB = if (collarCnt >= 8) (dbSum / collarCnt).toFloat().coerceIn(-18f, 18f) else 0f

        // Restore subtle high-frequency crispness when the 512px prediction was upscaled to a larger ROI
        val upscaleRatio = cropSide.toFloat() / netSize.toFloat().coerceAtLeast(1f)
        val sharpBoost = if (upscaleRatio > 1.05f) {
            ((upscaleRatio - 1f) * 0.62f).coerceIn(0.16f, 0.62f)
        } else {
            0f
        }
        val outR = FloatArray(n) { Color.red(outRoiPx[it]).toFloat() }
        val outG = FloatArray(n) { Color.green(outRoiPx[it]).toFloat() }
        val outB = FloatArray(n) { Color.blue(outRoiPx[it]).toFloat() }

        // Keep seam feather tight (1..2px) so original removed-object pixels never ghost back inside the hole
        val alphaMask = buildInnerFeatherAlpha(holeMask, rw, rh, featherPx.coerceIn(1, 2))
        val targetAlpha = if (cnt > 0) 255 else 0
        for (y in 0 until rh) {
            val row = y * rw
            val yTop = max(0, y - 1) * rw
            val yBot = min(rh - 1, y + 1) * rw
            for (x in 0 until rw) {
                val i = row + x
                if (!holeMask[i]) continue
                val t = alphaMask[i]
                val xl = max(0, x - 1)
                val xr = min(rw - 1, x + 1)
                val blurR = (outR[yTop + x] + outR[yBot + x] + outR[row + xl] + outR[row + xr] + outR[i] * 2f) / 6f
                val blurG = (outG[yTop + x] + outG[yBot + x] + outG[row + xl] + outG[row + xr] + outG[i] * 2f) / 6f
                val blurB = (outB[yTop + x] + outB[yBot + x] + outB[row + xl] + outB[row + xr] + outB[i] * 2f) / 6f
                val pr = (outR[i] + (outR[i] - blurR) * sharpBoost + biasR).coerceIn(0f, 255f)
                val pg = (outG[i] + (outG[i] - blurG) * sharpBoost + biasG).coerceIn(0f, 255f)
                val pb = (outB[i] + (outB[i] - blurB) * sharpBoost + biasB).coerceIn(0f, 255f)
                colR[i] = (colR[i] * (1f - t) + pr * t).roundToInt().coerceIn(0, 255)
                colG[i] = (colG[i] * (1f - t) + pg * t).roundToInt().coerceIn(0, 255)
                colB[i] = (colB[i] * (1f - t) + pb * t).roundToInt().coerceIn(0, 255)
                if (colA[i] < targetAlpha) colA[i] = max(colA[i], (targetAlpha * t).roundToInt())
            }
        }
        return true
    }

    /**
     * Analyzes the ROI surrounding the hole mask to pick the smartest, fastest offline algorithm
     * (tiny dust -> Spot Fast, comic ink/screentone -> Manga Line, large complex -> LaMa / Hybrid).
     */
    fun analyzeRegion(
        rw: Int,
        rh: Int,
        holeMask: BooleanArray,
        excludedDonor: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        lamaAvailable: Boolean
    ): RegionMetrics {
        val n = rw * rh
        var holePixels = 0
        var ringCount = 0
        var edgeHits = 0
        var lowChroma = 0
        var altSigns = 0
        var sumL = 0.0
        var sumLSq = 0.0
        var prevDx = 0f

        for (y in 2 until rh - 2) {
            val row = y * rw
            for (x in 2 until rw - 2) {
                val i = row + x
                if (holeMask[i]) {
                    holePixels++
                    continue
                }
                if (excludedDonor[i] || colA[i] <= 16) continue
                val r = colR[i]
                val g = colG[i]
                val b = colB[i]
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                if (maxC - minC <= 18) lowChroma++

                val lum = 0.299f * r + 0.587f * g + 0.114f * b
                sumL += lum
                sumLSq += lum * lum

                val lumL = 0.299f * colR[i - 1] + 0.587f * colG[i - 1] + 0.114f * colB[i - 1]
                val lumR = 0.299f * colR[i + 1] + 0.587f * colG[i + 1] + 0.114f * colB[i + 1]
                val lumT = 0.299f * colR[i - rw] + 0.587f * colG[i - rw] + 0.114f * colB[i - rw]
                val lumB = 0.299f * colR[i + rw] + 0.587f * colG[i + rw] + 0.114f * colB[i + rw]
                val dx = lumR - lumL
                val dy = lumB - lumT
                val gradMag = sqrt(dx * dx + dy * dy)
                if (gradMag > 34f) edgeHits++
                if (abs(dx) > 12f && abs(prevDx) > 12f && dx * prevDx < 0f) altSigns++
                prevDx = dx
                ringCount++
            }
        }
        // Fallback count if hole touched border
        if (holePixels == 0) {
            for (i in 0 until n) if (holeMask[i]) holePixels++
        }

        val holeFraction = holePixels.toFloat() / n.coerceAtLeast(1)
        val safeRing = ringCount.coerceAtLeast(1)
        val edgeDensity = edgeHits.toFloat() / safeRing
        val lowChromaRatio = lowChroma.toFloat() / safeRing
        val altRatio = altSigns.toFloat() / safeRing
        val meanL = sumL / safeRing
        val varL = max(0.0, sumLSq / safeRing - meanL * meanL)
        val stdL = sqrt(varL).toFloat()

        val isSmallSpot = holePixels in 1..1400 && holeFraction < 0.06f
        val isHalftoneLike = altRatio >= 0.14f && lowChromaRatio >= 0.65f
        val isMangaLike = (lowChromaRatio >= 0.78f && edgeDensity >= 0.04f) || isHalftoneLike
        val isGradientOrFlat = stdL < 22f && edgeDensity < 0.03f

        val recommended = when {
            isSmallSpot && !isMangaLike -> RemoveAlgorithmMode.SPOT_FAST
            isHalftoneLike -> RemoveAlgorithmMode.PATCH_MATCH
            isMangaLike -> RemoveAlgorithmMode.MANGA_LINE
            isGradientOrFlat -> RemoveAlgorithmMode.PATCH_MATCH
            lamaAvailable && holePixels >= 2400 -> RemoveAlgorithmMode.LAMA_ONNX
            lamaAvailable -> RemoveAlgorithmMode.HYBRID
            else -> RemoveAlgorithmMode.HYBRID
        }

        return RegionMetrics(
            holePixels = holePixels,
            holeFraction = holeFraction,
            edgeDensity = edgeDensity,
            lowChromaRatio = lowChromaRatio,
            isMangaLike = isMangaLike,
            isHalftoneLike = isHalftoneLike,
            isSmallSpot = isSmallSpot,
            isGradientOrFlat = isGradientOrFlat,
            recommendedMode = recommended
        )
    }

    private fun ensureBuffer(current: FloatBuffer?, requiredFloats: Int): FloatBuffer {
        if (current != null && current.capacity() >= requiredFloats) {
            return current
        }
        return FloatBuffer.allocate(requiredFloats)
    }

    private fun buildInnerFeatherAlpha(holeMask: BooleanArray, rw: Int, rh: Int, featherPx: Int): FloatArray {
        val n = rw * rh
        val out = FloatArray(n) { if (holeMask[it]) 1f else 0f }
        if (featherPx <= 1) return out
        // Compute gentle inward ramp strictly inside the hole (1..featherPx)
        val dist = IntArray(n) { if (holeMask[it]) featherPx + 1 else 0 }
        for (y in 0 until rh) {
            val row = y * rw
            for (x in 0 until rw) {
                val i = row + x
                if (!holeMask[i]) continue
                var d = dist[i]
                if (x > 0) d = min(d, dist[i - 1] + 1)
                if (y > 0) d = min(d, dist[i - rw] + 1)
                dist[i] = d
            }
        }
        for (y in rh - 1 downTo 0) {
            val row = y * rw
            for (x in rw - 1 downTo 0) {
                val i = row + x
                if (!holeMask[i]) continue
                var d = dist[i]
                if (x + 1 < rw) d = min(d, dist[i + 1] + 1)
                if (y + 1 < rh) d = min(d, dist[i + rw] + 1)
                dist[i] = d
                out[i] = (d.toFloat() / featherPx.toFloat()).coerceIn(0.62f, 1f)
            }
        }
        return out
    }
}
