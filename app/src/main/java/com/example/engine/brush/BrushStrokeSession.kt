package com.example.engine.brush

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.DrawingRulerState
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.RulerGeometry
import kotlin.math.max

/** Immutable snapshot of brush/tool settings taken once when a stroke starts. */
data class StrokeParams(
    val docWidth: Int,
    val docHeight: Int,
    val preset: BrushTipPreset,
    val colorArgb: Int,
    val opacity: Float,
    val hardness: Float,
    val spacing: Float,
    val scatter: Float,
    val sizePx: Float,
    val flow: Float = 1f,
    val isEraser: Boolean = false,
    val isSmudge: Boolean = false,
    val alphaLock: Boolean = false,
    val ruler: DrawingRulerState = DrawingRulerState(),
    val stabilizer: BrushStabilizerConfig = BrushStabilizerConfig()
)

/**
 * One live brush/eraser/smudge stroke.
 *
 * The target layer bitmap is copied once at stroke start; all stamps are painted on the worker
 * thread into this working bitmap. The document is updated only once on [takeWorkingBitmap]
 * commit, so preview frames never force a document/composition pass and undo holds the original
 * bitmap untouched.
 */
class BrushStrokeSession(
    val params: StrokeParams,
    sourceBitmap: Bitmap?,
    private val sourceOwned: Boolean = false
) {
    private val docW = params.docWidth.coerceAtLeast(1)
    private val docH = params.docHeight.coerceAtLeast(1)
    private var source: Bitmap? = sourceBitmap

    private var working: Bitmap? = null
    private var canvas: Canvas? = null
    private val context = BrushEngine.BrushContext()
    private val stabilizer = BrushStabilizer()
    private val isContinuousLineStyle = isContinuousLineStyle(params.preset.styleKind)
    private val effectiveSpacingPx: Float = effectiveSpacingPx(params)
    private val geometry = StrokeGeometry(effectiveSpacingPx)
    private val dirty = RectF()
    private val tmpRect = Rect()
    private var anchorNormX = 0f
    private var anchorNormY = 0f
    private var started = false
    private var finished = false
    private var transferred = false
    private var stampIndex = 0
    private var prevStampX = 0f
    private var prevStampY = 0f
    private var hasPrevStamp = false
    private var smudgeColor = 0
    private var smudgePaint: Paint? = null
    private val smudgeAlphaLockXfer = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    private var smudgeFilterRadius = -1f
    private var smudgeBlurFilter: BlurMaskFilter? = null
    private var maxDim = max(docW, docH).toFloat()

    private val sink = StrokeStampSink { x, y, pressure, traveled ->
        onStamp(x, y, pressure, traveled)
    }

    val workingBitmap: Bitmap? get() = working

    private fun ensureWorking() {
        if (working != null) return
        val src = source
        val canReuseSource = src != null && !src.isRecycled &&
            src.width == docW && src.height == docH &&
            src.config == Bitmap.Config.ARGB_8888
        val w = if (canReuseSource) {
            src!!.copy(Bitmap.Config.ARGB_8888, true)
        } else {
            Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888).also { fresh ->
                if (src != null && !src.isRecycled) {
                    Canvas(fresh).drawBitmap(src, null, Rect(0, 0, docW, docH), null)
                }
            }
        }
        working = w
        canvas = Canvas(w)
    }

    /** Starts the stroke at normalized document coordinates. */
    fun begin(normX: Float, normY: Float, pressure: Float, timestampMs: Long = 0L) {
        if (started) return
        started = true
        ensureWorking()
        val sx = normX.coerceIn(0f, 1f)
        val sy = normY.coerceIn(0f, 1f)
        anchorNormX = sx
        anchorNormY = sy
        stabilizer.reset(sx, sy, timestampMs)
        if (params.isSmudge) {
            val bmp = working
            smudgeColor = if (bmp != null) {
                val px = (sx * (bmp.width - 1)).toInt().coerceIn(0, bmp.width - 1)
                val py = (sy * (bmp.height - 1)).toInt().coerceIn(0, bmp.height - 1)
                bmp.getPixel(px, py)
            } else Color.TRANSPARENT
        }
        geometry.start(sx * docW, sy * docH, pressure, sink)
    }

    /** Adds a raw pointer sample in normalized document coordinates. */
    fun add(normX: Float, normY: Float, pressure: Float, timestampMs: Long = 0L) {
        if (!started || finished) return
        val rawX = normX.coerceIn(0f, 1f)
        val rawY = normY.coerceIn(0f, 1f)
        var inX = rawX
        var inY = rawY
        val stab = params.stabilizer
        if (params.ruler.type == DrawingRulerType.OFF && (stab.isSmoothingActive || stab.forceFadeEnabled)) {
            val advanced = stabilizer.advance(rawX, rawY, stab, timestampMs) ?: return
            inX = advanced.first
            inY = advanced.second
        }
        val (cx, cy) = RulerGeometry.snapStrokePoint(
            ruler = params.ruler,
            startNormX = anchorNormX,
            startNormY = anchorNormY,
            curNormX = inX,
            curNormY = inY,
            docW = docW,
            docH = docH
        )
        geometry.add(cx * docW, cy * docH, pressure, sink)
    }

    /** Flushes the spline tail. The caller then reads [takeDirty] and preview. */
    fun finish() {
        if (!started || finished) return
        finished = true
        geometry.finish(sink)
    }

    /** Copies the dirty area accumulated since the last call into [out] and clears it. */
    fun takeDirty(out: RectF): Boolean {
        if (dirty.isEmpty) return false
        out.set(dirty)
        dirty.setEmpty()
        return true
    }

    val hasDirty: Boolean get() = !dirty.isEmpty

    /** Transfers the working bitmap to the document. Call only after [finish]. */
    fun takeWorkingBitmap(): Bitmap? {
        val w = working
        transferred = true
        working = null
        canvas = null
        return w
    }

    /** Releases the working bitmap if it was not committed. */
    fun dispose() {
        source?.let { if (sourceOwned && it !== working && !it.isRecycled) it.recycle() }
        source = null
        if (!transferred) {
            working?.let { if (!it.isRecycled) it.recycle() }
        }
        working = null
        canvas = null
    }

    private fun onStamp(x: Float, y: Float, pressure: Float, traveledPx: Float) {
        val c = canvas ?: return
        val p = pressure.coerceIn(0.02f, 1f)
        val fade = if (params.stabilizer.forceFadeEnabled) {
            BrushStabilizer.startFadeFactor(traveledPx / maxDim, params.stabilizer)
        } else 1f
        val width = stampWidthPx(params, p, fade)
        val opacity = stampOpacity(params, p, fade)
        val seedBase = stampIndex * 17.13 + x * 0.03 + y * 0.07
        val fromX: Float
        val fromY: Float
        if (!hasPrevStamp) {
            fromX = x
            fromY = y
            drawStampSegment(c, x, y, x, y, width, opacity, seedBase)
            hasPrevStamp = true
        } else {
            fromX = prevStampX
            fromY = prevStampY
            // Skip zero-length segments: avoids alpha stacking at the same pixel.
            val ddx = x - prevStampX
            val ddy = y - prevStampY
            if (ddx * ddx + ddy * ddy > 0.0001f) {
                drawStampSegment(c, prevStampX, prevStampY, x, y, width, opacity, seedBase)
            }
        }
        prevStampX = x
        prevStampY = y
        stampIndex++
        markDirtySegment(fromX, fromY, x, y, width)
    }

    private fun markDirtySegment(x0: Float, y0: Float, x1: Float, y1: Float, width: Float) {
        val pad = if (isContinuousLineStyle && !params.isSmudge) {
            val blurPad = if (params.hardness < 0.88f) width * 0.45f else 0f
            width * 0.72f + blurPad + 6f
        } else {
            width * (1.15f + 1.15f * params.scatter) + 10f
        }
        val left = (minOf(x0, x1) - pad).coerceAtLeast(0f)
        val top = (minOf(y0, y1) - pad).coerceAtLeast(0f)
        val right = (maxOf(x0, x1) + pad).coerceAtMost(docW.toFloat())
        val bottom = (maxOf(y0, y1) + pad).coerceAtMost(docH.toFloat())
        if (right > left && bottom > top) {
            if (dirty.isEmpty) dirty.set(left, top, right, bottom)
            else dirty.union(left, top, right, bottom)
        }
    }

    private fun drawStampSegment(
        canvas: Canvas,
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        width: Float,
        opacity: Float,
        seedBase: Double
    ) {
        if (params.isSmudge) {
            drawSmudge(canvas, x0, y0, x1, y1, width, opacity)
            return
        }
        val ruler = params.ruler
        var copy = 0
        RulerGeometry.forEachSymmetrySegment(ruler, x0, y0, x1, y1, docW.toFloat(), docH.toFloat()) { sx0, sy0, sx1, sy1 ->
            val seed = seedBase + copy * 31.7
            copy++
            if (params.isEraser) {
                EraserEngine.drawSegment(
                    canvas = canvas,
                    preset = params.preset,
                    opacity = opacity,
                    hardness = params.hardness,
                    spacing = params.spacing,
                    scatter = params.scatter,
                    strokeWidth = width,
                    x0 = sx0, y0 = sy0, x1 = sx1, y1 = sy1,
                    alphaLock = params.alphaLock,
                    seedOffset = seed,
                    context = context
                )
            } else {
                BrushEngine.drawSegment(
                    canvas = canvas,
                    preset = params.preset,
                    colorArgb = params.colorArgb,
                    opacity = opacity,
                    hardness = params.hardness,
                    spacing = params.spacing,
                    scatter = params.scatter,
                    strokeWidth = width,
                    x0 = sx0, y0 = sy0, x1 = sx1, y1 = sy1,
                    widthFactor = 1f,
                    isEraser = false,
                    alphaLock = params.alphaLock,
                    seedOffset = seed,
                    context = context
                )
            }
        }
    }

    private fun drawSmudge(
        canvas: Canvas,
        x0: Float, y0: Float,
        x1: Float, y1: Float,
        width: Float,
        opacity: Float
    ) {
        val c = if (Color.alpha(smudgeColor) > 8) smudgeColor else params.colorArgb
        val alphaInt = (opacity * 255f * 0.42f).toInt().coerceIn(10, 140)
        var paint = smudgePaint
        if (paint == null) {
            paint = Paint(Paint.ANTI_ALIAS_FLAG)
            smudgePaint = paint
        }
        val radius = (((width * 0.45f).coerceAtLeast(2f)) * 2f + 0.5f).toInt() * 0.5f
        if (radius != smudgeFilterRadius) {
            smudgeFilterRadius = radius
            smudgeBlurFilter = BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        }
        paint.reset()
        paint.isAntiAlias = true
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = width
        paint.style = if (x0 == x1 && y0 == y1) Paint.Style.FILL else Paint.Style.STROKE
        paint.color = Color.argb(alphaInt, Color.red(c), Color.green(c), Color.blue(c))
        paint.maskFilter = smudgeBlurFilter
        if (params.alphaLock) paint.xfermode = smudgeAlphaLockXfer
        if (paint.style == Paint.Style.FILL) {
            canvas.drawCircle(x1, y1, width * 0.5f, paint)
        } else {
            canvas.drawLine(x0, y0, x1, y1, paint)
        }
    }

    companion object {
        fun isContinuousLineStyle(kind: BrushStyleKind): Boolean = when (kind) {
            BrushStyleKind.SMOOTH_PEN,
            BrushStyleKind.MAPPING_PEN,
            BrushStyleKind.TAPER_PEN,
            BrushStyleKind.BLEED_PEN,
            BrushStyleKind.MARKER,
            BrushStyleKind.PARALLEL_PEN,
            BrushStyleKind.IMPASTO_BRISTLE -> true
            else -> false
        }

        fun effectiveSpacingPx(params: StrokeParams): Float {
            val raw = params.sizePx * params.spacing.coerceIn(0.02f, 1f)
            return when {
                isContinuousLineStyle(params.preset.styleKind) && !params.isSmudge ->
                    // Continuous strokes draw line segments with ROUND caps, so sub-pixel spacing only burns CPU.
                    max(raw, max(2.2f, params.sizePx * 0.22f)).coerceAtMost(max(raw, 10f))
                params.preset.styleKind == BrushStyleKind.AIRBRUSH && !params.isSmudge ->
                    // Preserve smooth airbrush/default-eraser buildup while eliminating sub-pixel stamp storms.
                    max(raw, max(0.95f, params.sizePx * 0.07f)).coerceAtMost(max(raw, 6f))
                else ->
                    max(raw, max(1.5f, params.sizePx * 0.10f)).coerceAtMost(max(raw, 8f))
            }
        }

        fun stampWidthPx(params: StrokeParams, pressure: Float, fade: Float = 1f): Float {
            val p = pressure.coerceIn(0.02f, 1f)
            val adv = params.preset.advanced
            val curvedP = if (adv.customThicknessCurve) {
                adv.evaluateCurve(p, adv.thicknessCurveMidX, adv.thicknessCurveMidY)
            } else p
            val pFactor = if (adv.customThicknessCurve) {
                (0.1f + 0.9f * curvedP)
            } else {
                val strength = adv.pressureThickness.coerceIn(-1f, 1f)
                if (strength >= 0f) {
                    val base = 1f - strength * 0.87f
                    base + (1f - base) * curvedP
                } else {
                    1f + strength * 0.65f * curvedP
                }
            }
            return (params.sizePx * fade * pFactor).coerceIn(1.0f, 420f)
        }

        fun stampOpacity(params: StrokeParams, pressure: Float, fade: Float = 1f): Float {
            val p = pressure.coerceIn(0.02f, 1f)
            val adv = params.preset.advanced
            val curvedP = if (adv.customOpacityCurve) {
                adv.evaluateCurve(p, adv.opacityCurveMidX, adv.opacityCurveMidY)
            } else p
            val pFactor = if (adv.customOpacityCurve) {
                (0.1f + 0.9f * curvedP)
            } else if (kotlin.math.abs(adv.pressureOpacity) > 0.01f) {
                val strength = adv.pressureOpacity.coerceIn(-1f, 1f)
                if (strength >= 0f) (1f - strength * 0.85f) + strength * 0.85f * curvedP
                else (1f + strength * 0.7f * curvedP)
            } else {
                (0.5f + 0.5f * curvedP)
            }
            return (params.opacity * (0.35f + 0.65f * fade) * pFactor * params.flow * adv.patternOpacity.coerceIn(0.05f, 1f))
                .coerceIn(0.02f, 1f)
        }
    }
}
