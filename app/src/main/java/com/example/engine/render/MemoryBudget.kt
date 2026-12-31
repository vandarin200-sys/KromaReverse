package com.example.engine.render

/**
 * Simple memory budget manager (P1). Tracks decoded pixel counts and provides
 * eviction decisions based on available memory. Does not own resources; callers
 * must release them.
 */
object MemoryBudget {

    data class Budget(
        val maxDecodedPixels: Long,
        val maxNativeHeapBytes: Long
    )

    private var budget: Budget = Budget(
        maxDecodedPixels = 256L * 1024 * 1024, // ~256 MP default
        maxNativeHeapBytes = 512L * 1024 * 1024
    )
    private var decodedPixels: Long = 0L

    fun configure(maxDecodedPixels: Long, maxNativeHeapBytes: Long) {
        budget = Budget(maxDecodedPixels.coerceAtLeast(1L), maxNativeHeapBytes.coerceAtLeast(1L))
    }

    fun currentBudget(): Budget = budget
    fun decodedPixelCount(): Long = decodedPixels

    /** Returns true if [pixels] can be allocated within budget. */
    fun canAllocate(pixels: Long): Boolean {
        if (pixels < 0) return false
        return decodedPixels + pixels <= budget.maxDecodedPixels
    }

    /** Records an allocation of [pixels]. Returns false if over budget. */
    fun allocate(pixels: Long): Boolean {
        if (!canAllocate(pixels)) return false
        decodedPixels += pixels
        return true
    }

    /** Records a release of [pixels]. */
    fun release(pixels: Long) {
        decodedPixels = (decodedPixels - pixels).coerceAtLeast(0L)
    }

    /** Resets all tracking (e.g. document close). */
    fun reset() {
        decodedPixels = 0L
    }
}