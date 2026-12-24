package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Tier-1 offline Retouch engine for Hapus Objek (neighbor-aware inpainting) and Clone Stamp.
 *
 * Neighbor-aware inpainting pipeline:
 * 1. Continuous segment-aware mask rasterization (bridges fast swipes within a stroke).
 * 2. Outer perimeter ring analysis combining the selected layer's own untouched pixels
 *    plus optional [contextReference] (visible layers behind/beside the selected layer).
 * 3. Structure-tensor analysis on the surrounding ring to detect dominant line/edge
 *    direction (e.g., comic gutters, wall edges, shading bands) and coherence.
 * 4. Anisotropic 16-ray boundary seeding weighted by proximity (1/d²) and tangent
 *    alignment so edges & gradients continue cleanly across the removed area.
 * 5. 48-pass harmonic Laplace/Poisson relaxation strictly clamped to untouched neighbors,
 *    followed by feathered alpha-aware seam blending.
 */
object PatchRemoveEngine {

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
        val sampleCount: Int
    ) {
        val isDirectional: Boolean get() = coherence >= 0.28f && sampleCount >= 16
        val summaryLabel: String
            get() = when {
                isDirectional -> "selaras arah garis"
                sampleCount > 0 -> "selaras warna sekitar"
                else -> "bersih"
            }
    }

    data class RemoveOutput(
        val bitmap: Bitmap,
        val analysis: NeighborAnalysis
    )

    fun removeMaskedRegion(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        featherPx: Int = 6,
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
        featherPx: Int = 6,
        contextReference: Bitmap? = null
    ): RemoveOutput {
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (maskPointsNorm.isEmpty() || source.isRecycled) return RemoveOutput(source, emptyAnalysis)
        val w = source.width
        val h = source.height
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)

        val mask = FloatArray(w * h)
        val radPx = (brushRadiusNorm * min(w, h)).coerceIn(8f, 110f)
        val radSq = radPx * radPx
        val maxLinkDistNorm = max(0.06f, brushRadiusNorm * 2.4f)

        var minX = w
        var minY = h
        var maxX = 0
        var maxY = 0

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
                        mask[rowOff + x] = 1f
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
        }

        // Rasterize dense points + bridge consecutive points within the same stroke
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
        if (minX > maxX || minY > maxY) return RemoveOutput(mutable, emptyAnalysis)

        val effectiveFeather = max(featherPx, (radPx * 0.22f).toInt()).coerceIn(3, 14)
        val pad = max(28, max((radPx * 0.9f).toInt(), effectiveFeather * 3 + 18))
        val rx0 = max(0, minX - pad)
        val ry0 = max(0, minY - pad)
        val rx1 = min(w - 1, maxX + pad)
        val ry1 = min(h - 1, maxY + pad)
        val rw = rx1 - rx0 + 1
        val rh = ry1 - ry0 + 1
        val roiSize = rw * rh

        // Optional scaled composite of other visible layers for neighborhood context on sparse/transparent layers
        val ctxScaled: Bitmap? = contextReference
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { if (it.width == w && it.height == h) it else Bitmap.createScaledBitmap(it, w, h, true) }
        val ctxPixels = if (ctxScaled != null) {
            IntArray(roiSize).also { ctxScaled.getPixels(it, 0, rw, rx0, ry0, rw, rh) }
        } else null
        if (ctxScaled != null && ctxScaled !== contextReference) {
            ctxScaled.recycle()
        }

        val roiMask = FloatArray(roiSize)
        val synthR = FloatArray(roiSize)
        val synthG = FloatArray(roiSize)
        val synthB = FloatArray(roiSize)
        val synthA = FloatArray(roiSize)
        val validDonor = BooleanArray(roiSize)
        val sourceOwnAlpha = FloatArray(roiSize)

        var fallbackR = 0f
        var fallbackG = 0f
        var fallbackB = 0f
        var fallbackA = 0f
        var fallbackOwnA = 0f
        var fallbackCount = 0
        var ownDonorCount = 0

        for (y in 0 until rh) {
            val srcRow = (ry0 + y) * w + rx0
            val dstRow = y * rw
            for (x in 0 until rw) {
                val idx = dstRow + x
                val c = pixels[srcRow + x]
                val oa = Color.alpha(c) / 255f
                val or = Color.red(c) / 255f
                val og = Color.green(c) / 255f
                val ob = Color.blue(c) / 255f
                val m = mask[srcRow + x]

                roiMask[idx] = m
                sourceOwnAlpha[idx] = oa

                // Prefer the selected layer's own pixel; fall back to visible layers behind it for context
                if (oa > 0.06f) {
                    synthR[idx] = or
                    synthG[idx] = og
                    synthB[idx] = ob
                    synthA[idx] = oa
                    if (m <= 0.01f) {
                        validDonor[idx] = true
                        fallbackR += or
                        fallbackG += og
                        fallbackB += ob
                        fallbackA += oa
                        fallbackOwnA += oa
                        fallbackCount++
                        ownDonorCount++
                    }
                } else if (ctxPixels != null) {
                    val cc = ctxPixels[idx]
                    val ca = Color.alpha(cc) / 255f
                    synthR[idx] = Color.red(cc) / 255f
                    synthG[idx] = Color.green(cc) / 255f
                    synthB[idx] = Color.blue(cc) / 255f
                    synthA[idx] = ca
                    if (m <= 0.01f && ca > 0.06f) {
                        validDonor[idx] = true
                        fallbackR += synthR[idx]
                        fallbackG += synthG[idx]
                        fallbackB += synthB[idx]
                        fallbackA += ca
                        fallbackCount++
                    }
                } else {
                    synthR[idx] = or
                    synthG[idx] = og
                    synthB[idx] = ob
                    synthA[idx] = oa
                }
            }
        }

        // Purely transparent area with no surrounding pixels on selected layer OR behind it
        if (fallbackCount == 0) {
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    if (roiMask[dstOff + x] > 0.5f) {
                        pixels[rowOff + x] = Color.TRANSPARENT
                    }
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, emptyAnalysis)
        }

        // On an overlay cutout layer where the layer's own surroundings are mostly empty,
        // erase cleanly to transparent (reveal the background layer smoothly) when >90% empty
        if (ownDonorCount == 0 && ctxPixels != null) {
            val softErase = featherMask2Pass(roiMask, rw, rh, effectiveFeather)
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    val i = dstOff + x
                    val t = softErase[i].coerceIn(0f, 1f)
                    if (t <= 0.01f) continue
                    val orig = pixels[rowOff + x]
                    val na = (Color.alpha(orig) * (1f - t)).toInt().coerceIn(0, 255)
                    pixels[rowOff + x] = if (na <= 1) Color.TRANSPARENT else Color.argb(na, Color.red(orig), Color.green(orig), Color.blue(orig))
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0))
        }

        fallbackR /= fallbackCount
        fallbackG /= fallbackCount
        fallbackB /= fallbackCount
        fallbackA /= fallbackCount
        val targetLayerAlpha = if (ownDonorCount > 0) (fallbackOwnA / ownDonorCount).coerceIn(0f, 1f) else fallbackA

        // Analyze surrounding neighbor ring structure (Sobel gradients -> dominant tangent & coherence)
        val analysis = analyzeNeighborRing(
            synthR = synthR,
            synthG = synthG,
            synthB = synthB,
            validDonor = validDonor,
            roiMask = roiMask,
            rw = rw,
            rh = rh,
            meanR = fallbackR,
            meanG = fallbackG,
            meanB = fallbackB,
            sampleCount = fallbackCount
        )

        // 16 radial rays (every 22.5°) weighted by proximity AND alignment with surrounding edge tangent
        val rayCount = 16
        val angleStep = (2.0 * Math.PI / rayCount).toFloat()
        val cosDirs = FloatArray(rayCount) { cos(it * angleStep) }
        val sinDirs = FloatArray(rayCount) { sin(it * angleStep) }
        val dirAlignWeights = FloatArray(rayCount) { d ->
            if (!analysis.isDirectional) {
                1f
            } else {
                val dot = abs(cosDirs[d] * analysis.tangentX + sinDirs[d] * analysis.tangentY)
                // Strongly favor rays running parallel to surrounding edges/lines/gradients
                1f + analysis.coherence * 5.0f * (dot * dot)
            }
        }
        val maxRaySteps = max(rw, rh)

        val initR = synthR.copyOf()
        val initG = synthG.copyOf()
        val initB = synthB.copyOf()
        val initA = synthA.copyOf()

        for (y in 0 until rh) {
            val rowOff = y * rw
            for (x in 0 until rw) {
                val i = rowOff + x
                if (roiMask[i] < 0.5f) continue
                var accR = 0f
                var accG = 0f
                var accB = 0f
                var accA = 0f
                var accW = 0f
                for (dir in 0 until rayCount) {
                    val dx = cosDirs[dir]
                    val dy = sinDirs[dir]
                    val alignW = dirAlignWeights[dir]
                    for (step in 1 until maxRaySteps) {
                        val sx = (x + dx * step).toInt()
                        val sy = (y + dy * step).toInt()
                        if (sx !in 0 until rw || sy !in 0 until rh) break
                        val si = sy * rw + sx
                        if (validDonor[si]) {
                            val distSq = (step * step).toFloat()
                            val sa = synthA[si]
                            val wt = (alignW * sa) / distSq
                            accR += synthR[si] * wt
                            accG += synthG[si] * wt
                            accB += synthB[si] * wt
                            accA += sa * (alignW / distSq)
                            accW += wt
                            break
                        }
                    }
                }
                if (accW > 0f) {
                    // Gently pull extreme ray outliers slightly toward the local ring tone
                    val blendTone = if (analysis.isDirectional) 0.04f else 0.08f
                    initR[i] = ((accR / accW) * (1f - blendTone) + fallbackR * blendTone).coerceIn(0f, 1f)
                    initG[i] = ((accG / accW) * (1f - blendTone) + fallbackG * blendTone).coerceIn(0f, 1f)
                    initB[i] = ((accB / accW) * (1f - blendTone) + fallbackB * blendTone).coerceIn(0f, 1f)
                    initA[i] = (targetLayerAlpha * 0.25f + (accA / accW) * 0.75f).coerceIn(0f, 1f)
                } else {
                    initR[i] = fallbackR
                    initG[i] = fallbackG
                    initB[i] = fallbackB
                    initA[i] = targetLayerAlpha
                }
            }
        }
        System.arraycopy(initR, 0, synthR, 0, roiSize)
        System.arraycopy(initG, 0, synthG, 0, roiSize)
        System.arraycopy(initB, 0, synthB, 0, roiSize)
        System.arraycopy(initA, 0, synthA, 0, roiSize)

        // Anisotropic Jacobi Laplace relaxation (48 passes): smooths along detected edges
        // while keeping cross-edge transitions crisp so surrounding lines stay aligned!
        val tmpR = synthR.copyOf()
        val tmpG = synthG.copyOf()
        val tmpB = synthB.copyOf()
        val tmpA = synthA.copyOf()
        val wH = if (analysis.isDirectional) 0.25f + analysis.coherence * 0.16f * (abs(analysis.tangentX) - abs(analysis.tangentY)) else 0.25f
        val horizW = wH.coerceIn(0.12f, 0.38f)
        val vertW = 0.5f - horizW

        repeat(48) {
            for (y in 1 until rh - 1) {
                val rowOff = y * rw
                for (x in 1 until rw - 1) {
                    val i = rowOff + x
                    if (roiMask[i] < 0.05f) continue
                    tmpR[i] = horizW * (synthR[i - 1] + synthR[i + 1]) + vertW * (synthR[i - rw] + synthR[i + rw])
                    tmpG[i] = horizW * (synthG[i - 1] + synthG[i + 1]) + vertW * (synthG[i - rw] + synthG[i + rw])
                    tmpB[i] = horizW * (synthB[i - 1] + synthB[i + 1]) + vertW * (synthB[i - rw] + synthB[i + rw])
                    tmpA[i] = horizW * (synthA[i - 1] + synthA[i + 1]) + vertW * (synthA[i - rw] + synthA[i + rw])
                }
            }
            System.arraycopy(tmpR, 0, synthR, 0, roiSize)
            System.arraycopy(tmpG, 0, synthG, 0, roiSize)
            System.arraycopy(tmpB, 0, synthB, 0, roiSize)
            System.arraycopy(tmpA, 0, synthA, 0, roiSize)
        }

        val soft = featherMask2Pass(roiMask, rw, rh, effectiveFeather)

        for (y in 0 until rh) {
            val rowOff = (ry0 + y) * w + rx0
            val dstOff = y * rw
            for (x in 0 until rw) {
                val i = dstOff + x
                val t = soft[i].coerceIn(0f, 1f)
                if (t <= 0.01f) continue
                val orig = pixels[rowOff + x]
                val oa = sourceOwnAlpha[i]
                val or = Color.red(orig) / 255f
                val og = Color.green(orig) / 255f
                val ob = Color.blue(orig) / 255f

                val desiredA = if (ownDonorCount < fallbackCount / 4 && oa > 0.06f) {
                    // Sparse foreground layer: match own alpha so we stay clean on this layer
                    oa
                } else {
                    synthA[i]
                }
                val na = (oa + (desiredA - oa) * t).coerceIn(0f, 1f)
                val nr = (or + (synthR[i] - or) * t).coerceIn(0f, 1f)
                val ng = (og + (synthG[i] - og) * t).coerceIn(0f, 1f)
                val nb = (ob + (synthB[i] - ob) * t).coerceIn(0f, 1f)

                pixels[rowOff + x] = Color.argb(
                    (na * 255f).toInt().coerceIn(0, 255),
                    (nr * 255f).toInt().coerceIn(0, 255),
                    (ng * 255f).toInt().coerceIn(0, 255),
                    (nb * 255f).toInt().coerceIn(0, 255)
                )
            }
        }
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        return RemoveOutput(mutable, analysis)
    }

    /**
     * Computes the structure tensor on untouched pixels immediately surrounding the hole
     * to determine the dominant edge/line tangent and directional coherence.
     */
    private fun analyzeNeighborRing(
        synthR: FloatArray,
        synthG: FloatArray,
        synthB: FloatArray,
        validDonor: BooleanArray,
        roiMask: FloatArray,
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
                if (!validDonor[i] || roiMask[i] > 0.05f) continue
                // Skip pixels whose immediate 3x3 touches the hole to keep gradients uncorrupted
                if (roiMask[i - 1] > 0.05f || roiMask[i + 1] > 0.05f || roiMask[i - rw] > 0.05f || roiMask[i + rw] > 0.05f) continue
                val lL = 0.299f * synthR[i - 1] + 0.587f * synthG[i - 1] + 0.114f * synthB[i - 1]
                val lR = 0.299f * synthR[i + 1] + 0.587f * synthG[i + 1] + 0.114f * synthB[i + 1]
                val lT = 0.299f * synthR[i - rw] + 0.587f * synthG[i - rw] + 0.114f * synthB[i - rw]
                val lB = 0.299f * synthR[i + rw] + 0.587f * synthG[i + rw] + 0.114f * synthB[i + rw]
                val gx = (lR - lL).toDouble()
                val gy = (lB - lT).toDouble()
                val magSq = gx * gx + gy * gy
                if (magSq < 0.0008) continue
                jxx += gx * gx
                jyy += gy * gy
                jxy += gx * gy
                samples++
            }
        }

        if (samples < 12) {
            return NeighborAnalysis(1f, 0f, 0f, meanR, meanG, meanB, sampleCount)
        }

        val trace = jxx + jyy
        val diff = jxx - jyy
        val root = sqrt(diff * diff + 4.0 * jxy * jxy)
        val lambda1 = 0.5 * (trace + root)
        val lambda2 = 0.5 * (trace - root)
        val coherence = if (lambda1 + lambda2 > 1e-6) {
            ((lambda1 - lambda2) / (lambda1 + lambda2)).toFloat().coerceIn(0f, 1f)
        } else 0f

        // Principal gradient angle -> rotate by 90° to obtain edge tangent direction
        val gradAngle = 0.5 * atan2(2.0 * jxy, diff)
        val tx = (-sin(gradAngle)).toFloat()
        val ty = cos(gradAngle).toFloat()

        return NeighborAnalysis(
            tangentX = tx,
            tangentY = ty,
            coherence = coherence,
            meanR = meanR,
            meanG = meanG,
            meanB = meanB,
            sampleCount = sampleCount
        )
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
        sourceSnapshot: Bitmap? = null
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

        val radPx = (radiusNorm * min(w, h)).coerceIn(6f, 110f)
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

        // Read matching source patch ROI (clamped inside bounds)
        val sx0 = (x0 + dxOff).coerceIn(0, w - 1)
        val sy0 = (y0 + dyOff).coerceIn(0, h - 1)
        val sx1 = (x1 + dxOff).coerceIn(0, w - 1)
        val sy1 = (y1 + dyOff).coerceIn(0, h - 1)
        val srcRoiW = sx1 - sx0 + 1
        val srcRoiH = sy1 - sy0 + 1
        val srcBuf = IntArray(srcRoiW * srcRoiH)
        sampleBmp.getPixels(srcBuf, 0, srcRoiW, sx0, sy0, srcRoiW, srcRoiH)

        val inner = hardness.coerceIn(0.05f, 0.98f) * 0.9f
        val maxAlpha = opacity.coerceIn(0.05f, 1f)

        for (ry in 0 until roiH) {
            val y = y0 + ry
            val dy = (y - cy).toFloat()
            val dySq = dy * dy
            val sy = (y + dyOff).coerceIn(sy0, sy1) - sy0
            val srcRow = sy * srcRoiW
            val dstRow = ry * roiW
            for (rx in 0 until roiW) {
                val x = x0 + rx
                val dx = (x - cx).toFloat()
                val dist = sqrt(dx * dx + dySq) / radPx
                if (dist >= 1f) continue

                val falloff = if (dist <= inner) 1f else (1f - (dist - inner) / (1f - inner)).coerceIn(0f, 1f)
                val brushA = falloff * maxAlpha

                val sx = (x + dxOff).coerceIn(sx0, sx1) - sx0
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

    private fun featherMask2Pass(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val hPass = FloatArray(w * h)
        val out = FloatArray(w * h)
        val inv = 1f / (2 * radius + 1)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) {
                    val sx = (x + k).coerceIn(0, w - 1)
                    s += src[rowOff + sx]
                }
                hPass[rowOff + x] = s * inv
            }
        }
        for (y in 0 until h) {
            val dstRow = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) {
                    val sy = (y + k).coerceIn(0, h - 1)
                    s += hPass[sy * w + x]
                }
                out[dstRow + x] = s * inv
            }
        }
        return out
    }
}
