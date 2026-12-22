package com.example.engine.model

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class DrawingRulerType(val label: String) {
    OFF("OFF"),
    STRAIGHT("Lurus"),
    CIRCLE("Lingkaran"),
    ELLIPSE("Elips"),
    RADIAL("Radial")
}

enum class SymmetryRulerType(val label: String) {
    OFF("OFF"),
    MIRROR_H("Cermin H"),
    MIRROR_V("Cermin V"),
    QUAD("4 Arah"),
    RADIAL_6("Rotasi 6×")
}

data class RulerGuidePreset(
    val id: String,
    val name: String,
    val centerNormX: Float,
    val centerNormY: Float,
    val angleDeg: Float
)

data class DrawingRulerState(
    val type: DrawingRulerType = DrawingRulerType.OFF,
    val symmetryType: SymmetryRulerType = SymmetryRulerType.OFF,
    val centerNormX: Float = 0.5f,
    val centerNormY: Float = 0.5f,
    val angleDeg: Float = 0f,
    val spacingPx: Float = 96f,
    val circleRadiusNorm: Float = 0.24f,
    val ellipseRxNorm: Float = 0.30f,
    val ellipseRyNorm: Float = 0.18f,
    val symCenterNormX: Float = 0.5f,
    val symCenterNormY: Float = 0.5f,
    val rulerColor: Int = 0xFFE53935.toInt(),
    val symmetryColor: Int = 0xFF1E88E5.toInt(),
    val savedStraightRulers: List<RulerGuidePreset> = emptyList(),
    val selectedPresetId: String? = null
) {
    val isAnyActive: Boolean
        get() = type != DrawingRulerType.OFF || symmetryType != SymmetryRulerType.OFF
}

/**
 * Pure-Kotlin geometry helpers for ibisPaint-style drawing rulers:
 * snapping stroke coordinates and expanding symmetry segments.
 */
object RulerGeometry {

    fun normalizeAngleDeg(deg: Float): Float {
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /** Gently snaps angle to cardinal/45° angles just like ibisPaint. */
    fun snapAngleDeg(rawDeg: Float, thresholdDeg: Float = 2.6f): Pair<Float, Boolean> {
        val norm = normalizeAngleDeg(rawDeg)
        val targets = floatArrayOf(0f, 45f, -45f, 90f, -90f, 135f, -135f, 180f, -180f)
        for (t in targets) {
            if (abs(norm - t) <= thresholdDeg) {
                return (if (t == -180f) 180f else t) to true
            }
        }
        return norm to false
    }

    /**
     * Projects a moving stroke point ([curNormX], [curNormY]) onto the active drawing ruler
     * constraint anchored by the stroke's initial point ([startNormX], [startNormY]).
     */
    fun snapStrokePoint(
        ruler: DrawingRulerState,
        startNormX: Float,
        startNormY: Float,
        curNormX: Float,
        curNormY: Float,
        docW: Int,
        docH: Int
    ): Pair<Float, Float> {
        if (ruler.type == DrawingRulerType.OFF) return curNormX to curNormY
        val w = docW.coerceAtLeast(1).toFloat()
        val h = docH.coerceAtLeast(1).toFloat()
        val cx = ruler.centerNormX * w
        val cy = ruler.centerNormY * h
        val sx = startNormX * w
        val sy = startNormY * h
        val px = curNormX * w
        val py = curNormY * h

        return when (ruler.type) {
            DrawingRulerType.OFF -> curNormX to curNormY

            DrawingRulerType.STRAIGHT -> {
                val rad = Math.toRadians(ruler.angleDeg.toDouble())
                val ux = cos(rad).toFloat()
                val uy = sin(rad).toFloat()
                val proj = (px - sx) * ux + (py - sy) * uy
                val nx = ((sx + ux * proj) / w).coerceIn(0f, 1f)
                val ny = ((sy + uy * proj) / h).coerceIn(0f, 1f)
                nx to ny
            }

            DrawingRulerType.CIRCLE -> {
                val radius = hypot((sx - cx).toDouble(), (sy - cy).toDouble()).toFloat().coerceAtLeast(4f)
                val dx = px - cx
                val dy = py - cy
                val d = hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1e-4f)
                val nx = ((cx + dx / d * radius) / w).coerceIn(0f, 1f)
                val ny = ((cy + dy / d * radius) / h).coerceIn(0f, 1f)
                nx to ny
            }

            DrawingRulerType.ELLIPSE -> {
                val rad = Math.toRadians(ruler.angleDeg.toDouble())
                val ca = cos(rad).toFloat()
                val sa = sin(rad).toFloat()
                val baseRx = (ruler.ellipseRxNorm * w).coerceAtLeast(8f)
                val baseRy = (ruler.ellipseRyNorm * h).coerceAtLeast(8f)
                val aspect = baseRx / baseRy
                // Rotate start & current into ruler-local axes
                val sdx = sx - cx; val sdy = sy - cy
                val lsx = sdx * ca + sdy * sa
                val lsy = -sdx * sa + sdy * ca
                val scaleRadius = hypot((lsx / aspect).toDouble(), lsy.toDouble()).toFloat().coerceAtLeast(4f)
                val rx = scaleRadius * aspect
                val ry = scaleRadius

                val cdx = px - cx; val cdy = py - cy
                val lcx = cdx * ca + cdy * sa
                val lcy = -cdx * sa + cdy * ca
                val normAng = kotlin.math.atan2((lcy / ry).toDouble(), (lcx / rx).toDouble())
                val ex = (rx * cos(normAng)).toFloat()
                val ey = (ry * sin(normAng)).toFloat()
                // Rotate back to doc space
                val wx = cx + ex * ca - ey * sa
                val wy = cy + ex * sa + ey * ca
                (wx / w).coerceIn(0f, 1f) to (wy / h).coerceIn(0f, 1f)
            }

            DrawingRulerType.RADIAL -> {
                val rdx = sx - cx
                val rdy = sy - cy
                val rd = hypot(rdx.toDouble(), rdy.toDouble()).toFloat()
                if (rd < 1e-3f) return curNormX to curNormY
                val ux = rdx / rd
                val uy = rdy / rd
                val proj = (px - cx) * ux + (py - cy) * uy
                val nx = ((cx + ux * proj) / w).coerceIn(0f, 1f)
                val ny = ((cy + uy * proj) / h).coerceIn(0f, 1f)
                nx to ny
            }
        }
    }

    /**
     * Expands a single bitmap-pixel line segment into all mirrored/rotated symmetry copies.
     * Each returned FloatArray has size 4: [x0, y0, x1, y1].
     */
    fun expandSymmetrySegments(
        ruler: DrawingRulerState,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        bmpW: Float,
        bmpH: Float
    ): List<FloatArray> {
        val sx = ruler.symCenterNormX * bmpW
        val sy = ruler.symCenterNormY * bmpH
        return when (ruler.symmetryType) {
            SymmetryRulerType.OFF -> listOf(floatArrayOf(x0, y0, x1, y1))
            SymmetryRulerType.MIRROR_H -> listOf(
                floatArrayOf(x0, y0, x1, y1),
                floatArrayOf(2f * sx - x0, y0, 2f * sx - x1, y1)
            )
            SymmetryRulerType.MIRROR_V -> listOf(
                floatArrayOf(x0, y0, x1, y1),
                floatArrayOf(x0, 2f * sy - y0, x1, 2f * sy - y1)
            )
            SymmetryRulerType.QUAD -> listOf(
                floatArrayOf(x0, y0, x1, y1),
                floatArrayOf(2f * sx - x0, y0, 2f * sx - x1, y1),
                floatArrayOf(x0, 2f * sy - y0, x1, 2f * sy - y1),
                floatArrayOf(2f * sx - x0, 2f * sy - y0, 2f * sx - x1, 2f * sy - y1)
            )
            SymmetryRulerType.RADIAL_6 -> {
                val list = ArrayList<FloatArray>(6)
                for (i in 0 until 6) {
                    val rad = Math.toRadians((i * 60).toDouble())
                    val ca = cos(rad).toFloat()
                    val sa = sin(rad).toFloat()
                    val dx0 = x0 - sx; val dy0 = y0 - sy
                    val dx1 = x1 - sx; val dy1 = y1 - sy
                    list.add(
                        floatArrayOf(
                            sx + dx0 * ca - dy0 * sa,
                            sy + dx0 * sa + dy0 * ca,
                            sx + dx1 * ca - dy1 * sa,
                            sy + dx1 * sa + dy1 * ca
                        )
                    )
                }
                list
            }
        }
    }
}
