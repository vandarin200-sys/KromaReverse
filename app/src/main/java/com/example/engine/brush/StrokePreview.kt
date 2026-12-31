package com.example.engine.brush

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode

/**
 * Pratinjau goresan ringan: layer di bawah dan di atas target digabung sekali, lalu tiap
 * frame hanya area yang berubah yang digambar ulang (bawah + layer target + atas).
 * Dua buffer dipakai bergantian supaya tiap frame punya referensi bitmap baru.
 */
class StrokePreview(
    private val below: Bitmap?,
    private val above: Bitmap?,
    private val width: Int,
    private val height: Int,
    private val scale: Float
) {
    // Triple buffering: the UI can still draw the frame it holds while the worker paints the next one.
    private val buffers = Array(3) { Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888) }
    private val canvases = Array(3) { Canvas(buffers[it]) }
    private val pending = Array(3) { Rect(0, 0, width, height) }
    private var front = 0
    private val layerPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val srcRect = Rect()
    private val dstRect = RectF()

    fun invalidateAll() {
        pending.forEach { it.set(0, 0, width, height) }
    }

    /** Frees the preview buffers. Call only after the frame is no longer displayed. */
    fun release() {
        buffers.forEach { if (!it.isRecycled) it.recycle() }
    }

    /** Menandai area (koordinat dokumen) yang baru saja dilukis. */
    fun markDirty(area: RectF) {
        if (area.isEmpty) return
        val r = Rect(
            (area.left * scale).toInt() - 2,
            (area.top * scale).toInt() - 2,
            (area.right * scale).toInt() + 3,
            (area.bottom * scale).toInt() + 3
        )
        if (r.intersect(0, 0, width, height)) pending.forEach { it.union(r) }
    }

    fun render(layerBitmap: Bitmap, alpha: Float): Bitmap {
        val back = (front + 1) % buffers.size
        val dirty = pending[back]
        if (!dirty.isEmpty && !layerBitmap.isRecycled) {
            val canvas = canvases[back]
            val r = Rect(dirty)
            r.intersect(0, 0, width, height)
            if (!r.isEmpty) {
                // Only the dirty window is cleared and composited: blit source sub-rects
                // instead of redrawing whole bitmaps under a clip.
                canvas.save()
                canvas.clipRect(r)
                canvas.drawColor(0, PorterDuff.Mode.CLEAR)
                below?.let { if (!it.isRecycled) canvas.drawBitmap(it, r, r, null) }
                layerPaint.alpha = (alpha.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                val docL = (r.left / scale).toInt().coerceIn(0, (layerBitmap.width - 1).coerceAtLeast(0))
                val docT = (r.top / scale).toInt().coerceIn(0, (layerBitmap.height - 1).coerceAtLeast(0))
                val docR = kotlin.math.ceil(r.right / scale).toInt().coerceIn(docL + 1, layerBitmap.width.coerceAtLeast(1))
                val docB = kotlin.math.ceil(r.bottom / scale).toInt().coerceIn(docT + 1, layerBitmap.height.coerceAtLeast(1))
                srcRect.set(docL, docT, docR, docB)
                dstRect.set(docL * scale, docT * scale, docR * scale, docB * scale)
                canvas.drawBitmap(layerBitmap, srcRect, dstRect, layerPaint)
                above?.let { if (!it.isRecycled) canvas.drawBitmap(it, r, r, null) }
                canvas.restore()
            }
            dirty.setEmpty()
        }
        front = back
        return buffers[back]
    }
}

/** Layer yang harus dikecualikan saat menggabung bagian bawah dan atas; null berarti sisi itu kosong. */
data class StrokeSplit(val excludeForBelow: Set<String>?, val excludeForAbove: Set<String>?)

/**
 * Membagi dokumen di sekitar layer target. Mengembalikan null bila susunannya tidak bisa
 * dipisah dengan hasil yang sama (blend, mask, style, atau clipping yang saling bergantung);
 * pemanggil lalu memakai penggabungan penuh seperti biasa.
 */
fun planStrokeSplit(doc: KromaDocument, targetId: String): StrokeSplit? {
    val byId = doc.layers.associateBy { it.id }
    val target = byId[targetId] ?: return null
    val bitmap = target.bitmap ?: return null

    fun LayerNode.hasStyle() = effectsVisible && style.hasAnyActive()
    fun LayerNode.isNormal() = blendMode == BlendMode.NORMAL || blendMode == BlendMode.PASS_THROUGH

    if (target.kind != LayerKind.RASTER || !target.visible || target.blendMode != BlendMode.NORMAL ||
        target.clippedToBelow || target.mask != null || target.hasStyle() ||
        target.offsetX != 0 || target.offsetY != 0 || target.scaleX != 1f || target.scaleY != 1f ||
        target.rotationDeg != 0f || bitmap.width != doc.width || bitmap.height != doc.height
    ) return null

    val groupIds = doc.layers.filter { it.kind == LayerKind.GROUP }.map { it.id }.toSet()
    val children = doc.layers.groupBy { layer -> layer.parentId?.takeIf { it in groupIds } }

    // Target dan semua grup induknya tidak boleh menjadi alas clipping atau mengubah piksel.
    var node: LayerNode = target
    var guard = 0
    while (guard++ < 32) {
        val parent = node.parentId?.takeIf { it in groupIds }
        val siblings = children[parent].orEmpty()
        val next = siblings.getOrNull(siblings.indexOfFirst { it.id == node.id } + 1)
        if (next?.clippedToBelow == true) return null
        if (parent == null) break
        val group = byId.getValue(parent)
        if (!group.visible || !group.isNormal() || group.opacity < 0.999f || group.fill < 0.999f ||
            group.mask != null || group.hasStyle() || group.clippedToBelow
        ) return null
        node = group
    }

    // Urutan gambar dari bawah ke atas.
    val order = mutableListOf<LayerNode>()
    fun walk(parent: String?) {
        children[parent].orEmpty().forEach { layer ->
            order.add(layer)
            if (layer.kind == LayerKind.GROUP) walk(layer.id)
        }
    }
    walk(null)
    val index = order.indexOfFirst { it.id == targetId }
    if (index < 0) return null

    val before = order.take(index).filter { it.kind != LayerKind.GROUP }
    val after = order.drop(index + 1)
    val afterNeedsBackdrop = after.any { layer ->
        layer.visible && (
            !layer.isNormal() ||
                (layer.kind == LayerKind.ADJUSTMENT && layer.adjustment?.isIdentity() == false) ||
                (layer.hasStyle() && (layer.style.hasBlendIfActive() || layer.style.generalBlendMode != BlendMode.NORMAL))
            )
    }
    if (afterNeedsBackdrop) return null

    val above = after.filter { it.kind != LayerKind.GROUP }
    return StrokeSplit(
        excludeForBelow = if (before.isEmpty()) null else above.map { it.id }.toSet() + targetId,
        excludeForAbove = if (above.isEmpty()) null else before.map { it.id }.toSet() + targetId
    )
}
