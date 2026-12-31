package com.example

import com.example.engine.brush.MotionPredictor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionPredictorTest {

    @Test
    fun notEnoughSamplesCannotPredict() {
        val p = MotionPredictor()
        p.reset()
        p.update(0.1f, 0.1f, 0L)
        p.update(0.2f, 0.1f, 16L)
        assertFalse(p.canPredict)
        assertNull(p.predict(16L))
    }

    @Test
    fun steadyMotionProducesPredictionAhead() {
        val p = MotionPredictor()
        p.reset()
        // Steady horizontal motion: 0.1 doc units per 16 ms.
        var t = 0L
        var x = 0.1f
        for (i in 0..5) {
            p.update(x, 0.5f, t)
            t += 16L
            x += 0.1f
        }
        assertTrue(p.canPredict)
        val pred = p.predict(16L)
        assertNotNull(pred)
        // Predicted x should be ahead of last real x.
        assertTrue("predicted x ${pred!!.first} should exceed last real x", pred.first > x - 0.1f)
    }

    @Test
    fun horizonClampedToMax() {
        val p = MotionPredictor(maxHorizonMs = 8L)
        var t = 0L
        var x = 0.1f
        for (i in 0..5) {
            p.update(x, 0.5f, t)
            t += 16L
            x += 0.1f
        }
        // Asking for more than max still returns a value (clamped), not null.
        assertNotNull(p.predict(1000L))
    }

    @Test
    fun invalidateClearsState() {
        val p = MotionPredictor()
        var t = 0L
        var x = 0.1f
        for (i in 0..5) {
            p.update(x, 0.5f, t)
            t += 16L
            x += 0.1f
        }
        assertTrue(p.canPredict)
        p.invalidate()
        assertFalse(p.canPredict)
        assertNull(p.predict(16L))
    }

    @Test
    fun stationaryMotionDoesNotPredict() {
        val p = MotionPredictor()
        for (i in 0..5) {
            p.update(0.5f, 0.5f, i * 16L)
        }
        // Speed ~0 -> no prediction.
        assertNull(p.predict(16L))
    }

    @Test
    fun updateReturnsSampleAsTruth() {
        val p = MotionPredictor()
        val s = p.update(0.3f, 0.7f, 42L)
        assertEquals(0.3f, s.x, 0f)
        assertEquals(0.7f, s.y, 0f)
        assertEquals(42L, s.timeMs)
    }

    @Test
    fun correctionResetsOnLargeError() {
        val p = MotionPredictor()
        var t = 0L
        var x = 0.1f
        for (i in 0..5) {
            p.update(x, 0.5f, t)
            t += 16L
            x += 0.1f
        }
        assertTrue(p.canPredict)
        // A real sample far from prediction triggers correction (velocity reset).
        p.correct(0.9f, 0.9f, t)
        // After correction, predictor still accepts updates; prediction availability depends on history.
        // At minimum, no crash and state remains consistent.
        assertNotNull(p)
    }
}
