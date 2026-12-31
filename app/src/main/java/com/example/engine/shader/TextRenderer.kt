package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.retouch.FreeTransformGeometry
import com.example.engine.retouch.FreeTransformRenderer
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared non-destructive text layout and renderer used by BOTH the live interactive
 * TextCanvasOverlay and CompositorEngine (plus PNG/JPG/PSD export) so text size,
 * wrapping, style, pivot, rotation, and scale match pixel-for-pixel at any zoom level.
 */
object TextRenderer {

    private val customTypefaces = mutableMapOf<String, Typeface>()

    fun registerCustomTypeface(id: String, typeface: Typeface) {
        customTypefaces[id] = typeface
    }

    fun unregisterCustomTypeface(id: String) {
        customTypefaces.remove(id)
    }

    fun customTypefaceFor(id: String?): Typeface? = id?.let { customTypefaces[it] }

    fun typefaceFor(option: TextFontOption): Typeface = when (option) {
        TextFontOption.SANS -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        TextFontOption.SANS_BOLD -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        TextFontOption.SERIF -> Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        TextFontOption.MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        TextFontOption.COMIC -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
    }

    fun typefaceForState(state: TextBoxState): Typeface {
        val base = customTypefaceFor(state.customFontId) ?: typefaceFor(state.fontOption)
        val wantBold = state.bold || state.fontWeight >= 600
        val wantItalic = state.italic
        val styleBits = (if (wantBold) Typeface.BOLD else 0) or (if (wantItalic) Typeface.ITALIC else 0)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val weight = when {
                state.bold && state.fontWeight < 700 -> 700
                else -> state.fontWeight.coerceIn(100, 900)
            }
            Typeface.create(base, weight, wantItalic)
        } else {
            Typeface.create(base, styleBits)
        }
    }

    fun layoutAlignFor(align: TextAlignMode): Layout.Alignment = when (align) {
        TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
        TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
        TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
    }

    data class MeasuredBox(
        val widthPx: Float,          // Unscaled bounding box width (tight around wrapped text + padding)
        val heightPx: Float,         // Unscaled bounding box height (tight around lines + paragraph gaps + padding)
        val contentWidthPx: Float,   // Actual wrapped glyph block width
        val contentHeightPx: Float,  // Actual wrapped glyph block height
        val paddingPx: Float,
        val effectiveText: String,
        val layout: StaticLayout?,
        val paragraphLayouts: List<StaticLayout> = emptyList(),
        val paragraphGapPx: Float = 0f
    )

    fun measure(
        state: TextBoxState,
        refWidthPx: Float,
        fallbackPlaceholder: String = "Teks"
    ): MeasuredBox {
        val scale = (refWidthPx / 960f).coerceAtLeast(0.05f)
        val fontSize = (state.fontSizePx * scale).coerceAtLeast(8f)
        val padding = if (state.bgEnabled) (state.bgPaddingPx * scale).coerceAtLeast(4f) else (6f * scale)
        val maxBoxW = (state.boxWidthNorm * refWidthPx).coerceAtLeast(fontSize * 1.4f + padding * 2f)
        val wrapW = (maxBoxW - padding * 2f).coerceAtLeast(fontSize).roundToInt()

        val rawDisplayText = if (state.text.isEmpty()) fallbackPlaceholder else state.text
        val displayText = if (state.allCaps) rawDisplayText.uppercase(java.util.Locale.getDefault()) else rawDisplayText
        val paint = createTextPaint(state, fontSize, strokePass = false)

        return if (state.orientation == TextOrientation.HORIZONTAL) {
            val paraGap = (state.paragraphSpacingPx * scale).coerceAtLeast(0f)
            val paragraphs = if (paraGap > 0.5f && displayText.contains('\n')) {
                displayText.split('\n')
            } else {
                listOf(displayText)
            }

            var globalOffset = 0
            val layouts = paragraphs.map { para ->
                val safePara = para.ifEmpty { " " }
                val styled = buildStyledCharSequence(safePara, state, globalOffset, strokePass = false)
                globalOffset += para.length + 1
                StaticLayout.Builder
                    .obtain(styled, 0, styled.length, paint, wrapW)
                    .setAlignment(layoutAlignFor(state.align))
                    .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.6f))
                    .setIncludePad(false)
                    .build()
            }

            var maxLineW = 0f
            var totalH = 0f
            layouts.forEachIndexed { idx, l ->
                for (i in 0 until l.lineCount) {
                    maxLineW = max(maxLineW, l.getLineWidth(i))
                }
                totalH += l.height.toFloat()
                if (idx < layouts.lastIndex) totalH += paraGap
            }

            // Tight bounding box: hugs actual rendered line width (never bloated fixed box!)
            val tightContentW = maxLineW.coerceAtLeast(fontSize * 0.6f)
            val contentH = totalH.coerceAtLeast(fontSize)
            val naturalBoxW = max(tightContentW + padding * 2f, if (state.boxWidthManual) maxBoxW else 0f)
            val explicitBoxH = if (state.boxHeightNorm > 0.01f) state.boxHeightNorm * refWidthPx else 0f
            val boxH = max(contentH + padding * 2f, explicitBoxH)

            // Rebuild single-width aligned layout matching tightContentW so LEFT/CENTER/RIGHT align cleanly inside the tight box
            val alignedW = tightContentW.roundToInt().coerceAtLeast(1)
            val alignedLayouts = if (layouts.size == 1 && layouts[0].lineCount == 1) {
                val styledFull = buildStyledCharSequence(displayText, state, 0, strokePass = false)
                listOf(
                    StaticLayout.Builder
                        .obtain(styledFull, 0, styledFull.length, paint, alignedW)
                        .setAlignment(layoutAlignFor(state.align))
                        .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.6f))
                        .setIncludePad(false)
                        .build()
                )
            } else {
                // Multi-line: keep wrapW when user aligns left/center/right across lines, but measure tight box width
                val tightW = kotlin.math.ceil(maxLineW.toDouble()).toInt().coerceAtLeast(1)
                var offsetCursor = 0
                paragraphs.map { para ->
                    val safePara = para.ifEmpty { " " }
                    val styled = buildStyledCharSequence(safePara, state, offsetCursor, strokePass = false)
                    offsetCursor += para.length + 1
                    StaticLayout.Builder
                        .obtain(styled, 0, styled.length, paint, tightW)
                        .setAlignment(layoutAlignFor(state.align))
                        .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.6f))
                        .setIncludePad(false)
                        .build()
                }
            }

            MeasuredBox(
                widthPx = naturalBoxW,
                heightPx = boxH,
                contentWidthPx = tightContentW,
                contentHeightPx = contentH,
                paddingPx = padding,
                effectiveText = displayText,
                layout = alignedLayouts.firstOrNull(),
                paragraphLayouts = alignedLayouts,
                paragraphGapPx = paraGap
            )
        } else {
            val columns = displayText.split('\n')
            val colAdvance = fontSize * (1.15f + state.letterSpacing * 0.5f)
            val rowAdvance = fontSize * state.lineHeightMul.coerceIn(0.85f, 2.4f)
            val maxChars = columns.maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 1
            val contentW = (columns.size * colAdvance).coerceAtLeast(fontSize)
            val contentH = (maxChars * rowAdvance).coerceAtLeast(fontSize)
            val boxW = max(contentW + padding * 2f, if (state.boxWidthManual) maxBoxW else 0f)
            val boxH = contentH + padding * 2f
            MeasuredBox(boxW, boxH, contentW, contentH, padding, displayText, null)
        }
    }

    /**
     * Draws the text object using the exact transform matrix:
     *   M = Translate(centerX, centerY) * Rotate(rotationDeg) * Scale(scaleX, scaleY)
     */
    fun drawTextBox(
        canvas: Canvas,
        state: TextBoxState,
        centerX: Float,
        centerY: Float,
        refWidthPx: Float,
        fallbackPlaceholder: String = "Teks",
        includeBackground: Boolean = true,
        includeGlyphs: Boolean = true
    ): MeasuredBox {
        val measured = measure(state, refWidthPx, fallbackPlaceholder)
        if (!state.visible || state.opacity <= 0.004f) return measured

        val scale = (refWidthPx / 960f).coerceAtLeast(0.05f)
        val fontSize = (state.fontSizePx * scale).coerceAtLeast(8f)

        val needsLayerAlpha = state.opacity < 0.996f
        val rect = RectF(
            -measured.widthPx * 0.5f,
            -measured.heightPx * 0.5f,
            measured.widthPx * 0.5f,
            measured.heightPx * 0.5f
        )

        canvas.save()
        canvas.translate(centerX, centerY + state.baselineShiftPx * scale)
        canvas.rotate(state.rotationDeg)
        canvas.scale(state.scaleX, state.scaleY)
        canvas.skew(state.skewX, state.skewY)

        if (needsLayerAlpha) {
            val layerRect = RectF(rect.left - 160f, rect.top - 160f, rect.right + 160f, rect.bottom + 160f)
            canvas.saveLayerAlpha(layerRect, (state.opacity.coerceIn(0f, 1f) * 255f).roundToInt())
        }

        val warpActive = TextWarpEngine.isActive(
            style = state.warpStyle,
            bend = state.warpBend,
            horizontalDistort = state.warpHorizontalDistort,
            verticalDistort = state.warpVerticalDistort
        )

        if (warpActive) {
            val padPx = TextWarpEngine.safeLocalPadPx(
                strokeWidthPx = state.strokeWidthPx * scale,
                shadowEnabled = state.shadowEnabled,
                shadowBlurPx = state.shadowBlurPx * scale,
                shadowOffX = state.shadowOffsetX * scale,
                shadowOffY = state.shadowOffsetY * scale
            )
            val totalW = (measured.widthPx + padPx * 2f).coerceAtLeast(8f)
            val totalH = (measured.heightPx + padPx * 2f).coerceAtLeast(8f)
            val maxDim = max(totalW, totalH)
            val texScale = if (maxDim > 2048f) 2048f / maxDim else if (maxDim < 320f) (320f / maxDim).coerceAtMost(2f) else 1f
            val bmpW = (totalW * texScale).roundToInt().coerceIn(8, 2048)
            val bmpH = (totalH * texScale).roundToInt().coerceIn(8, 2048)
            val warpBmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val offCanvas = Canvas(warpBmp)
            offCanvas.scale(texScale, texScale)
            offCanvas.translate(totalW * 0.5f, totalH * 0.5f)
            drawUnwarpedContent(
                canvas = offCanvas,
                state = state,
                measured = measured,
                rect = rect,
                scale = scale,
                fontSize = fontSize,
                includeBackground = includeBackground,
                includeGlyphs = includeGlyphs
            )
            val verts = TextWarpEngine.buildMeshVertices(
                widthPx = totalW,
                heightPx = totalH,
                style = state.warpStyle,
                bend = state.warpBend,
                horizontalDistort = state.warpHorizontalDistort,
                verticalDistort = state.warpVerticalDistort
            )
            val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmapMesh(
                warpBmp,
                TextWarpEngine.DEFAULT_MESH_W,
                TextWarpEngine.DEFAULT_MESH_H,
                verts,
                0,
                null,
                0,
                meshPaint
            )
        } else {
            drawUnwarpedContent(
                canvas = canvas,
                state = state,
                measured = measured,
                rect = rect,
                scale = scale,
                fontSize = fontSize,
                includeBackground = includeBackground,
                includeGlyphs = includeGlyphs
            )
        }

        if (needsLayerAlpha) {
            canvas.restore()
        }
        canvas.restore()
        return measured
    }

    private fun drawUnwarpedContent(
        canvas: Canvas,
        state: TextBoxState,
        measured: MeasuredBox,
        rect: RectF,
        scale: Float,
        fontSize: Float,
        includeBackground: Boolean,
        includeGlyphs: Boolean
    ) {
        if (includeBackground && state.bgEnabled) {
            val corner = (state.bgCornerRadiusPx * scale).coerceAtLeast(0f)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = Color.argb(
                    (state.bgAlpha.coerceIn(0f, 1f) * 255f).roundToInt(),
                    Color.red(state.bgColor),
                    Color.green(state.bgColor),
                    Color.blue(state.bgColor)
                )
            }
            canvas.drawRoundRect(rect, corner, corner, bgPaint)

            if (state.bgBorderWidthPx > 0.2f) {
                val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = (state.bgBorderWidthPx * scale).coerceAtLeast(1f)
                    color = state.bgBorderColor
                }
                canvas.drawRoundRect(rect, corner, corner, borderPaint)
            }
        }

        if (includeGlyphs) {
        val strokeW = (state.strokeWidthPx * scale).coerceAtLeast(0f)
        if (state.orientation == TextOrientation.HORIZONTAL && measured.paragraphLayouts.isNotEmpty()) {
            val drawLeft = -measured.contentWidthPx * 0.5f
            val drawTop = -measured.contentHeightPx * 0.5f

            val paragraphs = if (measured.paragraphGapPx > 0.5f && measured.effectiveText.contains('\n')) {
                measured.effectiveText.split('\n')
            } else {
                listOf(measured.effectiveText)
            }

            val shadowPaint = if (state.shadowEnabled) {
                createTextPaint(state, fontSize, strokePass = false).apply {
                    color = state.shadowColor
                    setShadowLayer(
                        (state.shadowBlurPx * scale).coerceAtLeast(0.5f),
                        state.shadowOffsetX * scale,
                        state.shadowOffsetY * scale,
                        state.shadowColor
                    )
                }
            } else null

            val strokePaint = if (strokeW > 0.2f) {
                createTextPaint(state, fontSize, strokePass = true, strokeW = strokeW)
            } else null

            canvas.save()
            canvas.translate(drawLeft, drawTop)
            var yCursor = 0f
            var offsetCursor = 0
            measured.paragraphLayouts.forEachIndexed { idx, paraLayout ->
                val rawPara = paragraphs.getOrElse(idx) { "" }.ifEmpty { " " }
                val styledStroke = buildStyledCharSequence(rawPara, state, offsetCursor, strokePass = true)
                canvas.save()
                canvas.translate(0f, yCursor)
                if (shadowPaint != null) {
                    val plainShadow = buildStyledCharSequence(
                        rawPara, state.copy(styledSpans = emptyList()), offsetCursor, strokePass = true
                    )
                    val sLayout = StaticLayout.Builder
                        .obtain(plainShadow, 0, plainShadow.length, shadowPaint, paraLayout.width)
                        .setAlignment(layoutAlignFor(state.align))
                        .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.6f))
                        .setIncludePad(false)
                        .build()
                    sLayout.draw(canvas)
                }
                if (strokePaint != null) {
                    val stLayout = StaticLayout.Builder
                        .obtain(styledStroke, 0, styledStroke.length, strokePaint, paraLayout.width)
                        .setAlignment(layoutAlignFor(state.align))
                        .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.6f))
                        .setIncludePad(false)
                        .build()
                    stLayout.draw(canvas)
                }
                paraLayout.draw(canvas)
                canvas.restore()
                yCursor += paraLayout.height.toFloat() + measured.paragraphGapPx
                offsetCursor += rawPara.length + 1
            }
            canvas.restore()
        } else {
            val columns = measured.effectiveText.split('\n')
            val colAdvance = fontSize * (1.15f + state.letterSpacing * 0.5f)
            val rowAdvance = fontSize * state.lineHeightMul.coerceIn(0.85f, 2.4f)
            val startX = measured.contentWidthPx * 0.5f - colAdvance * 0.5f
            val baseStartY = -measured.contentHeightPx * 0.5f

            val fillPaint = createTextPaint(state, fontSize, strokePass = false).apply {
                textAlign = Paint.Align.CENTER
                if (state.shadowEnabled) {
                    setShadowLayer(
                        (state.shadowBlurPx * scale).coerceAtLeast(0.5f),
                        state.shadowOffsetX * scale,
                        state.shadowOffsetY * scale,
                        state.shadowColor
                    )
                }
            }
            val strokePaint = if (strokeW > 0.2f) {
                createTextPaint(state, fontSize, strokePass = true, strokeW = strokeW).apply {
                    textAlign = Paint.Align.CENTER
                }
            } else null

            val fm = fillPaint.fontMetrics
            val baselineAdjust = -(fm.ascent + fm.descent) * 0.5f

            val glyphLayoutW = (fontSize * 4f).toInt().coerceAtLeast(1)
            var globalCursor = 0
            columns.forEachIndexed { colIdx, colStr ->
                val colBase = globalCursor
                globalCursor += colStr.length + 1
                val x = startX - colIdx * colAdvance
                val colH = colStr.length * rowAdvance
                val yOffset = when (state.align) {
                    TextAlignMode.LEFT -> 0f
                    TextAlignMode.CENTER -> (measured.contentHeightPx - colH) * 0.5f
                    TextAlignMode.RIGHT -> measured.contentHeightPx - colH
                }
                colStr.forEachIndexed { rowIdx, ch ->
                    val y = baseStartY + yOffset + rowIdx * rowAdvance + rowAdvance * 0.5f + baselineAdjust
                    val glyph = ch.toString()
                    val charIndex = colBase + rowIdx
                    fun drawGlyphLayout(styled: CharSequence, paint: TextPaint) {
                        val layout = StaticLayout.Builder
                            .obtain(styled, 0, styled.length, paint, glyphLayoutW)
                            .setAlignment(Layout.Alignment.ALIGN_CENTER)
                            .setIncludePad(false)
                            .build()
                        canvas.save()
                        canvas.translate(x - glyphLayoutW * 0.5f, y + fm.ascent)
                        layout.draw(canvas)
                        canvas.restore()
                    }
                    if (strokePaint != null) {
                        drawGlyphLayout(
                            buildStyledCharSequence(glyph, state, charIndex, strokePass = true), strokePaint
                        )
                    }
                    drawGlyphLayout(
                        buildStyledCharSequence(glyph, state, charIndex, strokePass = false), fillPaint
                    )
                }
            }
        }
        } // end includeGlyphs
    }

    fun renderLayerBitmap(
        docWidth: Int,
        docHeight: Int,
        state: TextBoxState,
        includeBackground: Boolean = true,
        includeGlyphs: Boolean = true
    ): Bitmap {
        val freeform = state.freeform
        if (freeform != null) {
            return renderFreeform(docWidth, docHeight, state.copy(freeform = null), freeform, includeBackground, includeGlyphs)
        }
        val out = Bitmap.createBitmap(docWidth.coerceAtLeast(1), docHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        if (!state.visible || state.text.isEmpty()) return out
        val canvas = Canvas(out)
        val cx = state.centerNormX * docWidth
        val cy = state.centerNormY * docHeight
        drawTextBox(
            canvas,
            state,
            cx,
            cy,
            docWidth.toFloat(),
            fallbackPlaceholder = "",
            includeBackground = includeBackground,
            includeGlyphs = includeGlyphs
        )
        return out
    }

    private fun renderFreeform(
        docWidth: Int,
        docHeight: Int,
        plain: TextBoxState,
        freeform: FreeTransformGeometry,
        includeBackground: Boolean,
        includeGlyphs: Boolean
    ): Bitmap {
        // Kotak isi selalu dari teks lengkap agar latar dan huruf tetap sejajar.
        val full = renderLayerBitmap(docWidth, docHeight, plain)
        val bounds = FreeTransformRenderer.contentBounds(full) ?: return full
        val source = if (includeBackground && includeGlyphs) full else {
            renderLayerBitmap(docWidth, docHeight, plain, includeBackground, includeGlyphs)
        }
        val content = Bitmap.createBitmap(source, bounds.left, bounds.top, bounds.width(), bounds.height())
        val geometry = freeform.copy(
            left = bounds.left.toFloat(),
            top = bounds.top.toFloat(),
            width = bounds.width().toFloat(),
            height = bounds.height().toFloat()
        )
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val steps = FreeTransformRenderer.STEPS
        Canvas(out).drawBitmapMesh(
            content, steps, steps, geometry.vertices(steps), 0, null, 0,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )
        return out
    }

    private fun buildStyledCharSequence(
        segment: String,
        state: TextBoxState,
        globalOffset: Int,
        strokePass: Boolean
    ): CharSequence {
        if (state.styledSpans.isEmpty() || segment.isEmpty()) return segment
        val ss = SpannableString(segment)
        for (sp in state.styledSpans) {
            val localStart = (sp.start - globalOffset).coerceIn(0, segment.length)
            val localEnd = (sp.end - globalOffset).coerceIn(0, segment.length)
            if (localEnd <= localStart) continue
            val wantBold = sp.bold == true
            val wantItalic = sp.italic == true
            val styleFlag = when {
                wantBold && wantItalic -> Typeface.BOLD_ITALIC
                wantBold -> Typeface.BOLD
                wantItalic -> Typeface.ITALIC
                else -> -1
            }
            if (styleFlag >= 0) {
                ss.setSpan(StyleSpan(styleFlag), localStart, localEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (sp.fontSizeScale != 1f && sp.fontSizeScale in 0.4f..2.5f) {
                ss.setSpan(RelativeSizeSpan(sp.fontSizeScale), localStart, localEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (!strokePass && sp.textColor != null) {
                ss.setSpan(ForegroundColorSpan(sp.textColor), localStart, localEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (strokePass && sp.strokeColor != null) {
                ss.setSpan(ForegroundColorSpan(sp.strokeColor), localStart, localEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return ss
    }

    private fun createTextPaint(
        state: TextBoxState,
        fontSize: Float,
        strokePass: Boolean,
        strokeW: Float = 0f
    ): TextPaint = TextPaint(if (state.antiAlias) Paint.ANTI_ALIAS_FLAG else 0).apply {
        isAntiAlias = state.antiAlias
        // Lebar huruf harus sebanding di semua skala, agar baris teks tidak pindah
        // antara pratinjau dan hasil penuh.
        flags = flags or Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG
        hinting = Paint.HINTING_OFF
        typeface = typefaceForState(state)
        textSize = fontSize
        letterSpacing = (state.letterSpacing + state.kerning).coerceIn(-0.12f, 0.9f)
        fontFeatureSettings = buildString {
            append(if (state.ligatures) "'liga' 1, 'clig' 1" else "'liga' 0, 'clig' 0")
            if (state.kerning != 0f) append(", 'kern' 1")
        }
        isUnderlineText = state.underline && !strokePass
        isStrikeThruText = state.strikethrough && !strokePass
        if (strokePass) {
            style = Paint.Style.STROKE
            strokeWidth = strokeW * 2f
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
            color = state.strokeColor
        } else {
            style = Paint.Style.FILL
            color = state.textColor
        }
    }
}
