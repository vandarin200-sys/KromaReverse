package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import com.example.engine.model.BevelDirection
import com.example.engine.model.BlendMode
import com.example.engine.model.ContourCurve
import com.example.engine.model.GradientColorStop
import com.example.engine.model.GradientInterpolation
import com.example.engine.model.GradientOpacityStop
import com.example.engine.model.GradientOverlayStyle
import com.example.engine.model.InnerGlowSource
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.StrokeFillType
import com.example.engine.model.StrokePosition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Alpha-silhouette-aware non-destructive Photoshop Layer Styles rendering engine.
 * Renders all 10 effects (Drop Shadow, Inner Shadow, Outer Glow, Inner Glow, Bevel & Emboss,
 * Satin, Color Overlay, Gradient Overlay, Pattern Overlay, Stroke) + Blend If without ever
 * mutating the source bitmap. Includes procedural Pattern tile generation & live preview thumbnails.
 */
object LayerStyleRenderer {

    private val patternCache = LinkedHashMap<String, Bitmap>(12, 0.75f, true)
    private val embeddedPatternCache = LinkedHashMap<String, Bitmap>(16, 0.75f, true)

    @Volatile
    private var patternCacheDir: java.io.File? = null

    /** Enables on-disk persistence for embedded ASL patterns so Pattern Overlay survives app restarts. */
    @Synchronized
    fun setPatternCacheDir(dir: java.io.File) {
        runCatching { if (!dir.exists()) dir.mkdirs() }
        patternCacheDir = dir
    }

    /** Reloads previously persisted embedded patterns (keyed by Photoshop pattern UUID). */
    @Synchronized
    fun loadPersistedPatterns() {
        val dir = patternCacheDir ?: return
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return
        for (f in files) {
            if (!f.isFile || !f.name.endsWith(".png", ignoreCase = true)) continue
            val id = f.nameWithoutExtension
            if (embeddedPatternCache[id]?.isRecycled == false) continue
            runCatching {
                val bmp = android.graphics.BitmapFactory.decodeFile(f.absolutePath) ?: return@runCatching
                if (bmp.width > 0 && bmp.height > 0) {
                    embeddedPatternCache[id] = bmp
                    while (embeddedPatternCache.size > 64) {
                        val oldest = embeddedPatternCache.keys.firstOrNull() ?: break
                        embeddedPatternCache.remove(oldest)
                    }
                }
            }
        }
    }

    @Synchronized
    fun registerEmbeddedPattern(id: String, bitmap: Bitmap) {
        if (id.isBlank() || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return
        embeddedPatternCache[id] = bitmap
        while (embeddedPatternCache.size > 64) {
            val oldest = embeddedPatternCache.keys.firstOrNull() ?: break
            embeddedPatternCache.remove(oldest)
        }
        val dir = patternCacheDir ?: return
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            val safe = id.replace(Regex("[^A-Za-z0-9_.-]"), "_").take(80)
            val out = java.io.File(dir, "$safe.png")
            if (!out.exists() || out.length() == 0L) {
                java.io.FileOutputStream(out).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Synchronized
    fun getEmbeddedPattern(id: String?): Bitmap? {
        if (id.isNullOrBlank()) return null
        return embeddedPatternCache[id]?.takeIf { !it.isRecycled }
    }

    /** Renders the under-layer effects (Drop Shadow + Outer Glow + Outer Stroke) into a transparent canvas sized w×h. */
    fun renderUnderEffects(
        alphaSource: Bitmap,
        style: LayerStyleSpec,
        scale: Float
    ): Bitmap? {
        val hasOuterStroke = (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE) ||
            style.extraStrokes.any { it.position != StrokePosition.INSIDE }
        if (!style.dropShadowEnabled && style.extraDropShadows.isEmpty() && !style.outerGlowEnabled && !hasOuterStroke) return null

        val w = alphaSource.width
        val h = alphaSource.height
        val bounds = opaqueBounds(alphaSource) ?: return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        // Only the layer's visible area plus the effects' reach needs work/memory.
        // Full-canvas transparent layers previously forced tens of MB of temp bitmaps/arrays per layer.
        val reach = underEffectsReach(style, scale)
        val left = (bounds[0] - reach).coerceIn(0f, w.toFloat()).toInt()
        val top = (bounds[1] - reach).coerceIn(0f, h.toFloat()).toInt()
        val right = (bounds[2] + reach).coerceIn(0f, w.toFloat()).toInt()
        val bottom = (bounds[3] + reach).coerceIn(0f, h.toFloat()).toInt()
        val cw = right - left
        val ch = bottom - top
        if (cw <= 0 || ch <= 0) return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        if (left == 0 && top == 0 && cw == w && ch == h) {
            return renderUnderEffectsCore(alphaSource, style, scale)
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val sub = Bitmap.createBitmap(alphaSource, left, top, cw, ch)
        val subOut = renderUnderEffectsCore(sub, style, scale)
        Canvas(out).drawBitmap(subOut, left.toFloat(), top.toFloat(), null)
        if (sub !== alphaSource) sub.recycle()
        subOut.recycle()
        return out
    }

    private fun drawDropShadow(canvas: Canvas, alphaSource: Bitmap, style: LayerStyleSpec, scale: Float) {
        val rad = style.effectiveDropShadowAngle() * PI / 180.0
        val dist = style.dropShadowDistancePx * scale
        val dx = finiteOrZero((cos(rad) * dist).toFloat())
        val dy = finiteOrZero((sin(rad) * dist).toFloat())
        val blur = (style.dropShadowBlurPx * scale).coerceAtLeast(0.5f)
        val spreadPx = (style.dropShadowSpread * blur * 0.9f)
        val shadowAlpha = (style.dropShadowOpacity * 255f).toInt().coerceIn(0, 255)
        val shadowColor = Color.argb(shadowAlpha, Color.red(style.dropShadowColor), Color.green(style.dropShadowColor), Color.blue(style.dropShadowColor))
        val alphaMask = extractExpandedAlpha(alphaSource, blur, spreadPx, style.dropShadowNoise)
        applyContourToAlpha(alphaMask, style.dropShadowContour)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(shadowColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(alphaMask, dx, dy, p)
        alphaMask.recycle()
    }

    private fun drawExtraDropShadow(canvas: Canvas, alphaSource: Bitmap, ex: com.example.engine.model.ExtraDropShadow, scale: Float) {
        val rad = ex.angleDeg * PI / 180.0
        val dist = ex.distancePx * scale
        val dx = finiteOrZero((cos(rad) * dist).toFloat())
        val dy = finiteOrZero((sin(rad) * dist).toFloat())
        val blur = (ex.blurPx * scale).coerceAtLeast(0.5f)
        val spreadPx = (ex.spread * blur * 0.9f)
        val shadowAlpha = (ex.opacity * 255f).toInt().coerceIn(0, 255)
        val shadowColor = Color.argb(shadowAlpha, Color.red(ex.color), Color.green(ex.color), Color.blue(ex.color))
        val alphaMask = extractExpandedAlpha(alphaSource, blur, spreadPx, 0f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(shadowColor, PorterDuff.Mode.SRC_IN)
        }
        canvas.drawBitmap(alphaMask, dx, dy, p)
        alphaMask.recycle()
    }

    private fun drawOuterGlow(canvas: Canvas, alphaSource: Bitmap, style: LayerStyleSpec, scale: Float) {
        val w = alphaSource.width
        val h = alphaSource.height
        val blur = (style.outerGlowBlurPx * scale).coerceAtLeast(1f)
        val spreadPx = style.outerGlowSpread * blur * 0.85f
        val alphaMask = extractExpandedAlpha(alphaSource, blur, spreadPx, style.outerGlowNoise)
        applyContourToAlpha(alphaMask, style.outerGlowContour)
        val glowBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val gc = Canvas(glowBmp)
        val glowAlpha = (style.outerGlowOpacity * 255f).toInt().coerceIn(0, 255)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (style.outerGlowUseGradient && style.outerGlowGradientColors.size >= 2) {
            val (glowColors, glowPositions) = applyGradientInterpolation(
                style.outerGlowGradientColors, null, style.outerGlowGradientInterpolation
            )
            paint.shader = RadialGradient(
                w * 0.5f, h * 0.5f, max(w, h) * 0.5f,
                glowColors, glowPositions, Shader.TileMode.CLAMP
            )
            gc.drawBitmap(alphaMask, 0f, 0f, null)
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
            gc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
            val fadePaint = Paint().apply { alpha = glowAlpha }
            canvas.drawBitmap(glowBmp, 0f, 0f, fadePaint)
        } else {
            val c = Color.argb(glowAlpha, Color.red(style.outerGlowColor), Color.green(style.outerGlowColor), Color.blue(style.outerGlowColor))
            paint.colorFilter = PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN)
            canvas.drawBitmap(alphaMask, 0f, 0f, paint)
        }
        alphaMask.recycle()
        glowBmp.recycle()
    }

    private fun drawStrokeEffect(
        canvas: Canvas,
        alphaSource: Bitmap,
        scale: Float,
        widthPx: Float,
        position: StrokePosition,
        fillType: StrokeFillType,
        color: Int,
        opacity: Float,
        gradientColors: IntArray,
        gradientStops: List<GradientColorStop>,
        gradientOpacityStops: List<GradientOpacityStop>,
        gradientAngleDeg: Float,
        gradientReverse: Boolean,
        patternKind: PatternStyleKind,
        interpolation: GradientInterpolation = GradientInterpolation.CLASSIC
    ) {
        val sw = (widthPx * scale).coerceAtLeast(1f)
        val strokeMask = drawSilhouetteStroke(alphaSource, sw, position == StrokePosition.OUTSIDE)
        applyStrokeFillToMask(
            canvas = canvas,
            mask = strokeMask,
            w = alphaSource.width,
            h = alphaSource.height,
            scale = scale,
            fillType = fillType,
            color = color,
            opacity = opacity,
            gradientColors = gradientColors,
            gradientStops = gradientStops,
            gradientOpacityStops = gradientOpacityStops,
            gradientAngleDeg = gradientAngleDeg,
            gradientReverse = gradientReverse,
            patternKind = patternKind,
            patternId = null,
            gradientInterpolation = interpolation
        )
        strokeMask.recycle()
    }

    private fun renderUnderEffectsCore(
        alphaSource: Bitmap,
        style: LayerStyleSpec,
        scale: Float
    ): Bitmap {
        val out = Bitmap.createBitmap(alphaSource.width, alphaSource.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        if (style.dropShadowEnabled && style.dropShadowOpacity > 0.005f) {
            drawDropShadow(canvas, alphaSource, style, scale)
        }
        for (ex in style.extraDropShadows) {
            if (ex.opacity <= 0.005f) continue
            drawExtraDropShadow(canvas, alphaSource, ex, scale)
        }
        if (style.outerGlowEnabled && style.outerGlowOpacity > 0.005f) {
            drawOuterGlow(canvas, alphaSource, style, scale)
        }
        if (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE && style.strokeOpacity > 0.005f) {
            drawStrokeEffect(
                canvas, alphaSource, scale, style.strokeWidthPx, style.strokePosition,
                style.strokeFillType, style.strokeColor, style.strokeOpacity,
                style.strokeGradientColors, style.strokeGradientStops, style.strokeGradientOpacityStops,
                style.strokeGradientAngleDeg, style.strokeGradientReverse, style.strokePatternKind,
                style.strokeGradientInterpolation
            )
        }
        for (ex in style.extraStrokes) {
            if (ex.position == StrokePosition.INSIDE || ex.opacity <= 0.005f) continue
            drawStrokeEffect(
                canvas, alphaSource, scale, ex.widthPx, ex.position,
                ex.fillType, ex.color, ex.opacity,
                ex.gradientColors, ex.gradientStops, ex.gradientOpacityStops,
                ex.gradientAngleDeg, ex.gradientReverse, style.strokePatternKind, ex.gradientInterpolation
            )
        }
        return out
    }

    /** One under-layer effect isolated so the compositor can blend it with its own Photoshop blend mode. */
    data class UnderEffectLayer(val bitmap: Bitmap, val blend: BlendMode, val left: Int, val top: Int)

    /**
     * Renders each under-layer effect (drop shadows, outer glow, outside strokes) into its own
     * bitmap, positioned at the returned [UnderEffectLayer.left]/[UnderEffectLayer.top] offset.
     * This lets each effect blend against the document backdrop with its own blend mode.
     */
    fun renderUnderEffectsLayers(alphaSource: Bitmap, style: LayerStyleSpec, scale: Float): List<UnderEffectLayer> {
        val hasOuterStroke = (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE && style.strokeOpacity > 0.005f) ||
            style.extraStrokes.any { it.position != StrokePosition.INSIDE && it.opacity > 0.005f }
        val any = (style.dropShadowEnabled && style.dropShadowOpacity > 0.005f) ||
            style.extraDropShadows.any { it.opacity > 0.005f } ||
            (style.outerGlowEnabled && style.outerGlowOpacity > 0.005f) || hasOuterStroke
        if (!any) return emptyList()
        val w = alphaSource.width
        val h = alphaSource.height
        val bounds = opaqueBounds(alphaSource) ?: return emptyList()
        val reach = underEffectsReach(style, scale)
        val left = (bounds[0] - reach).coerceIn(0f, w.toFloat()).toInt()
        val top = (bounds[1] - reach).coerceIn(0f, h.toFloat()).toInt()
        val right = (bounds[2] + reach).coerceIn(0f, w.toFloat()).toInt()
        val bottom = (bounds[3] + reach).coerceIn(0f, h.toFloat()).toInt()
        val cw = right - left
        val ch = bottom - top
        if (cw <= 0 || ch <= 0) return emptyList()
        val sub = if (left == 0 && top == 0 && cw == w && ch == h) alphaSource
            else Bitmap.createBitmap(alphaSource, left, top, cw, ch)
        val layers = mutableListOf<UnderEffectLayer>()
        fun add(blend: BlendMode, draw: (Canvas) -> Unit) {
            val b = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
            draw(Canvas(b))
            layers.add(UnderEffectLayer(b, blend, left, top))
        }
        if (style.dropShadowEnabled && style.dropShadowOpacity > 0.005f) {
            add(style.dropShadowBlend) { drawDropShadow(it, sub, style, scale) }
        }
        for (ex in style.extraDropShadows) {
            if (ex.opacity <= 0.005f) continue
            add(ex.blend) { drawExtraDropShadow(it, sub, ex, scale) }
        }
        if (style.outerGlowEnabled && style.outerGlowOpacity > 0.005f) {
            add(style.outerGlowBlend) { drawOuterGlow(it, sub, style, scale) }
        }
        if (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE && style.strokeOpacity > 0.005f) {
            add(style.strokeBlend) {
                drawStrokeEffect(
                    it, sub, scale, style.strokeWidthPx, style.strokePosition,
                    style.strokeFillType, style.strokeColor, style.strokeOpacity,
                    style.strokeGradientColors, style.strokeGradientStops, style.strokeGradientOpacityStops,
                    style.strokeGradientAngleDeg, style.strokeGradientReverse, style.strokePatternKind,
                    style.strokeGradientInterpolation
                )
            }
        }
        for (ex in style.extraStrokes) {
            if (ex.position == StrokePosition.INSIDE || ex.opacity <= 0.005f) continue
            add(ex.blend) {
                drawStrokeEffect(
                    it, sub, scale, ex.widthPx, ex.position,
                    ex.fillType, ex.color, ex.opacity,
                    ex.gradientColors, ex.gradientStops, ex.gradientOpacityStops,
                    ex.gradientAngleDeg, ex.gradientReverse, style.strokePatternKind,
                    ex.gradientInterpolation
                )
            }
        }
        if (sub !== alphaSource) sub.recycle()
        return layers
    }

    /** Renders the interior / overlay effects masked strictly to the layer silhouette alpha. */
    fun renderOverlayEffects(
        layerBitmap: Bitmap,
        style: LayerStyleSpec,
        scale: Float
    ): Bitmap? {
        val hasInnerStroke = (style.strokeEnabled && style.strokePosition == StrokePosition.INSIDE) ||
            style.extraStrokes.any { it.position == StrokePosition.INSIDE }
        val needs = style.colorOverlayEnabled || style.gradientOverlayEnabled ||
            style.extraGradientOverlays.isNotEmpty() ||
            style.patternOverlayEnabled || style.satinEnabled ||
            style.innerShadowEnabled || style.innerGlowEnabled ||
            style.bevelEmbossDeclared || hasInnerStroke
        if (!needs) return null

        val w = layerBitmap.width
        val h = layerBitmap.height
        val bounds = opaqueBounds(layerBitmap)
        if (bounds == null) return layerBitmap.copy(Bitmap.Config.ARGB_8888, true)
        // Interior effects are masked to the layer silhouette, so cropping to opaque bounds is lossless
        // and keeps memory/time proportional to the visible layer instead of the full document canvas.
        val left = bounds[0].coerceIn(0f, w.toFloat()).toInt()
        val top = bounds[1].coerceIn(0f, h.toFloat()).toInt()
        val right = bounds[2].coerceIn(0f, w.toFloat()).toInt()
        val bottom = bounds[3].coerceIn(0f, h.toFloat()).toInt()
        val cw = right - left
        val ch = bottom - top
        if (cw <= 0 || ch <= 0) return layerBitmap.copy(Bitmap.Config.ARGB_8888, true)
        if (left == 0 && top == 0 && cw == w && ch == h) {
            return renderOverlayEffectsCore(layerBitmap, style, scale)
        }
        val sub = Bitmap.createBitmap(layerBitmap, left, top, cw, ch)
        val subOut = renderOverlayEffectsCore(sub, style, scale)
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Canvas(result).drawBitmap(subOut, left.toFloat(), top.toFloat(), null)
        if (sub !== layerBitmap) sub.recycle()
        subOut.recycle()
        return result
    }

    private fun renderOverlayEffectsCore(
        layerBitmap: Bitmap,
        style: LayerStyleSpec,
        scale: Float
    ): Bitmap {
        val w = layerBitmap.width
        val h = layerBitmap.height
        val result = layerBitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)

        // Color Overlay
        if (style.colorOverlayEnabled && style.colorOverlayOpacity > 0.005f) {
            val overlay = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val oc = Canvas(overlay)
            oc.drawColor(style.colorOverlayColor)
            maskAndBlend(result, overlay, layerBitmap, style.colorOverlayOpacity, style.colorOverlayBlend)
            overlay.recycle()
        }

        // Gradient Overlay (Linear, Radial, Angle, Reflected, Diamond + Reverse + Scale + Color/Opacity stops)
        val layerBounds = opaqueBounds(layerBitmap)
        if (style.gradientOverlayEnabled && style.gradientOverlayOpacity > 0.005f) {
            val gradBmp = renderStyledGradientBitmap(w, h, style, layerBounds)
            maskAndBlend(result, gradBmp, layerBitmap, style.gradientOverlayOpacity, style.gradientOverlayBlend)
            gradBmp.recycle()
        }
        // Extra Gradient Overlays (gradientFillMulti)
        for (ex in style.extraGradientOverlays) {
            if (ex.opacity <= 0.005f) continue
            val gradBmp = renderGradientOverlayBitmap(
                w = w,
                h = h,
                rawColors = ex.colors,
                rawStops = ex.colorStops,
                rawOpacityStops = ex.opacityStops,
                gradStyle = ex.style,
                angleDeg = ex.angleDeg,
                scaleFactor = ex.scale,
                reverse = ex.reverse,
                dither = true,
                interpolation = ex.interpolation,
                alignWithLayer = ex.alignWithLayer,
                layerBounds = layerBounds
            )
            maskAndBlend(result, gradBmp, layerBitmap, ex.opacity, ex.blend)
            gradBmp.recycle()
        }

        // Pattern Overlay (embedded VMA pattern when available, falling back to procedural tile)
        if (style.patternOverlayEnabled && style.patternOverlayOpacity > 0.005f) {
            val embedded = getEmbeddedPattern(style.patternOverlayId)
            val tile = embedded ?: getOrCreatePatternTile(style.patternOverlayKind, style.patternOverlayScale)
            val patBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val pc = Canvas(patBmp)
            val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            if (embedded != null) {
                val s = style.patternOverlayScale.coerceIn(0.15f, 4f)
                val m = Matrix().apply { setScale(s, s) }
                shader.setLocalMatrix(m)
            }
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
            pc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            maskAndBlend(result, patBmp, layerBitmap, style.patternOverlayOpacity, style.patternOverlayBlend)
            patBmp.recycle()
        }

        // Satin (offset-band contour shading with optional invert)
        if (style.satinEnabled && style.satinOpacity > 0.005f) {
            val rad = style.satinAngleDeg * PI / 180.0
            val off = style.satinDistancePx * scale
            val dx = finiteOrZero((cos(rad) * off).toFloat())
            val dy = finiteOrZero((sin(rad) * off).toFloat())
            val satBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sc = Canvas(satBmp)
            val colors = if (style.satinInvert) {
                intArrayOf(style.satinColor, Color.TRANSPARENT, style.satinColor)
            } else {
                intArrayOf(Color.TRANSPARENT, style.satinColor, Color.TRANSPARENT)
            }
            val safeSatinBlur = if (style.satinBlurPx.isFinite()) style.satinBlurPx.coerceIn(0f, 120f) else 0f
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(-dx, -dy, w + dx, h + dy, colors, floatArrayOf(0.1f, 0.5f, 0.9f), Shader.TileMode.CLAMP)
                if (safeSatinBlur > 1f) {
                    maskFilter = BlurMaskFilter(
                        (safeSatinBlur * scale * 0.5f).coerceIn(1f, 120f),
                        BlurMaskFilter.Blur.NORMAL
                    )
                }
            }
            sc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            maskAndBlend(result, satBmp, layerBitmap, style.satinOpacity, style.satinBlend)
            satBmp.recycle()
        }

        // Inner Shadow
        if (style.innerShadowEnabled && style.innerShadowOpacity > 0.005f) {
            val rad = style.effectiveInnerShadowAngle() * PI / 180.0
            val dist = style.innerShadowDistancePx * scale
            val dx = finiteOrZero((cos(rad) * dist).toFloat())
            val dy = finiteOrZero((sin(rad) * dist).toFloat())
            val blur = (style.innerShadowBlurPx * scale).coerceAtLeast(1f)
            val innerBmp = buildInnerEdgeBitmap(layerBitmap, style.innerShadowColor, dx, dy, blur, style.innerShadowChoke, style.innerShadowContour)
            maskAndBlend(result, innerBmp, layerBitmap, style.innerShadowOpacity, style.innerShadowBlend)
            innerBmp.recycle()
        }

        // Inner Glow (Edge or Center source)
        if (style.innerGlowEnabled && style.innerGlowOpacity > 0.005f) {
            val blur = (style.innerGlowBlurPx * scale).coerceAtLeast(1f)
            val glowColor = style.innerGlowColor
            val glowGradColors = style.innerGlowGradientColors
            val useGlowGradient = style.innerGlowUseGradient && glowGradColors.size >= 2
            val innerBmp = if (style.innerGlowSource == InnerGlowSource.CENTER) {
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    val gc = Canvas(bmp)
                    val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = if (useGlowGradient) {
                            RadialGradient(
                                w * 0.5f, h * 0.5f,
                                (max(w, h) * 0.5f).coerceAtLeast(4f),
                                glowGradColors, null, Shader.TileMode.CLAMP
                            )
                        } else {
                            RadialGradient(
                                w * 0.5f, h * 0.5f,
                                (max(w, h) * (0.2f + (if (style.innerGlowRange.isFinite()) style.innerGlowRange.coerceIn(0f, 1f) else 0.5f) * 0.5f)).coerceAtLeast(4f),
                                glowColor, Color.TRANSPARENT, Shader.TileMode.CLAMP
                            )
                        }
                    }
                    gc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), gp)
                }
            } else if (useGlowGradient) {
                // Gradient inner glow: use the blurred inner-edge as an alpha mask over a gradient fill.
                val edgeMask = buildInnerEdgeBitmap(layerBitmap, Color.WHITE, 0f, 0f, blur, style.innerGlowChoke)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    val gc = Canvas(bmp)
                    val gradPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), glowGradColors, null, Shader.TileMode.CLAMP)
                    }
                    gc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), gradPaint)
                    val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                    }
                    gc.drawBitmap(edgeMask, 0f, 0f, maskPaint)
                }.also { edgeMask.recycle() }
            } else {
                buildInnerEdgeBitmap(layerBitmap, glowColor, 0f, 0f, blur, style.innerGlowChoke, style.innerGlowContour)
            }
            maskAndBlend(result, innerBmp, layerBitmap, style.innerGlowOpacity, style.innerGlowBlend)
            innerBmp.recycle()
        }

        // Bevel & Emboss (Highlight + Shadow directional edges + optional Texture)
        if (style.bevelEmbossDeclared && style.bevelDepth > 0.01f) {
            val rad = style.effectiveBevelAngle() * PI / 180.0
            val sign = if (style.bevelDirection == BevelDirection.UP) 1f else -1f
            val dist = finiteOrZero(style.bevelSizePx * scale * 0.6f).coerceAtLeast(1.5f) * sign
            val dx = finiteOrZero((cos(rad) * dist).toFloat())
            val dy = finiteOrZero((sin(rad) * dist).toFloat())
            val blur = (style.bevelSoftenPx * scale + dist.let { kotlin.math.abs(it) * 0.5f }).coerceAtLeast(1f)
            val hiBmp = buildInnerEdgeBitmap(layerBitmap, style.bevelHighlightColor, dx, dy, blur, 0.25f, style.bevelGlossContour)
            val shBmp = buildInnerEdgeBitmap(layerBitmap, style.bevelShadowColor, -dx, -dy, blur, 0.25f, style.bevelGlossContour)
            maskAndBlend(result, hiBmp, layerBitmap, style.bevelHighlightOpacity * style.bevelDepth, style.bevelHighlightMode)
            maskAndBlend(result, shBmp, layerBitmap, style.bevelShadowOpacity * style.bevelDepth, style.bevelShadowMode)
            hiBmp.recycle()
            shBmp.recycle()
            if (style.bevelTextureEnabled && style.bevelTextureDepth > 0.02f) {
                val embeddedTex = getEmbeddedPattern(style.bevelTexturePatternId)
                val texTile = embeddedTex ?: getOrCreatePatternTile(style.bevelTextureKind, 0.8f)
                val texBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val tc = Canvas(texBmp)
                val tp = Paint(Paint.FILTER_BITMAP_FLAG).apply {
                    shader = BitmapShader(texTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                }
                tc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), tp)
                maskAndBlend(result, texBmp, layerBitmap, style.bevelTextureDepth * 0.5f, BlendMode.OVERLAY)
                texBmp.recycle()
            }
        }

        // Inside Stroke (primary + frameFXMulti extras)
        if (style.strokeEnabled && style.strokePosition == StrokePosition.INSIDE && style.strokeOpacity > 0.005f) {
            val sw = (style.strokeWidthPx * scale).coerceAtLeast(1f)
            val strokeBmp = buildInnerEdgeBitmap(layerBitmap, Color.WHITE, 0f, 0f, sw * 0.7f, 0.9f)
            val fillBmp = buildStrokeFillBitmap(
                mask = strokeBmp,
                w = w,
                h = h,
                scale = scale,
                fillType = style.strokeFillType,
                color = style.strokeColor,
                gradientColors = style.strokeGradientColors,
                gradientStops = style.strokeGradientStops,
                gradientOpacityStops = style.strokeGradientOpacityStops,
                gradientAngleDeg = style.strokeGradientAngleDeg,
                gradientReverse = style.strokeGradientReverse,
                patternKind = style.strokePatternKind,
                patternId = null,
                gradientInterpolation = style.strokeGradientInterpolation
            )
            maskAndBlend(result, fillBmp, layerBitmap, style.strokeOpacity, style.strokeBlend)
            fillBmp.recycle()
            strokeBmp.recycle()
        }
        for (ex in style.extraStrokes) {
            if (ex.position != StrokePosition.INSIDE || ex.opacity <= 0.005f) continue
            val sw = (ex.widthPx * scale).coerceAtLeast(1f)
            val strokeBmp = buildInnerEdgeBitmap(layerBitmap, Color.WHITE, 0f, 0f, sw * 0.7f, 0.9f)
            val fillBmp = buildStrokeFillBitmap(
                mask = strokeBmp,
                w = w,
                h = h,
                scale = scale,
                fillType = ex.fillType,
                color = ex.color,
                gradientColors = ex.gradientColors,
                gradientStops = ex.gradientStops,
                gradientOpacityStops = ex.gradientOpacityStops,
                gradientAngleDeg = ex.gradientAngleDeg,
                gradientReverse = ex.gradientReverse,
                patternKind = style.strokePatternKind,
                patternId = null,
                gradientInterpolation = ex.gradientInterpolation
            )
            maskAndBlend(result, fillBmp, layerBitmap, ex.opacity, ex.blend)
            fillBmp.recycle()
            strokeBmp.recycle()
        }

        return result
    }

    /** Evaluates Photoshop Blend If alpha multiplier (0..1) given this layer's pixel and underlying pixel luminance. */
    fun computeBlendIfAlpha(srcLuma: Float, dstLuma: Float, style: LayerStyleSpec): Float {
        com.example.engine.core.NativeRustCore.blendIfAlpha(
            srcLuma, dstLuma,
            style.blendIfThisBlack, style.blendIfThisWhite,
            style.blendIfUnderBlack, style.blendIfUnderWhite,
            style.blendIfFeather
        )?.let { return it }
        if (!style.hasBlendIfActive()) return 1f
        val f = style.blendIfFeather.coerceAtLeast(0.01f)
        var a = 1f
        if (style.blendIfThisBlack > 0.005f) {
            a *= ((srcLuma - style.blendIfThisBlack) / f).coerceIn(0f, 1f)
        }
        if (style.blendIfThisWhite < 0.995f) {
            a *= ((style.blendIfThisWhite - srcLuma) / f).coerceIn(0f, 1f)
        }
        if (style.blendIfUnderBlack > 0.005f) {
            a *= ((dstLuma - style.blendIfUnderBlack) / f).coerceIn(0f, 1f)
        }
        if (style.blendIfUnderWhite < 0.995f) {
            a *= ((style.blendIfUnderWhite - dstLuma) / f).coerceIn(0f, 1f)
        }
        return a.coerceIn(0f, 1f)
    }

    /** Generates a crisp "Fx" sample thumbnail bitmap for Style Library presets. */
    fun renderStylePreviewBitmap(style: LayerStyleSpec, sizePx: Int = 96): Bitmap {
        val base = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(base)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(176, 178, 184)
            this.style = Paint.Style.FILL
        }
        val pad = sizePx * 0.22f
        c.drawRoundRect(pad, pad, sizePx - pad, sizePx - pad, sizePx * 0.16f, sizePx * 0.16f, fillPaint)
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(36, 38, 44)
            textSize = sizePx * 0.3f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        c.drawText("fx", sizePx * 0.5f, sizePx * 0.6f, txtPaint)

        val scale = sizePx / 260f
        val out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val oc = Canvas(out)
        renderUnderEffects(base, style, scale)?.let { under ->
            oc.drawBitmap(under, 0f, 0f, null)
            under.recycle()
        }
        val over = renderOverlayEffects(base, style, scale)
        oc.drawBitmap(over ?: base, 0f, 0f, null)
        over?.recycle()
        base.recycle()
        return out
    }

    fun renderStyledGradientBitmap(w: Int, h: Int, style: LayerStyleSpec, layerBounds: FloatArray? = null): Bitmap =
        renderGradientOverlayBitmap(
            w = w,
            h = h,
            rawColors = style.gradientOverlayColors,
            rawStops = style.gradientOverlayColorStops,
            rawOpacityStops = style.gradientOverlayOpacityStops,
            gradStyle = style.gradientOverlayStyle,
            angleDeg = style.gradientOverlayAngleDeg,
            scaleFactor = style.gradientOverlayScale,
            reverse = style.gradientOverlayReverse,
            dither = style.gradientOverlayDither,
            interpolation = style.gradientOverlayInterpolation,
            alignWithLayer = style.gradientOverlayAlignWithLayer,
            layerBounds = layerBounds
        )

    private fun renderGradientOverlayBitmap(
        w: Int,
        h: Int,
        rawColors: IntArray,
        rawStops: List<GradientColorStop>,
        rawOpacityStops: List<GradientOpacityStop> = emptyList(),
        gradStyle: GradientOverlayStyle,
        angleDeg: Float,
        scaleFactor: Float,
        reverse: Boolean,
        dither: Boolean,
        interpolation: GradientInterpolation = GradientInterpolation.CLASSIC,
        alignWithLayer: Boolean = false,
        layerBounds: FloatArray? = null
    ): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val (resolvedColors, resolvedPositions) = resolveGradientStops(rawColors, rawStops, reverse, rawOpacityStops)
        val (colors, positions) = applyGradientInterpolation(resolvedColors, resolvedPositions, interpolation)

        val rect = if (alignWithLayer && layerBounds != null && layerBounds.size >= 4) layerBounds
            else floatArrayOf(0f, 0f, w.toFloat(), h.toFloat())
        val left = rect[0].coerceIn(0f, w.toFloat())
        val top = rect[1].coerceIn(0f, h.toFloat())
        val right = rect[2].coerceIn(0f, w.toFloat())
        val bottom = rect[3].coerceIn(0f, h.toFloat())
        val halfW = ((right - left) * 0.5f).coerceAtLeast(0.5f)
        val halfH = ((bottom - top) * 0.5f).coerceAtLeast(0.5f)
        val cx = (left + right) * 0.5f
        val cy = (top + bottom) * 0.5f
        val rad = angleDeg * PI / 180.0
        val safeScale = if (scaleFactor.isFinite()) scaleFactor.coerceIn(0.1f, 3f) else 1f
        val ux = cos(rad).toFloat()
        val uy = sin(rad).toFloat()
        // Project the layer rectangle onto the gradient axis so the gradient covers it exactly.
        val halfSpan = (kotlin.math.abs(ux) * halfW + kotlin.math.abs(uy) * halfH).coerceAtLeast(1f) * safeScale
        val len = sqrt((halfW * halfW + halfH * halfH).toDouble()).toFloat() * safeScale
        val dx = finiteOrZero(ux * halfSpan)
        val dy = finiteOrZero(uy * halfSpan)
        val rdx = finiteOrZero((ux * len).toFloat())
        val rdy = finiteOrZero((uy * len).toFloat())

        val shader: Shader = when (gradStyle) {
            GradientOverlayStyle.LINEAR -> LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, colors, positions, Shader.TileMode.CLAMP)
            GradientOverlayStyle.RADIAL -> RadialGradient(cx, cy, len.coerceAtLeast(1f), colors, positions, Shader.TileMode.CLAMP)
            GradientOverlayStyle.ANGLE -> SweepGradient(cx, cy, colors, positions)
            GradientOverlayStyle.REFLECTED -> LinearGradient(cx, cy, cx + rdx, cy + rdy, colors, positions, Shader.TileMode.MIRROR)
            GradientOverlayStyle.DIAMOND -> RadialGradient(cx, cy, len.coerceAtLeast(1f), colors, positions, Shader.TileMode.CLAMP).apply {
                val m = Matrix()
                m.setRotate(45f, cx, cy)
                setLocalMatrix(m)
            }
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or if (dither) Paint.DITHER_FLAG else 0).apply {
            this.shader = shader
        }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    /**
     * Expands gradient stops when Photoshop's non-classic interpolation is used.
     * SMOOTH blends in linear light RGB; PERCEPTUAL blends in OKLab.
     */
    internal fun applyGradientInterpolation(
        colors: IntArray,
        positions: FloatArray?,
        interpolation: GradientInterpolation
    ): Pair<IntArray, FloatArray?> {
        if (interpolation == GradientInterpolation.CLASSIC || colors.size < 2) return colors to positions
        val pos = if (positions != null && positions.size == colors.size) positions
            else FloatArray(colors.size) { it.toFloat() / (colors.size - 1) }
        val outColors = ArrayList<Int>(colors.size * 8)
        val outPos = ArrayList<Float>(colors.size * 8)
        fun emit(p: Float, c: Int) {
            if (outPos.isNotEmpty() && p <= outPos.last() + 0.0001f) return
            outPos.add(p)
            outColors.add(c)
        }
        emit(pos[0].coerceIn(0f, 1f), colors[0])
        for (i in 0 until colors.size - 1) {
            val p0 = pos[i].coerceIn(0f, 1f)
            val p1 = pos[i + 1].coerceIn(0f, 1f)
            val steps = 16
            for (s in 1..steps) {
                val t = s.toFloat() / steps
                emit(p0 + (p1 - p0) * t, blendGradientColor(colors[i], colors[i + 1], t, interpolation))
            }
        }
        return outColors.toIntArray() to outPos.toFloatArray()
    }

    private fun blendGradientColor(a: Int, b: Int, t: Float, interpolation: GradientInterpolation): Int {
        val aa = ((a ushr 24) and 0xFF) / 255f
        val ba = ((b ushr 24) and 0xFF) / 255f
        val alpha = aa + (ba - aa) * t
        val ar = ((a ushr 16) and 0xFF) / 255f
        val ag = ((a ushr 8) and 0xFF) / 255f
        val ab = (a and 0xFF) / 255f
        val br = ((b ushr 16) and 0xFF) / 255f
        val bg = ((b ushr 8) and 0xFF) / 255f
        val bb = (b and 0xFF) / 255f
        val (r, g, bl) = if (interpolation == GradientInterpolation.PERCEPTUAL) {
            val la = srgbToOklab(ar, ag, ab)
            val lb = srgbToOklab(br, bg, bb)
            oklabToSrgb(
                la[0] + (lb[0] - la[0]) * t,
                la[1] + (lb[1] - la[1]) * t,
                la[2] + (lb[2] - la[2]) * t
            )
        } else {
            val lr = srgbToLinear(ar) + (srgbToLinear(br) - srgbToLinear(ar)) * t
            val lg = srgbToLinear(ag) + (srgbToLinear(bg) - srgbToLinear(ag)) * t
            val lb = srgbToLinear(ab) + (srgbToLinear(bb) - srgbToLinear(ab)) * t
            Triple(linearToSrgb(lr), linearToSrgb(lg), linearToSrgb(lb))
        }
        return (clampByte(alpha) shl 24) or (clampByte(r) shl 16) or (clampByte(g) shl 8) or clampByte(bl)
    }

    private fun clampByte(v: Float): Int = (v.coerceIn(0f, 1f) * 255f + 0.5f).toInt().coerceIn(0, 255)

    private fun srgbToLinear(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()

    private fun linearToSrgb(c: Float): Float =
        if (c <= 0.0031308f) c * 12.92f else (1.055f * Math.pow(c.coerceAtLeast(0f).toDouble(), 1.0 / 2.4) - 0.055f).toFloat()

    private fun srgbToOklab(r: Float, g: Float, b: Float): FloatArray {
        val lr = srgbToLinear(r); val lg = srgbToLinear(g); val lb = srgbToLinear(b)
        val l = 0.4122214708f * lr + 0.5363325363f * lg + 0.0514459929f * lb
        val m = 0.2119034982f * lr + 0.6806995451f * lg + 0.1073969566f * lb
        val s = 0.0883024619f * lr + 0.2817188376f * lg + 0.6299787005f * lb
        val l_ = Math.cbrt(l.toDouble()).toFloat()
        val m_ = Math.cbrt(m.toDouble()).toFloat()
        val s_ = Math.cbrt(s.toDouble()).toFloat()
        return floatArrayOf(
            0.2104542553f * l_ + 0.7936177850f * m_ - 0.0040720468f * s_,
            1.9779984951f * l_ - 2.4285922050f * m_ + 0.4505937099f * s_,
            0.0259040371f * l_ + 0.7827717662f * m_ - 0.8086757660f * s_
        )
    }

    private fun oklabToSrgb(L: Float, a: Float, b: Float): Triple<Float, Float, Float> {
        val l_ = L + 0.3963377774f * a + 0.2158037573f * b
        val m_ = L - 0.1055613458f * a - 0.0638541728f * b
        val s_ = L - 0.0894841775f * a - 1.2914855480f * b
        val l = l_ * l_ * l_; val m = m_ * m_ * m_; val s = s_ * s_ * s_
        val lr = 4.0767416621f * l - 3.3077115913f * m + 0.2309699292f * s
        val lg = -1.2684380046f * l + 2.6097574011f * m - 0.3413193965f * s
        val lb = -0.0041960863f * l - 0.7034186147f * m + 1.7076147010f * s
        return Triple(linearToSrgb(lr).coerceIn(0f, 1f), linearToSrgb(lg).coerceIn(0f, 1f), linearToSrgb(lb).coerceIn(0f, 1f))
    }

    private fun resolveGradientStops(
        rawColors: IntArray,
        rawStops: List<GradientColorStop>,
        reverse: Boolean,
        rawOpacityStops: List<GradientOpacityStop> = emptyList()
    ): Pair<IntArray, FloatArray?> {
        if (rawStops.size < 2) {
            val baseCols = if (rawColors.size >= 2) rawColors.copyOf() else intArrayOf(Color.BLACK, Color.WHITE)
            if (reverse) baseCols.reverse()
            return baseCols to null
        }
        val ordered = rawStops.mapIndexed { idx, stop ->
            val safePos = if (stop.position.isFinite()) stop.position.coerceIn(0f, 1f) else 0f
            Triple(safePos, idx, stop.color)
        }.let { list ->
            if (reverse) {
                // Mirrored stop positions MUST move together with colors (pos -> 1 - pos).
                // Reversing only colors while leaving positions fixed produced incorrect gradients.
                list.map { Triple(1f - it.first, it.second, it.third) }
                    .sortedWith(compareBy<Triple<Float, Int, Int>> { it.first }.thenByDescending { it.second })
            } else {
                list.sortedWith(compareBy<Triple<Float, Int, Int>> { it.first }.thenBy { it.second })
            }
        }
        val colorPos = ordered.map { it.first }
        val colorArgb = ordered.map { it.third }

        // Photoshop stores gradient transparency in a separate "Trns" list (GradientOpacityStop).
        // Merge it into ARGB stops so fade-to-transparent gradients render faithfully.
        val validOps = rawOpacityStops.filter { it.position.isFinite() && it.opacity.isFinite() }
        if (validOps.size < 2) {
            return colorArgb.toIntArray() to colorPos.toFloatArray()
        }
        val orderedOps = validOps.mapIndexed { idx, stop ->
            val p = stop.position.coerceIn(0f, 1f)
            val o = stop.opacity.coerceIn(0f, 1f)
            // Reverse opacity stops with the same pos -> 1 - pos + reversed tie order as colors.
            Triple(if (reverse) 1f - p else p, if (reverse) -idx else idx, o)
        }.sortedWith(compareBy<Triple<Float, Int, Float>> { it.first }.thenBy { it.second })
        if (orderedOps.all { it.third >= 0.9999f }) {
            return colorArgb.toIntArray() to colorPos.toFloatArray()
        }
        val opPos = orderedOps.map { it.first }
        val opVal = orderedOps.map { it.third }

        // Keep every original color stop (including duplicate-position hard stops) and attach opacity.
        val merged = mutableListOf<Triple<Float, Int, Int>>() // pos, tie order, ARGB
        colorPos.forEachIndexed { i, p ->
            val op = sampleGradientOpacity(opPos, opVal, p)
            merged.add(Triple(p, i, applyGradientOpacity(colorArgb[i], op)))
        }
        // Insert breakthrough stops at opacity positions that don't coincide with a color stop.
        val colorPositions = colorPos.toSet()
        orderedOps.forEachIndexed { j, (p, _, op) ->
            if (p !in colorPositions) {
                val base = sampleGradientColor(colorPos, colorArgb, p)
                merged.add(Triple(p, colorArgb.size + j, applyGradientOpacity(base, op)))
            }
        }
        merged.sortWith(compareBy<Triple<Float, Int, Int>> { it.first }.thenBy { it.second })
        return merged.map { it.third }.toIntArray() to merged.map { it.first }.toFloatArray()
    }

    private fun applyGradientOpacity(color: Int, opacity: Float): Int {
        val baseA = (color ushr 24) and 0xFF
        val a = (baseA * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (color and 0x00FFFFFF)
    }

    private fun sampleGradientOpacity(opPos: List<Float>, opVal: List<Float>, p: Float): Float {
        if (p < opPos.first()) return opVal.first()
        if (p >= opPos.last()) return opVal.last()
        var i = 0
        while (i + 1 < opPos.size && opPos[i + 1] <= p) i++
        val p0 = opPos[i]
        val p1 = opPos[i + 1]
        if (p1 <= p0) return opVal[i + 1]
        val t = ((p - p0) / (p1 - p0)).coerceIn(0f, 1f)
        return opVal[i] + (opVal[i + 1] - opVal[i]) * t
    }

    private fun sampleGradientColor(pos: List<Float>, argb: List<Int>, p: Float): Int {
        if (p < pos.first()) return argb.first()
        if (p >= pos.last()) return argb.last()
        var i = 0
        while (i + 1 < pos.size && pos[i + 1] <= p) i++
        val p0 = pos[i]
        val p1 = pos[i + 1]
        if (p1 <= p0) return argb[i + 1]
        val t = ((p - p0) / (p1 - p0)).coerceIn(0f, 1f)
        val c0 = argb[i]
        val c1 = argb[i + 1]
        fun mix(shift: Int): Int {
            val a = (c0 ushr shift) and 0xFF
            val b = (c1 ushr shift) and 0xFF
            return (a + (b - a) * t).roundToInt().coerceIn(0, 255)
        }
        return (mix(24) shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    @Synchronized
    fun getOrCreatePatternTile(kind: PatternStyleKind, scale: Float): Bitmap {
        val tileSize = (32f * scale.coerceIn(0.35f, 3.0f)).toInt().coerceIn(12, 128)
        val key = "${kind.name}_$tileSize"
        patternCache[key]?.takeIf { !it.isRecycled }?.let { return it }

        val bmp = Bitmap.createBitmap(tileSize, tileSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 32, 38) }
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(228, 226, 220) }
        c.drawRect(0f, 0f, tileSize.toFloat(), tileSize.toFloat(), bg)

        when (kind) {
            PatternStyleKind.HALFTONE -> {
                val r = tileSize * 0.24f
                c.drawCircle(tileSize * 0.25f, tileSize * 0.25f, r, fg)
                c.drawCircle(tileSize * 0.75f, tileSize * 0.75f, r, fg)
            }
            PatternStyleKind.CHECKER -> {
                val half = tileSize * 0.5f
                c.drawRect(0f, 0f, half, half, fg)
                c.drawRect(half, half, tileSize.toFloat(), tileSize.toFloat(), fg)
            }
            PatternStyleKind.DIAGONAL -> {
                fg.strokeWidth = max(2f, tileSize * 0.14f)
                c.drawLine(0f, tileSize.toFloat(), tileSize.toFloat(), 0f, fg)
                c.drawLine(-tileSize * 0.5f, tileSize * 0.5f, tileSize * 0.5f, -tileSize * 0.5f, fg)
                c.drawLine(tileSize * 0.5f, tileSize * 1.5f, tileSize * 1.5f, tileSize * 0.5f, fg)
            }
            PatternStyleKind.CANVAS -> {
                fg.alpha = 85
                fg.strokeWidth = max(1f, tileSize * 0.08f)
                for (i in 0 until tileSize step max(4, tileSize / 4)) {
                    c.drawLine(i.toFloat(), 0f, i.toFloat(), tileSize.toFloat(), fg)
                    c.drawLine(0f, i.toFloat(), tileSize.toFloat(), i.toFloat(), fg)
                }
            }
            PatternStyleKind.DOT_GRID -> {
                val r = max(1.5f, tileSize * 0.1f)
                c.drawCircle(tileSize * 0.5f, tileSize * 0.5f, r, fg)
            }
            PatternStyleKind.FILM_GRAIN -> {
                val px = IntArray(tileSize * tileSize)
                for (i in px.indices) {
                    var h = i * 374761393 + tileSize * 668265263
                    h = (h xor (h ushr 13)) * 1274126177
                    val g = ((h ushr 16) and 0xFF)
                    px[i] = Color.rgb(g, g, g)
                }
                bmp.setPixels(px, 0, tileSize, 0, 0, tileSize, tileSize)
            }
        }
        if (patternCache.size > 16) {
            val oldest = patternCache.keys.firstOrNull()
            // Never recycle evicted pattern tiles: another thread may still hold the Bitmap in a BitmapShader.
            // Let GC reclaim them once no render references them anymore.
            if (oldest != null) patternCache.remove(oldest)
        }
        patternCache[key] = bmp
        return bmp
    }

    private fun extractExpandedAlpha(src: Bitmap, blur: Float, spreadPx: Float, noise: Float): Bitmap {
        val safeBlur = if (blur.isFinite()) blur.coerceIn(0f, 160f) else 0f
        val safeSpread = if (spreadPx.isFinite()) spreadPx.coerceIn(0f, 80f) else 0f
        val alphaOnly = src.extractAlpha()
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            color = Color.WHITE
            if (safeBlur > 0.5f) {
                maskFilter = BlurMaskFilter((safeBlur + safeSpread * 0.35f).coerceIn(0.8f, 180f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        if (safeSpread > 0.5f) {
            val r = safeSpread.coerceAtMost(24f)
            c.drawBitmap(alphaOnly, -r * 0.5f, 0f, p)
            c.drawBitmap(alphaOnly, r * 0.5f, 0f, p)
            c.drawBitmap(alphaOnly, 0f, -r * 0.5f, p)
            c.drawBitmap(alphaOnly, 0f, r * 0.5f, p)
        }
        c.drawBitmap(alphaOnly, 0f, 0f, p)
        alphaOnly.recycle()
        if (noise > 0.02f) {
            applyNoiseToAlpha(out, noise)
        }
        return out
    }

    private fun drawSilhouetteStroke(src: Bitmap, strokeWidthPx: Float, outsideOnly: Boolean): Bitmap {
        val safeWidth = if (strokeWidthPx.isFinite()) strokeWidthPx.coerceIn(0.5f, 160f) else 1f
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        // Hanya daerah berisi piksel (plus lebar stroke) yang dihitung.
        val bounds = opaqueBounds(src) ?: return out
        val pad = safeWidth.toInt() + 2
        val left = (bounds[0].toInt() - pad).coerceAtLeast(0)
        val top = (bounds[1].toInt() - pad).coerceAtLeast(0)
        val right = (bounds[2].toInt() + pad + 1).coerceAtMost(src.width)
        val bottom = (bounds[3].toInt() + pad + 1).coerceAtMost(src.height)
        val w = right - left
        val h = bottom - top
        if (w <= 0 || h <= 0) return out

        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, left, top, w, h)
        val alpha = ByteArray(w * h) { (pixels[it] ushr 24).toByte() }
        val grown = StrokeDilation.dilate(alpha, w, h, safeWidth)
        for (k in pixels.indices) {
            var a = grown[k].toInt() and 0xFF
            if (outsideOnly) a = a * (255 - (alpha[k].toInt() and 0xFF)) / 255
            pixels[k] = (a shl 24) or 0x00FFFFFF
        }
        out.setPixels(pixels, 0, w, left, top, w, h)
        return out
    }

    private fun buildStrokeFillBitmap(
        mask: Bitmap,
        w: Int,
        h: Int,
        scale: Float,
        fillType: StrokeFillType,
        color: Int,
        gradientColors: IntArray,
        gradientStops: List<GradientColorStop>,
        gradientAngleDeg: Float,
        gradientReverse: Boolean,
        patternKind: PatternStyleKind,
        patternId: String?,
        gradientOpacityStops: List<GradientOpacityStop> = emptyList(),
        gradientInterpolation: GradientInterpolation = GradientInterpolation.CLASSIC
    ): Bitmap {
        val fillBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val fc = Canvas(fillBmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (fillType) {
            StrokeFillType.COLOR -> fc.drawColor(color)
            StrokeFillType.GRADIENT -> {
                val (rawCols, rawPos) = resolveGradientStops(gradientColors, gradientStops, gradientReverse, gradientOpacityStops)
                val (cols, pos) = applyGradientInterpolation(rawCols, rawPos, gradientInterpolation)
                val cx = w * 0.5f
                val cy = h * 0.5f
                val rad = (if (gradientAngleDeg.isFinite()) gradientAngleDeg else 90f) * PI / 180.0
                val len = sqrt((w * w + h * h).toDouble()).toFloat() * 0.5f
                val dx = finiteOrZero((cos(rad) * len).toFloat())
                val dy = finiteOrZero((sin(rad) * len).toFloat())
                p.shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, cols, pos, Shader.TileMode.CLAMP)
                fc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
            StrokeFillType.PATTERN -> {
                val tile = getEmbeddedPattern(patternId) ?: getOrCreatePatternTile(patternKind, scale.coerceAtLeast(0.5f))
                p.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                fc.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            }
        }
        val maskP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        fc.drawBitmap(mask, 0f, 0f, maskP)
        return fillBmp
    }

    private fun applyStrokeFillToMask(
        canvas: Canvas,
        mask: Bitmap,
        w: Int,
        h: Int,
        scale: Float,
        fillType: StrokeFillType,
        color: Int,
        opacity: Float,
        gradientColors: IntArray,
        gradientStops: List<GradientColorStop>,
        gradientAngleDeg: Float,
        gradientReverse: Boolean,
        patternKind: PatternStyleKind,
        patternId: String?,
        gradientOpacityStops: List<GradientOpacityStop> = emptyList(),
        gradientInterpolation: GradientInterpolation = GradientInterpolation.CLASSIC
    ) {
        val fillBmp = buildStrokeFillBitmap(
            mask, w, h, scale, fillType, color, gradientColors, gradientStops,
            gradientAngleDeg, gradientReverse, patternKind, patternId, gradientOpacityStops, gradientInterpolation
        )
        val outP = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = (opacity * 255f).toInt().coerceIn(0, 255) }
        canvas.drawBitmap(fillBmp, 0f, 0f, outP)
        fillBmp.recycle()
    }

    private fun buildInnerEdgeBitmap(
        src: Bitmap,
        color: Int,
        dx: Float,
        dy: Float,
        blur: Float,
        choke: Float,
        contour: ContourCurve = ContourCurve.LINEAR
    ): Bitmap {
        val w = src.width
        val h = src.height
        val safeBlur = if (blur.isFinite()) blur.coerceIn(0f, 160f) else 0f
        val safeChoke = if (choke.isFinite()) choke.coerceIn(0f, 1f) else 0f
        val alphaMask = src.extractAlpha()
        val inv = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val ic = Canvas(inv)
        ic.drawColor(color)
        val cutP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            if (safeBlur > 0.5f) maskFilter = BlurMaskFilter((safeBlur * (1f - safeChoke * 0.55f)).coerceIn(0.8f, 160f), BlurMaskFilter.Blur.NORMAL)
        }
        ic.drawBitmap(alphaMask, dx, dy, cutP)
        alphaMask.recycle()
        applyContourToAlpha(inv, contour)
        return inv
    }

    private fun maskAndBlend(target: Bitmap, effect: Bitmap, alphaMaskSrc: Bitmap, opacity: Float, mode: BlendMode) {
        val w = target.width
        val h = target.height
        val tPx = IntArray(w * h)
        val ePx = IntArray(w * h)
        val mPx = IntArray(w * h)
        target.getPixels(tPx, 0, w, 0, 0, w, h)
        effect.getPixels(ePx, 0, w, 0, 0, w, h)
        alphaMaskSrc.getPixels(mPx, 0, w, 0, 0, w, h)

        for (i in tPx.indices) {
            val maskA = ((mPx[i] ushr 24) and 0xFF) / 255f
            if (maskA <= 0.004f) continue
            val ef = ePx[i]
            val efA = ((ef ushr 24) and 0xFF) / 255f
            val a = (efA * opacity * maskA).coerceIn(0f, 1f)
            if (a <= 0.004f) continue

            val bg = tPx[i]
            val ba = ((bg ushr 24) and 0xFF) / 255f
            val br = ((bg ushr 16) and 0xFF) / 255f
            val bgr = ((bg ushr 8) and 0xFF) / 255f
            val bb = (bg and 0xFF) / 255f

            val sr = ((ef ushr 16) and 0xFF) / 255f
            val sg = ((ef ushr 8) and 0xFF) / 255f
            val sb = (ef and 0xFF) / 255f

            val (or, og, ob) = CompositorEngine.applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
            val rr = br + (or - br) * a
            val rg = bgr + (og - bgr) * a
            val rb = bb + (ob - bb) * a
            tPx[i] = (((ba * 255f).toInt().coerceIn(0, 255)) shl 24) or
                (((rr * 255f).toInt().coerceIn(0, 255)) shl 16) or
                (((rg * 255f).toInt().coerceIn(0, 255)) shl 8) or
                ((rb * 255f).toInt().coerceIn(0, 255))
        }
        target.setPixels(tPx, 0, w, 0, 0, w, h)
    }

    private fun finiteOrZero(value: Float): Float = if (value.isFinite()) value else 0f

    /** Bounding box [left, top, right, bottom] of pixels with alpha > 0, or null when fully transparent. */
    private fun opaqueBounds(bmp: Bitmap): FloatArray? {
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0 || bmp.isRecycled) return null
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        val chunk = minOf(h, 64)
        val px = IntArray(w * chunk)
        var y = 0
        while (y < h) {
            val rows = minOf(chunk, h - y)
            bmp.getPixels(px, 0, w, 0, y, w, rows)
            var localMinX = w
            var localMaxX = -1
            for (r in 0 until rows) {
                val rowOff = r * w
                var first = -1
                var last = -1
                for (x in 0 until w) {
                    if ((px[rowOff + x] ushr 24) != 0) {
                        if (first < 0) first = x
                        last = x
                    }
                }
                if (first >= 0) {
                    if (first < localMinX) localMinX = first
                    if (last > localMaxX) localMaxX = last
                    if (minY == h) minY = y + r
                    maxY = y + r
                }
            }
            if (localMinX < minX) minX = localMinX
            if (localMaxX > maxX) maxX = localMaxX
            y += rows
        }
        if (maxX < minX || maxY < minY) return null
        return floatArrayOf(minX.toFloat(), minY.toFloat(), (maxX + 1).toFloat(), (maxY + 1).toFloat())
    }

    /** Maximum pixel reach of under-layer effects (shadow distance + blur, glow blur, stroke width) at [scale]. */
    private fun underEffectsReach(style: LayerStyleSpec, scale: Float): Float {
        val s = if (scale.isFinite()) scale.coerceIn(0.01f, 8f) else 1f
        var reach = 0f
        fun add(v: Float) {
            if (v.isFinite() && v > reach) reach = v
        }
        if (style.dropShadowEnabled) {
            add((style.dropShadowDistancePx * s + style.dropShadowBlurPx * s * 2.5f + 6f))
        }
        for (ex in style.extraDropShadows) {
            add(ex.distancePx * s + ex.blurPx * s * 2.5f + 6f)
        }
        if (style.outerGlowEnabled) {
            val blur = style.outerGlowBlurPx * s * 2.5f + style.outerGlowSpread * style.outerGlowBlurPx * s + 6f
            add(blur)
        }
        if (style.strokeEnabled && style.strokePosition != StrokePosition.INSIDE) {
            add(style.strokeWidthPx * s * 1.6f + 6f)
        }
        for (ex in style.extraStrokes) {
            if (ex.position != StrokePosition.INSIDE) add(ex.widthPx * s * 1.6f + 6f)
        }
        return reach.coerceIn(0f, 2048f)
    }

    /** Applies a Photoshop contour curve to a bitmap's alpha channel (identity for LINEAR). */
    private fun applyContourToAlpha(bmp: Bitmap, contour: ContourCurve) {
        if (contour == ContourCurve.LINEAR) return
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return
        val lut = IntArray(256) { i ->
            val v = contour.evaluate(i / 255f)
            if (v.isFinite()) (v.coerceIn(0f, 1f) * 255f).roundToInt() else i
        }
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        if (com.example.engine.core.NativeRustCore.applyContourAlpha(px, lut) == true) {
            bmp.setPixels(px, 0, w, 0, 0, w, h)
            return
        }
        for (i in px.indices) {
            val a = px[i] ushr 24
            if (a == 0) continue
            val na = lut[a]
            px[i] = (na shl 24) or (px[i] and 0x00FFFFFF)
        }
        bmp.setPixels(px, 0, w, 0, 0, w, h)
    }

    private fun applyNoiseToAlpha(bmp: Bitmap, noise: Float) {
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        if (com.example.engine.core.NativeRustCore.applyNoiseAlpha(px, noise) == true) {
            bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            return
        }
        for (i in px.indices) {
            val a = (px[i] ushr 24) and 0xFF
            if (a == 0) continue
            var h = i * 374761393
            h = (h xor (h ushr 13)) * 1274126177
            val n = (((h ushr 16) and 0xFF) / 255f - 0.5f) * 2f * noise
            val na = (a * (1f + n)).toInt().coerceIn(0, 255)
            px[i] = (na shl 24) or (px[i] and 0x00FFFFFF)
        }
        bmp.setPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    }
}
