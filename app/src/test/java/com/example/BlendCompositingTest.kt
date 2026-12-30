package com.example

import android.graphics.Color
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.shader.CompositorEngine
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
class BlendCompositingTest {

    @Test
    fun semiTransparentForegroundOverSemiTransparentBackgroundUsesExactAlphaFormula() {
        val doc = KromaDocument(
            id = "doc_blend_alpha",
            name = "BlendAlpha",
            width = 8,
            height = 8,
            layers = listOf(
                LayerNode(
                    id = "bg_black",
                    name = "BG",
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = Color.BLACK,
                    opacity = 0.5f
                ),
                LayerNode(
                    id = "fg_white",
                    name = "FG",
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = Color.WHITE,
                    opacity = 0.5f
                )
            )
        )
        val out = CompositorEngine.composite(doc, emptyMap(), maxDim = 8, showFallbackWireframe = false)
        val px = out.getPixel(4, 4)
        // ao = 0.5 + 0.5*0.5 = 0.75
        // Co = [0.5*0.5*1 + 0.5*0.5*1 + 0.5*0.5*0] / 0.75 = 2/3
        assertNear(191, Color.alpha(px), 2)
        assertNear(170, Color.red(px), 2)
        assertNear(170, Color.green(px), 2)
        assertNear(170, Color.blue(px), 2)
    }

    @Test
    fun semiTransparentMultiplyKeepsSourceColorAndAvoidsDarkFringe() {
        val doc = KromaDocument(
            id = "doc_blend_mul",
            name = "BlendMul",
            width = 4,
            height = 4,
            layers = listOf(
                LayerNode(
                    id = "bg",
                    name = "BG",
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = Color.argb(255, 200, 100, 50),
                    opacity = 0.5f
                ),
                LayerNode(
                    id = "fg",
                    name = "FG",
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = Color.argb(255, 255, 128, 64),
                    opacity = 0.5f,
                    blendMode = com.example.engine.model.BlendMode.MULTIPLY
                )
            )
        )
        val out = CompositorEngine.composite(doc, emptyMap(), maxDim = 4, showFallbackWireframe = false)
        val px = out.getPixel(2, 2)
        val ab = 0.5f
        val asrc = 0.5f
        val ao = asrc + ab * (1f - asrc)
        val cb = floatArrayOf(200f, 100f, 50f)
        val cs = floatArrayOf(255f, 128f, 64f)
        val expected = FloatArray(3) { i ->
            val b = (cb[i] / 255f) * (cs[i] / 255f)
            (asrc * (1f - ab) * (cs[i] / 255f) + asrc * ab * b + (1f - asrc) * ab * (cb[i] / 255f)) / ao * 255f
        }
        assertNear((ao * 255f).toInt(), Color.alpha(px), 2)
        assertNear(expected[0].toInt(), Color.red(px), 2)
        assertNear(expected[1].toInt(), Color.green(px), 2)
        assertNear(expected[2].toInt(), Color.blue(px), 2)
    }

    private fun assertNear(expected: Int, actual: Int, delta: Int = 2) {
        assertTrue("expected $expected +/- $delta but was $actual", kotlin.math.abs(expected - actual) <= delta)
    }
}
