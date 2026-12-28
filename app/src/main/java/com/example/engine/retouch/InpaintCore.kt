package com.example.engine.retouch

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import com.example.engine.core.NativeRustCore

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
    fun adaptiveDilatePx(width: Int, height: Int): Int {
        NativeRustCore.inpaintDilatePx(width, height)?.let { return it }
        return (min(width, height) / 400f).roundToInt().coerceIn(2, 6)
    }

    /** 4-connected components. The queue grows as needed and doubles as the pixel list. */
    fun components(mask: BooleanArray, w: Int, h: Int): List<MaskComponent> {
        NativeRustCore.inpaintComponentsPacked(mask, w, h)?.let { return decodeComponents(it) }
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
     * Small holes get one window at native model scale. Large solid holes get one downscaled
     * window to keep global context. Long, thin holes (text lines, strokes) are tiled at native
     * scale so strokes stay sharp, even when the user painted the strip densely.
     */
    fun planWindows(rw: Int, rh: Int, hole: BooleanArray, netSize: Int): List<Window> {
        NativeRustCore.inpaintPlanWindowsPacked(rw, rh, hole, netSize)?.let { return decodeWindows(it) }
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
        // Only a hole that is dense and compact in both axes is downscaled. A thin strip keeps
        // native-scale tiles, so the plan no longer depends on how densely the stroke was painted.
        val solidBlob = count.toFloat() / (bw.toLong() * bh) >= SPARSE_COVERAGE &&
            min(bw, bh) > inner / 2
        if (solidBlob) {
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
        NativeRustCore.inpaintRun(
            rw, rh, hole, unknown, r, g, b, netSize, runner, isCancelled, onWindow
        )?.let { return it }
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

    private fun decodeComponents(packed: IntArray): List<MaskComponent> {
        if (packed.isEmpty()) return emptyList()
        val count = packed[0].coerceAtLeast(0)
        val out = ArrayList<MaskComponent>(count)
        var cursor = 1
        for (c in 0 until count) {
            if (cursor + 5 > packed.size) break
            val minX = packed[cursor]
            val minY = packed[cursor + 1]
            val maxX = packed[cursor + 2]
            val maxY = packed[cursor + 3]
            val len = packed[cursor + 4].coerceAtLeast(0)
            cursor += 5
            if (cursor + len > packed.size) break
            out += MaskComponent(minX, minY, maxX, maxY, packed.copyOfRange(cursor, cursor + len))
            cursor += len
        }
        return out
    }

    private fun decodeWindows(packed: IntArray): List<Window> {
        if (packed.isEmpty()) return emptyList()
        val count = packed[0].coerceAtLeast(0)
        val out = ArrayList<Window>(count)
        var cursor = 1
        for (w in 0 until count) {
            if (cursor + 7 > packed.size) break
            out += Window(
                packed[cursor], packed[cursor + 1], packed[cursor + 2],
                packed[cursor + 3], packed[cursor + 4], packed[cursor + 5], packed[cursor + 6]
            )
            cursor += 7
        }
        return out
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
        if (scale > 1f) {
            // Area average: every source pixel counts, so thin strokes cannot slip between samples.
            val xStart = IntArray(netSize)
            val xEnd = IntArray(netSize)
            for (nx in 0 until netSize) {
                val start = min(win.side - 1, floor(nx * scale).toInt())
                xStart[nx] = start
                xEnd[nx] = min(win.side, max(start + 1, ceil((nx + 1) * scale).toInt()))
            }
            for (ny in 0 until netSize) {
                val sy = min(win.side - 1, floor(ny * scale).toInt())
                val ey = min(win.side, max(sy + 1, ceil((ny + 1) * scale).toInt()))
                val outRow = ny * netSize
                for (nx in 0 until netSize) {
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    var weight = 0f
                    var masked = false
                    val xs = xStart[nx]
                    val xe = xEnd[nx]
                    for (wy in sy until ey) {
                        val row = (win.y + wy).coerceIn(0, rh - 1) * rw
                        for (wx in xs until xe) {
                            val i = row + (win.x + wx).coerceIn(0, rw - 1)
                            if (pending[i] || unknown?.get(i) == true) {
                                masked = true
                            } else {
                                sr += r[i]; sg += g[i]; sb += b[i]
                                weight += 1f
                            }
                        }
                    }
                    val p = outRow + nx
                    val norm = if (masked || weight <= 0f) 0f else 1f / (weight * 255f)
                    mask[p] = if (masked) 1f else 0f
                    image[p] = sr * norm
                    image[plane + p] = sg * norm
                    image[2 * plane + p] = sb * norm
                }
            }
            return
        }

        // Bilinear. Source indices and weights are precomputed once per axis, then taps are inlined.
        val ix0 = IntArray(netSize)
        val ix1 = IntArray(netSize)
        val fxArr = FloatArray(netSize)
        for (nx in 0 until netSize) {
            val sx = ((nx + 0.5f) * scale - 0.5f).coerceIn(0f, (win.side - 1).toFloat())
            val x0 = sx.toInt()
            ix0[nx] = (win.x + x0).coerceIn(0, rw - 1)
            ix1[nx] = (win.x + min(x0 + 1, win.side - 1)).coerceIn(0, rw - 1)
            fxArr[nx] = sx - x0
        }
        val iy0 = IntArray(netSize)
        val iy1 = IntArray(netSize)
        val fyArr = FloatArray(netSize)
        for (ny in 0 until netSize) {
            val sy = ((ny + 0.5f) * scale - 0.5f).coerceIn(0f, (win.side - 1).toFloat())
            val y0 = sy.toInt()
            iy0[ny] = (win.y + y0).coerceIn(0, rh - 1)
            iy1[ny] = (win.y + min(y0 + 1, win.side - 1)).coerceIn(0, rh - 1)
            fyArr[ny] = sy - y0
        }
        for (ny in 0 until netSize) {
            val row0 = iy0[ny] * rw
            val row1 = iy1[ny] * rw
            val wy0 = 1f - fyArr[ny]
            val wy1 = fyArr[ny]
            val outRow = ny * netSize
            for (nx in 0 until netSize) {
                val x0 = ix0[nx]
                val x1 = ix1[nx]
                val fx = fxArr[nx]
                val wx0 = 1f - fx
                val wx1 = fx
                val w00 = wy0 * wx0
                val w01 = wy0 * wx1
                val w10 = wy1 * wx0
                val w11 = wy1 * wx1
                var sr = 0f
                var sg = 0f
                var sb = 0f
                var weight = 0f
                var masked = false
                if (w00 > 0.001f) {
                    val i = row0 + x0
                    if (pending[i] || unknown?.get(i) == true) masked = true else {
                        sr += r[i] * w00; sg += g[i] * w00; sb += b[i] * w00; weight += w00
                    }
                }
                if (w01 > 0.001f) {
                    val i = row0 + x1
                    if (pending[i] || unknown?.get(i) == true) masked = true else {
                        sr += r[i] * w01; sg += g[i] * w01; sb += b[i] * w01; weight += w01
                    }
                }
                if (w10 > 0.001f) {
                    val i = row1 + x0
                    if (pending[i] || unknown?.get(i) == true) masked = true else {
                        sr += r[i] * w10; sg += g[i] * w10; sb += b[i] * w10; weight += w10
                    }
                }
                if (w11 > 0.001f) {
                    val i = row1 + x1
                    if (pending[i] || unknown?.get(i) == true) masked = true else {
                        sr += r[i] * w11; sg += g[i] * w11; sb += b[i] * w11; weight += w11
                    }
                }
                val p = outRow + nx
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
        val predR = pred[0]
        val predG = pred[1]
        val predB = pred[2]
        val inv = netSize.toFloat() / win.side
        val ix0 = IntArray(w)
        val ix1 = IntArray(w)
        val fxArr = FloatArray(w)
        for (x in 0 until w) {
            val sx = ((x0 + x - win.x + 0.5f) * inv - 0.5f).coerceIn(0f, (netSize - 1).toFloat())
            val i0 = sx.toInt()
            ix0[x] = i0
            ix1[x] = min(netSize - 1, i0 + 1)
            fxArr[x] = sx - i0
        }
        for (y in 0 until h) {
            val sy = ((y0 + y - win.y + 0.5f) * inv - 0.5f).coerceIn(0f, (netSize - 1).toFloat())
            val iy = sy.toInt()
            val iy1 = min(netSize - 1, iy + 1)
            val fy = sy - iy
            val wy0 = 1f - fy
            val wy1 = fy
            val topRow = iy * netSize
            val botRow = iy1 * netSize
            val outRow = y * w
            for (x in 0 until w) {
                val ax = ix0[x]
                val bx = ix1[x]
                val fx = fxArr[x]
                val wx0 = 1f - fx
                val wx1 = fx
                val top0 = output[topRow + ax] * wx0 + output[topRow + bx] * wx1
                val bot0 = output[botRow + ax] * wx0 + output[botRow + bx] * wx1
                predR[outRow + x] = (top0 * wy0 + bot0 * wy1) * gain
                val off1 = plane
                val top1 = output[off1 + topRow + ax] * wx0 + output[off1 + topRow + bx] * wx1
                val bot1 = output[off1 + botRow + ax] * wx0 + output[off1 + botRow + bx] * wx1
                predG[outRow + x] = (top1 * wy0 + bot1 * wy1) * gain
                val off2 = 2 * plane
                val top2 = output[off2 + topRow + ax] * wx0 + output[off2 + topRow + bx] * wx1
                val bot2 = output[off2 + botRow + ax] * wx0 + output[off2 + botRow + bx] * wx1
                predB[outRow + x] = (top2 * wy0 + bot2 * wy1) * gain
            }
        }

        // Color step between each hole-edge prediction and its known neighbours, diffused inward.
        // Measured inside the hole because LaMa exports copy known pixels straight into the output.
        val err = Array(3) { FloatArray(w * h) }
        val errR = err[0]
        val errG = err[1]
        val errB = err[2]
        val known = FloatArray(w * h)
        val offX = intArrayOf(-1, 1, 0, 0)
        val offY = intArrayOf(0, 0, -1, 1)
        for (y in 0 until h) {
            val gy = y0 + y
            for (x in 0 until w) {
                val gx = x0 + x
                val i = gy * rw + gx
                if (!pending[i]) continue
                val p = y * w + x
                var dr = 0f
                var dg = 0f
                var db = 0f
                var count = 0
                for (k in 0 until 4) {
                    val sx = gx + offX[k]
                    val sy = gy + offY[k]
                    if (sx < 0 || sy < 0 || sx >= rw || sy >= rh) continue
                    val j = sy * rw + sx
                    if (pending[j] || unknown?.get(j) == true) continue
                    val er = r[j] - predR[p]
                    val eg = g[j] - predG[p]
                    val eb = b[j] - predB[p]
                    // A big step is a line or edge in the artwork, not an exposure shift.
                    if (max(abs(er), max(abs(eg), abs(eb))) > EDGE_MISMATCH) continue
                    dr += er; dg += eg; db += eb
                    count++
                }
                if (count == 0) continue
                errR[p] = dr / count
                errG[p] = dg / count
                errB[p] = db / count
                known[p] = 1f
            }
        }
        pullPush(err, known, w, h)

        val wyEnd = min(y0 + h, win.cy1)
        val wxEnd = min(x0 + w, win.cx1)
        for (y in max(y0, win.cy0) until wyEnd) {
            val row = y * rw
            val prow = (y - y0) * w - x0
            for (x in max(x0, win.cx0) until wxEnd) {
                val i = row + x
                if (!pending[i]) continue
                val p = prow + x
                r[i] = (predR[p] + errR[p].coerceIn(-MAX_CORRECTION, MAX_CORRECTION)).roundToInt().coerceIn(0, 255)
                g[i] = (predG[p] + errG[p].coerceIn(-MAX_CORRECTION, MAX_CORRECTION)).roundToInt().coerceIn(0, 255)
                b[i] = (predB[p] + errB[p].coerceIn(-MAX_CORRECTION, MAX_CORRECTION)).roundToInt().coerceIn(0, 255)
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
