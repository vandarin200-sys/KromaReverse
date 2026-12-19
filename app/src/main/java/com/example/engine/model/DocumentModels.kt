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

enum class StrokePosition(val id: String, val label: String) {
    OUTSIDE("OutF", "Outside"),
    INSIDE("InsF", "Inside"),
    CENTER("CtrF", "Center");

    companion object {
        fun fromAdobeId(raw: String): StrokePosition = when (raw) {
            "InsF" -> INSIDE
            "CtrF" -> CENTER
            else -> OUTSIDE
        }
    }
}

data class LayerStyleSpec(
    val dropShadowEnabled: Boolean = false,
    val dropShadowColor: Int = 0xFF000000.toInt(),
    val dropShadowOpacity: Float = 0.55f,
    val dropShadowBlend: BlendMode = BlendMode.MULTIPLY,
    val dropShadowAngleDeg: Float = 135f,
    val dropShadowDistancePx: Float = 12f,
    val dropShadowSpread: Float = 0f,
    val dropShadowBlurPx: Float = 18f,

    val innerShadowEnabled: Boolean = false,
    val innerShadowColor: Int = 0xFF000000.toInt(),
    val innerShadowOpacity: Float = 0.35f,
    val innerShadowBlend: BlendMode = BlendMode.MULTIPLY,
    val innerShadowAngleDeg: Float = 135f,
    val innerShadowDistancePx: Float = 6f,
    val innerShadowBlurPx: Float = 10f,

    val outerGlowEnabled: Boolean = false,
    val outerGlowColor: Int = 0xFFD99B26.toInt(),
    val outerGlowOpacity: Float = 0.45f,
    val outerGlowBlend: BlendMode = BlendMode.SCREEN,
    val outerGlowSpread: Float = 0f,
    val outerGlowBlurPx: Float = 20f,

    val innerGlowEnabled: Boolean = false,
    val innerGlowColor: Int = 0xFFFFFFFF.toInt(),
    val innerGlowOpacity: Float = 0.35f,
    val innerGlowBlend: BlendMode = BlendMode.SCREEN,
    val innerGlowBlurPx: Float = 12f,

    val colorOverlayEnabled: Boolean = false,
    val colorOverlayColor: Int = 0xFFD99B26.toInt(),
    val colorOverlayOpacity: Float = 0.22f,
    val colorOverlayBlend: BlendMode = BlendMode.COLOR,

    val gradientOverlayEnabled: Boolean = false,
    val gradientOverlayColors: IntArray = intArrayOf(0xFF000000.toInt(), 0xFFD99B26.toInt()),
    val gradientOverlayOpacity: Float = 0.45f,
    val gradientOverlayAngleDeg: Float = 90f,
    val gradientOverlayBlend: BlendMode = BlendMode.OVERLAY,

    val satinEnabled: Boolean = false,
    val satinColor: Int = 0xFF000000.toInt(),
    val satinOpacity: Float = 0.35f,
    val satinAngleDeg: Float = 19f,
    val satinDistancePx: Float = 11f,
    val satinBlurPx: Float = 14f,

    val strokeEnabled: Boolean = false,
    val strokeColor: Int = 0xFFE8E8E6.toInt(),
    val strokeWidthPx: Float = 3f,
    val strokeOpacity: Float = 0.85f,
    val strokePosition: StrokePosition = StrokePosition.OUTSIDE,
    val strokeBlend: BlendMode = BlendMode.NORMAL,

    val bevelEmbossDeclared: Boolean = false,
    val bevelDepth: Float = 0.5f,
    val bevelSizePx: Float = 6f,
    val bevelAngleDeg: Float = 120f,
    val bevelHighlightOpacity: Float = 0.65f,
    val bevelShadowOpacity: Float = 0.55f,

    val globalLightAngleDeg: Float = 120f
) {
    fun hasAnyActive(): Boolean =
        dropShadowEnabled || innerShadowEnabled || outerGlowEnabled || innerGlowEnabled ||
            colorOverlayEnabled || gradientOverlayEnabled || satinEnabled ||
            strokeEnabled || bevelEmbossDeclared

    fun activeCount(): Int = listOf(
        dropShadowEnabled, innerShadowEnabled, outerGlowEnabled, innerGlowEnabled,
        colorOverlayEnabled, gradientOverlayEnabled, satinEnabled, strokeEnabled, bevelEmbossDeclared
    ).count { it }

    fun activeTier(): CompatibilityTier = when {
        bevelEmbossDeclared || satinEnabled -> CompatibilityTier.EMULATED
        innerShadowEnabled || innerGlowEnabled || outerGlowEnabled || gradientOverlayEnabled -> CompatibilityTier.EMULATED
        else -> CompatibilityTier.NATIVE_GPU
    }

    fun summaryLabels(): List<String> = buildList {
        if (dropShadowEnabled) add("Drop Shadow")
        if (innerShadowEnabled) add("Inner Shadow")
        if (outerGlowEnabled) add("Outer Glow")
        if (innerGlowEnabled) add("Inner Glow")
        if (colorOverlayEnabled) add("Color Overlay")
        if (gradientOverlayEnabled) add("Gradient")
        if (satinEnabled) add("Satin")
        if (strokeEnabled) add("Stroke ${strokeWidthPx.toInt()}px")
        if (bevelEmbossDeclared) add("Bevel")
    }
}

data class ImportedLayerStyle(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val sourceFile: String,
    val spec: LayerStyleSpec
)

data class LayerMask(
    val enabled: Boolean = true,
    val inverted: Boolean = false,
    val featherPx: Float = 0f,
    val bitmap: Bitmap? = null
)

enum class TextAlignMode(val label: String) {
    LEFT("Rata Kiri"),
    CENTER("Rata Tengah"),
    RIGHT("Rata Kanan");

    fun next(): TextAlignMode = when (this) {
        LEFT -> CENTER
        CENTER -> RIGHT
        RIGHT -> LEFT
    }
}

enum class TextOrientation(val label: String) {
    HORIZONTAL("Horisontal"),
    VERTICAL("Vertikal");

    fun toggle(): TextOrientation = when (this) {
        HORIZONTAL -> VERTICAL
        VERTICAL -> HORIZONTAL
    }
}

enum class TextFontOption(val label: String) {
    SANS("Sans"),
    SANS_BOLD("Tebal"),
    SERIF("Serif"),
    MONO("Mono"),
    COMIC("Komik")
}

enum class TextPanelTab(val label: String) {
    TEXT("Teks"),
    SIZE("Ukuran"),
    STYLE("Gaya"),
    BACKGROUND("Latar Belakang"),
    SPACING("Jarak Spasi"),
    ORDER("Urut")
}

data class TextBoxState(
    val editingLayerId: String? = null,
    val text: String = "",
    val centerNormX: Float = 0.5f,
    val centerNormY: Float = 0.42f,
    val boxWidthNorm: Float = 0.42f,
    val rotationDeg: Float = 0f,
    val fontOption: TextFontOption = TextFontOption.SANS_BOLD,
    val customFontId: String? = null,
    val customFontName: String? = null,
    val align: TextAlignMode = TextAlignMode.CENTER,
    val orientation: TextOrientation = TextOrientation.HORIZONTAL,
    val fontSizePx: Float = 64f,
    val textColor: Int = 0xFF111214.toInt(),
    val strokeWidthPx: Float = 0f,
    val strokeColor: Int = 0xFFFFFFFF.toInt(),
    val bgEnabled: Boolean = false,
    val bgColor: Int = 0xFFFFFFFF.toInt(),
    val bgAlpha: Float = 0.96f,
    val bgCornerRadiusPx: Float = 26f,
    val bgPaddingPx: Float = 24f,
    val bgBorderWidthPx: Float = 0f,
    val bgBorderColor: Int = 0xFF111214.toInt(),
    val letterSpacing: Float = 0f,
    val lineHeightMul: Float = 1.15f,
    val activeTab: TextPanelTab = TextPanelTab.TEXT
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
    val alphaLock: Boolean = false,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val solidColor: Int = 0xFF1C1E22.toInt(),
    val gradientColors: IntArray = intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt()),
    val gradientAngleDeg: Float = 135f,
    val bitmap: Bitmap? = null,
    val mask: LayerMask? = null,
    val adjustment: AdjustmentParams? = null,
    val style: LayerStyleSpec = LayerStyleSpec(),
    val textState: TextBoxState? = null,
    val fallbackNote: String? = null
) {
    fun effectiveTier(): CompatibilityTier = when {
        kind == LayerKind.TYPE_LAYER && textState != null -> CompatibilityTier.NATIVE_GPU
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
    data class AddHighlightsShadows(val highlights: Float, val shadows: Float) : ActionOp
    data class SetSaturation(val sat: Float) : ActionOp
    data class SetVibrance(val vibrance: Float) : ActionOp
    data class SetTemperature(val temp: Float, val tint: Float = 0f) : ActionOp
    data class ApplySCurve(val strength: Float) : ActionOp
    data class ApplyCurves(
        val rgb: List<CurvePoint>? = null,
        val red: List<CurvePoint>? = null,
        val green: List<CurvePoint>? = null,
        val blue: List<CurvePoint>? = null
    ) : ActionOp
    data class AddGrain(val amount: Float) : ActionOp
    data class AddVignette(val amount: Float) : ActionOp
    data class ApplyLut(val lutId: String, val intensity: Float) : ActionOp
    data class ApplyBlackAndWhite(val enabled: Boolean = true) : ActionOp
    data class SetInvert(val enabled: Boolean = true) : ActionOp
    data class ApplyLayerStyle(val styleName: String, val spec: LayerStyleSpec) : ActionOp
    data class SetTopBlendMode(val mode: BlendMode, val opacity: Float) : ActionOp
    data class SetLayerOpacity(val opacity: Float) : ActionOp
    data class AddSolidColorLayer(val color: Int, val opacity: Float = 0.35f, val mode: BlendMode = BlendMode.NORMAL) : ActionOp
    data class AddBlankLayer(val name: String = "ATN Layer") : ActionOp
    data class DuplicateLayer(val suffix: String = "Copy") : ActionOp
    data class FlipLayer(val horizontal: Boolean) : ActionOp
    data object MergeDown : ActionOp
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
    PAN("Transformasi"),
    MAGIC_SELECT("Tongkat"),
    LASSO("Laso"),
    FX_FILTER("Filter"),
    BRUSH("Kuas"),
    ERASER("Hapus"),
    REMOVE("Remove"),
    CLONE("Clone"),
    SMUDGE("Noda"),
    FILL("Ember Cat"),
    VECTOR("Vektor"),
    TEXT("Teks"),
    LOUPE("Pipet"),
    ACTIONS("Actions")
}

enum class ActiveInspector {
    NONE,
    ADJUST,
    STYLE,
    ACTION
}

enum class DrawerTab(val label: String) {
    ASSETS("Library"),
    ADJUST("Adjust"),
    STYLES("Effects"),
    ACTIONS("Actions"),
    LAYERS("Layers")
}

enum class CanvasBackdropMode(val label: String) {
    WHITE("Putih"),
    LIGHT_CHECK("Cek Terang"),
    DARK_CHECK("Cek Gelap"),
    TRANSPARENT("Transparan")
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
