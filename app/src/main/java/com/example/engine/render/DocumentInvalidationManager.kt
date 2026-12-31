package com.example.engine.render

import android.graphics.RectF
import java.util.concurrent.ConcurrentHashMap

/**
 * Centralized document invalidation manager (P0).
 *
 * Every tool reports changes through this manager instead of triggering a full
 * document recompose. The manager keeps the latest invalidation request per
 * document, coalesces rapid edits, and exposes a monotonic version so the render
 * scheduler can discard stale results.
 */
object DocumentInvalidationManager {

    enum class InvalidationType {
        PIXEL_DIRTY,
        MASK_DIRTY,
        GEOMETRY_DIRTY,
        STYLE_DIRTY,
        TEXT_DIRTY,
        BLEND_DIRTY,
        VISIBILITY_DIRTY,
        DOCUMENT_STRUCTURE_DIRTY
    }

    data class DirtyRegion(
        val rect: RectF,
        val layerIds: List<String> = emptyList(),
        val type: InvalidationType = InvalidationType.PIXEL_DIRTY
    )

    data class InvalidationRequest(
        val docId: String,
        val type: InvalidationType,
        val layerIds: List<String> = emptyList(),
        val region: RectF? = null,
        val issuedAtMs: Long = System.currentTimeMillis(),
        /** Monotonic version assigned on submit. Higher = newer. */
        val version: Long
    )

    private val latestByDoc = ConcurrentHashMap<String, InvalidationRequest>()
    private val versionCounter = java.util.concurrent.atomic.AtomicLong(0L)

    /** Submits an invalidation request. Coalesces: only the newest request per doc is kept. */
    fun submit(
        docId: String,
        type: InvalidationType,
        layerIds: List<String> = emptyList(),
        region: RectF? = null
    ): InvalidationRequest {
        val req = InvalidationRequest(
            docId = docId,
            type = type,
            layerIds = layerIds,
            region = region?.let { RectF(it) },
            issuedAtMs = System.currentTimeMillis(),
            version = versionCounter.incrementAndGet()
        )
        // Keep only the newest request per document.
        latestByDoc.merge(docId, req) { old, new -> if (new.version > old.version) new else old }
        return req
    }

    /** Returns the latest request for [docId], or null if none. */
    fun latestFor(docId: String): InvalidationRequest? = latestByDoc[docId]

    /** Returns true when [request] is older than the current latest for its document. */
    fun isStale(request: InvalidationRequest): Boolean {
        val latest = latestByDoc[request.docId] ?: return false
        return request.version < latest.version
    }

    /** Clears state for a document (e.g. on close). */
    fun clear(docId: String) {
        latestByDoc.remove(docId)
    }

    /** Clears all state. */
    fun clearAll() {
        latestByDoc.clear()
    }

    /** Combines (unions) dirty regions for a list of requests. */
    fun unionRegions(requests: List<InvalidationRequest>): RectF? {
        var result: RectF? = null
        for (r in requests) {
            val rect = r.region ?: continue
            if (result == null) result = RectF(rect) else result.union(rect)
        }
        return result
    }
}