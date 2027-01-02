package com.example.engine.model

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

    fun topTextAt(doc: KromaDocument, x: Float, y: Float, padPx: Float): LayerNode? {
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

        val docW = doc.width.toFloat().coerceAtLeast(1f)
        val docH = doc.height.toFloat().coerceAtLeast(1f)
        return ordered.lastOrNull { layer ->
            if (layer.kind != LayerKind.TYPE_LAYER) return@lastOrNull false
            if (layer.textState == null) return@lastOrNull false
            val ts = layer.textState
            if (ts.text.isEmpty()) return@lastOrNull false
            if (!isPickable(layer, byId)) return@lastOrNull false
            val measured = TextRenderer.measure(ts, docW, fallbackPlaceholder = "Teks")
            val matrix = ts.buildTransformMatrix(0f, 0f, docW, docH)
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