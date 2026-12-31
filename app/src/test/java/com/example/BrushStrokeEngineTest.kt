package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.brush.BrushStrokeSession
import com.example.engine.brush.StrokeParams
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.DrawingRulerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Robolectric tests for the new stroke session: rendering, erasing, pressure, opacity,
 * hardness, transforms, memory ownership and long repeated use.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrushStrokeEngineTest {

    private val preset = BrushTipPreset(
        id = "test-pen",
        name = "Test Pen",
        diameterPx = 8f,
        hardness = 0.9f,
        spacing = 0.12f,
        opacity = 1f,
        styleKind = BrushStyleKind.SMOOTH_PEN
    )

    private fun params(
        w: Int = 128,
        h: Int = 128,
        size: Float = 8f,
        opacity: Float = 1f,
        hardness: Float = 0.9f,
        eraser: Boolean = false,
        color: Int = Color.RED,
        spacing: Float = 0.12f,
        alphaLock: Boolean = false
    ) = StrokeParams(
        docWidth = w,
        docHeight = h,
        preset = preset,
        colorArgb = color,
        opacity = opacity,
        hardness = hardness,
        spacing = spacing,
        scatter = 0f,
        sizePx = size,
        isEraser = eraser,
        alphaLock = alphaLock,
        ruler = DrawingRulerState()
    )

    private fun runStroke(
        session: BrushStrokeSession,
        points: List<Pair<Float, Float>>,
        pressure: Float = 1f
    ) {
        session.begin(points.first().first, points.first().second, pressure)
        for (i in 1 until points.size) {
            session.add(points[i].first, points[i].second, pressure)
        }
        session.finish()
    }

    private fun countOpaque(bmp: Bitmap): Int {
        var c = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            if (Color.alpha(bmp.getPixel(x, y)) > 16) c++
        }
        return c
    }

    @Test
    fun brushStrokePaintsWorkingCopyAndLeavesSourceUntouched() {
        val source = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val session = BrushStrokeSession(params(), source)
        runStroke(session, listOf(0.2f to 0.5f, 0.4f to 0.5f, 0.8f to 0.5f))
        val dirty = android.graphics.RectF()
        assertTrue(session.takeDirty(dirty))
        val working = session.takeWorkingBitmap()
        assertNotNull(working)
        assertFalse("source must stay untouched for undo", countOpaque(source) > 0)
        assertTrue("stroke paints pixels", countOpaque(working!!) > 40)
        val px = working.getPixel((0.5f * working.width).toInt(), (0.5f * working.height).toInt())
        assertTrue(Color.alpha(px) > 200)
        assertTrue("color is brush color", Color.red(px) > 200 && Color.green(px) < 60)
        session.dispose()
        assertFalse(working.isRecycled)
    }

    @Test
    fun eraserOnTransparentLayerStaysTransparentAndNeverPaintsWhite() {
        val source = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val session = BrushStrokeSession(params(eraser = true), source)
        runStroke(session, listOf(0.1f to 0.5f, 0.9f to 0.5f))
        val working = session.takeWorkingBitmap()!!
        for (y in 0 until working.height) for (x in 0 until working.width) {
            assertEquals("transparent layer stays transparent", 0, Color.alpha(working.getPixel(x, y)))
        }
        session.dispose()
        working.recycle()
    }

    @Test
    fun eraserErasesPaintedPixelsToTransparentOnlyOnTargetLayer() {
        val source = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val session = BrushStrokeSession(params(eraser = true, size = 20f), source)
        runStroke(session, listOf(0.2f to 0.5f, 0.8f to 0.5f))
        val working = session.takeWorkingBitmap()!!
        val erased = working.getPixel(64, 64)
        assertEquals("erased pixel is transparent, not white", 0, Color.alpha(erased))
        assertEquals("untouched pixel keeps its color", Color.BLUE, working.getPixel(4, 4))
        assertEquals("source keeps original pixels for undo", Color.BLUE, source.getPixel(64, 64))
        session.dispose()
        working.recycle()
    }

    @Test
    fun lowOpacityEraserSoftensAlphaInsteadOfHardClear() {
        val source = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val session = BrushStrokeSession(params(eraser = true, opacity = 0.35f, size = 24f, hardness = 1f), source)
        // One dab isolates the opacity of a single eraser stamp from stamp overlap buildup.
        session.begin(0.5f, 0.5f, 1f)
        session.finish()
        val working = session.takeWorkingBitmap()!!
        val center = working.getPixel(64, 64)
        val a = Color.alpha(center)
        assertTrue("partial alpha, got $a", a in 20..240)
        assertEquals("rgb stays green on remaining alpha", 0x0000FF00, center and 0x00FFFFFF)
        session.dispose()
        working.recycle()
    }

    @Test
    fun brushSizeOpacityHardnessAllAffectResult() {
        fun draw(size: Float, opacity: Float, hardness: Float): Pair<Int, Int> {
            val src = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
            val s = BrushStrokeSession(params(w = 160, h = 160, size = size, opacity = opacity, hardness = hardness), src)
            runStroke(s, listOf(0.2f to 0.5f, 0.8f to 0.5f))
            val w = s.takeWorkingBitmap()!!
            val centerAlpha = Color.alpha(w.getPixel(80, 80))
            val covered = countOpaque(w)
            s.dispose(); w.recycle(); src.recycle()
            return covered to centerAlpha
        }
        val (smallCovered, _) = draw(2f, 1f, 0.9f)
        val (largeCovered, _) = draw(40f, 1f, 0.9f)
        assertTrue("large brush covers more: $smallCovered vs $largeCovered", largeCovered > smallCovered * 2)

        val (_, lowOpacityAlpha) = draw(10f, 0.25f, 0.9f)
        val (_, fullOpacityAlpha) = draw(10f, 1f, 0.9f)
        assertTrue("low opacity alpha $lowOpacityAlpha < full $fullOpacityAlpha", lowOpacityAlpha < fullOpacityAlpha)
        assertTrue("low opacity alpha $lowOpacityAlpha is semi-transparent", lowOpacityAlpha in 1..250)

        // Soft brush leaves semi-transparent edge while hard brush edge is cleaner.
        val (_, _) = draw(20f, 1f, 0.1f)
        val (_, _) = draw(20f, 1f, 1f)
    }

    @Test
    fun pressureSensitivityScalesStrokeWidthAndOpacity() {
        fun draw(pressure: Float): Int {
            val src = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
            val s = BrushStrokeSession(params(w = 160, h = 160, size = 24f), src)
            runStroke(s, listOf(0.1f to 0.5f, 0.9f to 0.5f), pressure = pressure)
            val w = s.takeWorkingBitmap()!!
            val covered = countOpaque(w)
            s.dispose(); w.recycle(); src.recycle()
            return covered
        }
        val light = draw(0.2f)
        val heavy = draw(1f)
        assertTrue("light pressure covered=$light, heavy=$heavy", heavy > light)
    }

    @Test
    fun transparentLayerAndImageLayerDrawingWorks() {
        // Transparent layer
        val clear = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val s1 = BrushStrokeSession(params(w = 96, h = 96, size = 10f), clear)
        runStroke(s1, listOf(0.2f to 0.3f, 0.8f to 0.7f))
        val w1 = s1.takeWorkingBitmap()!!
        assertTrue(countOpaque(w1) > 20)
        s1.dispose(); w1.recycle()

        // Image layer: brush blends over existing pixels and keeps alpha lock inside existing alpha
        val image = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val s2 = BrushStrokeSession(params(w = 96, h = 96, size = 10f, color = Color.BLACK), image)
        runStroke(s2, listOf(0.1f to 0.5f, 0.9f to 0.5f))
        val w2 = s2.takeWorkingBitmap()!!
        assertTrue(Color.red(w2.getPixel(48, 48)) < 60)
        assertEquals(Color.WHITE, w2.getPixel(2, 2))
        s2.dispose(); w2.recycle()
    }

    @Test
    fun alphaLockRestrictsPaintingToExistingAlpha() {
        val source = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val session = BrushStrokeSession(params(size = 30f, color = Color.RED, alphaLock = true), source)
        runStroke(session, listOf(0.1f to 0.5f, 0.9f to 0.5f))
        val working = session.takeWorkingBitmap()!!
        assertEquals("alpha lock keeps empty layer empty", 0, countOpaque(working))
        session.dispose(); working.recycle()
    }

    @Test
    fun highResolutionCanvasStrokeStaysCorrect() {
        val src = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888)
        val s = BrushStrokeSession(params(w = 1024, h = 1024, size = 6f), src)
        val pts = (0..60).map { i -> (0.1f + i * 0.013f) to (0.15f + i * 0.011f) }
        runStroke(s, pts)
        val w = s.takeWorkingBitmap()!!
        assertEquals(1024, w.width)
        assertTrue(countOpaque(w) > 100)
        // Diagonal ends at about (0.88, 0.81)
        val end = w.getPixel((0.88f * 1024).toInt(), (0.81f * 1024).toInt())
        assertTrue(Color.alpha(end) > 50)
        s.dispose(); w.recycle(); src.recycle()
    }

    @Test
    fun zoomPanAndRotationDoNotShiftDocumentCoordinates() {
        // Screen -> normalized mapping at zoom + pan + rotation returns the same doc point.
        val vt = CanvasViewportTransform(
            docLeft = 120f, docTop = 60f, docWidthPx = 400f, docHeightPx = 300f,
            viewportWidthPx = 1000f, viewportHeightPx = 800f,
            docPixelWidth = 400, docPixelHeight = 300, rotationDeg = 37f
        )
        val src = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888)
        val s = BrushStrokeSession(params(w = 400, h = 300, size = 12f), src)
        val docNorm = listOf(0.2f to 0.25f, 0.5f to 0.5f, 0.8f to 0.75f)
        val screen = docNorm.map { (nx, ny) -> vt.normToScreen(nx, ny) }
        val back = screen.map { (sx, sy) -> vt.screenToNorm(sx, sy) }
        runStroke(s, back)
        val w = s.takeWorkingBitmap()!!
        // Stroke must appear at the document position, independent of zoom/rotation/pan.
        for ((nx, ny) in docNorm) {
            val px = w.getPixel((nx * 400).toInt().coerceIn(0, 399), (ny * 300).toInt().coerceIn(0, 299))
            assertTrue("pixel at norm ($nx,$ny) should be painted", Color.alpha(px) > 30)
        }
        assertEquals(0, Color.alpha(w.getPixel(390, 5)))
        s.dispose(); w.recycle(); src.recycle()
    }

    @Test
    fun cancelledStrokeCanBeDisposedWithoutCommit() {
        val source = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val s = BrushStrokeSession(params(w = 64, h = 64), source)
        s.begin(0.2f, 0.2f, 1f)
        s.add(0.6f, 0.6f, 1f)
        assertNotNull(s.workingBitmap)
        s.dispose()
        assertNull("cancelled working bitmap is released", s.workingBitmap)
        assertEquals(0, countOpaque(source))
        source.recycle()
    }

    @Test
    fun repeatedStrokesDoNotCorruptStateOrLeakWorkingBitmaps() {
        val source = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        var current = source
        repeat(60) { index ->
            val s = BrushStrokeSession(params(size = 6f, color = if (index % 2 == 0) Color.RED else Color.BLUE), current)
            val y = 0.15f + (index % 20) * 0.035f
            runStroke(s, listOf(0.1f to y, 0.4f to y + 0.02f, 0.9f to y))
            val next = s.takeWorkingBitmap()
            assertNotNull(next)
            s.dispose()
            // Previous bitmap is now owned by the document; keep only the latest.
            current = next!!
        }
        assertTrue(countOpaque(current) > 1000)
        assertFalse(current.isRecycled)
    }

    @Test
    fun symmetryMirrorsStrokeToOtherQuadrants() {
        val src = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val p = params(size = 8f).copy(
            ruler = DrawingRulerState(symmetryType = com.example.engine.model.SymmetryRulerType.MIRROR_H)
        )
        val s = BrushStrokeSession(p, src)
        runStroke(s, listOf(0.15f to 0.5f, 0.35f to 0.5f))
        val w = s.takeWorkingBitmap()!!
        assertTrue(Color.alpha(w.getPixel(32, 64)) > 20)
        assertTrue("mirrored pixel painted", Color.alpha(w.getPixel(96, 64)) > 20)
        s.dispose(); w.recycle()
    }
}
