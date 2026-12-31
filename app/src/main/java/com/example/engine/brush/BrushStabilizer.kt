package com.example.engine.brush

import kotlin.math.hypot
import kotlin.math.min

/**
 * Persisted configuration for Brush Stabilizer (smoothing + lazy string) and Force Fade tapering.
 */
data class BrushStabilizerConfig(
    val strength: Float = 0f,           // 0f..1f exponential smoothing strength
    val lazyStringNorm: Float = 0f,     // 0f..1f virtual string radius (mapped to doc-normalized dist)
    val forceFadeEnabled: Boolean = false,
    val forceFadeLength: Float = 0.35f  // 0.05f..1f length of start/end taper
) {
    val isSmoothingActive: Boolean get() = strength > 0.01f || lazyStringNorm > 0.01f
}

/**
 * Pure-Kotlin brush stabilizer supporting:
 * 1. Exponential moving-average smoothing (anti-jitter)
 * 2. Virtual "lazy string" lag radius (pen stays anchored until pointer pulls past string length)
 * 3. Force Fade width/opacity taper factor along normalized stroke distance
 */
class BrushStabilizer {

    private var anchorX = 0f
    private var anchorY = 0f
    private var hasAnchor = false
    private var traveledDist = 0f
    private var lastTimestampMs = 0L
    private var lastRawX = 0f
    private var lastRawY = 0f
    private var hasLastRaw = false

    fun reset(startX: Float, startY: Float, timestampMs: Long = 0L) {
        anchorX = startX
        anchorY = startY
        hasAnchor = true
        traveledDist = 0f
        lastTimestampMs = if (timestampMs > 0L) timestampMs else 0L
        lastRawX = startX
        lastRawY = startY
        hasLastRaw = true
    }

    fun clear() {
        hasAnchor = false
        traveledDist = 0f
        lastTimestampMs = 0L
        hasLastRaw = false
    }

    val currentTraveledNorm: Float get() = traveledDist

    /**
     * Advances the stabilizer toward [rawX], [rawY] in normalized [0..1] document coordinates.
     * Returns the stabilized point, or `null` if the pointer is still inside the lazy-string deadzone.
     */
    /**
     * Advances the stabilizer toward [rawX], [rawY] in normalized [0..1] document coordinates.
     * [timestampMs] (epoch millis, 0 = unknown) enables velocity-aware adaptive smoothing:
     * faster motion reduces smoothing so the stroke keeps up with the pen, slower motion keeps
     * the configured smoothing for clean lines. When 0, behavior matches the fixed-strength path.
     */
    fun advance(
        rawX: Float,
        rawY: Float,
        config: BrushStabilizerConfig,
        timestampMs: Long = 0L
    ): Pair<Float, Float>? {
        if (!hasAnchor) {
            reset(rawX, rawY)
            if (timestampMs > 0L) lastTimestampMs = timestampMs
            return rawX to rawY
        }

        // Adaptive smoothing: scale strength down for fast motion.
        val adaptiveStrength = computeAdaptiveStrength(config, rawX, rawY, timestampMs)

        if (com.example.engine.core.NativeRustCore.isLoaded) {
            val res = com.example.engine.core.NativeRustCore.advanceStabilizer(
                anchorX, anchorY, traveledDist, rawX, rawY, adaptiveStrength, config.lazyStringNorm
            )
            if (res == null) {
                // Rust returned null (lazy-string deadzone or tiny step): keep timing in sync.
                updateTiming(rawX, rawY, timestampMs)
                return null
            }
            if (res.size >= 3) {
                anchorX = res[0]
                anchorY = res[1]
                traveledDist = res[2]
                updateTiming(rawX, rawY, timestampMs)
                return anchorX to anchorY
            }
        }

        val dx = rawX - anchorX
        val dy = rawY - anchorY
        val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()

        // Lazy string deadzone: wait until pointer pulls beyond virtual string radius
        val maxStringRadius = config.lazyStringNorm.coerceIn(0f, 1f) * 0.09f
        var targetX = rawX
        var targetY = rawY

        if (maxStringRadius > 0.0005f) {
            if (dist <= maxStringRadius) {
                updateTiming(rawX, rawY, timestampMs)
                return null
            }
            val pull = (dist - maxStringRadius) / dist
            targetX = anchorX + dx * pull
            targetY = anchorY + dy * pull
        }

        // Exponential smoothing (strength=0 -> immediate follow, strength=1 -> heavy silky lag)
        val s = adaptiveStrength.coerceIn(0f, 0.96f)
        val alpha = (1f - s * 0.88f).coerceIn(0.10f, 1f)
        val nextX = anchorX + (targetX - anchorX) * alpha
        val nextY = anchorY + (targetY - anchorY) * alpha

        val step = hypot((nextX - anchorX).toDouble(), (nextY - anchorY).toDouble()).toFloat()
        if (step < 0.00025f) {
            updateTiming(rawX, rawY, timestampMs)
            return null
        }

        traveledDist += step
        anchorX = nextX
        anchorY = nextY
        updateTiming(rawX, rawY, timestampMs)
        return nextX to nextY
    }

    /** Scales smoothing strength down for fast motion when timestamps are available. */
    private fun computeAdaptiveStrength(
        config: BrushStabilizerConfig,
        rawX: Float,
        rawY: Float,
        timestampMs: Long
    ): Float {
        if (timestampMs <= 0L || lastTimestampMs <= 0L) return config.strength
        val dtMs = timestampMs - lastTimestampMs
        if (dtMs <= 0L) return config.strength
        val dx = (rawX - lastRawX)
        val dy = (rawY - lastRawY)
        val distNorm = hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val speedNormPerSec = distNorm / (dtMs / 1000f)
        // 0..1 speed factor: 0 at rest, ~1 at 5+ norm units/sec.
        val speedFactor = (speedNormPerSec / 5f).coerceIn(0f, 1f)
        // Faster motion -> up to 50% less smoothing strength.
        return (config.strength * (1f - speedFactor * 0.5f)).coerceIn(0f, 0.96f)
    }

    private fun updateTiming(rawX: Float, rawY: Float, timestampMs: Long) {
        if (timestampMs > 0L) lastTimestampMs = timestampMs
        lastRawX = rawX
        lastRawY = rawY
        hasLastRaw = true
    }

    companion object {
        /**
         * Returns a width/opacity multiplier in [0.18..1.0] for Force Fade start taper.
         */
        fun startFadeFactor(traveledNorm: Float, config: BrushStabilizerConfig): Float {
            com.example.engine.core.NativeRustCore.startFadeFactor(
                traveledNorm, config.forceFadeEnabled, config.forceFadeLength
            )?.let { return it }
            if (!config.forceFadeEnabled) return 1f
            val ramp = (config.forceFadeLength.coerceIn(0.05f, 1f) * 0.14f).coerceAtLeast(0.008f)
            val t = (traveledNorm / ramp).coerceIn(0f, 1f)
            // Smoothstep curve for graceful calligraphic lead-in
            val smooth = t * t * (3f - 2f * t)
            return 0.18f + 0.82f * smooth
        }

        /**
         * Returns a width/opacity multiplier in [0.18..1.0] for symmetric Force Fade along [0..1] progress.
         */
        fun symmetricFadeFactor(progress01: Float, fadeLength: Float): Float {
            com.example.engine.core.NativeRustCore.symmetricFadeFactor(progress01, fadeLength)
                ?.let { return it }
            val edge = (fadeLength.coerceIn(0.05f, 0.5f) * 0.5f).coerceAtLeast(0.01f)
            val p = progress01.coerceIn(0f, 1f)
            val d = min(p, 1f - p)
            val t = (d / edge).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            return 0.18f + 0.82f * smooth
        }
    }
}
