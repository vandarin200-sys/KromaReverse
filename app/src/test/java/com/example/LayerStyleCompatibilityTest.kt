package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.BlendMode
import com.example.engine.model.ExtraGradientOverlay
import com.example.engine.model.GradientColorStop
import com.example.engine.model.GradientInterpolation
import com.example.engine.model.GradientOpacityStop
import com.example.engine.model.GradientOverlayStyle
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.StrokePosition
import com.example.engine.shader.CompositorEngine
import com.example.engine.shader.LayerStyleRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LayerStyleCompatibilityTest {

    @Test
    fun underEffectsAreReturnedSeparatelyWithTheirOwnBlendModes() {
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        for (y in 10 until 22) for (x in 10 until 22) bmp.setPixel(x, y, Color.rgb(200, 40, 40))
        val style = LayerStyleSpec(
            dropShadowEnabled = true,
            dropShadowBlend = BlendMode.MULTIPLY,
            dropShadowBlurPx = 2f,
            dropShadowDistancePx = 2f,
            extraDropShadows = listOf(
                com.example.engine.model.ExtraDropShadow(blend = BlendMode.NORMAL, blurPx = 2f, distancePx = 4f)
            ),
            outerGlowEnabled = true,
            outerGlowBlend = BlendMode.SCREEN,
            outerGlowBlurPx = 3f,
            outerGlowOpacity = 0.8f,
            strokeEnabled = true,
            strokePosition = StrokePosition.OUTSIDE,
            strokeBlend = BlendMode.OVERLAY,
            strokeWidthPx = 2f,
            strokeOpacity = 0.7f
        )
        val layers = LayerStyleRenderer.renderUnderEffectsLayers(bmp, style, 1f)
        assertEquals(4, layers.size)
        assertEquals(listOf(BlendMode.MULTIPLY, BlendMode.NORMAL, BlendMode.SCREEN, BlendMode.OVERLAY), layers.map { it.blend })
        layers.forEach { it.bitmap.recycle() }
        bmp.recycle()
    }

    @Test
    fun outerGlowUsesItsOwnScreenBlendEvenWhenDropShadowIsPresent() {
        val shape = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        shape.eraseColor(Color.rgb(200, 50, 50))
        val doc = KromaDocument(
            id = "doc_fx_blend",
            name = "FxBlend",
            width = 32,
            height = 32,
            layers = listOf(
                LayerNode(
                    id = "bg", name = "BG", kind = LayerKind.SOLID_COLOR,
                    solidColor = Color.rgb(40, 40, 40)
                ),
                LayerNode(
                    id = "fg", name = "FG", kind = LayerKind.RASTER, bitmap = shape,
                    offsetX = 14, offsetY = 14,
                    style = LayerStyleSpec(
                        dropShadowEnabled = true,
                        dropShadowBlend = BlendMode.MULTIPLY,
                        dropShadowOpacity = 0.5f,
                        dropShadowBlurPx = 2f,
                        dropShadowDistancePx = 60f, // shadow falls off-canvas, only glow shows
                        outerGlowEnabled = true,
                        outerGlowBlend = BlendMode.SCREEN,
                        outerGlowColor = Color.WHITE,
                        outerGlowOpacity = 1f,
                        outerGlowBlurPx = 5f,
                        outerGlowSpread = 0.3f
                    )
                )
            )
        )
        val out = CompositorEngine.composite(doc, emptyMap(), maxDim = 32, showFallbackWireframe = false)
        var maxGlow = 0
        for (y in 0 until 32) for (x in 0 until 32) {
            val insideShape = x in 14..17 && y in 14..17
            if (!insideShape) maxGlow = maxOf(maxGlow, Color.red(out.getPixel(x, y)))
        }
        // Screen blend of white glow over dark backdrop must brighten it well above 40.
        assertTrue("Expected screen-blended glow to brighten backdrop, max=$maxGlow", maxGlow > 90)
        out.recycle()
    }

    @Test
    fun extraGradientOverlayKeepsOpacityStops() {
        val base = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        base.eraseColor(Color.WHITE)
        val style = LayerStyleSpec(
            extraGradientOverlays = listOf(
                ExtraGradientOverlay(
                    colors = intArrayOf(Color.RED, Color.RED),
                    colorStops = listOf(GradientColorStop(0f, Color.RED), GradientColorStop(1f, Color.RED)),
                    opacityStops = listOf(GradientOpacityStop(0f, 1f), GradientOpacityStop(1f, 0f)),
                    style = GradientOverlayStyle.LINEAR,
                    angleDeg = 0f,
                    opacity = 1f,
                    scale = 1f,
                    blend = BlendMode.NORMAL,
                    alignWithLayer = false
                )
            )
        )
        val out = LayerStyleRenderer.renderOverlayEffects(base, style, 1f)!!
        val left = out.getPixel(2, 16)
        val right = out.getPixel(30, 16)
        assertTrue("Left should receive red overlay, G=${Color.green(left)}", Color.green(left) < 160)
        assertTrue("Right should fade to transparent, G=${Color.green(right)}", Color.green(right) > 220)
        out.recycle()
        base.recycle()
    }

    @Test
    fun smoothInterpolationBrightensMidtonesAndExpandsStops() {
        val classic = LayerStyleRenderer.applyGradientInterpolation(
            intArrayOf(Color.BLACK, Color.WHITE), null, GradientInterpolation.CLASSIC
        )
        assertEquals(2, classic.first.size)
        val smooth = LayerStyleRenderer.applyGradientInterpolation(
            intArrayOf(Color.BLACK, Color.WHITE), null, GradientInterpolation.SMOOTH
        )
        assertTrue(smooth.first.size > 10)
        val midSmooth = smooth.first[smooth.first.size / 2]
        // Linear-light midpoint of black->white is about 188; sRGB midpoint (classic) is 128.
        assertTrue("Smooth midpoint red=${Color.red(midSmooth)}", Color.red(midSmooth) > 155)
        val perceptual = LayerStyleRenderer.applyGradientInterpolation(
            intArrayOf(Color.RED, Color.BLUE), null, GradientInterpolation.PERCEPTUAL
        )
        assertTrue(perceptual.first.size > 10)
    }
}
