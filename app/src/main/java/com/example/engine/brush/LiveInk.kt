package com.example.engine.brush

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.mutableStateOf
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.RulerGeometry
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Tinta langsung: goresan digambar di atas kanvas pada thread UI begitu jari bergerak, tanpa
 * menunggu bitmap layer atau penggabungan dokumen. Tetap ditampilkan sampai hasil gabungan yang
 * memuat goresan ini tampil, sehingga tidak ada kedip.
 *
 * Untuk pena bulat tegas & opak memakai jalur vektor langsung (resolusi tak terbatas, tanpa
 * alokasi bitmap). Untuk semua jenis kuas lain (airbrush, pensil, arang, cat air, kaligrafi,
 * flat, impasto, bleed, marker, paralel, splatter, glow, pena lembut, opasitas rendah, fade,
 * dan penghapus) merender langsung menggunakan [BrushEngine.drawSegment] secara inkremental ke
 * buffer offscreen sehingga pratinjau langsung identik dengan kuas yang sedang dipakai.
 *
 * Koordinat dalam piksel dokumen. Jalur titiknya sama dengan [BrushStrokeSession]
 * (stabilizer, penggaris, spline, simetri). Semua pemanggilan dari thread UI.
 */
class LiveInkStroke(
    val seq: Int,
    val docId: String,
    val params: StrokeParams,
    private val layerAlpha: Float
) {
    val docWidth = params.docWidth.coerceAtLeast(1)
    val docHeight = params.docHeight.coerceAtLeast(1)

    private val version = mutableStateOf(0)
    private val hard = params.hardness.coerceIn(0.05f, 1f)
    private val effectiveOpacity = (params.opacity * params.flow).coerceIn(0f, 1f)
    private val layerAlphaClamped = layerAlpha.coerceIn(0f, 1f)
    private val maxDim = max(docWidth, docHeight).toFloat()

    private val isCrispSolidRoundBrush = when (params.preset.styleKind) {
        BrushStyleKind.SMOOTH_PEN,
        BrushStyleKind.MAPPING_PEN,
        BrushStyleKind.TAPER_PEN -> hard >= 0.80f
        BrushStyleKind.AIRBRUSH -> hard >= 0.92f
        else -> false
    }

    private val adv = params.preset.advanced
    private val hasAdvancedVisuals = !adv.antialias ||
        adv.blurAmount > 0.01f ||
        adv.blurJitter > 0.01f ||
        adv.thicknessJitter > 0.01f ||
        adv.opacityJitter > 0.01f ||
        adv.jitterColorEnabled ||
        adv.brightnessJitter > 0.01f ||
        adv.strokeMode != com.example.engine.model.BrushStrokeMode.MONO ||
        (adv.texturePattern != com.example.engine.model.BrushTexturePattern.NONE && adv.textureOpacity > 0.02f) ||
        adv.blendMode != com.example.engine.model.BrushBlendModeOption.NORMAL

    // Fast vector path preserves infinite sharpness for crisp solid opaque pens with zero extra RAM.
    val wantsVectorFastPath = !params.isEraser &&
        !params.stabilizer.forceFadeEnabled &&
        !hasAdvancedVisuals &&
        isCrispSolidRoundBrush &&
        effectiveOpacity >= 0.999f

    private var bufferScale = 1f
    private val overlayBitmap: Bitmap? = if (wantsVectorFastPath) null else createOverlayBuffer(docWidth, docHeight) {
        bufferScale = it
    }
    private val overlayCanvas: Canvas? = overlayBitmap?.let { bmp ->
        Canvas(bmp).apply { scale(bufferScale, bufferScale) }
    }
    private val useRealBrushBuffer = overlayBitmap != null && overlayCanvas != null

    // Vector fallback (also used as the fast path for crisp solid round pens or if buffer allocation fails).
    private val widths = ArrayList<Float>()
    private val paths = ArrayList<Path>()
    private val pathEnds = ArrayList<FloatArray>()
    private val blurRadiusPx = if (!useRealBrushBuffer && !params.isEraser && !isCrispSolidRoundBrush) {
        when (params.preset.styleKind) {
            BrushStyleKind.AIRBRUSH -> (params.sizePx * (1f - hard) * 0.55f).coerceIn(0.8f, 36f)
            BrushStyleKind.AIRBRUSH_PARTICLE,
            BrushStyleKind.SOFT_GLOW -> (params.sizePx * (1f - hard.coerceIn(0.05f, 0.95f)) * 0.32f).coerceIn(1.5f, 24f)
            else -> (params.sizePx * 0.24f * (1f - hard)).coerceAtLeast(0.8f)
        }
    } else 0f
    private val vectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = if (params.isEraser) 0x99FFFFFF.toInt() else params.colorArgb or (0xFF shl 24)
        if (blurRadiusPx > 0f) {
            maskFilter = BlurMaskFilter(blurRadiusPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    // Real-brush rendering state (separate BrushContexts for incremental buffer stamping vs live tail preview).
    private val stampContext = BrushEngine.BrushContext()
    private val tailContext = BrushEngine.BrushContext()
    private val blitPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val eraserMaskTintPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0x99FFFFFF.toInt(), PorterDuff.Mode.SRC_IN)
    }
    private val eraserRevealPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    }
    private val srcRect = Rect()
    private val dstRect = RectF()
    private val revealSrcRect = Rect()
    private val revealDstRect = RectF()

    private val stabilizer = BrushStabilizer()
    private val geometry = StrokeGeometry(BrushStrokeSession.effectiveSpacingPx(params))

    private var anchorX = 0f
    private var anchorY = 0f
    private var stampX = 0f
    private var stampY = 0f
    private var tipX = 0f
    private var tipY = 0f
    private var tipWidth = 1f
    private var tipPressure = 1f
    private var tipTraveled = 0f
    private var hasStamp = false
    private var stampIndex = 0
    private var boundsMinX = Float.POSITIVE_INFINITY
    private var boundsMinY = Float.POSITIVE_INFINITY
    private var boundsMaxX = Float.NEGATIVE_INFINITY
    private var boundsMaxY = Float.NEGATIVE_INFINITY
    private var maxStrokeWidth = 1f

    /** Penghapus: isi dokumen tanpa layer target, dipakai sebagai piksel yang terbuka. */
    var reveal: Bitmap? = null
        set(value) {
            field = value
            if (!useRealBrushBuffer && value != null && !value.isRecycled) {
                vectorPaint.shader = BitmapShader(value, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply {
                        setScale(docWidth.toFloat() / value.width, docHeight.toFloat() / value.height)
                    })
                }
                vectorPaint.color = 0xFF000000.toInt()
            }
            version.value++
        }

    private val sink = StrokeStampSink { x, y, pressure, traveledPx ->
        val p = pressure.coerceIn(0.02f, 1f)
        val fade = if (params.stabilizer.forceFadeEnabled) {
            BrushStabilizer.startFadeFactor(traveledPx / maxDim, params.stabilizer)
        } else 1f
        val width = BrushStrokeSession.stampWidthPx(params, p, fade)
        val opacity = BrushStrokeSession.stampOpacity(params, p, fade)
        val seedBase = stampIndex * 17.13 + x * 0.03 + y * 0.07

        if (!hasStamp) {
            emitStampSegment(x, y, x, y, width, opacity, seedBase)
            hasStamp = true
        } else {
            val ddx = x - stampX
            val ddy = y - stampY
            if (ddx * ddx + ddy * ddy > 0.0001f) {
                emitStampSegment(stampX, stampY, x, y, width, opacity, seedBase)
            }
        }
        stampX = x
        stampY = y
        tipTraveled = traveledPx
        stampIndex++
    }

    fun begin(normX: Float, normY: Float, pressure: Float, timestampMs: Long = 0L) {
        anchorX = normX.coerceIn(0f, 1f)
        anchorY = normY.coerceIn(0f, 1f)
        stabilizer.reset(anchorX, anchorY, timestampMs)
        tipX = anchorX * docWidth
        tipY = anchorY * docHeight
        tipPressure = pressure.coerceIn(0.02f, 1f)
        tipWidth = BrushStrokeSession.stampWidthPx(params, tipPressure)
        geometry.start(tipX, tipY, pressure, sink)
        version.value++
    }

    fun add(normX: Float, normY: Float, pressure: Float, timestampMs: Long = 0L) {
        var x = normX.coerceIn(0f, 1f)
        var y = normY.coerceIn(0f, 1f)
        val stab = params.stabilizer
        if (params.ruler.type == DrawingRulerType.OFF && (stab.isSmoothingActive || stab.forceFadeEnabled)) {
            val advanced = stabilizer.advance(x, y, stab, timestampMs) ?: return
            x = advanced.first
            y = advanced.second
        }
        val (cx, cy) = RulerGeometry.snapStrokePoint(
            ruler = params.ruler,
            startNormX = anchorX,
            startNormY = anchorY,
            curNormX = x,
            curNormY = y,
            docW = docWidth,
            docH = docHeight
        )
        tipX = cx * docWidth
        tipY = cy * docHeight
        tipPressure = pressure.coerceIn(0.02f, 1f)
        tipWidth = BrushStrokeSession.stampWidthPx(params, tipPressure)
        geometry.add(tipX, tipY, pressure, sink)
        version.value++
    }

    fun finish() {
        geometry.finish(sink)
        version.value++
    }

    private fun emitStampSegment(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        width: Float,
        opacity: Float,
        seedBase: Double
    ) {
        val c = overlayCanvas
        var copy = 0
        RulerGeometry.forEachSymmetrySegment(
            params.ruler, x0, y0, x1, y1, docWidth.toFloat(), docHeight.toFloat()
        ) { ax, ay, bx, by ->
            val seed = seedBase + copy * 31.7
            if (c != null) {
                expandBounds(ax, ay, width)
                expandBounds(bx, by, width)
                BrushEngine.drawSegment(
                    canvas = c,
                    preset = params.preset,
                    colorArgb = if (params.isEraser) Color.BLACK else params.colorArgb,
                    opacity = opacity,
                    hardness = params.hardness,
                    spacing = params.spacing,
                    scatter = params.scatter,
                    strokeWidth = width,
                    x0 = ax,
                    y0 = ay,
                    x1 = bx,
                    y1 = by,
                    widthFactor = 1f,
                    isEraser = false,
                    alphaLock = false,
                    seedOffset = seed,
                    context = stampContext
                )
            } else {
                appendVector(copy, ax, ay, bx, by, width)
            }
            copy++
        }
    }

    private fun expandBounds(x: Float, y: Float, width: Float) {
        if (x < boundsMinX) boundsMinX = x
        if (y < boundsMinY) boundsMinY = y
        if (x > boundsMaxX) boundsMaxX = x
        if (y > boundsMaxY) boundsMaxY = y
        if (width > maxStrokeWidth) maxStrokeWidth = width
    }

    // Satu Path per (salinan simetri, lebar bulat) berurutan agar jumlah draw call tetap kecil.
    private fun appendVector(copy: Int, ax: Float, ay: Float, bx: Float, by: Float, width: Float) {
        expandBounds(ax, ay, width)
        expandBounds(bx, by, width)
        val bucket = width.roundToInt().coerceAtLeast(1).toFloat()
        var index = -1
        for (i in paths.indices.reversed()) {
            val end = pathEnds[i]
            if (end[2].toInt() == copy) {
                if (widths[i] == bucket) index = i
                break
            }
        }
        if (index < 0) {
            paths.add(Path())
            widths.add(bucket)
            pathEnds.add(floatArrayOf(Float.NaN, Float.NaN, copy.toFloat()))
            index = paths.lastIndex
        }
        val path = paths[index]
        val end = pathEnds[index]
        if (end[0] != ax || end[1] != ay) path.moveTo(ax, ay)
        path.lineTo(bx, by)
        end[0] = bx
        end[1] = by
    }

    private fun dirtyPaddingPx(): Float {
        val kind = params.preset.styleKind
        val isSimpleLine = kind != BrushStyleKind.BLEED_PEN &&
            BrushStrokeSession.isContinuousLineStyle(kind)
        return if (isSimpleLine) {
            val blurPad = if (hard < 0.88f) maxStrokeWidth * 0.65f else 0f
            maxStrokeWidth * 0.85f + blurPad + 8f
        } else {
            maxStrokeWidth * (1.25f + 1.25f * params.scatter) + 12f
        }
    }

    private fun canDrawTailOnHardwareCanvas(): Boolean {
        if (params.isEraser || params.stabilizer.forceFadeEnabled) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) return true
        return when (params.preset.styleKind) {
            BrushStyleKind.SMOOTH_PEN,
            BrushStyleKind.MAPPING_PEN,
            BrushStyleKind.TAPER_PEN -> hard >= 0.80f
            BrushStyleKind.MARKER -> hard >= 0.75f
            BrushStyleKind.CALLIGRAPHY,
            BrushStyleKind.FLAT_BRUSH,
            BrushStyleKind.IMPASTO_BRISTLE,
            BrushStyleKind.PARALLEL_PEN,
            BrushStyleKind.AIRBRUSH -> true
            else -> false
        }
    }

    /** Menggambar pada kanvas yang sudah berskala ke piksel dokumen. */
    fun draw(canvas: Canvas) {
        version.value // membaca state di fase gambar agar kanvas digambar ulang
        if (useRealBrushBuffer) {
            drawBuffered(canvas)
        } else {
            drawVector(canvas)
        }
    }

    private fun drawBuffered(canvas: Canvas) {
        val bmp = overlayBitmap ?: return
        if (bmp.isRecycled || !hasStamp) return

        val pad = dirtyPaddingPx()
        val rawL = max(0f, boundsMinX - pad)
        val rawT = max(0f, boundsMinY - pad)
        val rawR = min(docWidth.toFloat(), boundsMaxX + pad)
        val rawB = min(docHeight.toFloat(), boundsMaxY + pad)

        if (rawR > rawL && rawB > rawT) {
            val bufL = floor(rawL * bufferScale).toInt().coerceIn(0, bmp.width - 1)
            val bufT = floor(rawT * bufferScale).toInt().coerceIn(0, bmp.height - 1)
            val bufR = ceil(rawR * bufferScale).toInt().coerceIn(bufL + 1, bmp.width)
            val bufB = ceil(rawB * bufferScale).toInt().coerceIn(bufT + 1, bmp.height)
            srcRect.set(bufL, bufT, bufR, bufB)
            dstRect.set(
                bufL / bufferScale,
                bufT / bufferScale,
                min(docWidth.toFloat(), bufR / bufferScale),
                min(docHeight.toFloat(), bufB / bufferScale)
            )
            if (params.isEraser) {
                val rev = reveal
                if (rev != null && !rev.isRecycled) {
                    canvas.saveLayer(dstRect, null)
                    canvas.drawBitmap(bmp, srcRect, dstRect, blitPaint.apply { alpha = 255 })
                    revealSrcRect.set(0, 0, rev.width, rev.height)
                    revealDstRect.set(0f, 0f, docWidth.toFloat(), docHeight.toFloat())
                    canvas.drawBitmap(rev, revealSrcRect, revealDstRect, eraserRevealPaint)
                    canvas.restore()
                } else {
                    canvas.drawBitmap(bmp, srcRect, dstRect, eraserMaskTintPaint)
                }
            } else {
                blitPaint.alpha = (layerAlphaClamped * 255f + 0.5f).toInt().coerceIn(0, 255)
                canvas.drawBitmap(bmp, srcRect, dstRect, blitPaint)
            }
        }

        // Spline menahan satu titik; gambar segmen ekor dengan mesin kuas yang sama sampai ujung jari.
        if (canDrawTailOnHardwareCanvas() && hypot(tipX - stampX, tipY - stampY) > 0.5f) {
            val tailOpacity = BrushStrokeSession.stampOpacity(params, tipPressure)
            val tailSeed = stampIndex * 17.13 + stampX * 0.03 + stampY * 0.07
            val useLayerAlpha = layerAlphaClamped < 0.999f
            if (useLayerAlpha) {
                val tPad = tipWidth * (1.25f + 1.25f * params.scatter) + 12f
                val tl = max(0f, min(stampX, tipX) - tPad)
                val tt = max(0f, min(stampY, tipY) - tPad)
                val tr = min(docWidth.toFloat(), max(stampX, tipX) + tPad)
                val tb = min(docHeight.toFloat(), max(stampY, tipY) + tPad)
                if (tr > tl && tb > tt) {
                    canvas.saveLayerAlpha(tl, tt, tr, tb, (layerAlphaClamped * 255f).toInt())
                } else {
                    canvas.saveLayerAlpha(0f, 0f, docWidth.toFloat(), docHeight.toFloat(), (layerAlphaClamped * 255f).toInt())
                }
            }
            var copy = 0
            RulerGeometry.forEachSymmetrySegment(
                params.ruler, stampX, stampY, tipX, tipY, docWidth.toFloat(), docHeight.toFloat()
            ) { ax, ay, bx, by ->
                BrushEngine.drawSegment(
                    canvas = canvas,
                    preset = params.preset,
                    colorArgb = params.colorArgb,
                    opacity = tailOpacity,
                    hardness = params.hardness,
                    spacing = params.spacing,
                    scatter = params.scatter,
                    strokeWidth = tipWidth,
                    x0 = ax,
                    y0 = ay,
                    x1 = bx,
                    y1 = by,
                    widthFactor = 1f,
                    isEraser = false,
                    alphaLock = false,
                    seedOffset = tailSeed + copy * 31.7,
                    context = tailContext
                )
                copy++
            }
            if (useLayerAlpha) canvas.restore()
        }
    }

    private fun drawVector(canvas: Canvas) {
        if (paths.isEmpty() && !hasStamp) return
        val combinedAlpha = (effectiveOpacity * layerAlphaClamped).coerceIn(0f, 1f)
        val translucent = !params.isEraser && combinedAlpha < 0.999f
        if (translucent) {
            val pad = max(maxStrokeWidth, tipWidth) * 0.6f + blurRadiusPx * 2f + 4f
            val l = max(0f, min(boundsMinX, tipX) - pad)
            val t = max(0f, min(boundsMinY, tipY) - pad)
            val r = min(docWidth.toFloat(), max(boundsMaxX, tipX) + pad)
            val b = min(docHeight.toFloat(), max(boundsMaxY, tipY) + pad)
            if (r > l && b > t) {
                canvas.saveLayerAlpha(l, t, r, b, (combinedAlpha * 255f).toInt())
            } else {
                canvas.saveLayerAlpha(0f, 0f, docWidth.toFloat(), docHeight.toFloat(), (combinedAlpha * 255f).toInt())
            }
        }
        for (i in paths.indices) {
            vectorPaint.strokeWidth = widths[i]
            canvas.drawPath(paths[i], vectorPaint)
        }
        // Spline menahan satu titik; sambungkan sampai ke ujung jari.
        if (hasStamp) {
            vectorPaint.strokeWidth = tipWidth
            RulerGeometry.forEachSymmetrySegment(
                params.ruler, stampX, stampY, tipX, tipY, docWidth.toFloat(), docHeight.toFloat()
            ) { ax, ay, bx, by ->
                canvas.drawLine(ax, ay, bx, by, vectorPaint)
            }
        }
        if (translucent) canvas.restore()
    }

    companion object {
        // Buffer tinta langsung dibuat 1:1 dengan dokumen bila muat, supaya kuas bertepi keras
        // (marker, pencil, bristle, eraser, kaligrafi) tidak kehilangan ketajaman saat di-zoom.
        private const val MAX_BUFFER_DIM = 3072f
        private const val MAX_BUFFER_PIXELS = 4_000_000f

        private fun createOverlayBuffer(
            docWidth: Int,
            docHeight: Int,
            onScale: (Float) -> Unit
        ): Bitmap? {
            val maxSide = max(docWidth, docHeight).toFloat()
            val pixels = docWidth.toFloat() * docHeight.toFloat()
            val dimScale = if (maxSide > MAX_BUFFER_DIM) MAX_BUFFER_DIM / maxSide else 1f
            val pixScale = if (pixels > MAX_BUFFER_PIXELS) sqrt(MAX_BUFFER_PIXELS / pixels) else 1f
            val scale = min(dimScale, pixScale).coerceIn(0.2f, 1f)
            val bw = max(1, (docWidth * scale).roundToInt())
            val bh = max(1, (docHeight * scale).roundToInt())
            return try {
                onScale(bw.toFloat() / docWidth.toFloat())
                Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            } catch (_: OutOfMemoryError) {
                onScale(1f)
                null
            }
        }

        /** Jenis goresan yang tampilan tintanya cukup mewakili hasil akhir. */
        fun supports(params: StrokeParams): Boolean {
            if (params.isSmudge || params.alphaLock) return false
            return true
        }
    }
}
