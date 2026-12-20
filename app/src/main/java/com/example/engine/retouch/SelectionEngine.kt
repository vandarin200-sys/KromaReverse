package com.example.engine.retouch

import com.example.engine.model.CanvasSelection
import com.example.engine.model.SelectionShape
import kotlin.math.abs

/**
 * Pure-Kotlin selection geometry evaluator supporting Rect, Ellipse, Lasso polygon,
 * Select All, Invert, Expand, and Contract. Safe to call on JVM unit tests and Android runtime.
 */
object SelectionEngine {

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
                val insidePoly = pointInPolygon(nx, ny, pts)
                if (insidePoly) true
                else if (selection.expandPx > 0.5f) {
                    val thresh = maxOf(abs(exNormX), abs(exNormY))
                    pts.any { (px, py) ->
                        val dx = nx - px
                        val dy = ny - py
                        dx * dx + dy * dy <= thresh * thresh
                    }
                } else false
            }
        }
        return if (selection.inverted) !rawInside else rawInside
    }

    /** Ray-casting even-odd polygon containment check. */
    fun pointInPolygon(x: Float, y: Float, poly: List<Pair<Float, Float>>): Boolean {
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

    /** Computes memory-safe render scale so very tall webtoon/manhwa strips remain readable. */
    fun computeSmartPreviewScale(docWidth: Int, docHeight: Int, maxDim: Int = 960, maxPixels: Long = 6_000_000L): Float {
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
