package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasBackdropMode
import com.example.engine.model.CanvasTool
import com.example.engine.model.LoupeState
import com.example.engine.model.PixelDiffMetrics
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioAmbientGlow
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.foundation.clickable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Full-bleed calm studio canvas with subtle ambient radial glow, soft rounded photo framing,
 * floating top-left circular Undo/Redo controls, pinch-to-zoom, 2-finger undo / 3-finger redo,
 * zero-dropout smooth brush/eraser/smudge painting with live preview path, single-tap text
 * insertion, before/after split wipe, marching ants lasso, remove brush overlay, clone source
 * reticle, and floating eyedropper loupe.
 */
@Composable
fun CanvasViewport(
    renderedBitmap: Bitmap?,
    beforeBitmap: Bitmap?,
    diffMetrics: PixelDiffMetrics?,
    activeTool: CanvasTool,
    compareSplitEnabled: Boolean,
    compareSplitFraction: Float,
    diffHeatmapEnabled: Boolean,
    loupe: LoupeState,
    hudMessage: String?,
    canvasBackdropMode: CanvasBackdropMode = CanvasBackdropMode.DARK_CHECK,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    brushColor: Int = AndroidColor.BLACK,
    brushSizePx: Float = 3.0f,
    brushOpacity: Float = 1.0f,
    brushMaskMode: Boolean = false,
    removeMaskPoints: List<Pair<Float, Float>> = emptyList(),
    removeBrushRadiusNorm: Float = 0.048f,
    showRetouchMaskOverlay: Boolean = true,
    cloneSourceNorm: Pair<Float, Float> = 0.35f to 0.35f,
    cloneSettingSource: Boolean = false,
    onCompareSplitChange: (Float) -> Unit,
    onTwoFingerUndo: () -> Unit,
    onThreeFingerRedo: () -> Unit,
    onZoomChange: (Float) -> Unit,
    onViewportTransformChange: (zoom: Float, pan: Offset) -> Unit = { _, _ -> },
    onStrokeStart: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onStrokeMove: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onStrokeEnd: () -> Unit = {},
    onPaintRemove: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onPaintClone: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onTapText: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onUpdateLoupe: (LoupeState) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val antTransition = rememberInfiniteTransition(label = "marchingAnts")
    val antPhase by antTransition.animateFloat(
        initialValue = 0f,
        targetValue = 16f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
        label = "antPhase"
    )

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var lassoPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var liveStrokeNorms by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var activeCursorScreen by remember { mutableStateOf<Offset?>(null) }

    // Keep latest values readable inside pointerInput WITHOUT restarting the gesture coroutine mid-stroke!
    val latestRendered by rememberUpdatedState(renderedBitmap)
    val latestActiveTool by rememberUpdatedState(activeTool)
    val latestCompareEnabled by rememberUpdatedState(compareSplitEnabled)
    val latestCompareFraction by rememberUpdatedState(compareSplitFraction)
    val latestCloneSettingSource by rememberUpdatedState(cloneSettingSource)
    val latestLoupe by rememberUpdatedState(loupe)
    val latestOnCompareSplitChange by rememberUpdatedState(onCompareSplitChange)
    val latestOnTwoFingerUndo by rememberUpdatedState(onTwoFingerUndo)
    val latestOnThreeFingerRedo by rememberUpdatedState(onThreeFingerRedo)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnTransformChange by rememberUpdatedState(onViewportTransformChange)
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnStrokeMove by rememberUpdatedState(onStrokeMove)
    val latestOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val latestOnPaintRemove by rememberUpdatedState(onPaintRemove)
    val latestOnPaintClone by rememberUpdatedState(onPaintClone)
    val latestOnTapText by rememberUpdatedState(onTapText)
    val latestOnUpdateLoupe by rememberUpdatedState(onUpdateLoupe)

    val docW = renderedBitmap?.width ?: 720
    val docH = renderedBitmap?.height ?: 960

    fun computeDocRect(vp: IntSize, w: Int = docW, h: Int = docH): androidx.compose.ui.geometry.Rect {
        if (vp.width == 0 || vp.height == 0) return androidx.compose.ui.geometry.Rect.Zero
        val pad = with(density) { 16.dp.toPx() }
        val availW = (vp.width - pad * 2f).coerceAtLeast(1f)
        val availH = (vp.height - pad * 2f).coerceAtLeast(1f)
        val fitScale = minOf(availW / w.toFloat().coerceAtLeast(1f), availH / h.toFloat().coerceAtLeast(1f))
        val drawW = w * fitScale * zoom
        val drawH = h * fitScale * zoom
        val left = (vp.width - drawW) * 0.5f + panOffset.x
        val top = (vp.height - drawH) * 0.5f + panOffset.y
        return androidx.compose.ui.geometry.Rect(left, top, left + drawW, top + drawH)
    }

    fun screenToNorm(pos: Offset): Pair<Float, Float>? {
        val bmp = latestRendered
        val rect = computeDocRect(viewportSize, bmp?.width ?: 720, bmp?.height ?: 960)
        if (rect.width <= 1f || rect.height <= 1f) return null
        return ((pos.x - rect.left) / rect.width) to ((pos.y - rect.top) / rect.height)
    }

    fun sampleAtScreen(pos: Offset) {
        val bmp = latestRendered ?: return
        if (bmp.isRecycled) return
        val norm = screenToNorm(pos) ?: return
        if (norm.first !in 0f..1f || norm.second !in 0f..1f) return
        val px = (norm.first * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
        val py = (norm.second * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
        val c = bmp.getPixel(px, py)
        val hex = String.format("#%02X%02X%02X", AndroidColor.red(c), AndroidColor.green(c), AndroidColor.blue(c))
        latestOnUpdateLoupe(
            LoupeState(
                active = true,
                screenX = pos.x,
                screenY = pos.y,
                docX = px,
                docY = py,
                sampledColor = c,
                hex = hex
            )
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(StudioBackdrop)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(StudioAmbientGlow, StudioBackdrop),
                        center = Offset(size.width * 0.5f, size.height * 0.48f),
                        radius = max(size.width, size.height) * 0.72f
                    )
                )
            }
            .onSizeChanged { viewportSize = it }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downTime = System.currentTimeMillis()
                    var maxPointers = 1
                    var totalMoved = 0f
                    var lastPos = down.position
                    var strokeStarted = false
                    var strokeCancelledForMultitouch = false

                    val toolAtDown = latestActiveTool
                    val compareAtDown = latestCompareEnabled
                    val isDraggingSplit = compareAtDown &&
                        abs(down.position.x - size.width * latestCompareFraction) < with(density) { 28.dp.toPx() }

                    if (!isDraggingSplit && toolAtDown == CanvasTool.LASSO) {
                        lassoPoints = listOf(down.position)
                    } else if (!isDraggingSplit && toolAtDown == CanvasTool.LOUPE) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        sampleAtScreen(down.position)
                    } else if (!isDraggingSplit && (toolAtDown == CanvasTool.BRUSH || toolAtDown == CanvasTool.ERASER || toolAtDown == CanvasTool.SMUDGE)) {
                        activeCursorScreen = down.position
                        screenToNorm(down.position)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) {
                                strokeStarted = true
                                liveStrokeNorms = listOf(nx to ny)
                                latestOnStrokeStart(nx, ny)
                            }
                        }
                    } else if (!isDraggingSplit && toolAtDown == CanvasTool.REMOVE) {
                        screenToNorm(down.position)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) latestOnPaintRemove(nx, ny)
                        }
                    } else if (!isDraggingSplit && toolAtDown == CanvasTool.CLONE) {
                        screenToNorm(down.position)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) latestOnPaintClone(nx, ny)
                        }
                    }

                    do {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val activeCount = event.changes.count { it.pressed }
                        if (activeCount > maxPointers) maxPointers = activeCount

                        if (activeCount >= 2) {
                            // Transition cleanly to 2-finger pan/zoom without leaving stray preview strokes
                            if (strokeStarted && !strokeCancelledForMultitouch) {
                                strokeCancelledForMultitouch = true
                                liveStrokeNorms = emptyList()
                                activeCursorScreen = null
                                latestOnStrokeEnd()
                            }
                            val z = event.calculateZoom()
                            val p = event.calculatePan()
                            val centroid = event.calculateCentroid()
                            if (abs(z - 1f) > 0.004f || p.getDistance() > 0.4f) {
                                val nextZoom = (zoom * z).coerceIn(0.6f, 24f)
                                val zoomDelta = nextZoom / zoom
                                val nextPan = Offset(
                                    x = (panOffset.x * zoomDelta + p.x).coerceIn(-size.width * nextZoom, size.width * nextZoom),
                                    y = (panOffset.y * zoomDelta + p.y).coerceIn(-size.height * nextZoom, size.height * nextZoom)
                                )
                                zoom = nextZoom
                                panOffset = nextPan
                                if (centroid != Offset.Unspecified) {
                                    totalMoved += p.getDistance() + abs(z - 1f) * 60f
                                }
                                latestOnZoomChange(nextZoom)
                                latestOnTransformChange(nextZoom, nextPan)
                                event.changes.forEach { it.consume() }
                            }
                        } else if (activeCount == 1 && !strokeCancelledForMultitouch) {
                            val ch = event.changes.first()
                            val delta = ch.position - lastPos
                            totalMoved += delta.getDistance()
                            lastPos = ch.position

                            if (isDraggingSplit) {
                                ch.consume()
                                latestOnCompareSplitChange(ch.position.x / size.width.toFloat())
                            } else {
                                when (toolAtDown) {
                                    CanvasTool.PAN -> {
                                        if (zoom > 1.01f) {
                                            val nextPan = Offset(
                                                x = (panOffset.x + delta.x).coerceIn(-size.width * zoom * 0.7f, size.width * zoom * 0.7f),
                                                y = (panOffset.y + delta.y).coerceIn(-size.height * zoom * 0.7f, size.height * zoom * 0.7f)
                                            )
                                            panOffset = nextPan
                                            latestOnTransformChange(zoom, nextPan)
                                            ch.consume()
                                        }
                                    }
                                    CanvasTool.BRUSH,
                                    CanvasTool.ERASER,
                                    CanvasTool.SMUDGE -> {
                                        ch.consume()
                                        activeCursorScreen = ch.position
                                        screenToNorm(ch.position)?.let { (nx, ny) ->
                                            val cx = nx.coerceIn(0f, 1f)
                                            val cy = ny.coerceIn(0f, 1f)
                                            if (!strokeStarted) {
                                                strokeStarted = true
                                                liveStrokeNorms = listOf(cx to cy)
                                                latestOnStrokeStart(cx, cy)
                                            } else {
                                                liveStrokeNorms = (liveStrokeNorms + (cx to cy)).takeLast(240)
                                                latestOnStrokeMove(cx, cy)
                                            }
                                        }
                                    }
                                    CanvasTool.REMOVE -> {
                                        ch.consume()
                                        screenToNorm(ch.position)?.let { (nx, ny) ->
                                            if (nx in 0f..1f && ny in 0f..1f) latestOnPaintRemove(nx, ny)
                                        }
                                    }
                                    CanvasTool.CLONE -> {
                                        ch.consume()
                                        if (!latestCloneSettingSource) {
                                            screenToNorm(ch.position)?.let { (nx, ny) ->
                                                if (nx in 0f..1f && ny in 0f..1f) latestOnPaintClone(nx, ny)
                                            }
                                        }
                                    }
                                    CanvasTool.LOUPE -> {
                                        ch.consume()
                                        sampleAtScreen(ch.position)
                                    }
                                    CanvasTool.LASSO,
                                    CanvasTool.MAGIC_SELECT -> {
                                        ch.consume()
                                        lassoPoints = (lassoPoints + ch.position).takeLast(140)
                                        sampleAtScreen(ch.position)
                                    }
                                    CanvasTool.TEXT -> {
                                        // Wait for release so a single tap spawns the live Teks box cleanly
                                        if (totalMoved > 16f && zoom > 1.01f) {
                                            val nextPan = Offset(
                                                x = (panOffset.x + delta.x).coerceIn(-size.width * zoom * 0.7f, size.width * zoom * 0.7f),
                                                y = (panOffset.y + delta.y).coerceIn(-size.height * zoom * 0.7f, size.height * zoom * 0.7f)
                                            )
                                            panOffset = nextPan
                                            latestOnTransformChange(zoom, nextPan)
                                            ch.consume()
                                        }
                                    }
                                    else -> {
                                        if (zoom > 1.01f) {
                                            val nextPan = Offset(
                                                x = (panOffset.x + delta.x).coerceIn(-size.width * zoom * 0.7f, size.width * zoom * 0.7f),
                                                y = (panOffset.y + delta.y).coerceIn(-size.height * zoom * 0.7f, size.height * zoom * 0.7f)
                                            )
                                            panOffset = nextPan
                                            latestOnTransformChange(zoom, nextPan)
                                            ch.consume()
                                        }
                                    }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (strokeStarted && !strokeCancelledForMultitouch) {
                        latestOnStrokeEnd()
                    }
                    liveStrokeNorms = emptyList()
                    activeCursorScreen = null

                    val elapsed = System.currentTimeMillis() - downTime
                    if (elapsed < 300L && totalMoved < 28f) {
                        when (maxPointers) {
                            1 -> {
                                if (toolAtDown == CanvasTool.TEXT) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val norm = screenToNorm(down.position)
                                    val tx = (norm?.first ?: 0.5f).coerceIn(0.1f, 0.9f)
                                    val ty = (norm?.second ?: 0.42f).coerceIn(0.1f, 0.9f)
                                    latestOnTapText(tx, ty)
                                }
                            }
                            2 -> {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnTwoFingerUndo()
                            }
                            3 -> {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                latestOnThreeFingerRedo()
                            }
                        }
                    }
                    if (toolAtDown == CanvasTool.LOUPE || toolAtDown == CanvasTool.LASSO) {
                        latestOnUpdateLoupe(latestLoupe.copy(active = false))
                    }
                }
            }
    ) {
        val docRect = computeDocRect(viewportSize)

        Canvas(modifier = Modifier.fillMaxSize()) {
            if (docRect.width <= 1f || docRect.height <= 1f) return@Canvas
            val frameRadius = if (zoom > 2.5f) 0f else 10.dp.toPx()
            val clipRounded = Path().apply {
                addRoundRect(
                    androidx.compose.ui.geometry.RoundRect(
                        rect = docRect,
                        cornerRadius = CornerRadius(frameRadius, frameRadius)
                    )
                )
            }

            // Soft elevation shadow behind the photo frame
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.42f),
                topLeft = Offset(docRect.left, docRect.top + 8.dp.toPx()),
                size = docRect.size,
                cornerRadius = CornerRadius(frameRadius + 2f, frameRadius + 2f)
            )

            val filterQuality = if (zoom >= 5f) FilterQuality.None else FilterQuality.Medium

            clipPath(clipRounded) {
                // Canvas backdrop matching the 4 swatches beneath the Layers stack
                when (canvasBackdropMode) {
                    CanvasBackdropMode.WHITE -> {
                        drawRect(Color(0xFFF3F3F1), topLeft = docRect.topLeft, size = docRect.size)
                    }
                    CanvasBackdropMode.LIGHT_CHECK -> {
                        val cell = 12.dp.toPx()
                        drawRect(Color(0xFFDADCE0), topLeft = docRect.topLeft, size = docRect.size)
                        var y = docRect.top
                        var row = 0
                        while (y < docRect.bottom) {
                            var x = docRect.left
                            var col = row % 2
                            while (x < docRect.right) {
                                if (col % 2 == 0) drawRect(Color(0xFFB5B8C0), Offset(x, y), Size(cell, cell))
                                x += cell; col++
                            }
                            y += cell; row++
                        }
                    }
                    CanvasBackdropMode.DARK_CHECK -> {
                        val cell = 12.dp.toPx()
                        drawRect(Color(0xFF1A1D23), topLeft = docRect.topLeft, size = docRect.size)
                        var y = docRect.top
                        var row = 0
                        while (y < docRect.bottom) {
                            var x = docRect.left
                            var col = row % 2
                            while (x < docRect.right) {
                                if (col % 2 == 0) drawRect(Color(0xFF232730), Offset(x, y), Size(cell, cell))
                                x += cell; col++
                            }
                            y += cell; row++
                        }
                    }
                    CanvasBackdropMode.TRANSPARENT -> {
                        drawRect(Color(0xFF121418), topLeft = docRect.topLeft, size = docRect.size)
                    }
                }

                // Rendered image
                if (renderedBitmap != null && !renderedBitmap.isRecycled) {
                    drawImage(
                        image = renderedBitmap.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(renderedBitmap.width, renderedBitmap.height),
                        dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                        dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                        filterQuality = filterQuality
                    )
                }

                // Before / After split wipe
                if (compareSplitEnabled && beforeBitmap != null && !beforeBitmap.isRecycled) {
                    val splitX = size.width * compareSplitFraction
                    clipRect(0f, 0f, splitX, size.height) {
                        drawImage(
                            image = beforeBitmap.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(beforeBitmap.width, beforeBitmap.height),
                            dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                            dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                            filterQuality = filterQuality
                        )
                    }
                }

                // Difference heatmap overlay
                if (diffHeatmapEnabled && diffMetrics != null && !diffMetrics.diffBitmap.isRecycled) {
                    drawImage(
                        image = diffMetrics.diffBitmap.asImageBitmap(),
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(diffMetrics.diffBitmap.width, diffMetrics.diffBitmap.height),
                        dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                        dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                        alpha = 0.85f,
                        filterQuality = FilterQuality.None
                    )
                }

                // Remove brush translucent coral mask
                if (showRetouchMaskOverlay && removeMaskPoints.isNotEmpty()) {
                    val rPx = removeBrushRadiusNorm * minOf(docRect.width, docRect.height)
                    removeMaskPoints.forEach { (nx, ny) ->
                        drawCircle(
                            color = AccentCoral.copy(alpha = 0.42f),
                            radius = rPx,
                            center = Offset(docRect.left + nx * docRect.width, docRect.top + ny * docRect.height)
                        )
                    }
                }

                // Zero-latency live brush preview path while dragging
                if (liveStrokeNorms.isNotEmpty() && !brushMaskMode && activeTool == CanvasTool.BRUSH) {
                    val strokeW = (brushSizePx * (docRect.width / 320f)).coerceIn(2f, 220f)
                    val previewColor = Color(brushColor).copy(alpha = brushOpacity.coerceIn(0.05f, 1f))
                    if (liveStrokeNorms.size == 1) {
                        val (nx, ny) = liveStrokeNorms.first()
                        drawCircle(
                            color = previewColor,
                            radius = strokeW * 0.5f,
                            center = Offset(docRect.left + nx * docRect.width, docRect.top + ny * docRect.height)
                        )
                    } else {
                        val p = Path().apply {
                            val first = liveStrokeNorms.first()
                            moveTo(docRect.left + first.first * docRect.width, docRect.top + first.second * docRect.height)
                            for (i in 1 until liveStrokeNorms.size) {
                                val pt = liveStrokeNorms[i]
                                lineTo(docRect.left + pt.first * docRect.width, docRect.top + pt.second * docRect.height)
                            }
                        }
                        drawPath(
                            path = p,
                            color = previewColor,
                            style = Stroke(width = strokeW, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }

            // Live brush / eraser / smudge size ring under active touch
            activeCursorScreen?.let { cursor ->
                if (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.ERASER || activeTool == CanvasTool.SMUDGE) {
                    val r = ((brushSizePx * (docRect.width / 320f)) * 0.5f).coerceIn(6f, 120f)
                    drawCircle(color = Color.Black.copy(alpha = 0.5f), radius = r, center = cursor, style = Stroke(width = 2.4.dp.toPx()))
                    drawCircle(
                        color = if (activeTool == CanvasTool.ERASER) AccentCoral else AccentIvory,
                        radius = r,
                        center = cursor,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }
            }

            // Split wipe divider handle
            if (compareSplitEnabled && beforeBitmap != null) {
                val splitX = size.width * compareSplitFraction
                drawLine(AccentIvory, Offset(splitX, docRect.top), Offset(splitX, docRect.bottom), strokeWidth = 2.dp.toPx())
                drawCircle(StudioSheet, radius = 14.dp.toPx(), center = Offset(splitX, size.height * 0.5f))
                drawCircle(AccentIvory, radius = 14.dp.toPx(), center = Offset(splitX, size.height * 0.5f), style = Stroke(2.dp.toPx()))
                drawCircle(AccentIvory, radius = 3.dp.toPx(), center = Offset(splitX, size.height * 0.5f))
            }

            // Pixel grid at high zoom (>= 6x)
            if (zoom >= 6f && renderedBitmap != null) {
                val pxW = docRect.width / renderedBitmap.width.toFloat()
                val pxH = docRect.height / renderedBitmap.height.toFloat()
                if (pxW >= 5f) {
                    val startX = max(0, ((-docRect.left) / pxW).toInt())
                    val endX = minOf(renderedBitmap.width, ((size.width - docRect.left) / pxW).toInt() + 1)
                    val startY = max(0, ((-docRect.top) / pxH).toInt())
                    val endY = minOf(renderedBitmap.height, ((size.height - docRect.top) / pxH).toInt() + 1)
                    for (ix in startX..endX) {
                        val lx = docRect.left + ix * pxW
                        drawLine(Color.White.copy(alpha = 0.14f), Offset(lx, max(0f, docRect.top)), Offset(lx, minOf(size.height, docRect.bottom)), 1f)
                    }
                    for (iy in startY..endY) {
                        val ly = docRect.top + iy * pxH
                        drawLine(Color.White.copy(alpha = 0.14f), Offset(max(0f, docRect.left), ly), Offset(minOf(size.width, docRect.right), ly), 1f)
                    }
                }
            }

            // Clone source reticle
            if (activeTool == CanvasTool.CLONE && showRetouchMaskOverlay) {
                val sx = docRect.left + cloneSourceNorm.first * docRect.width
                val sy = docRect.top + cloneSourceNorm.second * docRect.height
                val center = Offset(sx, sy)
                drawCircle(color = StudioBackdrop.copy(alpha = 0.65f), radius = 13.dp.toPx(), center = center, style = Stroke(width = 3.dp.toPx()))
                drawCircle(color = AccentIvory, radius = 13.dp.toPx(), center = center, style = Stroke(width = 1.6.dp.toPx()))
                drawLine(AccentIvory, Offset(sx - 18.dp.toPx(), sy), Offset(sx + 18.dp.toPx(), sy), 1.5.dp.toPx())
                drawLine(AccentIvory, Offset(sx, sy - 18.dp.toPx()), Offset(sx, sy + 18.dp.toPx()), 1.5.dp.toPx())
            }

            // Marching ants selection contour for Lasso
            if (activeTool == CanvasTool.LASSO && lassoPoints.size >= 2) {
                val path = Path().apply {
                    moveTo(lassoPoints.first().x, lassoPoints.first().y)
                    lassoPoints.drop(1).forEach { lineTo(it.x, it.y) }
                }
                drawPath(path, color = StudioBackdrop, style = Stroke(width = 2.dp.toPx()))
                drawPath(
                    path = path,
                    color = InkPrimary,
                    style = Stroke(
                        width = 1.5.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), phase = antPhase)
                    )
                )
            }
        }

        // Before / After floating pills
        if (compareSplitEnabled) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CanvasPill("Original", InkSecondary)
                CanvasPill("Edited", AccentIvory)
            }
        }

        // High-zoom pixel grid pill
        AnimatedVisibility(
            visible = zoom >= 6f,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            CanvasPill("Pixel grid · ${(zoom * 100).roundToInt()}%", AccentIvory)
        }

        // Soft floating toast message
        AnimatedVisibility(
            visible = hudMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(StudioCardElevated.copy(alpha = 0.94f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = hudMessage.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    color = InkPrimary
                )
            }
        }

        // Thin circular floating Undo / Redo buttons at top-left of canvas (ibisPaint atelier cue)
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 10.dp, top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(StudioCardElevated.copy(alpha = 0.78f))
                    .border(1.dp, StudioDivider, CircleShape)
                    .clickable(enabled = canUndo) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTwoFingerUndo()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Undo,
                    contentDescription = "Undo",
                    tint = if (canUndo) InkPrimary else InkMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(StudioCardElevated.copy(alpha = 0.78f))
                    .border(1.dp, StudioDivider, CircleShape)
                    .clickable(enabled = canRedo) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onThreeFingerRedo()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Redo,
                    contentDescription = "Redo",
                    tint = if (canRedo) InkPrimary else InkMuted.copy(alpha = 0.35f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Floating Precision Loupe
        if (loupe.active && renderedBitmap != null && !renderedBitmap.isRecycled) {
            val loupePx = with(density) { 88.dp.roundToPx() }
            val offsetY = with(density) { 96.dp.roundToPx() }
            val lx = (loupe.screenX - loupePx / 2f).roundToInt().coerceIn(8, (viewportSize.width - loupePx - 8).coerceAtLeast(8))
            val ly = (loupe.screenY - offsetY - loupePx / 2f).roundToInt().coerceAtLeast(8)

            Column(
                modifier = Modifier.offset { IntOffset(lx, ly) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .clip(CircleShape)
                        .background(StudioBackdrop)
                        .border(2.5.dp, AccentIvory, CircleShape)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sampleR = 6
                        val sx = (loupe.docX - sampleR).coerceIn(0, (renderedBitmap.width - 1).coerceAtLeast(0))
                        val sy = (loupe.docY - sampleR).coerceIn(0, (renderedBitmap.height - 1).coerceAtLeast(0))
                        val sw = (sampleR * 2 + 1).coerceAtMost(renderedBitmap.width - sx).coerceAtLeast(1)
                        val sh = (sampleR * 2 + 1).coerceAtMost(renderedBitmap.height - sy).coerceAtLeast(1)
                        drawImage(
                            image = renderedBitmap.asImageBitmap(),
                            srcOffset = IntOffset(sx, sy),
                            srcSize = IntSize(sw, sh),
                            dstOffset = IntOffset.Zero,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                            filterQuality = FilterQuality.None
                        )
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawLine(AccentIvory, Offset(c.x - 10f, c.y), Offset(c.x + 10f, c.y), 1.5f)
                        drawLine(AccentIvory, Offset(c.x, c.y - 10f), Offset(c.x, c.y + 10f), 1.5f)
                    }
                }
                Row(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(StudioCardElevated.copy(alpha = 0.96f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(Color(loupe.sampledColor))
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = loupe.hex,
                        style = NumericReadoutStyle.copy(fontSize = 10.sp),
                        color = InkPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun CanvasPill(text: String, textColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(StudioCardElevated.copy(alpha = 0.88f))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = textColor
        )
    }
}
