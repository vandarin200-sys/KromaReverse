package com.example

import com.example.engine.render.TileGrid
import android.graphics.RectF
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TileGridTest {

    @Test
    fun createProducesExpectedTileCount() {
        val g = TileGrid.create(512, 512, 256)
        assertEquals(2, g.cols)
        assertEquals(2, g.rows)
        assertEquals(4, g.tiles.flatten().size)
    }

    @Test
    fun allTilesDirtyOnCreate() {
        val g = TileGrid.create(256, 256, 128)
        assertTrue(TileGrid.dirtyTiles(g).size == 4)
    }

    @Test
    fun markDirtyOnlyAffectsIntersectingTiles() {
        val g = TileGrid.create(512, 512, 256)
        TileGrid.clearDirty(g, TileGrid.dirtyTiles(g).map { it.coord })
        // dirty count 0
        assertEquals(0, TileGrid.dirtyTiles(g).size)
        TileGrid.markDirty(g, RectF(0f, 0f, 10f, 10f))
        assertEquals(1, TileGrid.dirtyTiles(g).size)
    }

    @Test
    fun markAllDirtyDirtiesEverything() {
        val g = TileGrid.create(256, 256, 256)
        TileGrid.clearDirty(g, TileGrid.dirtyTiles(g).map { it.coord })
        TileGrid.markAllDirty(g)
        assertEquals(1, TileGrid.dirtyTiles(g).size)
    }

    @Test
    fun dirtyTileVersionIncrements() {
        val g = TileGrid.create(256, 256, 256)
        TileGrid.clearDirty(g, TileGrid.dirtyTiles(g).map { it.coord })
        val before = g.tiles[0][0].version
        TileGrid.markDirty(g, RectF(0f, 0f, 5f, 5f))
        assertTrue(g.tiles[0][0].version > before)
    }
}