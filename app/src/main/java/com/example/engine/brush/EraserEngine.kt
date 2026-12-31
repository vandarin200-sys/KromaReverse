package com.example.engine.brush

import android.graphics.Canvas
import com.example.engine.model.BrushTipPreset

/**
 * Dedicated eraser rasterization path.
 *
 * Erasing never paints white. It uses PorterDuff DST_OUT (alpha erasing) on the active layer's
 * working bitmap, so pixels become transparent and layers below stay untouched. Every call takes
 * the stroke session's reusable [BrushEngine.BrushContext]; no Paint/Path/Rect is allocated per
 * segment and there is no shared mutable context between threads.
 */
object EraserEngine {

    fun drawSegment(
        canvas: Canvas,
        preset: BrushTipPreset,
        opacity: Float,
        hardness: Float,
        spacing: Float,
        scatter: Float,
        strokeWidth: Float,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        alphaLock: Boolean = false,
        seedOffset: Double = 0.0,
        context: BrushEngine.BrushContext
    ) {
        BrushEngine.drawSegment(
            canvas = canvas,
            preset = preset,
            colorArgb = 0,
            opacity = opacity,
            hardness = hardness,
            spacing = spacing,
            scatter = scatter,
            strokeWidth = strokeWidth,
            x0 = x0,
            y0 = y0,
            x1 = x1,
            y1 = y1,
            widthFactor = 1f,
            isEraser = true,
            alphaLock = alphaLock,
            seedOffset = seedOffset,
            context = context
        )
    }
}
