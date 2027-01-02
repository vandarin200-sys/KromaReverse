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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.CanvasBackdropMode
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CanvasTool
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.LoupeState
import com.example.engine.model.PixelDiffMetrics
import com.example.engine.model.SelectionShape
import com.example.engine.model.ShapeDrawMode
import com.example.engine.model.ShapePaths
import com.example.engine.model.ZoomAction
import com.example.engine.model.ZoomCommandEvent
import com.example.engine.retouch.SelectionEngine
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Meneruskan gestur dua jari dari overlay yang menutupi canvas (mis. kotak teks)
 * agar canvas tetap bisa digeser, diperbesar, dan diputar.
 */
class CanvasGestureController {
    var onStart: () -> Unit = {}
    var onTransform: (centroid: Offset, pan: Offset, zoom: Float, rotationDeg: Float) -> Unit = { _, _, _, _ -> }
}

/**
 * Advanced GPU-accelerated studio canvas engine supporting:
 * - Finger-anchored pinch-to-zoom (0.15x .. 32x) & two-finger pan
 * - Single-finger Hand Tool pan at any zoom level & dedicated Zoom Tool scrubbing
 * - Double-tap smart zoom (toggles Fit ↔ 2.5x or Fit Width for long manga/webtoon strips)
 * - Fit Screen / Fit Width / Fit Height / 100% / Custom Zoom % / Reset / Center commands
 * - Real-time Rulers, Grids, Center Guides, Custom H/V Guides, Border & Shadow toggles
 * - Live Rect / Ellipse / Lasso selections, Shape drawing, Crop preview, Brush preview
 * - Zero re-compositing during pan/zoom; 2-finger Undo / 3-finger Redo
 */
/** One plain raster layer drawn directly from its full-resolution bitmap for sharp viewport tiles. */
data class SharpTileLayer(val bitmap: Bitmap, val alpha: Float)

private data class SharpDraw(val image: ImageBitmap, val width: Int, val height: Int, val alpha: Float)

@Composable
fun CanvasViewport(
    renderedBitmap: Bitmap?,
    beforeBitmap: Bitmap?,
    sharpLayers: List<SharpTileLayer> = emptyList(),
    liveFrame: () -> Bitmap? = { null },
    liveInk: () -> List<com.example.engine.brush.LiveInkStroke> = { emptyList() },
    diffMetrics: PixelDiffMetrics?,
    activeTool: CanvasTool,
    compareSplitEnabled: Boolean,
    compareSplitFraction: Float,
    diffHeatmapEnabled: Boolean,
    loupe: LoupeState,
    hudMessage: String?,
    canvasBackdropMode: CanvasBackdropMode = CanvasBackdropMode.DARK_CHECK,
    appearance: CanvasAppearanceSettings = CanvasAppearanceSettings(),
    selectionState: CanvasSelection? = null,
    zoomCommand: ZoomCommandEvent? = null,
    docWidthOverride: Int? = null,
    docHeightOverride: Int? = null,
    canUndo: Boolean = false,
    canRedo: Boolean = false,
    brushColor: Int = AndroidColor.BLACK,
    brushSizePx: Float = 3.0f,
    brushPreset: BrushTipPreset? = null,
    showBrushSizePreview: Boolean = false,
    brushOpacity: Float = 1.0f,
    brushMaskMode: Boolean = false,
    removeMaskPoints: List<Pair<Float, Float>> = emptyList(),
    removeBrushRadiusNorm: Float = 0.048f,
    showRetouchMaskOverlay: Boolean = true,
    removeEraseMaskMode: Boolean = false,
    removePreview: com.example.engine.retouch.RemovePreviewState? = null,
    removeProcessing: com.example.engine.retouch.RemoveProcessingState = com.example.engine.retouch.RemoveProcessingState(),
    cloneSourceNorm: Pair<Float, Float> = 0.35f to 0.35f,
    cloneSettingSource: Boolean = false,
    shapeDrawMode: ShapeDrawMode = ShapeDrawMode.RECT,
    shapeFilled: Boolean = true,
    onCompareSplitChange: (Float) -> Unit,
    onTwoFingerUndo: () -> Unit,
    onThreeFingerRedo: () -> Unit,
    onZoomChange: (Float) -> Unit,
    suppressTapText: Boolean = false,
    onOpenCanvasSettings: () -> Unit = {},
    onViewportTransformChange: (zoom: Float, pan: Offset) -> Unit = { _, _ -> },
    onViewportTransform: (CanvasViewportTransform) -> Unit = {},
    onStrokeStart: (normX: Float, normY: Float, pressure: Float) -> Unit = { _, _, _ -> },
    onStrokeMove: (normX: Float, normY: Float, pressure: Float) -> Unit = { _, _, _ -> },
    onStrokeEnd: () -> Unit = {},
    onCancelStrokeForLoupe: () -> Unit = {},
    onBeginRemoveStroke: () -> Unit = {},
    onCancelRemoveStroke: () -> Unit = {},
    onPaintRemove: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onCancelRemoveProcessing: () -> Unit = {},
    onPaintSpotHeal: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onEndSpotHealStroke: () -> Unit = {},
    onCancelSpotHealStroke: () -> Unit = {},
    onPaintClone: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onEndCloneStroke: () -> Unit = {},
    onCancelCloneStroke: () -> Unit = {},
    onPaintToneRetouch: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onEndToneRetouch: () -> Unit = {},
    onCancelToneRetouch: () -> Unit = {},
    onTapText: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onDoubleTapText: (normX: Float, normY: Float) -> Boolean = { _, _ -> false },
    onTapFill: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onCommitLassoFill: (polygonNorm: List<Pair<Float, Float>>) -> Unit = {},
    onTapMagicSelect: (normX: Float, normY: Float) -> Unit = { _, _ -> },
    onCommitSelection: (CanvasSelection?) -> Unit = {},
    onDeselectSelection: () -> Unit = {},
    onCommitShape: (isEllipse: Boolean, startNorm: Pair<Float, Float>, endNorm: Pair<Float, Float>) -> Unit = { _, _, _ -> },
    onCommitCrop: (leftNorm: Float, topNorm: Float, rightNorm: Float, bottomNorm: Float) -> Unit = { _, _, _, _ -> },
    onUpdateLoupe: (LoupeState) -> Unit,
    onCommitLoupeColor: (colorArgb: Int, hex: String) -> Unit = { _, _ -> },
    showFloatingUndoRedo: Boolean = false,
    topOverlayInset: androidx.compose.ui.unit.Dp = 58.dp,
    gestureController: CanvasGestureController? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var canvasRotationDeg by remember { mutableFloatStateOf(0f) }
    var rotationSnapped by remember { mutableStateOf(false) }
    var isInteracting by remember { mutableStateOf(false) }
    val lassoNormPoints = remember { mutableStateListOf<Pair<Float, Float>>() }
    var dragRectStartNorm by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var dragRectEndNorm by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var activeCursorScreen by remember { mutableStateOf<Offset?>(null) }
    var lastTapTimeMs by remember { mutableLongStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }

    // Only run the marching-ants animation when an actual selection or drag marquee exists
    val needsAnts = selectionState != null || lassoNormPoints.size >= 2 || dragRectStartNorm != null
    val antPhase = if (needsAnts) {
        val antTransition = rememberInfiniteTransition(label = "marchingAnts")
        val phase by antTransition.animateFloat(
            initialValue = 0f,
            targetValue = 16f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "antPhase"
        )
        phase
    } else 0f

    // Cache ImageBitmap wrappers so Canvas redraws never allocate wrappers every frame
    val sharpDraws = remember(sharpLayers) {
        sharpLayers.filter { !it.bitmap.isRecycled }.map {
            SharpDraw(it.bitmap.asImageBitmap(), it.bitmap.width, it.bitmap.height, it.alpha)
        }
    }
    val renderedImageBitmap = remember(renderedBitmap) {
        renderedBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val beforeImageBitmap = remember(beforeBitmap) {
        beforeBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val diffImageBitmap = remember(diffMetrics?.diffBitmap) {
        diffMetrics?.diffBitmap?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val clipRectPath = remember { Path() }
    val maskPath = remember { Path() }
    val rulerTextPaint = remember(density) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(200, 224, 226, 230)
            textSize = with(density) { 9.sp.toPx() }
        }
    }

    val liveImageHolder = remember {
        object {
            var bitmap: Bitmap? = null
            var image: androidx.compose.ui.graphics.ImageBitmap? = null
        }
    }

    val latestRendered by rememberUpdatedState(renderedBitmap)
    val latestActiveTool by rememberUpdatedState(activeTool)
    val latestCompareEnabled by rememberUpdatedState(compareSplitEnabled)
    val latestCompareFraction by rememberUpdatedState(compareSplitFraction)
    val latestCloneSettingSource by rememberUpdatedState(cloneSettingSource)
    val latestLoupe by rememberUpdatedState(loupe)
    val latestAppearance by rememberUpdatedState(appearance)
    val latestOnCompareSplitChange by rememberUpdatedState(onCompareSplitChange)
    val latestOnTwoFingerUndo by rememberUpdatedState(onTwoFingerUndo)
    val latestOnThreeFingerRedo by rememberUpdatedState(onThreeFingerRedo)
    val latestOnZoomChange by rememberUpdatedState(onZoomChange)
    val latestOnTransformChange by rememberUpdatedState(onViewportTransformChange)
    val latestOnViewportTransform by rememberUpdatedState(onViewportTransform)
    val latestSuppressTapText by rememberUpdatedState(suppressTapText)
    val latestOnStrokeStart by rememberUpdatedState(onStrokeStart)
    val latestOnStrokeMove by rememberUpdatedState(onStrokeMove)
    val latestOnStrokeEnd by rememberUpdatedState(onStrokeEnd)
    val latestOnCancelStrokeForLoupe by rememberUpdatedState(onCancelStrokeForLoupe)
    val latestOnBeginRemoveStroke by rememberUpdatedState(onBeginRemoveStroke)
    val latestOnCancelRemoveStroke by rememberUpdatedState(onCancelRemoveStroke)
    val latestOnPaintRemove by rememberUpdatedState(onPaintRemove)
    val latestOnPaintSpotHeal by rememberUpdatedState(onPaintSpotHeal)
    val latestOnEndSpotHealStroke by rememberUpdatedState(onEndSpotHealStroke)
    val latestOnCancelSpotHealStroke by rememberUpdatedState(onCancelSpotHealStroke)
    val latestOnPaintClone by rememberUpdatedState(onPaintClone)
    val latestOnEndCloneStroke by rememberUpdatedState(onEndCloneStroke)
    val latestOnCancelCloneStroke by rememberUpdatedState(onCancelCloneStroke)
    val latestBrushSizePx by rememberUpdatedState(brushSizePx)
    val latestOnPaintToneRetouch by rememberUpdatedState(onPaintToneRetouch)
    val latestOnEndToneRetouch by rememberUpdatedState(onEndToneRetouch)
    val latestOnCancelToneRetouch by rememberUpdatedState(onCancelToneRetouch)
    val latestOnTapText by rememberUpdatedState(onTapText)
    val latestOnTapFill by rememberUpdatedState(onTapFill)
    val latestOnCommitLassoFill by rememberUpdatedState(onCommitLassoFill)
    val latestOnTapMagicSelect by rememberUpdatedState(onTapMagicSelect)
    val latestOnCommitSelection by rememberUpdatedState(onCommitSelection)
    val latestOnDeselectSelection by rememberUpdatedState(onDeselectSelection)
    val latestSelectionState by rememberUpdatedState(selectionState)
    val latestOnCommitShape by rememberUpdatedState(onCommitShape)
    val latestOnCommitCrop by rememberUpdatedState(onCommitCrop)
    val latestOnUpdateLoupe by rememberUpdatedState(onUpdateLoupe)
    val latestOnCommitLoupeColor by rememberUpdatedState(onCommitLoupeColor)

    val docW = docWidthOverride ?: renderedBitmap?.width ?: 720
    val docH = docHeightOverride ?: renderedBitmap?.height ?: 960

    fun computeFitScale(vp: IntSize, w: Int = docW, h: Int = docH): Float {
        if (vp.width == 0 || vp.height == 0) return 1f
        val pad = with(density) { 18.dp.toPx() }
        val availW = (vp.width - pad * 2f).coerceAtLeast(1f)
        val availH = (vp.height - pad * 2f).coerceAtLeast(1f)
        return minOf(availW / w.toFloat().coerceAtLeast(1f), availH / h.toFloat().coerceAtLeast(1f))
    }

    fun computeDocRect(vp: IntSize, w: Int = docW, h: Int = docH, z: Float = zoom, pan: Offset = panOffset): Rect {
        if (vp.width == 0 || vp.height == 0) return Rect.Zero
        val fitScale = computeFitScale(vp, w, h)
        val drawW = w * fitScale * z
        val drawH = h * fitScale * z
        val left = (vp.width - drawW) * 0.5f + pan.x
        val top = (vp.height - drawH) * 0.5f + pan.y
        return Rect(left, top, left + drawW, top + drawH)
    }

    fun clampPan(raw: Offset, z: Float, w: Int = docW, h: Int = docH, rotDeg: Float = canvasRotationDeg): Offset {
        val fitScale = computeFitScale(viewportSize, w, h)
        val drawW = w * fitScale * z
        val drawH = h * fitScale * z
        // Compute rotated AABB extents so tall strips never hit an invisible wall when rotated 90°/45°
        val rad = Math.toRadians(rotDeg.toDouble())
        val absCos = abs(kotlin.math.cos(rad)).toFloat()
        val absSin = abs(kotlin.math.sin(rad)).toFloat()
        val effW = drawW * absCos + drawH * absSin
        val effH = drawW * absSin + drawH * absCos
        val limitX = max(viewportSize.width * 0.90f, effW * 0.65f)
        val limitY = max(viewportSize.height * 0.90f, effH * 0.65f)
        return Offset(raw.x.coerceIn(-limitX, limitX), raw.y.coerceIn(-limitY, limitY))
    }

    fun emitViewportTransform(
        vp: IntSize = viewportSize,
        z: Float = zoom,
        pan: Offset = panOffset,
        w: Int = docW,
        h: Int = docH,
        rotDeg: Float = canvasRotationDeg
    ) {
        if (vp.width <= 0 || vp.height <= 0) return
        val fit = computeFitScale(vp, w, h)
        val rect = computeDocRect(vp, w, h, z, pan)
        latestOnViewportTransform(
            CanvasViewportTransform(
                docLeft = rect.left,
                docTop = rect.top,
                docWidthPx = rect.width,
                docHeightPx = rect.height,
                fitScale = fit,
                zoom = z,
                panX = pan.x,
                panY = pan.y,
                viewportWidthPx = vp.width.toFloat(),
                viewportHeightPx = vp.height.toFloat(),
                docPixelWidth = w,
                docPixelHeight = h,
                rotationDeg = rotDeg
            )
        )
    }

    fun applyZoomAndPan(
        nextZoomRaw: Float,
        nextPanRaw: Offset,
        nextRotationDeg: Float = canvasRotationDeg
    ) {
        val nextZoom = nextZoomRaw.coerceIn(0.15f, 32f)
        val nextRot = SelectionEngine.normalizeAngleDeg(nextRotationDeg)
        val nextPan = clampPan(nextPanRaw, nextZoom, rotDeg = nextRot)
        zoom = nextZoom
        panOffset = nextPan
        canvasRotationDeg = nextRot
        latestOnZoomChange(nextZoom)
        latestOnTransformChange(nextZoom, nextPan)
        emitViewportTransform(viewportSize, nextZoom, nextPan, docW, docH, nextRot)
    }

    val external = remember {
        object {
            var rawRotation = 0f
            var rotationDrift = 0f
            var rotating = false
        }
    }
    SideEffect {
        gestureController?.onStart = {
            external.rawRotation = canvasRotationDeg
            external.rotationDrift = 0f
            external.rotating = abs(canvasRotationDeg) > 0.5f
        }
        gestureController?.onTransform = { centroid, pan, factor, rotation ->
            if (!external.rotating) {
                external.rotationDrift += rotation
                external.rotating = abs(external.rotationDrift) >= 1.2f
            }
            val nextZoom = (zoom * factor).coerceIn(0.15f, 32f)
            var nextRot = canvasRotationDeg
            if (external.rotating) {
                external.rawRotation = SelectionEngine.normalizeAngleDeg(external.rawRotation + rotation)
                val (snapped, didSnap) = SelectionEngine.snapCanvasRotation(external.rawRotation, thresholdDeg = 1.5f)
                if (didSnap && !rotationSnapped) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                rotationSnapped = didSnap
                nextRot = snapped
            }
            val (nx, ny) = SelectionEngine.computeAnchoredTransformPan(
                currentPanX = panOffset.x,
                currentPanY = panOffset.y,
                currentZoom = zoom,
                nextZoom = nextZoom,
                rotationDeltaDeg = SelectionEngine.normalizeAngleDeg(nextRot - canvasRotationDeg),
                centroidOffsetFromCenterX = centroid.x - viewportSize.width * 0.5f,
                centroidOffsetFromCenterY = centroid.y - viewportSize.height * 0.5f,
                panDeltaX = pan.x,
                panDeltaY = pan.y
            )
            applyZoomAndPan(nextZoom, Offset(nx, ny), nextRot)
        }
    }

    // snapshotFlow: zoom/pan/rotasi dipantau tanpa dibaca saat composition
    LaunchedEffect(docW, docH) {
        snapshotFlow { listOf(viewportSize, zoom, panOffset, canvasRotationDeg) }
            .collect { emitViewportTransform(viewportSize, zoom, panOffset, docW, docH, canvasRotationDeg) }
    }

    // Handle external zoom commands (Fit Screen, Fit Width, Fit Height, 100%, Custom %, Reset, Center)
    LaunchedEffect(zoomCommand?.id) {
        val cmd = zoomCommand ?: return@LaunchedEffect
        if (viewportSize.width == 0 || viewportSize.height == 0) return@LaunchedEffect
        val pad = with(density) { 18.dp.toPx() }
        val availW = (viewportSize.width - pad * 2f).coerceAtLeast(1f)
        val availH = (viewportSize.height - pad * 2f).coerceAtLeast(1f)
        val fit = computeFitScale(viewportSize, docW, docH).coerceAtLeast(1e-4f)
        when (cmd.action) {
            ZoomAction.FIT_SCREEN, ZoomAction.RESET -> applyZoomAndPan(1f, Offset.Zero, 0f)
            ZoomAction.FIT_WIDTH -> {
                val z = (availW / (docW * fit)).coerceIn(0.15f, 32f)
                val drawH = docH * fit * z
                val topAlignY = if (drawH > availH) (drawH - availH) * 0.5f else 0f
                applyZoomAndPan(z, Offset(0f, topAlignY), 0f)
            }
            ZoomAction.FIT_HEIGHT -> {
                val z = (availH / (docH * fit)).coerceIn(0.15f, 32f)
                applyZoomAndPan(z, Offset.Zero, 0f)
            }
            ZoomAction.ACTUAL_100 -> applyZoomAndPan((1f / fit).coerceIn(0.15f, 32f), Offset.Zero, 0f)
            ZoomAction.ZOOM_IN -> applyZoomAndPan(zoom * 1.25f, panOffset * 1.25f)
            ZoomAction.ZOOM_OUT -> applyZoomAndPan(zoom / 1.25f, panOffset / 1.25f)
            ZoomAction.CENTER -> applyZoomAndPan(zoom, Offset.Zero)
            ZoomAction.CUSTOM -> {
                val target = (cmd.customPercent / 100f).coerceIn(0.15f, 32f)
                applyZoomAndPan(target, panOffset * (target / zoom))
            }
        }
    }

    fun screenToNorm(pos: Offset, snap: Boolean = false): Pair<Float, Float>? {
        val bmp = latestRendered
        val rw = docWidthOverride ?: bmp?.width ?: 720
        val rh = docHeightOverride ?: bmp?.height ?: 960
        val rect = computeDocRect(viewportSize, rw, rh)
        if (rect.width <= 1f || rect.height <= 1f) return null
        // Inverse-rotate pointer position around docRect center so drawing, selection & loupe stay exact at any angle
        val (ux, uy) = SelectionEngine.rotatePoint(pos.x, pos.y, rect.center.x, rect.center.y, -canvasRotationDeg)
        var nx = (ux - rect.left) / rect.width
        var ny = (uy - rect.top) / rect.height
        val app = latestAppearance
        if (snap && app.snapToGrid && app.gridSizePx >= 8) {
            val stepX = app.gridSizePx / rw.toFloat().coerceAtLeast(1f)
            val stepY = app.gridSizePx / rh.toFloat().coerceAtLeast(1f)
            nx = (nx / stepX).roundToInt() * stepX
            ny = (ny / stepY).roundToInt() * stepY
        }
        return nx to ny
    }

    /** Offset loupe: titik laso diambil di atas jari agar tidak tertutup tangan. */
    fun lassoScreenPos(pos: Offset): Offset {
        val liftPx = with(density) { 48.dp.toPx() }
        val upY = pos.y - liftPx
        return if (upY >= 0f) Offset(pos.x, upY) else Offset(pos.x, pos.y + liftPx)
    }

    fun sampleAtScreen(pos: Offset, fallbackColorArgb: Int? = null, fallbackHex: String? = null): LoupeState? {
        val bmp = latestRendered ?: return null
        if (bmp.isRecycled) return null
        val norm = screenToNorm(pos) ?: return null
        if (norm.first !in 0f..1f || norm.second !in 0f..1f) return null
        val px = (norm.first * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
        val py = (norm.second * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
        val c = fallbackColorArgb ?: bmp.getPixel(px, py)
        val hex = fallbackHex ?: String.format("#%02X%02X%02X", AndroidColor.red(c), AndroidColor.green(c), AndroidColor.blue(c))
        val state = LoupeState(active = true, screenX = pos.x, screenY = pos.y, docX = px, docY = py, sampledColor = c, hex = hex)
        latestOnUpdateLoupe(state)
        return state
    }

    fun peekColorAtScreen(pos: Offset): Pair<Int, String>? {
        val bmp = latestRendered ?: return null
        if (bmp.isRecycled) return null
        val norm = screenToNorm(pos) ?: return null
        if (norm.first !in 0f..1f || norm.second !in 0f..1f) return null
        val px = (norm.first * (bmp.width - 1)).roundToInt().coerceIn(0, bmp.width - 1)
        val py = (norm.second * (bmp.height - 1)).roundToInt().coerceIn(0, bmp.height - 1)
        val c = bmp.getPixel(px, py)
        val hex = String.format("#%02X%02X%02X", AndroidColor.red(c), AndroidColor.green(c), AndroidColor.blue(c))
        return c to hex
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                val bg = Color(appearance.workspaceColor)
                drawRect(bg)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(StudioAmbientGlow.copy(alpha = 0.25f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.48f),
                        radius = max(size.width, size.height) * 0.72f
                    )
                )
            }
            .onSizeChanged {
                viewportSize = it
                emitViewportTransform(it, zoom, panOffset, docW, docH)
            }
            .pointerInput(activeTool) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        when (event.type) {
                            PointerEventType.Exit -> activeCursorScreen = null
                            else -> {
                                if (pressedCount <= 1) {
                                    event.changes.firstOrNull()?.let { activeCursorScreen = it.position }
                                } else {
                                    activeCursorScreen = null
                                }
                            }
                        }
                    }
                }
            }
            .pointerInput(docW, docH) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downConsumedByOverlay = down.isConsumed
                    val downTime = System.currentTimeMillis()
                    var maxPointers = 1
                    var totalMoved = 0f
                    var lastPos = down.position
                    val downPos = down.position
                    var strokeStarted = false
                    var strokeMoved = false
                    var strokeCancelledForMultitouch = false
                    var loupeFromLongPress = false
                    var loupeSampleState: LoupeState? = null
                    var releasedEarly = false
                    var pendingEvent: androidx.compose.ui.input.pointer.PointerEvent? = null
                    var unSnappedRotAccum = canvasRotationDeg
                    var rotDeadzoneAccum = 0f
                    var rotationEngaged = false
                    var multiTouchTransformEngaged = false
                    var canvasGestureStarted = false
                    var maxPointerDriftPx = 0f
                    val pointerDownPositions = mutableMapOf(down.id.value to down.position)

                    val toolAtDown = latestActiveTool
                    val compareAtDown = latestCompareEnabled
                    val isDraggingSplit = !downConsumedByOverlay && compareAtDown &&
                        abs(down.position.x - size.width * latestCompareFraction) < with(density) { 28.dp.toPx() }
                    val longPressTimeoutMs = 400L
                    val downNorm = screenToNorm(downPos, snap = false)
                    val downInsideDoc = downNorm != null && downNorm.first in 0f..1f && downNorm.second in 0f..1f
                    val isStrokeTool = toolAtDown == CanvasTool.BRUSH || toolAtDown == CanvasTool.ERASER || toolAtDown == CanvasTool.SMUDGE
                    // Alat goresan mulai melukis lebih cepat daripada alat lain.
                    val longPressSlopPx = if (isStrokeTool) {
                        with(density) { 7.dp.toPx() }
                    } else {
                        max(viewConfiguration.touchSlop * 1.1f, with(density) { 12.dp.toPx() })
                    }
                    // Lup long-press hanya untuk geser kanvas. Alat kuas/penghapus langsung melukis
                    // tanpa menunggu 400 ms dan tanpa membatalkan dab saat jari berhenti sebentar.
                    val supportsLongPressLoupe = !downConsumedByOverlay && !isDraggingSplit && downInsideDoc &&
                        (toolAtDown == CanvasTool.PAN || toolAtDown == CanvasTool.HAND)

                    var pickedCloneSourceThisGesture = false
                    var retouchStrokeStarted = false
                    var pendingRetouchStartNorm: Pair<Float, Float>? = null
                    var lastRetouchNorm: Pair<Float, Float>? = null
                    val retouchSlopPx = max(viewConfiguration.touchSlop * 0.65f, with(density) { 8.dp.toPx() })
                    // Fills gaps between pointer samples and historical points so fast strokes stay continuous.
                    fun paintRetouchAt(pos: Offset, paint: (Float, Float) -> Unit) {
                        screenToNorm(pos, snap = false)?.let { (nx, ny) ->
                            if (nx !in 0f..1f || ny !in 0f..1f) return@let
                            val last = lastRetouchNorm
                            if (last != null) {
                                val dx = (nx - last.first) * docW
                                val dy = (ny - last.second) * docH
                                val distPx = kotlin.math.hypot(dx, dy)
                                val spacing = maxOf(1.5f, latestBrushSizePx * 0.25f)
                                val steps = (distPx / spacing).toInt()
                                if (steps > 0) {
                                    val capped = steps.coerceAtMost(64)
                                    for (i in 1..capped) {
                                        val t = i.toFloat() / capped.toFloat()
                                        paint(last.first + (nx - last.first) * t, last.second + (ny - last.second) * t)
                                    }
                                    lastRetouchNorm = nx to ny
                                    return@let
                                }
                            }
                            lastRetouchNorm = nx to ny
                            paint(nx, ny)
                        }
                    }
                    fun addLassoPoint(pos: Offset) {
                        screenToNorm(pos)?.let { (nx, ny) ->
                            if (nx !in 0f..1f || ny !in 0f..1f) return@let
                            val last = lassoNormPoints.lastOrNull()
                            if (last != null) {
                                val dx = (nx - last.first) * docW
                                val dy = (ny - last.second) * docH
                                if (dx * dx + dy * dy < 4f) return@let
                            }
                            if (lassoNormPoints.size < 8000) lassoNormPoints.add(nx to ny)
                        }
                    }
                    if (!downConsumedByOverlay && !isDraggingSplit && (toolAtDown == CanvasTool.LASSO || toolAtDown == CanvasTool.LASSO_FILL)) {
                        lassoNormPoints.clear()
                        addLassoPoint(lassoScreenPos(down.position))
                    } else if (!downConsumedByOverlay && !isDraggingSplit && (toolAtDown == CanvasTool.RECT_SELECT || toolAtDown == CanvasTool.ELLIPSE_SELECT || toolAtDown == CanvasTool.SHAPE)) {
                        screenToNorm(down.position, snap = toolAtDown == CanvasTool.SHAPE)?.let { pt ->
                            val clamped = pt.first.coerceIn(0f, 1f) to pt.second.coerceIn(0f, 1f)
                            dragRectStartNorm = clamped
                            dragRectEndNorm = clamped
                        }
                    } else if (!downConsumedByOverlay && !isDraggingSplit && toolAtDown == CanvasTool.LOUPE) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        loupeSampleState = sampleAtScreen(down.position)
                    } else if (!downConsumedByOverlay && !isDraggingSplit && isStrokeTool) {
                        activeCursorScreen = down.position
                        // Start painting immediately: no 400 ms long-press wait before the first dab.
                        // If the pointer stays still, the long-press handler cancels and rolls back
                        // this dab before showing the loupe.
                        if (downInsideDoc && downNorm != null) {
                            strokeStarted = true
                            strokeMoved = false
                            latestOnStrokeStart(downNorm.first, downNorm.second, down.pressure.takeIf { it > 0f } ?: 1f)
                        }
                    } else if (!downConsumedByOverlay && !isDraggingSplit && toolAtDown == CanvasTool.REMOVE) {
                        // Defer Remove mask dot until single-finger intent is confirmed so 2-finger
                        // rotate/pinch/pan never stamps accidental mask strokes.
                        activeCursorScreen = down.position
                        screenToNorm(down.position, snap = false)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) pendingRetouchStartNorm = nx to ny
                        }
                    } else if (!downConsumedByOverlay && !isDraggingSplit && toolAtDown == CanvasTool.SPOT_HEAL) {
                        activeCursorScreen = down.position
                        screenToNorm(down.position, snap = false)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) pendingRetouchStartNorm = nx to ny
                        }
                    } else if (!downConsumedByOverlay && !isDraggingSplit && (toolAtDown == CanvasTool.CLONE || toolAtDown == CanvasTool.HEALING_BRUSH)) {
                        activeCursorScreen = down.position
                        pickedCloneSourceThisGesture = latestCloneSettingSource
                        screenToNorm(down.position, snap = false)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) pendingRetouchStartNorm = nx to ny
                        }
                    } else if (!downConsumedByOverlay && !isDraggingSplit && (toolAtDown == CanvasTool.DODGE || toolAtDown == CanvasTool.BURN || toolAtDown == CanvasTool.SPONGE)) {
                        activeCursorScreen = down.position
                        screenToNorm(down.position, snap = false)?.let { (nx, ny) ->
                            if (nx in 0f..1f && ny in 0f..1f) pendingRetouchStartNorm = nx to ny
                        }
                    }

                    // Race-free native long-press wait: zero accidental brush dot, zero undo race,
                    // radial dp slop immune to capacitive micro-jitter.
                    if (supportsLongPressLoupe) {
                        var waiting = true
                        while (waiting) {
                            val elapsedMs = System.currentTimeMillis() - downTime
                            val remainingMs = longPressTimeoutMs - elapsedMs
                            if (remainingMs <= 0L) {
                                waiting = false
                                if (strokeStarted) {
                                    latestOnCancelStrokeForLoupe()
                                    strokeStarted = false
                                }
                                loupeFromLongPress = true
                                activeCursorScreen = null
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                loupeSampleState = sampleAtScreen(lastPos)
                                break
                            }
                            val ev = withTimeoutOrNull(remainingMs) {
                                awaitPointerEvent(PointerEventPass.Main)
                            }
                            if (ev == null) {
                                waiting = false
                                if (strokeStarted) {
                                    latestOnCancelStrokeForLoupe()
                                    strokeStarted = false
                                }
                                loupeFromLongPress = true
                                activeCursorScreen = null
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                loupeSampleState = sampleAtScreen(lastPos)
                                break
                            }
                            ev.changes.forEach { ch ->
                                if (ch.pressed) {
                                    val start = pointerDownPositions.getOrPut(ch.id.value) { ch.position }
                                    val drift = (ch.position - start).getDistance()
                                    if (drift > maxPointerDriftPx) maxPointerDriftPx = drift
                                }
                            }
                            val activeCount = ev.changes.count { it.pressed }
                            if (activeCount > maxPointers) maxPointers = activeCount
                            when {
                                activeCount == 0 -> {
                                    waiting = false
                                    releasedEarly = true
                                    if (isStrokeTool && strokeStarted) {
                                        latestOnStrokeEnd()
                                        strokeStarted = false
                                    } else if (isStrokeTool && downNorm != null) {
                                        latestOnStrokeStart(downNorm.first, downNorm.second, down.pressure.takeIf { it > 0f } ?: 1f)
                                        latestOnStrokeEnd()
                                    }
                                }
                                activeCount >= 2 -> {
                                    waiting = false
                                    pendingEvent = ev
                                }
                                else -> {
                                    val ch = ev.changes.first()
                                    val delta = ch.position - lastPos
                                    totalMoved += delta.getDistance()
                                    lastPos = ch.position
                                    val distFromDown = (ch.position - downPos).getDistance()
                                    if (distFromDown > longPressSlopPx) {
                                        waiting = false
                                        ch.consume()
                                        if (isStrokeTool && downNorm != null) {
                                            activeCursorScreen = ch.position
                                            if (!strokeStarted) {
                                                strokeStarted = true
                                                strokeMoved = false
                                                latestOnStrokeStart(downNorm.first, downNorm.second, down.pressure.takeIf { it > 0f } ?: 1f)
                                            }
                                            strokeMoved = true
                                            for (hist in ch.historical) {
                                                screenToNorm(hist.position)?.let { (nx, ny) ->
                                                    val hx = nx.coerceIn(0f, 1f)
                                                    val hy = ny.coerceIn(0f, 1f)
                                                    latestOnStrokeMove(hx, hy, ch.pressure.takeIf { it > 0f } ?: 1f)
                                                }
                                            }
                                            screenToNorm(ch.position)?.let { (nx, ny) ->
                                                val cx = nx.coerceIn(0f, 1f)
                                                val cy = ny.coerceIn(0f, 1f)
                                                latestOnStrokeMove(cx, cy, ch.pressure.takeIf { it > 0f } ?: 1f)
                                            }
                                        } else if (toolAtDown == CanvasTool.PAN || toolAtDown == CanvasTool.HAND) {
                                            applyZoomAndPan(zoom, panOffset + (ch.position - downPos))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!releasedEarly) do {
                        val event = pendingEvent ?: awaitPointerEvent(PointerEventPass.Main)
                        pendingEvent = null
                        event.changes.forEach { ch ->
                            if (ch.pressed) {
                                val start = pointerDownPositions.getOrPut(ch.id.value) { ch.position }
                                val drift = (ch.position - start).getDistance()
                                if (drift > maxPointerDriftPx) maxPointerDriftPx = drift
                            }
                        }
                        val activeCount = event.changes.count { it.pressed }
                        if (activeCount > maxPointers) maxPointers = activeCount

                        if (activeCount >= 2) {
                            if (loupeFromLongPress) {
                                loupeFromLongPress = false
                                loupeSampleState = null
                                latestOnUpdateLoupe(latestLoupe.copy(active = false))
                            }
                            if (strokeStarted && !strokeCancelledForMultitouch) {
                                activeCursorScreen = null
                                if (!strokeMoved) {
                                    // Two fingers landed before the stroke moved: drop the initial dab.
                                    latestOnCancelStrokeForLoupe()
                                } else {
                                    latestOnStrokeEnd()
                                }
                                strokeStarted = false
                            }
                            if (retouchStrokeStarted && !strokeCancelledForMultitouch) {
                                activeCursorScreen = null
                                when (toolAtDown) {
                                    CanvasTool.REMOVE -> latestOnCancelRemoveStroke()
                                    CanvasTool.SPOT_HEAL -> latestOnCancelSpotHealStroke()
                                    CanvasTool.CLONE, CanvasTool.HEALING_BRUSH -> latestOnCancelCloneStroke()
                                    CanvasTool.DODGE, CanvasTool.BURN, CanvasTool.SPONGE -> latestOnCancelToneRetouch()
                                    else -> Unit
                                }
                                retouchStrokeStarted = false
                            }
                            // Always cancel single-finger stroke & delta tracking once multitouch begins
                            pendingRetouchStartNorm = null
                            lastRetouchNorm = null
                            activeCursorScreen = null
                            strokeCancelledForMultitouch = true
                            dragRectStartNorm = null
                            dragRectEndNorm = null
                            lassoNormPoints.clear()
                            latestOnUpdateLoupe(latestLoupe.copy(active = false))
                            val z = event.calculateZoom()
                            val p = event.calculatePan()
                            val r = event.calculateRotation()
                            val centroid = event.calculateCentroid()

                            if (!multiTouchTransformEngaged) {
                                if (maxPointerDriftPx > 10f || abs(z - 1f) > 0.025f || abs(rotDeadzoneAccum + r) > 1.2f) {
                                    multiTouchTransformEngaged = true
                                }
                            }

                            if (multiTouchTransformEngaged) {
                                if (!canvasGestureStarted) {
                                    gestureController?.onStart?.invoke()
                                    canvasGestureStarted = true
                                }
                                if (!isInteracting) isInteracting = true
                                if (gestureController != null) {
                                    // Gunakan jalur transformasi yang sama dengan overlay teks.
                                    gestureController.onTransform.invoke(centroid, p, z, r)
                                    totalMoved += p.getDistance() + abs(z - 1f) * 60f + abs(r) * 4f
                                    event.changes.forEach { it.consume() }
                                } else {
                                    if (!rotationEngaged && abs(r) > 0.01f) {
                                        rotDeadzoneAccum += r
                                        if (abs(rotDeadzoneAccum) >= 1.2f || abs(canvasRotationDeg) > 0.5f) {
                                            rotationEngaged = true
                                        }
                                    }
                                    val effectiveRotDelta = if (rotationEngaged) r else 0f
                                    if (abs(z - 1f) > 0.002f || p.getDistance() > 0.35f || abs(effectiveRotDelta) > 0.02f) {
                                        val nextZoom = (zoom * z).coerceIn(0.15f, 32f)
                                        val snappedRot = if (rotationEngaged) {
                                            SelectionEngine.snapCanvasRotation(
                                                SelectionEngine.normalizeAngleDeg(canvasRotationDeg + effectiveRotDelta),
                                                thresholdDeg = 1.5f
                                            ).first
                                        } else canvasRotationDeg
                                        val cRelX = if (centroid != Offset.Unspecified) centroid.x - size.width * 0.5f else 0f
                                        val cRelY = if (centroid != Offset.Unspecified) centroid.y - size.height * 0.5f else 0f
                                        val (nx, ny) = SelectionEngine.computeAnchoredTransformPan(
                                            currentPanX = panOffset.x,
                                            currentPanY = panOffset.y,
                                            currentZoom = zoom,
                                            nextZoom = nextZoom,
                                            rotationDeltaDeg = SelectionEngine.normalizeAngleDeg(snappedRot - canvasRotationDeg),
                                            centroidOffsetFromCenterX = cRelX,
                                            centroidOffsetFromCenterY = cRelY,
                                            panDeltaX = p.x,
                                            panDeltaY = p.y
                                        )
                                        applyZoomAndPan(nextZoom, Offset(nx, ny), snappedRot)
                                        totalMoved += p.getDistance() + abs(z - 1f) * 60f + abs(effectiveRotDelta) * 4f
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } else if (abs(r) > 0.01f) {
                                rotDeadzoneAccum += r
                            }
                        } else if (activeCount == 1 && !strokeCancelledForMultitouch && !downConsumedByOverlay) {
                            val ch = event.changes.first()
                            val delta = ch.position - lastPos
                            totalMoved += delta.getDistance()
                            lastPos = ch.position
                            if (ch.isConsumed) continue
                            if (!isInteracting && totalMoved > 3f) isInteracting = true

                            if (loupeFromLongPress) {
                                ch.consume()
                                sampleAtScreen(ch.position)?.let { loupeSampleState = it }
                            } else if (isDraggingSplit) {
                                ch.consume()
                                latestOnCompareSplitChange(ch.position.x / size.width.toFloat())
                            } else {
                                when (toolAtDown) {
                                    CanvasTool.HAND -> {
                                        ch.consume()
                                        applyZoomAndPan(zoom, panOffset + delta)
                                    }
                                    CanvasTool.ZOOM -> {
                                        ch.consume()
                                        val factor = 1f + (delta.x / 180f)
                                        val nextZ = (zoom * factor).coerceIn(0.15f, 32f)
                                        val (nx, ny) = SelectionEngine.computeAnchoredZoomPan(
                                            panOffset.x, panOffset.y, zoom, nextZ,
                                            down.position.x - size.width * 0.5f,
                                            down.position.y - size.height * 0.5f,
                                            0f, 0f
                                        )
                                        applyZoomAndPan(nextZ, Offset(nx, ny))
                                    }
                                    CanvasTool.PAN -> {
                                        applyZoomAndPan(zoom, panOffset + delta)
                                        ch.consume()
                                    }
                                    CanvasTool.BRUSH, CanvasTool.ERASER, CanvasTool.SMUDGE -> {
                                        ch.consume()
                                        activeCursorScreen = ch.position
                                        // Historical samples keep fast stylus/finger motion intact.
                                        // Compose does not expose historical pressure, so those samples use the
                                        // current event pressure with a stable 1f fallback for finger/mouse.
                                        for (hist in ch.historical) {
                                            screenToNorm(hist.position)?.let { (nx, ny) ->
                                                val hx = nx.coerceIn(0f, 1f)
                                                val hy = ny.coerceIn(0f, 1f)
                                                val hp = ch.pressure.takeIf { it > 0f } ?: 1f
                                                if (!strokeStarted) {
                                                    strokeStarted = true
                                                    strokeMoved = false
                                                    latestOnStrokeStart(hx, hy, hp)
                                                } else {
                                                    strokeMoved = true
                                                    latestOnStrokeMove(hx, hy, hp)
                                                }
                                            }
                                        }
                                        screenToNorm(ch.position)?.let { (nx, ny) ->
                                            val cx = nx.coerceIn(0f, 1f)
                                            val cy = ny.coerceIn(0f, 1f)
                                            val cp = ch.pressure.takeIf { it > 0f } ?: 1f
                                            if (!strokeStarted) {
                                                strokeStarted = true
                                                strokeMoved = false
                                                latestOnStrokeStart(cx, cy, cp)
                                            } else {
                                                strokeMoved = true
                                                latestOnStrokeMove(cx, cy, cp)
                                            }
                                        }
                                    }
                                    CanvasTool.REMOVE -> {
                                        ch.consume()
                                        activeCursorScreen = ch.position
                                        if (retouchStrokeStarted || totalMoved >= retouchSlopPx) {
                                            if (!retouchStrokeStarted) {
                                                retouchStrokeStarted = true
                                                latestOnBeginRemoveStroke()
                                                pendingRetouchStartNorm?.let { (sx, sy) ->
                                                    latestOnPaintRemove(sx, sy)
                                                }
                                            }
                                            screenToNorm(ch.position, snap = false)?.let { (nx, ny) ->
                                                if (nx in 0f..1f && ny in 0f..1f) latestOnPaintRemove(nx, ny)
                                            }
                                        }
                                    }
                                    CanvasTool.SPOT_HEAL -> {
                                        ch.consume()
                                        activeCursorScreen = ch.position
                                        if (retouchStrokeStarted || totalMoved >= retouchSlopPx) {
                                            if (!retouchStrokeStarted) {
                                                retouchStrokeStarted = true
                                                pendingRetouchStartNorm?.let { (sx, sy) ->
                                                    latestOnPaintSpotHeal(sx, sy)
                                                    lastRetouchNorm = sx to sy
                                                }
                                            }
                                            for (hist in ch.historical) {
                                                paintRetouchAt(hist.position) { nx, ny -> latestOnPaintSpotHeal(nx, ny) }
                                            }
                                            paintRetouchAt(ch.position) { nx, ny -> latestOnPaintSpotHeal(nx, ny) }
                                        }
                                    }
                                    CanvasTool.CLONE, CanvasTool.HEALING_BRUSH -> {
                                        ch.consume()
                                        activeCursorScreen = ch.position
                                        if (!pickedCloneSourceThisGesture && !latestCloneSettingSource && (retouchStrokeStarted || totalMoved >= retouchSlopPx)) {
                                            if (!retouchStrokeStarted) {
                                                retouchStrokeStarted = true
                                                pendingRetouchStartNorm?.let { (sx, sy) ->
                                                    latestOnPaintClone(sx, sy)
                                                    lastRetouchNorm = sx to sy
                                                }
                                            }
                                            for (hist in ch.historical) {
                                                paintRetouchAt(hist.position) { nx, ny -> latestOnPaintClone(nx, ny) }
                                            }
                                            paintRetouchAt(ch.position) { nx, ny -> latestOnPaintClone(nx, ny) }
                                        }
                                    }
                                    CanvasTool.DODGE, CanvasTool.BURN, CanvasTool.SPONGE -> {
                                        ch.consume()
                                        activeCursorScreen = ch.position
                                        if (retouchStrokeStarted || totalMoved >= retouchSlopPx) {
                                            if (!retouchStrokeStarted) {
                                                retouchStrokeStarted = true
                                                pendingRetouchStartNorm?.let { (sx, sy) ->
                                                    latestOnPaintToneRetouch(sx, sy)
                                                    lastRetouchNorm = sx to sy
                                                }
                                            }
                                            for (hist in ch.historical) {
                                                paintRetouchAt(hist.position) { nx, ny -> latestOnPaintToneRetouch(nx, ny) }
                                            }
                                            paintRetouchAt(ch.position) { nx, ny -> latestOnPaintToneRetouch(nx, ny) }
                                        }
                                    }
                                    CanvasTool.LOUPE -> {
                                        ch.consume()
                                        sampleAtScreen(ch.position)?.let { loupeSampleState = it }
                                    }
                                    CanvasTool.LASSO, CanvasTool.LASSO_FILL -> {
                                        ch.consume()
                                        for (hist in ch.historical) {
                                            addLassoPoint(lassoScreenPos(hist.position))
                                        }
                                        val lassoPos = lassoScreenPos(ch.position)
                                        addLassoPoint(lassoPos)
                                        sampleAtScreen(lassoPos)?.let { loupeSampleState = it }
                                    }
                                    CanvasTool.RECT_SELECT, CanvasTool.ELLIPSE_SELECT, CanvasTool.SHAPE -> {
                                        ch.consume()
                                        screenToNorm(ch.position, snap = toolAtDown == CanvasTool.SHAPE)?.let { pt ->
                                            dragRectEndNorm = pt.first.coerceIn(0f, 1f) to pt.second.coerceIn(0f, 1f)
                                        }
                                    }
                                    CanvasTool.CROP -> {
                                        // 4-edge independent crop handles live in CropEdgesOverlay; dragging empty space pans canvas
                                        applyZoomAndPan(zoom, panOffset + delta)
                                        ch.consume()
                                    }
                                    CanvasTool.TEXT -> {
                                        if (!ch.isConsumed && totalMoved > 16f && (zoom > 1.01f || abs(canvasRotationDeg) > 0.5f)) {
                                            applyZoomAndPan(zoom, panOffset + delta)
                                            ch.consume()
                                        }
                                    }
                                    else -> {
                                        if (zoom > 1.01f) {
                                            applyZoomAndPan(zoom, panOffset + delta)
                                            ch.consume()
                                        }
                                    }
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (loupeFromLongPress) {
                        val picked = loupeSampleState
                        if (picked != null && picked.active) {
                            latestOnCommitLoupeColor(picked.sampledColor, picked.hex)
                        } else {
                            latestOnUpdateLoupe(latestLoupe.copy(active = false))
                        }
                    } else if (strokeStarted && !strokeCancelledForMultitouch) {
                        latestOnStrokeEnd()
                    }
                    if (maxPointers == 1 && !strokeCancelledForMultitouch && !retouchStrokeStarted && pendingRetouchStartNorm != null && totalMoved < retouchSlopPx) {
                        val (sx, sy) = pendingRetouchStartNorm!!
                        when (toolAtDown) {
                            CanvasTool.REMOVE -> {
                                latestOnBeginRemoveStroke()
                                latestOnPaintRemove(sx, sy)
                            }
                            CanvasTool.SPOT_HEAL -> {
                                latestOnPaintSpotHeal(sx, sy)
                                latestOnEndSpotHealStroke()
                            }
                            CanvasTool.CLONE, CanvasTool.HEALING_BRUSH -> {
                                latestOnPaintClone(sx, sy)
                                latestOnEndCloneStroke()
                            }
                            CanvasTool.DODGE, CanvasTool.BURN, CanvasTool.SPONGE -> {
                                latestOnPaintToneRetouch(sx, sy)
                                latestOnEndToneRetouch()
                            }
                            else -> Unit
                        }
                    } else if (retouchStrokeStarted && !strokeCancelledForMultitouch) {
                        if (toolAtDown == CanvasTool.SPOT_HEAL) {
                            latestOnEndSpotHealStroke()
                        }
                        if (toolAtDown == CanvasTool.CLONE || toolAtDown == CanvasTool.HEALING_BRUSH) {
                            latestOnEndCloneStroke()
                        }
                        if (toolAtDown == CanvasTool.DODGE || toolAtDown == CanvasTool.BURN || toolAtDown == CanvasTool.SPONGE) {
                            latestOnEndToneRetouch()
                        }
                    }
                    activeCursorScreen = null
                    rotationSnapped = false
                    isInteracting = false

                    // Commit selection / shape / crop drag
                    val lassoCommitReady = (toolAtDown == CanvasTool.LASSO || toolAtDown == CanvasTool.LASSO_FILL) && lassoNormPoints.size >= 3
                    if (maxPointers == 1 && (totalMoved > 10f || lassoCommitReady)) {
                        val sPt = dragRectStartNorm
                        val ePt = dragRectEndNorm
                        val simplifiedLasso = if (lassoCommitReady) SelectionEngine.simplifyPolygon(lassoNormPoints, docW, docH) else emptyList()
                        when (toolAtDown) {
                            CanvasTool.LASSO -> {
                                if (simplifiedLasso.size >= 3) {
                                    latestOnCommitSelection(CanvasSelection(shape = SelectionShape.LASSO, polygonNorm = simplifiedLasso))
                                }
                            }
                            CanvasTool.LASSO_FILL -> {
                                if (simplifiedLasso.size >= 3) {
                                    latestOnCommitLassoFill(simplifiedLasso)
                                }
                            }
                            CanvasTool.RECT_SELECT -> if (sPt != null && ePt != null) {
                                latestOnCommitSelection(CanvasSelection(SelectionShape.RECT, sPt.first, sPt.second, ePt.first, ePt.second))
                            }
                            CanvasTool.ELLIPSE_SELECT -> if (sPt != null && ePt != null) {
                                latestOnCommitSelection(CanvasSelection(SelectionShape.ELLIPSE, sPt.first, sPt.second, ePt.first, ePt.second))
                            }
                            CanvasTool.SHAPE -> if (sPt != null && ePt != null) {
                                latestOnCommitShape(false, sPt, ePt)
                            }
                            else -> Unit
                        }
                    }
                    dragRectStartNorm = null
                    dragRectEndNorm = null
                    lassoNormPoints.clear()

                    val elapsed = System.currentTimeMillis() - downTime
                    val textTapSlopPx = max(28f, with(density) { 18.dp.toPx() })
                    val isTapGesture = if (toolAtDown == CanvasTool.TEXT) {
                        elapsed < 450L && totalMoved < textTapSlopPx
                    } else {
                        elapsed < 300L && totalMoved < 28f
                    }
                    if (maxPointers >= 2) {
                        if (!loupeFromLongPress && !multiTouchTransformEngaged && elapsed < 420L && maxPointerDriftPx < 44f) {
                            when (maxPointers) {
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
                    } else if (!downConsumedByOverlay && !loupeFromLongPress && isTapGesture) {
                        when (maxPointers) {
                            1 -> {
                                val now = System.currentTimeMillis()
                                val isDoubleTap = (now - lastTapTimeMs) < 320L && (down.position - lastTapPos).getDistance() < 64f
                                val normForText = screenToNorm(down.position)
                                val nxText = normForText?.first ?: 0.5f
                                val nyText = normForText?.second ?: 0.5f
                                val doubleTapTextHandled = isDoubleTap && toolAtDown == CanvasTool.PAN && onDoubleTapText(nxText, nyText)
                                if (toolAtDown == CanvasTool.TEXT && !isDoubleTap && !latestSuppressTapText) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnTapText(nxText, nyText)
                                } else if (toolAtDown == CanvasTool.PAN && !isDoubleTap && !latestSuppressTapText) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnTapText(nxText, nyText)
                                } else if (isDoubleTap && (toolAtDown == CanvasTool.PAN || toolAtDown == CanvasTool.HAND || toolAtDown == CanvasTool.ZOOM) && !doubleTapTextHandled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (zoom > 1.2f || abs(canvasRotationDeg) > 0.5f) {
                                        applyZoomAndPan(1f, Offset.Zero, 0f)
                                    } else {
                                        val nextZ = if (docH.toFloat() / docW.coerceAtLeast(1) >= 2.2f) {
                                            val pad = with(density) { 18.dp.toPx() }
                                            ((viewportSize.width - pad * 2f) / (docW * computeFitScale(viewportSize))).coerceIn(1.5f, 8f)
                                        } else 2.5f
                                        val (nx, ny) = SelectionEngine.computeAnchoredZoomPan(
                                            panOffset.x, panOffset.y, zoom, nextZ,
                                            down.position.x - size.width * 0.5f,
                                            down.position.y - size.height * 0.5f,
                                            0f, 0f
                                        )
                                        applyZoomAndPan(nextZ, Offset(nx, ny))
                                    }
                                    lastTapTimeMs = 0L
                                } else if (toolAtDown == CanvasTool.ZOOM) {
                                    val nextZ = (zoom * 1.4f).coerceIn(0.15f, 32f)
                                    val (nx, ny) = SelectionEngine.computeAnchoredZoomPan(
                                        panOffset.x, panOffset.y, zoom, nextZ,
                                        down.position.x - size.width * 0.5f,
                                        down.position.y - size.height * 0.5f,
                                        0f, 0f
                                    )
                                    applyZoomAndPan(nextZ, Offset(nx, ny))
                                    lastTapTimeMs = now
                                    lastTapPos = down.position
                                } else if (toolAtDown == CanvasTool.FILL && !isDoubleTap) {
                                    screenToNorm(down.position)?.let { (nx, ny) ->
                                        if (nx in 0f..1f && ny in 0f..1f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnTapFill(nx, ny)
                                        }
                                    }
                                    lastTapTimeMs = now
                                    lastTapPos = down.position
                                } else if (toolAtDown == CanvasTool.MAGIC_SELECT && !isDoubleTap) {
                                    screenToNorm(down.position)?.let { (nx, ny) ->
                                        if (nx in 0f..1f && ny in 0f..1f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            latestOnTapMagicSelect(nx, ny)
                                        }
                                    }
                                    lastTapTimeMs = now
                                    lastTapPos = down.position
                                } else if ((toolAtDown == CanvasTool.RECT_SELECT || toolAtDown == CanvasTool.ELLIPSE_SELECT || toolAtDown == CanvasTool.LASSO || toolAtDown == CanvasTool.LASSO_FILL || toolAtDown == CanvasTool.MAGIC_SELECT) && latestSelectionState != null && !isDoubleTap) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnDeselectSelection()
                                    lastTapTimeMs = now
                                    lastTapPos = down.position
                                } else {
                                    lastTapTimeMs = now
                                    lastTapPos = down.position
                                }
                            }
                        }
                    }
                    if (toolAtDown == CanvasTool.LOUPE) {
                        val picked = loupeSampleState
                        if (picked != null && picked.active) {
                            latestOnCommitLoupeColor(picked.sampledColor, picked.hex)
                        } else {
                            latestOnUpdateLoupe(latestLoupe.copy(active = false))
                        }
                    }
                    if (toolAtDown == CanvasTool.LASSO || toolAtDown == CanvasTool.LASSO_FILL) {
                        latestOnUpdateLoupe(latestLoupe.copy(active = false))
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val docRect = computeDocRect(viewportSize)
            if (docRect.width <= 1f || docRect.height <= 1f) return@Canvas
            clipRectPath.reset()
            clipRectPath.addRect(docRect)

            // Visible viewport bounds inside un-rotated doc coordinate space (prevents drawing offscreen tiles on tall strips)
            val hasRot = abs(canvasRotationDeg) > 0.02f
            val visLeft: Float
            val visTop: Float
            val visRight: Float
            val visBottom: Float
            if (hasRot) {
                val (c1x, c1y) = SelectionEngine.rotatePoint(0f, 0f, docRect.center.x, docRect.center.y, -canvasRotationDeg)
                val (c2x, c2y) = SelectionEngine.rotatePoint(size.width, 0f, docRect.center.x, docRect.center.y, -canvasRotationDeg)
                val (c3x, c3y) = SelectionEngine.rotatePoint(size.width, size.height, docRect.center.x, docRect.center.y, -canvasRotationDeg)
                val (c4x, c4y) = SelectionEngine.rotatePoint(0f, size.height, docRect.center.x, docRect.center.y, -canvasRotationDeg)
                visLeft = max(docRect.left, minOf(c1x, c2x, c3x, c4x))
                visTop = max(docRect.top, minOf(c1y, c2y, c3y, c4y))
                visRight = minOf(docRect.right, maxOf(c1x, c2x, c3x, c4x))
                visBottom = minOf(docRect.bottom, maxOf(c1y, c2y, c3y, c4y))
            } else {
                visLeft = max(docRect.left, 0f)
                visTop = max(docRect.top, 0f)
                visRight = minOf(docRect.right, size.width)
                visBottom = minOf(docRect.bottom, size.height)
            }

            withTransform({
                if (hasRot) {
                    rotate(degrees = canvasRotationDeg, pivot = docRect.center)
                }
            }) {

            val filterQuality = if (isInteracting) FilterQuality.Medium else FilterQuality.High

            clipPath(clipRectPath) {
                if (visRight > visLeft && visBottom > visTop) {
                    val visOffset = Offset(visLeft, visTop)
                    val visSize = Size(visRight - visLeft, visBottom - visTop)
                    when (canvasBackdropMode) {
                        CanvasBackdropMode.WHITE -> drawRect(Color(0xFFF3F3F1), topLeft = visOffset, size = visSize)
                        CanvasBackdropMode.LIGHT_CHECK, CanvasBackdropMode.DARK_CHECK -> {
                            val baseColor = if (canvasBackdropMode == CanvasBackdropMode.LIGHT_CHECK) Color(0xFFDADCE0) else Color(0xFF1A1D23)
                            val altColor = if (canvasBackdropMode == CanvasBackdropMode.LIGHT_CHECK) Color(0xFFB5B8C0) else Color(0xFF232730)
                            val cell = (12.dp.toPx()).coerceAtLeast(16f)
                            drawRect(baseColor, topLeft = visOffset, size = visSize)
                            val startCol = kotlin.math.floor((visLeft - docRect.left) / cell).toInt().coerceAtLeast(0)
                            val endCol = kotlin.math.ceil((visRight - docRect.left) / cell).toInt()
                            val startRow = kotlin.math.floor((visTop - docRect.top) / cell).toInt().coerceAtLeast(0)
                            val endRow = kotlin.math.ceil((visBottom - docRect.top) / cell).toInt()
                            for (row in startRow..endRow) {
                                val y = docRect.top + row * cell
                                for (col in startCol..endCol) {
                                    if ((row + col) and 1 == 0) {
                                        val x = docRect.left + col * cell
                                        drawRect(altColor, Offset(x, y), Size(cell, cell))
                                    }
                                }
                            }
                        }
                        CanvasBackdropMode.TRANSPARENT -> drawRect(Color(0xFF121418), topLeft = visOffset, size = visSize)
                    }
                }

                // Dibaca di fase gambar, jadi frame goresan baru hanya menggambar ulang kanvas.
                val live = liveFrame()?.takeIf { !it.isRecycled }
                val canUseSharpLayers = live == null && sharpDraws.isNotEmpty() &&
                    !compareSplitEnabled &&
                    !diffHeatmapEnabled

                if (canUseSharpLayers) {
                    // Layer raster biasa digambar per area viewport langsung dari bitmap resolusi
                    // penuh, jadi goresan tetap tajam setelah dilepas tanpa bitmap gabungan kecil.
                    if (visRight > visLeft && visBottom > visTop) {
                        val u0 = ((visLeft - docRect.left) / docRect.width).coerceIn(0f, 1f)
                        val v0 = ((visTop - docRect.top) / docRect.height).coerceIn(0f, 1f)
                        val u1 = ((visRight - docRect.left) / docRect.width).coerceIn(0f, 1f)
                        val v1 = ((visBottom - docRect.top) / docRect.height).coerceIn(0f, 1f)
                        val dstX = visLeft.roundToInt()
                        val dstY = visTop.roundToInt()
                        val dstW = (visRight - visLeft).roundToInt().coerceAtLeast(1)
                        val dstH = (visBottom - visTop).roundToInt().coerceAtLeast(1)
                        for (layer in sharpDraws) {
                            val srcW = layer.width.toFloat()
                            val srcH = layer.height.toFloat()
                            val sx = (u0 * srcW).toInt().coerceIn(0, (layer.width - 1).coerceAtLeast(0))
                            val sy = (v0 * srcH).toInt().coerceIn(0, (layer.height - 1).coerceAtLeast(0))
                            val sw = ((u1 - u0) * srcW).roundToInt().coerceIn(1, (layer.width - sx).coerceAtLeast(1))
                            val sh = ((v1 - v0) * srcH).roundToInt().coerceIn(1, (layer.height - sy).coerceAtLeast(1))
                            drawImage(
                                image = layer.image,
                                srcOffset = IntOffset(sx, sy),
                                srcSize = IntSize(sw, sh),
                                dstOffset = IntOffset(dstX, dstY),
                                dstSize = IntSize(dstW, dstH),
                                alpha = layer.alpha,
                                filterQuality = filterQuality
                            )
                        }
                    }
                } else if (live != null) {
                    val liveImg = if (liveImageHolder.bitmap === live && liveImageHolder.image != null) {
                        liveImageHolder.image!!
                    } else {
                        live.asImageBitmap().also {
                            liveImageHolder.bitmap = live
                            liveImageHolder.image = it
                        }
                    }
                    drawImage(
                        image = liveImg,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(live.width, live.height),
                        dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                        dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                        filterQuality = filterQuality
                    )
                } else if (renderedImageBitmap != null && renderedBitmap != null && !renderedBitmap.isRecycled) {
                    drawImage(
                        image = renderedImageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(renderedBitmap.width, renderedBitmap.height),
                        dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                        dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                        filterQuality = filterQuality
                    )
                }

                // Tinta goresan yang belum masuk gambar gabungan, mengikuti jari tanpa jeda.
                liveInk().forEach { ink ->
                    drawIntoCanvas { composeCanvas ->
                        val native = composeCanvas.nativeCanvas
                        native.save()
                        native.translate(docRect.left, docRect.top)
                        native.scale(docRect.width / ink.docWidth, docRect.height / ink.docHeight)
                        native.clipRect(0f, 0f, ink.docWidth.toFloat(), ink.docHeight.toFloat())
                        ink.draw(native)
                        native.restore()
                    }
                }

                if (compareSplitEnabled && beforeImageBitmap != null && beforeBitmap != null && !beforeBitmap.isRecycled) {
                    val splitX = size.width * compareSplitFraction
                    clipRect(0f, 0f, splitX, size.height) {
                        drawImage(
                            image = beforeImageBitmap,
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(beforeBitmap.width, beforeBitmap.height),
                            dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                            dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                            filterQuality = filterQuality
                        )
                    }
                }

                // Non-destructive Remove Before/After preview overlay (live comparison without mutating layer)
                if (removePreview != null) {
                    val previewBmp = if (removePreview.showBefore) removePreview.originalBitmap else removePreview.resultBitmap
                    if (!previewBmp.isRecycled) {
                        drawImage(
                            image = previewBmp.asImageBitmap(),
                            srcOffset = IntOffset.Zero,
                            srcSize = IntSize(previewBmp.width, previewBmp.height),
                            dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                            dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                            filterQuality = filterQuality
                        )
                    }
                }

                if (diffHeatmapEnabled && diffImageBitmap != null && diffMetrics != null && !diffMetrics.diffBitmap.isRecycled) {
                    drawImage(
                        image = diffImageBitmap,
                        srcOffset = IntOffset.Zero,
                        srcSize = IntSize(diffMetrics.diffBitmap.width, diffMetrics.diffBitmap.height),
                        dstOffset = IntOffset(docRect.left.roundToInt(), docRect.top.roundToInt()),
                        dstSize = IntSize(docRect.width.roundToInt(), docRect.height.roundToInt()),
                        alpha = 0.85f,
                        filterQuality = FilterQuality.Medium
                    )
                }

                // Grid overlay (clipped to visible region so tall images stay fast)
                if (appearance.showGrid && appearance.gridSizePx >= 8 && visRight > visLeft && visBottom > visTop) {
                    val stepX = (appearance.gridSizePx / docW.toFloat().coerceAtLeast(1f)) * docRect.width
                    val stepY = (appearance.gridSizePx / docH.toFloat().coerceAtLeast(1f)) * docRect.height
                    if (stepX >= 8f && stepY >= 8f) {
                        val firstCol = kotlin.math.floor((visLeft - docRect.left) / stepX).toInt().coerceAtLeast(1)
                        val lastCol = kotlin.math.ceil((visRight - docRect.left) / stepX).toInt()
                        for (c in firstCol..lastCol) {
                            val gx = docRect.left + c * stepX
                            if (gx > docRect.left && gx < docRect.right) {
                                drawLine(Color.White.copy(alpha = 0.16f), Offset(gx, visTop), Offset(gx, visBottom), 0.75f)
                            }
                        }
                        val firstRow = kotlin.math.floor((visTop - docRect.top) / stepY).toInt().coerceAtLeast(1)
                        val lastRow = kotlin.math.ceil((visBottom - docRect.top) / stepY).toInt()
                        for (r in firstRow..lastRow) {
                            val gy = docRect.top + r * stepY
                            if (gy > docRect.top && gy < docRect.bottom) {
                                drawLine(Color.White.copy(alpha = 0.16f), Offset(visLeft, gy), Offset(visRight, gy), 0.75f)
                            }
                        }
                    }
                }

                // Center guide
                if (appearance.showCenterGuide && (appearance.showGrid || appearance.showRuler || appearance.horizontalGuidesNorm.isNotEmpty() || appearance.verticalGuidesNorm.isNotEmpty())) {
                    drawLine(
                        AccentIvory.copy(alpha = 0.25f),
                        Offset(docRect.center.x, docRect.top),
                        Offset(docRect.center.x, docRect.bottom),
                        1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                    drawLine(
                        AccentIvory.copy(alpha = 0.25f),
                        Offset(docRect.left, docRect.center.y),
                        Offset(docRect.right, docRect.center.y),
                        1f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    )
                }

                // Custom Horizontal & Vertical Guides
                appearance.horizontalGuidesNorm.forEach { gy ->
                    val y = docRect.top + gy * docRect.height
                    drawLine(Color(0xFF4CC9F0).copy(alpha = 0.85f), Offset(docRect.left, y), Offset(docRect.right, y), 1.4f)
                }
                appearance.verticalGuidesNorm.forEach { gx ->
                    val x = docRect.left + gx * docRect.width
                    drawLine(Color(0xFF4CC9F0).copy(alpha = 0.85f), Offset(x, docRect.top), Offset(x, docRect.bottom), 1.4f)
                }

                // Smooth continuous Remove mask overlay (hidden while inspecting Before/After preview)
                if (showRetouchMaskOverlay && removePreview == null && removeMaskPoints.isNotEmpty()) {
                    val rPx = (removeBrushRadiusNorm * minOf(docRect.width, docRect.height)).coerceAtLeast(6f)
                    val maxLink = max(0.06f, removeBrushRadiusNorm * 2.4f)
                    maskPath.reset()
                    var prevPt: Pair<Float, Float>? = null
                    removeMaskPoints.forEach { pt ->
                        val px = docRect.left + pt.first * docRect.width
                        val py = docRect.top + pt.second * docRect.height
                        val prev = prevPt
                        if (prev == null || kotlin.math.hypot(pt.first - prev.first, pt.second - prev.second) > maxLink) {
                            maskPath.moveTo(px, py)
                            maskPath.lineTo(px + 0.1f, py)
                        } else {
                            maskPath.lineTo(px, py)
                        }
                        prevPt = pt
                    }
                    drawPath(
                        path = maskPath,
                        color = AccentCoral.copy(alpha = 0.45f),
                        style = Stroke(width = rPx * 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    drawPath(
                        path = maskPath,
                        color = AccentCoral.copy(alpha = 0.72f),
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }

            // Optional crisp sharp-cornered canvas border
            if (appearance.showBorder) {
                drawRect(
                    color = StudioDivider,
                    topLeft = docRect.topLeft,
                    size = docRect.size,
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            // Live size preview at the canvas center while adjusting size on every size-based tool.
            val supportsSizePreview = activeTool == CanvasTool.BRUSH ||
                activeTool == CanvasTool.ERASER || activeTool == CanvasTool.SMUDGE ||
                activeTool == CanvasTool.REMOVE || activeTool == CanvasTool.SPOT_HEAL ||
                activeTool == CanvasTool.HEALING_BRUSH || activeTool == CanvasTool.CLONE ||
                activeTool == CanvasTool.DODGE || activeTool == CanvasTool.BURN ||
                activeTool == CanvasTool.SPONGE || activeTool == CanvasTool.VECTOR ||
                activeTool == CanvasTool.SHAPE
            if (showBrushSizePreview && supportsSizePreview) {
                val previewRadius = if (activeTool == CanvasTool.REMOVE) {
                    (removeBrushRadiusNorm * minOf(docRect.width, docRect.height)).coerceIn(8f, 140f)
                } else {
                    (brushSizePx * (docRect.width / docW.coerceAtLeast(1).toFloat()) * 0.5f).coerceAtLeast(0.5f)
                }
                val previewCenter = docRect.center
                drawCircle(Color.Black.copy(alpha = 0.48f), previewRadius, previewCenter, style = Stroke(width = 3.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.94f), previewRadius, previewCenter, style = Stroke(width = 1.5.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.08f), previewRadius, previewCenter)
            }

            // Active Brush / Eraser / Smudge / Remove / Spot Heal / Healing / Clone / Dodge / Burn / Sponge ring
            activeCursorScreen?.let { cursor ->
                if (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.ERASER ||
                    activeTool == CanvasTool.SMUDGE || activeTool == CanvasTool.REMOVE ||
                    activeTool == CanvasTool.SPOT_HEAL || activeTool == CanvasTool.HEALING_BRUSH ||
                    activeTool == CanvasTool.CLONE || activeTool == CanvasTool.DODGE ||
                    activeTool == CanvasTool.BURN || activeTool == CanvasTool.SPONGE
                ) {
                    val (ux, uy) = SelectionEngine.rotatePoint(cursor.x, cursor.y, docRect.center.x, docRect.center.y, -canvasRotationDeg)
                    val r = if (activeTool == CanvasTool.REMOVE) {
                        (removeBrushRadiusNorm * minOf(docRect.width, docRect.height)).coerceIn(8f, 140f)
                    } else {
                        (brushSizePx * (docRect.width / docW.coerceAtLeast(1).toFloat()) * 0.5f).coerceAtLeast(0.5f)
                    }
                    val ringColor = when (activeTool) {
                        CanvasTool.REMOVE -> if (removeEraseMaskMode) Color(0xFF4CC9F0) else AccentCoral
                        CanvasTool.ERASER, CanvasTool.BURN -> AccentCoral
                        CanvasTool.SPOT_HEAL, CanvasTool.HEALING_BRUSH -> Color(0xFF80CBC4)
                        CanvasTool.DODGE -> Color(0xFFFFE082)
                        CanvasTool.SPONGE -> Color(0xFF80CBC4)
                        else -> AccentIvory
                    }
                    val useShapePreview = (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.ERASER) && brushPreset != null
                    val aspect = brushPreset?.aspectRatio?.coerceIn(0.16f, 1f) ?: 1f
                    val nibAngle = brushPreset?.nibAngleDeg ?: 0f
                    val shapeKind = brushPreset?.styleKind
                    val rx = r
                    val ry = (r * aspect).coerceAtLeast(0.5f)
                    val isOval = useShapePreview && (shapeKind == BrushStyleKind.FLAT_BRUSH ||
                        shapeKind == BrushStyleKind.CALLIGRAPHY || shapeKind == BrushStyleKind.MARKER)
                    if (isOval) {
                        withTransform({ rotate(degrees = nibAngle, pivot = Offset(ux, uy)) }) {
                            drawOval(color = Color.Black.copy(alpha = 0.52f), topLeft = Offset(ux - rx, uy - ry), size = Size(rx * 2f, ry * 2f), style = Stroke(width = 2.4.dp.toPx()))
                            drawOval(color = ringColor, topLeft = Offset(ux - rx, uy - ry), size = Size(rx * 2f, ry * 2f), style = Stroke(width = 1.25.dp.toPx()))
                        }
                    } else {
                        drawCircle(color = Color.Black.copy(alpha = 0.52f), radius = r, center = Offset(ux, uy), style = Stroke(width = 2.4.dp.toPx()))
                        drawCircle(color = ringColor, radius = r, center = Offset(ux, uy), style = Stroke(width = 1.25.dp.toPx()))
                    }
                }
            }

            // Split wipe divider (inside rotated canvas coordinate frame)
            if (compareSplitEnabled && beforeBitmap != null) {
                val splitX = size.width * compareSplitFraction
                drawLine(AccentIvory, Offset(splitX, docRect.top), Offset(splitX, docRect.bottom), strokeWidth = 2.dp.toPx())
                drawCircle(StudioSheet, radius = 14.dp.toPx(), center = Offset(splitX, size.height * 0.5f))
                drawCircle(AccentIvory, radius = 14.dp.toPx(), center = Offset(splitX, size.height * 0.5f), style = Stroke(2.dp.toPx()))
                drawCircle(AccentIvory, radius = 3.dp.toPx(), center = Offset(splitX, size.height * 0.5f))
            }

            // Pixel grid only at extreme >= 24x zoom so 300%-800% comic zoom stays crisp & clean
            if (zoom >= 24f && renderedBitmap != null) {
                val pxW = docRect.width / renderedBitmap.width.toFloat()
                val pxH = docRect.height / renderedBitmap.height.toFloat()
                if (pxW >= 8f) {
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

            // Clone / Healing source reticle
            if ((activeTool == CanvasTool.CLONE || activeTool == CanvasTool.HEALING_BRUSH) && showRetouchMaskOverlay) {
                val sx = docRect.left + cloneSourceNorm.first * docRect.width
                val sy = docRect.top + cloneSourceNorm.second * docRect.height
                val reticleColor = when {
                    cloneSettingSource -> AccentCoral
                    activeTool == CanvasTool.HEALING_BRUSH -> Color(0xFF80CBC4)
                    else -> AccentIvory
                }
                drawCircle(StudioBackdrop.copy(alpha = 0.72f), 14.dp.toPx(), Offset(sx, sy), style = Stroke(3.2.dp.toPx()))
                drawCircle(reticleColor, 14.dp.toPx(), Offset(sx, sy), style = Stroke(1.8.dp.toPx()))
                drawCircle(reticleColor, 2.5.dp.toPx(), Offset(sx, sy))
                drawLine(StudioBackdrop.copy(alpha = 0.7f), Offset(sx - 20.dp.toPx(), sy), Offset(sx + 20.dp.toPx(), sy), 2.8.dp.toPx())
                drawLine(StudioBackdrop.copy(alpha = 0.7f), Offset(sx, sy - 20.dp.toPx()), Offset(sx, sy + 20.dp.toPx()), 2.8.dp.toPx())
                drawLine(reticleColor, Offset(sx - 19.dp.toPx(), sy), Offset(sx + 19.dp.toPx(), sy), 1.5.dp.toPx())
                drawLine(reticleColor, Offset(sx, sy - 19.dp.toPx()), Offset(sx, sy + 19.dp.toPx()), 1.5.dp.toPx())
            }

            // Active Selection Marching Ants (Rect / Ellipse / Lasso / All)
            val antsEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), phase = antPhase)
            if (selectionState != null) {
                val r = selectionState.normalizedRect()
                val sx0 = docRect.left + r.left * docRect.width
                val sy0 = docRect.top + r.top * docRect.height
                val sw = (r.width() * docRect.width).coerceAtLeast(1f)
                val sh = (r.height() * docRect.height).coerceAtLeast(1f)
                val selColor = if (selectionState.inverted) AccentCoral else Color.White
                when (selectionState.shape) {
                    SelectionShape.RECT, SelectionShape.ALL -> {
                        drawRect(Color.Black.copy(alpha = 0.6f), Offset(sx0, sy0), Size(sw, sh), style = Stroke(2.2f))
                        drawRect(selColor, Offset(sx0, sy0), Size(sw, sh), style = Stroke(1.6f, pathEffect = antsEffect))
                    }
                    SelectionShape.ELLIPSE -> {
                        drawOval(Color.Black.copy(alpha = 0.6f), Offset(sx0, sy0), Size(sw, sh), style = Stroke(2.2f))
                        drawOval(selColor, Offset(sx0, sy0), Size(sw, sh), style = Stroke(1.6f, pathEffect = antsEffect))
                    }
                    SelectionShape.LASSO -> if (selectionState.polygonNorm.size >= 3) {
                        val lp = Path().apply {
                            val p0 = selectionState.polygonNorm.first()
                            moveTo(docRect.left + p0.first * docRect.width, docRect.top + p0.second * docRect.height)
                            selectionState.polygonNorm.drop(1).forEach { (nx, ny) ->
                                lineTo(docRect.left + nx * docRect.width, docRect.top + ny * docRect.height)
                            }
                            close()
                        }
                        drawPath(lp, Color.Black.copy(alpha = 0.6f), style = Stroke(2.2f))
                        drawPath(lp, selColor, style = Stroke(1.6f, pathEffect = antsEffect))
                    }
                }
            }

            // Live drag preview for Lasso / Lasso Fill / Rect Select / Ellipse Select / Shape / Crop
            if (lassoNormPoints.size >= 2) {
                val path = Path().apply {
                    val p0 = lassoNormPoints.first()
                    moveTo(docRect.left + p0.first * docRect.width, docRect.top + p0.second * docRect.height)
                    lassoNormPoints.drop(1).forEach { (nx, ny) ->
                        lineTo(docRect.left + nx * docRect.width, docRect.top + ny * docRect.height)
                    }
                    if (activeTool == CanvasTool.LASSO_FILL && lassoNormPoints.size >= 3) {
                        close()
                    }
                }
                if (activeTool == CanvasTool.LASSO_FILL && lassoNormPoints.size >= 3) {
                    drawPath(
                        path = path,
                        color = Color(brushColor).copy(alpha = (brushOpacity * 0.65f).coerceIn(0.18f, 0.85f))
                    )
                }
                drawPath(path, StudioBackdrop, style = Stroke(2.dp.toPx()))
                drawPath(path, if (activeTool == CanvasTool.LASSO_FILL) AccentIvory else InkPrimary, style = Stroke(1.5.dp.toPx(), pathEffect = antsEffect))
            }
            val sPt = dragRectStartNorm
            val ePt = dragRectEndNorm
            if (sPt != null && ePt != null) {
                val x0 = docRect.left + minOf(sPt.first, ePt.first) * docRect.width
                val y0 = docRect.top + minOf(sPt.second, ePt.second) * docRect.height
                val w = abs(ePt.first - sPt.first) * docRect.width
                val h = abs(ePt.second - sPt.second) * docRect.height
                when (activeTool) {
                    CanvasTool.ELLIPSE_SELECT -> drawOval(AccentIvory, Offset(x0, y0), Size(w, h), style = Stroke(1.6.dp.toPx(), pathEffect = antsEffect))
                    CanvasTool.SHAPE -> {
                        val previewColor = Color(brushColor).copy(alpha = brushOpacity.coerceIn(0f, 1f))
                        val strokeW = (brushSizePx.coerceAtLeast(2f) * (docRect.width / docW.coerceAtLeast(1).toFloat())).coerceAtLeast(0.5f)
                        if (shapeDrawMode == ShapeDrawMode.LINE) {
                            val sx = docRect.left + sPt.first * docRect.width
                            val sy = docRect.top + sPt.second * docRect.height
                            val ex = docRect.left + ePt.first * docRect.width
                            val ey = docRect.top + ePt.second * docRect.height
                            drawLine(previewColor, Offset(sx, sy), Offset(ex, ey), strokeWidth = strokeW, cap = StrokeCap.Round)
                        } else {
                            val shapePath = ShapePaths.build(shapeDrawMode, x0, y0, x0 + w, y0 + h)
                            if (shapePath != null) {
                                val alpha = (brushOpacity.coerceIn(0f, 1f) * 255f).roundToInt().coerceIn(1, 255)
                                val argb = android.graphics.Color.argb(
                                    alpha,
                                    android.graphics.Color.red(brushColor),
                                    android.graphics.Color.green(brushColor),
                                    android.graphics.Color.blue(brushColor)
                                )
                                drawIntoCanvas { composeCanvas ->
                                    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                                    paint.color = argb
                                    paint.style = if (shapeFilled) android.graphics.Paint.Style.FILL else android.graphics.Paint.Style.STROKE
                                    paint.strokeWidth = strokeW
                                    paint.strokeCap = android.graphics.Paint.Cap.ROUND
                                    paint.strokeJoin = android.graphics.Paint.Join.ROUND
                                    composeCanvas.nativeCanvas.drawPath(shapePath, paint)
                                }
                            }
                        }
                    }
                    CanvasTool.CROP -> {
                        drawRect(AccentCoral, Offset(x0, y0), Size(w, h), style = Stroke(2.dp.toPx()))
                        drawRect(Color.White.copy(alpha = 0.8f), Offset(x0, y0), Size(w, h), style = Stroke(1.dp.toPx(), pathEffect = antsEffect))
                    }
                    else -> drawRect(AccentIvory, Offset(x0, y0), Size(w, h), style = Stroke(1.6.dp.toPx(), pathEffect = antsEffect))
                }
            }
            } // end withTransform (canvas rotation)

            // Rulers (horizontal below header & left vertical pixel ticks)
            if (appearance.showRuler) {
                val rulerThick = 18.dp.toPx()
                val rulerTop = topOverlayInset.toPx()
                val rulerBottom = rulerTop + rulerThick
                drawRect(StudioBackdrop.copy(alpha = 0.94f), Offset(0f, rulerTop), Size(size.width, rulerThick))
                drawRect(StudioBackdrop.copy(alpha = 0.94f), Offset(0f, rulerTop), Size(rulerThick, (size.height - rulerTop).coerceAtLeast(0f)))
                drawLine(StudioDivider, Offset(0f, rulerBottom), Offset(size.width, rulerBottom), 1f)
                drawLine(StudioDivider, Offset(rulerThick, rulerTop), Offset(rulerThick, size.height), 1f)
                // Small corner anchor square where horizontal & vertical rulers meet
                drawRect(StudioSheet, Offset(0f, rulerTop), Size(rulerThick, rulerThick))
                drawLine(StudioDivider, Offset(0f, rulerTop), Offset(size.width, rulerTop), 1f)
                val stepDoc = when {
                    zoom >= 6f -> 20
                    zoom >= 2f -> 50
                    else -> 100
                }
                val minDocX = (((rulerThick - docRect.left) / docRect.width.coerceAtLeast(1f)) * docW).toInt().coerceIn(0, docW)
                val maxDocX = (((size.width - docRect.left) / docRect.width.coerceAtLeast(1f)) * docW).toInt().coerceIn(0, docW)
                var dx = (minDocX / stepDoc) * stepDoc
                while (dx <= maxDocX) {
                    val sx = docRect.left + (dx / docW.toFloat()) * docRect.width
                    if (sx in rulerThick..size.width) {
                        drawLine(InkMuted, Offset(sx, rulerBottom - 6f), Offset(sx, rulerBottom), 1f)
                        drawContext.canvas.nativeCanvas.drawText("$dx", sx + 2f, rulerBottom - 7f, rulerTextPaint)
                    }
                    dx += stepDoc
                }
                val minDocY = (((rulerBottom - docRect.top) / docRect.height.coerceAtLeast(1f)) * docH).toInt().coerceIn(0, docH)
                val maxDocY = (((size.height - docRect.top) / docRect.height.coerceAtLeast(1f)) * docH).toInt().coerceIn(0, docH)
                var dy = (minDocY / stepDoc) * stepDoc
                while (dy <= maxDocY) {
                    val sy = docRect.top + (dy / docH.toFloat()) * docRect.height
                    if (sy in rulerBottom..size.height) {
                        drawLine(InkMuted, Offset(rulerThick - 6f, sy), Offset(rulerThick, sy), 1f)
                        drawContext.canvas.nativeCanvas.drawText("$dy", 2f, sy + 9f, rulerTextPaint)
                    }
                    dy += stepDoc
                }
            }
        }

        // Before / After floating pills
        if (compareSplitEnabled) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topOverlayInset + 6.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CanvasPill("Original", InkSecondary)
                CanvasPill("Edited", AccentIvory)
            }
        }

        // Always-reachable floating Batal Seleksi pill whenever a selection is active
        AnimatedVisibility(
            visible = selectionState != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topOverlayInset + if (compareSplitEnabled) 40.dp else if (appearance.showRuler) 22.dp else 6.dp)
        ) {
            val shapeLabel = when (selectionState?.shape) {
                SelectionShape.RECT -> "Kotak"
                SelectionShape.ELLIPSE -> "Elips"
                SelectionShape.LASSO -> "Laso"
                SelectionShape.ALL -> "Semua"
                null -> ""
            }
            val invertedTag = if (selectionState?.inverted == true) " · Balik" else ""
            androidx.compose.material3.Surface(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDeselectSelection()
                },
                shape = RoundedCornerShape(50),
                color = StudioCardElevated.copy(alpha = 0.94f),
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentCoral.copy(alpha = 0.75f)),
                modifier = Modifier.testTag("canvas_cancel_selection_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "$shapeLabel$invertedTag",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkPrimary
                    )
                    Text(
                        text = "× Batal",
                        style = MaterialTheme.typography.labelSmall,
                        color = AccentCoral
                    )
                }
            }
        }

        // Floating toast message
        AnimatedVisibility(
            visible = hudMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(StudioCardElevated.copy(alpha = 0.94f))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(text = hudMessage.orEmpty(), style = MaterialTheme.typography.labelMedium, color = InkPrimary)
            }
        }

        // Top-left floating Undo / Redo circular buttons (disabled by default since ibisPaint header hosts them)
        if (showFloatingUndoRedo) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = if (appearance.showRuler) 24.dp else 10.dp,
                        top = topOverlayInset + if (appearance.showRuler) 22.dp else 6.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(StudioBackdrop.copy(alpha = 0.84f))
                        .border(1.dp, InkPrimary.copy(alpha = 0.28f), CircleShape)
                        .clickable(enabled = canUndo) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTwoFingerUndo()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, "Undo", tint = if (canUndo) InkPrimary else InkPrimary.copy(alpha = 0.34f), modifier = Modifier.size(16.dp))
                }
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(StudioBackdrop.copy(alpha = 0.84f))
                        .border(1.dp, InkPrimary.copy(alpha = 0.28f), CircleShape)
                        .clickable(enabled = canRedo) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onThreeFingerRedo()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Redo, "Redo", tint = if (canRedo) InkPrimary else InkPrimary.copy(alpha = 0.34f), modifier = Modifier.size(16.dp))
                }
            }
        }


        // Floating Precision Loupe
        if (loupe.active && renderedBitmap != null && !renderedBitmap.isRecycled) {
            val loupePx = with(density) { 88.dp.roundToPx() }
            val offsetY = with(density) { 96.dp.roundToPx() }
            val minTopPx = with(density) { (topOverlayInset + 8.dp).roundToPx() }
            val lx = (loupe.screenX - loupePx / 2f).roundToInt().coerceIn(8, (viewportSize.width - loupePx - 8).coerceAtLeast(8))
            val aboveY = (loupe.screenY - offsetY - loupePx / 2f).roundToInt()
            val belowY = (loupe.screenY + with(density) { 42.dp.roundToPx() }).roundToInt()
            val ly = if (aboveY < minTopPx) belowY.coerceAtMost((viewportSize.height - loupePx - 36).coerceAtLeast(8)) else aboveY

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
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(Color(loupe.sampledColor)))
                    Spacer(Modifier.width(6.dp))
                    Text(text = loupe.hex, style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkPrimary)
                }
            }
        }

        // Crisp live loading/progress overlay while offline Remove / AI Inpainting executes
        RemoveProcessingOverlay(
            state = removeProcessing,
            onCancel = onCancelRemoveProcessing,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun CanvasPill(text: String, textColor: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(StudioBackdrop.copy(alpha = 0.84f))
            .border(1.dp, InkPrimary.copy(alpha = 0.24f), RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 5.dp)
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = textColor)
    }
}
