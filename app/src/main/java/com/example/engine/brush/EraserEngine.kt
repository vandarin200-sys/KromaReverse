package com.example.engine.brush

import android.graphics.Canvas
import com.example.engine.model.BrushTipPreset

/**
 * Dedicated, allocation-light eraser rasterization path.
 *
 * Erasing reuses the shared [BrushEngine] geometry but always runs with
 * [BrushEngine.drawSegment]'s eraser mode (DST_OUT alpha compositing) and a
 * single reusable [BrushEngine.BrushContext] so repeated segments do not
 * allocate Paint/Path/Rect objects.
 */
object EraserEngine {

    private val reusableContext = BrushEngine.BrushContext()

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
        alphaLock: Boolean = false,
        seedOffset: Double = 0.0
    ) {
        BrushEngine.drawSegment(
            canvas = canvas,
            preset = preset,
            colorArgb = colorArgb,
            opacity = opacity,
            hardness = hardness,
            spacing = spacing,
            scatter = scatter,
            strokeWidth = strokeWidth,
            x0 = x0,
            y0 = y0,
            x1 = x1,
            y1 = y1,
            widthFactor = widthFactor,
            isEraser = true,
            alphaLock = alphaLock,
            seedOffset = seedOffset,
            context = reusableContext
        )
    }
}