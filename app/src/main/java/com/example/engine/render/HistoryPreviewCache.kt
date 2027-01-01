package com.example.engine.render

import android.graphics.Bitmap

/**
 * Cache pratinjau kecil untuk status dokumen yang bisa dikunjungi lagi lewat undo/redo.
 *
 * Kunci dibandingkan berdasarkan kesamaan nilai (signature dokumen + renderKey), sehingga
 * salinan dokumen baru dengan isi yang sama tetap memakai pratinjau yang tersimpan.
 * Bitmap yang tergusur tidak di-recycle karena bisa saja masih dipakai UI.
 */
class HistoryPreviewCache(private val maxBytes: Long) {
    private class Entry(val docKey: Any, val renderKey: Any, val bitmap: Bitmap)

    // Urutan: paling lama dipakai di depan.
    private val entries = ArrayList<Entry>()

    @Synchronized
    fun get(docKey: Any, renderKey: Any): Bitmap? {
        val index = entries.indexOfFirst { it.docKey == docKey && it.renderKey == renderKey }
        if (index < 0) return null
        val entry = entries.removeAt(index)
        if (entry.bitmap.isRecycled) return null
        entries.add(entry)
        return entry.bitmap
    }

    @Synchronized
    fun put(docKey: Any, renderKey: Any, bitmap: Bitmap) {
        entries.removeAll { it.docKey == docKey }
        if (bitmap.isRecycled || bytesOf(bitmap) > maxBytes) return
        entries.add(Entry(docKey, renderKey, bitmap))
        while (entries.sumOf { bytesOf(it.bitmap) } > maxBytes) entries.removeAt(0)
    }

    @Synchronized
    fun clear() = entries.clear()

    private fun bytesOf(bitmap: Bitmap): Long = bitmap.width.toLong() * bitmap.height * 4L
}
