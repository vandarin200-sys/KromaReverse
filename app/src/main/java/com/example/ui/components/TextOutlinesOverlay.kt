package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.dp
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.TextHitTest
import com.example.engine.model.TextBoxState
import com.example.engine.shader.TextRenderer
import kotlin.math.abs

@Composable
fun TextOutlinesOverlay(
    doc: KromaDocument,
    selectedLayerId: String?,
    editingLayerId: String?,
    textSelectionDetached: Boolean = false,
    previewExcludedLayerIds: Set<String> = emptySet(),
    editorActive: Boolean = false,
    zoom: Float,
    panOffset: androidx.compose.ui.geometry.Offset,
    viewportTransform: com.example.engine.model.CanvasViewportTransform,
    modifier: Modifier = Modifier
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val measuredSizes = remember(doc.layers) {
        doc.layers.associate { layer ->
            layer.id to layer.textState?.let { TextRenderer.measure(it, doc.width.toFloat().coerceAtLeast(1f), "Teks") }
        }
    }
    val byId = remember(doc.layers) { doc.layers.associateBy { it.id } }
    val paintOrder = remember(doc.layers) { TextHitTest.paintOrder(doc) }
    // Rekam sekali per perubahan layer; per frame cukup memutar ulang, tanpa layout teks lagi.
    val pictures = remember(doc.layers, doc.width, doc.height, previewExcludedLayerIds) {
        paintOrder.filter { it.id in previewExcludedLayerIds && it.textState != null }.associate { layer ->
            val ts = layer.textState!!
            val picture = android.graphics.Picture()
            TextRenderer.drawTextBox(
                canvas = picture.beginRecording(doc.width.coerceAtLeast(1), doc.height.coerceAtLeast(1)),
                state = ts,
                centerX = ts.centerNormX * doc.width,
                centerY = ts.centerNormY * doc.height,
                refWidthPx = doc.width.toFloat().coerceAtLeast(1f)
            )
            picture.endRecording()
            layer.id to picture
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val vpW = size.width
        val vpH = size.height
        val rect = if (viewportTransform.isValid &&
            abs(viewportTransform.viewportWidthPx - vpW) < 2f &&
            abs(viewportTransform.viewportHeightPx - vpH) < 2f
        ) {
            androidx.compose.ui.geometry.Rect(
                viewportTransform.docLeft, viewportTransform.docTop,
                viewportTransform.docLeft + viewportTransform.docWidthPx,
                viewportTransform.docTop + viewportTransform.docHeightPx
            )
        } else {
            val pad = with(density) { 18.dp.toPx() }
            val availW = (vpW - pad * 2f).coerceAtLeast(1f)
            val availH = (vpH - pad * 2f).coerceAtLeast(1f)
            val fitScale = minOf(
                availW / doc.width.toFloat().coerceAtLeast(1f),
                availH / doc.height.toFloat().coerceAtLeast(1f)
            )
            val drawW = doc.width * fitScale * zoom
            val drawH = doc.height * fitScale * zoom
            val left = (vpW - drawW) * 0.5f + panOffset.x
            val top = (vpH - drawH) * 0.5f + panOffset.y
            androidx.compose.ui.geometry.Rect(left, top, left + drawW, top + drawH)
        }
        if (rect.width <= 1f || rect.height <= 1f) return@Canvas
        val canvasRot = viewportTransform.rotationDeg

        withTransform({
            if (abs(canvasRot) > 0.02f) rotate(degrees = canvasRot, pivot = rect.center)
        }) {
            // Teks yang tidak ada di composite dan tidak sedang digambar TextCanvasOverlay.
            val drawnByCanvasOverlay = when {
                editorActive -> editingLayerId
                textSelectionDetached -> null
                else -> selectedLayerId
            }
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                for (layer in paintOrder) {
                    if (layer.id == drawnByCanvasOverlay || !layer.visible) continue
                    val picture = pictures[layer.id] ?: continue
                    native.save()
                    native.translate(rect.left, rect.top)
                    native.scale(rect.width / doc.width.coerceAtLeast(1), rect.height / doc.height.coerceAtLeast(1))
                    native.drawPicture(picture)
                    native.restore()
                }
            }
            for (layer in doc.layers) {
                if (layer.kind != LayerKind.TYPE_LAYER) continue
                if (!layer.visible || layer.locked) continue
                if (layer.id == editingLayerId) continue
                if (layer.id == selectedLayerId && !textSelectionDetached) continue
                val ts = layer.textState ?: continue
                if (ts.text.isEmpty()) continue
                if (!TextHitTest.isPickable(layer, byId)) continue
                val measured = measuredSizes[layer.id] ?: TextRenderer.measure(ts, doc.width.toFloat().coerceAtLeast(1f), "Teks")
                val docScale = rect.width / doc.width.toFloat().coerceAtLeast(1f)
                val halfW = measured.widthPx * 0.5f * docScale * abs(ts.scaleX)
                val halfH = measured.heightPx * 0.5f * docScale * abs(ts.scaleY)
                val ff = ts.freeform
                if (ff != null) {
                    val path = Path()
                    val c0 = ff.cornerDoc(0)
                    path.moveTo(rect.left + (c0.x / doc.width.toFloat().coerceAtLeast(1f)) * rect.width,
                        rect.top + (c0.y / doc.height.toFloat().coerceAtLeast(1f)) * rect.height)
                    for (i in 1..3) {
                        val c = ff.cornerDoc(i)
                        path.lineTo(rect.left + (c.x / doc.width.toFloat().coerceAtLeast(1f)) * rect.width,
                            rect.top + (c.y / doc.height.toFloat().coerceAtLeast(1f)) * rect.height)
                    }
                    path.close()
                    drawPath(path, color = Color.White.copy(alpha = 0.35f), style = Stroke(width = 1.dp.toPx()))
                } else {
                    val matrix = ts.buildTransformMatrix(rect.left, rect.top, rect.width, rect.height)
                    val renderScale = (doc.width.toFloat().coerceAtLeast(1f) / 960f).coerceAtLeast(0.05f)
                    val baselineShiftScreen = ts.baselineShiftPx * renderScale * docScale
                    withTransform({
                        translate(matrix.centerX, matrix.centerY + baselineShiftScreen)
                        rotate(degrees = ts.rotationDeg, pivot = androidx.compose.ui.geometry.Offset.Zero)
                    }) {
                        drawRect(
                            color = Color.White.copy(alpha = 0.35f),
                            topLeft = androidx.compose.ui.geometry.Offset(-halfW, -halfH),
                            size = Size(halfW * 2f, halfH * 2f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}