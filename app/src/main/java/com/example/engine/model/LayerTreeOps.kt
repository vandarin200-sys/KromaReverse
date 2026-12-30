package com.example.engine.model

import android.graphics.Bitmap
import java.util.UUID

/**
 * Pure hierarchy-aware layer tree operations shared by the ViewModel and tests.
 * Flat layer lists keep bottom-to-top sibling order; parentId points to a GROUP node.
 */
object LayerTreeOps {

    private fun isGroup(layer: LayerNode): Boolean = layer.kind == LayerKind.GROUP

    fun isEffectivelyVisible(layers: List<LayerNode>, layerId: String): Boolean {
        val byId = layers.associateBy { it.id }
        var cur = byId[layerId] ?: return false
        var guard = 0
        while (guard < 64) {
            if (!cur.visible) return false
            val pid = cur.parentId ?: return true
            cur = byId[pid] ?: return true
            guard++
        }
        return true
    }

    fun subtreeIds(layers: List<LayerNode>, rootId: String): Set<String> {
        val ids = LinkedHashSet<String>()
        if (layers.none { it.id == rootId }) return ids
        ids.add(rootId)
        var changed = true
        while (changed) {
            changed = false
            for (l in layers) {
                val pid = l.parentId
                if (pid != null && pid in ids && l.id !in ids) {
                    ids.add(l.id)
                    changed = true
                }
            }
        }
        return ids
    }

    fun mergeVisible(doc: KromaDocument, mergedBitmap: Bitmap?): KromaDocument {
        val mergedIds = doc.layers
            .filter { !isGroup(it) && it.visible && isEffectivelyVisible(doc.layers, it.id) }
            .map { it.id }
            .toSet()
        val remaining = doc.layers.filter { it.id !in mergedIds }
        val remainingIds = remaining.map { it.id }.toSet()
        val keptGroups = remaining.filter { isGroup(it) }.filter { g ->
            !isEffectivelyVisible(doc.layers, g.id) ||
                remaining.any { other -> other.parentId == g.id } ||
                remaining.any { other ->
                    var pid = other.parentId
                    var guard = 0
                    var found = false
                    while (pid != null && guard < 64) {
                        if (pid == g.id) { found = true; break }
                        pid = doc.layers.firstOrNull { it.id == pid }?.parentId
                        guard++
                    }
                    found
                }
        }.map { it.id }.toSet()
        val kept = remaining.filter { l ->
            !isGroup(l) || l.id in keptGroups
        }
        // Make sure any kept non-group whose parent group was dropped becomes top-level only if needed.
        val keptIds = kept.map { it.id }.toSet()
        val normalized = kept.map { l ->
            if (l.parentId != null && l.parentId !in keptIds) l.copy(parentId = null) else l
        }
        val mergedNode = LayerNode(name = "Gabungan Visible", kind = LayerKind.RASTER, bitmap = mergedBitmap)
        return doc.copy(layers = normalized + mergedNode)
    }

    fun deleteLayer(doc: KromaDocument, layerId: String): KromaDocument {
        val toRemove = subtreeIds(doc.layers, layerId)
        if (toRemove.isEmpty()) return doc
        return doc.copy(layers = doc.layers.filterNot { it.id in toRemove })
    }

    private fun deepCopyNode(node: LayerNode): LayerNode = node.copy(
        bitmap = node.bitmap?.takeIf { !it.isRecycled }?.let { it.copy(Bitmap.Config.ARGB_8888, true) },
        mask = node.mask?.let { m ->
            m.copy(bitmap = m.bitmap?.takeIf { !it.isRecycled }?.let { it.copy(Bitmap.Config.ARGB_8888, true) })
        },
        gradientColors = node.gradientColors.copyOf()
    )

    /** Clones a subtree with fresh ids, preserving internal hierarchy. Returns (clones in original order, id map). */
    fun cloneSubtree(layers: List<LayerNode>, rootId: String): Pair<List<LayerNode>, Map<String, String>> {
        val ids = subtreeIds(layers, rootId)
        if (ids.isEmpty()) return emptyList<LayerNode>() to emptyMap()
        val idMap = ids.associateWith { UUID.randomUUID().toString() }
        val clones = layers.filter { it.id in ids }.map { original ->
            val newId = idMap.getValue(original.id)
            val newParent = if (original.id == rootId) original.parentId else original.parentId?.let { idMap[it] ?: it }
            deepCopyNode(original).copy(id = newId, parentId = newParent)
        }
        return clones to idMap
    }

    fun duplicateLayer(doc: KromaDocument, layerId: String): Pair<KromaDocument, String> {
        val original = doc.layers.firstOrNull { it.id == layerId } ?: return doc to layerId
        val ids = subtreeIds(doc.layers, layerId)
        val cloneMap = ids.associateWith { UUID.randomUUID().toString() }
        val cloned = doc.layers.filter { it.id in ids }.map { node ->
            val newId = cloneMap.getValue(node.id)
            val newParent = if (node.id == layerId) node.parentId else node.parentId?.let { cloneMap[it] ?: it }
            deepCopyNode(node).copy(
                id = newId,
                name = if (node.id == layerId) "${node.name} Copy" else node.name,
                parentId = newParent
            )
        }
        val list = doc.layers.toMutableList()
        val insertAfter = list.indices.lastOrNull { list[it].id in ids } ?: return doc to layerId
        list.addAll(insertAfter + 1, cloned)
        return doc.copy(layers = list) to cloneMap.getValue(original.id)
    }

    fun moveLayerOrder(doc: KromaDocument, layerId: String, delta: Int): KromaDocument {
        if (delta == 0) return doc
        val layer = doc.layers.firstOrNull { it.id == layerId } ?: return doc
        val siblings = doc.layers.filter { it.parentId == layer.parentId }
        val sibIdx = siblings.indexOfFirst { it.id == layerId }
        if (sibIdx < 0) return doc
        val targetIdx = (sibIdx + delta).coerceIn(0, siblings.lastIndex)
        if (targetIdx == sibIdx) return doc
        val target = siblings[targetIdx]
        val movingIds = subtreeIds(doc.layers, layerId)
        val targetIds = subtreeIds(doc.layers, target.id)
        val moving = doc.layers.filter { it.id in movingIds }
        val rest = doc.layers.filterNot { it.id in movingIds }.toMutableList()
        val targetIndices = rest.indices.filter { rest[it].id in targetIds }
        val insertAt = if (delta > 0) {
            (targetIndices.maxOrNull() ?: rest.size - 1) + 1
        } else {
            targetIndices.minOrNull() ?: 0
        }
        rest.addAll(insertAt.coerceIn(0, rest.size), moving)
        return doc.copy(layers = rest)
    }

    /** Returns a clipboard subtree (root first, root parentId = null). */
    fun copySubtree(layers: List<LayerNode>, layerId: String): List<LayerNode> {
        val ids = subtreeIds(layers, layerId)
        if (ids.isEmpty()) return emptyList()
        val idMap = ids.associateWith { UUID.randomUUID().toString() }
        val root = layers.firstOrNull { it.id == layerId } ?: return emptyList()
        val ordered = listOf(root) + layers.filter { it.id in ids && it.id != layerId }
        return ordered.map { node ->
            val isRoot = node.id == layerId
            deepCopyNode(node).copy(
                id = idMap.getValue(node.id),
                parentId = if (isRoot) null else node.parentId?.let { idMap[it] ?: it }
            )
        }
    }

    fun pasteSubtree(doc: KromaDocument, clipboard: List<LayerNode>): Pair<KromaDocument, String?> {
        if (clipboard.isEmpty()) return doc to null
        val idMap = clipboard.associate { it.id to UUID.randomUUID().toString() }
        val pasted = clipboard.map { node ->
            val oldParent = node.parentId
            deepCopyNode(node).copy(
                id = idMap.getValue(node.id),
                parentId = if (oldParent == null) null else idMap[oldParent],
                name = if (oldParent == null) "${node.name} Copy" else node.name
            )
        }
        val rootOldId = clipboard.firstOrNull { it.parentId == null }?.id ?: clipboard.first().id
        return doc.copy(layers = doc.layers + pasted) to idMap[rootOldId]
    }
}
