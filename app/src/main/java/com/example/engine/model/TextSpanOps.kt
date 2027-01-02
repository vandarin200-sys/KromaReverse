package com.example.engine.model

import com.example.engine.text.TextConditionalSpan

/** Range edits for inline text formatting spans (`styledSpans`). */
object TextSpanOps {

    /**
     * Applies [color] (or [strokeColor]) to the UTF-16 range [start, end) of
     * `state.text`, splitting overlapping spans at the range boundaries.
     * A null [color] leaves the fill color of the range unchanged.
     */
    fun applyRangeColor(
        state: TextBoxState,
        start: Int,
        end: Int,
        color: Int? = null,
        strokeColor: Int? = null
    ): TextBoxState {
        val s = start.coerceIn(0, state.text.length)
        val e = end.coerceIn(0, state.text.length)
        if (e <= s || (color == null && strokeColor == null)) return state
        val length = state.text.length
        // Split at every span edge plus the edited range so each segment keeps a single,
        // consistent set of attributes (no partial-overlap attribute loss).
        val points = sortedSetOf(0, length, s, e)
        for (span in state.styledSpans) {
            points.add(span.start.coerceIn(0, length))
            points.add(span.end.coerceIn(0, length))
        }
        val out = ArrayList<TextConditionalSpan>()
        for ((a, b) in points.zipWithNext()) {
            if (b <= a) continue
            val covering = state.styledSpans.filter { it.start <= a && it.end >= b }
            val base = TextConditionalSpan(start = a, end = b)
            var merged = covering.fold(base) { acc, span ->
                acc.copy(
                    styleTag = acc.styleTag ?: span.styleTag,
                    stylePresetId = acc.stylePresetId ?: span.stylePresetId,
                    bold = acc.bold ?: span.bold,
                    italic = acc.italic ?: span.italic,
                    textColor = acc.textColor ?: span.textColor,
                    fontSizeScale = if (acc.fontSizeScale != 1f) acc.fontSizeScale else span.fontSizeScale,
                    strokeColor = acc.strokeColor ?: span.strokeColor
                )
            }
            val inRange = a >= s && b <= e
            if (inRange) {
                merged = merged.copy(
                    textColor = color ?: merged.textColor,
                    strokeColor = strokeColor ?: merged.strokeColor
                )
            }
            if (merged.bold != null || merged.italic != null || merged.textColor != null ||
                merged.strokeColor != null || merged.fontSizeScale != 1f ||
                merged.styleTag != null || merged.stylePresetId != null
            ) {
                out.add(merged)
            }
        }
        out.sortBy { it.start }
        return state.copy(styledSpans = out)
    }

    /** Overrides every inline fill color with [color] (used when a prefix sets a flat color). */
    fun applyPrefixColor(state: TextBoxState, color: Int): TextBoxState =
        state.copy(
            textColor = color,
            styledSpans = state.styledSpans.map { it.copy(textColor = color) }
        )

    /** Removes all inline formatting that overlaps [start, end). */
    fun clearRange(state: TextBoxState, start: Int, end: Int): TextBoxState {
        val s = start.coerceIn(0, state.text.length)
        val e = end.coerceIn(0, state.text.length)
        if (e <= s) return state
        val out = ArrayList<TextConditionalSpan>()
        for (span in state.styledSpans) {
            if (span.end <= s || span.start >= e) {
                out.add(span)
                continue
            }
            if (span.start < s) out.add(span.copy(end = s))
            if (span.end > e) out.add(span.copy(start = e))
        }
        return state.copy(styledSpans = out)
    }
}
