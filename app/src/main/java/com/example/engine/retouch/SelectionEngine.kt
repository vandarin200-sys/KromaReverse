package com.example.engine.retouch

import com.example.engine.model.CanvasSelection
import com.example.engine.model.SelectionShape
import kotlin.math.abs

/**
 * Pure-Kotlin selection geometry evaluator supporting Rect, Ellipse, Lasso polygon,
 * Select All, Invert, Expand, and Contract. Safe to call on JVM unit tests and Android runtime.
 */
object SelectionEngine {

    private class PolygonCache(
        val poly: List<Pair<Float, Float>>,
        val flat: FloatArray,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    )

    @Volatile
    private var polygonCache: PolygonCache? = null

    private fun cachedPolygon(poly: List<Pair<Float, Float>>): PolygonCache {
        val c = polygonCache
        if (c != null && c.poly === poly && c.flat.size == poly.size * 2) return c
        val flat = FloatArray(poly.size * 2)
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        for (i in poly.indices) {
            val x = poly[i].first
            val y = poly[i].second
            flat[i * 2] = x
            flat[i * 2 + 1] = y
            if (x < minX) minX = x
            if (x > maxX) maxX = x
            if (y < minY) minY = y
            if (y > maxY) maxY = y
        }
        val nc = PolygonCache(poly, flat, minX, minY, maxX, maxY)
        polygonCache = nc
        return nc
    }

    /** Squared point-to-polygon-boundary distance in document pixels. */
    private fun distanceToPolygonSq(px: Float, py: Float, c: PolygonCache, dw: Float, dh: Float): Float {
        var best = Float.POSITIVE_INFINITY
        val n = c.flat.size / 2
        if (n < 2) return best
        var j = n - 1
        for (i in 0 until n) {
            val ax = c.flat[i * 2] * dw
            val ay = c.flat[i * 2 + 1] * dh
            val bx = c.flat[j * 2] * dw
            val by = c.flat[j * 2 + 1] * dh
            val dx = bx - ax
            val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 1e-6f) (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f) else 0f
            val ex = px - (ax + t * dx)
            val ey = py - (ay + t * dy)
            val dSq = ex * ex + ey * ey
            if (dSq < best) best = dSq
            j = i
        }
        return best
    }

    /** Ramer-Douglas-Peucker simplification of a closed polygon, in document pixel space. */
    fun simplifyPolygon(
        poly: List<Pair<Float, Float>>,
        docWidth: Int,
        docHeight: Int,
        tolerancePx: Float = 1.5f
    ): List<Pair<Float, Float>> {
        if (poly.size <= 4) return poly
        val dw = docWidth.coerceAtLeast(1).toFloat()
        val dh = docHeight.coerceAtLeast(1).toFloat()
        val tolSq = tolerancePx * tolerancePx
        // Treat as open polyline with the first point repeated at the end to keep the loop closed.
        val pts = poly + poly.first()
        val keep = BooleanArray(pts.size)
        keep[0] = true
        keep[pts.size - 1] = true

        fun px(i: Int) = pts[i].first * dw
        fun py(i: Int) = pts[i].second * dh

        fun segDistSq(i: Int, a: Int, b: Int): Float {
            val ax = px(a); val ay = py(a)
            val bx = px(b); val by = py(b)
            val qx = px(i); val qy = py(i)
            val dx = bx - ax; val dy = by - ay
            val lenSq = dx * dx + dy * dy
            val t = if (lenSq > 1e-6f) (((qx - ax) * dx + (qy - ay) * dy) / lenSq).coerceIn(0f, 1f) else 0f
            val ex = qx - (ax + t * dx)
            val ey = qy - (ay + t * dy)
            return ex * ex + ey * ey
        }

        val stack = ArrayDeque<Pair<Int, Int>>()
        stack.addLast(0 to pts.size - 1)
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            if (b <= a + 1) continue
            var maxDist = -1f
            var maxIdx = -1
            for (i in a + 1 until b) {
                val d = segDistSq(i, a, b)
                if (d > maxDist) { maxDist = d; maxIdx = i }
            }
            if (maxDist > tolSq && maxIdx > a) {
                keep[maxIdx] = true
                stack.addLast(a to maxIdx)
                stack.addLast(maxIdx to b)
            }
        }
        val out = ArrayList<Pair<Float, Float>>(poly.size)
        for (i in 0 until pts.size - 1) {
            if (keep[i]) out.add(pts[i])
        }
        return if (out.size >= 3) out else poly
    }

    /**
     * Returns true if normalized document coordinate (nx, ny) is inside the active selection.
     * If [selection] is null, every pixel is editable.
     */
    fun contains(
        selection: CanvasSelection?,
        nx: Float,
        ny: Float,
        docWidth: Int,
        docHeight: Int
    ): Boolean {
        if (selection == null) return true
        val exNormX = selection.expandPx / docWidth.coerceAtLeast(1).toFloat()
        val exNormY = selection.expandPx / docHeight.coerceAtLeast(1).toFloat()

        val rawInside = when (selection.shape) {
            SelectionShape.ALL -> true
            SelectionShape.RECT -> {
                val l = (minOf(selection.leftNorm, selection.rightNorm) - exNormX)
                val r = (maxOf(selection.leftNorm, selection.rightNorm) + exNormX)
                val t = (minOf(selection.topNorm, selection.bottomNorm) - exNormY)
                val b = (maxOf(selection.topNorm, selection.bottomNorm) + exNormY)
                nx in l..r && ny in t..b
            }
            SelectionShape.ELLIPSE -> {
                val l = minOf(selection.leftNorm, selection.rightNorm) - exNormX
                val r = maxOf(selection.leftNorm, selection.rightNorm) + exNormX
                val t = minOf(selection.topNorm, selection.bottomNorm) - exNormY
                val b = maxOf(selection.topNorm, selection.bottomNorm) + exNormY
                val cx = (l + r) * 0.5f
                val cy = (t + b) * 0.5f
                val rx = ((r - l) * 0.5f).coerceAtLeast(1e-4f)
                val ry = ((b - t) * 0.5f).coerceAtLeast(1e-4f)
                val dx = (nx - cx) / rx
                val dy = (ny - cy) / ry
                (dx * dx + dy * dy) <= 1f
            }
            SelectionShape.LASSO -> {
                val pts = selection.polygonNorm
                if (pts.size < 3) return !selection.inverted
                val c = cachedPolygon(pts)
                val dw = docWidth.coerceAtLeast(1).toFloat()
                val dh = docHeight.coerceAtLeast(1).toFloat()
                val px = nx * dw
                val py = ny * dh
                val exPx = selection.expandPx
                val margin = abs(exPx)
                val minPX = c.minX * dw - margin
                val maxPX = c.maxX * dw + margin
                val minPY = c.minY * dh - margin
                val maxPY = c.maxY * dh + margin
                if (px < minPX || px > maxPX || py < minPY || py > maxPY) {
                    false
                } else {
                    val insidePoly = pointInPolygon(nx, ny, pts)
                    when {
                        exPx > 0.5f -> insidePoly || distanceToPolygonSq(px, py, c, dw, dh) <= exPx * exPx
                        exPx < -0.5f -> insidePoly && distanceToPolygonSq(px, py, c, dw, dh) > exPx * exPx
                        else -> insidePoly
                    }
                }
            }
        }
        return if (selection.inverted) !rawInside else rawInside
    }

    /** Ray-casting even-odd polygon containment check. */
    fun pointInPolygon(x: Float, y: Float, poly: List<Pair<Float, Float>>): Boolean {
        if (poly.isEmpty()) return false
        if (com.example.engine.core.NativeRustCore.isLoaded) {
            val flat = cachedPolygon(poly).flat
            com.example.engine.core.NativeRustCore.pointInPolygon(x, y, flat)?.let { return it }
        }
        var inside = false
        var j = poly.lastIndex
        for (i in poly.indices) {
            val xi = poly[i].first
            val yi = poly[i].second
            val xj = poly[j].first
            val yj = poly[j].second
            val intersects = ((yi > y) != (yj > y)) &&
                (x < (xj - xi) * (y - yi) / ((yj - yi).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + xi)
            if (intersects) inside = !inside
            j = i
        }
        return inside
    }

    /** Pure-Kotlin pinch-zoom anchor math ensuring the centroid under fingers never drifts. */
    fun computeAnchoredZoomPan(
        currentPanX: Float,
        currentPanY: Float,
        currentZoom: Float,
        nextZoom: Float,
        centroidOffsetFromCenterX: Float,
        centroidOffsetFromCenterY: Float,
        panDeltaX: Float,
        panDeltaY: Float
    ): Pair<Float, Float> {
        val ratio = nextZoom / currentZoom.coerceAtLeast(1e-4f)
        val nx = (currentPanX - centroidOffsetFromCenterX) * ratio + centroidOffsetFromCenterX + panDeltaX
        val ny = (currentPanY - centroidOffsetFromCenterY) * ratio + centroidOffsetFromCenterY + panDeltaY
        return nx to ny
    }

    /** Normalizes any angle in degrees into (-180, 180]. */
    fun normalizeAngleDeg(deg: Float): Float {
        com.example.engine.core.NativeRustCore.normalizeAngleDeg(deg)?.let { return it }
        var a = deg % 360f
        if (a > 180f) a -= 360f
        if (a <= -180f) a += 360f
        return a
    }

    /** Snaps canvas rotation gently to cardinal angles (0, ±90, ±180) within thresholdDeg. */
    fun snapCanvasRotation(rawDeg: Float, thresholdDeg: Float = 3.0f): Pair<Float, Boolean> {
        com.example.engine.core.NativeRustCore.snapCanvasRotation(rawDeg, thresholdDeg)?.let { return it }
        val norm = normalizeAngleDeg(rawDeg)
        val targets = floatArrayOf(0f, 90f, -90f, 180f, -180f)
        for (t in targets) {
            if (kotlin.math.abs(norm - t) <= thresholdDeg) {
                return (if (t == -180f) 180f else t) to true
            }
        }
        return norm to false
    }

    /** Rotates a 2D point around pivot by deg (clockwise in screen space). */
    fun rotatePoint(px: Float, py: Float, pivotX: Float, pivotY: Float, deg: Float): Pair<Float, Float> {
        com.example.engine.core.NativeRustCore.rotatePoint(px, py, pivotX, pivotY, deg)?.let { return it }
        if (kotlin.math.abs(deg) < 1e-4f) return px to py
        val rad = Math.toRadians(deg.toDouble())
        val c = kotlin.math.cos(rad).toFloat()
        val s = kotlin.math.sin(rad).toFloat()
        val dx = px - pivotX
        val dy = py - pivotY
        return (pivotX + dx * c - dy * s) to (pivotY + dx * s + dy * c)
    }

    /** Computes new pan offset when zooming and rotating simultaneously around the finger centroid. */
    fun computeAnchoredTransformPan(
        currentPanX: Float,
        currentPanY: Float,
        currentZoom: Float,
        nextZoom: Float,
        rotationDeltaDeg: Float,
        centroidOffsetFromCenterX: Float,
        centroidOffsetFromCenterY: Float,
        panDeltaX: Float,
        panDeltaY: Float
    ): Pair<Float, Float> {
        val ratio = nextZoom / currentZoom.coerceAtLeast(1e-4f)
        val scaledX = (currentPanX - centroidOffsetFromCenterX) * ratio
        val scaledY = (currentPanY - centroidOffsetFromCenterY) * ratio
        val (rotX, rotY) = rotatePoint(scaledX, scaledY, 0f, 0f, rotationDeltaDeg)
        return (rotX + centroidOffsetFromCenterX + panDeltaX) to (rotY + centroidOffsetFromCenterY + panDeltaY)
    }

    /** Computes memory-safe render scale so very tall webtoon/manhwa strips remain readable. */
    fun computeSmartPreviewScale(docWidth: Int, docHeight: Int, maxDim: Int = 960, maxPixels: Long = 6_000_000L): Float {
        com.example.engine.core.NativeRustCore.computeSmartPreviewScale(docWidth, docHeight, maxDim, maxPixels)
            ?.let { return it }
        val safeW = docWidth.coerceAtLeast(1).toFloat()
        val safeH = docHeight.coerceAtLeast(1).toFloat()
        val aspect = maxOf(safeW, safeH) / minOf(safeW, safeH)
        return if (aspect >= 2.2f) {
            // Long vertical/horizontal image (webtoon/manhwa): budget by pixel count so width stays sharp!
            val pixelScale = kotlin.math.sqrt(maxPixels.toDouble() / (safeW * safeH)).toFloat()
            minOf(1f, pixelScale)
        } else {
            val longest = maxOf(safeW, safeH)
            if (longest > maxDim) maxDim.toFloat() / longest else 1f
        }
    }
}
