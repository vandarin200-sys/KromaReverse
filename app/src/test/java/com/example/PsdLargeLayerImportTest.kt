package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.export.PsdExporter
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.parser.PsdParser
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
class PsdLargeLayerImportTest {

    @Test
    fun psdLayerOver4096KeepsFullResolution() {
        val docW = 100
        val docH = 4200
        val layerBmp = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        layerBmp.eraseColor(Color.rgb(20, 120, 220))
        val doc = KromaDocument(
            name = "LargeLayer.psd",
            width = docW,
            height = docH,
            layers = listOf(
                LayerNode(
                    name = "Big",
                    kind = LayerKind.RASTER,
                    bitmap = layerBmp,
                    offsetX = 0,
                    offsetY = 0
                )
            )
        )
        val baos = ByteArrayOutputStream()
        val merged = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        PsdExporter.writeLayeredPsdV1(doc, merged, baos)
        merged.recycle()

        val parsed = PsdParser.parse("LargeLayer.psd", baos.toByteArray()).getOrThrow()
        assertEquals(docW, parsed.width)
        assertEquals(docH, parsed.height)
        val layer = parsed.layers.first { it.name == "Big" }
        assertEquals(docW, layer.bitmap!!.width)
        assertEquals(docH, layer.bitmap!!.height)
        assertEquals(0, layer.offsetX)
        assertEquals(0, layer.offsetY)
    }

    @Test
    fun psdTallDocumentKeepsFullHeight() {
        val docW = 200
        val docH = 9000
        val layerBmp = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        layerBmp.eraseColor(Color.rgb(220, 40, 30))
        val doc = KromaDocument(
            name = "TallDoc.psd",
            width = docW,
            height = docH,
            layers = listOf(
                LayerNode(
                    name = "Background",
                    kind = LayerKind.RASTER,
                    bitmap = layerBmp,
                    offsetX = 0,
                    offsetY = 0
                )
            )
        )
        val baos = ByteArrayOutputStream()
        val merged = Bitmap.createBitmap(docW, docH, Bitmap.Config.ARGB_8888)
        PsdExporter.writeLayeredPsdV1(doc, merged, baos)
        merged.recycle()

        val parsed = PsdParser.parse("TallDoc.psd", baos.toByteArray()).getOrThrow()
        assertEquals(docW, parsed.width)
        assertEquals(docH, parsed.height)
        val layer = parsed.layers.first { it.name == "Background" }
        assertEquals(docW, layer.bitmap!!.width)
        assertEquals(docH, layer.bitmap!!.height)
        assertTrue(parsed.fallbackNotices.none { it.title.contains("diperkecil") })
    }
}