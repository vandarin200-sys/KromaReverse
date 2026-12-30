package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.TextBoxState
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
class PsdTextPositionTest {

    @Test
    fun textLayerWithNonZeroLeftTopRendersInsideOriginalBounds() {
        val docW = 200
        val docH = 200
        val left = 40
        val top = 50
        val right = 120
        val bottom = 90
        val centerNormX = (left + right) / 2f / docW
        val centerNormY = (top + bottom) / 2f / docH

        // Simulate an old PSD import that also stored the layer offset.
        val layer = LayerNode(
            id = "text_layer",
            name = "Text",
            kind = LayerKind.TYPE_LAYER,
            offsetX = left,
            offsetY = top,
            textState = TextBoxState(
                text = "HI",
                centerNormX = centerNormX,
                centerNormY = centerNormY,
                boxWidthNorm = (right - left) / docW.toFloat(),
                bgEnabled = true
            )
        )
        val doc = KromaDocument(
            id = "text_pos_doc",
            name = "TextPos.psd",
            width = docW,
            height = docH,
            layers = listOf(layer)
        )

        val out = CompositorEngine.composite(doc, emptyMap(), maxDim = docW, showFallbackWireframe = false)

        val centerX = (left + right) / 2
        val centerY = (top + bottom) / 2
        assertTrue("text should render at its original center", Color.alpha(out.getPixel(centerX, centerY)) > 0)

        // The old double-offset position must stay empty.
        val shiftedX = centerX + left
        val shiftedY = centerY + top
        if (shiftedX < docW && shiftedY < docH) {
            assertEquals(0, Color.alpha(out.getPixel(shiftedX, shiftedY)))
        }
    }
}
