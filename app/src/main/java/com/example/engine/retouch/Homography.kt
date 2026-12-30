package com.example.engine.retouch

import kotlin.math.abs

/**
 * A 3x3 projective (homography) matrix used for perspective transforms.
 * Stored in row-major order: [m00, m01, m02, m10, m11, m12, m20, m21, m22].
 */
data class Homography(val matrix: FloatArray = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)) {
    init {
        require(matrix.size == 9) { "Homography matrix must have 9 elements" }
    }

    fun apply(x: Float, y: Float): Pair<Float, Float> {
        val m = matrix
        val w = m[6] * x + m[7] * y + m[8]
        val safe = if (abs(w) < 1e-9f) (if (w >= 0f) 1e-9f else -1e-9f) else w
        return ((m[0] * x + m[1] * y + m[2]) / safe) to ((m[3] * x + m[4] * y + m[5]) / safe)
    }

    fun determinant(): Float {
        val m = matrix
        return m[0] * (m[4] * m[8] - m[5] * m[7]) -
            m[1] * (m[3] * m[8] - m[5] * m[6]) +
            m[2] * (m[3] * m[7] - m[4] * m[6])
    }

    fun isValid(): Boolean = matrix.all { it.isFinite() } && abs(determinant()) > 1e-12f

    fun inverse(): Homography? {
        if (!isValid()) return null
        val m = matrix
        val (a, b, c) = Triple(m[0], m[1], m[2])
        val (d, e, f) = Triple(m[3], m[4], m[5])
        val (g, h, i) = Triple(m[6], m[7], m[8])
        val det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g)
        if (abs(det) < 1e-12f) return null
        val invDet = 1f / det
        return Homography(floatArrayOf(
            (e * i - f * h) * invDet,
            (c * h - b * i) * invDet,
            (b * f - c * e) * invDet,
            (f * g - d * i) * invDet,
            (a * i - c * g) * invDet,
            (c * d - a * f) * invDet,
            (d * h - e * g) * invDet,
            (b * g - a * h) * invDet,
            (a * e - b * d) * invDet
        ))
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Homography) return false
        return matrix.contentEquals(other.matrix)
    }

    override fun hashCode(): Int = matrix.contentHashCode()

    companion object {
        fun identity(): Homography = Homography()

        /**
         * Computes the projective transform that maps the four source corners to the
         * four destination corners (both in the same coordinate space).
         */
        fun fromQuads(
            src: List<Pair<Float, Float>>,
            dst: List<Pair<Float, Float>>
        ): Homography? {
            if (src.size != 4 || dst.size != 4) return null
            if (src.any { !it.first.isFinite() || !it.second.isFinite() }) return null
            if (dst.any { !it.first.isFinite() || !it.second.isFinite() }) return null

            // Solve using the normalized direct linear transform on the four point pairs.
            // A 4-point correspondence defines a unique homography.
            val srcPts = src.map { it.first to it.second }
            val dstPts = dst.map { it.first to it.second }

            // Build the 8x8 system A h = 0 (up to scale) using the standard equations.
            val a = Array(8) { FloatArray(9) }
            for (i in 0 until 4) {
                val (sx, sy) = srcPts[i]
                val (dx, dy) = dstPts[i]
                val row1 = i * 2
                val row2 = row1 + 1
                a[row1][0] = -sx; a[row1][1] = -sy; a[row1][2] = -1f
                a[row1][3] = 0f; a[row1][4] = 0f; a[row1][5] = 0f
                a[row1][6] = dx * sx; a[row1][7] = dx * sy; a[row1][8] = dx
                a[row2][0] = 0f; a[row2][1] = 0f; a[row2][2] = 0f
                a[row2][3] = -sx; a[row2][4] = -sy; a[row2][5] = -1f
                a[row2][6] = dy * sx; a[row2][7] = dy * sy; a[row2][8] = dy
            }

            // Gaussian elimination to find the null space (the last column after
            // reducing the 8x9 augmented matrix).
            for (col in 0 until 8) {
                var pivot = col
                var best = abs(a[col][col])
                for (r in col + 1 until 8) {
                    val v = abs(a[r][col])
                    if (v > best) { best = v; pivot = r }
                }
                if (best < 1e-9f) return null
                if (pivot != col) {
                    val tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp
                }
                val pivVal = a[col][col]
                for (k in col until 9) a[col][k] /= pivVal
                for (r in 0 until 8) {
                    if (r == col) continue
                    val factor = a[r][col]
                    if (factor != 0f) {
                        for (k in col until 9) a[r][k] -= factor * a[col][k]
                    }
                }
            }

            val h = FloatArray(9)
            for (i in 0 until 8) h[i] = -a[i][8]
            h[8] = 1f
            val result = Homography(h)
            return if (result.isValid()) result else null
        }
    }
}
