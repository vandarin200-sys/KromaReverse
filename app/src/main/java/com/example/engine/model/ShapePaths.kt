package com.example.engine.model

import android.graphics.Path
import android.graphics.RectF
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Membangun jalur (Path) tiap [ShapeDrawMode] di dalam kotak batas.
 * Dipakai bersama oleh kanvas (pratinjau) dan layer (hasil gambar).
 */
object ShapePaths {
    fun build(mode: ShapeDrawMode, left: Float, top: Float, right: Float, bottom: Float): Path? {
        val w = right - left
        val h = bottom - top
        if (w <= 0f || h <= 0f) return null
        val cx = (left + right) * 0.5f
        val cy = (top + bottom) * 0.5f
        val rx = w * 0.5f
        val ry = h * 0.5f
        return when (mode) {
            ShapeDrawMode.RECT -> Path().apply {
                val r = min(12f, min(w, h) * 0.08f)
                addRoundRect(RectF(left, top, right, bottom), r, r, Path.Direction.CW)
            }
            ShapeDrawMode.ELLIPSE -> Path().apply {
                addOval(RectF(left, top, right, bottom), Path.Direction.CW)
            }
            ShapeDrawMode.LINE -> null
            ShapeDrawMode.TRIANGLE -> polygon(listOf(cx to top, right to bottom, left to bottom))
            ShapeDrawMode.DIAMOND -> polygon(listOf(cx to top, right to cy, cx to bottom, left to cy))
            ShapeDrawMode.PENTAGON -> regularPolygon(5, cx, cy, rx, ry, -90.0)
            ShapeDrawMode.HEXAGON -> regularPolygon(6, cx, cy, rx, ry, -90.0)
            ShapeDrawMode.STAR -> star(cx, cy, rx, ry, points = 5, innerRatio = 0.42f)
            ShapeDrawMode.HEART -> heart(left, top, right, bottom)
            ShapeDrawMode.ARROW -> arrow(left, top, right, bottom, cx, cy, w, h)
            ShapeDrawMode.CROSS -> cross(left, top, right, bottom, cx, cy, w, h)
        }
    }

    private fun polygon(points: List<Pair<Float, Float>>): Path = Path().apply {
        points.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x, y) else lineTo(x, y) }
        close()
    }

    private fun regularPolygon(sides: Int, cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Double): Path {
        val pts = (0 until sides).map { i ->
            val a = Math.toRadians(startDeg + i * 360.0 / sides)
            (cx + rx * cos(a).toFloat()) to (cy + ry * sin(a).toFloat())
        }
        return polygon(pts)
    }

    private fun star(cx: Float, cy: Float, rx: Float, ry: Float, points: Int, innerRatio: Float): Path {
        val pts = (0 until points * 2).map { i ->
            val a = Math.toRadians(-90.0 + i * 180.0 / points)
            val k = if (i % 2 == 0) 1f else innerRatio
            (cx + rx * k * cos(a).toFloat()) to (cy + ry * k * sin(a).toFloat())
        }
        return polygon(pts)
    }

    private fun heart(left: Float, top: Float, right: Float, bottom: Float): Path {
        val steps = 72
        val raw = (0..steps).map { i ->
            val t = i * 2.0 * Math.PI / steps
            val x = 16.0 * sin(t) * sin(t) * sin(t)
            val y = 13.0 * cos(t) - 5.0 * cos(2 * t) - 2.0 * cos(3 * t) - cos(4 * t)
            x to y
        }
        val minX = raw.minOf { it.first }
        val maxX = raw.maxOf { it.first }
        val minY = raw.minOf { it.second }
        val maxY = raw.maxOf { it.second }
        val w = (right - left).toDouble()
        val h = (bottom - top).toDouble()
        val pts = raw.map { (x, y) ->
            val nx = ((x - minX) / (maxX - minX)).toFloat()
            val ny = ((maxY - y) / (maxY - minY)).toFloat()
            (left + nx * w.toFloat()) to (top + ny * h.toFloat())
        }
        return polygon(pts)
    }

    private fun arrow(left: Float, top: Float, right: Float, bottom: Float, cx: Float, cy: Float, w: Float, h: Float): Path {
        val shaft = left + w * 0.58f
        val halfShaft = h * 0.18f
        return polygon(
            listOf(
                left to (cy - halfShaft),
                shaft to (cy - halfShaft),
                shaft to top,
                right to cy,
                shaft to bottom,
                shaft to (cy + halfShaft),
                left to (cy + halfShaft)
            )
        )
    }

    private fun cross(left: Float, top: Float, right: Float, bottom: Float, cx: Float, cy: Float, w: Float, h: Float): Path {
        val t = min(w, h) * 0.34f * 0.5f
        return polygon(
            listOf(
                left to (cy - t),
                (cx - t) to (cy - t),
                (cx - t) to top,
                (cx + t) to top,
                (cx + t) to (cy - t),
                right to (cy - t),
                right to (cy + t),
                (cx + t) to (cy + t),
                (cx + t) to bottom,
                (cx - t) to bottom,
                (cx - t) to (cy + t),
                left to (cy + t)
            )
        )
    }
}
