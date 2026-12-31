package com.example

import com.example.engine.render.DocumentInvalidationManager
import com.example.engine.render.DocumentInvalidationManager.InvalidationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentInvalidationManagerTest {

    @Test
    fun submitAssignsMonotonicVersions() {
        DocumentInvalidationManager.clearAll()
        val a = DocumentInvalidationManager.submit("doc1", InvalidationType.PIXEL_DIRTY)
        val b = DocumentInvalidationManager.submit("doc1", InvalidationType.MASK_DIRTY)
        assertTrue(b.version > a.version)
    }

    @Test
    fun latestForReturnsNewestRequest() {
        DocumentInvalidationManager.clearAll()
        DocumentInvalidationManager.submit("doc2", InvalidationType.PIXEL_DIRTY)
        val second = DocumentInvalidationManager.submit("doc2", InvalidationType.STYLE_DIRTY)
        val latest = DocumentInvalidationManager.latestFor("doc2")
        assertEquals(second.version, latest?.version)
        assertEquals(InvalidationType.STYLE_DIRTY, latest?.type)
    }

    @Test
    fun isStaleDetectsOlderRequest() {
        DocumentInvalidationManager.clearAll()
        val old = DocumentInvalidationManager.submit("doc3", InvalidationType.PIXEL_DIRTY)
        DocumentInvalidationManager.submit("doc3", InvalidationType.GEOMETRY_DIRTY)
        assertTrue(DocumentInvalidationManager.isStale(old))
    }

    @Test
    fun isStaleFalseForLatest() {
        DocumentInvalidationManager.clearAll()
        val req = DocumentInvalidationManager.submit("doc4", InvalidationType.TEXT_DIRTY)
        assertFalse(DocumentInvalidationManager.isStale(req))
    }

    @Test
    fun clearRemovesDocument() {
        DocumentInvalidationManager.clearAll()
        DocumentInvalidationManager.submit("doc5", InvalidationType.VISIBILITY_DIRTY)
        DocumentInvalidationManager.clear("doc5")
        assertEquals(null, DocumentInvalidationManager.latestFor("doc5"))
    }

    @Test
    fun coalescingKeepsLatestPerDocument() {
        DocumentInvalidationManager.clearAll()
        DocumentInvalidationManager.submit("a", InvalidationType.PIXEL_DIRTY)
        DocumentInvalidationManager.submit("b", InvalidationType.PIXEL_DIRTY)
        val aLatest = DocumentInvalidationManager.latestFor("a")
        val bLatest = DocumentInvalidationManager.latestFor("b")
        assertEquals("a", aLatest?.docId)
        assertEquals("b", bLatest?.docId)
    }
}