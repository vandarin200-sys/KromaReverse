package com.example.engine.retouch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import kotlin.math.max
import kotlin.math.min

object ImageDecoderService {

    data class Metadata(
        val width: Int,
        val height: Int,
        val mimeType: String?,
        val orientation: Int
    )

    fun inspect(context: Context, uri: Uri): Metadata? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        val orientation = readOrientation(context, uri)
        return Metadata(opts.outWidth, opts.outHeight, opts.outMimeType, orientation)
    }

    fun decodeUri(
        context: Context,
        uri: Uri,
        standardMaxDim: Int = 2560,
        tallStripMaxPixels: Long = 9_000_000L,
        maxAbsoluteSide: Int = 8192
    ): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) return null

        val longest = max(w, h)
        val shortest = min(w, h).coerceAtLeast(1)
        val aspect = longest.toFloat() / shortest.toFloat()
        val tallStrip = aspect >= 2.2f

        var inSampleSize = 1
        while (true) {
            val sw = w / inSampleSize
            val sh = h / inSampleSize
            val tooLarge = if (tallStrip) {
                (sw.toLong() * sh.toLong()) > tallStripMaxPixels || max(sw, sh) > maxAbsoluteSide
            } else {
                max(sw, sh) > standardMaxDim
            }
            if (!tooLarge) break
            inSampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) } ?: return null
        return applyOrientation(decoded, readOrientation(context, uri))
    }

    private fun readOrientation(context: Context, uri: Uri): Int {
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (e: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = android.graphics.Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            else -> return bitmap
        }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap && !bitmap.isRecycled) bitmap.recycle()
        return rotated
    }
}