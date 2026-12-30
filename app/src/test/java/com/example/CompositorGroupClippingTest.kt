package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerMask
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
class CompositorGroupClippingTest {

    private fun solid(id: String, color: Int, opacity: Float = 1f, parentId: String? = null, blend: BlendMode = BlendMode.NORMAL) =
        LayerNode(
            id = id,
            name = id,
            kind = LayerKind.SOLID_COLOR,
            solidColor = color,
            opacity = opacity,
            parentId = parentId,
            blendMode = blend
        )

    private fun group(id: String, parentId: String? = null, opacity: Float = 1f, fill: Float = 1f, blend: BlendMode = BlendMode.NORMAL) =
        LayerNode(
            id = id,
            name = id,
            kind = LayerKind.GROUP,
            parentId = parentId,
            opacity = opacity,
            fill = fill,
            blendMode = blend
        )

    private fun render(vararg layers: LayerNode, w: Int = 8, h: Int = 8): Bitmap {
        val doc = KromaDocument(
            id = "doc_groups",
            name = "Groups",
            width = w,
            height = h,
            layers = layers.toList()
        )
        return CompositorEngine.composite(doc, emptyMap(), maxDim = w, showFallbackWireframe = false)
    }

    @Test
    fun groupAppliesOpacityAndFillAndMask() {
        val mask = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        mask.eraseColor(Color.BLACK)
        for (y in 0 until 8) for (x in 0 until 4) mask.setPixel(x, y, Color.WHITE)

        val g = group("g", opacity = 0.5f, fill = 0.5f).copy(
            mask = LayerMask(enabled = true, inverted = false, bitmap = mask)
        )
        val out = render(
            solid("bg", Color.BLACK),
            g,
            solid("child", Color.WHITE, parentId = "g")
        )
        // Effective group alpha = 0.5 * 0.5 = 0.25 on the unmasked left half.
        assertNear(64, Color.red(out.getPixel(1, 4)), 2)
        assertNear(0, Color.red(out.getPixel(6, 4)), 2)
    }

    @Test
    fun groupMaskInvertedAndDisabledAreRespected() {
        val mask = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        mask.eraseColor(Color.BLACK)
        for (y in 0 until 8) for (x in 0 until 4) mask.setPixel(x, y, Color.WHITE)

        val inv = group("g").copy(mask = LayerMask(enabled = true, inverted = true, bitmap = mask))
        val invOut = render(solid("bg", Color.BLACK), inv, solid("child", Color.WHITE, parentId = "g"))
        assertNear(0, Color.red(invOut.getPixel(1, 4)), 2)
        assertNear(255, Color.red(invOut.getPixel(6, 4)), 2)

        val off = group("g2").copy(mask = LayerMask(enabled = false, inverted = false, bitmap = mask))
        val offOut = render(solid("bg", Color.BLACK), off, solid("child", Color.WHITE, parentId = "g2"))
        assertNear(255, Color.red(offOut.getPixel(1, 4)), 2)
    }

    @Test
    fun groupBlendModeAndNestedGroupOpacityApply() {
        val inner = group("inner", parentId = "outer", opacity = 0.5f)
        val outer = group("outer", opacity = 0.5f, blend = BlendMode.MULTIPLY)
        val out = render(
            solid("bg", Color.rgb(200, 200, 200)),
            outer,
            inner,
            solid("child", Color.rgb(100, 100, 100), parentId = "inner")
        )
        // group result color 100, alpha 0.25, then MULTIPLY over opaque 200:
        // ao=1, Co = 0.25*B(200,100) + 0.75*200 = 0.25*78 + 150 ~= 170.
        val r = Color.red(out.getPixel(4, 4))
        assertTrue("expected blend result near 170, got $r", kotlin.math.abs(r - 170) <= 3)
    }

    @Test
    fun passThroughDiffersFromNormalGroupForChildBlendMode() {
        val base = solid("bg", Color.rgb(100, 100, 100))
        val child = solid("child", Color.rgb(200, 200, 200), parentId = "g", blend = BlendMode.MULTIPLY)
        val normalOut = render(base, group("g", blend = BlendMode.NORMAL), child)
        // Normal group isolates child; multiply against transparent keeps child color 200.
        assertNear(200, Color.red(normalOut.getPixel(4, 4)), 2)

        val passThrough = child.copy(parentId = "g2")
        val ptOut = render(base, group("g2", blend = BlendMode.PASS_THROUGH), passThrough)
        // Pass-through multiplies child against backdrop 100 * 200 / 255 ~= 78.
        assertNear(78, Color.red(ptOut.getPixel(4, 4)), 3)
    }

    @Test
    fun passThroughGroupWithLayerStyleKeepsChildBlendAgainstBackdrop() {
        val style = com.example.engine.model.LayerStyleSpec(
            dropShadowEnabled = true,
            dropShadowOpacity = 0.5f,
            dropShadowBlurPx = 2f,
            dropShadowDistancePx = 1f
        )
        val base = solid("bg", Color.rgb(100, 100, 100))
        val child = solid("child", Color.rgb(200, 200, 200), parentId = "g", blend = BlendMode.MULTIPLY)
        val styledPassThrough = group("g", blend = BlendMode.PASS_THROUGH).copy(style = style)
        val out = render(base, styledPassThrough, child)
        // Pass-through keeps child MULTIPLY against backdrop 100 * 200 / 255 ~= 78 even with a group style.
        assertNear(78, Color.red(out.getPixel(4, 4)), 3)

        // Control: a normal group with the same style still isolates the child -> 200.
        val styledNormal = group("g2", blend = BlendMode.NORMAL).copy(style = style)
        val normalOut = render(base, styledNormal, child.copy(parentId = "g2"))
        assertTrue("expected isolated group near 200, got ${Color.red(normalOut.getPixel(4, 4))}",
            kotlin.math.abs(Color.red(normalOut.getPixel(4, 4)) - 200) <= 3)
    }

    @Test
    fun hiddenGroupChildrenAreNotComposited() {
        val hidden = group("g").copy(visible = false)
        val out = render(solid("bg", Color.rgb(20, 40, 60)), hidden, solid("child", Color.WHITE, parentId = "g"))
        assertNear(Color.rgb(20, 40, 60), out.getPixel(4, 4))
        assertNear(255, Color.alpha(out.getPixel(4, 4)))
    }

    @Test
    fun clippingMaskFollowsBaseLayerAlphaNotCombinedBackdrop() {
        val baseBmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        baseBmp.eraseColor(Color.TRANSPARENT)
        for (x in 0 until 4) baseBmp.setPixel(x, 4, Color.WHITE)
        val base = LayerNode(
            id = "base",
            name = "Base",
            kind = LayerKind.RASTER,
            bitmap = baseBmp,
            offsetX = 0,
            offsetY = 0
        )
        // Backdrop fills the entire canvas, including outside the base alpha.
        val clippedSolid = solid("clip_solid", Color.RED).copy(
            clippedToBelow = true,
            offsetX = 0
        )
        val out = render(solid("backdrop", Color.argb(255, 0, 0, 255)), base, clippedSolid)
        assertNear(Color.RED, out.getPixel(1, 4))
        // Outside base alpha: clipped solid must not show; backdrop blue remains.
        assertNear(Color.argb(255, 0, 0, 255), out.getPixel(6, 4))
        assertNear(Color.argb(255, 0, 0, 255), out.getPixel(1, 1))
    }

    @Test
    fun clippingMaskAppliesToGradientAndAdjustmentLayers() {
        val baseBmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        baseBmp.eraseColor(Color.TRANSPARENT)
        for (x in 0 until 4) baseBmp.setPixel(x, 4, Color.WHITE)
        val base = LayerNode(
            id = "base",
            name = "Base",
            kind = LayerKind.RASTER,
            bitmap = baseBmp,
            offsetX = 0,
            offsetY = 0
        )
        val grad = LayerNode(
            id = "grad",
            name = "Grad",
            kind = LayerKind.GRADIENT_FILL,
            gradientColors = intArrayOf(Color.WHITE, Color.WHITE),
            clippedToBelow = true
        )
        val adj = LayerNode(
            id = "adj",
            name = "Adj",
            kind = LayerKind.ADJUSTMENT,
            adjustment = AdjustmentParams(invert = true),
            clippedToBelow = true
        )
        val out = render(solid("backdrop", Color.rgb(10, 20, 30)), base, grad, adj)
        // Inside base: white gradient inverted -> black-ish (0).
        assertNear(0, Color.red(out.getPixel(1, 4)), 2)
        // Outside base: gradient/adjustment clipped out; backdrop stays.
        assertNear(Color.rgb(10, 20, 30), out.getPixel(6, 4))
    }

    private fun assertNear(expected: Int, actual: Int, delta: Int = 2) {
        assertTrue("expected $expected +/- $delta but was $actual", kotlin.math.abs(expected - actual) <= delta)
    }
}
