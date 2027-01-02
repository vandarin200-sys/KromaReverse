package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import com.example.engine.model.CanvasSelection
import com.example.engine.model.SelectionShape
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt

enum class ToneRetouchMode(val label: String) {
    DODGE("Dodge"),
    BURN("Burn"),
    SPONGE("Sponge")
}

enum class ToneRange(val label: String) {
    SHADOWS("Bayangan"),
    MIDTONES("Tengah"),
    HIGHLIGHTS("Terang")
}

enum class SpongeMode(val label: String) {
    SATURATE("Jenuh"),
    DESATURATE("Pudar")
}

/**
 * Pure offline retouching engine for Phase 3 tools:
 * - Dodge (selective lightening by Shadows / Midtones / Highlights)
 * - Burn (selective darkening by Shadows / Midtones / Highlights)
 * - Sponge (selective Saturate / Desaturate)
 * - Lasso Fill (anti-aliased freehand polygon fill respecting selection & Alpha Lock)
 */
object ToneRetouchEngine {

    fun rangeWeight(lumNorm: Float, range: ToneRange): Float {
        val l = lumNorm.coerceIn(0f, 1f)
        return when (range) {
            ToneRange.SHADOWS -> (1f - l).pow(1.45f).coerceIn(0.08f, 1f)
            ToneRange.MIDTONES -> (4f * l * (1f - l)).coerceIn(0.15f, 1f)
            ToneRange.HIGHLIGHTS -> l.pow(1.25f).coerceIn(0.08f, 1f)
        }
    }

    /**
     * Pure pixel-array dab operator so math is blazing fast and directly testable on JVM.
     */
    fun applyToneDabPixels(
        pixels: IntArray,
        width: Int,
        height: Int,
        cxPx: Float,
        cyPx: Float,
        radiusPx: Float,
        mode: ToneRetouchMode,
        range: ToneRange = ToneRange.MIDTONES,
        spongeMode: SpongeMode = SpongeMode.SATURATE,
        hardness: Float = 0.45f,
        strength: Float = 0.35f,
        selectionMask: BooleanArray? = null
    ) {
        if (width <= 0 || height <= 0 || radiusPx <= 0.5f) return
        val x0 = (cxPx - radiusPx).toInt().coerceIn(0, width - 1)
        val x1 = (cxPx + radiusPx).toInt().coerceIn(0, width - 1)
        val y0 = (cyPx - radiusPx).toInt().coerceIn(0, height - 1)
        val y1 = (cyPx + radiusPx).toInt().coerceIn(0, height - 1)
        val safeHard = hardness.coerceIn(0.05f, 0.95f)
        val gain = strength.coerceIn(0.02f, 1f)

        for (y in y0..y1) {
            val row = y * width
            val dy = y - cyPx
            for (x in x0..x1) {
                val idx = row + x
                if (selectionMask != null && (idx >= selectionMask.size || !selectionMask[idx])) continue
                val c = pixels[idx]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue

                val distNorm = hypot(x - cxPx, dy) / radiusPx
                if (distNorm >= 1f) continue
                val falloff = if (distNorm <= safeHard) {
                    1f
                } else {
                    val t = ((1f - distNorm) / (1f - safeHard)).coerceIn(0f, 1f)
                    t * t * (3f - 2f * t) // smoothstep feather
                }
                // Efek mengikuti keterlihatan piksel agar RGB area hampir transparan tidak ikut berubah.
                val step = gain * falloff * (a / 255f)

                val r = ((c ushr 16) and 0xFF) / 255f
                val g = ((c ushr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)

                val nr: Float
                val ng: Float
                val nb: Float

                when (mode) {
                    ToneRetouchMode.DODGE -> {
                        val k = step * rangeWeight(lum, range) * 0.42f
                        nr = r + (1f - r) * k
                        ng = g + (1f - g) * k
                        nb = b + (1f - b) * k
                    }
                    ToneRetouchMode.BURN -> {
                        val k = step * rangeWeight(lum, range) * 0.42f
                        val mul = (1f - k).coerceIn(0f, 1f)
                        nr = r * mul
                        ng = g * mul
                        nb = b * mul
                    }
                    ToneRetouchMode.SPONGE -> {
                        val k = step * 0.55f
                        val rawScale = if (spongeMode == SpongeMode.SATURATE) 1f + k else (1f - k).coerceAtLeast(0f)
                        val satScale = if (spongeMode == SpongeMode.SATURATE) {
                            gamutLimitedSatScale(lum, r, g, b, rawScale)
                        } else rawScale
                        nr = lum + (r - lum) * satScale
                        ng = lum + (g - lum) * satScale
                        nb = lum + (b - lum) * satScale
                    }
                }

                val or = (nr * 255f).roundToInt().coerceIn(0, 255)
                val og = (ng * 255f).roundToInt().coerceIn(0, 255)
                val ob = (nb * 255f).roundToInt().coerceIn(0, 255)
                pixels[idx] = (a shl 24) or (or shl 16) or (og shl 8) or ob
            }
        }
    }

    /**
     * Applies a Dodge, Burn, or Sponge brush dab onto [target] (mutating or copying safely),
     * bounded strictly to the dab's bounding box for smooth interactive performance.
     */
    fun applyToneDab(
        target: Bitmap,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        mode: ToneRetouchMode,
        range: ToneRange,
        spongeMode: SpongeMode,
        hardness: Float,
        strength: Float,
        selection: CanvasSelection? = null,
        docWidth: Int = target.width,
        docHeight: Int = target.height
    ): Bitmap {
        val out = if (target.isMutable) target else target.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        val radiusPx = (radiusNorm * minOf(w, h)).coerceIn(2f, 220f)
        val cx = normX.coerceIn(0f, 1f) * w
        val cy = normY.coerceIn(0f, 1f) * h

        val x0 = (cx - radiusPx).toInt().coerceIn(0, w - 1)
        val x1 = (cx + radiusPx).toInt().coerceIn(0, w - 1)
        val y0 = (cy - radiusPx).toInt().coerceIn(0, h - 1)
        val y1 = (cy + radiusPx).toInt().coerceIn(0, h - 1)
        val patchW = (x1 - x0 + 1).coerceAtLeast(1)
        val patchH = (y1 - y0 + 1).coerceAtLeast(1)

        val patch = IntArray(patchW * patchH)
        out.getPixels(patch, 0, patchW, x0, y0, patchW, patchH)

        val mask = if (selection != null && !(selection.shape == SelectionShape.ALL && !selection.inverted)) {
            BooleanArray(patchW * patchH).also { arr ->
                val invW = 1f / w.toFloat()
                val invH = 1f / h.toFloat()
                for (py in 0 until patchH) {
                    val ny = (y0 + py + 0.5f) * invH
                    val row = py * patchW
                    for (px in 0 until patchW) {
                        val nx = (x0 + px + 0.5f) * invW
                        arr[row + px] = SelectionEngine.contains(selection, nx, ny, docWidth, docHeight)
                    }
                }
            }
        } else null

        applyToneDabPixels(
            pixels = patch,
            width = patchW,
            height = patchH,
            cxPx = cx - x0,
            cyPx = cy - y0,
            radiusPx = radiusPx,
            mode = mode,
            range = range,
            spongeMode = spongeMode,
            hardness = hardness,
            strength = strength,
            selectionMask = mask
        )

        out.setPixels(patch, 0, patchW, x0, y0, patchW, patchH)
        return out
    }

    /**
     * Dab tingkat-goresan: menyimpan akumulasi per piksel di [accum] (0..255) sehingga
     * satu goresan tidak melewati efek satu dab penuh. Selektif terhadap [selection].
     */
    fun applyToneStrokeDab(
        target: Bitmap,
        accum: ByteArray,
        normX: Float,
        normY: Float,
        radiusNorm: Float,
        mode: ToneRetouchMode,
        range: ToneRange,
        spongeMode: SpongeMode,
        hardness: Float,
        strength: Float,
        selection: CanvasSelection? = null,
        docWidth: Int = target.width,
        docHeight: Int = target.height
    ): Bitmap {
        if (target.isRecycled) return target
        val out = if (target.isMutable && target.config == Bitmap.Config.ARGB_8888) {
            target
        } else {
            target.copy(Bitmap.Config.ARGB_8888, true)
        }
        val w = out.width
        val h = out.height
        if (accum.size != w * h) return out
        val radiusPx = (radiusNorm * minOf(w, h)).coerceIn(2f, 220f)
        val cx = normX.coerceIn(0f, 1f) * w
        val cy = normY.coerceIn(0f, 1f) * h
        val x0 = (cx - radiusPx).toInt().coerceIn(0, w - 1)
        val x1 = (cx + radiusPx).toInt().coerceIn(0, w - 1)
        val y0 = (cy - radiusPx).toInt().coerceIn(0, h - 1)
        val y1 = (cy + radiusPx).toInt().coerceIn(0, h - 1)
        val patchW = (x1 - x0 + 1).coerceAtLeast(1)
        val patchH = (y1 - y0 + 1).coerceAtLeast(1)
        val patch = IntArray(patchW * patchH)
        out.getPixels(patch, 0, patchW, x0, y0, patchW, patchH)
        val safeHard = hardness.coerceIn(0.05f, 0.95f)
        val gain = strength.coerceIn(0.02f, 1f)
        val sel = selection
        val selActive = sel != null && !(sel.shape == SelectionShape.ALL && !sel.inverted)
        val invW = 1f / w.toFloat()
        val invH = 1f / h.toFloat()
        var touched = false
        for (py in 0 until patchH) {
            val y = y0 + py
            val dy = y - cy
            val rowOff = py * patchW
            val fullRow = y * w
            for (px in 0 until patchW) {
                val x = x0 + px
                val idx = fullRow + x
                if (selActive && !SelectionEngine.contains(sel!!, (x + 0.5f) * invW, (y + 0.5f) * invH, docWidth, docHeight)) continue
                val c = patch[rowOff + px]
                val a = (c ushr 24) and 0xFF
                if (a == 0) continue
                val distNorm = hypot((x - cx).toFloat(), dy.toFloat()) / radiusPx
                if (distNorm >= 1f) continue
                val falloff = if (distNorm <= safeHard) {
                    1f
                } else {
                    val t = ((1f - distNorm) / (1f - safeHard)).coerceIn(0f, 1f)
                    t * t * (3f - 2f * t)
                }
                val prevAcc = (accum[idx].toInt() and 0xFF) / 255f
                val nextAcc = (prevAcc + gain * falloff * (a / 255f)).coerceAtMost(1f)
                val da = nextAcc - prevAcc
                if (da <= 0.0001f) continue
                accum[idx] = (nextAcc * 255f + 0.5f).toInt().coerceIn(0, 255).toByte()

                val r = ((c ushr 16) and 0xFF) / 255f
                val g = ((c ushr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f
                val lum = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)

                val nr: Float
                val ng: Float
                val nb: Float
                when (mode) {
                    ToneRetouchMode.DODGE -> {
                        val k = da * rangeWeight(lum, range) * 0.42f
                        nr = r + (1f - r) * k
                        ng = g + (1f - g) * k
                        nb = b + (1f - b) * k
                    }
                    ToneRetouchMode.BURN -> {
                        val k = da * rangeWeight(lum, range) * 0.42f
                        val mul = (1f - k).coerceIn(0f, 1f)
                        nr = r * mul
                        ng = g * mul
                        nb = b * mul
                    }
                    ToneRetouchMode.SPONGE -> {
                        val k = da * 0.55f
                        val rawScale = if (spongeMode == SpongeMode.SATURATE) 1f + k else (1f - k).coerceAtLeast(0f)
                        val satScale = if (spongeMode == SpongeMode.SATURATE) {
                            gamutLimitedSatScale(lum, r, g, b, rawScale)
                        } else rawScale
                        nr = lum + (r - lum) * satScale
                        ng = lum + (g - lum) * satScale
                        nb = lum + (b - lum) * satScale
                    }
                }
                val or = (nr * 255f).roundToInt().coerceIn(0, 255)
                val og = (ng * 255f).roundToInt().coerceIn(0, 255)
                val ob = (nb * 255f).roundToInt().coerceIn(0, 255)
                patch[rowOff + px] = (a shl 24) or (or shl 16) or (og shl 8) or ob
                touched = true
            }
        }
        if (touched) out.setPixels(patch, 0, patchW, x0, y0, patchW, patchH)
        return out
    }

    /** Batasi kenaikan saturasi agar tidak ada kanal yang melewati 0..1 (hue tetap). */
    private fun gamutLimitedSatScale(lum: Float, r: Float, g: Float, b: Float, target: Float): Float {
        var limit = target
        fun bound(c: Float) {
            val d = c - lum
            if (d > 1e-5f) limit = minOf(limit, (1f - lum) / d)
            else if (d < -1e-5f) limit = minOf(limit, lum / -d)
        }
        bound(r)
        bound(g)
        bound(b)
        return limit.coerceAtLeast(1f)
    }

    /**
     * Fills a closed freehand lasso polygon on a copy of [source], respecting [alphaLock]
     * and any active [selection].
     */
    fun fillLassoPolygon(
        source: Bitmap,
        polygonNorm: List<Pair<Float, Float>>,
        color: Int,
        opacity: Float,
        alphaLock: Boolean,
        selection: CanvasSelection? = null
    ): Bitmap {
        if (polygonNorm.size < 3) return source.copy(Bitmap.Config.ARGB_8888, true)
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val wPx = out.width
        val hPx = out.height
        val w = wPx.toFloat()
        val h = hPx.toFloat()

        val fillPath = Path().apply {
            val p0 = polygonNorm.first()
            moveTo(p0.first * w, p0.second * h)
            for (i in 1 until polygonNorm.size) {
                val p = polygonNorm[i]
                lineTo(p.first * w, p.second * h)
            }
            close()
        }

        // Layer pertama: isi poligon tanpa opacity. [selection] diterapkan ke layer ini agar
        // expand/contract, feather, dan invert sama persis dengan SelectionEngine.
        val fillLayer = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888)
        val fillCanvas = Canvas(fillLayer)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            this.color = Color.rgb(Color.red(color), Color.green(color), Color.blue(color))
        }

        val hasSelection = selection != null && (selection.shape != SelectionShape.ALL || selection.inverted)
        val usePathClip = selection != null &&
            selection.shape != SelectionShape.ALL &&
            abs(selection.expandPx) <= 0.01f &&
            selection.featherPx <= 0.01f
        if (usePathClip) {
            val sel = selection!!
            val selPath = buildSelectionPath(sel, w, h)
            if (selPath != null) {
                fillCanvas.save()
                if (sel.inverted) {
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        fillCanvas.clipOutPath(selPath)
                    } else {
                        @Suppress("DEPRECATION")
                        fillCanvas.clipPath(selPath, android.graphics.Region.Op.DIFFERENCE)
                    }
                } else {
                    fillCanvas.clipPath(selPath)
                }
            }
        }
        fillCanvas.drawPath(fillPath, paint)
        if (usePathClip) fillCanvas.restore()

        if (hasSelection && !usePathClip) {
            applySelectionMask(fillLayer, selection, wPx, hPx)
        }

        val compositePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            alpha = (opacity.coerceIn(0.05f, 1f) * 255f).roundToInt()
            if (alphaLock) {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
            }
        }
        Canvas(out).drawBitmap(fillLayer, 0f, 0f, compositePaint)
        fillLayer.recycle()
        return out
    }

    /** Applies [selection] (expand/contract, feather, invert) to [target] as an alpha mask. */
    private fun applySelectionMask(target: Bitmap, selection: CanvasSelection, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val alpha = FloatArray(w * h)
        for (y in 0 until h) {
            val ny = (y + 0.5f) / h
            val row = y * w
            for (x in 0 until w) {
                val nx = (x + 0.5f) / w
                alpha[row + x] = if (SelectionEngine.contains(selection, nx, ny, w, h)) 1f else 0f
            }
        }
        val radius = selection.featherPx.roundToInt()
        if (radius > 0) blurAlphaMask(alpha, w, h, radius)
        val pixels = IntArray(w * h)
        for (i in pixels.indices) {
            val a = (alpha[i].coerceIn(0f, 1f) * 255f).roundToInt()
            pixels[i] = (a shl 24) or 0x00FFFFFF
        }
        val maskBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        maskBmp.setPixels(pixels, 0, w, 0, 0, w, h)
        val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        Canvas(target).drawBitmap(maskBmp, 0f, 0f, maskPaint)
        maskBmp.recycle()
    }

    /** Two-pass separable box blur on an alpha mask. */
    private fun blurAlphaMask(a: FloatArray, w: Int, h: Int, radius: Int) {
        if (w <= 0 || h <= 0) return
        val r = radius.coerceIn(1, maxOf(w, h))
        val win = (r * 2 + 1).toFloat()
        val tmp = FloatArray(a.size)
        for (y in 0 until h) {
            val row = y * w
            var sum = 0f
            for (i in -r..r) sum += a[row + i.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                tmp[row + x] = sum / win
                val outX = (x - r).coerceIn(0, w - 1)
                val inX = (x + r + 1).coerceIn(0, w - 1)
                sum += a[row + inX] - a[row + outX]
            }
        }
        for (x in 0 until w) {
            var sum = 0f
            for (i in -r..r) sum += tmp[i.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                a[y * w + x] = sum / win
                val outY = (y - r).coerceIn(0, h - 1)
                val inY = (y + r + 1).coerceIn(0, h - 1)
                sum += tmp[inY * w + x] - tmp[outY * w + x]
            }
        }
    }

    private fun buildSelectionPath(sel: CanvasSelection, w: Float, h: Float): Path? {
        return when (sel.shape) {
            SelectionShape.ALL -> null
            SelectionShape.RECT -> Path().apply {
                val r = sel.normalizedRect()
                addRect(RectF(r.left * w, r.top * h, r.right * w, r.bottom * h), Path.Direction.CW)
            }
            SelectionShape.ELLIPSE -> Path().apply {
                val r = sel.normalizedRect()
                addOval(RectF(r.left * w, r.top * h, r.right * w, r.bottom * h), Path.Direction.CW)
            }
            SelectionShape.LASSO -> if (sel.polygonNorm.size >= 3) {
                Path().apply {
                    val p0 = sel.polygonNorm.first()
                    moveTo(p0.first * w, p0.second * h)
                    for (i in 1 until sel.polygonNorm.size) {
                        val p = sel.polygonNorm[i]
                        lineTo(p.first * w, p.second * h)
                    }
                    close()
                }
            } else null
        }
    }
}
