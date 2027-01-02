package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Color
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tier-1 pure offline Retouch engine for Hapus Objek and Clone Stamp (tanpa AI / cloud).
 *
 * 3-Layer Offline Structural Imagination Pipeline:
 * 1. PanelBoundaryInpainter (Stage 0): Detects straight panel borders / solid gutters
 *    (white comic gutters, dark frame margins, solid backgrounds) crossed by the mask
 *    and reconstructs the gutter side (and matching border stroke) razor-sharply first.
 * 2. ContourImagineEngine (Stage 1): Detects broken ink outlines and color silhouettes
 *    entering the hole, bridges opposing endpoints with smooth quadratic Bézier curves,
 *    projects strong unpaired edges toward the panel border, fills enclosed compartments
 *    via barrier-aware coherence propagation, and transfers coherent same-tone high-frequency
 *    textures where artwork actually has fine grain.
 */
object PatchRemoveEngine {

    /** Above this hole size "Cepat" stops using plain interpolation and keeps texture. */
    private const val SPOT_FAST_MAX_PIXELS = 2500

    data class StrokeUndoTile(
        val layerId: String,
        val previousBitmap: Bitmap
    )

    data class NeighborAnalysis(
        val tangentX: Float,
        val tangentY: Float,
        val coherence: Float,
        val meanR: Float,
        val meanG: Float,
        val meanB: Float,
        val sampleCount: Int,
        val summaryOverride: String? = null
    ) {
        val isDirectional: Boolean get() = coherence >= 0.28f && sampleCount >= 16
        val summaryLabel: String
            get() = summaryOverride ?: when {
                isDirectional -> "selaras tepi & bidang"
                sampleCount > 0 -> "selaras warna sekitar"
                else -> "bersih"
            }
    }

    data class RemoveOutput(
        val bitmap: Bitmap,
        val analysis: NeighborAnalysis,
        val metrics: RegionMetrics? = null,
        val elapsedMs: Long = 0L,
        val engineTag: String = analysis.summaryLabel,
        val cancelled: Boolean = false
    )

    fun removeMaskedRegion(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        featherPx: Int = 2,
        contextReference: Bitmap? = null
    ): Bitmap = removeMaskedRegionWithReport(
        source = source,
        maskPointsNorm = maskPointsNorm,
        brushRadiusNorm = brushRadiusNorm,
        featherPx = featherPx,
        contextReference = contextReference
    ).bitmap

    fun removeMaskedRegionWithReport(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        featherPx: Int = 2,
        contextReference: Bitmap? = null
    ): RemoveOutput = removeMaskedRegionWithOptions(
        source = source,
        maskPointsNorm = maskPointsNorm,
        brushRadiusNorm = brushRadiusNorm,
        settings = RemoveToolSettings(featherPx = featherPx),
        contextReference = contextReference
    )

    fun removeMaskedRegionWithOptions(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        settings: RemoveToolSettings = RemoveToolSettings(),
        contextReference: Bitmap? = null,
        activeOnnxModelPath: String? = null,
        cancelled: AtomicBoolean? = null,
        onProgress: ((progress: Float, stageLabel: String, engineBadge: String) -> Unit)? = null
    ): RemoveOutput {
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (maskPointsNorm.isEmpty() || source.isRecycled) return RemoveOutput(source, emptyAnalysis)
        if (cancelled?.get() == true) return RemoveOutput(source, emptyAnalysis, cancelled = true)
        onProgress?.invoke(0.05f, "Membuat mask area hapus…", "Persiapan")

        val w = source.width
        val h = source.height
        val mask = BooleanArray(w * h)
        val radPx = (brushRadiusNorm * min(w, h)).coerceIn(8f, 110f)
        val radSq = radPx * radPx
        val maxLinkDistNorm = max(0.06f, brushRadiusNorm * 2.4f)

        var anyHit = false
        fun stampDisc(cx: Int, cy: Int) {
            val rInt = radPx.toInt()
            val y0 = max(0, cy - rInt)
            val y1 = min(h - 1, cy + rInt)
            val x0 = max(0, cx - rInt)
            val x1 = min(w - 1, cx + rInt)
            for (y in y0..y1) {
                val dy = (y - cy).toFloat()
                val dySq = dy * dy
                val rowOff = y * w
                for (x in x0..x1) {
                    val dx = (x - cx).toFloat()
                    if (dx * dx + dySq <= radSq) {
                        mask[rowOff + x] = true
                        anyHit = true
                    }
                }
            }
        }

        // Rasterize stroke points + bridge consecutive points in the same swipe
        var prevPt: Pair<Float, Float>? = null
        for (pt in maskPointsNorm) {
            val cx = (pt.first.coerceIn(0f, 1f) * (w - 1)).toInt()
            val cy = (pt.second.coerceIn(0f, 1f) * (h - 1)).toInt()
            val prev = prevPt
            if (prev != null) {
                val distNorm = hypot(pt.first - prev.first, pt.second - prev.second)
                if (distNorm > 0.002f && distNorm <= maxLinkDistNorm) {
                    val px0 = prev.first.coerceIn(0f, 1f) * (w - 1)
                    val py0 = prev.second.coerceIn(0f, 1f) * (h - 1)
                    val pxDist = hypot(cx - px0, cy - py0)
                    val steps = max(1, (pxDist / max(3f, radPx * 0.35f)).toInt())
                    for (s in 1 until steps) {
                        val t = s.toFloat() / steps.toFloat()
                        stampDisc((px0 + (cx - px0) * t).toInt(), (py0 + (cy - py0) * t).toInt())
                    }
                }
            }
            stampDisc(cx, cy)
            prevPt = pt
        }
        if (!anyHit) return RemoveOutput(source, emptyAnalysis)
        return removeMaskArrayWithOptions(
            source = source,
            mask = mask,
            settings = settings,
            contextReference = contextReference,
            activeOnnxModelPath = activeOnnxModelPath,
            cancelled = cancelled,
            onProgress = onProgress
        )
    }

    /**
     * Runs the exact same offline structural + local AI inpainting pipeline on an arbitrary
     * pixel selection mask (used by Photoshop Action `Content-Aware Fill` / `cafWorkspace`).
     */
    fun removeMaskArrayWithReport(
        source: Bitmap,
        mask: BooleanArray,
        featherPx: Int = 2,
        contextReference: Bitmap? = null
    ): RemoveOutput = removeMaskArrayWithOptions(
        source = source,
        mask = mask,
        settings = RemoveToolSettings(featherPx = featherPx),
        contextReference = contextReference
    )

    /**
     * Full hybrid offline Remove / Retouch orchestrator:
     * - Applies optional mask Expand/Shrink morphology.
     * - Splits disconnected brushed holes into compact ROIs (lower RAM, higher LaMa detail).
     * - Stage 0: `PanelBoundaryInpainter` reconstructs straight comic panel borders/gutters cleanly.
     * - Stage 1: When a `.onnx` model is installed, LaMa ONNX handles the artwork hole in AUTO
     *   and LaMa/Hybrid modes. Without a model (or when LaMa fails), a router
     *   (`OnnxLamaEngine.analyzeRegion`) picks native Rust PatchMatch/SSD/Poisson or the
     *   pure-Kotlin `ContourImagineEngine` fallback.
     * - Reports live progress/stage strings and honors cancellation safely.
     */
    fun removeMaskArrayWithOptions(
        source: Bitmap,
        mask: BooleanArray,
        settings: RemoveToolSettings = RemoveToolSettings(),
        contextReference: Bitmap? = null,
        activeOnnxModelPath: String? = null,
        cancelled: AtomicBoolean? = null,
        onProgress: ((progress: Float, stageLabel: String, engineBadge: String) -> Unit)? = null
    ): RemoveOutput {
        val startNs = System.nanoTime()
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (source.isRecycled || mask.size != source.width * source.height) {
            return RemoveOutput(source, emptyAnalysis)
        }
        if (cancelled?.get() == true) {
            return RemoveOutput(source, emptyAnalysis, cancelled = true)
        }
        val w = source.width
        val h = source.height
        val lamaCandidatePath = activeOnnxModelPath?.takeIf { it.isNotBlank() }
        val lamaRequested = settings.algorithmMode == RemoveAlgorithmMode.LAMA_ONNX ||
            settings.algorithmMode == RemoveAlgorithmMode.HYBRID ||
            settings.algorithmMode == RemoveAlgorithmMode.AUTO

        // Lazy-load ONNX LaMa session only if user actually installed a model and requested an AI mode
        var lamaReady = false
        if (lamaCandidatePath != null && lamaRequested) {
            onProgress?.invoke(0.10f, "Memuat model LaMa AI lokal…", "LaMa ONNX")
            lamaReady = OnnxLamaEngine.ensureSessionLoaded(lamaCandidatePath, settings.useNnapi)
        }

        // LaMa needs the mask to cover anti-aliased edges, otherwise the removed object leaves a halo.
        val expandPx = settings.expandPx.coerceIn(-12, 16) + if (lamaReady) InpaintCore.adaptiveDilatePx(w, h) else 0
        val effectiveMask = if (expandPx != 0) applyMorphology(mask, w, h, expandPx) else mask

        val components = splitConnectedComponents(effectiveMask, w, h)
        if (components.isEmpty()) return RemoveOutput(source, emptyAnalysis)
        if (cancelled?.get() == true) return RemoveOutput(source, emptyAnalysis, cancelled = true)

        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)

        val ctxScaled: Bitmap? = contextReference
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { if (it.width == w && it.height == h) it else Bitmap.createScaledBitmap(it, w, h, true) }
        val ctxFullPixels = if (ctxScaled != null) {
            IntArray(w * h).also { ctxScaled.getPixels(it, 0, w, 0, 0, w, h) }
        } else null
        if (ctxScaled != null && ctxScaled !== contextReference) {
            ctxScaled.recycle()
        }

        var lastAnalysis = emptyAnalysis
        var lastMetrics: RegionMetrics? = null
        val engineLabels = LinkedHashSet<String>()
        // Hole pixels still holding the old content. They must never serve as context or donors.
        val pending = effectiveMask.copyOf()
        val featherPx = settings.featherPx.coerceIn(1, 12)
        val quality = settings.qualityPreset

        val totalComps = components.size
        for ((compIdx, comp) in components.withIndex()) {
            if (cancelled?.get() == true) {
                mutable.recycle()
                return RemoveOutput(source, emptyAnalysis, cancelled = true)
            }
            val baseP = 0.12f + (compIdx.toFloat() / totalComps.toFloat()) * 0.80f
            val spanP = 0.80f / totalComps.toFloat()
            val regionLabel = if (totalComps > 1) " (area ${compIdx + 1}/$totalComps)" else ""

            val holeW = comp.maxX - comp.minX + 1
            val holeH = comp.maxY - comp.minY + 1
            val padBase = max(44, min(140, max(holeW, holeH) / 2 + 32))
            val pad = padBase.coerceAtMost(max(44, quality.maxContextDim / 6))
            var rx0 = max(0, comp.minX - pad)
            var ry0 = max(0, comp.minY - pad)
            var rx1 = min(w - 1, comp.maxX + pad)
            var ry1 = min(h - 1, comp.maxY + pad)
            if (lamaReady) {
                val wantW = min(OnnxLamaEngine.MODEL_INPUT_SIZE, w)
                if (rx1 - rx0 + 1 < wantW) {
                    rx0 = (rx0 - (wantW - (rx1 - rx0 + 1)) / 2).coerceIn(0, w - wantW)
                    rx1 = rx0 + wantW - 1
                }
                val wantH = min(OnnxLamaEngine.MODEL_INPUT_SIZE, h)
                if (ry1 - ry0 + 1 < wantH) {
                    ry0 = (ry0 - (wantH - (ry1 - ry0 + 1)) / 2).coerceIn(0, h - wantH)
                    ry1 = ry0 + wantH - 1
                }
            }
            val rw = rx1 - rx0 + 1
            val rh = ry1 - ry0 + 1
            val roiSize = rw * rh

            val lMinX = comp.minX - rx0
            val lMinY = comp.minY - ry0
            val lMaxX = comp.maxX - rx0
            val lMaxY = comp.maxY - ry0

            val origHole = BooleanArray(roiSize)
            val filled = BooleanArray(roiSize)
            val originalUntouched = BooleanArray(roiSize)
            val barrierMask = BooleanArray(roiSize)
            val colR = IntArray(roiSize)
            val colG = IntArray(roiSize)
            val colB = IntArray(roiSize)
            val colA = IntArray(roiSize)

            // Mark strictly this component's hole pixels
            for (fullIdx in comp.pixelIndices) {
                val py = fullIdx / w
                val px = fullIdx - py * w
                origHole[(py - ry0) * rw + (px - rx0)] = true
            }

            var fallbackR = 0L
            var fallbackG = 0L
            var fallbackB = 0L
            var fallbackA = 0L
            var fallbackCount = 0
            var ownDonorCount = 0

            for (y in 0 until rh) {
                val srcRow = (ry0 + y) * w + rx0
                val dstRow = y * rw
                for (x in 0 until rw) {
                    val i = dstRow + x
                    val c = pixels[srcRow + x]
                    val oa = Color.alpha(c)
                    val or = Color.red(c)
                    val og = Color.green(c)
                    val ob = Color.blue(c)
                    val inHole = origHole[i]
                    val inOtherHole = !inHole && pending[srcRow + x]

                    colR[i] = or
                    colG[i] = og
                    colB[i] = ob
                    colA[i] = oa

                    if (!inHole && !inOtherHole && oa > 16) {
                        filled[i] = true
                        originalUntouched[i] = true
                        fallbackR += or; fallbackG += og; fallbackB += ob; fallbackA += oa
                        fallbackCount++; ownDonorCount++
                    } else if (!inHole && !inOtherHole && ctxFullPixels != null && Color.alpha(ctxFullPixels[srcRow + x]) > 16) {
                        val cc = ctxFullPixels[srcRow + x]
                        colR[i] = Color.red(cc)
                        colG[i] = Color.green(cc)
                        colB[i] = Color.blue(cc)
                        colA[i] = Color.alpha(cc)
                        filled[i] = true
                        originalUntouched[i] = true
                        fallbackR += colR[i]; fallbackG += colG[i]; fallbackB += colB[i]; fallbackA += colA[i]
                        fallbackCount++
                    }
                }
            }

            if (fallbackCount == 0) {
                for (y in 0 until rh) {
                    val rowOff = (ry0 + y) * w + rx0
                    val dstOff = y * rw
                    for (x in 0 until rw) {
                        if (origHole[dstOff + x]) pixels[rowOff + x] = Color.TRANSPARENT
                    }
                }
                continue
            }

            if (ownDonorCount == 0 && ctxFullPixels != null) {
                val maskFloat = FloatArray(roiSize) { if (origHole[it]) 1f else 0f }
                val softErase = featherMaskBox(maskFloat, rw, rh, featherPx.coerceIn(1, 3))
                for (y in 0 until rh) {
                    val rowOff = (ry0 + y) * w + rx0
                    val dstOff = y * rw
                    for (x in 0 until rw) {
                        val i = dstOff + x
                        val t = softErase[i]
                        if (t <= 0.01f) continue
                        val orig = pixels[rowOff + x]
                        val na = (Color.alpha(orig) * (1f - t)).toInt().coerceIn(0, 255)
                        pixels[rowOff + x] = if (na <= 1) Color.TRANSPARENT else Color.argb(na, Color.red(orig), Color.green(orig), Color.blue(orig))
                    }
                }
                engineLabels += "Feather Bersih"
                continue
            }

            val meanR = (fallbackR.toFloat() / fallbackCount) / 255f
            val meanG = (fallbackG.toFloat() / fallbackCount) / 255f
            val meanB = (fallbackB.toFloat() / fallbackCount) / 255f
            val fallbackAInt = (fallbackA.toFloat() / fallbackCount).toInt().coerceIn(0, 255)

            onProgress?.invoke(baseP + spanP * 0.12f, "Menganalisis tekstur & garis$regionLabel…", "Router AI")
            val analysis = analyzeNeighborRing(
                colR, colG, colB, originalUntouched, origHole, rw, rh,
                meanR, meanG, meanB, fallbackCount
            )
            lastAnalysis = analysis

            // Stage 0: Reconstruct crisp straight panel borders / solid gutters first
            val boundary = PanelBoundaryInpainter.tryReconstruct(
                rw = rw, rh = rh,
                minX = lMinX, minY = lMinY, maxX = lMaxX, maxY = lMaxY,
                origHole = origHole, originalUntouched = originalUntouched,
                filled = filled, barrierMask = barrierMask,
                colR = colR, colG = colG, colB = colB, colA = colA,
                ownDonorCount = ownDonorCount, fallbackA = fallbackAInt
            )

            // Stage 1: Remaining artwork-side hole pixels
            val artHole = BooleanArray(roiSize)
            var remaining = 0
            for (i in 0 until roiSize) {
                if (origHole[i] && !filled[i]) {
                    artHole[i] = true
                    remaining++
                }
            }

            if (remaining > 0) {
                val otherHoles = BooleanArray(roiSize) {
                    !origHole[it] && pending[(ry0 + it / rw) * w + rx0 + it % rw]
                }
                val excludedDonor = otherHoles.copyOf()
                if (boundary.applied) {
                    for (i in 0 until roiSize) {
                        if (barrierMask[i]) {
                            excludedDonor[i] = true
                        } else if (originalUntouched[i] &&
                            PanelBoundaryInpainter.rgbDist(
                                colR[i], colG[i], colB[i],
                                boundary.gutterR, boundary.gutterG, boundary.gutterB
                            ) <= 22f
                        ) {
                            excludedDonor[i] = true
                        }
                    }
                }

                val metrics = OnnxLamaEngine.analyzeRegion(
                    rw = rw,
                    rh = rh,
                    holeMask = artHole,
                    excludedDonor = excludedDonor,
                    colR = colR,
                    colG = colG,
                    colB = colB,
                    colA = colA,
                    lamaAvailable = lamaReady
                )
                lastMetrics = metrics

                var effectiveMode = if (settings.algorithmMode == RemoveAlgorithmMode.AUTO) {
                    // LaMa gives smooth fills, so comic line art / halftone areas keep the crisp
                    // Rust line or patch engine. Other artwork holes use LaMa when a model is ready.
                    when {
                        !lamaReady -> metrics.recommendedMode
                        metrics.isMangaLike -> metrics.recommendedMode
                        else -> RemoveAlgorithmMode.LAMA_ONNX
                    }
                } else {
                    settings.algorithmMode
                }
                // "Cepat" is meant for dust and tiny marks. On a larger textured / manga hole pure
                // interpolation only looks like blur, so promote it to a texture-aware engine.
                // "Cepat" is only a speed preset for genuinely small, low-detail blemishes.
                // Text strokes and manga ink need patch synthesis even when the mask is small;
                // otherwise the fast harmonic fill averages black ink into grey blur.
                if (effectiveMode == RemoveAlgorithmMode.SPOT_FAST &&
                    (metrics.isMangaLike || metrics.edgeDensity >= 0.035f ||
                        (metrics.holePixels > SPOT_FAST_MAX_PIXELS && !metrics.isGradientOrFlat))
                ) {
                    effectiveMode = if (metrics.isMangaLike || metrics.edgeDensity >= 0.055f) {
                        RemoveAlgorithmMode.MANGA_LINE
                    } else {
                        RemoveAlgorithmMode.PATCH_MATCH
                    }
                }

                val useLama = lamaReady && (
                    effectiveMode == RemoveAlgorithmMode.LAMA_ONNX ||
                        effectiveMode == RemoveAlgorithmMode.HYBRID
                    )

                var lamaOk = false
                if (useLama) {
                    val engineBadge = OnnxLamaEngine.activeBackendLabel()
                    onProgress?.invoke(baseP + spanP * 0.28f, "Rekonstruksi LaMa AI$regionLabel…", engineBadge)
                    lamaOk = OnnxLamaEngine.inpaintRoi(
                        rw = rw,
                        rh = rh,
                        holeMask = artHole,
                        colR = colR,
                        colG = colG,
                        colB = colB,
                        colA = colA,
                        cancelled = cancelled,
                        unknownContext = otherHoles,
                        onProgress = { subP, subMsg ->
                            onProgress?.invoke(baseP + spanP * (0.25f + subP * 0.55f), "$subMsg$regionLabel", engineBadge)
                        }
                    )
                    if (cancelled?.get() == true) {
                        mutable.recycle()
                        return RemoveOutput(source, emptyAnalysis, cancelled = true)
                    }
                    if (lamaOk) {
                        engineLabels += engineBadge
                    }
                }

                if (!lamaOk) {
                    // When Rust is available, every offline mode (Cepat, Manga/Teks, PatchMatch,
                    // and Hybrid without LaMa) runs through the same Rust engine so AUTO and
                    // explicit mode choices stay consistent. Kotlin contour fill is only the
                    // fallback when the native library is unavailable or returns failure.
                    val preferContourImagine = !NativeRustRemoveEngine.isLoaded
                    val missingOnnxNote = settings.algorithmMode == RemoveAlgorithmMode.LAMA_ONNX && !lamaReady

                    if (preferContourImagine) {
                        val badge = if (missingOnnxNote) "Kontur Offline (tanpa .onnx)" else "Kontur & Tekstur"
                        onProgress?.invoke(
                            baseP + spanP * 0.48f,
                            "Menyambung kontur & tekstur$regionLabel…",
                            badge
                        )
                        val imagine = ContourImagineEngine.reconstruct(
                            rw = rw, rh = rh,
                            minX = lMinX, minY = lMinY, maxX = lMaxX, maxY = lMaxY,
                            artHole = artHole,
                            origHole = origHole,
                            originalUntouched = originalUntouched,
                            excludedDonor = excludedDonor,
                            barrierMask = barrierMask,
                            colR = colR, colG = colG, colB = colB, colA = colA,
                            fallbackA = fallbackAInt,
                            enableTexture = true
                        )
                        engineLabels += if (missingOnnxNote) {
                            "${imagine.summaryTag} (tanpa .onnx)"
                        } else {
                            imagine.summaryTag
                        }
                    } else {
                        val rustBadge = if (missingOnnxNote) {
                            "Rust (tanpa .onnx)"
                        } else {
                            "Rust · ${effectiveMode.label}"
                        }
                        onProgress?.invoke(
                            baseP + spanP * 0.48f,
                            "Menjalankan ${effectiveMode.label}$regionLabel…",
                            rustBadge
                        )
                        val rustApplied = NativeRustRemoveEngine.inpaintRoiEx(
                            rw = rw,
                            rh = rh,
                            holeMask = artHole,
                            excludedDonor = excludedDonor,
                            colR = colR,
                            colG = colG,
                            colB = colB,
                            colA = colA,
                            featherPx = featherPx.coerceIn(1, 4),
                            modeCode = effectiveMode.code,
                            qualityCode = quality.code
                        )
                        if (rustApplied) {
                            engineLabels += if (missingOnnxNote) {
                                "${NativeRustRemoveEngine.lastEngineTag} (tanpa .onnx)"
                            } else {
                                NativeRustRemoveEngine.lastEngineTag
                            }
                        } else {
                            val imagine = ContourImagineEngine.reconstruct(
                                rw = rw, rh = rh,
                                minX = lMinX, minY = lMinY, maxX = lMaxX, maxY = lMaxY,
                                artHole = artHole,
                                origHole = origHole,
                                originalUntouched = originalUntouched,
                                excludedDonor = excludedDonor,
                                barrierMask = barrierMask,
                                colR = colR, colG = colG, colB = colB, colA = colA,
                                fallbackA = fallbackAInt,
                                enableTexture = true
                            )
                            engineLabels += imagine.summaryTag
                        }
                    }
                }
            } else if (boundary.applied) {
                engineLabels += if (boundary.hasStroke) "garis panel & tepi lurus" else "tepi panel bersih"
            }

            for (fullIdx in comp.pixelIndices) pending[fullIdx] = false

            // Write reconstructed pixels strictly inside this component's hole
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    val i = dstOff + x
                    if (!origHole[i]) continue
                    pixels[rowOff + x] = Color.argb(
                        colA[i].coerceIn(0, 255),
                        colR[i].coerceIn(0, 255),
                        colG[i].coerceIn(0, 255),
                        colB[i].coerceIn(0, 255)
                    )
                }
            }
        }

        onProgress?.invoke(0.96f, "Menyusun pratinjau hasil…", engineLabels.firstOrNull() ?: "Offline AI")
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        val combinedTag = if (engineLabels.isEmpty()) lastAnalysis.summaryLabel else engineLabels.joinToString(" + ")
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val finalAnalysis = lastAnalysis.copy(summaryOverride = combinedTag)
        onProgress?.invoke(1f, "Selesai", combinedTag)
        return RemoveOutput(
            bitmap = mutable,
            analysis = finalAnalysis,
            metrics = lastMetrics,
            elapsedMs = elapsedMs,
            engineTag = combinedTag
        )
    }

    /** Fast binary mask Expand (`deltaPx > 0`) or Shrink (`deltaPx < 0`) using square-neighborhood passes. */
    fun applyMorphology(mask: BooleanArray, w: Int, h: Int, deltaPx: Int): BooleanArray {
        val steps = abs(deltaPx).coerceAtMost(16)
        if (steps == 0 || mask.size != w * h) return mask
        // Dilate looks for any set pixel, erode for any clear pixel; one row pass + one column pass.
        val target = deltaPx > 0
        val rows = BooleanArray(w * h)
        val out = BooleanArray(w * h)
        spreadLines(mask, rows, target, lines = h, length = w, lineStep = w, step = 1, radius = steps)
        spreadLines(rows, out, target, lines = w, length = h, lineStep = 1, step = w, radius = steps)
        return out
    }

    private fun spreadLines(
        src: BooleanArray, dst: BooleanArray, target: Boolean,
        lines: Int, length: Int, lineStep: Int, step: Int, radius: Int
    ) {
        for (line in 0 until lines) {
            val base = line * lineStep
            var hits = 0
            for (k in 0 until min(radius, length)) if (src[base + k * step] == target) hits++
            for (k in 0 until length) {
                if (k + radius < length && src[base + (k + radius) * step] == target) hits++
                if (k - radius - 1 >= 0 && src[base + (k - radius - 1) * step] == target) hits--
                dst[base + k * step] = if (hits > 0) target else !target
            }
        }
    }

    /** Splits disconnected brushed holes into compact bounding boxes (merged when there are many). */
    private fun splitConnectedComponents(mask: BooleanArray, w: Int, h: Int): List<MaskComponent> {
        val components = InpaintCore.components(mask, w, h)
        return if (components.size <= 12) components else listOf(mergeAllComponents(components))
    }

    private fun mergeAllComponents(list: List<MaskComponent>): MaskComponent {
        var minX = Int.MAX_VALUE; var minY = Int.MAX_VALUE
        var maxX = 0; var maxY = 0; var total = 0
        for (c in list) {
            minX = min(minX, c.minX); minY = min(minY, c.minY)
            maxX = max(maxX, c.maxX); maxY = max(maxY, c.maxY)
            total += c.pixelIndices.size
        }
        val merged = IntArray(total)
        var off = 0
        for (c in list) {
            c.pixelIndices.copyInto(merged, off)
            off += c.pixelIndices.size
        }
        return MaskComponent(minX, minY, maxX, maxY, merged)
    }

    private fun analyzeNeighborRing(
        colR: IntArray,
        colG: IntArray,
        colB: IntArray,
        originalUntouched: BooleanArray,
        origHole: BooleanArray,
        rw: Int,
        rh: Int,
        meanR: Float,
        meanG: Float,
        meanB: Float,
        sampleCount: Int
    ): NeighborAnalysis {
        var jxx = 0.0
        var jyy = 0.0
        var jxy = 0.0
        var samples = 0

        for (y in 2 until rh - 2) {
            val rowOff = y * rw
            for (x in 2 until rw - 2) {
                val i = rowOff + x
                if (!originalUntouched[i] || origHole[i]) continue
                if (origHole[i - 1] || origHole[i + 1] || origHole[i - rw] || origHole[i + rw]) continue
                val lL = (0.299f * colR[i - 1] + 0.587f * colG[i - 1] + 0.114f * colB[i - 1]) / 255f
                val lR = (0.299f * colR[i + 1] + 0.587f * colG[i + 1] + 0.114f * colB[i + 1]) / 255f
                val lT = (0.299f * colR[i - rw] + 0.587f * colG[i - rw] + 0.114f * colB[i - rw]) / 255f
                val lB = (0.299f * colR[i + rw] + 0.587f * colG[i + rw] + 0.114f * colB[i + rw]) / 255f
                val gx = (lR - lL).toDouble()
                val gy = (lB - lT).toDouble()
                val magSq = gx * gx + gy * gy
                if (magSq < 0.0008) continue
                jxx += gx * gx; jyy += gy * gy; jxy += gx * gy; samples++
            }
        }
        if (samples < 12) return NeighborAnalysis(1f, 0f, 0f, meanR, meanG, meanB, sampleCount)
        val trace = jxx + jyy
        val diff = jxx - jyy
        val root = sqrt(diff * diff + 4.0 * jxy * jxy)
        val lambda1 = 0.5 * (trace + root)
        val lambda2 = 0.5 * (trace - root)
        val coherence = if (lambda1 + lambda2 > 1e-6) {
            ((lambda1 - lambda2) / (lambda1 + lambda2)).toFloat().coerceIn(0f, 1f)
        } else 0f
        val gradAngle = 0.5 * atan2(2.0 * jxy, diff)
        return NeighborAnalysis(
            tangentX = (-sin(gradAngle)).toFloat(),
            tangentY = cos(gradAngle).toFloat(),
            coherence = coherence,
            meanR = meanR,
            meanG = meanG,
            meanB = meanB,
            sampleCount = sampleCount
        )
    }

    /**
     * Instant Spot Healing Brush dab for dust, blemishes, scratches, and small text marks.
     * Samples the surrounding untouched ring using inverse-distance harmonic weights +
     * subtle local edge preservation so single taps heal immediately without a modal wait.
     */
    fun spotHealDab(
        target: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float = 0.036f,
        hardness: Float = 0.55f,
        sourceSnapshot: Bitmap? = null,
        selection: com.example.engine.model.CanvasSelection? = null
    ): Bitmap {
        if (target.isRecycled) return target
        val w = target.width
        val h = target.height
        val mutable = if (target.isMutable && target.config == Bitmap.Config.ARGB_8888) {
            target
        } else {
            target.copy(Bitmap.Config.ARGB_8888, true)
        }
        val sampleBmp = sourceSnapshot?.takeIf { !it.isRecycled && it.width == w && it.height == h } ?: mutable

        val radPx = (radiusNorm * min(w, h)).coerceIn(2f, 220f)
        val radPxSq = radPx * radPx
        val rInt = radPx.toInt() + 1
        val pad = (radPx * 0.75f).toInt().coerceIn(6, 28)
        val cx = (normX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val cy = (normY.coerceIn(0f, 1f) * (h - 1)).toInt()

        val x0 = max(0, cx - rInt - pad)
        val y0 = max(0, cy - rInt - pad)
        val x1 = min(w - 1, cx + rInt + pad)
        val y1 = min(h - 1, cy + rInt + pad)
        val rw = x1 - x0 + 1
        val rh = y1 - y0 + 1
        if (rw < 4 || rh < 4) return mutable

        val dstBuf = IntArray(rw * rh)
        val srcBuf = IntArray(rw * rh)
        mutable.getPixels(dstBuf, 0, rw, x0, y0, rw, rh)
        sampleBmp.getPixels(srcBuf, 0, rw, x0, y0, rw, rh)

        val lcx = cx - x0
        val lcy = cy - y0
        val innerR = radPx * 0.92f
        val outerR = radPx + pad * 0.85f
        val stride = if (radPx > 24f) 2 else 1
        val ringCap = ((rw + stride - 1) / stride) * ((rh + stride - 1) / stride)
        val ringX = IntArray(ringCap)
        val ringY = IntArray(ringCap)
        val ringR = IntArray(ringCap)
        val ringG = IntArray(ringCap)
        val ringB = IntArray(ringCap)
        var ringSize = 0
        val innerGuardSq = radPx * 1.05f * radPx * 1.05f
        val outerGuardSq = outerR * outerR
        for (ry in 0 until rh step stride) {
            val dy = (ry - lcy).toFloat()
            for (rx in 0 until rw step stride) {
                val dx = (rx - lcx).toFloat()
                val dSq = dx * dx + dy * dy
                if (dSq < innerGuardSq || dSq > outerGuardSq) continue
                val c = srcBuf[ry * rw + rx]
                if (Color.alpha(c) <= 16) continue
                ringX[ringSize] = rx
                ringY[ringSize] = ry
                ringR[ringSize] = Color.red(c)
                ringG[ringSize] = Color.green(c)
                ringB[ringSize] = Color.blue(c)
                ringSize++
            }
        }
        if (ringSize == 0) return mutable

        val hardInner = hardness.coerceIn(0.1f, 0.95f) * 0.85f
        val sampleStep = max(1, ringSize / 32)
        val selMask = buildSelectionMask(selection, x0, y0, rw, rh, w, h)
        val outBuf = dstBuf.copyOf()

        for (ry in 0 until rh) {
            val dy = (ry - lcy).toFloat()
            val dySq = dy * dy
            val rowOff = ry * rw
            for (rx in 0 until rw) {
                val dx = (rx - lcx).toFloat()
                val distSq = dx * dx + dySq
                if (distSq >= radPxSq) continue
                if (selMask != null && !selMask[rowOff + rx]) continue
                val dist = sqrt(distSq)
                val normD = dist / radPx
                val blend = if (normD <= hardInner) 1f else (1f - (normD - hardInner) / (1f - hardInner)).coerceIn(0f, 1f)
                if (blend <= 0.01f) continue

                var wSum = 0.0
                var rSum = 0.0
                var gSum = 0.0
                var bSum = 0.0
                var k = 0
                while (k < ringSize) {
                    val sx = ringX[k]
                    val sy = ringY[k]
                    val ddx = (rx - sx).toDouble()
                    val ddy = (ry - sy).toDouble()
                    val wt = 1.0 / (ddx * ddx + ddy * ddy + 12.0)
                    wSum += wt
                    rSum += ringR[k] * wt
                    gSum += ringG[k] * wt
                    bSum += ringB[k] * wt
                    k += sampleStep
                }
                if (wSum <= 1e-6) continue
                val estR = (rSum / wSum).toFloat()
                val estG = (gSum / wSum).toFloat()
                val estB = (bSum / wSum).toFloat()

                // Subtle deterministic micro-texture from the opposing ring side so healed spots never look plastic
                val mirrorX = (lcx + (lcx - rx) * 1.45f).roundToInt().coerceIn(0, rw - 1)
                val mirrorY = (lcy + (lcy - ry) * 1.45f).roundToInt().coerceIn(0, rh - 1)
                val mDist = hypot((mirrorX - lcx).toFloat(), (mirrorY - lcy).toFloat())
                val texR: Float
                val texG: Float
                val texB: Float
                if (mDist >= innerR && Color.alpha(srcBuf[mirrorY * rw + mirrorX]) > 16) {
                    val mc = srcBuf[mirrorY * rw + mirrorX]
                    val nL = srcBuf[mirrorY * rw + max(0, mirrorX - 1)]
                    val nR = srcBuf[mirrorY * rw + min(rw - 1, mirrorX + 1)]
                    val nT = srcBuf[max(0, mirrorY - 1) * rw + mirrorX]
                    val nB = srcBuf[min(rh - 1, mirrorY + 1) * rw + mirrorX]
                    val avgR = (Color.red(nL) + Color.red(nR) + Color.red(nT) + Color.red(nB)) * 0.25f
                    val avgG = (Color.green(nL) + Color.green(nR) + Color.green(nT) + Color.green(nB)) * 0.25f
                    val avgB = (Color.blue(nL) + Color.blue(nR) + Color.blue(nT) + Color.blue(nB)) * 0.25f
                    texR = (Color.red(mc) - avgR) * 0.55f
                    texG = (Color.green(mc) - avgG) * 0.55f
                    texB = (Color.blue(mc) - avgB) * 0.55f
                } else {
                    texR = 0f; texG = 0f; texB = 0f
                }

                val origC = dstBuf[rowOff + rx]
                val oa = Color.alpha(origC)
                if (oa <= 16) continue
                val outR = (Color.red(origC) * (1f - blend) + (estR + texR) * blend).roundToInt().coerceIn(0, 255)
                val outG = (Color.green(origC) * (1f - blend) + (estG + texG) * blend).roundToInt().coerceIn(0, 255)
                val outB = (Color.blue(origC) * (1f - blend) + (estB + texB) * blend).roundToInt().coerceIn(0, 255)
                outBuf[rowOff + rx] = Color.argb(oa, outR, outG, outB)
            }
        }
        mutable.setPixels(outBuf, 0, rw, x0, y0, rw, rh)
        return mutable
    }

    /**
     * Photoshop-style Healing Brush dab:
     * Preserves source **texture & structure** while matching the destination area's **lighting & color**
     * via ring mean offset harmonization (prevents obvious lighting patches on skin, paper, or paint).
     */
    fun healingBrushDab(
        target: Bitmap,
        srcNormX: Float,
        srcNormY: Float,
        dstNormX: Float,
        dstNormY: Float,
        radiusNorm: Float = 0.045f,
        hardness: Float = 0.5f,
        opacity: Float = 1f,
        flow: Float = 1f,
        sourceSnapshot: Bitmap? = null,
        selection: com.example.engine.model.CanvasSelection? = null
    ): Bitmap {
        if (target.isRecycled) return target
        val w = target.width
        val h = target.height
        val mutable = if (target.isMutable && target.config == Bitmap.Config.ARGB_8888) {
            target
        } else {
            target.copy(Bitmap.Config.ARGB_8888, true)
        }
        val sampleBmp = sourceSnapshot?.takeIf { !it.isRecycled && it.width == w && it.height == h } ?: mutable

        val radPx = (radiusNorm * min(w, h)).coerceIn(2f, 220f)
        val rInt = radPx.toInt() + 1
        val cx = (dstNormX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val cy = (dstNormY.coerceIn(0f, 1f) * (h - 1)).toInt()
        val dxOff = ((srcNormX - dstNormX) * (w - 1)).toInt()
        val dyOff = ((srcNormY - dstNormY) * (h - 1)).toInt()

        val x0 = max(0, cx - rInt)
        val y0 = max(0, cy - rInt)
        val x1 = min(w - 1, cx + rInt)
        val y1 = min(h - 1, cy + rInt)
        val roiW = x1 - x0 + 1
        val roiH = y1 - y0 + 1
        if (roiW <= 2 || roiH <= 2) return mutable

        val dstBuf = IntArray(roiW * roiH)
        mutable.getPixels(dstBuf, 0, roiW, x0, y0, roiW, roiH)

        val sx0 = (x0 + dxOff).coerceIn(0, w - 1)
        val sy0 = (y0 + dyOff).coerceIn(0, h - 1)
        val sx1 = (x1 + dxOff).coerceIn(0, w - 1)
        val sy1 = (y1 + dyOff).coerceIn(0, h - 1)
        val srcRoiW = sx1 - sx0 + 1
        val srcRoiH = sy1 - sy0 + 1
        val srcBuf = IntArray(srcRoiW * srcRoiH)
        sampleBmp.getPixels(srcBuf, 0, srcRoiW, sx0, sy0, srcRoiW, srcRoiH)

        // Compute mean RGB along destination & source boundary rings for seamless lighting/tone transfer
        var dSumR = 0.0; var dSumG = 0.0; var dSumB = 0.0
        var sSumR = 0.0; var sSumG = 0.0; var sSumB = 0.0
        var ringCount = 0
        for (ry in 0 until roiH) {
            val y = y0 + ry
            val syRaw = y + dyOff
            if (syRaw !in 0 until h) continue
            val dy = (y - cy).toFloat()
            val sy = syRaw - sy0
            val srcRow = sy * srcRoiW
            val dstRow = ry * roiW
            for (rx in 0 until roiW) {
                val x = x0 + rx
                val dx = (x - cx).toFloat()
                val dist = sqrt(dx * dx + dy * dy) / radPx
                if (dist < 0.72f || dist > 1.0f) continue
                val sxRaw = x + dxOff
                if (sxRaw !in 0 until w) continue
                val sx = sxRaw - sx0
                val dc = dstBuf[dstRow + rx]
                val sc = srcBuf[srcRow + sx]
                if (Color.alpha(dc) <= 16 || Color.alpha(sc) <= 16) continue
                dSumR += Color.red(dc); dSumG += Color.green(dc); dSumB += Color.blue(dc)
                sSumR += Color.red(sc); sSumG += Color.green(sc); sSumB += Color.blue(sc)
                ringCount++
            }
        }
        val shiftR = if (ringCount >= 4) ((dSumR - sSumR) / ringCount).toFloat().coerceIn(-110f, 110f) else 0f
        val shiftG = if (ringCount >= 4) ((dSumG - sSumG) / ringCount).toFloat().coerceIn(-110f, 110f) else 0f
        val shiftB = if (ringCount >= 4) ((dSumB - sSumB) / ringCount).toFloat().coerceIn(-110f, 110f) else 0f

        val inner = hardness.coerceIn(0.05f, 0.96f) * 0.88f
        val maxAlpha = (opacity.coerceIn(0.05f, 1f) * flow.coerceIn(0.08f, 1f)).coerceIn(0.04f, 1f)
        val selMask = buildSelectionMask(selection, x0, y0, roiW, roiH, w, h)

        for (ry in 0 until roiH) {
            val y = y0 + ry
            val syRaw = y + dyOff
            if (syRaw !in 0 until h) continue
            val dy = (y - cy).toFloat()
            val dySq = dy * dy
            val sy = syRaw - sy0
            val srcRow = sy * srcRoiW
            val dstRow = ry * roiW
            for (rx in 0 until roiW) {
                val x = x0 + rx
                val dx = (x - cx).toFloat()
                val dist = sqrt(dx * dx + dySq) / radPx
                if (dist >= 1f) continue
                if (selMask != null && !selMask[dstRow + rx]) continue
                val sxRaw = x + dxOff
                if (sxRaw !in 0 until w) continue

                val falloff = if (dist <= inner) 1f else (1f - (dist - inner) / (1f - inner)).coerceIn(0f, 1f)
                // Smooth radial ramp prevents hard seam at perimeter while keeping center crisp
                val smoothFalloff = falloff * falloff * (3f - 2f * falloff)
                val brushA = smoothFalloff * maxAlpha

                val sx = sxRaw - sx0
                val srcC = srcBuf[srcRow + sx]
                val sa = (Color.alpha(srcC) / 255f) * brushA
                if (sa <= 0.004f) continue

                val dstC = dstBuf[dstRow + rx]
                val da = Color.alpha(dstC) / 255f
                // Premultiplied SrcOver keeps soft edges and transparency clean.
                val outA = sa + da * (1f - sa)
                if (outA <= 0.004f) continue

                // Bias source color shift smoothly so inner pixels adopt destination lighting
                val biasStrength = (1f - (dist * 0.25f)).coerceIn(0.65f, 1f)
                val sr = (Color.red(srcC) + shiftR * biasStrength).coerceIn(0f, 255f) / 255f
                val sg = (Color.green(srcC) + shiftG * biasStrength).coerceIn(0f, 255f) / 255f
                val sb = (Color.blue(srcC) + shiftB * biasStrength).coerceIn(0f, 255f) / 255f

                val dr = Color.red(dstC) / 255f
                val dg = Color.green(dstC) / 255f
                val db = Color.blue(dstC) / 255f

                val outR = (((sr * sa + dr * da * (1f - sa)) / outA) * 255f).roundToInt().coerceIn(0, 255)
                val outG = (((sg * sa + dg * da * (1f - sa)) / outA) * 255f).roundToInt().coerceIn(0, 255)
                val outB = (((sb * sa + db * da * (1f - sa)) / outA) * 255f).roundToInt().coerceIn(0, 255)

                dstBuf[dstRow + rx] = Color.argb((outA * 255f).roundToInt().coerceIn(0, 255), outR, outG, outB)
            }
        }
        mutable.setPixels(dstBuf, 0, roiW, x0, y0, roiW, roiH)
        return mutable
    }

    /**
     * Fast ROI-only feathered Clone Stamp dab with SrcOver alpha compositing.
     * Pass [sourceSnapshot] from stroke start to avoid copying newly painted pixels onto themselves.
     */
    fun cloneStampDab(
        target: Bitmap,
        srcNormX: Float,
        srcNormY: Float,
        dstNormX: Float,
        dstNormY: Float,
        radiusNorm: Float = 0.045f,
        hardness: Float = 0.55f,
        opacity: Float = 1f,
        flow: Float = 1f,
        sourceSnapshot: Bitmap? = null,
        selection: com.example.engine.model.CanvasSelection? = null
    ): Bitmap {
        if (target.isRecycled) return target
        val w = target.width
        val h = target.height
        val mutable = if (target.isMutable && target.config == Bitmap.Config.ARGB_8888) {
            target
        } else {
            target.copy(Bitmap.Config.ARGB_8888, true)
        }
        val sampleBmp = sourceSnapshot?.takeIf { !it.isRecycled && it.width == w && it.height == h } ?: mutable

        val radPx = (radiusNorm * min(w, h)).coerceIn(2f, 220f)
        val rInt = radPx.toInt() + 1
        val cx = (dstNormX.coerceIn(0f, 1f) * (w - 1)).toInt()
        val cy = (dstNormY.coerceIn(0f, 1f) * (h - 1)).toInt()
        val dxOff = ((srcNormX - dstNormX) * (w - 1)).toInt()
        val dyOff = ((srcNormY - dstNormY) * (h - 1)).toInt()

        val x0 = max(0, cx - rInt)
        val y0 = max(0, cy - rInt)
        val x1 = min(w - 1, cx + rInt)
        val y1 = min(h - 1, cy + rInt)
        val roiW = x1 - x0 + 1
        val roiH = y1 - y0 + 1
        if (roiW <= 0 || roiH <= 0) return mutable

        val dstBuf = IntArray(roiW * roiH)
        mutable.getPixels(dstBuf, 0, roiW, x0, y0, roiW, roiH)

        val sx0 = (x0 + dxOff).coerceIn(0, w - 1)
        val sy0 = (y0 + dyOff).coerceIn(0, h - 1)
        val sx1 = (x1 + dxOff).coerceIn(0, w - 1)
        val sy1 = (y1 + dyOff).coerceIn(0, h - 1)
        val srcRoiW = sx1 - sx0 + 1
        val srcRoiH = sy1 - sy0 + 1
        val srcBuf = IntArray(srcRoiW * srcRoiH)
        sampleBmp.getPixels(srcBuf, 0, srcRoiW, sx0, sy0, srcRoiW, srcRoiH)

        val inner = hardness.coerceIn(0.05f, 0.98f) * 0.9f
        val maxAlpha = (opacity.coerceIn(0.05f, 1f) * flow.coerceIn(0.08f, 1f)).coerceIn(0.04f, 1f)
        val selMask = buildSelectionMask(selection, x0, y0, roiW, roiH, w, h)

        for (ry in 0 until roiH) {
            val y = y0 + ry
            val syRaw = y + dyOff
            if (syRaw !in 0 until h) continue
            val dy = (y - cy).toFloat()
            val dySq = dy * dy
            val sy = syRaw - sy0
            val srcRow = sy * srcRoiW
            val dstRow = ry * roiW
            for (rx in 0 until roiW) {
                val x = x0 + rx
                val dx = (x - cx).toFloat()
                val dist = sqrt(dx * dx + dySq) / radPx
                if (dist >= 1f) continue
                if (selMask != null && !selMask[dstRow + rx]) continue
                val sxRaw = x + dxOff
                if (sxRaw !in 0 until w) continue

                val falloff = if (dist <= inner) 1f else (1f - (dist - inner) / (1f - inner)).coerceIn(0f, 1f)
                val brushA = falloff * maxAlpha

                val sx = sxRaw - sx0
                val srcC = srcBuf[srcRow + sx]
                val sa = (Color.alpha(srcC) / 255f) * brushA
                if (sa <= 0.004f) continue

                val dstC = dstBuf[dstRow + rx]
                val da = Color.alpha(dstC) / 255f
                val outA = sa + da * (1f - sa)
                if (outA <= 0.004f) continue

                val sr = Color.red(srcC) / 255f
                val sg = Color.green(srcC) / 255f
                val sb = Color.blue(srcC) / 255f
                val dr = Color.red(dstC) / 255f
                val dg = Color.green(dstC) / 255f
                val db = Color.blue(dstC) / 255f

                val outR = (sr * sa + dr * da * (1f - sa)) / outA
                val outG = (sg * sa + dg * da * (1f - sa)) / outA
                val outB = (sb * sa + db * da * (1f - sa)) / outA

                dstBuf[dstRow + rx] = Color.argb(
                    (outA * 255f).toInt().coerceIn(0, 255),
                    (outR * 255f).toInt().coerceIn(0, 255),
                    (outG * 255f).toInt().coerceIn(0, 255),
                    (outB * 255f).toInt().coerceIn(0, 255)
                )
            }
        }
        mutable.setPixels(dstBuf, 0, roiW, x0, y0, roiW, roiH)
        return mutable
    }

    /** Builds a per-pixel selection mask for a dab ROI; null means no clipping needed. */
    private fun buildSelectionMask(
        selection: com.example.engine.model.CanvasSelection?,
        x0: Int,
        y0: Int,
        rw: Int,
        rh: Int,
        w: Int,
        h: Int
    ): BooleanArray? {
        if (selection == null) return null
        if (selection.shape == com.example.engine.model.SelectionShape.ALL && !selection.inverted) return null
        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        val arr = BooleanArray(rw * rh)
        for (py in 0 until rh) {
            val ny = (y0 + py + 0.5f) * invH
            val row = py * rw
            for (px in 0 until rw) {
                arr[row + px] = SelectionEngine.contains(selection, (x0 + px + 0.5f) * invW, ny, w, h)
            }
        }
        return arr
    }

    private fun featherMaskBox(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val hPass = FloatArray(w * h)
        val out = FloatArray(w * h)
        val inv = 1f / (2 * radius + 1)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) s += src[rowOff + (x + k).coerceIn(0, w - 1)]
                hPass[rowOff + x] = s * inv
            }
        }
        for (y in 0 until h) {
            val dstRow = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) s += hPass[(y + k).coerceIn(0, h - 1) * w + x]
                out[dstRow + x] = s * inv
            }
        }
        return out
    }
}
