package com.example.engine.model

import android.graphics.Matrix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Single source of truth for Canvas viewport geometry emitted by CanvasViewport
 * and consumed directly by overlays (TextCanvasOverlay, guides, placement) so
 * screen/canvas/object coordinates never drift during zoom, pan, panel resize, or IME open/close.
 */
data class CanvasViewportTransform(
    val docLeft: Float = 0f,
    val docTop: Float = 0f,
    val docWidthPx: Float = 0f,
    val docHeightPx: Float = 0f,
    val fitScale: Float = 1f,
    val zoom: Float = 1f,
    val panX: Float = 0f,
    val panY: Float = 0f,
    val viewportWidthPx: Float = 0f,
    val viewportHeightPx: Float = 0f,
    val docPixelWidth: Int = 1,
    val docPixelHeight: Int = 1,
    val rotationDeg: Float = 0f
) {
    val isValid: Boolean
        get() = docWidthPx > 1f && docHeightPx > 1f && docPixelWidth > 0 && docPixelHeight > 0

    fun docCenterScreen(): Pair<Float, Float> =
        (docLeft + docWidthPx * 0.5f) to (docTop + docHeightPx * 0.5f)

    private fun rotateAroundCenter(x: Float, y: Float, degrees: Float): Pair<Float, Float> {
        if (abs(degrees) <= 0.0001f) return x to y
        val rad = degrees * PI / 180.0
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val cx = docLeft + docWidthPx * 0.5f
        val cy = docTop + docHeightPx * 0.5f
        val dx = x - cx
        val dy = y - cy
        return (cx + dx * c - dy * s) to (cy + dx * s + dy * c)
    }

    fun normToScreen(normX: Float, normY: Float): Pair<Float, Float> {
        val lx = docLeft + normX * docWidthPx
        val ly = docTop + normY * docHeightPx
        return rotateAroundCenter(lx, ly, rotationDeg)
    }

    fun screenToNorm(screenX: Float, screenY: Float): Pair<Float, Float> {
        if (!isValid) return 0.5f to 0.5f
        val (ux, uy) = rotateAroundCenter(screenX, screenY, -rotationDeg)
        return ((ux - docLeft) / docWidthPx) to ((uy - docTop) / docHeightPx)
    }

    fun screenDeltaToNorm(dx: Float, dy: Float): Pair<Float, Float> {
        if (!isValid) return 0f to 0f
        if (abs(rotationDeg) <= 0.0001f) return (dx / docWidthPx) to (dy / docHeightPx)
        val rad = -rotationDeg * PI / 180.0
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val rx = dx * c - dy * s
        val ry = dx * s + dy * c
        return (rx / docWidthPx) to (ry / docHeightPx)
    }
}

/** Handles supported by the rotated text transform bounding box. */
enum class TextTransformHandle {
    NONE,
    MOVE,
    ROTATE,
    RESIZE_WIDTH,
    CORNER_TL,
    CORNER_TR,
    CORNER_BR,
    CORNER_BL
}

/**
 * Pure-math 2D affine transform for a text object:
 *   M = Translate(cx, cy) * Rotate(rotationDeg) * Scale(scaleX, scaleY)
 *
 * Keeping rotation before non-uniform scale ensures bounding box edges, corner handles,
 * rotate stem, and glyph baselines share one exact pivot and never shear/separate.
 */
data class TextTransformMatrix(
    val centerX: Float,
    val centerY: Float,
    val rotationDeg: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val skewX: Float = 0f,
    val skewY: Float = 0f
) {
    private val rad: Double get() = rotationDeg * PI / 180.0
    private val cosA: Float get() = cos(rad).toFloat()
    private val sinA: Float get() = sin(rad).toFloat()

    /** Transforms an unscaled local point (relative to object pivot) into screen/canvas space. */
    fun localToScreen(localX: Float, localY: Float): Pair<Float, Float> {
        val sx = localX * scaleX
        val sy = localY * scaleY
        val skewedX = sx + skewX * sy
        val skewedY = sy + skewY * sx
        return rotatedLocalToScreen(skewedX, skewedY)
    }

    /** Transforms an already-scaled local point in the rotated frame into screen/canvas space. */
    fun rotatedLocalToScreen(rx: Float, ry: Float): Pair<Float, Float> {
        val c = cosA
        val s = sinA
        return (centerX + rx * c - ry * s) to (centerY + rx * s + ry * c)
    }

    /** Inverse transform into the rotated frame (translation + rotation removed, scale kept). */
    fun screenToRotatedLocal(screenX: Float, screenY: Float): Pair<Float, Float> {
        val dx = screenX - centerX
        val dy = screenY - centerY
        val c = cosA
        val s = sinA
        return (dx * c + dy * s) to (-dx * s + dy * c)
    }

    /** Full inverse transform into unscaled object-local space. */
    fun screenToLocal(screenX: Float, screenY: Float): Pair<Float, Float> {
        val (rx, ry) = screenToRotatedLocal(screenX, screenY)
        val denom = (1f - skewX * skewY).let { if (abs(it) < 1e-6f) 1e-6f else it }
        val sx = (rx - skewX * ry) / denom
        val sy = (ry - skewY * rx) / denom
        val invX = if (abs(scaleX) > 1e-4f) sx / scaleX else sx
        val invY = if (abs(scaleY) > 1e-4f) sy / scaleY else sy
        return invX to invY
    }

    /** Returns the 4 bounding box corners (TL, TR, BR, BL) in screen coordinates. */
    fun cornerPoints(unscaledHalfW: Float, unscaledHalfH: Float): List<Pair<Float, Float>> {
        fun skewed(hx: Float, hy: Float): Pair<Float, Float> {
            val sx = hx * abs(scaleX)
            val sy = hy * abs(scaleY)
            return rotatedLocalToScreen(sx + skewX * sy, sy + skewY * sx)
        }
        return listOf(
            skewed(-unscaledHalfW, -unscaledHalfH), // TL
            skewed(unscaledHalfW, -unscaledHalfH),  // TR
            skewed(unscaledHalfW, unscaledHalfH),   // BR
            skewed(-unscaledHalfW, unscaledHalfH)   // BL
        )
    }

    fun rotateHandlePoint(unscaledHalfH: Float, stemLenPx: Float): Pair<Float, Float> {
        val hh = unscaledHalfH * abs(scaleY)
        return rotatedLocalToScreen(0f, -(hh + stemLenPx))
    }

    fun widthHandlePoint(unscaledHalfW: Float, gapPx: Float): Pair<Float, Float> {
        val hw = unscaledHalfW * abs(scaleX)
        return rotatedLocalToScreen(hw + gapPx, 0f)
    }

    fun containsScreenPoint(
        screenX: Float,
        screenY: Float,
        unscaledHalfW: Float,
        unscaledHalfH: Float,
        extraPadPx: Float = 0f
    ): Boolean {
        val (rx, ry) = screenToRotatedLocal(screenX, screenY)
        val hw = unscaledHalfW * abs(scaleX) + extraPadPx
        val hh = unscaledHalfH * abs(scaleY) + extraPadPx
        return abs(rx) <= hw && abs(ry) <= hh
    }

    fun hitTestHandle(
        screenX: Float,
        screenY: Float,
        unscaledHalfW: Float,
        unscaledHalfH: Float,
        stemLenPx: Float,
        widthGapPx: Float,
        handleHitRadiusPx: Float,
        boxHitPadPx: Float
    ): TextTransformHandle {
        fun dist(pt: Pair<Float, Float>): Float {
            val dx = screenX - pt.first
            val dy = screenY - pt.second
            return sqrt(dx * dx + dy * dy)
        }
        val rotPt = rotateHandlePoint(unscaledHalfH, stemLenPx)
        if (dist(rotPt) <= handleHitRadiusPx) return TextTransformHandle.ROTATE

        val corners = cornerPoints(unscaledHalfW, unscaledHalfH)
        val cornerHandles = listOf(
            TextTransformHandle.CORNER_TL,
            TextTransformHandle.CORNER_TR,
            TextTransformHandle.CORNER_BR,
            TextTransformHandle.CORNER_BL
        )
        for (i in corners.indices) {
            if (dist(corners[i]) <= handleHitRadiusPx) return cornerHandles[i]
        }

        val widthPt = widthHandlePoint(unscaledHalfW, widthGapPx)
        if (dist(widthPt) <= handleHitRadiusPx) return TextTransformHandle.RESIZE_WIDTH

        if (containsScreenPoint(screenX, screenY, unscaledHalfW, unscaledHalfH, boxHitPadPx)) {
            return TextTransformHandle.MOVE
        }
        return TextTransformHandle.NONE
    }

    /** Export exact Android Matrix matching Canvas draw calls. */
    fun toAndroidMatrix(): Matrix = Matrix().apply {
        postScale(scaleX, scaleY)
        postSkew(skewX, skewY)
        postRotate(rotationDeg)
        postTranslate(centerX, centerY)
    }

    /** Serializes 3x3 affine matrix values (row-major 9 floats) for non-destructive storage. */
    fun toFloatArray(): FloatArray {
        val c = cosA
        val s = sinA
        return floatArrayOf(
            scaleX * (c - s * skewY), scaleY * (c * skewX - s), centerX,
            scaleX * (s + c * skewY), scaleY * (s * skewX + c), centerY,
            0f, 0f, 1f
        )
    }

    companion object {
        const val MIN_SCALE = 0.2f
        const val MAX_SCALE = 6.0f

        fun normalizeAngle(deg: Float): Float {
            var n = ((deg + 180f) % 360f + 360f) % 360f - 180f
            if (n == -180f && deg > 0f) n = 180f
            return n
        }

        fun snapRotation(deg: Float, thresholdDeg: Float = 2.0f): Pair<Float, Boolean> {
            val norm = normalizeAngle(deg)
            val targets = floatArrayOf(-180f, -90f, 0f, 90f, 180f)
            for (t in targets) {
                if (abs(norm - t) <= thresholdDeg) return t to true
            }
            return norm to false
        }

        fun angleDegAroundPivot(touchX: Float, touchY: Float, pivotX: Float, pivotY: Float): Float =
            Math.toDegrees(atan2((touchY - pivotY).toDouble(), (touchX - pivotX).toDouble())).toFloat()

        /**
         * Computes smooth corner resize scales anchored at the center pivot in rotated local space.
         * Never jumps when crossing axes or zooming in/out.
         */
        fun computeCornerResize(
            pivotX: Float,
            pivotY: Float,
            rotationDeg: Float,
            startScaleX: Float,
            startScaleY: Float,
            unscaledHalfW: Float,
            unscaledHalfH: Float,
            startTouchX: Float,
            startTouchY: Float,
            curTouchX: Float,
            curTouchY: Float,
            lockAspect: Boolean
        ): Pair<Float, Float> {
            val m = TextTransformMatrix(pivotX, pivotY, rotationDeg, 1f, 1f)
            val (sRx, sRy) = m.screenToRotatedLocal(startTouchX, startTouchY)
            val (cRx, cRy) = m.screenToRotatedLocal(curTouchX, curTouchY)
            val safeHW = unscaledHalfW.coerceAtLeast(12f)
            val safeHH = unscaledHalfH.coerceAtLeast(12f)

            return if (lockAspect) {
                val startDist = sqrt(sRx * sRx + sRy * sRy).coerceAtLeast(8f)
                val curDist = sqrt(cRx * cRx + cRy * cRy).coerceAtLeast(4f)
                val ratio = (curDist / startDist).coerceIn(0.15f, 8f)
                val nextSX = (startScaleX * ratio).coerceIn(MIN_SCALE, MAX_SCALE)
                val nextSY = (startScaleY * ratio).coerceIn(MIN_SCALE, MAX_SCALE)
                nextSX to nextSY
            } else {
                val refX = abs(sRx).coerceAtLeast(safeHW * startScaleX * 0.25f)
                val refY = abs(sRy).coerceAtLeast(safeHH * startScaleY * 0.25f)
                val rxRatio = (abs(cRx) / refX).coerceIn(0.15f, 8f)
                val ryRatio = (abs(cRy) / refY).coerceIn(0.15f, 8f)
                val nextSX = (startScaleX * rxRatio).coerceIn(MIN_SCALE, MAX_SCALE)
                val nextSY = (startScaleY * ryRatio).coerceIn(MIN_SCALE, MAX_SCALE)
                nextSX to nextSY
            }
        }
    }
}
