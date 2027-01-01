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
 * or optional bundled `assets/models/`. Runs on XNNPACK by default (CPU fallback), supports clean
 * cancellation, optional NNAPI, and memory-pressure session eviction.
 */
object OnnxLamaEngine {
    const val MODEL_INPUT_SIZE = 512
    private const val PROVIDER_CPU = "CPU"
    private const val PROVIDER_XNNPACK = "XNNPACK"
    private const val PROVIDER_NNAPI = "NNAPI"
    private const val MODELS_DIR = "ai_models"
    private const val ASSETS_MODELS_DIR = "models"
    private const val MAX_MODEL_BYTES = 450L * 1024L * 1024L // 450 MB safety cap

    private val lock = Any()
    private var ortEnv: OrtEnvironment? = null
    private var activeSession: OrtSession? = null
    private var activeModelPath: String? = null
    private var activeRequestedNnapi: Boolean = false
    private var activeProvider: String = PROVIDER_CPU
    private var lastModelPath: String? = null
    private var lastRequestedNnapi: Boolean = false
    private var xnnpackUsable: Boolean = true
    private var nnapiUsable: Boolean = true
    private var activeInputImageName: String = "image"
    private var activeInputMaskName: String = "mask"
    private var activeOutputName: String = "output"
    private var activeModelSize: Int = MODEL_INPUT_SIZE

    // Closing a session while `run` is executing crashes natively, so closing is deferred.
    private var runningCount = 0
    private val activeRunOptions = mutableMapOf<OrtSession.RunOptions, String>()
    private val retiredSessions = mutableListOf<OrtSession>()
    // NNAPI drivers on several devices are not safe for concurrent run on one session.
    private val nnapiRunLock = Any()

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

            onProgress(downloaded, downloaded, "Memverifikasi checksum model…")
            spec.sha256?.let { expected ->
                if (!sha256Of(tempFile).equals(expected, ignoreCase = true)) {
                    error("Checksum SHA-256 model tidak cocok. File tidak disimpan.")
                }
            }

            onProgress(downloaded, downloaded, "Menyimpan model ke perangkat…")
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

    private fun sha256Of(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun isUsingNnapi(): Boolean = synchronized(lock) { activeSession != null && activeProvider == PROVIDER_NNAPI }

    /** Short engine label for progress UI, e.g. "LaMa ONNX · XNNPACK". */
    fun activeBackendLabel(): String = synchronized(lock) {
        when {
            activeSession == null -> "LaMa ONNX"
            activeProvider == PROVIDER_NNAPI -> "LaMa ONNX · NNAPI"
            activeProvider == PROVIDER_XNNPACK -> "LaMa ONNX · XNNPACK"
            else -> "LaMa ONNX · CPU"
        }
    }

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
        // Use most of the performance cores (3 threads left half of a modern phone idle),
        // but cap the pool to limit heat and memory pressure.
        val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        val candidates = ArrayList<String>(3)
        // NNAPI di Android 8.1/9 sering crash di driver vendor; mulai dari Android 10.
        val nnapiAllowed = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        if (useNnapi && nnapiUsable && nnapiAllowed) {
            candidates += PROVIDER_NNAPI
        }
        if (xnnpackUsable) candidates += PROVIDER_XNNPACK
        candidates += PROVIDER_CPU

        var session: OrtSession? = null
        var provider = PROVIDER_CPU
        var inputNames: List<String> = emptyList()
        for (candidate in candidates) {
            val opened = tryOpenSession(env, modelPath, candidate, cores)
            if (opened == null) {
                if (candidate == PROVIDER_NNAPI) nnapiUsable = false
                continue
            }
            val names = opened.inputNames.toList()
            if (names.size < 2) {
                runCatching { opened.close() }
                continue
            }
            session = opened
            provider = candidate
            inputNames = names
            break
        }
        val active = session ?: return false

        // Introspect tensor names (handles Carve/LaMa-ONNX, MI-GAN, MAT/ZITS exports cleanly)
        activeInputMaskName = inputNames.firstOrNull { it.contains("mask", ignoreCase = true) } ?: inputNames[1]
        activeInputImageName = inputNames.firstOrNull { it != activeInputMaskName } ?: inputNames[0]
        activeOutputName = active.outputNames.firstOrNull() ?: "output"
        activeModelSize = MODEL_INPUT_SIZE
        activeSession = active
        activeModelPath = modelPath
        activeProvider = provider
        activeRequestedNnapi = useNnapi
        lastModelPath = modelPath
        lastRequestedNnapi = useNnapi
        return true
    }

    private fun tryOpenSession(
        env: OrtEnvironment,
        modelPath: String,
        provider: String,
        cores: Int
    ): OrtSession? {
        val opts = OrtSession.SessionOptions()
        return try {
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            when (provider) {
                PROVIDER_NNAPI -> {
                    // Pola memori ORT tidak didukung penuh oleh NNAPI EP dan dapat crash saat run.
                    opts.setMemoryPatternOptimization(false)
                    opts.addNnapi()
                }
                else -> {
                    opts.setIntraOpNumThreads(cores)
                    opts.setInterOpNumThreads(1)
                    opts.setMemoryPatternOptimization(true)
                    if (provider == PROVIDER_XNNPACK) {
                        opts.addXnnpack(
                            mapOf(
                                "intra_op_num_threads" to cores.toString(),
                                "inter_op_num_threads" to "1"
                            )
                        )
                    }
                }
            }
            env.createSession(modelPath, opts)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { opts.close() }
        }
    }

    /** Releases the native ONNX session (after any in-flight run) on memory pressure / teardown. */
    fun release() = synchronized(lock) {
        releaseLocked()
    }

    private fun releaseLocked() {
        activeSession?.let { retiredSessions.add(it) }
        activeSession = null
        activeModelPath = null
        if (runningCount == 0) closeRetiredLocked()
    }

    private fun closeRetiredLocked() {
        retiredSessions.forEach { runCatching { it.close() } }
        retiredSessions.clear()
    }

    /**
     * Runs local LaMa ONNX inference for one ROI. Window planning, resampling, color matching and
     * compositing live in [InpaintCore]; ONLY pixels in [holeMask] are written back.
     * [unknownContext] marks pixels (other text still to be removed) the model must not see.
     */
    fun inpaintRoi(
        rw: Int,
        rh: Int,
        holeMask: BooleanArray,
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        colA: IntArray,
        cancelled: AtomicBoolean? = null,
        unknownContext: BooleanArray? = null,
        onProgress: ((Float, String) -> Unit)? = null
    ): Boolean {
        if (rw <= 0 || rh <= 0) return false
        val n = rw * rh
        if (holeMask.size < n || colR.size < n || colG.size < n || colB.size < n || colA.size < n) return false
        if (cancelled?.get() == true) return false

        val unknown = BooleanArray(n) { unknownContext?.get(it) == true || colA[it] <= 16 }
        var hasContext = false
        for (i in 0 until n) if (!holeMask[i] && !unknown[i]) { hasContext = true; break }
        if (!hasContext) return false

        var attempt = 0
        while (true) {
            val lease = acquireLease() ?: return false
            var failed = false
            val runner = InpaintRunner { image, mask ->
                var imgTensor: OnnxTensor? = null
                var maskTensor: OnnxTensor? = null
                var results: OrtSession.Result? = null
                try {
                    val side = lease.netSize.toLong()
                    imgTensor = OnnxTensor.createTensor(lease.env, FloatBuffer.wrap(image), longArrayOf(1L, 3L, side, side))
                    maskTensor = OnnxTensor.createTensor(lease.env, FloatBuffer.wrap(mask), longArrayOf(1L, 1L, side, side))
                    val inputs = mapOf(lease.imgName to imgTensor, lease.maskName to maskTensor)
                    results = if (lease.provider == PROVIDER_NNAPI) {
                        synchronized(nnapiRunLock) { lease.session.run(inputs, lease.options) }
                    } else {
                        lease.session.run(inputs, lease.options)
                    }
                    val named = results.get(lease.outName)
                    val tensor = (if (named.isPresent) named.get() else results.get(0)) as? OnnxTensor
                    val out = tensor?.floatBuffer?.let { buffer -> FloatArray(buffer.remaining()).also { buffer.get(it) } }
                    if (out == null || out.size < 3 * lease.netSize * lease.netSize) failed = true
                    out
                } catch (_: Throwable) {
                    failed = true
                    null
                } finally {
                    runCatching { results?.close() }
                    runCatching { imgTensor?.close() }
                    runCatching { maskTensor?.close() }
                }
            }

            val badge = providerPhrase(lease.provider)
            var ok = false
            try {
                ok = InpaintCore.inpaint(
                    rw, rh, holeMask, unknown, colR, colG, colB, lease.netSize, runner,
                    isCancelled = { cancelled?.get() == true },
                    onWindow = { done, total ->
                        val part = if (total > 1) " bagian ${done + 1}/$total" else ""
                        onProgress?.invoke(done.toFloat() / total, "Menjalankan inferensi LaMa $badge$part…")
                    }
                )
                if (ok) for (i in 0 until n) if (holeMask[i]) colA[i] = 255
            } finally {
                releaseLease(lease, failed, cancelled?.get() == true)
            }
            if (ok) return true
            // A failed accelerator run is retried once on a lower provider so a stroke never silently
            // switches to a classic engine (and a different look) because of a backend hiccup.
            val canRetry = failed && cancelled?.get() != true && lease.provider != PROVIDER_CPU && attempt == 0
            if (!canRetry) return false
            attempt++
            val path = lastModelPath ?: return false
            if (!ensureSessionLoaded(path, lastRequestedNnapi)) return false
        }
    }

    private class SessionLease(
        val session: OrtSession,
        val env: OrtEnvironment,
        val imgName: String,
        val maskName: String,
        val outName: String,
        val netSize: Int,
        val provider: String,
        val options: OrtSession.RunOptions
    )

    private fun acquireLease(): SessionLease? = synchronized(lock) {
        val current = activeSession ?: return null
        val currentEnv = ortEnv ?: return null
        val options = OrtSession.RunOptions()
        runningCount++
        activeRunOptions[options] = activeProvider
        SessionLease(
            current, currentEnv,
            activeInputImageName, activeInputMaskName, activeOutputName,
            activeModelSize, activeProvider, options
        )
    }

    private fun releaseLease(lease: SessionLease, failed: Boolean, cancelled: Boolean) = synchronized(lock) {
        runningCount--
        activeRunOptions.remove(lease.options)
        runCatching { lease.options.close() }
        // A genuine model failure drops the session (and blocks that accelerator); cancel keeps
        // CPU/XNNPACK warm. NNAPI is dropped after cancel too because some drivers stay broken
        // after a terminated run and crash on the next one.
        if (failed && !cancelled) {
            if (lease.provider == PROVIDER_XNNPACK) xnnpackUsable = false
            if (lease.provider == PROVIDER_NNAPI) nnapiUsable = false
            if (activeSession === lease.session) releaseLocked()
        } else if (cancelled && lease.provider == PROVIDER_NNAPI) {
            if (activeSession === lease.session) releaseLocked()
        }
        if (runningCount == 0) closeRetiredLocked()
    }

    private fun providerPhrase(provider: String): String = when (provider) {
        PROVIDER_NNAPI -> "dengan akselerasi perangkat"
        PROVIDER_XNNPACK -> "dengan XNNPACK"
        else -> "di CPU"
    }

    /** Interrupts in-flight `session.run` calls so Cancel does not wait for the model to finish. */
    fun terminateActiveRuns() = synchronized(lock) {
        // NNAPI runs are one native call and some drivers crash when terminated mid-run;
        // let them finish and drop the session in releaseLease instead.
        activeRunOptions.forEach { (options, provider) ->
            if (provider != PROVIDER_NNAPI) runCatching { options.setTerminate(true) }
        }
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
}
