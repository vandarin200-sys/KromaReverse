package com.example.engine.model

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF

/**
 * Canvas crop / resize mapping for layers. Layer bitmaps stay intact at their own size
 * (offsetX/offsetY point to their top-left in document space), so pixels outside the
 * new canvas bounds are preserved instead of being stretched or discarded.
 */
object CropOps {
    fun cropLayers(
        layers: List<LayerNode>,
        docWidth: Int,
        docHeight: Int,
        x0: Int,
        y0: Int,
        newW: Int,
        newH: Int
    ): List<LayerNode> {
        val dstRect = RectF(
            -x0.toFloat(),
            -y0.toFloat(),
            (docWidth - x0).toFloat(),
            (docHeight - y0).toFloat()
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        return layers.map { layer ->
            val src = layer.bitmap?.takeIf { !it.isRecycled }
            val updatedMask = layer.mask?.let { m ->
                val mSrc = m.bitmap?.takeIf { !it.isRecycled }
                if (mSrc == null) m else {
                    val mOut = Bitmap.createBitmap(newW, newH, Bitmap.Config.ARGB_8888)
                    Canvas(mOut).drawBitmap(mSrc, null, dstRect, paint)
                    m.copy(bitmap = mOut)
                }
            }
            val updatedText = layer.textState?.let { ts ->
                val oldCenterX = ts.centerNormX * docWidth
                val oldCenterY = ts.centerNormY * docHeight
                ts.copy(
                    centerNormX = (oldCenterX - x0) / newW.toFloat(),
                    centerNormY = (oldCenterY - y0) / newH.toFloat(),
                    boxWidthNorm = (ts.boxWidthNorm * docWidth / newW.toFloat()).coerceIn(0.08f, 1.5f),
                    boxHeightNorm = if (ts.boxHeightNorm > 0f) {
                        (ts.boxHeightNorm * docHeight / newH.toFloat()).coerceIn(0.04f, 1.5f)
                    } else 0f
                )
            }
            val shiftOffset = src != null && layer.textState == null
            layer.copy(
                bitmap = layer.bitmap,
                mask = updatedMask,
                textState = updatedText,
                offsetX = if (shiftOffset) layer.offsetX - x0 else layer.offsetX,
                offsetY = if (shiftOffset) layer.offsetY - y0 else layer.offsetY
            )
        }
    }
}
