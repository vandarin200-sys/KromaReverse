package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.export.PsdExporter
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.parser.PsdParser
import com.example.engine.shader.CompositorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EngineLayerPlacementTest {

    @Test
    fun psdSmallLayerKeepsPositionAndSizeThroughCompositorAndRoundTrip() {
        val layerBmp = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)
        layerBmp.eraseColor(Color.rgb(220, 40, 30))
        val doc = KromaDocument(
            id = "doc_small_layer",
            name = "SmallLayer.psd",
            width = 1000,
            height = 1000,
            layers = listOf(
                LayerNode(
                    id = "l_small",
                    name = "Small",
                    kind = LayerKind.RASTER,
                    bitmap = layerBmp,
                    offsetX = 50,
                    offsetY = 60
                )
            )
        )

        val firstComposite = CompositorEngine.composite(doc, emptyMap(), maxDim = 1000, showFallbackWireframe = false)
        assertSmallLayerPlacement(firstComposite)

        val baos = ByteArrayOutputStream()
        val merged = CompositorEngine.composite(doc, emptyMap(), maxDim = 1000, showFallbackWireframe = false)
        PsdExporter.writeLayeredPsdV1(doc, merged, baos)
        val parsed = PsdParser.parse("SmallLayer.psd", baos.toByteArray()).getOrThrow()
        assertEquals(1000, parsed.width)
        assertEquals(1000, parsed.height)
        val parsedLayer = parsed.layers.first { it.name == "Small" }
        assertEquals(50, parsedLayer.offsetX)
        assertEquals(60, parsedLayer.offsetY)
        assertEquals(100, parsedLayer.bitmap!!.width)
        assertEquals(80, parsedLayer.bitmap!!.height)

        val secondComposite = CompositorEngine.composite(parsed, emptyMap(), maxDim = 1000, showFallbackWireframe = false)
        assertSmallLayerPlacement(secondComposite)
    }

    private fun assertSmallLayerPlacement(bmp: Bitmap) {
        assertEquals(1000, bmp.width)
        assertEquals(1000, bmp.height)
        val inside = bmp.getPixel(100, 100)
        assertEquals(255, Color.alpha(inside))
        assertTrue("layer color at (100,100) was $inside", Color.red(inside) > 200 && Color.blue(inside) < 80)
        assertEquals(0, Color.alpha(bmp.getPixel(10, 10)))
        assertEquals(0, Color.alpha(bmp.getPixel(49, 60)))
        assertEquals(0, Color.alpha(bmp.getPixel(50, 59)))
        assertEquals(255, Color.alpha(bmp.getPixel(50, 60)))
        assertEquals(255, Color.alpha(bmp.getPixel(149, 139)))
        assertEquals(0, Color.alpha(bmp.getPixel(150, 139)))
        assertEquals(0, Color.alpha(bmp.getPixel(149, 140)))
        assertEquals(0, Color.alpha(bmp.getPixel(700, 700)))
    }
}
