package com.example

import com.example.engine.brush.StrokeGeometry
import com.example.engine.brush.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Pure JVM tests for the new Catmull-Rom stroke geometry.
 */
class StrokeGeometryTest {

    private fun maxGap(stamps: List<StrokePoint>): Float {
        var max = 0f
        for (i in 1 until stamps.size) {
            val d = hypot((stamps[i].x - stamps[i - 1].x).toDouble(), (stamps[i].y - stamps[i - 1].y).toDouble()).toFloat()
            if (d > max) max = d
        }
        return max
    }

    @Test
    fun slowStrokeHasConsistentSpacing() {
        val raw = (0..200).map { StrokePoint(10f + it * 0.25f, 50f) } // 50 px total, slow tiny steps
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        assertTrue("expected many stamps, got ${stamps.size}", stamps.size in 20..35)
        assertEquals(10f, stamps.first().x, 0.01f)
        assertEquals(60f, stamps.last().x, 0.05f)
        for (i in 1 until stamps.size - 1) {
            val d = hypot((stamps[i].x - stamps[i - 1].x).toDouble(), (stamps[i].y - stamps[i - 1].y).toDouble()).toFloat()
            assertEquals("stamp spacing at $i", 2f, d, 0.15f)
        }
    }

    @Test
    fun veryFastStrokeHasNoGapsOrMissingPoints() {
        val raw = listOf(StrokePoint(0f, 100f), StrokePoint(500f, 100f))
        val stamps = StrokeGeometry.sample(raw, spacingPx = 3f)
        assertTrue("fast jump must be fully sampled, got ${stamps.size}", stamps.size >= 160)
        assertTrue("no gap larger than spacing, got ${maxGap(stamps)}", maxGap(stamps) <= 3.05f)
        assertEquals(0f, stamps.first().x, 0.01f)
        assertEquals(500f, stamps.last().x, 0.5f)
    }

    @Test
    fun fastSparseInputStillInterpolatesSmoothCurve() {
        // Fast drawing gives few far-apart points; spline must fill the whole path.
        val raw = listOf(
            StrokePoint(0f, 0f),
            StrokePoint(120f, 80f),
            StrokePoint(260f, 10f),
            StrokePoint(420f, 140f)
        )
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2.5f)
        assertTrue(stamps.size > 150)
        assertTrue("gap ${maxGap(stamps)}", maxGap(stamps) <= 2.6f)
        // Catmull-Rom curve must not overshoot wildly outside control bounds.
        assertTrue(stamps.all { it.x in -2f..422f && it.y in -2f..142f })
    }

    @Test
    fun diagonalStrokeIsStraightAndContinuous() {
        val raw = (0..80).map { StrokePoint(it * 4f, it * 4f) }
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        assertTrue(stamps.size > 200)
        for (s in stamps) {
            assertEquals("diagonal points stay on y=x", s.x, s.y, 0.05f)
        }
        assertTrue(maxGap(stamps) <= 2.05f)
    }

    @Test
    fun circularMotionProducesSmoothClosedCurve() {
        val raw = (0..180).map { i ->
            val a = i / 180f * Math.PI.toFloat() * 2f
            StrokePoint(300f + kotlin.math.cos(a) * 100f, 300f + sin(a) * 100f)
        }
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        assertTrue(stamps.size > 300)
        assertTrue("circle gap ${maxGap(stamps)}", maxGap(stamps) <= 2.1f)
        // Every stamp stays near the circle radius (no loops or wild spline overshoot).
        for (s in stamps) {
            val r = hypot((s.x - 300f).toDouble(), (s.y - 300f).toDouble()).toFloat()
            assertTrue("radius $r at (${s.x},${s.y})", r in 96f..103f)
        }
    }

    @Test
    fun shortStrokeKeepsStartEndAndDab() {
        val single = StrokeGeometry.sample(listOf(StrokePoint(50f, 50f)), spacingPx = 3f)
        assertEquals(1, single.size)
        assertEquals(50f, single[0].x, 0.01f)

        val pair = StrokeGeometry.sample(listOf(StrokePoint(10f, 10f), StrokePoint(30f, 10f)), spacingPx = 4f)
        assertEquals(10f, pair.first().x, 0.01f)
        assertEquals(30f, pair.last().x, 0.01f)
        assertTrue(maxGap(pair) <= 4.1f)
    }

    @Test
    fun duplicateSamplesDoNotCreateStampsOrNaN() {
        val raw = ArrayList<StrokePoint>()
        for (i in 0..200) {
            val p = StrokePoint(20f + i * 0.5f, 20f)
            raw.add(p)
            raw.add(p)
            raw.add(p)
        }
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        assertTrue(stamps.size in 40..60)
        assertTrue(stamps.none { it.x.isNaN() || it.y.isNaN() || it.pressure.isNaN() })
        assertTrue(maxGap(stamps) <= 2.1f)
    }

    @Test
    fun pressureIsInterpolatedAlongStroke() {
        val raw = listOf(
            StrokePoint(0f, 0f, 0.2f),
            StrokePoint(100f, 0f, 0.5f),
            StrokePoint(200f, 0f, 1.0f)
        )
        val stamps = StrokeGeometry.sample(raw, spacingPx = 3f)
        assertEquals(0.2f, stamps.first().pressure, 0.02f)
        assertEquals(1.0f, stamps.last().pressure, 0.02f)
        for (i in 1 until stamps.size) {
            assertTrue("pressure must not oscillate at $i", stamps[i].pressure >= stamps[i - 1].pressure - 0.02f)
        }
        assertTrue(stamps.any { it.pressure in 0.3f..0.45f })
        assertTrue(stamps.any { it.pressure in 0.7f..0.9f })
    }

    @Test
    fun slowSlowInputDoesNotPileUpExcessiveStamps() {
        // 2000 raw events moving 100 px: stamps must stay near length / spacing, not events count.
        val raw = (0 until 2000).map { StrokePoint(0f + it * 0.05f, 10f) }
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        assertTrue("expected about 50 stamps, got ${stamps.size}", stamps.size in 48..55)
    }

    @Test
    fun longStrokeAndRepeatedUseAreStable() {
        val raw = com.example.engine.brush.sampleSpiralStroke(400f, 400f, 180f, 8f, 4000, 0.3f, 1f)
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        assertTrue(stamps.size > 2000)
        assertTrue(maxGap(stamps) <= 2.15f)
        assertTrue(stamps.all { it.x in 150f..650f && it.y in 150f..650f })
        assertTrue(stamps.all { it.pressure in 0.29f..1.01f })
        // No stamp explosion for 4000 input points.
        assertTrue("stamp count ${stamps.size}", stamps.size < 6000)
    }
}
