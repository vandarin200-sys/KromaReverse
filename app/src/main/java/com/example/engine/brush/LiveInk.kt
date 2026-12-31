package com.example.engine.brush

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import androidx.compose.runtime.mutableStateOf
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.RulerGeometry
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Tinta langsung: goresan digambar di atas kanvas pada thread UI begitu jari bergerak, tanpa
 * menunggu bitmap layer atau penggabungan dokumen. Tetap ditampilkan sampai hasil gabungan yang
 * memuat goresan ini tampil, sehingga tidak ada kedip.
 *
 * Koordinat dalam piksel dokumen. Jalur titiknya sama dengan [BrushStrokeSession]
 * (stabilizer, penggaris, spline, simetri). Semua pemanggilan dari thread UI.
 */
class LiveInkStroke(
    val seq: Int,
    val docId: String,
    val params: StrokeParams,
    layerAlpha: Float
) {
    val docWidth = params.docWidth.coerceAtLeast(1)
    val docHeight = params.docHeight.coerceAtLeast(1)

    private val version = mutableStateOf(0)
    private val widths = ArrayList<Float>()
    private val paths = ArrayList<Path>()
    private val pathEnds = ArrayList<FloatArray>()
    private val stabilizer = BrushStabilizer()
    private val geometry = StrokeGeometry(max(1f, params.sizePx * 0.2f))
    private val alpha = (params.opacity * params.flow * layerAlpha).coerceIn(0f, 1f)
    private val isSoftBrush = !params.isEraser && (
        params.preset.styleKind == BrushStyleKind.AIRBRUSH ||
            params.preset.styleKind == BrushStyleKind.AIRBRUSH_PARTICLE ||
            params.preset.styleKind == BrushStyleKind.SOFT_GLOW ||
            params.hardness < 0.72f
        )
    private val blurRadiusPx = if (isSoftBrush) {
        (params.sizePx * (1f - params.hardness.coerceIn(0.05f, 0.95f)) * 0.32f).coerceIn(1.5f, 24f)
    } else 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = params.colorArgb or (0xFF shl 24)
        if (blurRadiusPx > 0f) {
            maskFilter = BlurMaskFilter(blurRadiusPx, BlurMaskFilter.Blur.NORMAL)
        }
    }

    private var anchorX = 0f
    private var anchorY = 0f
    private var stampX = 0f
    private var stampY = 0f
    private var tipX = 0f
    private var tipY = 0f
    private var tipWidth = 1f
    private var hasStamp = false
    private var boundsMinX = Float.POSITIVE_INFINITY
    private var boundsMinY = Float.POSITIVE_INFINITY
    private var boundsMaxX = Float.NEGATIVE_INFINITY
    private var boundsMaxY = Float.NEGATIVE_INFINITY
    private var maxStrokeWidth = 1f

    /** Penghapus: isi dokumen tanpa layer target, dipakai sebagai "warna" jalur hapus. */
    var reveal: Bitmap? = null
        set(value) {
            field = value
            if (value != null) {
                paint.shader = BitmapShader(value, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(Matrix().apply {
                        setScale(docWidth.toFloat() / value.width, docHeight.toFloat() / value.height)
                    })
                }
                paint.color = 0xFF000000.toInt()
                version.value++
            }
        }

    private val sink = StrokeStampSink { x, y, pressure, _ ->
        val width = widthFor(pressure)
        if (hasStamp) segment(stampX, stampY, x, y, width) else segment(x, y, x, y, width)
        stampX = x
        stampY = y
        hasStamp = true
    }

    init {
        if (params.isEraser) paint.color = 0x99FFFFFF.toInt()
    }

    private fun widthFor(pressure: Float): Float =
        (params.sizePx * (0.35f + 0.65f * pressure.coerceIn(0.02f, 1f))).coerceIn(1f, 420f)

    fun begin(normX: Float, normY: Float, pressure: Float, timestampMs: Long = 0L) {
        anchorX = normX.coerceIn(0f, 1f)
        anchorY = normY.coerceIn(0f, 1f)
        stabilizer.reset(anchorX, anchorY, timestampMs)
        tipX = anchorX * docWidth
        tipY = anchorY * docHeight
        tipWidth = widthFor(pressure)
        geometry.start(tipX, tipY, pressure, sink)
        version.value++
    }

    fun add(normX: Float, normY: Float, pressure: Float, timestampMs: Long = 0L) {
        var x = normX.coerceIn(0f, 1f)
        var y = normY.coerceIn(0f, 1f)
        val stab = params.stabilizer
        if (params.ruler.type == DrawingRulerType.OFF && stab.isSmoothingActive) {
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
        tipWidth = widthFor(pressure)
        geometry.add(tipX, tipY, pressure, sink)
        version.value++
    }

    fun finish() {
        geometry.finish(sink)
        version.value++
    }

    private fun segment(x0: Float, y0: Float, x1: Float, y1: Float, width: Float) {
        var copy = 0
        RulerGeometry.forEachSymmetrySegment(
            params.ruler, x0, y0, x1, y1, docWidth.toFloat(), docHeight.toFloat()
        ) { ax, ay, bx, by ->
            append(copy++, ax, ay, bx, by, width)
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
    private fun append(copy: Int, ax: Float, ay: Float, bx: Float, by: Float, width: Float) {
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

    /** Menggambar pada kanvas yang sudah berskala ke piksel dokumen. */
    fun draw(canvas: Canvas) {
        version.value // membaca state di fase gambar agar kanvas digambar ulang
        if (paths.isEmpty() && !hasStamp) return
        val translucent = !params.isEraser && alpha < 0.999f
        if (translucent) {
            val pad = max(maxStrokeWidth, tipWidth) * 0.6f + blurRadiusPx * 2f + 4f
            val l = max(0f, min(boundsMinX, tipX) - pad)
            val t = max(0f, min(boundsMinY, tipY) - pad)
            val r = min(docWidth.toFloat(), max(boundsMaxX, tipX) + pad)
            val b = min(docHeight.toFloat(), max(boundsMaxY, tipY) + pad)
            if (r > l && b > t) {
                canvas.saveLayerAlpha(l, t, r, b, (alpha * 255f).toInt())
            } else {
                canvas.saveLayerAlpha(0f, 0f, docWidth.toFloat(), docHeight.toFloat(), (alpha * 255f).toInt())
            }
        }
        for (i in paths.indices) {
            paint.strokeWidth = widths[i]
            canvas.drawPath(paths[i], paint)
        }
        // Spline menahan satu titik; sambungkan sampai ke ujung jari.
        if (hasStamp) {
            paint.strokeWidth = tipWidth
            RulerGeometry.forEachSymmetrySegment(
                params.ruler, stampX, stampY, tipX, tipY, docWidth.toFloat(), docHeight.toFloat()
            ) { ax, ay, bx, by ->
                canvas.drawLine(ax, ay, bx, by, paint)
            }
        }
        if (translucent) canvas.restore()
    }

    companion object {
        /** Jenis goresan yang tampilan tintanya cukup mewakili hasil akhir. */
        fun supports(params: StrokeParams): Boolean {
            if (params.isSmudge || params.alphaLock || params.stabilizer.forceFadeEnabled) return false
            return true
        }
    }
}
