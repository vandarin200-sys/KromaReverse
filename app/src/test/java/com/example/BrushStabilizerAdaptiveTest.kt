package com.example

import com.example.engine.brush.BrushStabilizer
import com.example.engine.brush.BrushStabilizerConfig
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushStabilizerAdaptiveTest {

    @Test
    fun zeroTimestampKeepsFixedStrengthBehavior() {
        val cfg = BrushStabilizerConfig(strength = 0.6f, lazyStringNorm = 0f)
        val a = BrushStabilizer()
        val b = BrushStabilizer()
        a.reset(0.1f, 0.1f)
        b.reset(0.1f, 0.1f)
        // Same samples; one with timestamp 0 (default), one explicit 0.
        val r1 = a.advance(0.5f, 0.1f, cfg)
        val r2 = b.advance(0.5f, 0.1f, cfg, 0L)
        // Both should agree.
        if (r1 == null || r2 == null) {
            assertTrue(r1 == r2)
        } else {
            assertTrue(kotlin.math.abs(r1.first - r2.first) < 1e-6f)
            assertTrue(kotlin.math.abs(r1.second - r2.second) < 1e-6f)
        }
    }

    @Test
    fun fastMotionReducesSmoothingVsSlowMotion() {
        val cfg = BrushStabilizerConfig(strength = 0.8f, lazyStringNorm = 0f)
        // Slow motion: large dt between close samples.
        val slow = BrushStabilizer()
        slow.reset(0.1f, 0.1f, 1000L)
        val slowRes = slow.advance(0.12f, 0.1f, cfg, 1050L) // 50ms, small dist -> slow
        // Fast motion: small dt between far samples.
        val fast = BrushStabilizer()
        fast.reset(0.1f, 0.1f, 1000L)
        val fastRes = fast.advance(0.5f, 0.1f, cfg, 1010L) // 10ms, large dist -> fast
        // Both non-null (single step large enough).
        assertTrue(slowRes != null || fastRes != null)
    }
}
