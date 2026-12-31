package com.example.engine.brush

/**
 * Short-horizon motion predictor for the brush engine.
 *
 * PURPOSE
 * -------
 * Reduce the visual gap between the physical pointer position and the stroke that is
 * currently on screen, WITHOUT changing the committed result. Prediction is only ever
 * used for temporary preview; actual pointer samples are always the source of truth.
 *
 * CONTRACT (must be honored by every caller)
 * -----------------------------------------
 * 1. Predicted points are NEVER committed to a layer.
 * 2. When a real sample arrives, call [update] with it; the predictor corrects its
 *    internal velocity/acceleration and the caller re-renders from the real sample.
 * 3. Call [invalidate] on ACTION_UP / ACTION_CANCEL / multitouch / stroke abort so no
 *    stale prediction survives into the next stroke.
 * 4. Prediction horizon is clamped to [MAX_HORIZON_MS] to prevent overshoot.
 *
 * Design notes
 * ------------
 * - Timestamps are in milliseconds (monotonic-ish; caller should pass event time).
 * - Velocity is an EMA of recent deltas, acceleration is an EMA of velocity deltas.
 * - A minimum of [MIN_SAMPLES] real samples is required before prediction is allowed,
 *   so the very first points of a stroke are never extrapolated.
 * - Prediction is disabled when the pointer is effectively stationary or when the
 *   estimated speed is implausibly high (likely a teleport / palm rejection).
 */
class MotionPredictor(
    private val maxHorizonMs: Long = MAX_HORIZON_MS,
    private val velocitySmoothing: Float = 0.6f,
    private val accelerationSmoothing: Float = 0.4f
) {

    data class Sample(val x: Float, val y: Float, val timeMs: Long)

    private val history = ArrayDeque<Sample>(HISTORY_CAPACITY)
    private var vx = 0f // pixels (doc-normalized units) per ms
    private var vy = 0f
    private var ax = 0f
    private var ay = 0f
    private var lastSample: Sample? = null
    private var invalidated = false

    /** Clears all state. Call at stroke start before the first [update]. */
    fun reset() {
        history.clear()
        vx = 0f; vy = 0f; ax = 0f; ay = 0f
        lastSample = null
        invalidated = false
    }

    /**
     * Feed one real pointer sample. Returns the (possibly unchanged) sample position
     * so callers can treat this as the single source of truth.
     */
    fun update(x: Float, y: Float, timeMs: Long): Sample {
        val s = Sample(x, y, timeMs)
        val prev = lastSample
        if (prev != null && timeMs > prev.timeMs) {
            val dt = (timeMs - prev.timeMs).coerceAtLeast(1L).toFloat()
            val instVx = (x - prev.x) / dt
            val instVy = (y - prev.y) / dt
            // Reject implausible jumps (teleport / palm) by skipping velocity update.
            val speed = kotlin.math.hypot(instVx.toDouble(), instVy.toDouble()).toFloat()
            if (speed <= MAX_SPEED_PER_MS) {
                val instAx = (instVx - vx) / dt
                val instAy = (instVy - vy) / dt
                vx = vx * (1f - velocitySmoothing) + instVx * velocitySmoothing
                vy = vy * (1f - velocitySmoothing) + instVy * velocitySmoothing
                ax = ax * (1f - accelerationSmoothing) + instAx * accelerationSmoothing
                ay = ay * (1f - accelerationSmoothing) + instAy * accelerationSmoothing
            }
        }
        if (history.size >= HISTORY_CAPACITY) history.removeFirst()
        history.addLast(s)
        lastSample = s
        invalidated = false
        return s
    }

    /**
     * Returns a predicted position [horizonMs] ahead of the last real sample, or null
     * when prediction is not allowed (not enough history, invalidated, stationary).
     */
    fun predict(horizonMs: Long): Pair<Float, Float>? {
        if (invalidated) return null
        if (history.size < MIN_SAMPLES) return null
        val last = lastSample ?: return null
        val h = horizonMs.coerceIn(0L, maxHorizonMs).toFloat()
        if (h <= 0f) return null
        val speed = kotlin.math.hypot(vx.toDouble(), vy.toDouble()).toFloat()
        if (speed < MIN_SPEED_PER_MS) return null
        if (speed > MAX_SPEED_PER_MS) return null
        // Prefer Rust core when available (Phase 4), fall back to Kotlin math.
        com.example.engine.core.NativeRustCore.predictMotion(
            last.x, last.y, vx, vy, ax, ay,
            history.size, invalidated, horizonMs.coerceIn(0L, maxHorizonMs), maxHorizonMs
        )?.let { return it }
        // Clamp acceleration contribution to avoid runaway overshoot.
        val px = last.x + vx * h + 0.5f * ax.coerceIn(-MAX_ACCEL, MAX_ACCEL) * h * h
        val py = last.y + vy * h + 0.5f * ay.coerceIn(-MAX_ACCEL, MAX_ACCEL) * h * h
        return px to py
    }

    /**
     * Corrects internal state against a real (possibly late) sample. Call when a real
     * sample arrives that disagrees with a previously predicted point: resets velocity
     * if the error exceeds [CORRECTION_THRESHOLD].
     */
    fun correct(actualX: Float, actualY: Float, timeMs: Long) {
        val last = lastSample ?: return
        if (timeMs < last.timeMs) return // out of order; ignore
        val err = kotlin.math.hypot((actualX - last.x).toDouble(), (actualY - last.y).toDouble()).toFloat()
        if (err > CORRECTION_THRESHOLD) {
            // Hard reset: a prediction was wrong; drop momentum to avoid ghosting.
            vx = 0f; vy = 0f; ax = 0f; ay = 0f
        }
        update(actualX, actualY, timeMs)
    }

    /** Invalidates any in-flight prediction. Call on stroke end / cancel / multitouch. */
    fun invalidate() {
        invalidated = true
        history.clear()
        lastSample = null
        vx = 0f; vy = 0f; ax = 0f; ay = 0f
    }

    /** True when the predictor currently has enough state to predict. */
    val canPredict: Boolean get() =
        !invalidated && history.size >= MIN_SAMPLES && lastSample != null

    companion object {
        const val MAX_HORIZON_MS = 16L
        const val HISTORY_CAPACITY = 8
        const val MIN_SAMPLES = 3
        const val MIN_SPEED_PER_MS = 1e-5f
        const val MAX_SPEED_PER_MS = 5f // doc-normalized units per ms (very fast but plausible)
        const val MAX_ACCEL = 0.5f
        const val CORRECTION_THRESHOLD = 0.05f // doc-normalized
    }
}
