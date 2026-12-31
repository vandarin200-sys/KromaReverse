package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.brush.BrushStrokeSession
import com.example.engine.brush.StrokeGeometry
import com.example.engine.brush.StrokeParams
import com.example.engine.brush.sampleSpiralStroke
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.DrawingRulerState
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * CPU benchmark for the stroke pipeline. Robolectric NATIVE graphics runs real Android Canvas
 * code on the host CPU. It does not measure device GPU frame rate or touch latency.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StrokePerformanceTest {

    private val preset = BrushTipPreset(
        id = "bench",
        name = "Bench",
        diameterPx = 12f,
        hardness = 0.85f,
        spacing = 0.12f,
        opacity = 1f,
        styleKind = BrushStyleKind.SMOOTH_PEN
    )

    @Test
    fun benchmarkGeometryAndCanvasStrokeThroughput() {
        // Warm up JIT and Android graphics.
        repeat(5) { StrokeGeometry.sample(sampleSpiralStroke(200f, 200f, 80f, 2f, 300), 2f) }

        val raw = sampleSpiralStroke(256f, 256f, 120f, 6f, 4000, 0.4f, 1f)
        val t0 = System.nanoTime()
        val stamps = StrokeGeometry.sample(raw, spacingPx = 2f)
        val geoMs = (System.nanoTime() - t0) / 1_000_000.0

        // 1024x1024 layer, large fast stroke, smooth pen.
        val source = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val params = StrokeParams(
            docWidth = 1024,
            docHeight = 1024,
            preset = preset,
            colorArgb = Color.BLACK,
            opacity = 1f,
            hardness = 0.85f,
            spacing = 0.12f,
            scatter = 0f,
            sizePx = 12f,
            ruler = DrawingRulerState()
        )
        // Warm up Canvas code path.
        BrushStrokeSession(params, source).let { s ->
            s.begin(0.2f, 0.2f, 1f); s.add(0.8f, 0.8f, 1f); s.finish(); s.dispose()
        }
        val session = BrushStrokeSession(params, source)
        val t1 = System.nanoTime()
        session.begin(0.1f, 0.5f, 1f)
        for (i in 1..2000) {
            val x = 0.1f + 0.8f * i / 2000f
            val y = 0.5f + kotlin.math.sin(i * 0.03f) * 0.25f
            session.add(x, y, 0.4f + 0.6f * i / 2000f)
        }
        session.finish()
        val working = session.takeWorkingBitmap()!!
        val paintMs = (System.nanoTime() - t1) / 1_000_000.0
        session.dispose()

        val report = "BENCH geometry: ${raw.size} input pts -> ${stamps.size} stamps in %.1f ms (%.0f pts/s); ".format(
            geoMs, raw.size / (geoMs / 1000.0)
        ) + "canvas 1024x1024, 2000 input pts, 12px pen: %.1f ms (%.0f input pts/s, %.1f ms per 16.7ms frame budget = %.1f%%)".format(
            paintMs, 2000 / (paintMs / 1000.0), paintMs, paintMs / 16.7 * 100.0
        )
        println(report)
        // Loose sanity bounds only; the printed numbers are the measurement.
        assertTrue(geoMs > 0.0 && geoMs < 2000.0)
        assertTrue(paintMs > 0.0 && paintMs < 10000.0)
        assertTrue(!working.isRecycled && working.width == 1024)
        working.recycle()
        source.recycle()
    }
}
