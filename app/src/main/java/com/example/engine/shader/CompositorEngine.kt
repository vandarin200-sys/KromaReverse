package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.example.engine.retouch.SelectionEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.CurvePoint
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.Lut3D
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic multi-layer compositor implementing all 28 Photoshop blend modes
 * (W3C/Adobe PDF 1.7 formulas), raster masks, clipping masks, monotone cubic
 * Curves LUT evaluation, 3D LUT trilinear grading, Layer Styles, and honest
 * Fallback wireframe overlays for Smart Objects / Type Layers.
 */
object CompositorEngine {

    private class TextLayerCacheEntry(
        val ts: com.example.engine.model.TextBoxState,
        val pixels: IntArray
    )

    private val textLayerCache = object : android.util.LruCache<String, TextLayerCacheEntry>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: TextLayerCacheEntry): Int =
            (value.pixels.size * 4).coerceAtLeast(1)
    }

    /**
     * Byte-bounded cache of rasterized layer content buffers (IntArray in preview space).
     * Keyed by layer identity + bitmap generation + preview size + placement, so an unchanged
     * layer is not re-read from its Bitmap on every composite. Entries are treated as read-only.
     */
    private var rasterLayerCache: android.util.LruCache<String, IntArray> = object : android.util.LruCache<String, IntArray>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: IntArray): Int = value.size.toLong().times(4L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)
    }

    /** Resizes the per-layer content cache; existing entries are dropped. */
    @Synchronized
    fun configureLayerCache(maxBytes: Int) {
        val limit = maxBytes.coerceIn(8 * 1024 * 1024, 128 * 1024 * 1024)
        if (limit == rasterLayerCache.maxSize()) return
        rasterLayerCache = object : android.util.LruCache<String, IntArray>(limit) {
            override fun sizeOf(key: String, value: IntArray): Int = value.size.toLong().times(4L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt().coerceAtLeast(1)
        }
    }

    @Synchronized
    fun clearLayerCaches() {
        rasterLayerCache.evictAll()
        textLayerCache.evictAll()
    }

    /** Renders the document at optional preview scale (e.g., maxDim=640 for real-time scrubbing). */
    fun composite(
        doc: KromaDocument,
        lutCatalog: Map<String, Lut3D>,
        maxDim: Int = 1920,
        showFallbackWireframe: Boolean = true,
        excludedLayerIds: Set<String> = emptySet(),
        maxPixels: Long = 6_000_000L,
        job: Job? = null,
        cancelChannel: Int = 0
    ): Bitmap {
        val dimScale = SelectionEngine.computeSmartPreviewScale(
            doc.width,
            doc.height,
            maxDim = maxDim,
            maxPixels = maxPixels
        )
        val docPixels = doc.width.coerceAtLeast(1).toDouble() * doc.height.coerceAtLeast(1).toDouble()
        val pixelCap = kotlin.math.sqrt(maxPixels.toDouble() / docPixels).toFloat()
        val scale = minOf(dimScale, pixelCap, 1f).coerceAtLeast(0.01f)
        val w = (doc.width * scale).toInt().coerceAtLeast(1)
        val h = (doc.height * scale).toInt().coerceAtLeast(1)

        // Cancellable renders get a fresh token; a newer composite aborts older native blends.
        val renderToken = if (job != null) NativePixelEngine.newRenderToken(cancelChannel) else 0L
        val accum = IntArray(w * h)
        val fallbackOverlays = mutableListOf<Pair<LayerNode, RectF>>()
        val validGroupIds = doc.layers.filter { it.kind == LayerKind.GROUP }.map { it.id }.toSet()
        val childrenByParent: Map<String?, List<LayerNode>> = run {
            val top = doc.layers.filter { layer -> layer.parentId == null || layer.parentId !in validGroupIds }
            val nested = doc.layers.filter { it.parentId != null && it.parentId in validGroupIds }
                .groupBy { it.parentId }
            val map = HashMap<String?, List<LayerNode>>()
            map[null] = top
            for ((k, v) in nested) map[k] = v
            map
        }

        fun maskFor(layer: LayerNode): FloatArray? = extractMaskPixels(layer.mask, w, h)

        fun combineMasks(a: FloatArray?, b: FloatArray?): FloatArray? = when {
            a == null -> b
            b == null -> a
            else -> FloatArray(a.size) { i -> a[i] * b[i] }
        }

        fun alphaOf(buf: IntArray, mask: FloatArray? = null): FloatArray =
            FloatArray(w * h) { i ->
                val a = ((buf[i] ushr 24) and 0xFF) / 255f
                if (mask != null) a * mask[i] else a
            }

        fun blendBuffer(
            target: IntArray,
            src: IntArray,
            opacity: Float,
            mode: BlendMode,
            mask: FloatArray?,
            blendIfStyle: LayerStyleSpec? = null
        ) {
            if (opacity <= 0.001f) return
            if (NativePixelEngine.blendBitmap(
                    accum = target,
                    w = w,
                    h = h,
                    src = src,
                    srcW = w,
                    srcH = h,
                    ox = 0,
                    oy = 0,
                    opacity = opacity,
                    mode = mode,
                    mask = mask,
                    clippedToBelow = false,
                    blendIfStyle = blendIfStyle,
                    token = renderToken
                )
            ) {
                if (renderToken != 0L && !NativePixelEngine.isTokenActive(renderToken)) {
                    job?.ensureActive()
                    throw kotlinx.coroutines.CancellationException("Render superseded")
                }
                return
            }
            val isNormal = mode == BlendMode.NORMAL || mode == BlendMode.PASS_THROUGH
            val n = w * h
            for (i in 0 until n) {
                if (i % w == 0) job?.ensureActive()
                val fg = src[i]
                val fgA = ((fg ushr 24) and 0xFF) / 255f
                if (fgA <= 0.001f) continue
                val m = if (mask != null) mask[i] else 1f
                val bg = target[i]
                val ba = ((bg ushr 24) and 0xFF) / 255f
                val sr = ((fg ushr 16) and 0xFF) / 255f
                val sg = ((fg ushr 8) and 0xFF) / 255f
                val sb = (fg and 0xFF) / 255f
                val br = ((bg ushr 16) and 0xFF) / 255f
                val bgr = ((bg ushr 8) and 0xFF) / 255f
                val bb = (bg and 0xFF) / 255f

                val blendIfA = if (blendIfStyle != null) {
                    val srcLum = 0.2126f * sr + 0.7152f * sg + 0.0722f * sb
                    val dstLum = 0.2126f * br + 0.7152f * bgr + 0.0722f * bb
                    LayerStyleRenderer.computeBlendIfAlpha(srcLum, dstLum, blendIfStyle)
                } else 1f

                val a = (fgA * opacity * m * blendIfA).coerceIn(0f, 1f)
                if (a <= 0.001f) continue
                if (ba <= 0.001f) {
                    target[i] = packArgb(a, sr, sg, sb)
                    continue
                }
                val (or, og, ob) = if (isNormal) {
                    Triple(sr, sg, sb)
                } else {
                    applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
                }
                val ao = a + ba * (1f - a)
                if (ao <= 0.001f) continue
                val wSrc = a * (1f - ba)
                val wBlend = a * ba
                val wBg = (1f - a) * ba
                val outR = (wSrc * sr + wBlend * or + wBg * br) / ao
                val outG = (wSrc * sg + wBlend * og + wBg * bgr) / ao
                val outB = (wSrc * sb + wBlend * ob + wBg * bb) / ao
                target[i] = packArgb(ao, outR, outG, outB)
            }
        }

        /** Blends each under-layer effect (shadow, glow, outer stroke) with its own blend mode. */
        fun blendUnderEffectsInto(
            target: IntArray,
            alphaSource: Bitmap,
            style: LayerStyleSpec,
            opacity: Float,
            mask: FloatArray?
        ) {
            val layers = LayerStyleRenderer.renderUnderEffectsLayers(alphaSource, style, scale)
            for (layer in layers) {
                val bmp = layer.bitmap
                val bw = bmp.width
                val bh = bmp.height
                val px = IntArray(w * h)
                if (bw > 0 && bh > 0) {
                    val region = IntArray(bw * bh)
                    bmp.getPixels(region, 0, bw, 0, 0, bw, bh)
                    val copyW = minOf(bw, w - layer.left)
                    if (copyW > 0) {
                        for (y in 0 until bh) {
                            val ty = y + layer.top
                            if (ty < 0 || ty >= h) continue
                            System.arraycopy(region, y * bw, px, ty * w + layer.left, copyW)
                        }
                    }
                }
                bmp.recycle()
                blendBuffer(target, px, opacity, layer.blend, mask)
            }
        }

        fun bufferFromBitmap(src: Bitmap, layer: LayerNode, unit: Float): IntArray {
            val out = IntArray(w * h)
            val ox = (layer.offsetX * scale).toInt()
            val oy = (layer.offsetY * scale).toInt()
            val centerX = ox + src.width * unit * 0.5f
            val centerY = oy + src.height * unit * 0.5f
            val hasTransform = abs(layer.scaleX - 1f) > 0.005f ||
                abs(layer.scaleY - 1f) > 0.005f ||
                abs(layer.rotationDeg) > 0.25f
            val identityPlacement = !hasTransform &&
                abs(centerX - src.width * unit * 0.5f) < 0.01f &&
                abs(centerY - src.height * unit * 0.5f) < 0.01f &&
                abs(src.width * unit - w) < 0.01f && abs(src.height * unit - h) < 0.01f
            if (identityPlacement && src.width == w && src.height == h) {
                src.getPixels(out, 0, w, 0, 0, w, h)
                return out
            }
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val m = Matrix().apply {
                postTranslate(-src.width * 0.5f, -src.height * 0.5f)
                postScale(layer.scaleX * unit, layer.scaleY * unit)
                postRotate(layer.rotationDeg)
                postTranslate(centerX, centerY)
            }
            Canvas(bmp).drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            bmp.getPixels(out, 0, w, 0, 0, w, h)
            bmp.recycle()
            return out
        }

        fun textContent(layer: LayerNode, ts: com.example.engine.model.TextBoxState, includeBg: Boolean, includeGlyphs: Boolean): IntArray? {
            if (!ts.visible || ts.text.isEmpty()) return null
            val cacheKey = "${layer.id}|$w|$h|$includeBg|$includeGlyphs"
            synchronized(textLayerCache) {
                textLayerCache.get(cacheKey)?.let { cached ->
                    if (cached.ts === ts) return cached.pixels
                }
            }
            // Text opacity is applied once as layer opacity during blending (see compositeSiblings),
            // so background and glyphs cannot double-blend when they overlap.
            val renderState = if (ts.opacity < 0.996f) ts.copy(opacity = 1f) else ts
            val bmp = TextRenderer.renderLayerBitmap(
                w, h, renderState,
                includeBackground = includeBg,
                includeGlyphs = includeGlyphs
            )
            return try {
                // Text position is already encoded in renderState (centerNormX/Y and its own
                // transform). Do not apply layer.offsetX/Y or layer transform again here,
                // otherwise PSD-imported text (and other text layers) shift on re-render.
                val out = IntArray(w * h).also { bmp.getPixels(it, 0, w, 0, 0, w, h) }
                synchronized(textLayerCache) {
                    textLayerCache.put(cacheKey, TextLayerCacheEntry(ts, out))
                }
                out
            } finally {
                bmp.recycle()
            }
        }

        fun cachedContent(key: String, build: () -> IntArray): IntArray {
            synchronized(rasterLayerCache) { rasterLayerCache.get(key) }?.let { return it }
            val rendered = build()
            val bytes = rendered.size.toLong() * 4L
            if (bytes <= rasterLayerCache.maxSize() / 4L) {
                synchronized(rasterLayerCache) { rasterLayerCache.put(key, rendered) }
            }
            return rendered
        }

        fun buildContent(layer: LayerNode): IntArray? = when (layer.kind) {
            LayerKind.SOLID_COLOR -> cachedContent("solid|${layer.solidColor}|${w}x$h") {
                IntArray(w * h) { (0xFF shl 24) or (layer.solidColor and 0x00FFFFFF) }
            }
            LayerKind.GRADIENT_FILL -> cachedContent(
                "grad|${layer.gradientAngleDeg}|${layer.gradientColors.contentHashCode()}|${w}x$h"
            ) {
                val bmp = renderGradientLayer(w, h, layer.gradientColors, layer.gradientAngleDeg)
                val px = IntArray(w * h)
                bmp.getPixels(px, 0, w, 0, 0, w, h)
                bmp.recycle()
                px
            }
            LayerKind.RASTER, LayerKind.SMART_OBJECT, LayerKind.TYPE_LAYER -> {
                val ts = layer.textState
                if (layer.kind == LayerKind.TYPE_LAYER && ts != null) {
                    textContent(layer, ts, includeBg = true, includeGlyphs = true)
                } else {
                    val src = layer.bitmap?.takeIf { !it.isRecycled } ?: return null
                    val cacheKey = "${layer.id}|${layer.kind.ordinal}|${src.generationId}|${src.width}x${src.height}|" +
                        "${w}x$h|$scale|${layer.offsetX}|${layer.offsetY}|${layer.scaleX}|${layer.scaleY}|${layer.rotationDeg}"
                    cachedContent(cacheKey) { bufferFromBitmap(src, layer, unit = scale) }
                }
            }
            else -> null
        }

        fun applyStyleToBuffer(content: IntArray, style: LayerStyleSpec): IntArray {
            val styled = IntArray(w * h)
            val bmp = Bitmap.createBitmap(content, w, h, Bitmap.Config.ARGB_8888)
            try {
                LayerStyleRenderer.renderUnderEffects(bmp, style, scale)?.let { under ->
                    val underPx = IntArray(w * h)
                    under.getPixels(underPx, 0, w, 0, 0, w, h)
                    val underMode = if (style.dropShadowEnabled) style.dropShadowBlend else style.outerGlowBlend
                    blendBuffer(styled, underPx, 1f, underMode, null)
                    under.recycle()
                }
                val overlay = LayerStyleRenderer.renderOverlayEffects(bmp, style, scale)
                val mainPx = IntArray(w * h)
                (overlay ?: bmp).getPixels(mainPx, 0, w, 0, 0, w, h)
                val mainMode = if (style.generalBlendMode != BlendMode.NORMAL) style.generalBlendMode else BlendMode.NORMAL
                blendBuffer(styled, mainPx, 1f, mainMode, null)
                overlay?.recycle()
            } finally {
                bmp.recycle()
            }
            return styled
        }

        /** Renders a layer's style onto its content over transparency, as a standalone pixel buffer. */
        fun applyLocalStyle(content: IntArray, style: LayerStyleSpec): IntArray {
            val styled = IntArray(w * h)
            val bmp = Bitmap.createBitmap(content, w, h, Bitmap.Config.ARGB_8888)
            try {
                LayerStyleRenderer.renderUnderEffects(bmp, style, scale)?.let { under ->
                    val underPx = IntArray(w * h)
                    under.getPixels(underPx, 0, w, 0, 0, w, h)
                    val underMode = if (style.dropShadowEnabled) style.dropShadowBlend else style.outerGlowBlend
                    blendBuffer(styled, underPx, 1f, underMode, null)
                    under.recycle()
                }
                val overlay = LayerStyleRenderer.renderOverlayEffects(bmp, style, scale)
                val mainPx = IntArray(w * h)
                (overlay ?: bmp).getPixels(mainPx, 0, w, 0, 0, w, h)
                val mainMode = if (style.generalBlendMode != BlendMode.NORMAL) style.generalBlendMode else BlendMode.NORMAL
                blendBuffer(styled, mainPx, 1f, mainMode, null)
                overlay?.recycle()
            } finally {
                bmp.recycle()
            }
            return styled
        }

        fun blendStyledLayer(
            target: IntArray,
            layer: LayerNode,
            content: IntArray,
            clipAlpha: FloatArray?
        ) {
            val mask = maskFor(layer)
            val usesStyle = layer.effectsVisible && layer.style.hasAnyActive()
            if (!usesStyle) {
                val opacity = (layer.opacity * layer.fill).coerceIn(0f, 1f)
                blendBuffer(target, content, opacity, layer.blendMode, combineMasks(mask, clipAlpha))
                return
            }
            val style = layer.style
            val bmp = Bitmap.createBitmap(content, w, h, Bitmap.Config.ARGB_8888)
            try {
                blendUnderEffectsInto(
                    target, bmp, style, layer.opacity.coerceIn(0f, 1f),
                    combineMasks(mask, clipAlpha)
                )
                val overlay = LayerStyleRenderer.renderOverlayEffects(bmp, style, scale)
                val mainPx = IntArray(w * h)
                (overlay ?: bmp).getPixels(mainPx, 0, w, 0, 0, w, h)
                val effMode = if (layer.blendMode == BlendMode.NORMAL && style.generalBlendMode != BlendMode.NORMAL) {
                    style.generalBlendMode
                } else layer.blendMode
                val effAlpha = (layer.opacity * layer.fill *
                    (if (layer.effectsVisible) style.advancedBlendOpacity else 1f)).coerceIn(0f, 1f)
                blendBuffer(
                    target, mainPx, effAlpha, effMode,
                    combineMasks(mask, clipAlpha),
                    blendIfStyle = if (layer.effectsVisible && style.hasBlendIfActive()) style else null
                )
                overlay?.recycle()
            } finally {
                bmp.recycle()
            }
        }

        fun applyAdjustmentLayer(layer: LayerNode, target: IntArray, clipAlpha: FloatArray?) {
            if (layer.id in excludedLayerIds || !layer.visible) return
            val adj = layer.adjustment ?: return
            if (adj.isIdentity()) return
            val effAlpha = (layer.opacity * layer.fill).coerceIn(0f, 1f)
            if (effAlpha <= 0.001f) return
            val mask = combineMasks(maskFor(layer), clipAlpha)
            applyAdjustment(target, w, h, adj, effAlpha, lutCatalog, mask)
        }

        lateinit var compositeSiblings: (List<LayerNode>, IntArray) -> Unit
        lateinit var renderGroup: (LayerNode, IntArray, FloatArray?, Boolean) -> FloatArray?

        renderGroup = { group, into, clipAlpha, needAlpha ->
            if (group.id in excludedLayerIds || !group.visible || group.opacity <= 0.001f) {
                null
            } else {
                val children = childrenByParent[group.id].orEmpty()
                val mask = maskFor(group)
                val kOpacity = (group.opacity * group.fill).coerceIn(0f, 1f)
                val style = if (group.effectsVisible && group.style.hasAnyActive()) group.style else null
                if (group.blendMode == BlendMode.PASS_THROUGH) {
                    val before = into.copyOf()
                    // Children composite over the backdrop so child blend modes keep interacting
                    // with layers below the pass-through group.
                    val work = before.copyOf()
                    compositeSiblings(children, work)
                    var overlayPx: IntArray? = null
                    if (style != null) {
                        // Isolated child content is the source for the group's own layer style.
                        val isolatedContent = IntArray(w * h)
                        compositeSiblings(children, isolatedContent)
                        val styleSource = Bitmap.createBitmap(isolatedContent, w, h, Bitmap.Config.ARGB_8888)
                        try {
                            // Under effects sit beneath the group content, so they never change the
                            // backdrop that the children blend with. Show them only where content
                            // does not fully cover the pixel.
                            val underBase = before.copyOf()
                            blendUnderEffectsInto(underBase, styleSource, style, 1f, combineMasks(mask, clipAlpha))
                            val coverage = alphaOf(isolatedContent, mask)
                            for (px in work.indices) {
                                val c = coverage[px]
                                if (c >= 0.999f) continue
                                if (c <= 0.001f) {
                                    work[px] = underBase[px]
                                } else {
                                    val a = underBase[px]
                                    val b = work[px]
                                    val ar = ((a ushr 16) and 0xFF) * (1f - c) + ((b ushr 16) and 0xFF) * c
                                    val ag = ((a ushr 8) and 0xFF) * (1f - c) + ((b ushr 8) and 0xFF) * c
                                    val ab = (a and 0xFF) * (1f - c) + ((b and 0xFF)) * c
                                    val aa = ((a ushr 24) and 0xFF) * (1f - c) + ((b ushr 24) and 0xFF) * c
                                    work[px] = packArgb(aa / 255f, ar / 255f, ag / 255f, ab / 255f)
                                }
                            }
                            LayerStyleRenderer.renderOverlayEffects(styleSource, style, scale)?.let { overlay ->
                                val px = IntArray(w * h)
                                overlay.getPixels(px, 0, w, 0, 0, w, h)
                                overlayPx = px
                                overlay.recycle()
                            }
                        } finally {
                            styleSource.recycle()
                        }
                    }
                    val effective = if (clipAlpha == null && mask == null && kOpacity >= 0.999f) {
                        null
                    } else {
                        FloatArray(w * h) { i ->
                            val m = if (mask != null) mask[i] else 1f
                            val c = if (clipAlpha != null) clipAlpha[i] else 1f
                            (kOpacity * m * c).coerceIn(0f, 1f)
                        }
                    }
                    if (effective == null) {
                        System.arraycopy(work, 0, into, 0, work.size)
                    } else {
                        for (i in into.indices) {
                            val k = effective[i]
                            val a = before[i]
                            val b = work[i]
                            if (k <= 0.001f) {
                                into[i] = a
                            } else if (k >= 0.999f) {
                                into[i] = b
                            } else {
                                val ar = ((a ushr 16) and 0xFF) * (1f - k) + ((b ushr 16) and 0xFF) * k
                                val ag = ((a ushr 8) and 0xFF) * (1f - k) + ((b ushr 8) and 0xFF) * k
                                val ab = (a and 0xFF) * (1f - k) + (b and 0xFF) * k
                                val aa = ((a ushr 24) and 0xFF) * (1f - k) + ((b ushr 24) and 0xFF) * k
                                into[i] = packArgb(aa / 255f, ar / 255f, ag / 255f, ab / 255f)
                            }
                        }
                    }
                    val overlay = overlayPx
                    if (overlay != null && style != null) {
                        val overlayMode = if (style.generalBlendMode != BlendMode.NORMAL) {
                            style.generalBlendMode
                        } else BlendMode.NORMAL
                        val overlayAlpha = (kOpacity * style.advancedBlendOpacity).coerceIn(0f, 1f)
                        blendBuffer(
                            into, overlay, overlayAlpha, overlayMode, combineMasks(mask, clipAlpha),
                            blendIfStyle = if (style.hasBlendIfActive()) style else null
                        )
                    }
                    if (needAlpha) {
                        val isolated = IntArray(w * h)
                        compositeSiblings(children, isolated)
                        alphaOf(isolated, mask)
                    } else null
                } else {
                    val raw = IntArray(w * h)
                    compositeSiblings(children, raw)
                    val styled = if (style != null) applyStyleToBuffer(raw, style) else raw
                    if (mask != null) {
                        for (i in styled.indices) {
                            val a = ((styled[i] ushr 24) and 0xFF) * mask[i]
                            styled[i] = (styled[i] and 0x00FFFFFF) or (a.toInt().coerceIn(0, 255) shl 24)
                        }
                    }
                    val baseAlpha = if (needAlpha) alphaOf(styled) else null
                    blendBuffer(
                        into, styled, kOpacity, group.blendMode, clipAlpha,
                        blendIfStyle = if (style != null && style.hasBlendIfActive()) style else null
                    )
                    baseAlpha
                }
            }
        }

        compositeSiblings = { siblings, target ->
            var i = 0
            while (i < siblings.size) {
                job?.ensureActive()
                val base = siblings[i]
                var chainEnd = i + 1
                while (chainEnd < siblings.size && siblings[chainEnd].clippedToBelow) chainEnd++
                val chain = siblings.subList(i + 1, chainEnd)
                val baseVisible = base.id !in excludedLayerIds && (base.kind == LayerKind.GROUP || base.visible)
                if (!baseVisible) {
                    i = chainEnd
                    continue
                }
                var baseAlpha: FloatArray? = null
                when {
                    base.kind == LayerKind.ADJUSTMENT -> applyAdjustmentLayer(base, target, null)
                    base.kind == LayerKind.GROUP -> {
                        baseAlpha = renderGroup(base, target, null, chain.isNotEmpty())
                    }
                    else -> {
                        val ts = base.textState
                        val textOpacity = if (base.kind == LayerKind.TYPE_LAYER && ts != null) {
                            ts.opacity.coerceIn(0f, 1f)
                        } else 1f
                        val effectiveBase = if (textOpacity != 1f) {
                            base.copy(opacity = (base.opacity * textOpacity).coerceIn(0f, 1f))
                        } else base
                        if (effectiveBase.opacity > 0.001f) {
                            val styledTextWithBg = base.kind == LayerKind.TYPE_LAYER && ts != null &&
                                ts.visible && ts.text.isNotEmpty() && ts.bgEnabled &&
                                base.effectsVisible && base.style.hasAnyActive()
                            if (styledTextWithBg && ts != null) {
                                // Background and glyphs form one layer content so layer opacity,
                                // fill, blend mode, mask and Blend If apply once (no double opacity).
                                val bg = textContent(base, ts, includeBg = true, includeGlyphs = false)
                                val glyph = textContent(base, ts, includeBg = false, includeGlyphs = true)
                                if (glyph != null) {
                                    val styledGlyph = applyLocalStyle(glyph, base.style)
                                    val combined = (bg ?: IntArray(w * h)).copyOf()
                                    blendBuffer(combined, styledGlyph, 1f, BlendMode.NORMAL, null)
                                    if (chain.isNotEmpty()) baseAlpha = alphaOf(combined, maskFor(base))
                                    val style = base.style
                                    val effMode = if (effectiveBase.blendMode == BlendMode.NORMAL && style.generalBlendMode != BlendMode.NORMAL) {
                                        style.generalBlendMode
                                    } else effectiveBase.blendMode
                                    val effAlpha = (effectiveBase.opacity * effectiveBase.fill *
                                        (if (base.effectsVisible) style.advancedBlendOpacity else 1f)).coerceIn(0f, 1f)
                                    blendBuffer(
                                        target, combined, effAlpha, effMode, maskFor(base),
                                        blendIfStyle = if (base.effectsVisible && style.hasBlendIfActive()) style else null
                                    )
                                }
                            } else {
                                val content = buildContent(base)
                                if (content != null) {
                                    if (chain.isNotEmpty()) baseAlpha = alphaOf(content, maskFor(base))
                                    blendStyledLayer(target, effectiveBase, content, null)
                                }
                            }
                        }
                    }
                }
                for (clipped in chain) {
                    if (clipped.id in excludedLayerIds || !clipped.visible || clipped.opacity <= 0.001f) continue
                    when (clipped.kind) {
                        LayerKind.ADJUSTMENT -> applyAdjustmentLayer(clipped, target, baseAlpha)
                        LayerKind.GROUP -> renderGroup(clipped, target, baseAlpha, false)
                        else -> {
                            val content = buildContent(clipped) ?: continue
                            blendStyledLayer(target, clipped, content, baseAlpha)
                        }
                    }
                }
                if (showFallbackWireframe) {
                    for (l in siblings.subList(i, chainEnd)) {
                        if (l.visible && l.id !in excludedLayerIds &&
                            (l.kind == LayerKind.SMART_OBJECT || (l.kind == LayerKind.TYPE_LAYER && l.textState == null))
                        ) {
                            fallbackOverlays.add(l to RectF(w * 0.08f, h * 0.08f, w * 0.92f, h * 0.92f))
                        }
                    }
                }
                i = chainEnd
            }
        }

        compositeSiblings(childrenByParent[null].orEmpty(), accum)

        val out = Bitmap.createBitmap(accum, 0, w, w, h, Bitmap.Config.ARGB_8888)
        if (fallbackOverlays.isEmpty()) return out

        val mutable = out.copy(Bitmap.Config.ARGB_8888, true)
        out.recycle()
        val canvas = Canvas(mutable)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.rgb(184, 84, 74)
            strokeWidth = max(2f, w / 360f)
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        val tagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 22, 16, 15)
            style = Paint.Style.FILL
        }
        val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(232, 168, 160)
            textSize = max(14f, w / 34f)
            isFakeBoldText = true
        }
        fallbackOverlays.forEach { (layer, rect) ->
            canvas.drawRect(rect, strokePaint)
            val label = layer.name.take(22)
            val tw = txtPaint.measureText(label)
            canvas.drawRect(rect.left, rect.top, rect.left + tw + 16f, rect.top + txtPaint.textSize + 12f, tagPaint)
            canvas.drawText(label, rect.left + 8f, rect.top + txtPaint.textSize + 4f, txtPaint)
        }
        return mutable
    }

    internal fun renderGradientLayer(w: Int, h: Int, colors: IntArray, angleDeg: Float): Bitmap {
        com.example.engine.core.NativeRustCore.linearGradientPixels(w, h, colors, angleDeg)?.let { pixels ->
            if (pixels.size == w * h) {
                return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            }
        }
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rad = angleDeg * PI / 180.0
        val cx = w * 0.5f
        val cy = h * 0.5f
        val len = sqrt((w * w + h * h).toDouble()).toFloat() * 0.5f
        val dx = (cos(rad) * len).toFloat()
        val dy = (sin(rad) * len).toFloat()
        val safeColors = if (colors.size >= 2) colors else intArrayOf(Color.BLACK, Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy, safeColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        return bmp
    }

    private fun blendConstant(
        accum: IntArray,
        w: Int,
        h: Int,
        sr: Float,
        sg: Float,
        sb: Float,
        opacity: Float,
        mode: BlendMode,
        mask: com.example.engine.model.LayerMask?
    ) {
        val maskPixels = extractMaskPixels(mask, w, h)
        if (NativePixelEngine.blendConstant(accum, accum.size, sr, sg, sb, opacity, mode, maskPixels)) {
            return
        }
        for (i in accum.indices) {
            val m = if (maskPixels != null) maskPixels[i] else 1f
            val a = opacity * m
            if (a <= 0.001f) continue
            val bg = accum[i]
            val ba = ((bg ushr 24) and 0xFF) / 255f
            val br = ((bg ushr 16) and 0xFF) / 255f
            val bgr = ((bg ushr 8) and 0xFF) / 255f
            val bb = (bg and 0xFF) / 255f

            val (or, og, ob) = if (ba <= 0.001f) Triple(sr, sg, sb) else applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
            val ao = a + ba * (1f - a)
            if (ao <= 0.001f) continue
            val wSrc = a * (1f - ba)
            val wBlend = a * ba
            val wBg = (1f - a) * ba
            val rr = (wSrc * sr + wBlend * or + wBg * br) / ao
            val rg = (wSrc * sg + wBlend * og + wBg * bgr) / ao
            val rb = (wSrc * sb + wBlend * ob + wBg * bb) / ao
            accum[i] = packArgb(ao, rr, rg, rb)
        }
    }

    private fun blendBitmap(
        accum: IntArray,
        w: Int,
        h: Int,
        src: Bitmap,
        ox: Int,
        oy: Int,
        opacity: Float,
        mode: BlendMode,
        mask: com.example.engine.model.LayerMask?,
        clippedToBelow: Boolean,
        blendIfStyle: LayerStyleSpec? = null
    ) {
        val srcW = src.width
        val srcH = src.height
        val srcCount = srcW * srcH
        val srcPixels = com.example.engine.core.BufferPool.acquireInt(srcCount)
        val maskPixels = extractMaskPixels(mask, w, h)
        try {
            src.getPixels(srcPixels, 0, srcW, 0, 0, srcW, srcH)
            if (NativePixelEngine.blendBitmap(
                    accum = accum,
                    w = w,
                    h = h,
                    src = srcPixels,
                    srcW = srcW,
                    srcH = srcH,
                    ox = ox,
                    oy = oy,
                    opacity = opacity,
                    mode = mode,
                    mask = maskPixels,
                    clippedToBelow = clippedToBelow,
                    blendIfStyle = blendIfStyle
                )
            ) {
                return
            }

            val yStart = oy.coerceAtLeast(0)
            val yEnd = (oy + srcH).coerceAtMost(h)
            val xStart = ox.coerceAtLeast(0)
            val xEnd = (ox + srcW).coerceAtMost(w)

            for (y in yStart until yEnd) {
                val sy = y - oy
                val rowOff = y * w
                val srcRow = sy * srcW
                for (x in xStart until xEnd) {
                    val sx = x - ox
                    val i = rowOff + x
                val fg = srcPixels[srcRow + sx]
                val fgA = ((fg ushr 24) and 0xFF) / 255f
                if (fgA <= 0.001f) continue
                val m = if (maskPixels != null) maskPixels[i] else 1f
                val bg = accum[i]
                val ba = ((bg ushr 24) and 0xFF) / 255f
                if (clippedToBelow && ba <= 0.001f) continue

                val sr = ((fg ushr 16) and 0xFF) / 255f
                val sg = ((fg ushr 8) and 0xFF) / 255f
                val sb = (fg and 0xFF) / 255f
                val br = ((bg ushr 16) and 0xFF) / 255f
                val bgr = ((bg ushr 8) and 0xFF) / 255f
                val bb = (bg and 0xFF) / 255f

                val blendIfA = if (blendIfStyle != null) {
                    val srcLum = 0.2126f * sr + 0.7152f * sg + 0.0722f * sb
                    val dstLum = 0.2126f * br + 0.7152f * bgr + 0.0722f * bb
                    LayerStyleRenderer.computeBlendIfAlpha(srcLum, dstLum, blendIfStyle)
                } else 1f

                val a = (fgA * opacity * m * blendIfA).coerceIn(0f, 1f)
                if (a <= 0.001f) continue

                if (ba <= 0.001f) {
                    accum[i] = packArgb(a, sr, sg, sb)
                    continue
                }
                val (or, og, ob) = if (mode == BlendMode.NORMAL || mode == BlendMode.PASS_THROUGH) {
                    Triple(sr, sg, sb)
                } else {
                    applyBlend(br, bgr, bb, sr, sg, sb, mode, i)
                }
                val outA = a + ba * (1f - a)
                if (outA <= 0.001f) continue
                val wSrc = a * (1f - ba)
                val wBlend = a * ba
                val wBg = (1f - a) * ba
                val outR = (wSrc * sr + wBlend * or + wBg * br) / outA
                val outG = (wSrc * sg + wBlend * og + wBg * bgr) / outA
                val outB = (wSrc * sb + wBlend * ob + wBg * bb) / outA
                accum[i] = packArgb(outA, outR, outG, outB)
            }
        }
        } finally {
            com.example.engine.core.BufferPool.releaseInt(srcPixels)
            com.example.engine.core.BufferPool.releaseFloat(maskPixels)
        }
    }

    private fun extractMaskPixels(mask: com.example.engine.model.LayerMask?, w: Int, h: Int): FloatArray? {
        if (mask == null || !mask.enabled || mask.bitmap == null || mask.bitmap.isRecycled) return null
        val mb = mask.bitmap
        val scaled = if (mb.width != w || mb.height != h) Bitmap.createScaledBitmap(mb, w, h, true) else mb
        val count = w * h
        val raw = com.example.engine.core.BufferPool.acquireInt(count)
        try {
            scaled.getPixels(raw, 0, w, 0, 0, w, h)
            val out = com.example.engine.core.BufferPool.acquireFloat(count)
            val inv255 = 1f / 255f
            if (mask.inverted) {
                for (i in 0 until count) out[i] = 1f - (((raw[i] ushr 16) and 0xFF) * inv255)
            } else {
                for (i in 0 until count) out[i] = ((raw[i] ushr 16) and 0xFF) * inv255
            }
            return out
        } finally {
            com.example.engine.core.BufferPool.releaseInt(raw)
            if (scaled !== mb) scaled.recycle()
        }
    }

    /** Applies Photoshop Adjustments (Exposure, Contrast, Highlights/Shadows, Temp/Tint, Sat/Vibrance, Curves LUT, 3D LUT, Grain, Vignette). */
    private fun applyAdjustment(
        accum: IntArray,
        w: Int,
        h: Int,
        adj: AdjustmentParams,
        layerOpacity: Float,
        lutCatalog: Map<String, Lut3D>,
        maskPixels: FloatArray?
    ) {
        val rgbLut = buildCurveLut256(adj.rgbCurve)
        val rLut = buildCurveLut256(adj.redCurve)
        val gLut = buildCurveLut256(adj.greenCurve)
        val bLut = buildCurveLut256(adj.blueCurve)
        val activeLut = adj.lutId?.let { lutCatalog[it] }
        val expGain = 2f.pow(adj.exposure)
        val contrastFactor = 1f + adj.contrast * 0.9f
        if (NativePixelEngine.applyAdjustment(
                accum = accum,
                w = w,
                h = h,
                rgbLut = rgbLut,
                rLut = rLut,
                gLut = gLut,
                bLut = bLut,
                adj = adj,
                layerOpacity = layerOpacity,
                lut3d = activeLut,
                mask = maskPixels
            )
        ) {
            return
        }
        val halfW = w * 0.5f
        val halfH = h * 0.5f
        val invMaxDist = 1f / sqrt(halfW * halfW + halfH * halfH).coerceAtLeast(1f)

        for (y in 0 until h) {
            val dy = (y - halfH)
            val rowOff = y * w
            for (x in 0 until w) {
                val i = rowOff + x
                val px = accum[i]
                val a = ((px ushr 24) and 0xFF) / 255f
                if (a <= 0.001f) continue
                val m = if (maskPixels != null) maskPixels[i] else 1f
                val eff = (layerOpacity * m).coerceIn(0f, 1f)
                if (eff <= 0.001f) continue

                val origR = ((px ushr 16) and 0xFF) / 255f
                val origG = ((px ushr 8) and 0xFF) / 255f
                val origB = (px and 0xFF) / 255f

                // Single-pass tonality + per-channel curve LUT + WB + master RGB curve LUT
                val rCh = rLut[(applyTonality((origR * expGain).coerceIn(0f, 1f), adj, contrastFactor) * 255f).toInt().coerceIn(0, 255)]
                val gCh = gLut[(applyTonality((origG * expGain).coerceIn(0f, 1f), adj, contrastFactor) * 255f).toInt().coerceIn(0, 255)]
                val bCh = bLut[(applyTonality((origB * expGain).coerceIn(0f, 1f), adj, contrastFactor) * 255f).toInt().coerceIn(0, 255)]
                var r = rgbLut[((rCh + adj.temperature * 0.11f + adj.tint * 0.04f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)]
                var g = rgbLut[((gCh - adj.tint * 0.08f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)]
                var b = rgbLut[((bCh - adj.temperature * 0.11f + adj.tint * 0.04f).coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)]

                // 3D LUT trilinear grading
                if (activeLut != null && adj.lutIntensity > 0.001f) {
                    val (lr, lg, lb) = activeLut.sample(r, g, b)
                    val k = adj.lutIntensity.coerceIn(0f, 1f)
                    r = r + (lr - r) * k
                    g = g + (lg - g) * k
                    b = b + (lb - b) * k
                }

                // Saturation / Vibrance / B&W
                val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
                if (adj.blackAndWhite) {
                    r = lum; g = lum; b = lum
                } else {
                    if (adj.vibrance != 0f) {
                        val maxC = max(r, max(g, b))
                        val minC = min(r, min(g, b))
                        val curSat = maxC - minC
                        val vibFactor = 1f + adj.vibrance * (1f - curSat) * 0.85f
                        r = (lum + (r - lum) * vibFactor).coerceIn(0f, 1f)
                        g = (lum + (g - lum) * vibFactor).coerceIn(0f, 1f)
                        b = (lum + (b - lum) * vibFactor).coerceIn(0f, 1f)
                    }
                    if (adj.saturation != 0f) {
                        val satFactor = (1f + adj.saturation).coerceAtLeast(0f)
                        r = (lum + (r - lum) * satFactor).coerceIn(0f, 1f)
                        g = (lum + (g - lum) * satFactor).coerceIn(0f, 1f)
                        b = (lum + (b - lum) * satFactor).coerceIn(0f, 1f)
                    }
                }

                if (adj.invert) {
                    r = 1f - r; g = 1f - g; b = 1f - b
                }

                // Subtle silver halide monochromatic grain (deterministic hash)
                if (adj.grain > 0.001f) {
                    val n = hashNoise(x, y) * adj.grain * 0.14f
                    r = (r + n).coerceIn(0f, 1f)
                    g = (g + n).coerceIn(0f, 1f)
                    b = (b + n).coerceIn(0f, 1f)
                }

                // Optical vignette
                if (adj.vignette > 0.001f) {
                    val dx = x - halfW
                    val distNorm = sqrt(dx * dx + dy * dy) * invMaxDist
                    val vig = (1f - (distNorm * distNorm * adj.vignette * 0.72f)).coerceIn(0.18f, 1f)
                    r *= vig; g *= vig; b *= vig
                }

                val outR = origR + (r - origR) * eff
                val outG = origG + (g - origG) * eff
                val outB = origB + (b - origB) * eff
                accum[i] = packArgb(a, outR, outG, outB)
            }
        }
    }

    private fun applyTonality(v: Float, adj: AdjustmentParams, contrastFactor: Float): Float {
        var c = v
        if (adj.highlights != 0f || adj.shadows != 0f) {
            val s = (1f - c).pow(2)
            val hi = c.pow(2)
            c = (c + adj.shadows * s * 0.35f + adj.highlights * hi * 0.35f).coerceIn(0f, 1f)
        }
        if (adj.contrast != 0f) {
            c = ((c - 0.5f) * contrastFactor + 0.5f).coerceIn(0f, 1f)
        }
        return c
    }

    private fun hashNoise(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return ((h and 0xFFFF) / 32767.5f) - 1f
    }

    /** Piecewise monotone smooth interpolation producing a 256-entry 0..1 LUT from curve points. */
    fun buildCurveLut256(points: List<CurvePoint>): FloatArray {
        val xs = FloatArray(points.size) { points[it].x }
        val ys = FloatArray(points.size) { points[it].y }
        com.example.engine.core.NativeRustCore.curveLut256(xs, ys)?.let { if (it.size == 256) return it }
        val sorted = points.sortedBy { it.x }.ifEmpty { AdjustmentParams.defaultCurve() }
        val lut = FloatArray(256)
        for (i in 0..255) {
            val t = i / 255f
            if (t <= sorted.first().x) {
                lut[i] = sorted.first().y.coerceIn(0f, 1f)
            } else if (t >= sorted.last().x) {
                lut[i] = sorted.last().y.coerceIn(0f, 1f)
            } else {
                var seg = 0
                for (k in 0 until sorted.lastIndex) {
                    if (t >= sorted[k].x && t <= sorted[k + 1].x) {
                        seg = k
                        break
                    }
                }
                val p0 = sorted[max(0, seg - 1)]
                val p1 = sorted[seg]
                val p2 = sorted[seg + 1]
                val p3 = sorted[min(sorted.lastIndex, seg + 2)]
                val span = (p2.x - p1.x).coerceAtLeast(1e-4f)
                val u = ((t - p1.x) / span).coerceIn(0f, 1f)
                val u2 = u * u
                val u3 = u2 * u
                // Catmull-Rom smooth spline clamped cleanly to [0, 1]
                val y = 0.5f * (
                    (2f * p1.y) +
                        (-p0.y + p2.y) * u +
                        (2f * p0.y - 5f * p1.y + 4f * p2.y - p3.y) * u2 +
                        (-p0.y + 3f * p1.y - 3f * p2.y + p3.y) * u3
                    )
                lut[i] = y.coerceIn(0f, 1f)
            }
        }
        return lut
    }

    /** Exact W3C / Adobe PDF 1.7 blend equations for all 28 Photoshop blend modes. */
    fun applyBlend(
        br: Float, bg: Float, bb: Float,
        sr: Float, sg: Float, sb: Float,
        mode: BlendMode,
        pixelSeed: Int = 0
    ): Triple<Float, Float, Float> {
        com.example.engine.core.NativeRustCore
            .blendPixel(br, bg, bb, sr, sg, sb, mode.ordinal, pixelSeed)
            ?.let { if (it.size >= 3) return Triple(it[0], it[1], it[2]) }
        return applyBlendFallback(br, bg, bb, sr, sg, sb, mode, pixelSeed)
    }

    /** Exact W3C / Adobe PDF 1.7 blend equations for all 28 Photoshop blend modes. */
    private fun applyBlendFallback(
        br: Float, bg: Float, bb: Float,
        sr: Float, sg: Float, sb: Float,
        mode: BlendMode,
        pixelSeed: Int = 0
    ): Triple<Float, Float, Float> = when (mode) {
        BlendMode.NORMAL, BlendMode.PASS_THROUGH -> Triple(sr, sg, sb)
        BlendMode.DISSOLVE -> if ((hashNoise(pixelSeed, 17) > 0f)) Triple(sr, sg, sb) else Triple(br, bg, bb)
        BlendMode.DARKEN -> Triple(min(br, sr), min(bg, sg), min(bb, sb))
        BlendMode.MULTIPLY -> Triple(br * sr, bg * sg, bb * sb)
        BlendMode.COLOR_BURN -> Triple(burn(br, sr), burn(bg, sg), burn(bb, sb))
        BlendMode.LINEAR_BURN -> Triple((br + sr - 1f).coerceIn(0f, 1f), (bg + sg - 1f).coerceIn(0f, 1f), (bb + sb - 1f).coerceIn(0f, 1f))
        BlendMode.DARKER_COLOR -> if (lum(sr, sg, sb) < lum(br, bg, bb)) Triple(sr, sg, sb) else Triple(br, bg, bb)
        BlendMode.LIGHTEN -> Triple(max(br, sr), max(bg, sg), max(bb, sb))
        BlendMode.SCREEN -> Triple(br + sr - br * sr, bg + sg - bg * sg, bb + sb - bb * sb)
        BlendMode.COLOR_DODGE -> Triple(dodge(br, sr), dodge(bg, sg), dodge(bb, sb))
        BlendMode.LINEAR_DODGE -> Triple((br + sr).coerceIn(0f, 1f), (bg + sg).coerceIn(0f, 1f), (bb + sb).coerceIn(0f, 1f))
        BlendMode.LIGHTER_COLOR -> if (lum(sr, sg, sb) > lum(br, bg, bb)) Triple(sr, sg, sb) else Triple(br, bg, bb)
        BlendMode.OVERLAY -> Triple(hardLight(sr, br), hardLight(sg, bg), hardLight(sb, bb))
        BlendMode.SOFT_LIGHT -> Triple(softLight(br, sr), softLight(bg, sg), softLight(bb, sb))
        BlendMode.HARD_LIGHT -> Triple(hardLight(br, sr), hardLight(bg, sg), hardLight(bb, sb))
        BlendMode.VIVID_LIGHT -> Triple(vividLight(br, sr), vividLight(bg, sg), vividLight(bb, sb))
        BlendMode.LINEAR_LIGHT -> Triple((br + 2f * sr - 1f).coerceIn(0f, 1f), (bg + 2f * sg - 1f).coerceIn(0f, 1f), (bb + 2f * sb - 1f).coerceIn(0f, 1f))
        BlendMode.PIN_LIGHT -> Triple(pinLight(br, sr), pinLight(bg, sg), pinLight(bb, sb))
        BlendMode.HARD_MIX -> Triple(
            if (br + sr >= 1f) 1f else 0f,
            if (bg + sg >= 1f) 1f else 0f,
            if (bb + sb >= 1f) 1f else 0f
        )
        BlendMode.DIFFERENCE -> Triple(abs(br - sr), abs(bg - sg), abs(bb - sb))
        BlendMode.EXCLUSION -> Triple(br + sr - 2f * br * sr, bg + sg - 2f * bg * sg, bb + sb - 2f * bb * sb)
        BlendMode.SUBTRACT -> Triple((br - sr).coerceIn(0f, 1f), (bg - sg).coerceIn(0f, 1f), (bb - sb).coerceIn(0f, 1f))
        BlendMode.DIVIDE -> Triple(
            if (sr <= 0.001f) 1f else (br / sr).coerceIn(0f, 1f),
            if (sg <= 0.001f) 1f else (bg / sg).coerceIn(0f, 1f),
            if (sb <= 0.001f) 1f else (bb / sb).coerceIn(0f, 1f)
        )
        BlendMode.HUE -> setLum(setSat(sr, sg, sb, sat(br, bg, bb)), lum(br, bg, bb))
        BlendMode.SATURATION -> setLum(setSat(br, bg, bb, sat(sr, sg, sb)), lum(br, bg, bb))
        BlendMode.COLOR -> setLum(Triple(sr, sg, sb), lum(br, bg, bb))
        BlendMode.LUMINOSITY -> setLum(Triple(br, bg, bb), lum(sr, sg, sb))
    }

    private fun burn(b: Float, s: Float): Float =
        if (b >= 1f) 1f else if (s <= 0.001f) 0f else (1f - min(1f, (1f - b) / s))

    private fun dodge(b: Float, s: Float): Float =
        if (b <= 0f) 0f else if (s >= 0.999f) 1f else min(1f, b / (1f - s))

    private fun hardLight(b: Float, s: Float): Float =
        if (s <= 0.5f) (2f * b * s).coerceIn(0f, 1f) else (1f - 2f * (1f - b) * (1f - s)).coerceIn(0f, 1f)

    private fun softLight(b: Float, s: Float): Float =
        if (s <= 0.5f) {
            (b - (1f - 2f * s) * b * (1f - b)).coerceIn(0f, 1f)
        } else {
            val d = if (b <= 0.25f) ((16f * b - 12f) * b + 4f) * b else sqrt(b)
            (b + (2f * s - 1f) * (d - b)).coerceIn(0f, 1f)
        }

    private fun vividLight(b: Float, s: Float): Float =
        if (s <= 0.5f) burn(b, 2f * s) else dodge(b, 2f * (s - 0.5f))

    private fun pinLight(b: Float, s: Float): Float =
        if (s <= 0.5f) min(b, 2f * s) else max(b, 2f * (s - 0.5f))

    private fun lum(r: Float, g: Float, b: Float): Float = 0.3f * r + 0.59f * g + 0.11f * b
    private fun sat(r: Float, g: Float, b: Float): Float = max(r, max(g, b)) - min(r, min(g, b))

    private fun setLum(rgb: Triple<Float, Float, Float>, l: Float): Triple<Float, Float, Float> {
        val d = l - lum(rgb.first, rgb.second, rgb.third)
        val r = rgb.first + d
        val g = rgb.second + d
        val b = rgb.third + d
        val newL = lum(r, g, b)
        val minC = min(r, min(g, b))
        val maxC = max(r, max(g, b))
        var rr = r; var gg = g; var bb = b
        if (minC < 0f && (newL - minC) > 1e-4f) {
            rr = newL + ((rr - newL) * newL) / (newL - minC)
            gg = newL + ((gg - newL) * newL) / (newL - minC)
            bb = newL + ((bb - newL) * newL) / (newL - minC)
        }
        if (maxC > 1f && (maxC - newL) > 1e-4f) {
            rr = newL + ((rr - newL) * (1f - newL)) / (maxC - newL)
            gg = newL + ((gg - newL) * (1f - newL)) / (maxC - newL)
            bb = newL + ((bb - newL) * (1f - newL)) / (maxC - newL)
        }
        return Triple(rr.coerceIn(0f, 1f), gg.coerceIn(0f, 1f), bb.coerceIn(0f, 1f))
    }

    private fun setSat(r: Float, g: Float, b: Float, s: Float): Triple<Float, Float, Float> {
        val arr = floatArrayOf(r, g, b)
        val idx = arrayOf(0, 1, 2).sortedBy { arr[it] }
        val minI = idx[0]; val midI = idx[1]; val maxI = idx[2]
        if (arr[maxI] > arr[minI]) {
            arr[midI] = ((arr[midI] - arr[minI]) * s) / (arr[maxI] - arr[minI])
            arr[maxI] = s
        } else {
            arr[midI] = 0f
            arr[maxI] = 0f
        }
        arr[minI] = 0f
        return Triple(arr[0], arr[1], arr[2])
    }

    private fun packArgb(a: Float, r: Float, g: Float, b: Float): Int =
        ((a.coerceIn(0f, 1f) * 255f).toInt() shl 24) or
            ((r.coerceIn(0f, 1f) * 255f).toInt() shl 16) or
            ((g.coerceIn(0f, 1f) * 255f).toInt() shl 8) or
            (b.coerceIn(0f, 1f) * 255f).toInt()

    /** Computes a 64-bin luminance histogram for the interactive Curves panel. */
    fun computeHistogram(bitmap: Bitmap?, bins: Int = 48): FloatArray {
        val out = FloatArray(bins)
        if (bitmap == null || bitmap.isRecycled) return out
        val step = max(1, (bitmap.width * bitmap.height) / 10_000)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        if (NativePixelEngine.computeHistogram(pixels, pixels.size, step, out, bins)) {
            return out
        }
        var maxVal = 1f
        var i = 0
        while (i < pixels.size) {
            val px = pixels[i]
            val lum = (0.299f * Color.red(px) + 0.587f * Color.green(px) + 0.114f * Color.blue(px)) / 255f
            val b = (lum * (bins - 1)).toInt().coerceIn(0, bins - 1)
            out[b] += 1f
            if (out[b] > maxVal) maxVal = out[b]
            i += step
        }
        for (k in out.indices) out[k] = (out[k] / maxVal).coerceIn(0f, 1f)
        return out
    }
}
