package com.example

import com.example.engine.render.MemoryBudget
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryBudgetTest {
    @Test
    fun allocateWithinBudget() {
        MemoryBudget.reset()
        MemoryBudget.configure(1000, 1000)
        assertTrue(MemoryBudget.allocate(500))
        assertTrue(MemoryBudget.allocate(500))
        assertFalse(MemoryBudget.allocate(1))
    }

    @Test
    fun releaseFreesBudget() {
        MemoryBudget.reset()
        MemoryBudget.configure(1000, 1000)
        MemoryBudget.allocate(900)
        MemoryBudget.release(400)
        assertTrue(MemoryBudget.allocate(400))
    }

    @Test
    fun resetClears() {
        MemoryBudget.reset()
        MemoryBudget.configure(1000, 1000)
        MemoryBudget.allocate(900)
        MemoryBudget.reset()
        assertTrue(MemoryBudget.allocate(900))
    }
}