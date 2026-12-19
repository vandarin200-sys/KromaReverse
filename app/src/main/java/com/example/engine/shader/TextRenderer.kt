package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Shared text layout and bitmap renderer so the live interactive canvas overlay
 * and committed LayerNode bitmap (plus PNG/JPG/PSD export) match pixel-for-pixel.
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

    fun typefaceForState(state: TextBoxState): Typeface =
        customTypefaceFor(state.customFontId) ?: typefaceFor(state.fontOption)

    fun layoutAlignFor(align: TextAlignMode): Layout.Alignment = when (align) {
        TextAlignMode.LEFT -> Layout.Alignment.ALIGN_NORMAL
        TextAlignMode.CENTER -> Layout.Alignment.ALIGN_CENTER
        TextAlignMode.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
    }

    data class MeasuredBox(
        val widthPx: Float,
        val heightPx: Float,
        val contentWidthPx: Float,
        val contentHeightPx: Float,
        val paddingPx: Float,
        val effectiveText: String,
        val layout: StaticLayout?
    )

    fun measure(
        state: TextBoxState,
        refWidthPx: Float,
        fallbackPlaceholder: String = "Teks"
    ): MeasuredBox {
        val scale = refWidthPx / 960f
        val fontSize = (state.fontSizePx * scale).coerceAtLeast(10f)
        val padding = if (state.bgEnabled) (state.bgPaddingPx * scale).coerceAtLeast(4f) else (10f * scale)
        val maxBoxW = (state.boxWidthNorm * refWidthPx).coerceAtLeast(fontSize * 1.4f + padding * 2f)
        val innerW = (maxBoxW - padding * 2f).coerceAtLeast(fontSize).roundToInt()

        val displayText = if (state.text.isEmpty()) fallbackPlaceholder else state.text
        val paint = createTextPaint(state, fontSize, strokePass = false)

        return if (state.orientation == TextOrientation.HORIZONTAL) {
            val layout = StaticLayout.Builder
                .obtain(displayText, 0, displayText.length, paint, innerW)
                .setAlignment(layoutAlignFor(state.align))
                .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.4f))
                .setIncludePad(false)
                .build()
            var maxLineW = 0f
            for (i in 0 until layout.lineCount) {
                maxLineW = max(maxLineW, layout.getLineWidth(i))
            }
            val contentW = maxLineW.coerceAtLeast(fontSize * 0.6f)
            val contentH = layout.height.toFloat().coerceAtLeast(fontSize)
            val boxW = maxBoxW.coerceAtLeast(contentW + padding * 2f)
            val boxH = contentH + padding * 2f
            MeasuredBox(boxW, boxH, innerW.toFloat(), contentH, padding, displayText, layout)
        } else {
            val columns = displayText.split('\n')
            val colAdvance = fontSize * (1.15f + state.letterSpacing * 0.5f)
            val rowAdvance = fontSize * state.lineHeightMul.coerceIn(0.85f, 2.2f)
            val maxChars = columns.maxOfOrNull { it.length }?.coerceAtLeast(1) ?: 1
            val contentW = (columns.size * colAdvance).coerceAtLeast(fontSize)
            val contentH = (maxChars * rowAdvance).coerceAtLeast(fontSize)
            val boxW = contentW + padding * 2f
            val boxH = contentH + padding * 2f
            MeasuredBox(boxW, boxH, contentW, contentH, padding, displayText, null)
        }
    }

    fun drawTextBox(
        canvas: Canvas,
        state: TextBoxState,
        centerX: Float,
        centerY: Float,
        refWidthPx: Float,
        fallbackPlaceholder: String = "Teks"
    ): MeasuredBox {
        val scale = refWidthPx / 960f
        val fontSize = (state.fontSizePx * scale).coerceAtLeast(10f)
        val measured = measure(state, refWidthPx, fallbackPlaceholder)

        canvas.save()
        canvas.translate(centerX, centerY)
        canvas.rotate(state.rotationDeg)

        val rect = RectF(
            -measured.widthPx * 0.5f,
            -measured.heightPx * 0.5f,
            measured.widthPx * 0.5f,
            measured.heightPx * 0.5f
        )

        if (state.bgEnabled) {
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

        val strokeW = (state.strokeWidthPx * scale).coerceAtLeast(0f)
        if (state.orientation == TextOrientation.HORIZONTAL && measured.layout != null) {
            val drawLeft = -measured.contentWidthPx * 0.5f
            val drawTop = -measured.contentHeightPx * 0.5f
            canvas.save()
            canvas.translate(drawLeft, drawTop)
            if (strokeW > 0.2f) {
                val strokePaint = createTextPaint(state, fontSize, strokePass = true, strokeW = strokeW)
                val strokeLayout = StaticLayout.Builder
                    .obtain(measured.effectiveText, 0, measured.effectiveText.length, strokePaint, measured.layout.width)
                    .setAlignment(layoutAlignFor(state.align))
                    .setLineSpacing(0f, state.lineHeightMul.coerceIn(0.7f, 2.4f))
                    .setIncludePad(false)
                    .build()
                strokeLayout.draw(canvas)
            }
            measured.layout.draw(canvas)
            canvas.restore()
        } else {
            val columns = measured.effectiveText.split('\n')
            val colAdvance = fontSize * (1.15f + state.letterSpacing * 0.5f)
            val rowAdvance = fontSize * state.lineHeightMul.coerceIn(0.85f, 2.2f)
            val startX = measured.contentWidthPx * 0.5f - colAdvance * 0.5f
            val baseStartY = -measured.contentHeightPx * 0.5f

            val fillPaint = createTextPaint(state, fontSize, strokePass = false).apply {
                textAlign = Paint.Align.CENTER
            }
            val strokePaint = if (strokeW > 0.2f) {
                createTextPaint(state, fontSize, strokePass = true, strokeW = strokeW).apply {
                    textAlign = Paint.Align.CENTER
                }
            } else null

            val fm = fillPaint.fontMetrics
            val baselineAdjust = -(fm.ascent + fm.descent) * 0.5f

            columns.forEachIndexed { colIdx, colStr ->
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
                    if (strokePaint != null) canvas.drawText(glyph, x, y, strokePaint)
                    canvas.drawText(glyph, x, y, fillPaint)
                }
            }
        }

        canvas.restore()
        return measured
    }

    fun renderLayerBitmap(docWidth: Int, docHeight: Int, state: TextBoxState): Bitmap {
        val out = Bitmap.createBitmap(docWidth.coerceAtLeast(1), docHeight.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cx = state.centerNormX * docWidth
        val cy = state.centerNormY * docHeight
        drawTextBox(canvas, state, cx, cy, docWidth.toFloat(), fallbackPlaceholder = "")
        return out
    }

    private fun createTextPaint(
        state: TextBoxState,
        fontSize: Float,
        strokePass: Boolean,
        strokeW: Float = 0f
    ): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = typefaceForState(state)
        textSize = fontSize
        letterSpacing = state.letterSpacing.coerceIn(-0.1f, 0.8f)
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
