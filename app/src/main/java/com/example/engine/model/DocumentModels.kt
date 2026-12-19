package com.example.engine.model

import android.graphics.Bitmap
import android.graphics.Color
import java.util.UUID

enum class LayerKind(val shortLabel: String, val tier: CompatibilityTier) {
    RASTER("PX", CompatibilityTier.NATIVE_GPU),
    ADJUSTMENT("ADJ", CompatibilityTier.NATIVE_GPU),
    SOLID_COLOR("COL", CompatibilityTier.NATIVE_GPU),
    GRADIENT_FILL("GRD", CompatibilityTier.EMULATED),
    SMART_OBJECT("SO", CompatibilityTier.FALLBACK),
    TYPE_LAYER("TXT", CompatibilityTier.FALLBACK),
    GROUP("GRP", CompatibilityTier.EMULATED)
}

data class CurvePoint(val x: Float, val y: Float)

enum class CurveChannel(val label: String) {
    RGB("RGB"),
    RED("R"),
    GREEN("G"),
    BLUE("B")
}

data class AdjustmentParams(
    val exposure: Float = 0f,       // -2.0 .. +2.0 EV
    val contrast: Float = 0f,       // -1.0 .. +1.0
    val highlights: Float = 0f,     // -1.0 .. +1.0
    val shadows: Float = 0f,        // -1.0 .. +1.0
    val temperature: Float = 0f,    // -1.0 .. +1.0
    val tint: Float = 0f,           // -1.0 .. +1.0
    val saturation: Float = 0f,     // -1.0 .. +1.0
    val vibrance: Float = 0f,       // -1.0 .. +1.0
    val grain: Float = 0f,          // 0.0 .. +1.0
    val vignette: Float = 0f,       // 0.0 .. +1.0
    val blackAndWhite: Boolean = false,
    val invert: Boolean = false,
    val lutId: String? = null,
    val lutIntensity: Float = 0.75f,
    val rgbCurve: List<CurvePoint> = defaultCurve(),
    val redCurve: List<CurvePoint> = defaultCurve(),
    val greenCurve: List<CurvePoint> = defaultCurve(),
    val blueCurve: List<CurvePoint> = defaultCurve()
) {
    fun curveFor(channel: CurveChannel): List<CurvePoint> = when (channel) {
        CurveChannel.RGB -> rgbCurve
        CurveChannel.RED -> redCurve
        CurveChannel.GREEN -> greenCurve
        CurveChannel.BLUE -> blueCurve
    }

    fun withCurve(channel: CurveChannel, points: List<CurvePoint>): AdjustmentParams = when (channel) {
        CurveChannel.RGB -> copy(rgbCurve = points)
        CurveChannel.RED -> copy(redCurve = points)
        CurveChannel.GREEN -> copy(greenCurve = points)
        CurveChannel.BLUE -> copy(blueCurve = points)
    }

    fun isIdentity(): Boolean =
        exposure == 0f && contrast == 0f && highlights == 0f && shadows == 0f &&
            temperature == 0f && tint == 0f && saturation == 0f && vibrance == 0f &&
            grain == 0f && vignette == 0f && !blackAndWhite && !invert && lutId == null &&
            isLinear(rgbCurve) && isLinear(redCurve) && isLinear(greenCurve) && isLinear(blueCurve)

    companion object {
        fun defaultCurve(): List<CurvePoint> = listOf(
            CurvePoint(0f, 0f),
            CurvePoint(0.25f, 0.25f),
            CurvePoint(0.5f, 0.5f),
            CurvePoint(0.75f, 0.75f),
            CurvePoint(1f, 1f)
        )

        fun isLinear(pts: List<CurvePoint>): Boolean =
            pts.all { kotlin.math.abs(it.x - it.y) < 0.004f }
    }
}

data class LayerStyleSpec(
    val dropShadowEnabled: Boolean = false,
    val dropShadowColor: Int = 0xFF000000.toInt(),
    val dropShadowOpacity: Float = 0.55f,
    val dropShadowAngleDeg: Float = 135f,
    val dropShadowDistancePx: Float = 12f,
    val dropShadowBlurPx: Float = 18f,

    val innerShadowEnabled: Boolean = false,
    val innerShadowOpacity: Float = 0.35f,
    val innerShadowBlurPx: Float = 10f,

    val outerGlowEnabled: Boolean = false,
    val outerGlowColor: Int = 0xFFD99B26.toInt(),
    val outerGlowOpacity: Float = 0.45f,
    val outerGlowBlurPx: Float = 20f,

    val colorOverlayEnabled: Boolean = false,
    val colorOverlayColor: Int = 0xFFD99B26.toInt(),
    val colorOverlayOpacity: Float = 0.22f,
    val colorOverlayBlend: BlendMode = BlendMode.COLOR,

    val strokeEnabled: Boolean = false,
    val strokeColor: Int = 0xFFE8E8E6.toInt(),
    val strokeWidthPx: Float = 3f,
    val strokeOpacity: Float = 0.85f,

    val bevelEmbossDeclared: Boolean = false // Honest FALLBACK: declared in .asl, not rendered 1:1
) {
    fun hasAnyActive(): Boolean =
        dropShadowEnabled || innerShadowEnabled || outerGlowEnabled ||
            colorOverlayEnabled || strokeEnabled || bevelEmbossDeclared

    fun activeTier(): CompatibilityTier = when {
        bevelEmbossDeclared -> CompatibilityTier.FALLBACK
        innerShadowEnabled || outerGlowEnabled -> CompatibilityTier.EMULATED
        else -> CompatibilityTier.NATIVE_GPU
    }
}

data class LayerMask(
    val enabled: Boolean = true,
    val inverted: Boolean = false,
    val featherPx: Float = 0f,
    val bitmap: Bitmap? = null
)

data class LayerNode(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val kind: LayerKind,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val opacity: Float = 1f,
    val fill: Float = 1f,
    val blendMode: BlendMode = BlendMode.NORMAL,
    val clippedToBelow: Boolean = false,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val solidColor: Int = 0xFF1C1E22.toInt(),
    val gradientColors: IntArray = intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt()),
    val gradientAngleDeg: Float = 135f,
    val bitmap: Bitmap? = null,
    val mask: LayerMask? = null,
    val adjustment: AdjustmentParams? = null,
    val style: LayerStyleSpec = LayerStyleSpec(),
    val fallbackNote: String? = null
) {
    fun effectiveTier(): CompatibilityTier = when {
        kind.tier == CompatibilityTier.FALLBACK || fallbackNote != null -> CompatibilityTier.FALLBACK
        blendMode.tier == CompatibilityTier.FALLBACK -> CompatibilityTier.FALLBACK
        style.activeTier() == CompatibilityTier.FALLBACK -> CompatibilityTier.FALLBACK
        kind.tier == CompatibilityTier.EMULATED || blendMode.tier == CompatibilityTier.EMULATED || style.activeTier() == CompatibilityTier.EMULATED -> CompatibilityTier.EMULATED
        else -> CompatibilityTier.NATIVE_GPU
    }
}

data class Lut3D(
    val id: String,
    val name: String,
    val size: Int,
    val domainMin: FloatArray = floatArrayOf(0f, 0f, 0f),
    val domainMax: FloatArray = floatArrayOf(1f, 1f, 1f),
    val data: FloatArray, // RGB triplets of size^3 * 3
    val source: String = "Built-in"
) {
    fun sample(r: Float, g: Float, b: Float): Triple<Float, Float, Float> {
        val maxIdx = (size - 1).coerceAtLeast(1)
        val nr = ((r - domainMin[0]) / (domainMax[0] - domainMin[0]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx
        val ng = ((g - domainMin[1]) / (domainMax[1] - domainMin[1]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx
        val nb = ((b - domainMin[2]) / (domainMax[2] - domainMin[2]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f) * maxIdx

        val r0 = nr.toInt().coerceIn(0, maxIdx)
        val g0 = ng.toInt().coerceIn(0, maxIdx)
        val b0 = nb.toInt().coerceIn(0, maxIdx)
        val r1 = (r0 + 1).coerceAtMost(maxIdx)
        val g1 = (g0 + 1).coerceAtMost(maxIdx)
        val b1 = (b0 + 1).coerceAtMost(maxIdx)
        val fr = nr - r0
        val fg = ng - g0
        val fb = nb - b0

        fun fetch(ri: Int, gi: Int, bi: Int, ch: Int): Float {
            val idx = ((bi * size + gi) * size + ri) * 3 + ch
            return if (idx in data.indices) data[idx] else 0f
        }

        fun trilinear(ch: Int): Float {
            val c000 = fetch(r0, g0, b0, ch)
            val c100 = fetch(r1, g0, b0, ch)
            val c010 = fetch(r0, g1, b0, ch)
            val c110 = fetch(r1, g1, b0, ch)
            val c001 = fetch(r0, g0, b1, ch)
            val c101 = fetch(r1, g0, b1, ch)
            val c011 = fetch(r0, g1, b1, ch)
            val c111 = fetch(r1, g1, b1, ch)

            val c00 = c000 + (c100 - c000) * fr
            val c10 = c010 + (c110 - c010) * fr
            val c01 = c001 + (c101 - c001) * fr
            val c11 = c011 + (c111 - c011) * fr
            val c0 = c00 + (c01 - c00) * fb
            val c1 = c10 + (c11 - c10) * fb
            return (c0 + (c1 - c0) * fg).coerceIn(0f, 1f)
        }

        return Triple(trilinear(0), trilinear(1), trilinear(2))
    }
}

data class BrushTipPreset(
    val id: String,
    val name: String,
    val diameterPx: Float,
    val hardness: Float,
    val spacing: Float,
    val opacity: Float,
    val scatter: Float = 0f,
    val tier: CompatibilityTier = CompatibilityTier.NATIVE_GPU,
    val source: String = "Studio"
)

data class GradientPreset(
    val id: String,
    val name: String,
    val colors: IntArray,
    val stops: FloatArray,
    val angleDeg: Float = 135f,
    val tier: CompatibilityTier = CompatibilityTier.NATIVE_GPU,
    val source: String = "Studio"
)

data class PatternPreset(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val previewColorA: Int,
    val previewColorB: Int,
    val kind: String = "Grain",
    val tier: CompatibilityTier = CompatibilityTier.EMULATED,
    val source: String = "Studio"
)

enum class ActionStepStatus(val badge: String) {
    IDLE("Ready"),
    EXECUTED("Done"),
    EMULATED("Done"),
    SKIPPED_FALLBACK("Skipped"),
    ERROR("Error")
}

sealed interface ActionOp {
    data class AddExposure(val ev: Float) : ActionOp
    data class AddContrast(val delta: Float) : ActionOp
    data class SetSaturation(val sat: Float) : ActionOp
    data class SetTemperature(val temp: Float) : ActionOp
    data class ApplySCurve(val strength: Float) : ActionOp
    data class AddGrain(val amount: Float) : ActionOp
    data class AddVignette(val amount: Float) : ActionOp
    data class ApplyLut(val lutId: String, val intensity: Float) : ActionOp
    data class ApplyBlackAndWhite(val enabled: Boolean = true) : ActionOp
    data class ApplyLayerStyle(val styleName: String, val spec: LayerStyleSpec) : ActionOp
    data class SetTopBlendMode(val mode: BlendMode, val opacity: Float) : ActionOp
    data class UnsupportedAdobeStep(val eventId: String, val reason: String) : ActionOp
}

data class ActionStep(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val eventId: String,
    val tier: CompatibilityTier,
    val op: ActionOp,
    val enabled: Boolean = true,
    val status: ActionStepStatus = ActionStepStatus.IDLE,
    val lastDurationMs: Long = 0L,
    val paramsSummary: String = ""
)

data class ActionSet(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val source: String = "Built-in .atn IR",
    val steps: List<ActionStep>
)

data class KromaDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val width: Int,
    val height: Int,
    val colorDepthBits: Int = 8,
    val colorModeLabel: String = "RGB",
    val sourceFormat: String = "PSD/v1",
    val layers: List<LayerNode>, // index 0 = bottom layer, last = top layer
    val referenceComposite: Bitmap? = null, // merged PSD preview or original before-state for pixel-diff
    val fallbackNotices: List<FallbackNotice> = emptyList(),
    val rawMetadataHex: String = ""
)

data class PixelDiffMetrics(
    val psnrDb: Double,
    val rmse: Double,
    val meanDeltaE: Double,
    val maxChannelDelta: Int,
    val matchPercent: Double,
    val diffBitmap: Bitmap,
    val referenceLabel: String
)

enum class CanvasTool(val label: String) {
    PAN("Move"),
    BRUSH("Mask"),
    REMOVE("Remove"),
    CLONE("Clone"),
    LOUPE("Sample"),
    LASSO("Lasso")
}

enum class DrawerTab(val label: String) {
    ASSETS("Library"),
    ADJUST("Adjust"),
    STYLES("Effects"),
    ACTIONS("Actions"),
    LAYERS("Layers")
}

data class LoupeState(
    val active: Boolean = false,
    val screenX: Float = 0f,
    val screenY: Float = 0f,
    val docX: Int = 0,
    val docY: Int = 0,
    val sampledColor: Int = Color.BLACK,
    val hex: String = "#000000"
)
