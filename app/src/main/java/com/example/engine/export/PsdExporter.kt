package com.example.engine.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream

enum class ExportFormat(val extension: String, val mimeType: String, val label: String) {
    PNG("png", "image/png", "PNG"),
    JPG("jpg", "image/jpeg", "JPG"),
    PSD("psd", "application/octet-stream", "PSD")
}

/**
 * Exports flattened high-resolution PNG, JPEG, or a spec-compliant baseline PSD v1
 * (8BPS header, RGB 8-bit merged image section) for desktop Photoshop round-trip checks.
 */
object PsdExporter {

    fun writePng(bitmap: Bitmap, out: OutputStream): Boolean {
        return bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    }

    fun writeJpg(bitmap: Bitmap, out: OutputStream, quality: Int = 92): Boolean {
        val opaque = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(opaque)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, null)
        val ok = opaque.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(10, 100), out)
        opaque.recycle()
        return ok
    }

    fun writeBasicPsdV1(bitmap: Bitmap, out: OutputStream) {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)

        // File Header Section (26 bytes)
        dos.writeBytes("8BPS")
        dos.writeShort(1)          // Version 1 (PSD)
        dos.write(ByteArray(6))    // Reserved
        dos.writeShort(4)          // Channels: R, G, B, A
        dos.writeInt(h)
        dos.writeInt(w)
        dos.writeShort(8)          // Bit depth: 8 bpc
        dos.writeShort(3)          // Color mode: RGB

        // Color Mode Data Section (empty)
        dos.writeInt(0)

        // Image Resources Section (empty)
        dos.writeInt(0)

        // Layer & Mask Information Section (empty for clean flattened round-trip)
        dos.writeInt(0)

        // Image Data Section: Uncompressed planar R, G, B, A (compression = 0)
        dos.writeShort(0)
        val rPlane = ByteArray(pixels.size)
        val gPlane = ByteArray(pixels.size)
        val bPlane = ByteArray(pixels.size)
        val aPlane = ByteArray(pixels.size)
        for (i in pixels.indices) {
            val c = pixels[i]
            rPlane[i] = Color.red(c).toByte()
            gPlane[i] = Color.green(c).toByte()
            bPlane[i] = Color.blue(c).toByte()
            aPlane[i] = Color.alpha(c).toByte()
        }
        dos.write(rPlane)
        dos.write(gPlane)
        dos.write(bPlane)
        dos.write(aPlane)
        dos.flush()

        out.write(baos.toByteArray())
        out.flush()
    }
}
