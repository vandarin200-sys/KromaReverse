package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.retouch.PatchRemoveEngine
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PatchRemoveEngineTest {

    @Test
    fun removeWatermarkAcrossComicBorder_preservesSharpEdgeAndWhiteGutter() {
        val w = 160
        val h = 120
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

        // Draw comic panel: textured brown wood on top, crisp black border, pure white gutter below
        for (y in 0 until h) {
            for (x in 0 until w) {
                val c = when {
                    y < 60 -> {
                        val grain = ((x / 4 + y / 3) % 3 - 1) * 6
                        Color.rgb(
                            (92 + grain).coerceIn(0, 255),
                            (62 + grain).coerceIn(0, 255),
                            (42 + grain).coerceIn(0, 255)
                        )
                    }
                    y in 60..62 -> Color.rgb(18, 18, 18) // sharp panel border
                    else -> Color.rgb(255, 255, 255) // pure white gutter
                }
                bmp.setPixel(x, y, c)
            }
        }

        // Paint black watermark banner with white inner letters spanning right across the panel edge
        for (y in 46..74) {
            for (x in 48..112) {
                val isText = (y in 56..63) && ((x / 4) % 2 == 0)
                bmp.setPixel(x, y, if (isText) Color.WHITE else Color.rgb(14, 14, 14))
            }
        }

        // User paints a horizontal mask stroke covering the watermark
        val stroke = (48..112 step 4).map { x -> x.toFloat() / (w - 1) to 60f / (h - 1) }

        val startMs = System.currentTimeMillis()
        val out = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = stroke,
            brushRadiusNorm = 16f / h.toFloat(),
            featherPx = 6
        )
        val elapsedMs = System.currentTimeMillis() - startMs
        val res = out.bitmap

        assertTrue("Inpainting took too long: ${elapsedMs}ms", elapsedMs < 8_000L)
        assertTrue(
            "Expected edge-aware summary label, got '${out.analysis.summaryLabel}'",
            out.analysis.summaryLabel.isNotBlank()
        )

        // Check bottom gutter stays crisp white (no brown fog smear)
        var whiteGutterPass = 0
        var whiteGutterTotal = 0
        for (y in 68..74) {
            for (x in 56..104) {
                whiteGutterTotal++
                val p = res.getPixel(x, y)
                if (Color.red(p) >= 240 && Color.green(p) >= 240 && Color.blue(p) >= 240) {
                    whiteGutterPass++
                }
            }
        }
        val whiteRatio = whiteGutterPass.toFloat() / whiteGutterTotal.toFloat()
        assertTrue(
            "Bottom white gutter smeared! Only ${(whiteRatio * 100).toInt()}% pure white",
            whiteRatio >= 0.85f
        )

        // Check top wood artwork stays warm brown (no white smear upward)
        var brownTopPass = 0
        var brownTopTotal = 0
        for (y in 46..54) {
            for (x in 56..104) {
                brownTopTotal++
                val p = res.getPixel(x, y)
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                if (r in 70..120 && g in 40..90 && b in 22..70 && r > b) {
                    brownTopPass++
                }
            }
        }
        val brownRatio = brownTopPass.toFloat() / brownTopTotal.toFloat()
        assertTrue(
            "Top brown panel smeared or darkened! Only ${(brownRatio * 100).toInt()}% matched wood tone",
            brownRatio >= 0.85f
        )

        // Check the sharp horizontal panel border line extends cleanly across the hole
        var darkBorderHits = 0
        for (x in 56..104) {
            var columnHasBorder = false
            for (y in 58..64) {
                val p = res.getPixel(x, y)
                if (Color.red(p) < 60 && Color.green(p) < 60 && Color.blue(p) < 60) {
                    columnHasBorder = true
                    break
                }
            }
            if (columnHasBorder) darkBorderHits++
        }
        val borderRatio = darkBorderHits.toFloat() / (104 - 56 + 1)
        assertTrue(
            "Sharp comic panel border was lost! Only ${(borderRatio * 100).toInt()}% restored",
            borderRatio >= 0.80f
        )

        bmp.recycle()
        res.recycle()
    }

    @Test
    fun removeWatermarkTouchingLeftImageEdge_preservesCrispGutterAndNoCrash() {
        val w = 140
        val h = 110
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                bmp.setPixel(
                    x, y, when {
                        y < 54 -> Color.rgb(88, 58, 38)
                        y in 54..56 -> Color.rgb(16, 16, 16)
                        else -> Color.rgb(255, 255, 255)
                    }
                )
            }
        }
        // Watermark right at left image edge (x = 0..46)
        for (y in 42..68) {
            for (x in 0..46) {
                bmp.setPixel(x, y, if (y in 50..59 && x % 5 == 0) Color.WHITE else Color.rgb(12, 12, 12))
            }
        }
        val stroke = (0..46 step 4).map { x -> x.toFloat() / (w - 1) to 55f / (h - 1) }
        val res = PatchRemoveEngine.removeMaskedRegionWithReport(
            source = bmp,
            maskPointsNorm = stroke,
            brushRadiusNorm = 15f / h.toFloat(),
            featherPx = 6
        ).bitmap

        var whitePass = 0
        var total = 0
        for (y in 62..68) {
            for (x in 0..40) {
                total++
                val p = res.getPixel(x, y)
                if (Color.red(p) >= 240 && Color.green(p) >= 240 && Color.blue(p) >= 240) whitePass++
            }
        }
        val whiteRatio = whitePass.toFloat() / total.toFloat()
        assertTrue(
            "Left-edge gutter smeared! Only ${(whiteRatio * 100).toInt()}% pure white",
            whiteRatio >= 0.85f
        )

        var brownPass = 0
        var brownTotal = 0
        for (y in 42..50) {
            for (x in 0..40) {
                brownTotal++
                val p = res.getPixel(x, y)
                if (Color.red(p) in 68..112 && Color.green(p) in 38..80 && Color.blue(p) in 20..58) {
                    brownPass++
                }
            }
        }
        val brownRatio = brownPass.toFloat() / brownTotal.toFloat()
        assertTrue(
            "Left-edge top panel smeared! Only ${(brownRatio * 100).toInt()}% brown",
            brownRatio >= 0.85f
        )

        bmp.recycle()
        res.recycle()
    }
}
