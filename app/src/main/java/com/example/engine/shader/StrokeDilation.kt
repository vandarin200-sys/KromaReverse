package com.example.engine.shader

import kotlin.math.sqrt

/**
 * Pelebaran siluet yang benar-benar bulat untuk efek Stroke, memakai transformasi jarak Euclidean
 * (Felzenszwalb & Huttenlocher). Tepi parsial (anti-alias) ikut dihitung sehingga hasilnya halus.
 */
object StrokeDilation {
    private const val FAR = 1e12

    fun dilate(alpha: ByteArray, width: Int, height: Int, radius: Float): ByteArray {
        val grid = DoubleArray(width * height) { i ->
            val a = alpha[i].toInt() and 0xFF
            if (a == 0) FAR else (1.0 - a / 255.0).let { it * it }
        }
        val size = maxOf(width, height)
        val f = DoubleArray(size)
        val d = DoubleArray(size)
        val v = IntArray(size)
        val z = DoubleArray(size + 1)

        fun pass(start: Int, step: Int, n: Int) {
            for (q in 0 until n) f[q] = grid[start + q * step]
            var k = 0
            v[0] = 0
            z[0] = -FAR
            z[1] = FAR
            for (q in 1 until n) {
                var s = ((f[q] + q.toDouble() * q) - (f[v[k]] + v[k].toDouble() * v[k])) / (2.0 * q - 2.0 * v[k])
                while (k > 0 && s <= z[k]) {
                    k--
                    s = ((f[q] + q.toDouble() * q) - (f[v[k]] + v[k].toDouble() * v[k])) / (2.0 * q - 2.0 * v[k])
                }
                k++
                v[k] = q
                z[k] = s
                z[k + 1] = FAR
            }
            k = 0
            for (q in 0 until n) {
                while (z[k + 1] < q) k++
                val dx = (q - v[k]).toDouble()
                d[q] = dx * dx + f[v[k]]
            }
            for (q in 0 until n) grid[start + q * step] = d[q]
        }

        for (x in 0 until width) pass(x, width, height)
        for (y in 0 until height) pass(y * width, 1, width)

        return ByteArray(width * height) { i ->
            val coverage = (radius + 1.0 - sqrt(grid[i])).coerceIn(0.0, 1.0)
            (coverage * 255.0 + 0.5).toInt().toByte()
        }
    }
}
