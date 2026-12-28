package com.example.engine.retouch

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** One network forward pass. [image] is CHW RGB in 0..1, [mask] is 1 = fill. Returns CHW in 0..1 or 0..255. */
internal fun interface InpaintRunner {
    fun run(image: FloatArray, mask: FloatArray): FloatArray?
}

internal class MaskComponent(
    val minX: Int,
    val minY: Int,
    val maxX: Int,
    val maxY: Int,
    val pixelIndices: IntArray
)

/**
 * Android-free pre/post-processing for fixed-size inpainting models (LaMa contract):
 * window planning, hole-aware resampling, boundary color correction and compositing.
 */
internal object InpaintCore {
    private const val TILE_MARGIN = 64
    private const val SPARSE_COVERAGE = 0.35f
    private const val MAX_CORRECTION = 32f
    private const val EDGE_MISMATCH = 48f

    /** Extra mask growth that covers anti-aliased glyph edges, scaled to the image resolution. */
    fun adaptiveDilatePx(width: Int, height: Int): Int = (min(width, height) / 400f).roundToInt().coerceIn(2, 6)

    /** 4-connected components. The queue grows as needed and doubles as the pixel list. */
    fun components(mask: BooleanArray, w: Int, h: Int): List<MaskComponent> {
        val visited = BooleanArray(w * h)
        val out = ArrayList<MaskComponent>()
        var queue = IntArray(1024)
        for (start in 0 until w * h) {
            if (!mask[start] || visited[start]) continue
            var head = 0
            var tail = 0
            fun push(i: Int) {
                if (!mask[i] || visited[i]) return
                visited[i] = true
                if (tail == queue.size) queue = queue.copyOf(queue.size * 2)
                queue[tail++] = i
            }
            push(start)
            var minX = w
            var minY = h
            var maxX = 0
            var maxY = 0
            while (head < tail) {
                val cur = queue[head++]
                val y = cur / w
                val x = cur - y * w
                minX = min(minX, x); maxX = max(maxX, x)
                minY = min(minY, y); maxY = max(maxY, y)
                if (x > 0) push(cur - 1)
                if (x + 1 < w) push(cur + 1)
                if (y > 0) push(cur - w)
                if (y + 1 < h) push(cur + w)
            }
            out += MaskComponent(minX, minY, maxX, maxY, queue.copyOf(tail))
        }
        return out
    }

    /** Square model window at ([x], [y]) and the part of the ROI ([cx0], [cy0])..([cx1], [cy1]) it may write. */
    data class Window(
        val x: Int, val y: Int, val side: Int,
        val cx0: Int, val cy0: Int, val cx1: Int, val cy1: Int
    )

    /**
     * Small holes get one window at native model scale. Large sparse holes (text) are tiled at native
     * scale so strokes stay sharp. Large solid holes get one downscaled window to keep global context.
     */
    fun planWindows(rw: Int, rh: Int, hole: BooleanArray, netSize: Int): List<Window> {
        var minX = rw
        var minY = rh
        var maxX = -1
        var maxY = -1
        var count = 0
        for (y in 0 until rh) for (x in 0 until rw) {
            if (!hole[y * rw + x]) continue
            minX = min(minX, x); maxX = max(maxX, x)
            minY = min(minY, y); maxY = max(maxY, y)
            count++
        }
        if (count == 0) return emptyList()
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        val holeSide = max(bw, bh)
        val longSide = max(rw, rh)
        val inner = netSize - 2 * TILE_MARGIN

        fun origin(center: Int, side: Int, length: Int) =
            if (side >= length) -(side - length) / 2 else (center - side / 2).coerceIn(0, length - side)

        fun single(side: Int) = listOf(
            Window(origin((minX + maxX) / 2, side, rw), origin((minY + maxY) / 2, side, rh), side, 0, 0, rw, rh)
        )

        if (holeSide <= inner) return single(min(netSize, longSide))
        if (count.toFloat() / (bw.toLong() * bh) >= SPARSE_COVERAGE) {
            return single(min(longSide, max(netSize, (holeSide * 1.6f).toInt())))
        }

        val tiles = ArrayList<Window>()
        var top = minY
        while (top <= maxY) {
            var left = minX
            val bottom = min(maxY + 1, top + inner)
            while (left <= maxX) {
                val right = min(maxX + 1, left + inner)
                tiles += Window(
                    origin((left + right) / 2, netSize, rw),
                    origin((top + bottom) / 2, netSize, rh),
                    netSize, left, top, right, bottom
                )
                left += inner
            }
            top += inner
        }
        return tiles
    }

    /**
     * Fills [hole] pixels of [r]/[g]/[b] in place. [unknown] marks pixels that must never be used as
     * context (other text still waiting to be removed). Returns false on cancel or model failure, in
     * which case the color arrays are left untouched.
     */
    fun inpaint(
        rw: Int,
        rh: Int,
        hole: BooleanArray,
        unknown: BooleanArray?,
        r: IntArray,
        g: IntArray,
        b: IntArray,
        netSize: Int,
        runner: InpaintRunner,
        isCancelled: () -> Boolean = { false },
        onWindow: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): Boolean {
        val n = rw * rh
        val pending = hole.copyOf(n)
        val outR = r.copyOf(n)
        val outG = g.copyOf(n)
        val outB = b.copyOf(n)
        val windows = planWindows(rw, rh, pending, netSize)
        val plane = netSize * netSize
        val image = FloatArray(3 * plane)
        val mask = FloatArray(plane)

        for ((index, win) in windows.withIndex()) {
            if (isCancelled()) return false
            if (!hasPending(pending, rw, win)) continue
            onWindow(index, windows.size)
            fillTensor(rw, rh, pending, unknown, outR, outG, outB, win, netSize, image, mask)
            val output = runner.run(image, mask) ?: return false
            if (isCancelled() || output.size < 3 * plane) return false
            compose(rw, rh, pending, unknown, outR, outG, outB, win, netSize, output)
        }
        for (i in 0 until n) if (hole[i]) {
            r[i] = outR[i]; g[i] = outG[i]; b[i] = outB[i]
        }
        return true
    }

    private fun hasPending(pending: BooleanArray, rw: Int, win: Window): Boolean {
        for (y in win.cy0 until win.cy1) for (x in win.cx0 until win.cx1) if (pending[y * rw + x]) return true
        return false
    }

    /** Resamples one window to the model size without ever mixing masked colors into known pixels. */
    fun fillTensor(
        rw: Int, rh: Int, pending: BooleanArray, unknown: BooleanArray?,
        r: IntArray, g: IntArray, b: IntArray,
        win: Window, netSize: Int, image: FloatArray, mask: FloatArray
    ) {
        val plane = netSize * netSize
        val scale = win.side.toFloat() / netSize
        for (ny in 0 until netSize) {
            for (nx in 0 until netSize) {
                var sr = 0f
                var sg = 0f
                var sb = 0f
                var weight = 0f
                var masked = false
                fun tap(wx: Int, wy: Int, w: Float) {
                    if (w <= 0.001f) return
                    val x = win.x + wx
                    val y = win.y + wy
                    val i = y.coerceIn(0, rh - 1) * rw + x.coerceIn(0, rw - 1)
                    if (pending[i] || unknown?.get(i) == true) {
                        masked = true
                        return
                    }
                    sr += r[i] * w; sg += g[i] * w; sb += b[i] * w
                    weight += w
                }
                if (scale > 1f) {
                    // Area average: every source pixel counts, so thin strokes cannot slip between samples.
                    val x1 = min(win.side, ceil((nx + 1) * scale).toInt())
                    val y1 = min(win.side, ceil((ny + 1) * scale).toInt())
                    for (wy in floor(ny * scale).toInt() until y1) {
                        for (wx in floor(nx * scale).toInt() until x1) tap(wx, wy, 1f)
                    }
                } else {
                    val sx = ((nx + 0.5f) * scale - 0.5f).coerceIn(0f, (win.side - 1).toFloat())
                    val sy = ((ny + 0.5f) * scale - 0.5f).coerceIn(0f, (win.side - 1).toFloat())
                    val x0 = sx.toInt()
                    val y0 = sy.toInt()
                    val fx = sx - x0
                    val fy = sy - y0
                    tap(x0, y0, (1f - fx) * (1f - fy))
                    tap(x0 + 1, y0, fx * (1f - fy))
                    tap(x0, y0 + 1, (1f - fx) * fy)
                    tap(x0 + 1, y0 + 1, fx * fy)
                }
                val p = ny * netSize + nx
                val norm = if (masked || weight <= 0f) 0f else 1f / (weight * 255f)
                mask[p] = if (masked) 1f else 0f
                image[p] = sr * norm
                image[plane + p] = sg * norm
                image[2 * plane + p] = sb * norm
            }
        }
    }

    /** Upsamples the prediction, matches it to the surrounding colors and writes the window's core. */
    private fun compose(
        rw: Int, rh: Int, pending: BooleanArray, unknown: BooleanArray?,
        r: IntArray, g: IntArray, b: IntArray,
        win: Window, netSize: Int, output: FloatArray
    ) {
        val plane = netSize * netSize
        var peak = 0f
        for (i in 0 until 3 * plane) if (output[i] > peak) peak = output[i]
        val gain = if (peak <= 1.5f) 255f else 1f

        val x0 = max(0, win.x)
        val y0 = max(0, win.y)
        val w = min(rw, win.x + win.side) - x0
        val h = min(rh, win.y + win.side) - y0
        if (w <= 0 || h <= 0) return
        val pred = Array(3) { FloatArray(w * h) }
        val inv = netSize.toFloat() / win.side
        for (y in 0 until h) {
            val sy = ((y0 + y - win.y + 0.5f) * inv - 0.5f).coerceIn(0f, (netSize - 1).toFloat())
            val iy = sy.toInt()
            val iy1 = min(netSize - 1, iy + 1)
            val fy = sy - iy
            for (x in 0 until w) {
                val sx = ((x0 + x - win.x + 0.5f) * inv - 0.5f).coerceIn(0f, (netSize - 1).toFloat())
                val ix = sx.toInt()
                val ix1 = min(netSize - 1, ix + 1)
                val fx = sx - ix
                for (c in 0 until 3) {
                    val base = c * plane
                    val top = output[base + iy * netSize + ix] * (1f - fx) + output[base + iy * netSize + ix1] * fx
                    val bottom = output[base + iy1 * netSize + ix] * (1f - fx) + output[base + iy1 * netSize + ix1] * fx
                    pred[c][y * w + x] = (top * (1f - fy) + bottom * fy) * gain
                }
            }
        }

        // Color step between each hole-edge prediction and its known neighbours, diffused inward.
        // Measured inside the hole because LaMa exports copy known pixels straight into the output.
        val err = Array(3) { FloatArray(w * h) }
        val known = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val i = (y0 + y) * rw + x0 + x
            if (!pending[i]) continue
            var dr = 0f
            var dg = 0f
            var db = 0f
            var count = 0
            val p = y * w + x
            fun sample(sx: Int, sy: Int) {
                if (sx < 0 || sy < 0 || sx >= rw || sy >= rh) return
                val j = sy * rw + sx
                if (pending[j] || unknown?.get(j) == true) return
                val er = r[j] - pred[0][p]
                val eg = g[j] - pred[1][p]
                val eb = b[j] - pred[2][p]
                // A big step is a line or edge in the artwork, not an exposure shift.
                if (max(abs(er), max(abs(eg), abs(eb))) > EDGE_MISMATCH) return
                dr += er; dg += eg; db += eb
                count++
            }
            sample(x0 + x - 1, y0 + y)
            sample(x0 + x + 1, y0 + y)
            sample(x0 + x, y0 + y - 1)
            sample(x0 + x, y0 + y + 1)
            if (count == 0) continue
            err[0][p] = dr / count; err[1][p] = dg / count; err[2][p] = db / count
            known[p] = 1f
        }
        pullPush(err, known, w, h)

        for (y in max(y0, win.cy0) until min(y0 + h, win.cy1)) {
            for (x in max(x0, win.cx0) until min(x0 + w, win.cx1)) {
                val i = y * rw + x
                if (!pending[i]) continue
                val p = (y - y0) * w + (x - x0)
                fun out(c: Int) =
                    (pred[c][p] + err[c][p].coerceIn(-MAX_CORRECTION, MAX_CORRECTION)).roundToInt().coerceIn(0, 255)
                r[i] = out(0); g[i] = out(1); b[i] = out(2)
                pending[i] = false
            }
        }
    }

    /** Pull-push interpolation: fills entries with weight 0 smoothly from the weighted ones. */
    private fun pullPush(values: Array<FloatArray>, weight: FloatArray, w: Int, h: Int) {
        if (w <= 1 && h <= 1) return
        val cw = (w + 1) / 2
        val ch = (h + 1) / 2
        val coarse = Array(values.size) { FloatArray(cw * ch) }
        val coarseWeight = FloatArray(cw * ch)
        for (y in 0 until h) for (x in 0 until w) {
            val p = y * w + x
            if (weight[p] <= 0f) continue
            val q = (y / 2) * cw + x / 2
            coarseWeight[q] += 1f
            for (c in values.indices) coarse[c][q] += values[c][p]
        }
        for (q in coarseWeight.indices) {
            if (coarseWeight[q] <= 0f) continue
            for (c in values.indices) coarse[c][q] /= coarseWeight[q]
            coarseWeight[q] = 1f
        }
        pullPush(coarse, coarseWeight, cw, ch)
        for (y in 0 until h) {
            val fy = ((y - 0.5f) / 2f).coerceIn(0f, (ch - 1).toFloat())
            val y0 = fy.toInt()
            val y1 = min(ch - 1, y0 + 1)
            val ty = fy - y0
            for (x in 0 until w) {
                val p = y * w + x
                if (weight[p] > 0f) continue
                val fx = ((x - 0.5f) / 2f).coerceIn(0f, (cw - 1).toFloat())
                val x0 = fx.toInt()
                val x1 = min(cw - 1, x0 + 1)
                val tx = fx - x0
                for (c in values.indices) {
                    val top = coarse[c][y0 * cw + x0] * (1f - tx) + coarse[c][y0 * cw + x1] * tx
                    val bottom = coarse[c][y1 * cw + x0] * (1f - tx) + coarse[c][y1 * cw + x1] * tx
                    values[c][p] = top * (1f - ty) + bottom * ty
                }
            }
        }
    }
}
