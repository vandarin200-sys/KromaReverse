package com.example.engine.retouch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeTransformGeometryTest {
    private val base = FreeTransformGeometry(left = 100f, top = 50f, width = 200f, height = 100f)

    private fun assertPoint(x: Float, y: Float, p: TPoint) {
        assertEquals(x, p.x, 0.05f)
        assertEquals(y, p.y, 0.05f)
    }

    @Test
    fun identityMapsContentOntoItself() {
        assertTrue(base.isIdentity())
        for (smooth in listOf(true, false)) {
            val g = base.copy(smooth = smooth)
            assertPoint(100f, 50f, g.map(0f, 0f))
            assertPoint(300f, 150f, g.map(1f, 1f))
            assertPoint(150f, 75f, g.map(0.25f, 0.25f))
        }
    }

    @Test
    fun rotationTurnsAboutTheCentre() {
        val g = base.copy(angleDeg = 90f)
        assertPoint(250f, 0f, g.map(0f, 0f))
        assertPoint(200f, 100f, g.map(0.5f, 0.5f))
    }

    @Test
    fun draggedCornerAndMeshPointLandWhereTheyAreDropped() {
        val moved = base.copy(moveX = 10f, scale = 1.5f, angleDeg = 30f)
        val warped = moved.withCorners(mapOf(1 to TPoint(1.3f, -0.2f)))
        assertPoint(warped.cornerDoc(1).x, warped.cornerDoc(1).y, warped.map(1f, 0f))
        for (perspective in listOf(true, false)) {
            val g = warped.copy(perspective = perspective)
            val target = TPoint(g.meshDoc(5).x + 12f, g.meshDoc(5).y - 7f)
            val next = g.withMeshPoint(5, target)
            assertPoint(target.x, target.y, next.meshDoc(5))
        }
    }

    @Test
    fun foldedQuadIsRejected() {
        assertEquals(base, base.withCorners(mapOf(0 to TPoint(2f, 2f))))
    }

    @Test
    fun changingDivisionsKeepsAnUntouchedMeshUntouched() {
        val g = base.withDivisions(5, 2)
        assertEquals(18, g.mesh.size)
        assertTrue(g.isIdentity())
    }
}
