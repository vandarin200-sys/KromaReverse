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
 * Tier-1 offline Retouch engine for Hapus Objek (Exemplar-Based / Criminisi Inpainting)
 * and Clone Stamp.
 *
 * Why Exemplar-Based Inpainting instead of Laplace/Poisson blur:
 * - Laplace/Jacobi smoothing averages opposite sides of a hole, smearing dark comic artwork
 *   into white gutters as a blurry fog.
 * - Exemplar-Based Inpainting copies REAL untouched pixel patches from the clean perimeter
 *   around the hole, prioritizing strong edges (isophotes) first so straight panel borders,
 *   outlines, wood textures, and pure white gutters remain razor-sharp and seamless.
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
                isDirectional -> "selaras tepi & tekstur"
                sampleCount > 0 -> "selaras pola sekitar"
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
    ): RemoveOutput {
        val emptyAnalysis = NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0)
        if (maskPointsNorm.isEmpty() || source.isRecycled) return RemoveOutput(source, emptyAnalysis)
        val w = source.width
        val h = source.height
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)

        val mask = BooleanArray(w * h)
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
                        mask[rowOff + x] = true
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

        val holeW = maxX - minX + 1
        val holeH = maxY - minY + 1
        val pad = max(36, min(96, max(holeW, holeH) / 2 + 22))
        val rx0 = max(0, minX - pad)
        val ry0 = max(0, minY - pad)
        val rx1 = min(w - 1, maxX + pad)
        val ry1 = min(h - 1, maxY + pad)
        val rw = rx1 - rx0 + 1
        val rh = ry1 - ry0 + 1
        val roiSize = rw * rh

        // Optional scaled composite of other visible layers for neighborhood context on sparse layers
        val ctxScaled: Bitmap? = contextReference
            ?.takeIf { !it.isRecycled && it.width > 0 && it.height > 0 }
            ?.let { if (it.width == w && it.height == h) it else Bitmap.createScaledBitmap(it, w, h, true) }
        val ctxPixels = if (ctxScaled != null) {
            IntArray(roiSize).also { ctxScaled.getPixels(it, 0, rw, rx0, ry0, rw, rh) }
        } else null
        if (ctxScaled != null && ctxScaled !== contextReference) {
            ctxScaled.recycle()
        }

        // Work arrays (keep original mask separately to know which pixels we actually overwrite)
        val origHole = BooleanArray(roiSize)
        val filled = BooleanArray(roiSize) // true = untouched valid donor OR already filled pixel
        val originalUntouched = BooleanArray(roiSize) // true ONLY for clean original pixels outside hole
        val conf = FloatArray(roiSize)
        val colR = IntArray(roiSize)
        val colG = IntArray(roiSize)
        val colB = IntArray(roiSize)
        val colA = IntArray(roiSize)
        val ownAlpha = IntArray(roiSize)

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
                val inHole = mask[srcRow + x]

                origHole[i] = inHole
                ownAlpha[i] = oa

                if (inHole) {
                    colR[i] = or
                    colG[i] = og
                    colB[i] = ob
                    colA[i] = oa
                    filled[i] = false
                    conf[i] = 0f
                } else if (oa > 16) {
                    colR[i] = or
                    colG[i] = og
                    colB[i] = ob
                    colA[i] = oa
                    filled[i] = true
                    originalUntouched[i] = true
                    conf[i] = 1f
                    fallbackR += or
                    fallbackG += og
                    fallbackB += ob
                    fallbackA += oa
                    fallbackCount++
                    ownDonorCount++
                } else if (ctxPixels != null && Color.alpha(ctxPixels[i]) > 16) {
                    val cc = ctxPixels[i]
                    colR[i] = Color.red(cc)
                    colG[i] = Color.green(cc)
                    colB[i] = Color.blue(cc)
                    colA[i] = Color.alpha(cc)
                    filled[i] = true
                    originalUntouched[i] = true
                    conf[i] = 0.85f
                    fallbackR += colR[i]
                    fallbackG += colG[i]
                    fallbackB += colB[i]
                    fallbackA += colA[i]
                    fallbackCount++
                } else {
                    colR[i] = or
                    colG[i] = og
                    colB[i] = ob
                    colA[i] = oa
                    filled[i] = false
                    conf[i] = 0f
                }
            }
        }

        // Completely transparent area with zero surrounding pixels -> erase cleanly to transparent
        if (fallbackCount == 0) {
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    if (origHole[dstOff + x]) pixels[rowOff + x] = Color.TRANSPARENT
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, emptyAnalysis)
        }

        // Sparse overlay cutout layer whose own surroundings are empty -> erase cleanly to reveal layer below
        if (ownDonorCount == 0 && ctxPixels != null) {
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
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, NeighborAnalysis(1f, 0f, 0f, 0f, 0f, 0f, 0))
        }

        val meanR = (fallbackR.toFloat() / fallbackCount) / 255f
        val meanG = (fallbackG.toFloat() / fallbackCount) / 255f
        val meanB = (fallbackB.toFloat() / fallbackCount) / 255f

        val analysis = analyzeNeighborRing(
            colR = colR,
            colG = colG,
            colB = colB,
            originalUntouched = originalUntouched,
            origHole = origHole,
            rw = rw,
            rh = rh,
            meanR = meanR,
            meanG = meanG,
            meanB = meanB,
            sampleCount = fallbackCount
        )

        // Adaptive patch radius (7x7 for crisp comic edges & fine textures; 9x9 for huge holes)
        val patchHalf = when {
            max(holeW, holeH) >= 130 -> 4
            else -> 3
        }
        val patchStride = max(2, patchHalf - 1) // 2..3px overlap steps for crisp texture & fast speed

        // Slightly expand the forbidden zone around the original hole so donor patches NEVER pull
        // stray dark watermark outlines right along the painted mask rim!
        val safeDonorMask = BooleanArray(roiSize)
        val guardR = 2
        for (y in 0 until rh) {
            val rowOff = y * rw
            for (x in 0 until rw) {
                if (!origHole[rowOff + x]) continue
                val y0 = max(0, y - guardR)
                val y1 = min(rh - 1, y + guardR)
                val x0 = max(0, x - guardR)
                val x1 = min(rw - 1, x + guardR)
                for (yy in y0..y1) {
                    val rr = yy * rw
                    for (xx in x0..x1) safeDonorMask[rr + xx] = true
                }
            }
        }

        // Build clean list of candidate donor patch centers (strictly outside safeDonorMask)
        val rawCandidates = ArrayList<Int>()
        val candStep = when {
            roiSize > 90_000 -> 3
            roiSize > 28_000 -> 2
            else -> 1
        }
        for (y in patchHalf until rh - patchHalf step candStep) {
            for (x in patchHalf until rw - patchHalf step candStep) {
                if (safeDonorMask[y * rw + x]) continue
                var allClean = true
                var py = y - patchHalf
                while (py <= y + patchHalf && allClean) {
                    val rr = py * rw
                    var px = x - patchHalf
                    while (px <= x + patchHalf) {
                        val idx = rr + px
                        if (safeDonorMask[idx] || !originalUntouched[idx]) {
                            allClean = false
                            break
                        }
                        px += 2
                    }
                    py += 2
                }
                if (allClean) {
                    // Check corners/exact borders too so no watermark pixel sneaks into the donor patch
                    val topOk = !safeDonorMask[(y - patchHalf) * rw + (x - patchHalf)] && !safeDonorMask[(y - patchHalf) * rw + (x + patchHalf)]
                    val botOk = !safeDonorMask[(y + patchHalf) * rw + (x - patchHalf)] && !safeDonorMask[(y + patchHalf) * rw + (x + patchHalf)]
                    if (topOk && botOk) {
                        rawCandidates.add(y * rw + x)
                    }
                }
            }
        }

        // Fallback if mask was painted extremely close to the ROI edge: relax guardR to 0
        if (rawCandidates.isEmpty()) {
            for (y in patchHalf until rh - patchHalf step max(1, candStep)) {
                for (x in patchHalf until rw - patchHalf step max(1, candStep)) {
                    var allClean = true
                    var py = y - patchHalf
                    while (py <= y + patchHalf && allClean) {
                        val rr = py * rw
                        var px = x - patchHalf
                        while (px <= x + patchHalf) {
                            if (!originalUntouched[rr + px]) {
                                allClean = false
                                break
                            }
                            px++
                        }
                        py++
                    }
                    if (allClean) rawCandidates.add(y * rw + x)
                }
            }
        }

        // Cap candidate pool evenly if ROI is huge so processing stays fast & snappy
        val maxCandidates = 950
        val candidates: IntArray = if (rawCandidates.size > maxCandidates) {
            val step = rawCandidates.size.toFloat() / maxCandidates.toFloat()
            IntArray(maxCandidates) { k -> rawCandidates[(k * step).toInt().coerceIn(0, rawCandidates.lastIndex)] }
        } else {
            rawCandidates.toIntArray()
        }

        if (candidates.isEmpty()) {
            // Tiny solid fallback if literally no full untouched patch exists (rare extreme corner case)
            val fr = (meanR * 255f).toInt().coerceIn(0, 255)
            val fg = (meanG * 255f).toInt().coerceIn(0, 255)
            val fb = (meanB * 255f).toInt().coerceIn(0, 255)
            val fa = (fallbackA.toFloat() / fallbackCount).toInt().coerceIn(0, 255)
            for (y in 0 until rh) {
                val rowOff = (ry0 + y) * w + rx0
                val dstOff = y * rw
                for (x in 0 until rw) {
                    if (origHole[dstOff + x]) pixels[rowOff + x] = Color.argb(fa, fr, fg, fb)
                }
            }
            mutable.setPixels(pixels, 0, w, 0, 0, w, h)
            return RemoveOutput(mutable, analysis)
        }

        val candX = IntArray(candidates.size) { candidates[it] % rw }
        val candY = IntArray(candidates.size) { candidates[it] / rw }

        // Precompute relative offsets inside the patch window (store in compact parallel arrays)
        val patchCount = (2 * patchHalf + 1) * (2 * patchHalf + 1)
        val offX = IntArray(patchCount)
        val offY = IntArray(patchCount)
        val offIdx = IntArray(patchCount)
        run {
            var k = 0
            for (dy in -patchHalf..patchHalf) {
                for (dx in -patchHalf..patchHalf) {
                    offX[k] = dx
                    offY[k] = dy
                    offIdx[k] = dy * rw + dx
                    k++
                }
            }
        }

        // Reusable scratch arrays for known pixels of current target patch (zero GC inside loop)
        val knownOffIdx = IntArray(patchCount)
        val knownR = IntArray(patchCount)
        val knownG = IntArray(patchCount)
        val knownB = IntArray(patchCount)

        // Track remaining unfilled pixels strictly inside the original hole
        var remaining = 0
        for (i in 0 until roiSize) {
            if (origHole[i] && !filled[i]) remaining++
        }

        val maxIterations = remaining + 16
        var iter = 0

        // Criminisi Exemplar-Based Onion-Peel Loop:
        // Pick the highest-priority boundary pixel (strong edge/isophote × high confidence),
        // find its best exact-matching clean neighbor patch (with slight spatial proximity bias),
        // and copy REAL pixels directly into the hole -> ZERO blurry fog!
        while (remaining > 0 && iter < maxIterations) {
            iter++

            var bestP = -1
            var bestPX = 0
            var bestPY = 0
            var bestPriority = -1f

            val scanStep = if (remaining > 4000) patchStride else 1
            var y = 1
            while (y < rh - 1) {
                val rowOff = y * rw
                var x = 1
                while (x < rw - 1) {
                    val i = rowOff + x
                    if (!filled[i] && origHole[i]) {
                        // Boundary pixel = unfilled pixel touching at least one filled neighbor
                        val nL = filled[i - 1]
                        val nR = filled[i + 1]
                        val nT = filled[i - rw]
                        val nB = filled[i + rw]
                        if (nL || nR || nT || nB) {
                            // Normal vector pointing out of the hole toward known region
                            val nx = (if (nR) 1f else 0f) - (if (nL) 1f else 0f)
                            val ny = (if (nB) 1f else 0f) - (if (nT) 1f else 0f)
                            val nLen = hypot(nx, ny).coerceAtLeast(1e-4f)
                            val unx = nx / nLen
                            val uny = ny / nLen

                            // Confidence C(p): average confidence of known pixels in patch
                            var cSum = 0f
                            var kCnt = 0
                            // Also compute strongest known luminance gradient (isophote) near p
                            var maxGradX = 0f
                            var maxGradY = 0f
                            var maxGradMagSq = 0f
                            for (k in 0 until patchCount step 2) {
                                val tx = x + offX[k]
                                val ty = y + offY[k]
                                if (tx !in 1 until rw - 1 || ty !in 1 until rh - 1) continue
                                val ti = ty * rw + tx
                                if (filled[ti]) {
                                    cSum += conf[ti]
                                    kCnt++
                                    if (filled[ti - 1] && filled[ti + 1] && filled[ti - rw] && filled[ti + rw]) {
                                        val lumL = 0.299f * colR[ti - 1] + 0.587f * colG[ti - 1] + 0.114f * colB[ti - 1]
                                        val lumR = 0.299f * colR[ti + 1] + 0.587f * colG[ti + 1] + 0.114f * colB[ti + 1]
                                        val lumT = 0.299f * colR[ti - rw] + 0.587f * colG[ti - rw] + 0.114f * colB[ti - rw]
                                        val lumB = 0.299f * colR[ti + rw] + 0.587f * colG[ti + rw] + 0.114f * colB[ti + rw]
                                        val gx = (lumR - lumL) * 0.5f
                                        val gy = (lumB - lumT) * 0.5f
                                        val magSq = gx * gx + gy * gy
                                        if (magSq > maxGradMagSq) {
                                            maxGradMagSq = magSq
                                            maxGradX = gx
                                            maxGradY = gy
                                        }
                                    }
                                }
                            }
                            val cVal = if (kCnt > 0) cSum / (patchCount * 0.5f) else 0f
                            // Isophote vector = gradient rotated 90° (-gy, gx), normalized to [0..1]
                            val isoDot = abs((-maxGradY) * unx + maxGradX * uny) / 128f
                            val dataVal = isoDot.coerceIn(0f, 1.5f)
                            val priority = (cVal + 0.08f) * (0.18f + dataVal * 1.85f)
                            if (priority > bestPriority) {
                                bestPriority = priority
                                bestP = i
                                bestPX = x
                                bestPY = y
                            }
                        }
                    }
                    x += scanStep
                }
                y += scanStep
            }

            // If stride missed a lone remaining pixel, fall back to exact 1px scan
            if (bestP < 0) {
                for (i in 0 until roiSize) {
                    if (origHole[i] && !filled[i]) {
                        bestP = i
                        bestPX = i % rw
                        bestPY = i / rw
                        break
                    }
                }
            }
            if (bestP < 0) break

            // Gather known pixels inside target patch centered at (bestPX, bestPY)
            var knownCount = 0
            var cAccum = 0f
            var cTotal = 0
            for (k in 0 until patchCount) {
                val tx = bestPX + offX[k]
                val ty = bestPY + offY[k]
                if (tx !in 0 until rw || ty !in 0 until rh) continue
                cTotal++
                val ti = ty * rw + tx
                if (filled[ti]) {
                    knownOffIdx[knownCount] = offIdx[k]
                    knownR[knownCount] = colR[ti]
                    knownG[knownCount] = colG[ti]
                    knownB[knownCount] = colB[ti]
                    knownCount++
                    cAccum += conf[ti]
                }
            }
            val newConf = if (cTotal > 0) (cAccum / cTotal).coerceIn(0.15f, 1f) else 0.5f

            // Find best clean donor patch with early-exit RGB SSD + gentle proximity bias
            var bestCand = candidates[0]
            var bestCost = Long.MAX_VALUE
            val spatialWeight = max(1, knownCount) * 14L // gentle bias: exact matches win, ties pick closest pixel!

            // Optional tangent preference: on strong linear edges (like comic gutters!),
            // slightly favor donor patches aligned along the tangent axis so straight borders stay razor-straight.
            val useDirBias = analysis.isDirectional
            val dirTx = analysis.tangentX
            val dirTy = analysis.tangentY
            val dirPenaltyScale = max(1, knownCount) * (analysis.coherence * 26f).toLong()

            val kStep = if (knownCount > 36) 2 else 1
            for (ci in candidates.indices) {
                val qIdx = candidates[ci]
                val qx = candX[ci]
                val qy = candY[ci]
                val dxQ = (qx - bestPX).toFloat()
                val dyQ = (qy - bestPY).toFloat()
                val distPx = hypot(dxQ, dyQ)
                var cost = (distPx * spatialWeight).toLong()
                if (useDirBias && distPx > 1f) {
                    val perpDist = abs(dxQ * (-dirTy) + dyQ * dirTx)
                    cost += ((perpDist / distPx) * dirPenaltyScale).toLong()
                }
                if (cost >= bestCost) continue

                var k = 0
                while (k < knownCount) {
                    val qi = qIdx + knownOffIdx[k]
                    val dr = knownR[k] - colR[qi]
                    val dg = knownG[k] - colG[qi]
                    val db = knownB[k] - colB[qi]
                    cost += (dr * dr + dg * dg + db * db).toLong()
                    if (cost >= bestCost) break
                    k += kStep
                }
                if (cost < bestCost) {
                    bestCost = cost
                    bestCand = qIdx
                }
            }

            // Copy REAL pixels from bestCand into the unfilled hole pixels of target patch!
            val qx = bestCand % rw
            val qy = bestCand / rw
            var newlyFilled = 0
            for (k in 0 until patchCount) {
                val tx = bestPX + offX[k]
                val ty = bestPY + offY[k]
                if (tx !in 0 until rw || ty !in 0 until rh) continue
                val ti = ty * rw + tx
                if (!origHole[ti] || filled[ti]) continue

                val sx = (qx + offX[k]).coerceIn(0, rw - 1)
                val sy = (qy + offY[k]).coerceIn(0, rh - 1)
                val si = sy * rw + sx

                colR[ti] = colR[si]
                colG[ti] = colG[si]
                colB[ti] = colB[si]
                colA[ti] = if (ownDonorCount < fallbackCount / 4 && ownAlpha[ti] > 16) ownAlpha[ti] else colA[si]
                filled[ti] = true
                conf[ti] = newConf
                newlyFilled++
            }
            remaining -= newlyFilled
            if (newlyFilled == 0) {
                filled[bestP] = true
                remaining--
            }
        }

        // Write filled pixels back with an ultra-subtle 1px anti-alias seam only right along the mask rim
        // (keeps straight borders, comic lines, and white gutters razor-sharp!)
        val rimBlur = featherPx.coerceIn(0, 1)
        for (y in 0 until rh) {
            val rowOff = (ry0 + y) * w + rx0
            val dstOff = y * rw
            for (x in 0 until rw) {
                val i = dstOff + x
                if (!origHole[i]) continue
                if (rimBlur == 1 && x in 1 until rw - 1 && y in 1 until rh - 1 &&
                    (!origHole[i - 1] || !origHole[i + 1] || !origHole[i - rw] || !origHole[i + rw])
                ) {
                    val orig = pixels[rowOff + x]
                    val nr = (colR[i] * 0.78f + Color.red(orig) * 0.22f).toInt().coerceIn(0, 255)
                    val ng = (colG[i] * 0.78f + Color.green(orig) * 0.22f).toInt().coerceIn(0, 255)
                    val nb = (colB[i] * 0.78f + Color.blue(orig) * 0.22f).toInt().coerceIn(0, 255)
                    // Keep copied pixels crisp (avoid pulling back black watermark rim)
                    val lumDiff = abs((0.3f * colR[i] + 0.59f * colG[i] + 0.11f * colB[i]) - (0.3f * Color.red(orig) + 0.59f * Color.green(orig) + 0.11f * Color.blue(orig)))
                    pixels[rowOff + x] = if (lumDiff < 38f) {
                        Color.argb(colA[i].coerceIn(0, 255), nr, ng, nb)
                    } else {
                        Color.argb(colA[i].coerceIn(0, 255), colR[i], colG[i], colB[i])
                    }
                } else {
                    pixels[rowOff + x] = Color.argb(
                        colA[i].coerceIn(0, 255),
                        colR[i].coerceIn(0, 255),
                        colG[i].coerceIn(0, 255),
                        colB[i].coerceIn(0, 255)
                    )
                }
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

    private fun featherMaskBox(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val hPass = FloatArray(w * h)
        val out = FloatArray(w * h)
        val inv = 1f / (2 * radius + 1)
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) {
                    s += src[rowOff + (x + k).coerceIn(0, w - 1)]
                }
                hPass[rowOff + x] = s * inv
            }
        }
        for (y in 0 until h) {
            val dstRow = y * w
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) {
                    s += hPass[(y + k).coerceIn(0, h - 1) * w + x]
                }
                out[dstRow + x] = s * inv
            }
        }
        return out
    }
}
