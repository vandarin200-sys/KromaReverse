package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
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
class ProjectRepositoryRoundTripTest {

    @Test
    fun projectRepositoryRoundTripsAllLayerFields() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val layerBmp = Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888)
        layerBmp.eraseColor(Color.argb(200, 10, 120, 220))
        val maskBmp = Bitmap.createBitmap(64, 48, Bitmap.Config.ARGB_8888)
        maskBmp.eraseColor(Color.BLACK)
        maskBmp.setPixel(5, 6, Color.WHITE)
        val adjustment = com.example.engine.model.AdjustmentParams(
            exposure = 0.7f,
            contrast = -0.25f,
            highlights = 0.3f,
            shadows = 0.4f,
            temperature = 0.2f,
            tint = -0.1f,
            saturation = 0.5f,
            vibrance = 0.15f,
            grain = 0.2f,
            vignette = 0.35f,
            blackAndWhite = true,
            invert = true,
            lutId = "lut_x",
            lutIntensity = 0.4f,
            rgbCurve = listOf(com.example.engine.model.CurvePoint(0f, 0f), com.example.engine.model.CurvePoint(0.5f, 0.7f), com.example.engine.model.CurvePoint(1f, 1f))
        )
        val node = LayerNode(
            id = "layer_all_fields",
            name = "Semua Field",
            kind = LayerKind.SMART_OBJECT,
            visible = false,
            locked = true,
            opacity = 0.65f,
            fill = 0.45f,
            blendMode = com.example.engine.model.BlendMode.SCREEN,
            clippedToBelow = true,
            alphaLock = true,
            offsetX = 12,
            offsetY = 14,
            solidColor = Color.rgb(1, 2, 3),
            gradientColors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE),
            gradientAngleDeg = 271f,
            bitmap = layerBmp,
            mask = com.example.engine.model.LayerMask(
                enabled = false,
                inverted = true,
                featherPx = 3.5f,
                bitmap = maskBmp
            ),
            adjustment = adjustment,
            style = com.example.engine.model.LayerStyleSpec(dropShadowEnabled = true, strokeEnabled = true),
            fallbackNote = "catatan",
            parentId = "group_parent",
            expanded = false,
            scaleX = 1.3f,
            scaleY = 0.8f,
            rotationDeg = 33f,
            appliedStyleId = "style_id",
            appliedStyleName = "Gaya",
            stylesExpanded = false,
            effectsVisible = false
        )
        val doc = KromaDocument(
            id = "doc_all_fields",
            name = "AllFields",
            width = 64,
            height = 48,
            layers = listOf(node)
        )
        val records = com.example.engine.data.ProjectRepository.saveSnapshot(context, doc, null)
        val rec = records.first { it.id == doc.id }
        val reloaded = com.example.engine.data.ProjectRepository.loadSavedDocument(context, rec)!!
        val r = reloaded.layers.first()
        assertEquals(node.id, r.id)
        assertEquals(node.name, r.name)
        assertEquals(node.kind, r.kind)
        assertEquals(node.visible, r.visible)
        assertEquals(node.locked, r.locked)
        assertEquals(node.opacity, r.opacity, 1e-4f)
        assertEquals(node.fill, r.fill, 1e-4f)
        assertEquals(node.blendMode, r.blendMode)
        assertEquals(node.clippedToBelow, r.clippedToBelow)
        assertEquals(node.alphaLock, r.alphaLock)
        assertEquals(node.offsetX, r.offsetX)
        assertEquals(node.offsetY, r.offsetY)
        assertEquals(node.solidColor, r.solidColor)
        assertTrue(node.gradientColors.contentEquals(r.gradientColors!!))
        assertEquals(271f, r.gradientAngleDeg, 1e-4f)
        assertEquals(false, r.expanded)
        assertEquals(false, r.effectsVisible)
        assertEquals(false, r.stylesExpanded)
        assertEquals("catatan", r.fallbackNote)
        assertEquals("style_id", r.appliedStyleId)
        assertEquals("Gaya", r.appliedStyleName)
        assertEquals("group_parent", r.parentId)
        assertEquals(node.scaleX, r.scaleX, 1e-4f)
        assertEquals(node.scaleY, r.scaleY, 1e-4f)
        assertEquals(node.rotationDeg, r.rotationDeg, 1e-4f)
        assertEquals(30, r.bitmap!!.width)
        assertEquals(20, r.bitmap!!.height)
        assertTrue(kotlin.math.abs(Color.alpha(r.bitmap!!.getPixel(0, 0)) - 200) <= 2)
        assertTrue(kotlin.math.abs(Color.red(r.bitmap!!.getPixel(0, 0)) - 10) <= 2)
        val rm = r.mask!!
        assertEquals(false, rm.enabled)
        assertEquals(true, rm.inverted)
        assertEquals(3.5f, rm.featherPx, 1e-4f)
        assertEquals(Color.WHITE, rm.bitmap!!.getPixel(5, 6))
        assertEquals(Color.BLACK, rm.bitmap!!.getPixel(0, 0))
        val ra = r.adjustment!!
        assertEquals(0.7f, ra.exposure, 1e-4f)
        assertEquals(-0.25f, ra.contrast, 1e-4f)
        assertEquals(0.3f, ra.highlights, 1e-4f)
        assertEquals(0.4f, ra.shadows, 1e-4f)
        assertEquals(0.2f, ra.temperature, 1e-4f)
        assertEquals(-0.1f, ra.tint, 1e-4f)
        assertEquals(0.5f, ra.saturation, 1e-4f)
        assertEquals(0.15f, ra.vibrance, 1e-4f)
        assertEquals(0.2f, ra.grain, 1e-4f)
        assertEquals(0.35f, ra.vignette, 1e-4f)
        assertEquals(true, ra.blackAndWhite)
        assertEquals(true, ra.invert)
        assertEquals("lut_x", ra.lutId)
        assertEquals(0.4f, ra.lutIntensity, 1e-4f)
        assertEquals(0.7f, ra.rgbCurve[1].y, 1e-4f)
        assertTrue(r.style.dropShadowEnabled && r.style.strokeEnabled)
        com.example.engine.data.ProjectRepository.deleteProject(context, doc.id)
    }

}
