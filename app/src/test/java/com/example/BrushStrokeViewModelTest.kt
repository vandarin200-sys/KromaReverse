package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.example.engine.model.CanvasTool
import com.example.engine.model.LayerKind
import com.example.ui.KromaViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * ViewModel integration tests: one stroke = one undo step, accurate undo/redo, cancellation
 * and fast multi-point input on the real worker pipeline.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrushStrokeViewModelTest {

    private fun pump(vm: KromaViewModel, timeoutMs: Long = 4000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return true
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
        return condition()
    }

    private fun countNonWhite(bmp: Bitmap): Int {
        var c = 0
        for (y in 0 until bmp.height) for (x in 0 until bmp.width) {
            if (bmp.getPixel(x, y) != Color.WHITE) c++
        }
        return c
    }

    @Test
    fun oneStrokeIsOneUndoOneRedoAndRestoresPixelsAccurately() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = KromaViewModel(app)
        vm.createBlankProject(96, 96, "BrushUndoTest")
        shadowOf(Looper.getMainLooper()).idle()
        val beforeDoc = vm.uiState.value.document!!
        val beforeLayer = beforeDoc.layers.first { it.kind == LayerKind.RASTER }
        val original = beforeLayer.bitmap!!
        assertEquals(0, countNonWhite(original))

        // One long fast stroke: many samples arrive before the worker finishes.
        vm.beginBrushStroke(0.1f, 0.5f, 1f)
        for (i in 1..200) {
            val x = 0.1f + (0.8f * i / 200f)
            val y = 0.5f + kotlin.math.sin(i * 0.05f) * 0.08f
            vm.continueBrushStroke(x, y, 1f)
        }
        vm.endBrushStroke()

        val committed = pump(vm) {
            val doc = vm.uiState.value.document
            doc != null && doc.layers.first { it.kind == LayerKind.RASTER }.bitmap !== original
        }
        assertTrue("stroke commit did not complete", committed)
        val paintedDoc = vm.uiState.value.document!!
        val paintedBitmap = paintedDoc.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        assertNotEquals(original, paintedBitmap)
        assertTrue("stroke must paint pixels", countNonWhite(paintedBitmap) > 50)
        assertTrue(vm.uiState.value.canUndo)
        // One stroke must add exactly one history entry on top of document-open entry.
        assertEquals(2, vm.uiState.value.historyEntries.size)
        assertFalse(vm.uiState.value.canRedo)

        // Undo restores the exact original bitmap (pixels untouched by the stroke).
        assertTrue(vm.undo())
        val undone = vm.uiState.value.document!!
        val undoneBmp = undone.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        assertSame("undo restores original bitmap", original, undoneBmp)
        assertEquals(0, countNonWhite(undoneBmp))
        assertTrue(vm.uiState.value.canRedo)

        // Redo restores the exact painted bitmap.
        assertTrue(vm.redo())
        val redone = vm.uiState.value.document!!
        val redoneBmp = redone.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        assertSame("redo restores painted bitmap", paintedBitmap, redoneBmp)
        assertTrue(countNonWhite(redoneBmp) > 50)
    }

    @Test
    fun cancelledStrokeLeavesNoPixelsAndNoHistoryEntry() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = KromaViewModel(app)
        vm.createBlankProject(80, 80, "CancelTest")
        shadowOf(Looper.getMainLooper()).idle()
        val doc = vm.uiState.value.document!!
        val original = doc.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        assertFalse(vm.uiState.value.canUndo)

        vm.beginBrushStroke(0.2f, 0.2f, 1f)
        for (i in 1..40) vm.continueBrushStroke(0.2f + i * 0.015f, 0.2f + i * 0.015f, 1f)
        Thread.sleep(30)
        vm.cancelBrushStroke()
        shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(80)
        shadowOf(Looper.getMainLooper()).idle()

        val after = vm.uiState.value.document!!
        val afterBmp = after.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        assertSame("cancelled stroke leaves bitmap untouched", original, afterBmp)
        assertEquals(0, countNonWhite(afterBmp))
        assertFalse("cancelled stroke must not enter history", vm.uiState.value.canUndo)
        assertTrue(vm.strokeFrame.value == null)
    }

    @Test
    fun eraserStrokeOnTransparentLayerCommitsAndUndoRestores() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = KromaViewModel(app)
        vm.createBlankProject(64, 64, "EraserVmTest")
        shadowOf(Looper.getMainLooper()).idle()
        // Switch to eraser tool and paint over the white background so erase becomes transparent.
        vm.selectTool(CanvasTool.ERASER)
        shadowOf(Looper.getMainLooper()).idle()
        val original = vm.uiState.value.document!!.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        assertNotNull(original)

        vm.beginBrushStroke(0.3f, 0.5f, 1f)
        vm.continueBrushStroke(0.7f, 0.5f, 1f)
        vm.endBrushStroke()
        val committed = pump(vm) {
            vm.uiState.value.document?.layers?.first { it.kind == LayerKind.RASTER }?.bitmap !== original
        }
        assertTrue(committed)
        val erasedBmp = vm.uiState.value.document!!.layers.first { it.kind == LayerKind.RASTER }.bitmap!!
        val center = erasedBmp.getPixel(32, 32)
        assertTrue("eraser clears alpha instead of painting opaque white, got ${Color.alpha(center)}", Color.alpha(center) < 16)
        assertTrue(vm.undo())
        assertEquals("undo restores erased pixels", Color.WHITE,
            vm.uiState.value.document!!.layers.first { it.kind == LayerKind.RASTER }.bitmap!!.getPixel(32, 32))
    }

    @Test
    fun backToBackStrokesAreBothKeptAndUndoOneByOne() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = KromaViewModel(app)
        vm.createBlankProject(96, 96, "RapidStrokeTest")
        shadowOf(Looper.getMainLooper()).idle()
        fun bitmap() = vm.uiState.value.document!!.layers.first { it.kind == LayerKind.RASTER }.bitmap!!

        // Goresan kedua dimulai sebelum goresan pertama sempat ter-commit.
        for (y in listOf(0.25f, 0.75f)) {
            vm.beginBrushStroke(0.1f, y, 1f)
            vm.continueBrushStroke(0.9f, y, 1f)
            vm.endBrushStroke()
        }
        assertTrue(pump(vm) { vm.uiState.value.historyEntries.size == 3 })
        assertNotEquals(Color.WHITE, bitmap().getPixel(48, 24))
        assertNotEquals(Color.WHITE, bitmap().getPixel(48, 72))

        assertTrue(vm.undo())
        assertNotEquals(Color.WHITE, bitmap().getPixel(48, 24))
        assertEquals(Color.WHITE, bitmap().getPixel(48, 72))
        assertTrue(vm.undo())
        assertEquals(0, countNonWhite(bitmap()))
    }
}
