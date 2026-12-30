package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.CropOps
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerMask
import com.example.engine.model.LayerNode
import com.example.engine.model.TextBoxState
import com.example.engine.shader.CompositorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasAuditTest {

    @Test
    fun viewportTransformHonorsRotationForPointAndDeltaConversion() {
        val vt = CanvasViewportTransform(
            docLeft = 100f,
            docTop = 50f,
            docWidthPx = 200f,
            docHeightPx = 100f,
            viewportWidthPx = 800f,
            viewportHeightPx = 600f,
            docPixelWidth = 100,
            docPixelHeight = 50,
            rotationDeg = 90f
        )
        val (sx, sy) = vt.normToScreen(1f, 0f)
        assertEquals(250f, sx, 0.01f)
        assertEquals(200f, sy, 0.01f)
        val (nx, ny) = vt.screenToNorm(sx, sy)
        assertEquals(1f, nx, 1e-4f)
        assertEquals(0f, ny, 1e-4f)

        val (dx, dy) = vt.screenDeltaToNorm(0f, 10f)
        assertEquals(0.05f, dx, 1e-4f)
        assertEquals(0f, dy, 1e-4f)

        val vt0 = vt.copy(rotationDeg = 0f)
        val (rx, ry) = vt0.normToScreen(0.25f, 0.75f)
        val (rbackX, rbackY) = vt0.screenToNorm(rx, ry)
        assertEquals(0.25f, rbackX, 1e-4f)
        assertEquals(0.75f, rbackY, 1e-4f)
    }

    @Test
    fun cropKeepsLayerBitmapIntactAndShiftsOffset() {
        val bmp = Bitmap.createBitmap(20, 10, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.RED)
        val layer = LayerNode(
            id = "l",
            name = "Small",
            kind = LayerKind.RASTER,
            bitmap = bmp,
            offsetX = 30,
            offsetY = 40
        )
        val cropped = CropOps.cropLayers(listOf(layer), 100, 100, 10, 20, 60, 50).single()
        assertSame(bmp, cropped.bitmap)
        assertEquals(20, cropped.bitmap!!.width)
        assertEquals(10, cropped.bitmap!!.height)
        assertEquals(20, cropped.offsetX)
        assertEquals(20, cropped.offsetY)
        assertEquals(Color.RED, cropped.bitmap!!.getPixel(0, 0))

        val doc = KromaDocument(
            id = "crop_doc",
            name = "Crop",
            width = 60,
            height = 50,
            layers = listOf(cropped)
        )
        val out = CompositorEngine.composite(doc, emptyMap(), maxDim = 60, showFallbackWireframe = false)
        assertEquals(255, Color.alpha(out.getPixel(20, 20)))
        assertEquals(0, Color.alpha(out.getPixel(19, 20)))
        assertEquals(255, Color.alpha(out.getPixel(39, 29)))
        assertEquals(0, Color.alpha(out.getPixel(40, 29)))
    }

    @Test
    fun cropExpansionPreservesPixelsOutsideNewCanvasBounds() {
        val bmp = Bitmap.createBitmap(10, 8, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.GREEN)
        val layer = LayerNode(
            id = "l",
            name = "Small",
            kind = LayerKind.RASTER,
            bitmap = bmp,
            offsetX = 20,
            offsetY = 30
        )
        // Crop smaller than the original document; pixels outside stay in the bitmap.
        val cropped = CropOps.cropLayers(listOf(layer), 100, 100, 20, 30, 15, 12).single()
        assertSame(bmp, cropped.bitmap)
        assertEquals(0, cropped.offsetX)
        assertEquals(0, cropped.offsetY)
        assertEquals(Color.GREEN, cropped.bitmap!!.getPixel(9, 7))
    }

    @Test
    fun cropRedrawsMaskToNewCanvasAndRemapsTextCenter() {
        val maskBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        maskBmp.eraseColor(Color.BLACK)
        maskBmp.setPixel(30, 40, Color.WHITE)
        val text = LayerNode(
            id = "t",
            name = "Text",
            kind = LayerKind.TYPE_LAYER,
            textState = TextBoxState(text = "HI", centerNormX = 0.5f, centerNormY = 0.5f, boxWidthNorm = 0.4f),
            mask = LayerMask(enabled = true, inverted = false, bitmap = maskBmp)
        )
        val cropped = CropOps.cropLayers(listOf(text), 100, 100, 10, 20, 60, 50).single()
        val m = cropped.mask!!.bitmap!!
        assertEquals(60, m.width)
        assertEquals(50, m.height)
        assertEquals(Color.WHITE, m.getPixel(20, 20))
        assertEquals(Color.BLACK, m.getPixel(0, 0))
        val ts = cropped.textState!!
        assertEquals(40f / 60f, ts.centerNormX, 1e-4f)
        assertEquals(30f / 50f, ts.centerNormY, 1e-4f)
        assertEquals(0, cropped.offsetX)
        assertEquals(0, cropped.offsetY)
        assertTrue(ts.boxWidthNorm > 0.6f)
    }
}
