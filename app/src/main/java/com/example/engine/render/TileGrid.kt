package com.example.engine.render

import android.graphics.Rect
import android.graphics.RectF

/**
 * Tile-based rendering support (P0). Pure data model: no rendering performed here.
 * Splits a document into fixed-size tiles and tracks dirty state per tile.
 */
object TileGrid {

    enum class TileSize(val px: Int) { S128(128), S256(256), S512(512) }

    data class TileCoord(val col: Int, val row: Int)

    data class Tile(
        val coord: TileCoord,
        val x: Int, val y: Int, val w: Int, val h: Int,
        var dirty: Boolean = true,
        var version: Long = 0L,
        var cacheKey: String = "",
        val layerIds: MutableSet<String> = mutableSetOf()
    )

    data class Grid(
        val docW: Int, val docH: Int, val tileSize: Int,
        val cols: Int, val rows: Int,
        val tiles: Array<Array<Tile>>
    )

    fun create(docW: Int, docH: Int, tileSize: Int = 256): Grid {
        val ts = tileSize.coerceAtLeast(32)
        val cols = (docW + ts - 1) / ts
        val rows = (docH + ts - 1) / ts
        val tiles = Array(rows) { r ->
            Array(cols) { c ->
                val x = c * ts
                val y = r * ts
                val w = minOf(ts, docW - x)
                val h = minOf(ts, docH - y)
                Tile(TileCoord(c, r), x, y, w, h, dirty = true, cacheKey = "t_${c}_${r}_0")
            }
        }
        return Grid(docW, docH, ts, cols, rows, tiles)
    }

    /** Marks tiles intersecting [rect] (document pixels) dirty. */
    fun markDirty(grid: Grid, rect: RectF, layerId: String? = null): List<TileCoord> {
        val out = mutableListOf<TileCoord>()
        val left = kotlin.math.floor(rect.left.toDouble()).toInt()
        val top = kotlin.math.floor(rect.top.toDouble()).toInt()
        val right = kotlin.math.ceil(rect.right.toDouble()).toInt().coerceAtLeast(left + 1)
        val bottom = kotlin.math.ceil(rect.bottom.toDouble()).toInt().coerceAtLeast(top + 1)
        val c0 = (left / grid.tileSize).coerceIn(0, grid.cols - 1)
        val c1 = ((right - 1).coerceAtLeast(0) / grid.tileSize).coerceIn(0, grid.cols - 1)
        val r0 = (top / grid.tileSize).coerceIn(0, grid.rows - 1)
        val r1 = ((bottom - 1).coerceAtLeast(0) / grid.tileSize).coerceIn(0, grid.rows - 1)
        for (rr in r0..r1) for (cc in c0..c1) {
            val t = grid.tiles[rr][cc]
            t.dirty = true
            t.version++
            if (layerId != null) t.layerIds.add(layerId)
            out.add(t.coord)
        }
        return out
    }

    /** Returns tiles currently dirty. */
    fun dirtyTiles(grid: Grid): List<Tile> {
        val out = mutableListOf<Tile>()
        for (r in grid.tiles) for (t in r) if (t.dirty) out.add(t)
        return out
    }

    /** Clears dirty flag for the given tiles (after render). */
    fun clearDirty(grid: Grid, coords: List<TileCoord>) {
        for (c in coords) {
            if (c.row in grid.tiles.indices && c.col in grid.tiles[c.row].indices) {
                grid.tiles[c.row][c.col].dirty = false
            }
        }
    }

    /** Marks all tiles dirty (e.g. document structure change). */
    fun markAllDirty(grid: Grid) {
        for (r in grid.tiles) for (t in r) { t.dirty = true; t.version++ }
    }
}