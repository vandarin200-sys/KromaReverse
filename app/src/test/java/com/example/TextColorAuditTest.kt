package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.export.PsdExporter
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextOrientation
import com.example.engine.model.TextSpanOps
import com.example.engine.model.TextWarpStyle
import com.example.engine.parser.PsdTextMapper
import com.example.engine.shader.CompositorEngine
import com.example.engine.shader.TextRenderer
import com.example.engine.text.TextConditionalSpan
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextColorAuditTest {

    @Test
    fun psdRunsBecomeInlineColorAndStyleSpans() {
        val runs = JSONArray().apply {
            put(JSONObject().apply { put("length", 4); put("color", 0xFFFF0000.toInt()); put("size", 40.0); put("bold", true) })
            put(JSONObject().apply { put("length", 5); put("size", 10.0) })
        }
        val spans = PsdTextMapper.spansFromRuns(
            runs = runs,
            textLength = 9,
            baseColor = 0xFF000000.toInt(),
            baseSize = 20f,
            baseBold = false,
            baseItalic = false
        )
        assertEquals(2, spans.size)
        assertEquals(0, spans[0].start)
        assertEquals(4, spans[0].end)
        assertEquals(0xFFFF0000.toInt(), spans[0].textColor)
        assertEquals(2.0f, spans[0].fontSizeScale, 0.01f)
        assertEquals(true, spans[0].bold)
        assertEquals(4, spans[1].start)
        assertEquals(9, spans[1].end)
        assertEquals(null, spans[1].textColor)
        assertEquals(0.5f, spans[1].fontSizeScale, 0.01f)
        assertEquals(null, spans[1].bold)
    }

    @Test
    fun psdExportSplitsTextIntoStyleRunsFromSpans() {
        val ts = TextBoxState(
            text = "Halo Dunia",
            textColor = 0xFF000000.toInt(),
            fontSizePx = 64f,
            styledSpans = listOf(
                TextConditionalSpan(start = 0, end = 4, textColor = 0xFFFF0000.toInt(), fontSizeScale = 1.5f, bold = true),
                TextConditionalSpan(start = 5, end = 10, fontSizeScale = 0.5f)
            )
        )
        val (fonts, runs) = PsdExporter.buildEngineRuns(ts, 64f)
        assertEquals(3, fonts.size)
        assertEquals(12, runs.size)
        // ranges: [0,4) red 96px bold, [4,5) base, [5,10) base color 32px
        assertEquals(4, runs[0]); assertEquals(1, runs[1] and 1)
        assertEquals(0xFFFF0000.toInt(), runs[2]); assertEquals(96000, runs[3])
        assertEquals(1, runs[4]); assertEquals(0, runs[5] and 1)
        assertEquals(0xFF000000.toInt(), runs[6]); assertEquals(64000, runs[7])
        assertEquals(5, runs[8]); assertEquals(0, runs[9] and 1)
        assertEquals(0xFF000000.toInt(), runs[10]); assertEquals(32000, runs[11])

        // Base-only text exports one full-length run.
        val (_, baseRuns) = PsdExporter.buildEngineRuns(ts.copy(styledSpans = emptyList()), 64f)
        assertEquals(4, baseRuns.size)
        assertEquals(10, baseRuns[0])
        assertEquals(0, baseRuns[1] and 1)
        assertEquals(64000, baseRuns[3])
    }

    @Test
    fun psdTextJsonRoundTripKeepsStyledSpansAndWarpFields() {
        val ts = TextBoxState(
            text = "Halo",
            warpStyle = TextWarpStyle.WAVE,
            warpBend = 0.3f,
            warpHorizontalDistort = 0.1f,
            warpVerticalDistort = -0.2f,
            kerning = 0.05f,
            baselineShiftPx = 4f,
            antiAlias = false,
            ligatures = false,
            sourceQueueLineIndex = 7,
            detectedPrefixLabel = "ST",
            styledSpans = listOf(
                TextConditionalSpan(
                    start = 0, end = 2,
                    textColor = 0xFFFF0000.toInt(),
                    strokeColor = 0xFF00FF00.toInt(),
                    fontSizeScale = 1.4f,
                    bold = true,
                    italic = false
                )
            )
        )
        val restored = PsdExporter.textStateFromJson(PsdExporter.textStateToJson(ts))
        assertEquals(TextWarpStyle.WAVE, restored.warpStyle)
        assertEquals(0.3f, restored.warpBend, 0.001f)
        assertEquals(0.1f, restored.warpHorizontalDistort, 0.001f)
        assertEquals(-0.2f, restored.warpVerticalDistort, 0.001f)
        assertEquals(0.05f, restored.kerning, 0.001f)
        assertEquals(4f, restored.baselineShiftPx, 0.001f)
        assertFalse(restored.antiAlias)
        assertFalse(restored.ligatures)
        assertEquals(7, restored.sourceQueueLineIndex)
        assertEquals("ST", restored.detectedPrefixLabel)
        assertEquals(1, restored.styledSpans.size)
        val span = restored.styledSpans[0]
        assertEquals(0xFFFF0000.toInt(), span.textColor)
        assertEquals(0xFF00FF00.toInt(), span.strokeColor)
        assertEquals(1.4f, span.fontSizeScale, 0.001f)
        assertEquals(true, span.bold)
        assertEquals(false, span.italic)
    }

    @Test
    fun verticalTextAppliesInlineSpanColors() {
        val state = TextBoxState(
            text = "AB",
            orientation = TextOrientation.VERTICAL,
            fontSizePx = 120f,
            centerNormX = 0.5f,
            centerNormY = 0.5f,
            boxWidthNorm = 0.8f,
            textColor = 0xFF101010.toInt(),
            styledSpans = listOf(TextConditionalSpan(start = 0, end = 1, textColor = 0xFFFF0000.toInt()))
        )
        val bmp = TextRenderer.renderLayerBitmap(96, 96, state, includeBackground = false, includeGlyphs = true)
        var red = 0
        var dark = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            val c = bmp.getPixel(x, y)
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c); val a = Color.alpha(c)
            if (a > 200 && r > 170 && g < 70 && b < 70) red++
            if (a > 200 && r < 60 && g < 60 && b < 60) dark++
        }
        assertTrue("expected red glyph pixels, got $red", red > 10)
        assertTrue("expected dark glyph pixels, got $dark", dark > 10)
        bmp.recycle()
    }

    @Test
    fun strokePassUsesPerSpanStrokeColor() {
        val state = TextBoxState(
            text = "AB",
            fontSizePx = 120f,
            centerNormX = 0.5f,
            centerNormY = 0.5f,
            boxWidthNorm = 0.9f,
            textColor = 0xFF000000.toInt(),
            strokeWidthPx = 8f,
            strokeColor = 0xFF00FF00.toInt(),
            styledSpans = listOf(TextConditionalSpan(start = 0, end = 1, strokeColor = 0xFFFF0000.toInt()))
        )
        val bmp = TextRenderer.renderLayerBitmap(120, 96, state, includeBackground = false, includeGlyphs = true)
        var red = 0
        var green = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            val c = bmp.getPixel(x, y)
            val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c); val a = Color.alpha(c)
            if (a > 180 && r > 150 && g < 80 && b < 80) red++
            if (a > 180 && g > 150 && r < 80 && b < 80) green++
        }
        assertTrue("expected red outline pixels, got $red", red > 10)
        assertTrue("expected green outline pixels, got $green", green > 10)
        bmp.recycle()
    }

    @Test
    fun textWithBackgroundAndStyleAppliesLayerOpacityOnce() {
        val base = TextBoxState(
            text = "I",
            fontSizePx = 260f,
            centerNormX = 0.5f,
            centerNormY = 0.5f,
            boxWidthNorm = 0.9f,
            textColor = 0xFF000000.toInt(),
            bgEnabled = true,
            bgColor = 0xFFFFFFFF.toInt(),
            bgAlpha = 1f,
            bgPaddingPx = 6f,
            bgCornerRadiusPx = 0f
        )
        val style = LayerStyleSpec(dropShadowEnabled = true, dropShadowOpacity = 0.2f, dropShadowBlurPx = 1f, dropShadowDistancePx = 1f)

        fun render(opacity: Float): Bitmap {
            val layer = LayerNode(
                id = "txt",
                name = "Txt",
                kind = LayerKind.TYPE_LAYER,
                opacity = 1f,
                textState = base.copy(opacity = opacity),
                style = style
            )
            val doc = KromaDocument(
                id = "doc_text",
                name = "Text",
                width = 64,
                height = 64,
                layers = listOf(
                    LayerNode(id = "bg", name = "BG", kind = LayerKind.SOLID_COLOR, solidColor = Color.BLACK),
                    layer
                )
            )
            return CompositorEngine.composite(doc, emptyMap(), maxDim = 64, showFallbackWireframe = false)
        }

        val opaque = render(1f)
        var glyphX = -1
        var glyphY = -1
        var bgX = -1
        var bgY = -1
        for (y in 0 until 64) for (x in 0 until 64) {
            val c = opaque.getPixel(x, y)
            if (glyphX < 0 && Color.alpha(c) == 255 && Color.red(c) < 30 && Color.green(c) < 30 && Color.blue(c) < 30) {
                glyphX = x; glyphY = y
            }
            if (bgX < 0 && Color.alpha(c) == 255 && Color.red(c) > 240 && Color.green(c) > 240 && Color.blue(c) > 240) {
                bgX = x; bgY = y
            }
        }
        assertTrue("expected a glyph pixel and a background pixel", glyphX >= 0 && bgX >= 0)
        opaque.recycle()

        val half = render(0.5f)
        val glyph = half.getPixel(glyphX, glyphY)
        val bg = half.getPixel(bgX, bgY)
        // Combined content at 50% over black: black glyph stays 0, white background becomes ~128.
        assertTrue("glyph must not be blended twice, got ${Color.red(glyph)}", Color.red(glyph) <= 8)
        assertTrue("background at 50% should be ~128, got ${Color.red(bg)}", kotlin.math.abs(Color.red(bg) - 128) <= 3)
        half.recycle()
    }

    @Test
    fun spanOpsEditSelectionColorAndPrefixOverride() {
        val state = TextBoxState(
            text = "Halo Dunia",
            textColor = 0xFF000000.toInt(),
            styledSpans = listOf(
                TextConditionalSpan(start = 0, end = 10, fontSizeScale = 1.5f)
            )
        )
        val mid = TextSpanOps.applyRangeColor(state, 2, 6, color = 0xFFFF0000.toInt())
        // The 1.5 size span is split into [0,2) and [6,10), plus the colored [2,6).
        assertEquals(3, mid.styledSpans.size)
        val colored = mid.styledSpans.first { it.start == 2 && it.end == 6 }
        assertEquals(0xFFFF0000.toInt(), colored.textColor)
        assertEquals(1.5f, colored.fontSizeScale, 0.001f)
        assertEquals(listOf(0 to 2, 2 to 6, 6 to 10), mid.styledSpans.map { it.start to it.end })

        val outlined = TextSpanOps.applyRangeColor(state, 2, 6, strokeColor = 0xFF00FF00.toInt())
        assertEquals(0xFF00FF00.toInt(), outlined.styledSpans.first { it.start == 2 && it.end == 6 }.strokeColor)

        val prefixed = TextSpanOps.applyPrefixColor(state, 0xFF0000FF.toInt())
        assertEquals(0xFF0000FF.toInt(), prefixed.textColor)
        assertTrue(prefixed.styledSpans.all { it.textColor == 0xFF0000FF.toInt() })
    }
}
