package com.example.engine.parser

import com.example.engine.core.NativeRustCore
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.text.TextConditionalSpan
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Maps a Photoshop type layer onto [TextBoxState]. EngineData itself is parsed in Rust
 * (`psd_text.rs`); this object only converts units into the app's document model.
 */
object PsdTextMapper {
    /** [TextBoxState.fontSizePx] is relative to a document this wide (see TextRenderer). */
    const val REFERENCE_WIDTH = 960f
    /** Photoshop auto leading, as a multiple of the font size. */
    const val AUTO_LEADING = 1.2f

    data class Result(val state: TextBoxState, val mixedFormatting: Boolean)

    fun spansToJson(spans: List<TextConditionalSpan>): JSONArray = JSONArray().apply {
        spans.forEach { s ->
            put(JSONObject().apply {
                put("start", s.start)
                put("end", s.end)
                if (s.styleTag != null) put("styleTag", s.styleTag)
                if (s.stylePresetId != null) put("stylePresetId", s.stylePresetId)
                if (s.bold != null) put("bold", s.bold)
                if (s.italic != null) put("italic", s.italic)
                if (s.textColor != null) put("textColor", s.textColor)
                if (s.strokeColor != null) put("strokeColor", s.strokeColor)
                put("fontSizeScale", s.fontSizeScale.toDouble())
                if (s.fontName != null) put("fontName", s.fontName)
            })
        }
    }

    fun spansFromJson(array: JSONArray?): List<TextConditionalSpan> =
        List(array?.length() ?: 0) { i ->
            val o = array!!.getJSONObject(i)
            TextConditionalSpan(
                start = o.optInt("start"),
                end = o.optInt("end"),
                styleTag = o.optString("styleTag", "").ifBlank { null },
                stylePresetId = o.optString("stylePresetId", "").ifBlank { null },
                bold = if (o.has("bold")) o.getBoolean("bold") else null,
                italic = if (o.has("italic")) o.getBoolean("italic") else null,
                textColor = if (o.has("textColor")) o.getInt("textColor") else null,
                fontSizeScale = o.optDouble("fontSizeScale", 1.0).toFloat(),
                fontName = o.optString("fontName", "").ifBlank { null },
                strokeColor = if (o.has("strokeColor")) o.getInt("strokeColor") else null
            )
        }

    fun normalize(text: String?): String? =
        text?.replace("\r\n", "\n")?.replace('\r', '\n')?.trimEnd('\n')

    fun map(
        text: String,
        engineData: ByteArray?,
        xx: Double, xy: Double, yx: Double, yy: Double,
        left: Int, top: Int, right: Int, bottom: Int,
        docWidth: Int, docHeight: Int,
        vertical: Boolean
    ): Result {
        val style = engineData?.let { NativeRustCore.psdTextStyle(it) }
            ?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        val scaleX = hypot(xx, xy).toFloat().coerceIn(0.01f, 100f)
        val scaleY = hypot(yx, yy).toFloat().coerceIn(0.01f, 100f)
        val font = style.optString("font", "").ifBlank { null }
        val runsJson = style.optJSONArray("runs")
        val runs = List(runsJson?.length() ?: 0) { runsJson!!.getJSONObject(it) }
        fun isBold(o: JSONObject) =
            o.optBoolean("bold") || o.optString("font").contains("Bold", ignoreCase = true)
        fun isItalic(o: JSONObject) = o.optBoolean("italic") ||
            o.optString("font").contains("Italic", ignoreCase = true)
        // A span can only add bold or italic, so the base has them only when every run does.
        val bold = if (runs.isEmpty()) isBold(style) else runs.all(::isBold)
        val italic = if (runs.isEmpty()) isItalic(style) else runs.all(::isItalic)
        var state = TextBoxState(
            text = normalize(text).orEmpty(),
            rotationDeg = Math.toDegrees(atan2(xy, xx)).toFloat(),
            scaleX = scaleX,
            scaleY = scaleY,
            fontOption = TextFontOption.SANS,
            customFontName = font,
            fontWeight = if (bold) 700 else 400,
            bold = bold,
            italic = italic,
            underline = style.optBoolean("underline", false),
            strikethrough = style.optBoolean("strikethrough", false),
            allCaps = style.optBoolean("allCaps", false),
            align = when (style.optInt("justification", 0)) {
                1, 4 -> TextAlignMode.RIGHT
                2, 5 -> TextAlignMode.CENTER
                else -> TextAlignMode.LEFT
            },
            orientation = if (vertical) TextOrientation.VERTICAL else TextOrientation.HORIZONTAL,
            letterSpacing = (style.optDouble("tracking", 0.0) / 1000.0).toFloat()
        )
        val size = style.optDouble("size", 0.0).toFloat()
        if (size > 0f) {
            state = state.copy(fontSizePx = size * REFERENCE_WIDTH / docWidth)
            val leading = style.optDouble("leading", 0.0).toFloat()
            if (leading > 0f) state = state.copy(lineHeightMul = leading / (size * AUTO_LEADING))
        }
        if (style.has("color")) state = state.copy(textColor = style.getLong("color").toInt())
        if (right > left && bottom > top) {
            // Place the box on the layer's pixel bounds, with one em of slack against re-wrapping.
            val width = (right - left) / scaleX + size
            state = state.copy(
                centerNormX = (left + right) / 2f / docWidth,
                centerNormY = (top + bottom) / 2f / docHeight,
                boxWidthNorm = (width / docWidth).coerceIn(0.05f, 1f)
            )
        }
        val spans = spansFromRuns(
            runs = runsJson,
            textLength = state.text.length,
            baseColor = if (style.has("color")) style.getLong("color").toInt() else null,
            baseSize = size,
            baseBold = bold,
            baseItalic = italic,
            baseFont = font
        )
        return Result(state.copy(styledSpans = spans), style.optBoolean("mixed", false))
    }

    /** Converts Photoshop `runs` JSON entries (UTF-16 lengths) into inline spans. */
    internal fun spansFromRuns(
        runs: JSONArray?,
        textLength: Int,
        baseColor: Int?,
        baseSize: Float,
        baseBold: Boolean,
        baseItalic: Boolean,
        baseFont: String? = null
    ): List<TextConditionalSpan> {
        if (runs == null || textLength <= 0) return emptyList()
        fun isBold(o: JSONObject) =
            o.optBoolean("bold") || o.optString("font").contains("Bold", ignoreCase = true)
        fun isItalic(o: JSONObject) =
            o.optBoolean("italic") || o.optString("font").contains("Italic", ignoreCase = true)
        var start = 0
        return List(runs.length()) { runs.getJSONObject(it) }.mapNotNull { run ->
            val from = start.coerceAtMost(textLength)
            start += run.optInt("length")
            val to = start.coerceAtMost(textLength)
            val span = TextConditionalSpan(
                start = from,
                end = to,
                bold = if (!baseBold && isBold(run)) true else null,
                italic = if (!baseItalic && isItalic(run)) true else null,
                textColor = if (run.has("color")) run.getLong("color").toInt()
                    .takeIf { it != baseColor } else null,
                fontSizeScale = if (baseSize > 0f) run.optDouble("size", baseSize.toDouble()).toFloat() / baseSize else 1f,
                fontName = run.optString("font", "").ifBlank { null }?.takeIf { it != baseFont }
            )
            span.takeIf {
                to > from && (it.bold != null || it.italic != null || it.textColor != null ||
                    it.fontName != null || it.fontSizeScale != 1f)
            }
        }
    }
}
