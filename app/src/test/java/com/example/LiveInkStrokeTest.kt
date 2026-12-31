package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.example.engine.brush.LiveInkStroke
import com.example.engine.brush.StrokeParams
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveInkStrokeTest {

    private fun renderStroke(
        style: BrushStyleKind,
        hardness: Float = 0.85f,
        opacity: Float = 1f,
        sizePx: Float = 24f,
        isEraser: Boolean = false,
        reveal: Bitmap? = null,
        color: Int = Color.CYAN
    ): Bitmap {
        val preset = BrushTipPreset(
            id = "test_${style.name}",
            name = style.name,
            diameterPx = sizePx,
            hardness = hardness,
            spacing = 0.04f,
            opacity = opacity,
            scatter = if (style == BrushStyleKind.SPLATTER) 0.5f else 0f,
            styleKind = style,
            aspectRatio = 0.25f,
            nibAngleDeg = -35f,
            bleedAmount = 0.8f,
            grainStrength = 0.85f
        )
        val params = StrokeParams(
            docWidth = 160,
            docHeight = 160,
            preset = preset,
            colorArgb = color,
            opacity = opacity,
            hardness = hardness,
            spacing = 0.04f,
            scatter = preset.scatter,
            sizePx = sizePx,
            isEraser = isEraser
        )
        val ink = LiveInkStroke(seq = 1, docId = "doc", params = params, layerAlpha = 1f)
        if (reveal != null) ink.reveal = reveal
        ink.begin(0.2f, 0.5f, 1f, 0L)
        for (i in 1..12) {
            ink.add(0.2f + i * 0.05f, 0.5f, 1f, i * 16L)
        }
        ink.finish()
        val out = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888)
        ink.draw(Canvas(out))
        return out
    }

    private fun countVisible(bmp: Bitmap): Int {
        var count = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            if (Color.alpha(bmp.getPixel(x, y)) > 16) count++
        }
        return count
    }

    private fun differPixels(a: Bitmap, b: Bitmap): Int {
        var diff = 0
        for (y in 0 until a.height) for (x in 0 until a.width) {
            if (a.getPixel(x, y) != b.getPixel(x, y)) diff++
        }
        return diff
    }

    @Test
    fun texturedAndSpecialBrushesRenderDistinctLivePreviews() {
        val smooth = renderStroke(BrushStyleKind.SMOOTH_PEN, hardness = 1f)
        val smoothCount = countVisible(smooth)
        assertTrue("smooth pen paints pixels", smoothCount > 400)

        val stylesToVerify = listOf(
            BrushStyleKind.AIRBRUSH to 0.25f,
            BrushStyleKind.AIRBRUSH_PARTICLE to 0.3f,
            BrushStyleKind.CALLIGRAPHY to 0.96f,
            BrushStyleKind.FLAT_BRUSH to 0.85f,
            BrushStyleKind.IMPASTO_BRISTLE to 0.8f,
            BrushStyleKind.PENCIL_GRAIN to 0.6f,
            BrushStyleKind.CHARCOAL to 0.35f,
            BrushStyleKind.WATERCOLOR_WET to 0.25f,
            BrushStyleKind.BLEED_PEN to 0.85f,
            BrushStyleKind.MARKER to 0.9f,
            BrushStyleKind.PARALLEL_PEN to 0.96f,
            BrushStyleKind.SPLATTER to 0.88f,
            BrushStyleKind.SOFT_GLOW to 0.2f
        )

        for ((style, hard) in stylesToVerify) {
            val bmp = renderStroke(style, hardness = hard)
            val count = countVisible(bmp)
            val diff = differPixels(smooth, bmp)
            assertTrue("$style should paint pixels (got $count)", count > 50)
            assertTrue("$style live preview must differ from generic smooth pen (diff=$diff)", diff > 100)
            bmp.recycle()
        }
        smooth.recycle()
    }

    @Test
    fun parallelPenLivePreviewLeavesGapBetweenDoubleLines() {
        val parallel = renderStroke(BrushStyleKind.PARALLEL_PEN, hardness = 1f, sizePx = 30f)
        val centerAlpha = Color.alpha(parallel.getPixel(80, 80))
        val upperAlpha = Color.alpha(parallel.getPixel(80, 70))
        val lowerAlpha = Color.alpha(parallel.getPixel(80, 90))
        assertTrue("upper rail painted (got $upperAlpha)", upperAlpha > 150)
        assertTrue("lower rail painted (got $lowerAlpha)", lowerAlpha > 150)
        assertTrue("center gap stays clear (got $centerAlpha)", centerAlpha < 40)
        parallel.recycle()
    }

    @Test
    fun eraserLivePreviewUsesActiveBrushShapeAndRevealPixels() {
        val reveal = Bitmap.createBitmap(160, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val erased = renderStroke(
            style = BrushStyleKind.PARALLEL_PEN,
            hardness = 1f,
            sizePx = 30f,
            isEraser = true,
            reveal = reveal
        )
        // Upper/lower parallel rails reveal magenta while center gap stays transparent.
        assertEquals(Color.MAGENTA, erased.getPixel(80, 70))
        assertEquals(Color.MAGENTA, erased.getPixel(80, 90))
        assertEquals(0, Color.alpha(erased.getPixel(80, 80)))
        erased.recycle()
        reveal.recycle()
    }

    @Test
    fun supportsCheckRejectsSmudgeAndAlphaLockOnly() {
        val base = StrokeParams(
            docWidth = 64,
            docHeight = 64,
            preset = BrushTipPreset("p", "P", 8f, 1f, 0.05f, 1f),
            colorArgb = Color.BLACK,
            opacity = 1f,
            hardness = 1f,
            spacing = 0.05f,
            scatter = 0f,
            sizePx = 8f
        )
        assertTrue(LiveInkStroke.supports(base))
        assertFalse(LiveInkStroke.supports(base.copy(isSmudge = true)))
        assertFalse(LiveInkStroke.supports(base.copy(alphaLock = true)))
    }
}
