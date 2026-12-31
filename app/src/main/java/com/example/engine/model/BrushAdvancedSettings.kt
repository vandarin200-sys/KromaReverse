package com.example.engine.model

import android.graphics.Color

enum class BrushBlendModeOption(val label: String) {
    NORMAL("Normal"),
    MULTIPLY("Multiply"),
    SCREEN("Screen"),
    OVERLAY("Overlay"),
    DARKEN("Darken"),
    LIGHTEN("Lighten"),
    ADD("Tambah"),
    SOFT_LIGHT("Soft Light")
}

enum class BrushStrokeMode(val label: String) {
    MONO("Mono"),
    WATERCOLOR("Cat Air"),
    DUAL("Ganda")
}

enum class BrushTexturePattern(val label: String) {
    NONE("Mati"),
    PAPER("Kertas"),
    CANVAS("Kanvas"),
    NOISE("Noise"),
    HALFTONE("Halftone"),
    HATCH("Goresan")
}

/**
 * Full per-brush studio tuning settings backing the 7-tab Brush Settings panel:
 * Dasar, Pudar, Bentuk, Kerlipan, Jenis, Dinamis, and Pengaturan.
 */
data class BrushAdvancedSettings(
    // Dasar (Basic)
    val startThickness: Float = 0f,
    val endThickness: Float = 0f,
    val startOpacity: Float = 1f,
    val endOpacity: Float = 1f,

    // Pudar (Fade & Blur)
    val fadeInLength: Float = 0.4f,
    val fadeOutLength: Float = 0.4f,
    val forceFadeEnd: Boolean = false,
    val blurAmount: Float = 0f,
    val blurStart: Float = 0f,
    val blurMid: Float = 0f,
    val blurEnd: Float = 0f,
    val blurJitter: Float = 0f,
    val customForceFade: Boolean = false,
    val forceFadeEnabled: Boolean = false,
    val customFadeInPct: Float = 0.4f,
    val customFadeOutPct: Float = 0.4f,

    // Bentuk (Shape)
    val patternOpacity: Float = 1f,
    val saturateOpacity: Boolean = false,
    val lowerOpacity: Boolean = false,
    val followRotation: Boolean = false,
    val antialias: Boolean = true,
    val dotAmount: Float = 0f,
    val addOpacity: Boolean = false,
    val constantOpacity: Boolean = false,
    val spacingUnder3px: Boolean = false,
    val maxSpacingPx: Float = 10f,

    // Kerlipan (Jitter & Scatter)
    val verticalJitterLock: Boolean = false,
    val thicknessJitter: Float = 0f,
    val opacityJitter: Float = 0f,
    val spacingJitter: Float = 0f,
    val angleJitter: Float = 0f,
    val jitterColorEnabled: Boolean = false,
    val jitterColorArgb: Int = Color.BLACK,
    val brightnessJitter: Float = 0f,
    val scatterEnabled: Boolean = false,
    val particleSizePct: Float = 0.05f,
    val particleDensity: Int = 5,
    val particleDeviation: Float = 0f,
    val angleFromCenter: Boolean = false,

    // Jenis (Type & Texture)
    val strokeMode: BrushStrokeMode = BrushStrokeMode.MONO,
    val separateStrokes: Boolean = true,
    val texturePattern: BrushTexturePattern = BrushTexturePattern.NONE,
    val textureOpacity: Float = 0f,
    val textureThreshold: Float = 0f,
    val textureAbsoluteSize: Boolean = false,
    val textureScale: Float = 1f,
    val textureAngleDeg: Float = 0f,
    val textureMoving: Boolean = false,
    val textureAntialias: Boolean = true,
    val textureInvert: Boolean = false,

    // Dinamis (Speed, Pressure, Curves)
    val speedThickness: Float = 0f,
    val speedOpacity: Float = 0f,
    val speedBlur: Float = 0f,
    val pressureThickness: Float = 0.75f,
    val pressureOpacity: Float = 0f,
    val customThicknessCurve: Boolean = false,
    val thicknessCurveMidX: Float = 0.5f,
    val thicknessCurveMidY: Float = 0.5f,
    val customOpacityCurve: Boolean = false,
    val opacityCurveMidX: Float = 0.5f,
    val opacityCurveMidY: Float = 0.5f,

    // Pengaturan (Settings & Stabilizer)
    val minSizePx: Float = 0.5f,
    val maxSizePx: Float = 100f,
    val blendMode: BrushBlendModeOption = BrushBlendModeOption.NORMAL,
    val disableStrokePrediction: Boolean = false,
    val customStabilizer: Boolean = false
) {
    /** Evaluates a quadratic response curve anchored at (0,0) -> (midX,midY) -> (1,1). */
    fun evaluateCurve(x: Float, midX: Float, midY: Float): Float {
        val clamped = x.coerceIn(0f, 1f)
        val cx = midX.coerceIn(0.05f, 0.95f)
        val cy = midY.coerceIn(0f, 1f)
        // Map x to Bezier parameter t approximately by binary search for smooth monotonic feel.
        var lo = 0f
        var hi = 1f
        var t = clamped
        repeat(8) {
            t = (lo + hi) * 0.5f
            val bx = 2f * (1f - t) * t * cx + t * t
            if (bx < clamped) lo = t else hi = t
        }
        return (2f * (1f - t) * t * cy + t * t).coerceIn(0f, 1f)
    }

    fun isDefault(): Boolean = this == DEFAULT

    companion object {
        val DEFAULT = BrushAdvancedSettings()
    }
}
