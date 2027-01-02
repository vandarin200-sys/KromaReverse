package com.example.engine.model

import com.example.engine.retouch.FreeTransformGeometry
import com.example.engine.shader.TextRenderer

/**
 * Hit-test tunggal untuk layer teks.
 *
 * Dipakai oleh ViewModel dan overlay agar urutan "teratas" sama dengan
 * urutan gambar di CompositorEngine, termasuk grup.
 */
object TextHitTest {
    fun isPickable(layer: LayerNode, byId: Map<String, LayerNode>): Boolean {
        var current: LayerNode? = layer
        val seen = mutableSetOf<String>()
        while (current != null) {
            if (!current.visible || current.locked) return false
            if (!seen.add(current.id)) return false
            val parentId = current.parentId
            if (parentId == null) break
            val parent = byId[parentId]
            if (parent == null) break
            current = parent
        }
        return true
    }

    /** Layer non-grup dari bawah ke atas, sama dengan urutan gambar di compositor. */
    fun paintOrder(doc: KromaDocument): List<LayerNode> {
        val byId = doc.layers.associateBy { it.id }
        val ordered = mutableListOf<LayerNode>()

        fun visit(parentId: String?) {
            val siblings = doc.layers.filter { layer ->
                if (parentId == null) {
                    layer.parentId == null || layer.parentId !in byId
                } else {
                    layer.parentId == parentId
                }
            }
            for (layer in siblings) {
                if (layer.kind == LayerKind.GROUP) {
                    visit(layer.id)
                } else {
                    ordered += layer
                }
            }
        }
        visit(null)
        return ordered
    }

    fun topTextAt(doc: KromaDocument, x: Float, y: Float, padPx: Float): LayerNode? {
        val byId = doc.layers.associateBy { it.id }
        val ordered = paintOrder(doc)

        val docW = doc.width.toFloat().coerceAtLeast(1f)
        val docH = doc.height.toFloat().coerceAtLeast(1f)
        return ordered.lastOrNull { layer ->
            if (layer.kind != LayerKind.TYPE_LAYER) return@lastOrNull false
            if (layer.textState == null) return@lastOrNull false
            val ts = layer.textState
            if (ts.text.isEmpty()) return@lastOrNull false
            if (!isPickable(layer, byId)) return@lastOrNull false
            val ff = ts.freeform
            if (ff != null) {
                containsFreeform(ff, x, y, padPx)
            } else {
                val measured = TextRenderer.measure(ts, docW, fallbackPlaceholder = "Teks")
                val renderScale = (docW / 960f).coerceAtLeast(0.05f)
                val matrix = ts.buildTransformMatrix(0f, 0f, docW, docH)
                    .copy(centerY = ts.centerNormY * docH + ts.baselineShiftPx * renderScale)
                matrix.containsScreenPoint(
                    screenX = x,
                    screenY = y,
                    unscaledHalfW = measured.widthPx * 0.5f,
                    unscaledHalfH = measured.heightPx * 0.5f,
                    extraPadPx = padPx
                )
            }
        }
    }

    private fun containsFreeform(ff: FreeTransformGeometry, x: Float, y: Float, padPx: Float): Boolean {
        val pts = (0..3).map { ff.cornerDoc(it) }
        if (pointInPolygon(x, y, pts)) return true
        // Toleransi tepi agar ketukan dekat bentuk tetap terdeteksi.
        for (i in pts.indices) {
            val a = pts[i]
            val b = pts[(i + 1) % pts.size]
            if (distancePointToSegment(x, y, a.x, a.y, b.x, b.y) <= padPx) return true
        }
        return false
    }

    private fun pointInPolygon(x: Float, y: Float, pts: List<com.example.engine.retouch.TPoint>): Boolean {
        var inside = false
        var j = pts.lastIndex
        for (i in pts.indices) {
            val xi = pts[i].x; val yi = pts[i].y
            val xj = pts[j].x; val yj = pts[j].y
            if (((yi > y) != (yj > y)) && (x < (xj - xi) * (y - yi) / (yj - yi) + xi)) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun distancePointToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax
        val dy = by - ay
        val t = if (dx * dx + dy * dy == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1f)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return kotlin.math.hypot(px - cx, py - cy)
    }
}