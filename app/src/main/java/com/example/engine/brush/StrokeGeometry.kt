package com.example.engine.brush

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/** One raw pointer sample in document pixels. */
data class StrokePoint(val x: Float, val y: Float, val pressure: Float = 1f)

/** Receives resampled stroke stamps. Coordinates are in document pixels. */
fun interface StrokeStampSink {
    fun onStamp(x: Float, y: Float, pressure: Float, traveledPx: Float)
}

/**
 * Streaming centripetal Catmull-Rom spline resampler.
 *
 * Raw pointer samples become evenly spaced stamps along a smooth curve. Spacing is distance
 * based (document pixels), so fast strokes stay continuous and slow strokes do not pile up
 * thousands of stamps. Pressure is interpolated between control points.
 *
 * One control point is held back so every emitted span has a real next tangent; [finish] flushes
 * the tail. No objects are allocated per stamp.
 */
class StrokeGeometry(
    spacingPx: Float,
    /** When true, sharp corners are preserved as cusps instead of being rounded by the spline. */
    val cornerHandling: Boolean = true,
    /** When true, stamp spacing shrinks on high-curvature sections. */
    val adaptiveSpacing: Boolean = false,
    /** Turn angle (degrees) below which a corner is considered sharp. */
    val cornerThresholdDeg: Float = 60f
) {

    private val baseSpacing = spacingPx.coerceAtLeast(0.5f)
    private var started = false

    // Last emitted control point (P0 of the next span).
    private var prevX = 0f
    private var prevY = 0f

    // Pending control points: c0 is the span start, c1 is the span end.
    private var pending = 0
    private var c0x = 0f; private var c0y = 0f; private var c0p = 1f
    private var c1x = 0f; private var c1y = 0f; private var c1p = 1f

    // Resampling state.
    private var hasStamp = false
    private var lastStampX = 0f
    private var lastStampY = 0f
    private var denseX = 0f
    private var denseY = 0f
    private var denseP = 1f
    private var carry = 0f
    private var arcTotal = 0f
    private var stampCount = 0

    val stampsEmitted: Int get() = stampCount

    /** Starts a new stroke. Emits the first dab immediately. */
    fun start(x: Float, y: Float, pressure: Float, sink: StrokeStampSink) {
        started = true
        pending = 1
        val p = pressure.coerceIn(0.02f, 1f)
        prevX = x; prevY = y
        c0x = x; c0y = y; c0p = p
        denseX = x; denseY = y; denseP = p
        hasStamp = true
        lastStampX = x; lastStampY = y
        carry = 0f
        arcTotal = 0f
        stampCount = 1
        sink.onStamp(x, y, p, 0f)
    }

    /** Adds one raw pointer sample in document pixels. */
    fun add(x: Float, y: Float, pressure: Float, sink: StrokeStampSink) {
        if (!started) {
            start(x, y, pressure, sink)
            return
        }
        val p = pressure.coerceIn(0.02f, 1f)
        val refX = if (pending >= 2) c1x else c0x
        val refY = if (pending >= 2) c1y else c0y
        // Ignore duplicate samples: they only create zero-length tangents.
        if (hypot((x - refX).toDouble(), (y - refY).toDouble()) < 0.01) return

        when (pending) {
            0 -> {
                c0x = x; c0y = y; c0p = p
                pending = 1
            }
            1 -> {
                c1x = x; c1y = y; c1p = p
                pending = 2
            }
            else -> {
                // Corner handling: at a sharp turn, duplicate the corner point as the end tangent
                // so the spline forms a cusp instead of rounding the corner.
                val sharp = cornerHandling && isSharpCorner(prevX, prevY, c0x, c0y, c1x, c1y, x, y)
                val px3 = if (sharp) c1x else x
                val py3 = if (sharp) c1y else y
                val pp3 = if (sharp) c1p else p
                // Adaptive spacing: shrink spacing on high-curvature sections.
                val spanSpacing = if (adaptiveSpacing) adaptiveSpacingFor(prevX, prevY, c0x, c0y, c1x, c1y, x, y) else baseSpacing
                emitSpan(prevX, prevY, c0x, c0y, c1x, c1y, px3, py3, c0p, c1p, sink, spanSpacing)
                prevX = c0x; prevY = c0y
                c0x = c1x; c0y = c1y; c0p = c1p
                c1x = x; c1y = y; c1p = p
            }
        }
    }

    /** Flushes the remaining span and the final endpoint. */
    fun finish(sink: StrokeStampSink) {
        if (!started) return
        if (pending >= 2) {
            // End tangent: duplicate the end point for a natural, stable tail.
            emitSpan(prevX, prevY, c0x, c0y, c1x, c1y, c1x, c1y, c0p, c1p, sink)
            prevX = c0x; prevY = c0y
            c0x = c1x; c0y = c1y; c0p = c1p
            pending = 1
        }
        if (pending == 1 && hasStamp) {
            val total = hypot((c0x - lastStampX).toDouble(), (c0y - lastStampY).toDouble()).toFloat()
            if (total >= 0.25f) {
                stampCount++
                sink.onStamp(c0x, c0y, c0p, arcTotal + total)
                lastStampX = c0x; lastStampY = c0y
            }
            denseX = c0x; denseY = c0y; denseP = c0p
        }
        started = false
        pending = 0
    }

    /** Drops all state without emitting. */
    fun reset() {
        started = false
        pending = 0
        hasStamp = false
        carry = 0f
        arcTotal = 0f
        stampCount = 0
    }

    private fun emitSpan(
        px0: Float, py0: Float,
        px1: Float, py1: Float,
        px2: Float, py2: Float,
        px3: Float, py3: Float,
        pp1: Float, pp2: Float,
        sink: StrokeStampSink,
        stampSpacing: Float = baseSpacing
    ) {
        val chord = hypot((px2 - px1).toDouble(), (py2 - py1).toDouble()).toFloat()
        if (chord < 0.01f) return
        // Centripetal Catmull-Rom knots.
        val t0 = 0f
        val t1 = t0 + knot(px0, py0, px1, py1)
        val t2 = t1 + knot(px1, py1, px2, py2)
        val t3 = t2 + knot(px2, py2, px3, py3)
        val spanT = (t2 - t1).coerceAtLeast(1e-4f)

        val approxLen = chord + 0.35f * (
            hypot((px1 - px0).toDouble(), (py1 - py0).toDouble()).toFloat() +
                hypot((px3 - px2).toDouble(), (py3 - py2).toDouble()).toFloat()
            )
        val denseStep = max(0.75f, minOf(stampSpacing, 6f))
        val subdivisions = ceil(approxLen / denseStep).toInt().coerceIn(2, 512)

        var preX = denseX
        var preY = denseY
        var preP = denseP
        for (i in 1..subdivisions) {
            val u = i.toFloat() / subdivisions
            val t = t1 + spanT * u
            val x: Float
            val y: Float
            if (i == subdivisions) {
                x = px2; y = py2
            } else {
                val p = evalCentripetal(px0, py0, px1, py1, px2, py2, px3, py3, t0, t1, t2, t3, t)
                x = p.first; y = p.second
            }
            val p = (pp1 + (pp2 - pp1) * u).coerceIn(0.02f, 1f)
            val dx = x - preX
            val dy = y - preY
            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            if (len < 1e-4f) {
                preX = x; preY = y; preP = p
                continue
            }
            var pos = 0f
            while (carry + (len - pos) >= stampSpacing) {
                val need = stampSpacing - carry
                pos += need
                val f = (pos / len).coerceIn(0f, 1f)
                val sx = preX + dx * f
                val sy = preY + dy * f
                val sp = preP + (p - preP) * f
                stampCount++
                sink.onStamp(sx, sy, sp, arcTotal + pos)
                lastStampX = sx; lastStampY = sy
                hasStamp = true
                carry = 0f
            }
            carry += (len - pos)
            arcTotal += len
            preX = x; preY = y; preP = p
        }
        denseX = px2
        denseY = py2
        denseP = pp2
    }

    private fun knot(x0: Float, y0: Float, x1: Float, y1: Float): Float {
        val d = hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat()
        return kotlin.math.sqrt(d).coerceAtLeast(1e-3f)
    }

    private fun evalCentripetal(
        x0: Float, y0: Float, x1: Float, y1: Float,
        x2: Float, y2: Float, x3: Float, y3: Float,
        t0: Float, t1: Float, t2: Float, t3: Float, t: Float
    ): Pair<Float, Float> {
        val a1x = lerpKnot(x0, x1, t0, t1, t)
        val a1y = lerpKnot(y0, y1, t0, t1, t)
        val a2x = lerpKnot(x1, x2, t1, t2, t)
        val a2y = lerpKnot(y1, y2, t1, t2, t)
        val a3x = lerpKnot(x2, x3, t2, t3, t)
        val a3y = lerpKnot(y2, y3, t2, t3, t)
        val b1x = lerpKnot(a1x, a2x, t0, t2, t)
        val b1y = lerpKnot(a1y, a2y, t0, t2, t)
        val b2x = lerpKnot(a2x, a3x, t1, t3, t)
        val b2y = lerpKnot(a2y, a3y, t1, t3, t)
        return lerpKnot(b1x, b2x, t1, t2, t) to lerpKnot(b1y, b2y, t1, t2, t)
    }

    private fun lerpKnot(a: Float, b: Float, ta: Float, tb: Float, t: Float): Float {
        val span = tb - ta
        if (abs(span) < 1e-6f) return (a + b) * 0.5f
        val u = ((t - ta) / span).coerceIn(0f, 1f)
        return a + (b - a) * u
    }

    private fun isSharpCorner(
        px0: Float, py0: Float,
        px1: Float, py1: Float,
        px2: Float, py2: Float,
        px3: Float, py3: Float
    ): Boolean {
        // Corner is at (px2,py2) between segments px1->px2 and px2->px3 (px0/px1 are previous context).
        // Use the last two segments: (px1->px2) and (px2->px3).
        val ax = px2 - px1
        val ay = py2 - py1
        val bx = px3 - px2
        val by = py3 - py2
        val la = kotlin.math.hypot(ax.toDouble(), ay.toDouble()).toFloat()
        val lb = kotlin.math.hypot(bx.toDouble(), by.toDouble()).toFloat()
        if (la < 1e-3f || lb < 1e-3f) return false
        val dot = (ax * bx + ay * by) / (la * lb)
        val angleDeg = Math.toDegrees(kotlin.math.acos(dot.coerceIn(-1f, 1f).toDouble())).toFloat()
        return angleDeg < cornerThresholdDeg
    }

    private fun adaptiveSpacingFor(
        px0: Float, py0: Float,
        px1: Float, py1: Float,
        px2: Float, py2: Float,
        px3: Float, py3: Float
    ): Float {
        // Shrink spacing on high curvature: estimate curvature via turn angle at px2.
        val ax = px2 - px1
        val ay = py2 - py1
        val bx = px3 - px2
        val by = py3 - py2
        val la = kotlin.math.hypot(ax.toDouble(), ay.toDouble()).toFloat()
        val lb = kotlin.math.hypot(bx.toDouble(), by.toDouble()).toFloat()
        if (la < 1e-3f || lb < 1e-3f) return baseSpacing
        val dot = (ax * bx + ay * by) / (la * lb)
        val angleDeg = Math.toDegrees(kotlin.math.acos(dot.coerceIn(-1f, 1f).toDouble())).toFloat()
        // angleDeg small -> sharp -> shrink spacing down to 0.5x.
        val sharpness = (1f - (angleDeg / 180f)).coerceIn(0f, 1f)
        val factor = 1f - 0.5f * sharpness
        return (baseSpacing * factor).coerceAtLeast(baseSpacing * 0.5f)
    }

    companion object {
        /** Offline sampling helper used by tests and tools. */
        fun sample(points: List<StrokePoint>, spacingPx: Float): List<StrokePoint> {
            if (points.isEmpty()) return emptyList()
            val out = ArrayList<StrokePoint>()
            val g = StrokeGeometry(spacingPx)
            val sink = StrokeStampSink { x, y, p, _ -> out.add(StrokePoint(x, y, p)) }
            g.start(points[0].x, points[0].y, points[0].pressure, sink)
            for (i in 1 until points.size) {
                g.add(points[i].x, points[i].y, points[i].pressure, sink)
            }
            g.finish(sink)
            return out
        }
    }
}

/** Builds a spiral test stroke. */
fun sampleSpiralStroke(
    centerX: Float,
    centerY: Float,
    radius: Float,
    turns: Float,
    pointCount: Int,
    pressureFrom: Float = 1f,
    pressureTo: Float = 1f
): List<StrokePoint> {
    val out = ArrayList<StrokePoint>(pointCount)
    val n = pointCount.coerceAtLeast(2)
    for (i in 0 until n) {
        val t = i.toFloat() / (n - 1).toFloat()
        val angle = t * turns * Math.PI.toFloat() * 2f
        val p = pressureFrom + (pressureTo - pressureFrom) * t
        out.add(
            StrokePoint(
                centerX + kotlin.math.cos(angle) * radius * t.coerceAtLeast(0.05f),
                centerY + kotlin.math.sin(angle) * radius * t.coerceAtLeast(0.05f),
                p
            )
        )
    }
    return out
}
