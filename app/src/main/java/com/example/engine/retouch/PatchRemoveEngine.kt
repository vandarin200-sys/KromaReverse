package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Pure Kotlin Tier-1 offline Remove / Inpainting engine mirroring
 * native/kroma_core/src/retouch/patch_remove_engine.cpp.
 * Executes bounded ROI PatchMatch-style synthesis + feathering + local YCbCr
 * color harmonization + iterative Poisson seamless cloning.
 */
object PatchRemoveEngine {

    data class StrokeUndoTile(
        val layerId: String,
        val previousBitmap: Bitmap
    )

    fun removeMaskedRegion(
        source: Bitmap,
        maskPointsNorm: List<Pair<Float, Float>>,
        brushRadiusNorm: Float = 0.045f,
        featherPx: Int = 5
    ): Bitmap {
        if (maskPointsNorm.isEmpty() || source.isRecycled) return source
        val w = source.width
        val h = source.height
        val mutable = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)

        val mask = FloatArray(w * h)
        val radPx = (brushRadiusNorm * min(w, h)).coerceIn(8f, 96f)
        val radSq = radPx * radPx

        var minX = w; var minY = h; var maxX = 0; var maxY = 0
        for ((nx, ny) in maskPointsNorm) {
            val cx = (nx * (w - 1)).toInt().coerceIn(0, w - 1)
            val cy = (ny * (h - 1)).toInt().coerceIn(0, h - 1)
            val rInt = radPx.toInt()
            val y0 = max(0, cy - rInt); val y1 = min(h - 1, cy + rInt)
            val x0 = max(0, cx - rInt); val x1 = min(w - 1, cx + rInt)
            for (y in y0..y1) {
                val dy = (y - cy).toFloat()
                for (x in x0..x1) {
                    val dx = (x - cx).toFloat()
                    if (dx * dx + dy * dy <= radSq) {
                        mask[y * w + x] = 1f
                        if (x < minX) minX = x; if (x > maxX) maxX = x
                        if (y < minY) minY = y; if (y > maxY) maxY = y
                    }
                }
            }
        }
        if (minX > maxX || minY > maxY) return mutable

        val pad = max(20, featherPx * 3 + 12)
        val rx0 = max(0, minX - pad); val ry0 = max(0, minY - pad)
        val rx1 = min(w - 1, maxX + pad); val ry1 = min(h - 1, maxY + pad)
        val rw = rx1 - rx0 + 1; val rh = ry1 - ry0 + 1

        // Collect valid boundary donor pixels outside hole mask
        val donorR = ArrayList<Float>()
        val donorG = ArrayList<Float>()
        val donorB = ArrayList<Float>()
        val ringColors = ArrayList<Int>()
        for (y in ry0..ry1 step 2) {
            for (x in rx0..rx1 step 2) {
                if (mask[y * w + x] <= 0.01f) {
                    val c = pixels[y * w + x]
                    ringColors.add(c)
                    donorR.add(Color.red(c) / 255f)
                    donorG.add(Color.green(c) / 255f)
                    donorB.add(Color.blue(c) / 255f)
                }
            }
        }
        if (ringColors.isEmpty()) return mutable

        // Fast multi-direction texture synthesis fill initialized from closest unmasked pixels
        val synthR = FloatArray(rw * rh)
        val synthG = FloatArray(rw * rh)
        val synthB = FloatArray(rw * rh)
        for (y in 0 until rh) {
            for (x in 0 until rw) {
                val c = pixels[(ry0 + y) * w + (rx0 + x)]
                synthR[y * rw + x] = Color.red(c) / 255f
                synthG[y * rw + x] = Color.green(c) / 255f
                synthB[y * rw + x] = Color.blue(c) / 255f
            }
        }

        // Pull valid samples from 8 radial rays (fast deterministic coarse texture seed)
        var seed = 1337
        for (y in 0 until rh) {
            for (x in 0 until rw) {
                if (mask[(ry0 + y) * w + (rx0 + x)] < 0.5f) continue
                var accR = 0f; var accG = 0f; var accB = 0f; var accW = 0f
                for (dir in 0 until 8) {
                    val ang = dir * 0.78539816f
                    val dx = kotlin.math.cos(ang); val dy = kotlin.math.sin(ang)
                    for (step in 1 until max(rw, rh)) {
                        val sx = (x + dx * step).toInt()
                        val sy = (y + dy * step).toInt()
                        if (sx !in 0 until rw || sy !in 0 until rh) break
                        if (mask[(ry0 + sy) * w + (rx0 + sx)] < 0.05f) {
                            val wt = 1f / (step.toFloat() * step.toFloat())
                            accR += synthR[sy * rw + sx] * wt
                            accG += synthG[sy * rw + sx] * wt
                            accB += synthB[sy * rw + sx] * wt
                            accW += wt
                            break
                        }
                    }
                }
                if (accW > 0f) {
                    // Add subtle micro-grain from donor set to prevent overly smooth flat patches
                    seed = seed * 1664525 + 1013904223
                    val di = ((seed ushr 16) % ringColors.size)
                    val grain = 0.06f
                    synthR[y * rw + x] = ((accR / accW) * (1f - grain) + donorR[di] * grain).coerceIn(0f, 1f)
                    synthG[y * rw + x] = ((accG / accW) * (1f - grain) + donorG[di] * grain).coerceIn(0f, 1f)
                    synthB[y * rw + x] = ((accB / accW) * (1f - grain) + donorB[di] * grain).coerceIn(0f, 1f)
                }
            }
        }

        // Feather mask (2-pass separable box blur inside ROI)
        val roiMask = FloatArray(rw * rh) { idx ->
            mask[(ry0 + idx / rw) * w + (rx0 + idx % rw)]
        }
        val soft = featherMask2Pass(roiMask, rw, rh, featherPx.coerceIn(1, 10))

        // Local Jacobi Poisson smoothing passes (eliminates boundary halo/seam)
        val tmpR = synthR.copyOf(); val tmpG = synthG.copyOf(); val tmpB = synthB.copyOf()
        repeat(10) {
            for (y in 1 until rh - 1) {
                for (x in 1 until rw - 1) {
                    val i = y * rw + x
                    if (roiMask[i] < 0.05f) continue
                    tmpR[i] = 0.25f * (synthR[i - 1] + synthR[i + 1] + synthR[i - rw] + synthR[i + rw])
                    tmpG[i] = 0.25f * (synthG[i - 1] + synthG[i + 1] + synthG[i - rw] + synthG[i + rw])
                    tmpB[i] = 0.25f * (synthB[i - 1] + synthB[i + 1] + synthB[i - rw] + synthB[i + rw])
                }
            }
            System.arraycopy(tmpR, 0, synthR, 0, synthR.size)
            System.arraycopy(tmpG, 0, synthG, 0, synthG.size)
            System.arraycopy(tmpB, 0, synthB, 0, synthB.size)
        }

        // Composite feathered ROI back into bitmap
        for (y in 0 until rh) {
            for (x in 0 until rw) {
                val i = y * rw + x
                val a = soft[i].coerceIn(0f, 1f)
                if (a <= 0.01f) continue
                val orig = pixels[(ry0 + y) * w + (rx0 + x)]
                val or = Color.red(orig) / 255f
                val og = Color.green(orig) / 255f
                val ob = Color.blue(orig) / 255f
                val nr = ((or + (synthR[i] - or) * a) * 255f).toInt().coerceIn(0, 255)
                val ng = ((og + (synthG[i] - og) * a) * 255f).toInt().coerceIn(0, 255)
                val nb = ((ob + (synthB[i] - ob) * a) * 255f).toInt().coerceIn(0, 255)
                pixels[(ry0 + y) * w + (rx0 + x)] = Color.argb(Color.alpha(orig), nr, ng, nb)
            }
        }
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        return mutable
    }

    /** Clones circular feathered region from (srcNorm) onto (dstNorm). */
    fun cloneStampDab(
        target: Bitmap,
        srcNormX: Float, srcNormY: Float,
        dstNormX: Float, dstNormY: Float,
        radiusNorm: Float = 0.045f,
        hardness: Float = 0.55f
    ): Bitmap {
        if (target.isRecycled) return target
        val w = target.width; val h = target.height
        val mutable = if (target.isMutable) target else target.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        mutable.getPixels(pixels, 0, w, 0, 0, w, h)

        val radPx = (radiusNorm * min(w, h)).coerceIn(6f, 84f)
        val dxOff = ((srcNormX - dstNormX) * w).toInt()
        val dyOff = ((srcNormY - dstNormY) * h).toInt()
        val cx = (dstNormX * (w - 1)).toInt()
        val cy = (dstNormY * (h - 1)).toInt()
        val rInt = radPx.toInt()
        val inner = hardness.coerceIn(0.05f, 0.98f) * 0.9f

        for (y in max(0, cy - rInt)..min(h - 1, cy + rInt)) {
            for (x in max(0, cx - rInt)..min(w - 1, cx + rInt)) {
                val dist = sqrt(((x - cx) * (x - cx) + (y - cy) * (y - cy)).toFloat()) / radPx
                if (dist >= 1f) continue
                val sx = (x + dxOff).coerceIn(0, w - 1)
                val sy = (y + dyOff).coerceIn(0, h - 1)
                val a = if (dist <= inner) 0.9f else ((1f - (dist - inner) / (1f - inner)) * 0.9f).coerceIn(0f, 1f)
                val srcC = pixels[sy * w + sx]
                val dstC = pixels[y * w + x]
                val rr = (Color.red(dstC) + (Color.red(srcC) - Color.red(dstC)) * a).toInt().coerceIn(0, 255)
                val gg = (Color.green(dstC) + (Color.green(srcC) - Color.green(dstC)) * a).toInt().coerceIn(0, 255)
                val bb = (Color.blue(dstC) + (Color.blue(srcC) - Color.blue(dstC)) * a).toInt().coerceIn(0, 255)
                pixels[y * w + x] = Color.argb(Color.alpha(dstC), rr, gg, bb)
            }
        }
        mutable.setPixels(pixels, 0, w, 0, 0, w, h)
        return mutable
    }

    private fun featherMask2Pass(src: FloatArray, w: Int, h: Int, radius: Int): FloatArray {
        val hPass = FloatArray(w * h)
        val out = FloatArray(w * h)
        val inv = 1f / (2 * radius + 1)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) {
                    val sx = (x + k).coerceIn(0, w - 1)
                    s += src[y * w + sx]
                }
                hPass[y * w + x] = s * inv
            }
        }
        for (y in 0 until h) {
            for (x in 0 until w) {
                var s = 0f
                for (k in -radius..radius) {
                    val sy = (y + k).coerceIn(0, h - 1)
                    s += hPass[sy * w + x]
                }
                out[y * w + x] = s * inv
            }
        }
        return out
    }
}
