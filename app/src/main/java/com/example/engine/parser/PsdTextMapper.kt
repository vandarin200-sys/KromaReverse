package com.example.engine.parser

import com.example.engine.core.NativeRustCore
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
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
        val bold = style.optBoolean("bold", false)
        var state = TextBoxState(
            text = normalize(text).orEmpty(),
            rotationDeg = Math.toDegrees(atan2(xy, xx)).toFloat(),
            scaleX = scaleX,
            scaleY = scaleY,
            fontOption = TextFontOption.SANS,
            customFontName = font,
            fontWeight = if (bold || font?.contains("Bold", ignoreCase = true) == true) 700 else 400,
            bold = bold,
            italic = style.optBoolean("italic", false),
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
        return Result(state, style.optBoolean("mixed", false))
    }
}
