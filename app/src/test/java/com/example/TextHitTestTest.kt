package com.example

import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.TextHitTest
import com.example.engine.model.TextBoxState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextHitTestTest {

    private fun doc(layers: List<LayerNode>, w: Int = 100, h: Int = 100): KromaDocument =
        KromaDocument(id = "d", name = "d", width = w, height = h, layers = layers)

    private fun textLayer(
        id: String,
        text: String = "Halo",
        center: Pair<Float, Float> = 0.5f to 0.5f,
        rotation: Float = 0f,
        scaleX: Float = 1f,
        parent: String? = null,
        visible: Boolean = true,
        locked: Boolean = false
    ): LayerNode = LayerNode(
        id = id,
        name = id,
        kind = LayerKind.TYPE_LAYER,
        visible = visible,
        locked = locked,
        parentId = parent,
        textState = TextBoxState(
            text = text,
            centerNormX = center.first,
            centerNormY = center.second,
            rotationDeg = rotation,
            scaleX = scaleX
        )
    )

    @Test
    fun rotatedTextHitAtCenter() {
        val layer = textLayer("t", rotation = 45f)
        val d = doc(listOf(layer))
        assertEquals("t", TextHitTest.topTextAt(d, 50f, 50f, 2.5f)?.id)
    }

    @Test
    fun negativeScaleTextHitAtCenter() {
        val layer = textLayer("t", scaleX = -1f)
        val d = doc(listOf(layer))
        assertEquals("t", TextHitTest.topTextAt(d, 50f, 50f, 2.5f)?.id)
    }

    @Test
    fun hiddenGroupMakesChildUnpickable() {
        val group = LayerNode(id = "g", name = "g", kind = LayerKind.GROUP, visible = false)
        val child = textLayer("t", parent = "g")
        val d = doc(listOf(group, child))
        assertNull(TextHitTest.topTextAt(d, 50f, 50f, 2.5f))
    }

    @Test
    fun lockedGroupMakesChildUnpickable() {
        val group = LayerNode(id = "g", name = "g", kind = LayerKind.GROUP, locked = true)
        val child = textLayer("t", parent = "g")
        val d = doc(listOf(group, child))
        assertNull(TextHitTest.topTextAt(d, 50f, 50f, 2.5f))
    }

    @Test
    fun topTextWinsWhenOverlapping() {
        val bottom = textLayer("bottom")
        val top = textLayer("top")
        val d = doc(listOf(bottom, top))
        assertEquals("top", TextHitTest.topTextAt(d, 50f, 50f, 2.5f)?.id)
    }

    @Test
    fun edgeTextHitAtCenter() {
        val layer = textLayer("t", center = 0.05f to 0.5f)
        val d = doc(listOf(layer))
        assertEquals("t", TextHitTest.topTextAt(d, 5f, 50f, 2.5f)?.id)
    }
}
