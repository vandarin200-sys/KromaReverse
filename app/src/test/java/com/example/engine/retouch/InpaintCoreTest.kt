package com.example.engine.retouch

import kotlin.math.abs
import kotlin.math.log10
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ground-truth tests of the inpainting pre/post-processing. The network is replaced by a simple
 * diffusion fill, so these measure the pipeline around the model, not LaMa's own quality.
 */
class InpaintCoreTest {
    private val net = 512

    private class Scene(val w: Int, val h: Int) {
        val truth = IntArray(w * h) { 40 + (it % w) * 150 / w + (it / w) * 40 / h }
        val hole = BooleanArray(w * h)
        fun stroke(x0: Int, y0: Int, sw: Int, sh: Int) {
            for (y in y0 until y0 + sh) for (x in x0 until x0 + sw) hole[y * w + x] = true
        }
        /** Text painted pure red on the masked pixels. */
        fun channel(text: Int) = IntArray(w * h) { if (hole[it]) text else truth[it] }
    }

    private fun diffusionRunner(bias: Float = 0f, seenRedContext: BooleanArray? = null) = InpaintRunner { image, mask ->
        val plane = net * net
        if (seenRedContext != null) {
            for (p in 0 until plane) {
                if (mask[p] == 0f && image[p] - image[plane + p] > 0.5f) seenRedContext[0] = true
            }
        }
        val out = FloatArray(3 * plane)
        for (c in 0 until 3) {
            val v = FloatArray(plane) { image[c * plane + it] * 255f }
            val done = BooleanArray(plane) { mask[it] == 0f }
            var frontier = (0 until plane).filter { !done[it] }
            while (frontier.isNotEmpty()) {
                val next = ArrayList<Int>()
                val values = HashMap<Int, Float>()
                for (p in frontier) {
                    var sum = 0f
                    var count = 0
                    for (q in intArrayOf(p - 1, p + 1, p - net, p + net)) {
                        if (q in 0 until plane && done[q]) { sum += v[q]; count++ }
                    }
                    if (count > 0) values[p] = sum / count else next.add(p)
                }
                if (values.isEmpty()) break
                for ((p, value) in values) { v[p] = value; done[p] = true }
                frontier = next
            }
            for (p in 0 until plane) out[c * plane + p] = if (mask[p] == 0f) v[p] else v[p] + bias
        }
        out
    }

    private fun psnr(scene: Scene, result: IntArray): Double {
        var sum = 0.0
        var count = 0
        for (i in result.indices) if (scene.hole[i]) {
            val d = (result[i] - scene.truth[i]).toDouble()
            sum += d * d
            count++
        }
        return 10 * log10(255.0 * 255.0 / (sum / count).coerceAtLeast(1e-9))
    }

    private fun run(scene: Scene, unknown: BooleanArray?, hole: BooleanArray, runner: InpaintRunner): List<IntArray> {
        val r = scene.channel(255)
        val g = scene.channel(0)
        val b = scene.channel(0)
        assertTrue(InpaintCore.inpaint(scene.w, scene.h, hole, unknown, r, g, b, net, runner))
        return listOf(r, g, b)
    }

    @Test
    fun pixelsOutsideMaskStayIdentical() {
        val scene = Scene(640, 600)
        scene.stroke(200, 200, 120, 14)
        val (r, g, _) = run(scene, null, scene.hole, diffusionRunner())
        for (i in r.indices) if (!scene.hole[i]) {
            assertEquals(scene.truth[i], r[i])
            assertEquals(scene.truth[i], g[i])
        }
        assertTrue("PSNR ${psnr(scene, r)}", psnr(scene, r) > 35.0)
    }

    @Test
    fun neighbouringLettersAreNeverUsedAsContext() {
        val scene = Scene(900, 900)
        scene.stroke(200, 200, 60, 12)
        scene.stroke(200, 240, 60, 12)
        val first = BooleanArray(scene.hole.size) { scene.hole[it] && it / scene.w < 230 }
        val others = BooleanArray(scene.hole.size) { scene.hole[it] && !first[it] }
        // Downscaled path too: a window wider than the model must not average text into context.
        val leaked = BooleanArray(1)
        val (r, _, _) = run(scene, others, first, diffusionRunner(seenRedContext = leaked))
        assertFalse("text color reached the model context", leaked[0])
        for (i in r.indices) if (others[i]) assertEquals(255, r[i])
    }

    @Test
    fun wideHoleUsesNativeScaleTilesAndKeepsThinStrokesMasked() {
        val scene = Scene(1400, 1400)
        for (y in 200 until 1100 step 2) scene.stroke(200, y, 900, 1)
        val windows = InpaintCore.planWindows(scene.w, scene.h, scene.hole, net)
        assertTrue(windows.size > 1)
        assertTrue("wide holes must never be downscaled", windows.all { it.side == net })
        val leaked = BooleanArray(1)
        run(scene, null, scene.hole, diffusionRunner(seenRedContext = leaked))
        assertFalse(leaked[0])
    }

    @Test
    fun exposureShiftOfTheModelIsCorrectedAtTheBoundary() {
        val scene = Scene(600, 600)
        scene.stroke(200, 250, 160, 40)
        val (r, _, _) = run(scene, null, scene.hole, diffusionRunner(bias = 20f))
        assertTrue("PSNR ${psnr(scene, r)}", psnr(scene, r) > 35.0)
    }

    @Test
    fun largeTextAreaIsTiledWithoutSeams() {
        val scene = Scene(1600, 1500)
        for (y in 100 until 1400 step 90) scene.stroke(100, y, 1400, 14)
        val windows = InpaintCore.planWindows(scene.w, scene.h, scene.hole, net)
        assertTrue(windows.size > 1)
        assertTrue(windows.all { it.side == net })
        val (r, _, _) = run(scene, null, scene.hole, diffusionRunner(bias = 12f))
        var worst = 0
        for (i in r.indices) if (scene.hole[i]) worst = maxOf(worst, abs(r[i] - scene.truth[i]))
        assertTrue("worst error $worst", worst <= 14)
        assertTrue("PSNR ${psnr(scene, r)}", psnr(scene, r) > 35.0)
    }

    @Test
    fun thinDenseStripKeepsNativeScaleTiles() {
        val scene = Scene(1000, 512)
        scene.stroke(100, 200, 700, 40)
        val windows = InpaintCore.planWindows(scene.w, scene.h, scene.hole, net)
        assertTrue(windows.size > 1)
        assertTrue(windows.all { it.side == net })
        val (r, _, _) = run(scene, null, scene.hole, diffusionRunner())
        assertTrue("PSNR ${psnr(scene, r)}", psnr(scene, r) > 30.0)
    }

    @Test
    fun cancelLeavesPixelsUntouched() {
        val scene = Scene(600, 600)
        scene.stroke(200, 250, 100, 20)
        val r = scene.channel(255)
        val before = r.copyOf()
        val ok = InpaintCore.inpaint(
            scene.w, scene.h, scene.hole, null, r, scene.channel(0), scene.channel(0), net,
            diffusionRunner(), isCancelled = { true }
        )
        assertFalse(ok)
        assertArrayEquals(before, r)
    }

    @Test
    fun hugeComponentStaysInOnePiece() {
        val mask = BooleanArray(900 * 900) { true }
        val found = InpaintCore.components(mask, 900, 900)
        assertEquals(1, found.size)
        assertEquals(900 * 900, found[0].pixelIndices.size)
    }

    @Test
    fun dilationFollowsResolution() {
        assertEquals(2, InpaintCore.adaptiveDilatePx(800, 4000))
        assertEquals(4, InpaintCore.adaptiveDilatePx(1600, 2400))
        assertEquals(6, InpaintCore.adaptiveDilatePx(4000, 4000))
    }
}
