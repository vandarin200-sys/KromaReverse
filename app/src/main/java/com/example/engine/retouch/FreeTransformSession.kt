package com.example.engine.retouch

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.example.engine.model.LayerNode

/** Satu sesi Transformasi pada sebuah layer raster. */
data class FreeTransformSession(
    val docId: String,
    val layerId: String,
    val sourceBitmap: Bitmap, // bitmap layer saat sesi dimulai, untuk mendeteksi perubahan
    val content: Bitmap,      // isi layer yang sudah dipangkas ke piksel yang terlihat
    val geometry: FreeTransformGeometry,
    val opacity: Float,
    val interpolate: Boolean = true,
    val textSource: com.example.engine.model.TextBoxState? = null, // diisi untuk layer teks
    val startGeometry: FreeTransformGeometry = geometry,
    val busy: Boolean = false,
    val isImport: Boolean = false, // gambar baru diimpor; batal = layer dibuang
    val sourceUri: String? = null
)

object FreeTransformRenderer {
    const val STEPS = 48

    /**
     * Menempatkan bitmap layer pada offset aslinya dengan skala dan putarannya.
     * Bitmap layer adalah potongan seukuran isi layer (bukan seukuran dokumen), sehingga
     * tidak boleh diregangkan ke ukuran dokumen. Titik putar berada di tengah isi layer.
     */
    fun materialize(layer: LayerNode, src: Bitmap, docW: Int, docH: Int): Bitmap {
        val plain = layer.offsetX == 0 && layer.offsetY == 0 && layer.scaleX == 1f &&
            layer.scaleY == 1f && layer.rotationDeg == 0f && src.width == docW && src.height == docH
        if (plain) return src
        val out = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        val centerX = layer.offsetX + src.width * 0.5f
        val centerY = layer.offsetY + src.height * 0.5f
        val m = Matrix().apply {
            postTranslate(-src.width * 0.5f, -src.height * 0.5f)
            postScale(layer.scaleX, layer.scaleY)
            postRotate(layer.rotationDeg)
            postTranslate(centerX, centerY)
        }
        Canvas(out).drawBitmap(src, m, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        return out
    }

    /** Kotak terkecil yang memuat semua piksel terlihat, atau null bila layer kosong. */
    fun contentBounds(bmp: Bitmap): Rect? {
        val w = bmp.width
        val row = IntArray(w)
        var left = w
        var right = -1
        var top = -1
        var bottom = -1
        for (y in 0 until bmp.height) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            val first = row.indexOfFirst { (it ushr 24) > 8 }
            if (first < 0) continue
            val last = row.indexOfLast { (it ushr 24) > 8 }
            if (top < 0) top = y
            bottom = y
            if (first < left) left = first
            if (last > right) right = last
        }
        return if (top < 0) null else Rect(left, top, right + 1, bottom + 1)
    }

    /** Menggambar hasil transformasi menjadi bitmap seukuran dokumen. */
    fun render(session: FreeTransformSession, docW: Int, docH: Int): Bitmap {
        val out = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.isFilterBitmap = session.interpolate
        Canvas(out).drawBitmapMesh(session.content, STEPS, STEPS, session.geometry.vertices(STEPS), 0, null, 0, paint)
        return out
    }
}
