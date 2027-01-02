package com.example.engine.brush

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Allocation-light Android Canvas brush tip renderer used by live painting, the new stroke
 * pipeline, and the Brush Picker preview strips.
 *
 * Every temporary [Paint], [RectF] and gradient lives in a reusable [BrushContext]. Painting a
 * segment creates no Paint, Path, Rect or Shader objects while brush parameters stay the same.
 */
object BrushEngine {

    /** Reusable scratch objects for one rendering thread/session. */
    class BrushContext {
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val paintA = Paint(Paint.ANTI_ALIAS_FLAG)
        val paintB = Paint(Paint.ANTI_ALIAS_FLAG)
        val paintC = Paint(Paint.ANTI_ALIAS_FLAG)
        val path = Path()
        val rect = RectF()
        val oval = RectF()
        val nibRect = RectF()
        private val dstOut = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        private val srcAtop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        private var cachedBlendMode: com.example.engine.model.BrushBlendModeOption? = null
        private var cachedBlendXfer: PorterDuffXfermode? = null
        private val gradientMatrix = Matrix()
        private var cachedShader: RadialGradient? = null
        private var keyA = Int.MIN_VALUE
        private var keyB = Int.MIN_VALUE
        private var keyC = Int.MIN_VALUE
        private var keyD = Int.MIN_VALUE
        private var keyE = Float.NaN
        private var cachedBlurKey = -1
        private var cachedBlur: BlurMaskFilter? = null

        fun reset() {
            basePaint.reset()
            basePaint.isAntiAlias = true
            paintA.reset()
            paintA.isAntiAlias = true
            paintB.reset()
            paintB.isAntiAlias = true
            paintC.reset()
            paintC.isAntiAlias = true
            path.reset()
            rect.setEmpty()
            oval.setEmpty()
            nibRect.setEmpty()
        }

        fun eraserXfer(): PorterDuffXfermode = dstOut
        fun alphaLockXfer(): PorterDuffXfermode = srcAtop

        fun blendXfer(mode: com.example.engine.model.BrushBlendModeOption): PorterDuffXfermode? {
            if (mode == com.example.engine.model.BrushBlendModeOption.NORMAL) return null
            if (cachedBlendMode == mode && cachedBlendXfer != null) return cachedBlendXfer
            val pd = when (mode) {
                com.example.engine.model.BrushBlendModeOption.MULTIPLY -> PorterDuff.Mode.MULTIPLY
                com.example.engine.model.BrushBlendModeOption.SCREEN -> PorterDuff.Mode.SCREEN
                com.example.engine.model.BrushBlendModeOption.OVERLAY -> PorterDuff.Mode.OVERLAY
                com.example.engine.model.BrushBlendModeOption.DARKEN -> PorterDuff.Mode.DARKEN
                com.example.engine.model.BrushBlendModeOption.LIGHTEN -> PorterDuff.Mode.LIGHTEN
                com.example.engine.model.BrushBlendModeOption.ADD -> PorterDuff.Mode.ADD
                com.example.engine.model.BrushBlendModeOption.SOFT_LIGHT -> PorterDuff.Mode.OVERLAY
                com.example.engine.model.BrushBlendModeOption.NORMAL -> return null
            }
            return PorterDuffXfermode(pd).also {
                cachedBlendMode = mode
                cachedBlendXfer = it
            }
        }

        /** Returns a reused BlurMaskFilter quantized to 0.5px steps so Skia keeps the mask cache hot. */
        fun blur(radiusPx: Float): BlurMaskFilter {
            val clamped = radiusPx.coerceAtLeast(0.5f)
            val key = (clamped * 2f + 0.5f).toInt()
            val existing = cachedBlur
            if (existing != null && cachedBlurKey == key) return existing
            val created = BlurMaskFilter(key * 0.5f, BlurMaskFilter.Blur.NORMAL)
            cachedBlur = created
            cachedBlurKey = key
            return created
        }

        /** Returns a reused radial gradient centered at [cx],[cy] that spans [radius]. */
        fun radial(cx: Float, cy: Float, radius: Float, c0: Int, c1: Int, c2: Int, midStop: Float): Shader {
            val qRadius = (radius.coerceAtLeast(1f) * 2f + 0.5f).toInt() * 0.5f
            val rBits = qRadius.toRawBits()
            if (cachedShader == null || keyA != c0 || keyB != c1 || keyC != c2 || keyD != rBits ||
                keyE != midStop
            ) {
                cachedShader = RadialGradient(
                    0f, 0f, qRadius,
                    intArrayOf(c0, c1, c2),
                    floatArrayOf(0f, midStop, 1f),
                    Shader.TileMode.CLAMP
                )
                keyA = c0; keyB = c1; keyC = c2; keyD = rBits
                keyE = midStop
            }
            gradientMatrix.setTranslate(cx, cy)
            cachedShader?.setLocalMatrix(gradientMatrix)
            return cachedShader!!
        }
    }

    fun drawSegment(
        canvas: Canvas,
        preset: BrushTipPreset,
        colorArgb: Int,
        opacity: Float,
        hardness: Float,
        spacing: Float,
        scatter: Float,
        strokeWidth: Float,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        widthFactor: Float = 1f,
        isEraser: Boolean = false,
        alphaLock: Boolean = false,
        seedOffset: Double = 0.0,
        context: BrushContext = BrushContext()
    ) {
        context.reset()
        val adv = preset.advanced
        val thickJit = if (adv.thicknessJitter > 0.01f) {
            1f - adv.thicknessJitter * pseudoRand(x0, y0, seedOffset + 5.7) * 0.72f
        } else 1f
        val w = (strokeWidth * widthFactor * thickJit).coerceAtLeast(1.0f)
        val opacJit = if (adv.opacityJitter > 0.01f) {
            1f - adv.opacityJitter * pseudoRand(x0, y1, seedOffset + 9.2) * 0.82f
        } else 1f
        val texMod = if (adv.texturePattern != com.example.engine.model.BrushTexturePattern.NONE && adv.textureOpacity > 0.02f) {
            val rawTex = when (adv.texturePattern) {
                com.example.engine.model.BrushTexturePattern.PAPER -> pseudoRand(x1 * 0.45f / adv.textureScale, y1 * 0.45f / adv.textureScale, 1.3)
                com.example.engine.model.BrushTexturePattern.CANVAS -> (kotlin.math.sin((x1 / (3.2f * adv.textureScale)).toDouble()) * kotlin.math.cos((y1 / (3.2f * adv.textureScale)).toDouble()) * 0.5 + 0.5).toFloat()
                com.example.engine.model.BrushTexturePattern.NOISE -> pseudoRand(x1 / adv.textureScale, y1 / adv.textureScale, seedOffset + 2.9)
                com.example.engine.model.BrushTexturePattern.HALFTONE -> {
                    val cell = 6f * adv.textureScale
                    val lx = ((x1 % cell) + cell) % cell / cell - 0.5f
                    val ly = ((y1 % cell) + cell) % cell / cell - 0.5f
                    (1f - hypot(lx, ly) * 1.8f).coerceIn(0f, 1f)
                }
                com.example.engine.model.BrushTexturePattern.HATCH -> (kotlin.math.sin(((x1 + y1) / (4.0f * adv.textureScale)).toDouble()) * 0.5 + 0.5).toFloat()
                com.example.engine.model.BrushTexturePattern.NONE -> 1f
            }
            val pattern = if (adv.textureInvert) 1f - rawTex else rawTex
            1f - adv.textureOpacity * (1f - pattern) * 0.78f
        } else 1f
        val alphaInt = (opacity.coerceIn(0.02f, 1f) * opacJit * texMod * 255f).toInt().coerceIn(4, 255)
        var r = Color.red(colorArgb)
        var g = Color.green(colorArgb)
        var b = Color.blue(colorArgb)
        if (!isEraser && adv.jitterColorEnabled) {
            val mix = pseudoRand(x1, y1, seedOffset + 41.3)
            r = (r + (Color.red(adv.jitterColorArgb) - r) * mix).toInt().coerceIn(0, 255)
            g = (g + (Color.green(adv.jitterColorArgb) - g) * mix).toInt().coerceIn(0, 255)
            b = (b + (Color.blue(adv.jitterColorArgb) - b) * mix).toInt().coerceIn(0, 255)
        }
        if (!isEraser && adv.brightnessJitter > 0.01f) {
            val delta = (pseudoRand(y0, x1, seedOffset + 19.7) - 0.5f) * 2f * adv.brightnessJitter * 0.45f
            r = (r + delta * 255f).toInt().coerceIn(0, 255)
            g = (g + delta * 255f).toInt().coerceIn(0, 255)
            b = (b + delta * 255f).toInt().coerceIn(0, 255)
        }
        val hard = hardness.coerceIn(0.05f, 1f)
        val extraBlurPx = if (adv.blurAmount > 0.01f || adv.blurJitter > 0.01f) {
            (w * (adv.blurAmount * 0.55f + adv.blurJitter * pseudoRand(x1, y0, seedOffset + 13.3) * 0.35f)).coerceAtLeast(0.6f)
        } else 0f

        val basePaint = context.basePaint.apply {
            isAntiAlias = adv.antialias
            isDither = true
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.strokeWidth = w
            if (isEraser) {
                xfermode = context.eraserXfer()
                color = Color.argb(alphaInt, 0, 0, 0)
                if (extraBlurPx > 0f) {
                    maskFilter = context.blur(extraBlurPx)
                }
            } else {
                color = Color.argb(alphaInt, r, g, b)
                if (alphaLock) {
                    xfermode = context.alphaLockXfer()
                } else {
                    context.blendXfer(adv.blendMode)?.let { xfermode = it }
                }
                if (extraBlurPx > 0f) {
                    maskFilter = context.blur(extraBlurPx)
                }
            }
        }

        val dx = x1 - x0
        val dy = y1 - y0
        val dist = hypot(dx, dy)

        if (adv.strokeMode == com.example.engine.model.BrushStrokeMode.DUAL) {
            val dualPaint = context.paintC.apply {
                isAntiAlias = adv.antialias
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                this.strokeWidth = w * 1.48f
                color = Color.argb((alphaInt * 0.24f).toInt().coerceIn(4, 140), r, g, b)
                if (isEraser) xfermode = context.eraserXfer()
                maskFilter = context.blur((w * 0.16f).coerceAtLeast(1f))
            }
            if (dist < 0.5f) {
                dualPaint.style = Paint.Style.FILL
                canvas.drawCircle(x1, y1, w * 0.74f, dualPaint)
            } else {
                canvas.drawLine(x0, y0, x1, y1, dualPaint)
            }
        } else if (adv.strokeMode == com.example.engine.model.BrushStrokeMode.WATERCOLOR) {
            val wcPaint = context.paintC.apply {
                isAntiAlias = adv.antialias
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                this.strokeWidth = w * 1.18f
                color = Color.argb((alphaInt * 0.18f).toInt().coerceIn(4, 110), r, g, b)
                if (isEraser) xfermode = context.eraserXfer()
                maskFilter = context.blur((w * 0.20f).coerceAtLeast(1f))
            }
            if (dist < 0.5f) {
                wcPaint.style = Paint.Style.FILL
                canvas.drawCircle(x1, y1, w * 0.59f, wcPaint)
            } else {
                canvas.drawLine(x0, y0, x1, y1, wcPaint)
            }
        }

        when (preset.styleKind) {
            BrushStyleKind.SMOOTH_PEN,
            BrushStyleKind.MAPPING_PEN,
            BrushStyleKind.TAPER_PEN -> {
                basePaint.style = Paint.Style.STROKE
                if (hard < 0.80f || extraBlurPx > 0f) {
                    val baseBlur = if (hard < 0.80f) (w * 0.24f * (1f - hard)).coerceAtLeast(0.8f) else 0f
                    basePaint.maskFilter = context.blur(maxOf(baseBlur, extraBlurPx))
                }
                if (dist < 0.5f) {
                    basePaint.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * 0.5f, basePaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, basePaint)
                }
            }

            BrushStyleKind.BLEED_PEN -> {
                val bleed = preset.bleedAmount.coerceIn(0.25f, 1f)
                val haloPaint = context.paintA.apply {
                    isAntiAlias = true
                    set(basePaint)
                    style = Paint.Style.STROKE
                    this.strokeWidth = w * (1f + 0.9f * bleed)
                    color = Color.argb((alphaInt * 0.28f * bleed).toInt().coerceIn(4, 120), r, g, b)
                    maskFilter = context.blur((w * 0.55f * bleed).coerceAtLeast(1.5f))
                }
                if (dist < 0.5f) {
                    haloPaint.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * (0.5f + 0.45f * bleed), haloPaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, haloPaint)
                }

                val speckPaint = context.paintB.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                val steps = (dist / (w * 0.55f).coerceAtLeast(2.5f)).toInt().coerceIn(1, 20)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val px = x0 + dx * t
                    val py = y0 + dy * t
                    val s = pseudoRand(px, py, i * 13.7 + seedOffset)
                    if (s > 0.42f) {
                        val ang = s * PI * 2.0
                        val off = w * (0.35f + (s - 0.42f) * 0.8f * bleed)
                        speckPaint.color = Color.argb((alphaInt * 0.35f).toInt().coerceIn(6, 130), r, g, b)
                        canvas.drawCircle(px + cos(ang).toFloat() * off, py + sin(ang).toFloat() * off, (w * 0.16f).coerceAtLeast(0.8f), speckPaint)
                    }
                }

                basePaint.style = Paint.Style.STROKE
                if (dist < 0.5f) {
                    basePaint.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * 0.5f, basePaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, basePaint)
                }
            }

            BrushStyleKind.CALLIGRAPHY -> {
                val baseAngle = if (adv.followRotation && dist > 0.6f) {
                    Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                } else preset.nibAngleDeg
                val angleJit = if (adv.angleJitter > 0.01f) {
                    (pseudoRand(x0, y1, seedOffset + 23.4) - 0.5f) * 180f * adv.angleJitter
                } else 0f
                val angle = baseAngle + angleJit
                val aspect = preset.aspectRatio.coerceIn(0.16f, 0.65f)
                val step = (w * 0.12f).coerceIn(0.8f, 3.0f)
                val steps = (dist / step).toInt().coerceIn(1, 96)
                val nibPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = adv.antialias
                    style = Paint.Style.FILL
                    color = Color.argb(alphaInt, r, g, b)
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                    else context.blendXfer(adv.blendMode)?.let { xfermode = it }
                    if (extraBlurPx > 0f) maskFilter = context.blur(extraBlurPx)
                }
                val halfLen = w * 0.55f
                val halfThick = (w * 0.55f * aspect).coerceAtLeast(0.9f)
                val oval = context.oval
                oval.set(-halfLen, -halfThick, halfLen, halfThick)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val px = x0 + dx * t
                    val py = y0 + dy * t
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(angle)
                    canvas.drawOval(oval, nibPaint)
                    canvas.restore()
                }
            }

            BrushStyleKind.FLAT_BRUSH -> {
                val strokeAngle = if (dist > 0.6f) Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() else preset.nibAngleDeg
                val aspect = preset.aspectRatio.coerceIn(0.22f, 0.55f)
                val step = (w * 0.14f).coerceIn(0.9f, 3.2f)
                val steps = (dist / step).toInt().coerceIn(1, 90)
                val nibPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    color = Color.argb((alphaInt * 0.86f).toInt().coerceIn(8, 255), r, g, b)
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                val halfL = (w * 0.52f * aspect).coerceAtLeast(1.2f)
                val halfW = w * 0.56f
                val rect = context.nibRect
                rect.set(-halfL, -halfW, halfL, halfW)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val px = x0 + dx * t
                    val py = y0 + dy * t
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(strokeAngle + 18f)
                    canvas.drawRoundRect(rect, halfL * 0.4f, halfL * 0.4f, nibPaint)
                    canvas.restore()
                }
            }

            BrushStyleKind.IMPASTO_BRISTLE -> {
                val len = dist.coerceAtLeast(0.01f)
                val nx = if (dist > 0.2f) -dy / len else 0f
                val ny = if (dist > 0.2f) dx / len else 1f
                val lanes = 7
                val bristlePaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                for (l in 0 until lanes) {
                    val f = (l.toFloat() / (lanes - 1)) - 0.5f
                    val off = f * w * 0.78f
                    val jitter = (pseudoRand(l * 11f, seedOffset.toFloat(), 3.1) - 0.5f) * 0.25f
                    val lw = (w / lanes * (1.28f + jitter)).coerceAtLeast(1.0f)
                    val la = (alphaInt * (0.52f + (1f - kotlin.math.abs(f) * 1.1f) * 0.42f)).toInt().coerceIn(8, 255)
                    bristlePaint.strokeWidth = lw
                    bristlePaint.color = Color.argb(la, r, g, b)
                    canvas.drawLine(x0 + nx * off, y0 + ny * off, x1 + nx * off, y1 + ny * off, bristlePaint)
                }
            }

            BrushStyleKind.AIRBRUSH -> {
                if (hard >= 0.92f) {
                    basePaint.style = Paint.Style.STROKE
                    if (dist < 0.5f) {
                        basePaint.style = Paint.Style.FILL
                        canvas.drawCircle(x1, y1, w * 0.5f, basePaint)
                    } else {
                        canvas.drawLine(x0, y0, x1, y1, basePaint)
                    }
                    return
                }
                val radius = (w * (0.5f + (1f - hard) * 0.65f)).coerceAtLeast(2f)
                val step = (radius * 0.14f).coerceIn(1.0f, 6.0f)
                val steps = (dist / step).toInt().coerceIn(1, 64)
                val coreAlpha = (alphaInt * (0.14f + hard * 0.22f)).toInt().coerceIn(4, 140)
                val midAlpha = (coreAlpha * (0.45f + (1f - hard) * 0.2f)).toInt().coerceIn(2, 110)
                val airPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                val midStop = hard.coerceIn(0.1f, 0.96f)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    airPaint.shader = context.radial(
                        cx, cy, radius,
                        Color.argb(coreAlpha, r, g, b),
                        Color.argb(midAlpha, r, g, b),
                        Color.argb(0, r, g, b),
                        midStop
                    )
                    canvas.drawCircle(cx, cy, radius, airPaint)
                }
                airPaint.shader = null
            }

            BrushStyleKind.AIRBRUSH_PARTICLE -> {
                val radius = (w * 0.72f).coerceAtLeast(3f)
                val mistPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                val steps = (dist / (radius * 0.28f).coerceAtLeast(2f)).toInt().coerceIn(1, 48)
                val spread = radius * (0.65f + scatter * 0.75f)
                val dots = (3 + (w / 10f).toInt()).coerceIn(3, 12)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    for (k in 0 until dots) {
                        val s1 = pseudoRand(cx + k * 7.3f, cy, seedOffset + i * 3.1 + k)
                        val s2 = pseudoRand(cy, cx + k * 5.9f, seedOffset + i * 1.7 + k * 2.3)
                        val ang = s1 * PI * 2.0
                        val rr = spread * kotlin.math.sqrt(s2.toDouble()).toFloat()
                        val dotR = (0.7f + (1f - s2) * (w * 0.085f).coerceAtLeast(1.1f))
                        val da = (alphaInt * (0.18f + (1f - s2) * 0.52f)).toInt().coerceIn(8, 220)
                        mistPaint.color = Color.argb(da, r, g, b)
                        canvas.drawCircle(cx + cos(ang).toFloat() * rr, cy + sin(ang).toFloat() * rr, dotR, mistPaint)
                    }
                }
            }

            BrushStyleKind.PENCIL_GRAIN -> {
                val grain = preset.grainStrength.coerceIn(0.25f, 1f)
                val under = context.paintA.apply {
                    isAntiAlias = true
                    set(basePaint)
                    style = Paint.Style.STROKE
                    this.strokeWidth = w
                    color = Color.argb((alphaInt * 0.42f).toInt().coerceIn(8, 175), r, g, b)
                    maskFilter = context.blur((w * 0.14f).coerceAtLeast(0.6f))
                }
                if (dist < 0.4f) {
                    under.style = Paint.Style.FILL
                    canvas.drawCircle(x1, y1, w * 0.5f, under)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, under)
                }

                val toothPaint = context.paintB.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                val step = (w * 0.22f).coerceIn(0.9f, 2.5f)
                val steps = (dist / step).toInt().coerceIn(1, 80)
                val perStep = 5
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    for (k in 0 until perStep) {
                        val s1 = pseudoRand(cx, cy + k * 4.1f, seedOffset + i + k * 17.0)
                        val s2 = pseudoRand(cy + k * 2.9f, cx, seedOffset + i * 5.0 + k)
                        val offR = (s1 - 0.5f) * w * 0.88f
                        val offT = (s2 - 0.5f) * w * 0.42f
                        val dr = (w * (0.14f + 0.14f * s1)).coerceAtLeast(0.75f)
                        val ta = (alphaInt * grain * (0.28f + 0.44f * s2)).toInt().coerceIn(8, 220)
                        toothPaint.color = Color.argb(ta, r, g, b)
                        canvas.drawCircle(cx + offR, cy + offT, dr, toothPaint)
                    }
                }
            }

            BrushStyleKind.CHARCOAL -> {
                val grain = preset.grainStrength.coerceIn(0.35f, 1f)
                val len = dist.coerceAtLeast(0.01f)
                val nx = if (dist > 0.2f) -dy / len else 0f
                val ny = if (dist > 0.2f) dx / len else 1f
                val under = context.paintA.apply {
                    isAntiAlias = true
                    set(basePaint)
                    style = Paint.Style.STROKE
                    this.strokeWidth = w * 0.9f
                    color = Color.argb((alphaInt * 0.24f).toInt().coerceIn(6, 130), r, g, b)
                    maskFilter = context.blur((w * 0.22f).coerceAtLeast(1f))
                }
                if (dist >= 0.4f) canvas.drawLine(x0, y0, x1, y1, under)

                val fiberPaint = context.paintB.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                val step = (w * 0.24f).coerceIn(1.1f, 3.6f)
                val steps = (dist / step).toInt().coerceIn(1, 64)
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    for (k in 0 until 7) {
                        val s1 = pseudoRand(cx + k * 3.7f, cy, seedOffset + i * 2.1 + k * 9.3)
                        val s2 = pseudoRand(cy, cx + k * 8.1f, seedOffset + i * 4.3 + k)
                        val band = (s1 - 0.5f) * w * 1.04f
                        val da = (alphaInt * grain * (0.20f + 0.50f * s2)).toInt().coerceIn(6, 200)
                        val rr = (w * (0.11f + 0.16f * s2)).coerceAtLeast(0.8f)
                        fiberPaint.color = Color.argb(da, r, g, b)
                        canvas.drawCircle(cx + nx * band, cy + ny * band, rr, fiberPaint)
                    }
                }
            }

            BrushStyleKind.WATERCOLOR_WET -> {
                val radius = (w * 0.62f).coerceAtLeast(2.5f)
                val step = (radius * 0.18f).coerceIn(1.1f, 5.0f)
                val steps = (dist / step).toInt().coerceIn(1, 64)
                val edgeAlpha = (alphaInt * 0.22f).toInt().coerceIn(6, 110)
                val fillAlpha = (alphaInt * 0.13f).toInt().coerceIn(4, 85)
                val washPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    val wobble = 0.92f + pseudoRand(cx, cy, seedOffset + i) * 0.16f
                    val cr = radius * wobble
                    washPaint.shader = context.radial(
                        cx, cy, cr,
                        Color.argb(fillAlpha, r, g, b),
                        Color.argb(edgeAlpha, r, g, b),
                        Color.argb(0, r, g, b),
                        0.72f
                    )
                    canvas.drawCircle(cx, cy, cr, washPaint)
                }
                washPaint.shader = null
            }

            BrushStyleKind.MARKER -> {
                val markerAlpha = (alphaInt * 0.62f).toInt().coerceIn(12, 210)
                val mPaint = context.paintA.apply {
                    isAntiAlias = true
                    set(basePaint)
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.SQUARE
                    color = Color.argb(markerAlpha, r, g, b)
                    if (hard < 0.75f) {
                        maskFilter = context.blur((w * 0.08f).coerceAtLeast(0.6f))
                    }
                }
                if (dist < 0.4f) {
                    mPaint.style = Paint.Style.FILL
                    canvas.drawRect(x1 - w * 0.48f, y1 - w * 0.48f, x1 + w * 0.48f, y1 + w * 0.48f, mPaint)
                } else {
                    canvas.drawLine(x0, y0, x1, y1, mPaint)
                }
            }

            BrushStyleKind.PARALLEL_PEN -> {
                val len = dist.coerceAtLeast(0.01f)
                val nx = if (dist > 0.2f) -dy / len else 0f
                val ny = if (dist > 0.2f) dx / len else 1f
                val off = w * 0.34f
                val linePaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    set(basePaint)
                    style = Paint.Style.STROKE
                    this.strokeWidth = (w * 0.26f).coerceAtLeast(1.1f)
                }
                canvas.drawLine(x0 + nx * off, y0 + ny * off, x1 + nx * off, y1 + ny * off, linePaint)
                canvas.drawLine(x0 - nx * off, y0 - ny * off, x1 - nx * off, y1 - ny * off, linePaint)
            }

            BrushStyleKind.SPLATTER -> {
                val steps = (dist / (w * 0.55f).coerceAtLeast(4f)).toInt().coerceIn(1, 32)
                val dropPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    for (k in 0 until 4) {
                        val s1 = pseudoRand(cx + k * 9.1f, cy, seedOffset + i * 7.3 + k)
                        val s2 = pseudoRand(cy, cx + k * 6.7f, seedOffset + i * 3.1 + k * 5.2)
                        val s3 = pseudoRand(cx + k, cy + i, seedOffset + k * 11.7)
                        val ang = s1 * PI * 2.0
                        val off = s2 * w * (0.9f + scatter * 1.1f)
                        val dr = when {
                            s3 > 0.86f -> w * 0.28f
                            s3 > 0.48f -> w * 0.14f
                            else -> w * 0.065f
                        }.coerceAtLeast(0.8f)
                        dropPaint.color = Color.argb((alphaInt * (0.65f + s3 * 0.35f)).toInt().coerceIn(20, 255), r, g, b)
                        canvas.drawCircle(cx + cos(ang).toFloat() * off, cy + sin(ang).toFloat() * off, dr, dropPaint)
                    }
                }
            }

            BrushStyleKind.SOFT_GLOW -> {
                val radius = (w * 0.9f).coerceAtLeast(4f)
                val step = (radius * 0.18f).coerceIn(1.5f, 6f)
                val steps = (dist / step).toInt().coerceIn(1, 48)
                val glowPaint = context.paintA.apply {
                    reset()
                    isAntiAlias = true
                    style = Paint.Style.FILL
                    if (isEraser) xfermode = context.eraserXfer()
                    else if (alphaLock) xfermode = context.alphaLockXfer()
                }
                for (i in 0..steps) {
                    val t = if (steps == 0) 0f else i.toFloat() / steps.toFloat()
                    val cx = x0 + dx * t
                    val cy = y0 + dy * t
                    glowPaint.shader = context.radial(
                        cx, cy, radius,
                        Color.argb((alphaInt * 0.55f).toInt().coerceIn(10, 200), 255, 255, 255),
                        Color.argb((alphaInt * 0.35f).toInt().coerceIn(8, 160), r, g, b),
                        Color.argb(0, r, g, b),
                        0.38f
                    )
                    canvas.drawCircle(cx, cy, radius, glowPaint)
                }
                glowPaint.shader = null
            }
        }
    }

    /**
     * Renders a crisp S-curve preview bitmap using the same renderer as live strokes.
     */
    fun renderPreviewBitmap(
        preset: BrushTipPreset,
        widthPx: Int,
        heightPx: Int,
        inkColorArgb: Int = 0xFF14161A.toInt()
    ): Bitmap {
        val w = widthPx.coerceAtLeast(48)
        val h = heightPx.coerceAtLeast(24)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val padX = w * 0.06f
        val spanX = w - padX * 2f
        val midY = h * 0.52f
        val ampY = h * 0.25f

        val rawScaled = when (preset.styleKind) {
            BrushStyleKind.AIRBRUSH,
            BrushStyleKind.AIRBRUSH_PARTICLE,
            BrushStyleKind.WATERCOLOR_WET,
            BrushStyleKind.SOFT_GLOW -> (h * 0.34f + (preset.diameterPx / 100f) * h * 0.22f).coerceIn(h * 0.26f, h * 0.60f)
            BrushStyleKind.CHARCOAL,
            BrushStyleKind.FLAT_BRUSH,
            BrushStyleKind.IMPASTO_BRISTLE -> (h * 0.24f + (preset.diameterPx / 80f) * h * 0.16f).coerceIn(h * 0.20f, h * 0.44f)
            BrushStyleKind.PARALLEL_PEN -> (h * 0.24f).coerceIn(6f, 16f)
            else -> (h * 0.075f + (preset.diameterPx / 60f) * h * 0.24f).coerceIn(2.6f, h * 0.38f)
        }

        val segments = 96
        val ptsX = FloatArray(segments + 1)
        val ptsY = FloatArray(segments + 1)
        for (i in 0..segments) {
            val t = i.toFloat() / segments.toFloat()
            ptsX[i] = padX + spanX * t
            ptsY[i] = midY - sin(t * PI.toFloat() * 2.0f) * ampY
        }

        val adv = preset.advanced
        val usesCustomTaper = adv.startThickness > 0.005f || adv.endThickness > 0.005f
        val taper = when {
            usesCustomTaper -> 1f
            preset.styleKind == BrushStyleKind.TAPER_PEN ||
                preset.styleKind == BrushStyleKind.BLEED_PEN ||
                preset.styleKind == BrushStyleKind.MAPPING_PEN -> maxOf(preset.taperAmount, 0.88f)
            preset.styleKind == BrushStyleKind.SMOOTH_PEN ||
                preset.styleKind == BrushStyleKind.PENCIL_GRAIN -> maxOf(preset.taperAmount, 0.62f)
            else -> preset.taperAmount.coerceIn(0f, 0.85f)
        }

        // One reusable context for the whole strip: no Paint allocation per segment.
        val context = BrushContext()
        for (i in 0 until segments) {
            val t = (i + 0.5f) / segments.toFloat()
            val envelope = sin(t * PI.toFloat()).coerceIn(0f, 1f)
            val widthFactor = if (usesCustomTaper) {
                val startEnv = (t / adv.fadeInLength.coerceAtLeast(0.08f)).coerceIn(0f, 1f)
                val endEnv = ((1f - t) / adv.fadeOutLength.coerceAtLeast(0.08f)).coerceIn(0f, 1f)
                val fStart = adv.startThickness + (1f - adv.startThickness) * startEnv
                val fEnd = adv.endThickness + (1f - adv.endThickness) * endEnv
                minOf(fStart, fEnd).coerceIn(0.08f, 1f)
            } else {
                (1f - taper) + taper * (0.12f + 0.88f * Math.pow(envelope.toDouble(), 0.72).toFloat())
            }
            val opacRamp = if (t < 0.5f) {
                adv.startOpacity + (1f - adv.startOpacity) * (t * 2f)
            } else {
                1f + (adv.endOpacity - 1f) * ((t - 0.5f) * 2f)
            }
            val baseOpacity = if (preset.styleKind == BrushStyleKind.AIRBRUSH) {
                (preset.opacity * (0.35f + 0.65f * envelope)).coerceIn(0.12f, 1f)
            } else {
                preset.opacity.coerceIn(0.35f, 1f)
            }
            val opacity = (baseOpacity * opacRamp).coerceIn(0.05f, 1f)
            drawSegment(
                canvas = canvas,
                preset = preset,
                colorArgb = inkColorArgb,
                opacity = opacity,
                hardness = preset.hardness,
                spacing = preset.spacing,
                scatter = preset.scatter,
                strokeWidth = rawScaled,
                x0 = ptsX[i],
                y0 = ptsY[i],
                x1 = ptsX[i + 1],
                y1 = ptsY[i + 1],
                widthFactor = widthFactor,
                seedOffset = preset.id.hashCode().toDouble() * 0.001 + i * 0.37,
                context = context
            )
        }

        if (preset.diameterPx <= 5f && preset.styleKind == BrushStyleKind.MAPPING_PEN) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = inkColorArgb }
            canvas.drawPath(Path().apply { addCircle(ptsX[0], ptsY[0], 0.9f, Path.Direction.CW) }, p)
        }

        return bmp
    }

    private fun pseudoRand(x: Float, y: Float, seed: Double): Float {
        val v = sin(x * 12.9898 + y * 78.233 + seed * 37.719) * 43758.5453
        return (v - kotlin.math.floor(v)).toFloat().coerceIn(0f, 1f)
    }
}
