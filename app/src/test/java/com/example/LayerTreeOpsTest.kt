package com.example

import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerTreeOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerTreeOpsTest {

    private fun node(id: String, kind: LayerKind = LayerKind.RASTER, parent: String? = null, visible: Boolean = true) =
        LayerNode(id = id, name = id, kind = kind, parentId = parent, visible = visible)

    private fun doc(vararg layers: LayerNode) = KromaDocument(
        id = "doc_tree",
        name = "Tree",
        width = 16,
        height = 16,
        layers = layers.toList()
    )

    @Test
    fun mergeVisiblePreservesHiddenGroupAndAllChildrenInHierarchy() {
        val hiddenGroup = node("hidden_group", LayerKind.GROUP, visible = false)
        val hiddenChild = node("hidden_child", parent = "hidden_group")
        val visibleGroup = node("visible_group", LayerKind.GROUP)
        val visibleChild = node("visible_child", parent = "visible_group")
        val hiddenLeaf = node("hidden_leaf", visible = false)
        val visibleLeaf = node("visible_leaf")
        val merged = LayerTreeOps.mergeVisible(
            doc(visibleLeaf, hiddenGroup, hiddenChild, visibleGroup, visibleChild, hiddenLeaf),
            null
        )
        val byId = merged.layers.associateBy { it.id }
        assertNull("merged visible leaf must be removed", byId["visible_leaf"])
        assertNull("visible child inside visible group is merged", byId["visible_child"])
        assertNull("visible group with only merged children is removed", byId["visible_group"])
        assertNotNull("hidden group must stay", byId["hidden_group"])
        assertNotNull("hidden child must stay", byId["hidden_child"])
        assertEquals("hidden_group", byId["hidden_child"]!!.parentId)
        assertNotNull("hidden leaf must stay", byId["hidden_leaf"])
        val mergedNode = merged.layers.last()
        assertEquals("Gabungan Visible", mergedNode.name)
        assertEquals(LayerKind.RASTER, mergedNode.kind)
    }

    @Test
    fun mergeVisibleKeepsVisibleGroupWithHiddenChild() {
        val g = node("g", LayerKind.GROUP)
        val hiddenChild = node("hc", parent = "g", visible = false)
        val visibleChild = node("vc", parent = "g")
        val merged = LayerTreeOps.mergeVisible(doc(g, hiddenChild, visibleChild), null)
        val byId = merged.layers.associateBy { it.id }
        assertNotNull(byId["g"])
        assertEquals("g", byId["hc"]!!.parentId)
        assertNull(byId["vc"])
    }

    @Test
    fun deleteGroupRemovesWholeSubtree() {
        val g = node("g", LayerKind.GROUP)
        val c1 = node("c1", parent = "g")
        val inner = node("inner", LayerKind.GROUP, parent = "g")
        val c2 = node("c2", parent = "inner")
        val other = node("other")
        val next = LayerTreeOps.deleteLayer(doc(g, c1, inner, c2, other), "g")
        assertEquals(listOf("other"), next.layers.map { it.id })
    }

    @Test
    fun duplicateGroupCopiesWholeSubtreeWithNewIdsAndParents() {
        val g = node("g", LayerKind.GROUP)
        val c1 = node("c1", parent = "g")
        val inner = node("inner", LayerKind.GROUP, parent = "g")
        val c2 = node("c2", parent = "inner")
        val (next, newRoot) = LayerTreeOps.duplicateLayer(doc(g, c1, inner, c2), "g")
        assertEquals(8, next.layers.size)
        val copyRoot = next.layers.first { it.id == newRoot }
        assertEquals(LayerKind.GROUP, copyRoot.kind)
        assertEquals("g Copy", copyRoot.name)
        val copies = next.layers.filter { it.id !in setOf("g", "c1", "inner", "c2") }
        assertEquals(4, copies.size)
        val copyInner = copies.first { it.kind == LayerKind.GROUP && it.id != newRoot }
        assertEquals(newRoot, copyInner.parentId)
        val copiedLeaf = copies.first { it.name == "c2" }
        assertEquals(copyInner.id, copiedLeaf.parentId)
        assertTrue(copies.map { it.id }.distinct().size == 4)
    }

    @Test
    fun moveGroupOrderMovesItsWholeSubtree() {
        val g1 = node("g1", LayerKind.GROUP)
        val g1child = node("g1c", parent = "g1")
        val g2 = node("g2", LayerKind.GROUP)
        val g2child = node("g2c", parent = "g2")
        val top = node("top")
        val start = doc(g1, g1child, g2, g2child, top)
        val movedUp = LayerTreeOps.moveLayerOrder(start, "g1", 1)
        val siblingsAfter = movedUp.layers.filter { it.parentId == null }.map { it.id }
        assertEquals(listOf("g2", "g1", "top"), siblingsAfter)
        // Children remain attached to their group
        val byId = movedUp.layers.associateBy { it.id }
        assertEquals("g1", byId["g1c"]!!.parentId)
        assertEquals("g2", byId["g2c"]!!.parentId)

        // Move down within a group's children
        val childStart = doc(g1, g1child, node("g1d", parent = "g1"))
        val childMoved = LayerTreeOps.moveLayerOrder(childStart, "g1c", 1)
        assertEquals(
            listOf("g1d", "g1c"),
            childMoved.layers.filter { it.parentId == "g1" }.map { it.id }
        )
    }

    @Test
    fun copyAndPasteGroupCarriesAllContentsWithFreshIds() {
        val g = node("g", LayerKind.GROUP)
        val c1 = node("c1", parent = "g")
        val inner = node("inner", LayerKind.GROUP, parent = "g")
        val c2 = node("c2", parent = "inner")
        val source = doc(g, c1, inner, c2)
        val clip = LayerTreeOps.copySubtree(source.layers, "g")
        assertEquals(4, clip.size)
        assertNull(clip.first().parentId)
        val (pasted, pastedRoot) = LayerTreeOps.pasteSubtree(source, clip)
        assertEquals(8, pasted.layers.size)
        val copyRoot = pasted.layers.first { it.id == pastedRoot }
        assertEquals(LayerKind.GROUP, copyRoot.kind)
        assertNull(copyRoot.parentId)
        val copyInner = pasted.layers.first { it.kind == LayerKind.GROUP && it.id !in setOf("g", "inner") && it.id != pastedRoot }
        assertEquals(pastedRoot, copyInner.parentId)
        val copiedLeaf = pasted.layers.first { it.name == "c2" && it.id != "c2" }
        assertEquals(copyInner.id, copiedLeaf.parentId)
    }
}
