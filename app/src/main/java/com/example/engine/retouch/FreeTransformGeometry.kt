package com.example.engine.retouch

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class TPoint(val x: Float, val y: Float)

/** Homografi dari persegi satuan ke empat sudut (urutan TL, TR, BR, BL), beserta inversnya. */
private class QuadHomography(private val m: DoubleArray) {
    fun apply(x: Float, y: Float): TPoint {
        val w = m[6] * x + m[7] * y + m[8]
        val safe = if (abs(w) < 1e-9) 1e-9 else w
        return TPoint(((m[0] * x + m[1] * y + m[2]) / safe).toFloat(), ((m[3] * x + m[4] * y + m[5]) / safe).toFloat())
    }

    /** Adjugate: cukup untuk homografi karena faktor skalanya saling menghapus. */
    fun inverse(): QuadHomography {
        val (a, b, c) = Triple(m[0], m[1], m[2])
        val (d, e, f) = Triple(m[3], m[4], m[5])
        val (g, h, i) = Triple(m[6], m[7], m[8])
        return QuadHomography(
            doubleArrayOf(
                e * i - f * h, c * h - b * i, b * f - c * e,
                f * g - d * i, a * i - c * g, c * d - a * f,
                d * h - e * g, b * g - a * h, a * e - b * d
            )
        )
    }

    companion object {
        fun unitSquareTo(q: List<TPoint>): QuadHomography {
            val (p0, p1, p2, p3) = q
            val dx1 = (p1.x - p2.x).toDouble()
            val dx2 = (p3.x - p2.x).toDouble()
            val dx3 = (p0.x - p1.x + p2.x - p3.x).toDouble()
            val dy1 = (p1.y - p2.y).toDouble()
            val dy2 = (p3.y - p2.y).toDouble()
            val dy3 = (p0.y - p1.y + p2.y - p3.y).toDouble()
            val den = dx1 * dy2 - dx2 * dy1
            val g = if (abs(den) < 1e-12) 0.0 else (dx3 * dy2 - dx2 * dy3) / den
            val h = if (abs(den) < 1e-12) 0.0 else (dx1 * dy3 - dx3 * dy1) / den
            return QuadHomography(
                doubleArrayOf(
                    p1.x - p0.x + g * p1.x, p3.x - p0.x + h * p3.x, p0.x.toDouble(),
                    p1.y - p0.y + g * p1.y, p3.y - p0.y + h * p3.y, p0.y.toDouble(),
                    g, h, 1.0
                )
            )
        }
    }
}

/**
 * Bentuk transformasi bebas. Tiga tahap digabung berurutan sehingga ganti mode tidak menghapus
 * hasil mode lain: jaring (mesh) -> distorsi empat sudut -> pindah/skala/putar.
 * Jaring dan sudut disimpan dalam koordinat satuan terhadap kotak isi layer.
 */
data class FreeTransformGeometry(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val scale: Float = 1f,
    val angleDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val quad: List<TPoint> = IdentityQuad,
    val perspective: Boolean = true,
    val divX: Int = 3,
    val divY: Int = 3,
    val mesh: List<TPoint> = gridPoints(3, 3),
    val smooth: Boolean = true
) {
    val centerX: Float get() = left + width / 2f
    val centerY: Float get() = top + height / 2f

    fun isIdentity(): Boolean {
        val grid = gridPoints(divX, divY)
        return moveX == 0f && moveY == 0f && scale == 1f && angleDeg == 0f && !flipH && !flipV &&
            quad == IdentityQuad && mesh.indices.all { abs(mesh[it].x - grid[it].x) < 1e-4f && abs(mesh[it].y - grid[it].y) < 1e-4f }
    }

    /** Titik jaring untuk posisi (u, v) pada isi asli. */
    fun meshAt(u: Float, v: Float): TPoint {
        val fx = u.coerceIn(0f, 1f) * divX
        val fy = v.coerceIn(0f, 1f) * divY
        val cx = fx.toInt().coerceAtMost(divX - 1)
        val cy = fy.toInt().coerceAtMost(divY - 1)
        val tx = fx - cx
        val ty = fy - cy
        if (!smooth) {
            return lerp(lerp(point(cx, cy), point(cx + 1, cy), tx), lerp(point(cx, cy + 1), point(cx + 1, cy + 1), tx), ty)
        }
        fun row(j: Int) = catmull(point(cx - 1, j), point(cx, j), point(cx + 1, j), point(cx + 2, j), tx)
        return catmull(row(cy - 1), row(cy), row(cy + 1), row(cy + 2), ty)
    }

    /** Titik kontrol (i, j); di luar tepi diekstrapolasi lurus agar kurva halus tetap tepat di identitas. */
    private fun point(i: Int, j: Int): TPoint {
        if (i < 0) return mirror(point(0, j), point(1, j))
        if (i > divX) return mirror(point(divX, j), point(divX - 1, j))
        if (j < 0) return mirror(point(i, 0), point(i, 1))
        if (j > divY) return mirror(point(i, divY), point(i, divY - 1))
        return mesh[j * (divX + 1) + i]
    }

    private fun quadMap(p: TPoint): TPoint =
        if (perspective) QuadHomography.unitSquareTo(quad).apply(p.x, p.y)
        else lerp(lerp(quad[0], quad[1], p.x), lerp(quad[3], quad[2], p.x), p.y)

    /** Koordinat satuan (setelah distorsi) menjadi piksel dokumen. */
    fun place(p: TPoint): TPoint {
        val x = (p.x - 0.5f) * width * scale * (if (flipH) -1f else 1f)
        val y = (p.y - 0.5f) * height * scale * (if (flipV) -1f else 1f)
        val rad = Math.toRadians(angleDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        return TPoint(centerX + moveX + x * c - y * s, centerY + moveY + x * s + y * c)
    }

    /** Kebalikan dari [place]. */
    fun unplace(doc: TPoint): TPoint {
        val rad = Math.toRadians(-angleDeg.toDouble())
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val dx = doc.x - centerX - moveX
        val dy = doc.y - centerY - moveY
        val x = (dx * c - dy * s) / (width * scale * (if (flipH) -1f else 1f))
        val y = (dx * s + dy * c) / (height * scale * (if (flipV) -1f else 1f))
        return TPoint(x + 0.5f, y + 0.5f)
    }

    /** Posisi akhir (piksel dokumen) untuk titik (u, v) pada isi asli. */
    fun map(u: Float, v: Float): TPoint = place(quadMap(meshAt(u, v)))

    fun cornerDoc(index: Int): TPoint = place(quad[index])

    fun meshDoc(index: Int): TPoint = place(quadMap(mesh[index]))

    /** Geser satu titik jaring ke posisi dokumen [doc]. */
    fun withMeshPoint(index: Int, doc: TPoint): FreeTransformGeometry {
        val q = unplace(doc)
        val local = if (perspective) {
            QuadHomography.unitSquareTo(quad).inverse().apply(q.x, q.y)
        } else {
            // Invers bilinear lewat iterasi Newton.
            var p = mesh[index]
            repeat(12) {
                val f = quadMap(p)
                val fx = quadMap(TPoint(p.x + 1e-3f, p.y))
                val fy = quadMap(TPoint(p.x, p.y + 1e-3f))
                val a = (fx.x - f.x) / 1e-3f
                val b = (fy.x - f.x) / 1e-3f
                val c = (fx.y - f.y) / 1e-3f
                val d = (fy.y - f.y) / 1e-3f
                val det = a * d - b * c
                if (abs(det) > 1e-6f) {
                    val ex = q.x - f.x
                    val ey = q.y - f.y
                    p = TPoint(p.x + (d * ex - b * ey) / det, p.y + (a * ey - c * ex) / det)
                }
            }
            p
        }
        return copy(mesh = mesh.mapIndexed { i, old -> if (i == index) local else old })
    }

    /** Ganti sudut tertentu; ditolak bila bentuknya jadi terlipat. */
    fun withCorners(changes: Map<Int, TPoint>): FreeTransformGeometry {
        val next = quad.mapIndexed { i, p -> changes[i] ?: p }
        return if (isConvex(next)) copy(quad = next) else this
    }

    /** Ubah jumlah divisi dengan tetap mengikuti bentuk yang sudah ada. */
    fun withDivisions(newX: Int, newY: Int): FreeTransformGeometry {
        val nx = newX.coerceIn(1, 8)
        val ny = newY.coerceIn(1, 8)
        val points = gridPoints(nx, ny).map { meshAt(it.x, it.y) }
        return copy(divX = nx, divY = ny, mesh = points)
    }

    fun reset(): FreeTransformGeometry = FreeTransformGeometry(
        left, top, width, height, perspective = perspective, divX = divX, divY = divY,
        mesh = gridPoints(divX, divY), smooth = smooth
    )

    /** Koordinat piksel dokumen untuk Canvas.drawBitmapMesh berukuran [steps] x [steps]. */
    fun vertices(steps: Int): FloatArray {
        val out = FloatArray((steps + 1) * (steps + 1) * 2)
        var k = 0
        for (j in 0..steps) for (i in 0..steps) {
            val p = map(i / steps.toFloat(), j / steps.toFloat())
            out[k++] = p.x
            out[k++] = p.y
        }
        return out
    }

    companion object {
        val IdentityQuad = listOf(TPoint(0f, 0f), TPoint(1f, 0f), TPoint(1f, 1f), TPoint(0f, 1f))

        fun gridPoints(dx: Int, dy: Int): List<TPoint> =
            (0..dy).flatMap { j -> (0..dx).map { i -> TPoint(i / dx.toFloat(), j / dy.toFloat()) } }

        fun isConvex(q: List<TPoint>): Boolean = (0 until 4).all { i ->
            val a = q[i]
            val b = q[(i + 1) % 4]
            val c = q[(i + 2) % 4]
            (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x) > 0.002f
        }

        private fun lerp(a: TPoint, b: TPoint, t: Float) = TPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)

        private fun mirror(edge: TPoint, inner: TPoint) = TPoint(2 * edge.x - inner.x, 2 * edge.y - inner.y)

        private fun catmull(p0: TPoint, p1: TPoint, p2: TPoint, p3: TPoint, t: Float): TPoint {
            fun f(a: Float, b: Float, c: Float, d: Float) =
                0.5f * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)
            return TPoint(f(p0.x, p1.x, p2.x, p3.x), f(p0.y, p1.y, p2.y, p3.y))
        }
    }
}
