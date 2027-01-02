package com.example.ui.components

import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateCentroid
import com.example.engine.data.FinderFamily
import com.example.engine.model.TextSpanOps
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NavigateBefore
import androidx.compose.material.icons.rounded.NavigateNext
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.example.engine.data.TextManagementRepository
import com.example.engine.text.TextManagementState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.data.CustomFontRecord
import com.example.engine.data.GoogleFontResult
import com.example.engine.data.OpenFontResult
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextPanelTab
import com.example.engine.model.TextTransformHandle
import com.example.engine.model.TextTransformMatrix
import com.example.engine.model.TextWarpStyle
import com.example.engine.retouch.SelectionEngine
import com.example.engine.shader.TextRenderer
import com.example.engine.shader.TextWarpEngine
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val TextSwatchPalette = listOf(
    0xFF111214.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFD45C48.toInt(),
    0xFFD99B26.toInt(),
    0xFF5888AC.toInt(),
    0xFF5C9276.toInt(),
    0xFF7A808A.toInt(),
    0xFF2A2E36.toInt()
)

/**
 * On-canvas live Text transform overlay synced to CanvasViewport's EXACT single-source
 * CanvasViewportTransform so bounding box, corners, pivot, rotate stem, and glyphs never
 * drift during zoom (50%/100%/200%+), pan, rotation (45°/90°/any), IME open/close, or resize.
 */
@Composable
fun TextCanvasOverlay(
    state: TextBoxState,
    docWidth: Int,
    docHeight: Int,
    zoom: Float,
    panOffset: Offset,
    viewportTransform: CanvasViewportTransform = CanvasViewportTransform(),
    onUpdate: ((TextBoxState) -> TextBoxState) -> Unit,
    drawTextContent: Boolean = true,
    previewExcludedLayerIds: Set<String> = emptySet(),
    onTransformStart: (() -> Unit)? = null,
    onTransformEnd: (() -> Unit)? = null,
    onTapInside: (() -> Unit)? = null,
    onTapOutside: ((normX: Float, normY: Float) -> Unit)? = null,
    canvasGestures: CanvasGestureController? = null,
    modifier: Modifier = Modifier
) {
    val rotateIcon = rememberVectorPainter(Icons.Rounded.Autorenew)
    val moveIcon = rememberVectorPainter(Icons.Rounded.OpenWith)
    val latestCanvasGestures by rememberUpdatedState(canvasGestures)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val latestState by rememberUpdatedState(state)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(panOffset)
    val latestTransform by rememberUpdatedState(viewportTransform)
    val latestOnUpdate by rememberUpdatedState(onUpdate)
    val latestOnTransformStart by rememberUpdatedState(onTransformStart)
    val latestOnTransformEnd by rememberUpdatedState(onTransformEnd)
    val latestOnTapInside by rememberUpdatedState(onTapInside)
    val latestOnTapOutside by rememberUpdatedState(onTapOutside)

    var snapX by remember { mutableStateOf(false) }
    var snapY by remember { mutableStateOf(false) }
    var snapAngle by remember { mutableStateOf(false) }
    var activeHandle by remember { mutableStateOf(TextTransformHandle.NONE) }
    // Local 120fps gesture state prevents root KromaUiState recomposition lag while dragging/rotating
    var liveState by remember { mutableStateOf<TextBoxState?>(null) }

    val latestDrawTextContent by rememberUpdatedState(drawTextContent)

    val badgeBgPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(225, 22, 24, 29)
            style = android.graphics.Paint.Style.FILL
        }
    }
    val badgeTxtPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            isFakeBoldText = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    val badgeRect = remember { android.graphics.RectF() }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 9f), 0f) }

    LaunchedEffect(state.id) {
        snapX = false
        snapY = false
        snapAngle = false
        activeHandle = TextTransformHandle.NONE
        liveState = null
    }
    // Mode editor: setiap perubahan dari panel sub tool harus langsung terlihat,
    // jadi salinan gestur lokal tidak boleh menutupi state terbaru setelah gestur selesai.
    LaunchedEffect(state) {
        if (drawTextContent && activeHandle == TextTransformHandle.NONE) {
            liveState = null
        }
    }
    LaunchedEffect(drawTextContent) {
        if (!drawTextContent && activeHandle == TextTransformHandle.NONE) {
            liveState = null
        }
    }
    val effectiveState = liveState ?: state
    val isExcludedFromPreview = state.editingLayerId != null && state.editingLayerId in previewExcludedLayerIds
    // Teks baru belum ada di composite, jadi overlay yang harus menggambarnya.
    val effectiveDrawText = if (state.editingLayerId == null) drawTextContent else isExcludedFromPreview

    fun resolveDocRect(vpW: Float, vpH: Float): Rect {
        val vt = latestTransform
        if (vt.isValid && abs(vt.viewportWidthPx - vpW) < 2f && abs(vt.viewportHeightPx - vpH) < 2f) {
            return Rect(vt.docLeft, vt.docTop, vt.docLeft + vt.docWidthPx, vt.docTop + vt.docHeightPx)
        }
        // Identical fallback geometry matching CanvasViewport's 18.dp padding
        val pad = with(density) { 18.dp.toPx() }
        val availW = (vpW - pad * 2f).coerceAtLeast(1f)
        val availH = (vpH - pad * 2f).coerceAtLeast(1f)
        val fitScale = minOf(
            availW / docWidth.toFloat().coerceAtLeast(1f),
            availH / docHeight.toFloat().coerceAtLeast(1f)
        )
        val drawW = docWidth * fitScale * latestZoom
        val drawH = docHeight * fitScale * latestZoom
        val left = (vpW - drawW) * 0.5f + latestPan.x
        val top = (vpH - drawH) * 0.5f + latestPan.y
        return Rect(left, top, left + drawW, top + drawH)
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(docWidth, docHeight, state.id) {
                val handleHitRadius = with(density) { 28.dp.toPx() }
                val stemLen = with(density) { 38.dp.toPx() }
                val widthGap = with(density) { 24.dp.toPx() }
                val boxHitPad = with(density) { 18.dp.toPx() }
                val moveSlopPx = with(density) { 2.5.dp.toPx() }
                val tapSlopPx = with(density) { 18.dp.toPx() }

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s = liveState ?: latestState
                    val rect = resolveDocRect(size.width.toFloat(), size.height.toFloat())
                    if (rect.width <= 1f || rect.height <= 1f) return@awaitEachGesture
                    val canvasRot = latestTransform.rotationDeg
                    fun toDocScreen(p: Offset): Offset {
                        if (abs(canvasRot) <= 0.02f) return p
                        val (rx, ry) = SelectionEngine.rotatePoint(p.x, p.y, rect.center.x, rect.center.y, -canvasRot)
                        return Offset(rx, ry)
                    }
                    val downDoc = toDocScreen(down.position)

                    val docW = docWidth.toFloat().coerceAtLeast(1f)
                    val docScale = rect.width / docW
                    val measuredDoc = TextRenderer.measure(s, docW, fallbackPlaceholder = "Teks")
                    val measuredW = measuredDoc.widthPx * docScale
                    val measuredH = measuredDoc.heightPx * docScale
                    val boxPadPx = with(density) { 6.dp.toPx() + if (s.italic) 4.dp.toPx() else 0f }
                    val halfW = measuredW * 0.5f + boxPadPx / abs(s.scaleX).coerceAtLeast(0.05f)
                    val halfH = measuredH * 0.5f + boxPadPx / abs(s.scaleY).coerceAtLeast(0.05f)
                    val renderScale = (docW / 960f).coerceAtLeast(0.05f)
                    val baselineShiftScreen = s.baselineShiftPx * renderScale * docScale
                    val matrix = s.buildTransformMatrix(rect.left, rect.top, rect.width, rect.height)
                        .copy(centerY = rect.top + s.centerNormY * rect.height + baselineShiftScreen)

                    // Tombol geser berada di bawah kotak, cermin dari tombol putar di atas.
                    val rotatePoint = matrix.rotateHandlePoint(halfH, stemLen)
                    val onMoveButton = kotlin.math.hypot(
                        downDoc.x - (2f * matrix.centerX - rotatePoint.first),
                        downDoc.y - (2f * matrix.centerY - rotatePoint.second)
                    ) <= handleHitRadius
                    val mode = if (onMoveButton) TextTransformHandle.MOVE else matrix.hitTestHandle(
                        screenX = downDoc.x,
                        screenY = downDoc.y,
                        unscaledHalfW = halfW,
                        unscaledHalfH = halfH,
                        stemLenPx = stemLen,
                        widthGapPx = widthGap,
                        handleHitRadiusPx = handleHitRadius,
                        boxHitPadPx = boxHitPad
                    )
                    if (mode == TextTransformHandle.NONE) {
                        // Konsumsi sentuhan awal agar CanvasViewport di bawah tidak menangani gestur yang sama
                        // (terutama rotasi/pinch dua jari) dan menyebabkan gerakan ganda/patah-patah.
                        down.consume()
                        val outsideHandler = latestOnTapOutside
                        val downTime = System.currentTimeMillis()
                        var totalMoved = 0f
                        var lastPos = down.position
                        var maxPointers = 1
                        var panStarted = false
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val activeCount = ev.changes.count { it.pressed }
                            if (activeCount > maxPointers) {
                                maxPointers = activeCount
                                if (activeCount == 2) latestCanvasGestures?.onStart?.invoke()
                            }
                            if (activeCount >= 2) forwardToCanvas(ev, latestCanvasGestures)
                            val ch = ev.changes.firstOrNull { it.id == down.id }
                            if (ch != null && activeCount == 1 && maxPointers == 1) {
                                val delta = ch.position - lastPos
                                totalMoved += delta.getDistance()
                                lastPos = ch.position
                                if (!panStarted && totalMoved >= tapSlopPx) {
                                    panStarted = true
                                    latestCanvasGestures?.onStart?.invoke()
                                }
                                if (panStarted) {
                                    ch.consume()
                                    latestCanvasGestures?.onTransform?.invoke(down.position, delta, 1f, 0f)
                                }
                            }
                        } while (ev.changes.any { it.pressed })
                        val elapsed = System.currentTimeMillis() - downTime
                        if (!panStarted && outsideHandler != null && maxPointers == 1 && elapsed < 450L && totalMoved < tapSlopPx) {
                            val nx = (downDoc.x - rect.left) / rect.width
                            val ny = (downDoc.y - rect.top) / rect.height
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            outsideHandler(nx, ny)
                        }
                        return@awaitEachGesture
                    }
                    // Konsumsi sentuhan awal untuk semua handle agar canvas di bawah tidak ikut menangani gestur.
                    down.consume()
                    if (mode != TextTransformHandle.MOVE || onMoveButton) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    activeHandle = mode

                    val activePointerId = down.id
                    val pivotX = matrix.centerX
                    val pivotY = matrix.centerY
                    val startAngle = TextTransformMatrix.angleDegAroundPivot(downDoc.x, downDoc.y, pivotX, pivotY)
                    val startRot = s.rotationDeg
                    val startScaleX = s.scaleX
                    val startScaleY = s.scaleY
                    // Start from the box width that is actually visible so the handle follows the finger 1:1
                    val startWidthNorm = measuredW / rect.width
                    val startCenterX = s.centerNormX
                    val startCenterY = s.centerNormY
                    val startDown = downDoc
                    val lockAspect = s.lockAspectRatio
                    val startRad = startRot * PI / 180.0
                    val startCos = cos(startRad).toFloat()
                    val startSin = sin(startRad).toFloat()

                    var currentLocal = s
                    var transformStarted = false
                    var abortedMultitouch = false
                    val downAt = down.uptimeMillis
                    try {
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            if (pressedCount >= 2) {
                                abortedMultitouch = true
                                // Jari kedua: selalu kembalikan ke state awal, jangan ada perubahan yang masuk undo.
                                currentLocal = s
                                latestCanvasGestures?.onStart?.invoke()
                                var ev = event
                                do {
                                    forwardToCanvas(ev, latestCanvasGestures)
                                    ev = awaitPointerEvent(PointerEventPass.Main)
                                } while (ev.changes.any { it.pressed })
                                break
                            }
                            val ch = event.changes.firstOrNull { it.id == activePointerId && it.pressed } ?: break
                            val curPos = toDocScreen(ch.position)

                            val distFromDown = (curPos - startDown).getDistance()
                            if (!transformStarted) {
                                val threshold = if (mode == TextTransformHandle.MOVE) moveSlopPx else 1.0f
                                if (distFromDown < threshold) continue
                                ch.consume()
                                transformStarted = true
                                liveState = currentLocal
                                latestOnTransformStart?.invoke()
                            } else {
                                ch.consume()
                            }

                            when (mode) {
                                TextTransformHandle.MOVE -> {
                                    val delta = curPos - startDown
                                    var nx = (startCenterX + delta.x / rect.width).coerceIn(0.02f, 0.98f)
                                    var ny = (startCenterY + delta.y / rect.height).coerceIn(0.02f, 0.98f)
                                    val hitX = abs(nx - 0.5f) < 0.014f
                                    val hitY = abs(ny - 0.5f) < 0.014f
                                    if (hitX) nx = 0.5f
                                    if (hitY) ny = 0.5f
                                    if ((hitX && !snapX) || (hitY && !snapY)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    snapX = hitX
                                    snapY = hitY
                                    currentLocal = currentLocal.copy(centerNormX = nx, centerNormY = ny)
                                    liveState = currentLocal
                                }

                                TextTransformHandle.ROTATE -> {
                                    val curAngle = TextTransformMatrix.angleDegAroundPivot(curPos.x, curPos.y, pivotX, pivotY)
                                    val distFromPivot = kotlin.math.hypot((curPos.x - pivotX).toDouble(), (curPos.y - pivotY).toDouble())
                                    if (distFromPivot > 6.0) {
                                        // Anchor directly to startAngle for drift-free 1:1 finger tracking
                                        val rawRot = TextTransformMatrix.normalizeAngle(
                                            startRot + TextTransformMatrix.normalizeAngle(curAngle - startAngle)
                                        )
                                        val (snapped, didSnap) = TextTransformMatrix.snapRotation(rawRot)
                                        if (didSnap && !snapAngle) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                        snapAngle = didSnap
                                        currentLocal = currentLocal.copy(rotationDeg = snapped)
                                        liveState = currentLocal
                                    }
                                }

                                TextTransformHandle.RESIZE_WIDTH -> {
                                    val dX = curPos.x - startDown.x
                                    val dY = curPos.y - startDown.y
                                    val projected = (dX * startCos + dY * startSin) / startScaleX.coerceAtLeast(0.2f)
                                    val nextW = (startWidthNorm + (projected * 2f) / rect.width).coerceIn(0.12f, 0.96f)
                                    currentLocal = currentLocal.copy(boxWidthNorm = nextW, boxWidthManual = true)
                                    liveState = currentLocal
                                }

                                TextTransformHandle.CORNER_TL,
                                TextTransformHandle.CORNER_TR,
                                TextTransformHandle.CORNER_BR,
                                TextTransformHandle.CORNER_BL -> {
                                    val (nextSX, nextSY) = TextTransformMatrix.computeCornerResize(
                                        pivotX = pivotX,
                                        pivotY = pivotY,
                                        rotationDeg = startRot,
                                        startScaleX = startScaleX,
                                        startScaleY = startScaleY,
                                        unscaledHalfW = halfW,
                                        unscaledHalfH = halfH,
                                        startTouchX = startDown.x,
                                        startTouchY = startDown.y,
                                        curTouchX = curPos.x,
                                        curTouchY = curPos.y,
                                        lockAspect = lockAspect
                                    )
                                    currentLocal = currentLocal.copy(scaleX = nextSX, scaleY = nextSY)
                                    liveState = currentLocal
                                }

                                TextTransformHandle.NONE -> Unit
                            }
                        } while (event.changes.any { it.pressed })
                    } finally {
                        if (transformStarted) {
                            val finalTs = currentLocal
                            latestOnUpdate { cur ->
                                cur.copy(
                                    centerNormX = finalTs.centerNormX,
                                    centerNormY = finalTs.centerNormY,
                                    rotationDeg = finalTs.rotationDeg,
                                    scaleX = finalTs.scaleX,
                                    scaleY = finalTs.scaleY,
                                    boxWidthNorm = finalTs.boxWidthNorm,
                                    boxWidthManual = finalTs.boxWidthManual
                                )
                            }
                            latestOnTransformEnd?.invoke()
                            if (!latestDrawTextContent && liveState != null) {
                                // Keep live preview painted until ViewModel finishes committing the new frame
                            }
                        } else if (!abortedMultitouch && !onMoveButton && mode == TextTransformHandle.MOVE) {
                            // Bantalan sentuh hanya untuk menggeser; ketukan di luar kotak yang
                            // terlihat dianggap mengetuk area kosong.
                            if (matrix.containsScreenPoint(downDoc.x, downDoc.y, halfW, halfH, 0f)) {
                                latestOnTapInside?.invoke()
                            } else {
                                latestOnTapOutside?.invoke(
                                    (downDoc.x - rect.left) / rect.width,
                                    (downDoc.y - rect.top) / rect.height
                                )
                            }
                        }
                        snapX = false
                        snapY = false
                        snapAngle = false
                        activeHandle = TextTransformHandle.NONE
                    }
                }
            }
            .testTag("text_canvas_overlay")
    ) {
        val rect = resolveDocRect(size.width, size.height)
        if (rect.width <= 1f || rect.height <= 1f) return@Canvas
        val canvasRot = viewportTransform.rotationDeg
        val drawState = effectiveState

        val cx = rect.left + drawState.centerNormX * rect.width
        val cy = rect.top + drawState.centerNormY * rect.height
        // Transform bounding box & handles (ibisPaint-style crisp controls)
        val stemLen = 38.dp.toPx()

        withTransform({
            if (abs(canvasRot) > 0.02f) {
                rotate(degrees = canvasRot, pivot = rect.center)
            }
        }) {
        // Center snap guide lines while dragging
        if (snapX) {
            drawLine(
                color = AccentCoral.copy(alpha = 0.85f),
                start = Offset(rect.center.x, rect.top),
                end = Offset(rect.center.x, rect.bottom),
                strokeWidth = 1.dp.toPx()
            )
        }
        if (snapY) {
            drawLine(
                color = AccentCoral.copy(alpha = 0.85f),
                start = Offset(rect.left, rect.center.y),
                end = Offset(rect.right, rect.center.y),
                strokeWidth = 1.dp.toPx()
            )
        }

        val docW = docWidth.toFloat().coerceAtLeast(1f)
        val docScale = rect.width / docW
        val renderScale = (docW / 960f).coerceAtLeast(0.05f)
        val boxCy = cy + drawState.baselineShiftPx * renderScale * docScale

        // Single authoritative live render via shared TextRenderer (Translate * Rotate * Scale)
        // In idle post-commit transform selection mode, skip glyph drawing to prevent duplication with renderedPreview.
        var measuredW = 0f
        var measuredH = 0f
        if (effectiveDrawText) {
            drawIntoCanvas { canvas ->
                val m = TextRenderer.drawTextBox(
                    canvas = canvas.nativeCanvas,
                    state = drawState,
                    centerX = cx,
                    centerY = cy,
                    refWidthPx = rect.width,
                    fallbackPlaceholder = "Teks"
                )
                measuredW = m.widthPx
                measuredH = m.heightPx
            }
        } else {
            val m = TextRenderer.measure(drawState, docW, fallbackPlaceholder = "Teks")
            measuredW = m.widthPx * docScale
            measuredH = m.heightPx * docScale
        }

        // Scaled extents in the rotated local frame (keeps handle circles crisp & un-stretched!)
        val scaledW = measuredW * abs(drawState.scaleX)
        val scaledH = measuredH * abs(drawState.scaleY)
        // Compute box corners & handles
        val boxPadPx = 6.dp.toPx() + if (drawState.italic) 4.dp.toPx() else 0f
        val halfW = scaledW * 0.5f + boxPadPx
        val halfH = scaledH * 0.5f + boxPadPx
        val widthGap = 24.dp.toPx()
        val handleR = 13.dp.toPx()
        val isCompactBox = minOf(scaledW, scaledH) < 56.dp.toPx()
        val cornerR = if (isCompactBox) 4.2.dp.toPx() else 6.dp.toPx()

        withTransform({
            translate(cx, boxCy)
            rotate(degrees = drawState.rotationDeg, pivot = Offset.Zero)
        }) {
            drawRect(
                color = Color.White.copy(alpha = 0.88f),
                topLeft = Offset(-halfW, -halfH),
                size = Size(halfW * 2f, halfH * 2f),
                style = Stroke(width = 1.5.dp.toPx())
            )
            drawRect(
                color = if (snapAngle || activeHandle != TextTransformHandle.NONE) AccentIvory else AccentCoral,
                topLeft = Offset(-halfW, -halfH),
                size = Size(halfW * 2f, halfH * 2f),
                style = Stroke(width = 1.5.dp.toPx(), pathEffect = dashEffect)
            )

            // Center pivot marker
            drawCircle(
                color = AccentCoral.copy(alpha = 0.8f),
                radius = 2.6.dp.toPx(),
                center = Offset.Zero
            )

            // 4 corner resize handles (locked to rotated bounding box corners)
            val cornerOffsets = listOf(
                Offset(-halfW, -halfH),
                Offset(halfW, -halfH),
                Offset(halfW, halfH),
                Offset(-halfW, halfH)
            )
            cornerOffsets.forEach { corner ->
                drawCircle(color = StudioBackdrop, radius = cornerR + 1.dp.toPx(), center = corner)
                drawCircle(color = AccentIvory, radius = cornerR, center = corner)
                drawCircle(
                    color = AccentCoral,
                    radius = cornerR,
                    center = corner,
                    style = Stroke(width = 1.3.dp.toPx())
                )
            }

            // Vertical stem to top Rotate handle
            drawLine(
                color = InkPrimary.copy(alpha = 0.85f),
                start = Offset(0f, -halfH),
                end = Offset(0f, -(halfH + stemLen - handleR)),
                strokeWidth = 1.2.dp.toPx()
            )

            // Top circular Rotate handle
            val rotCenter = Offset(0f, -(halfH + stemLen))
            drawCircle(color = StudioBackdrop, radius = handleR, center = rotCenter)
            drawCircle(
                color = if (snapAngle || activeHandle == TextTransformHandle.ROTATE) AccentCoral else AccentIvory.copy(alpha = 0.92f),
                radius = handleR,
                center = rotCenter,
                style = Stroke(width = 1.3.dp.toPx())
            )
            drawHandleIcon(rotateIcon, rotCenter, 18.dp.toPx())

            // Tombol geser di bawah kotak
            val moveCenter = Offset(0f, halfH + stemLen)
            drawLine(
                color = InkPrimary.copy(alpha = 0.85f),
                start = Offset(0f, halfH),
                end = Offset(0f, halfH + stemLen - handleR),
                strokeWidth = 1.2.dp.toPx()
            )
            drawCircle(color = StudioBackdrop, radius = handleR, center = moveCenter)
            drawCircle(
                color = if (activeHandle == TextTransformHandle.MOVE) AccentCoral else AccentIvory.copy(alpha = 0.92f),
                radius = handleR,
                center = moveCenter,
                style = Stroke(width = 1.3.dp.toPx())
            )
            drawHandleIcon(moveIcon, moveCenter, 18.dp.toPx())

            // Right circular Width Resize (<->) handle
            val resCenter = Offset(halfW + widthGap, 0f)
            drawCircle(color = StudioBackdrop, radius = handleR * 0.92f, center = resCenter)
            drawCircle(
                color = if (activeHandle == TextTransformHandle.RESIZE_WIDTH) AccentCoral else AccentIvory.copy(alpha = 0.92f),
                radius = handleR * 0.92f,
                center = resCenter,
                style = Stroke(width = 1.2.dp.toPx())
            )
            val ah = 5.5.dp.toPx()
            drawLine(AccentIvory, Offset(resCenter.x - ah, resCenter.y), Offset(resCenter.x + ah, resCenter.y), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x - ah, resCenter.y), Offset(resCenter.x - ah + 2.8.dp.toPx(), resCenter.y - 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x - ah, resCenter.y), Offset(resCenter.x - ah + 2.8.dp.toPx(), resCenter.y + 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x + ah, resCenter.y), Offset(resCenter.x + ah - 2.8.dp.toPx(), resCenter.y - 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
            drawLine(AccentIvory, Offset(resCenter.x + ah, resCenter.y), Offset(resCenter.x + ah - 2.8.dp.toPx(), resCenter.y + 2.8.dp.toPx()), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
        }

        // Crisp live angle/scale badge while dragging ROTATE or corner resize handles
        if (activeHandle == TextTransformHandle.ROTATE ||
            activeHandle == TextTransformHandle.CORNER_TL ||
            activeHandle == TextTransformHandle.CORNER_TR ||
            activeHandle == TextTransformHandle.CORNER_BR ||
            activeHandle == TextTransformHandle.CORNER_BL
        ) {
            val badgeText = if (activeHandle == TextTransformHandle.ROTATE) {
                "${drawState.rotationDeg.roundToInt()}°"
            } else {
                String.format("%.0f%%", abs(drawState.scaleX) * 100f)
            }
            drawIntoCanvas { canvas ->
                badgeTxtPaint.color = if (snapAngle) android.graphics.Color.rgb(255, 130, 110) else android.graphics.Color.WHITE
                badgeTxtPaint.textSize = 11.5.dp.toPx()
                val tw = badgeTxtPaint.measureText(badgeText)
                val padX = 8.dp.toPx()
                val bh = 22.dp.toPx()
                val bx = cx
                val by = (boxCy - halfH - stemLen - 26.dp.toPx()).coerceAtLeast(bh)
                badgeRect.set(bx - tw * 0.5f - padX, by - bh * 0.5f, bx + tw * 0.5f + padX, by + bh * 0.5f)
                canvas.nativeCanvas.drawRoundRect(badgeRect, bh * 0.5f, bh * 0.5f, badgeBgPaint)
                canvas.nativeCanvas.drawText(badgeText, bx, by + badgeTxtPaint.textSize * 0.35f, badgeTxtPaint)
            }
        }
        }
    }
}

private fun DrawScope.drawHandleIcon(icon: VectorPainter, center: Offset, sizePx: Float) {
    translate(center.x - sizePx / 2f, center.y - sizePx / 2f) {
        with(icon) { draw(Size(sizePx, sizePx), colorFilter = ColorFilter.tint(AccentIvory)) }
    }
}

private fun forwardToCanvas(event: PointerEvent, controller: CanvasGestureController?) {
    if (event.changes.count { it.pressed } < 2) return
    val centroid = event.calculateCentroid()
    if (centroid != Offset.Unspecified) {
        controller?.onTransform?.invoke(centroid, event.calculatePan(), event.calculateZoom(), event.calculateRotation())
    }
    event.changes.forEach { it.consume() }
}

/**
 * Floating ibisPaint-style "Tambah Teks" tooltip bubble pinned to the tapped document point.
 * Stays accurately positioned across pan, zoom, and canvas rotation while clamping inside the viewport.
 */
@Composable
fun AddTextPromptPill(
    normX: Float,
    normY: Float,
    docWidth: Int,
    docHeight: Int,
    zoom: Float,
    panOffset: Offset,
    viewportTransform: CanvasViewportTransform,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var vpSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { vpSize = it }
    ) {
        if (vpSize.width > 0 && vpSize.height > 0) {
            val rect = if (viewportTransform.isValid &&
                abs(viewportTransform.viewportWidthPx - vpSize.width) < 2f &&
                abs(viewportTransform.viewportHeightPx - vpSize.height) < 2f
            ) {
                Rect(
                    viewportTransform.docLeft,
                    viewportTransform.docTop,
                    viewportTransform.docLeft + viewportTransform.docWidthPx,
                    viewportTransform.docTop + viewportTransform.docHeightPx
                )
            } else {
                val pad = with(density) { 18.dp.toPx() }
                val availW = (vpSize.width - pad * 2f).coerceAtLeast(1f)
                val availH = (vpSize.height - pad * 2f).coerceAtLeast(1f)
                val fitScale = minOf(
                    availW / docWidth.toFloat().coerceAtLeast(1f),
                    availH / docHeight.toFloat().coerceAtLeast(1f)
                )
                val drawW = docWidth * fitScale * zoom
                val drawH = docHeight * fitScale * zoom
                val left = (vpSize.width - drawW) * 0.5f + panOffset.x
                val top = (vpSize.height - drawH) * 0.5f + panOffset.y
                Rect(left, top, left + drawW, top + drawH)
            }

            val rawX = rect.left + normX * rect.width
            val rawY = rect.top + normY * rect.height
            val (anchorX, anchorY) = if (abs(viewportTransform.rotationDeg) > 0.02f) {
                SelectionEngine.rotatePoint(rawX, rawY, rect.center.x, rect.center.y, viewportTransform.rotationDeg)
            } else {
                rawX to rawY
            }

            val estW = if (pillSize.width > 0) pillSize.width else with(density) { 132.dp.roundToPx() }
            val estH = if (pillSize.height > 0) pillSize.height else with(density) { 52.dp.roundToPx() }
            val margin = with(density) { 10.dp.roundToPx() }
            val minTop = with(density) { 64.dp.roundToPx() }
            val px = (anchorX - estW * 0.5f).roundToInt()
                .coerceIn(margin, (vpSize.width - estW - margin).coerceAtLeast(margin))
            val aboveY = (anchorY - estH - with(density) { 8.dp.roundToPx() }).roundToInt()
            val belowY = (anchorY + with(density) { 12.dp.roundToPx() }).roundToInt()
            val py = if (aboveY < minTop) {
                belowY.coerceAtMost((vpSize.height - estH - with(density) { 72.dp.roundToPx() }).coerceAtLeast(minTop))
            } else aboveY

            val showCaretBelow = py < anchorY

            Column(
                modifier = Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(px, py) }
                    .onSizeChanged { pillSize = it },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!showCaretBelow) {
                    Canvas(modifier = Modifier.size(width = 14.dp, height = 7.dp)) {
                        val p = Path().apply {
                            moveTo(size.width * 0.5f, 0f)
                            lineTo(size.width, size.height)
                            lineTo(0f, size.height)
                            close()
                        }
                        drawPath(p, color = StudioCard)
                    }
                }
                Surface(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(12.dp),
                    color = StudioCard.copy(alpha = 0.96f),
                    border = BorderStroke(1.dp, AccentCoral.copy(alpha = 0.72f)),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("add_text_prompt_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.TextFields,
                            contentDescription = "Tambah Teks",
                            tint = AccentCoral,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Tambah Teks",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkPrimary
                        )
                    }
                }
                if (showCaretBelow) {
                    Canvas(modifier = Modifier.size(width = 14.dp, height = 7.dp)) {
                        val p = Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width, 0f)
                            lineTo(size.width * 0.5f, size.height)
                            close()
                        }
                        drawPath(p, color = StudioCard)
                    }
                }
            }
        }
    }
}

/**
 * Floating "Teks" editor sheet providing full non-destructive controls:
 * Text/Weight/Align, Size/Scale/Aspect-Lock, Style (B/I/U/S/Outline/Shadow/Opacity),
 * Background (Color/Opacity/Padding/Corner/Border), Spacing (Letter/Line/Paragraph), and Order/Rotation.
 */
@Composable
fun TextEditorPanel(
    state: TextBoxState,
    customFonts: List<CustomFontRecord>,
    canMoveOrder: Boolean,
    onUpdate: ((TextBoxState) -> TextBoxState) -> Unit,
    onInstallFont: () -> Unit,
    onDeleteFont: (CustomFontRecord) -> Unit,
    onMoveLayerOrder: (Int) -> Unit,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    googleFontResults: List<GoogleFontResult> = emptyList(),
    googleFontSearching: Boolean = false,
    googleFontInstallingFamily: String? = null,
    googleFontError: String? = null,
    onSearchGoogleFonts: (String) -> Unit = {},
    onInstallGoogleFont: (String) -> Unit = {},
    fontFinderResults: List<FinderFamily> = emptyList(),
    fontFinderSearching: Boolean = false,
    fontFinderInstallingId: Long? = null,
    fontFinderError: String? = null,
    onSearchFontFinder: (String) -> Unit = {},
    onInstallFontFinder: (FinderFamily) -> Unit = {},
    openFontResults: List<OpenFontResult> = emptyList(),
    openFontSearching: Boolean = false,
    openFontInstallingKey: String? = null,
    openFontError: String? = null,
    onSearchOpenFonts: (String) -> Unit = {},
    onInstallOpenFont: (OpenFontResult) -> Unit = {},
    textManagement: TextManagementState = TextManagementRepository.defaultState(),
    tmCallbacks: TextManagementCallbacks = TextManagementCallbacks(),
    modifier: Modifier = Modifier,
    savedPaletteColors: List<Int> = emptyList(),
    recentColors: List<Int> = emptyList(),
    onSaveColor: (Int) -> Unit = {}
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val focusRequester = remember { FocusRequester() }
    var fontDialogOpen by remember { mutableStateOf(false) }
    var customBodyHeightDp by remember { mutableFloatStateOf(168f) }
    // Keeps the text selection so Character panel color changes can target a span.
    var editorValue by remember { mutableStateOf(TextFieldValue(state.text)) }
    LaunchedEffect(state.id, state.text) {
        if (editorValue.text != state.text) editorValue = TextFieldValue(state.text)
    }

    val isManagementTab = state.activeTab in setOf(
        TextPanelTab.FULL_TEXT,
        TextPanelTab.QUEUE,
        TextPanelTab.TEXT_STYLES,
        TextPanelTab.SETTINGS
    )
    val effectiveMaxHeight = when {
        textManagement.panelExpanded -> maxOf(customBodyHeightDp, 300f).coerceIn(220f, 380f)
        isManagementTab -> maxOf(customBodyHeightDp, 224f).coerceIn(180f, 380f)
        else -> customBodyHeightDp.coerceIn(148f, 360f)
    }

    LaunchedEffect(state.id) {
        if (state.activeTab == TextPanelTab.TEXT) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    val colorEnv = TextColorPickerEnv(savedPaletteColors, recentColors, onSaveColor)
    CompositionLocalProvider(LocalTextColorPicker provides colorEnv) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(StudioSheet)
            .border(1.dp, StudioDivider, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .testTag("text_editor_panel")
    ) {
        // Resizable top grip handle (drag vertically or tap to expand/collapse)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .clickable {
                    tmCallbacks.onTogglePanelExpanded()
                    customBodyHeightDp = if (!textManagement.panelExpanded) 300f else 168f
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        val deltaDp = with(density) { dragAmount.toDp().value }
                        val next = (customBodyHeightDp - deltaDp).coerceIn(148f, 380f)
                        customBodyHeightDp = next
                        if (next >= 285f && !textManagement.panelExpanded) {
                            tmCallbacks.onSetPanelExpanded(true)
                        } else if (next < 210f && textManagement.panelExpanded) {
                            tmCallbacks.onSetPanelExpanded(false)
                        }
                    }
                }
                .testTag("text_panel_resize_handle"),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(36.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(InkMuted.copy(alpha = 0.55f))
            )
        }

        // Header row: "Teks" left + prefix/warp badge, Cancel × and Apply ✓ right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (state.editingLayerId != null) "Edit Teks" else "Teks Baru",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!state.detectedPrefixLabel.isNullOrBlank()) {
                        Text(
                            text = state.detectedPrefixLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = AccentCoral,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(AccentCoralSoft)
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    if (state.allCaps) {
                        Text(
                            text = "TT",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = AccentIvory,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(StudioCard)
                                .border(1.dp, StudioDivider, RoundedCornerShape(4.dp))
                                .padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }
                if (state.warpStyle != TextWarpStyle.NONE) {
                    Text(
                        text = state.warpStyle.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = AccentCoral,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onCancel()
                },
                modifier = Modifier.testTag("text_cancel_button")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Batal", tint = InkSecondary, modifier = Modifier.size(20.dp))
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onCommit()
                },
                modifier = Modifier.testTag("text_commit_button")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = "Terapkan teks", tint = AccentIvory, modifier = Modifier.size(22.dp))
            }
        }

        // Compact TypeR Quick Queue Strip (visible when script has queueable lines)
        if (textManagement.totalQueueCount > 0) {
            val activeLine = textManagement.activeLine
            val activePfx = activeLine?.matchedPrefixId?.let { pid ->
                textManagement.prefixes.firstOrNull { it.id == pid }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBackdrop)
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(if (activePfx != null) Color(activePfx.colorArgb) else InkMuted)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${textManagement.processedQueueCount}/${textManagement.totalQueueCount}",
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = AccentIvory
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = activeLine?.cleanText?.ifBlank { activeLine.rawText } ?: "Antrean selesai",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onUpdate { it.copy(activeTab = TextPanelTab.QUEUE) } }
                )
                IconButton(
                    onClick = tmCallbacks.onQueuePrev,
                    modifier = Modifier.testTag("quick_queue_prev")
                ) {
                    Icon(Icons.Rounded.NavigateBefore, contentDescription = "Baris sebelumnya", tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = tmCallbacks.onSmartInsertActive,
                    modifier = Modifier.testTag("quick_queue_insert")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Masukkan baris aktif", tint = AccentCoral, modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = tmCallbacks.onQueueNext,
                    modifier = Modifier.testTag("quick_queue_next")
                ) {
                    Icon(Icons.Rounded.NavigateNext, contentDescription = "Baris berikutnya", tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Active Tab Body (resizable so both compact typing & full script editing feel effortless)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = effectiveMaxHeight.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            when (state.activeTab) {
                TextPanelTab.TEXT -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val editorFontFamily = remember(
                            state.fontOption,
                            state.customFontId,
                            state.fontWeight,
                            state.bold,
                            state.italic,
                            customFonts
                        ) {
                            runCatching { FontFamily(TextRenderer.typefaceForState(state)) }
                                .getOrDefault(FontFamily.Default)
                        }
                        val editorTextAlign = when (state.align) {
                            com.example.engine.model.TextAlignMode.LEFT -> TextAlign.Start
                            com.example.engine.model.TextAlignMode.CENTER -> TextAlign.Center
                            com.example.engine.model.TextAlignMode.RIGHT -> TextAlign.End
                        }
                        val editorDecoration = when {
                            state.underline && state.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                            state.underline -> TextDecoration.Underline
                            state.strikethrough -> TextDecoration.LineThrough
                            else -> TextDecoration.None
                        }
                        val editorTextStyle = TextStyle(
                            color = Color(0xFF111214),
                            fontSize = 17.sp,
                            fontFamily = editorFontFamily,
                            textAlign = editorTextAlign,
                            letterSpacing = (state.letterSpacing.coerceIn(-0.1f, 0.8f) * 17f).sp,
                            textDecoration = editorDecoration
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp, max = 220.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFF6F6F4))
                                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            if (state.text.isEmpty()) {
                                Text(
                                    text = "Ketik teks di sini...",
                                    style = editorTextStyle.copy(
                                        color = Color(0xFF8A8E96),
                                        textDecoration = TextDecoration.None
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            BasicTextField(
                                value = editorValue,
                                onValueChange = { next ->
                                    editorValue = next
                                    if (next.text != state.text) onUpdate { it.copy(text = next.text) }
                                },
                                textStyle = editorTextStyle,
                                cursorBrush = SolidColor(AccentCoral),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .testTag("text_input_field")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val activeFontLabel = when {
                                state.customFontId == null && !state.customFontName.isNullOrBlank() -> "${state.customFontName}*"
                                else -> state.customFontName ?: state.fontOption.label
                            }
                            TextOptionPill(
                                label = "Fon · $activeFontLabel",
                                onClick = { fontDialogOpen = true },
                                testTag = "text_font_pill",
                                modifier = Modifier.weight(1.2f)
                            )
                            TextOptionPill(
                                label = state.align.label,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { it.copy(align = it.align.next()) }
                                },
                                testTag = "text_align_pill",
                                modifier = Modifier.weight(0.95f)
                            )
                            TextOptionPill(
                                label = state.orientation.label,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { it.copy(orientation = it.orientation.toggle()) }
                                },
                                testTag = "text_orientation_pill",
                                modifier = Modifier.weight(0.95f)
                            )
                        }

                        // Weight selector row
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Bobot", style = MaterialTheme.typography.labelSmall, color = InkMuted, modifier = Modifier.padding(end = 2.dp))
                            listOf(400 to "Reg", 500 to "Med", 600 to "Semi", 700 to "Bold", 900 to "Black").forEach { (w, lbl) ->
                                val selected = state.fontWeight == w
                                TextToggleChip(
                                    label = lbl,
                                    selected = selected,
                                    onClick = { onUpdate { it.copy(fontWeight = w, bold = w >= 700) } },
                                    tag = "text_weight_$w"
                                )
                            }
                        }
                    }
                }

                TextPanelTab.SIZE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            CharacterField("tT", "Ukuran", state.fontSizePx, 16f..220f, listOf(18f, 24f, 32f, 40f, 48f, 56f, 64f, 72f, 96f, 128f, 180f),
                                { v -> onUpdate { it.copy(fontSizePx = v) } }, Modifier.weight(1f), suffix = " px")
                            CharacterField("↔", "Lebar box", state.boxWidthNorm * 100f, 14f..96f, listOf(25f, 35f, 46f, 60f, 75f, 96f),
                                { v -> onUpdate { it.copy(boxWidthNorm = v / 100f, boxWidthManual = true) } }, Modifier.weight(1f), suffix = "%")
                        }
                        CharacterField("↕", "Tinggi minimum", state.boxHeightNorm * 100f, 0f..75f, listOf(0f, 10f, 20f, 30f, 50f, 75f),
                            { v -> onUpdate { it.copy(boxHeightNorm = v / 100f) } }, suffix = "%", zeroLabel = "Auto")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextToggleChip(
                                label = if (state.lockAspectRatio) "Rasio Terkunci" else "Bebas (Free)",
                                selected = state.lockAspectRatio,
                                icon = if (state.lockAspectRatio) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                onClick = { onUpdate { it.copy(lockAspectRatio = !it.lockAspectRatio) } },
                                tag = "text_aspect_lock"
                            )
                            Spacer(Modifier.weight(1f))
                            TextToggleChip(
                                label = "Reset Skala",
                                selected = false,
                                onClick = { onUpdate { it.copy(scaleX = 1f, scaleY = 1f, boxHeightNorm = 0f) } },
                                tag = "text_reset_scale"
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Lebar teks",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            TextToggleChip(
                                label = "↔ Fit Otomatis",
                                selected = false,
                                onClick = {
                                    val natural = TextRenderer.measure(
                                        state.copy(boxWidthNorm = 4f, scaleX = 1f),
                                        960f,
                                        fallbackPlaceholder = "Teks"
                                    )
                                    val targetWidth = (state.boxWidthNorm * 960f -
                                        natural.paddingPx * 2f).coerceAtLeast(1f)
                                    val fittedScale = if (natural.contentWidthPx > targetWidth) {
                                        (targetWidth / natural.contentWidthPx).coerceIn(0.25f, 1f)
                                    } else {
                                        1f
                                    }
                                    onUpdate { it.copy(scaleX = minOf(it.scaleX, fittedScale)) }
                                },
                                tag = "text_auto_fit_width",
                                icon = Icons.Rounded.Waves
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val scales = listOf(50f, 75f, 90f, 100f, 110f, 125f, 150f, 200f)
                            CharacterField("T↕", "Skala vertikal", state.scaleY * 100f, 25f..400f, scales, { p ->
                                val v = p / 100f
                                onUpdate { cur ->
                                    if (cur.lockAspectRatio) {
                                        val ratio = if (cur.scaleY > 0.01f) v / cur.scaleY else 1f
                                        cur.copy(scaleY = v, scaleX = (cur.scaleX * ratio).coerceIn(0.25f, 4.0f))
                                    } else cur.copy(scaleY = v)
                                }
                            }, Modifier.weight(1f), suffix = "%")
                            CharacterField("T↔", "Skala horizontal", state.scaleX * 100f, 25f..400f, scales,
                                { v -> onUpdate { it.copy(scaleX = v / 100f) } }, Modifier.weight(1f), suffix = "%")
                        }
                    }
                }

                TextPanelTab.STYLE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CharacterPanel(
                            values = state.toCharacter(),
                            fontName = state.customFontName ?: state.fontOption.label,
                            onFontClick = { fontDialogOpen = true },
                            onChange = { change -> onUpdate { it.withCharacter(change(it.toCharacter())) } },
                            scaleRange = 0.25f..4f,
                            textOpacity = state.opacity,
                            onTextOpacityChange = { v -> onUpdate { it.copy(opacity = v) } },
                            onTextColorSelected = { c ->
                                val sel = editorValue.selection
                                if (sel.start != sel.end && sel.start >= 0 && sel.end >= 0) {
                                    val s = minOf(sel.start, sel.end)
                                    val e = maxOf(sel.start, sel.end)
                                    onUpdate { TextSpanOps.applyRangeColor(it, s, e, color = c) }
                                    true
                                } else false
                            },
                            onStrokeColorSelected = { c ->
                                val sel = editorValue.selection
                                if (sel.start != sel.end && sel.start >= 0 && sel.end >= 0) {
                                    val s = minOf(sel.start, sel.end)
                                    val e = maxOf(sel.start, sel.end)
                                    onUpdate {
                                        TextSpanOps.applyRangeColor(it, s, e, strokeColor = c).let { next ->
                                            if (next.strokeWidthPx <= 0.2f) next.copy(strokeWidthPx = 4f) else next
                                        }
                                    }
                                    true
                                } else false
                            }
                        )
                        HorizontalDivider(color = StudioDivider)
                        CharacterField("◐", "Opasitas", state.opacity * 100f, 5f..100f, listOf(10f, 25f, 50f, 75f, 90f, 100f),
                            { v -> onUpdate { it.copy(opacity = v / 100f) } }, suffix = "%")
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Bayangan", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.weight(1f))
                            Switch(checked = state.shadowEnabled, onCheckedChange = { v -> onUpdate { it.copy(shadowEnabled = v) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory))
                        }
                        if (state.shadowEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                CharacterField("◌", "Blur", state.shadowBlurPx, 0f..28f, listOf(0f, 4f, 8f, 12f, 20f, 28f),
                                    { v -> onUpdate { it.copy(shadowBlurPx = v) } }, Modifier.weight(1f), suffix = " px")
                                CharacterField("X", "Offset X", state.shadowOffsetX, -20f..20f, listOf(-10f, -4f, 0f, 4f, 10f),
                                    { v -> onUpdate { it.copy(shadowOffsetX = v) } }, Modifier.weight(1f), suffix = " px")
                                CharacterField("Y", "Offset Y", state.shadowOffsetY, -20f..20f, listOf(-10f, -5f, 0f, 5f, 10f),
                                    { v -> onUpdate { it.copy(shadowOffsetY = v) } }, Modifier.weight(1f), suffix = " px")
                            }
                            Text("Warna bayangan", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                            SwatchStrip(state.shadowColor) { c -> onUpdate { it.copy(shadowColor = (0x99 shl 24) or (c and 0x00FFFFFF)) } }
                        }
                    }
                }

                TextPanelTab.WARP -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Gaya Warp · ${state.warpStyle.label}",
                                style = MaterialTheme.typography.labelMedium,
                                color = InkPrimary
                            )
                            if (state.warpStyle != TextWarpStyle.NONE) {
                                TextToggleChip(
                                    label = "Reset",
                                    selected = false,
                                    onClick = {
                                        onUpdate {
                                            it.copy(
                                                warpStyle = TextWarpStyle.NONE,
                                                warpBend = 0.45f,
                                                warpHorizontalDistort = 0f,
                                                warpVerticalDistort = 0f
                                            )
                                        }
                                    },
                                    tag = "text_warp_reset"
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TextWarpStyle.entries.forEach { ws ->
                                val selected = state.warpStyle == ws
                                Column(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .width(68.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) AccentCoral.copy(alpha = 0.16f) else StudioCard)
                                        .border(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) AccentCoral else StudioDivider,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onUpdate { cur ->
                                                cur.copy(
                                                    warpStyle = ws,
                                                    warpBend = if (ws != TextWarpStyle.NONE && abs(cur.warpBend) < 0.05f) 0.45f else cur.warpBend
                                                )
                                            }
                                        }
                                        .padding(horizontal = 4.dp, vertical = 6.dp)
                                        .testTag("text_warp_${ws.name.lowercase()}"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    WarpMiniPreviewIcon(
                                        style = ws,
                                        tint = if (selected) AccentCoral else AccentIvory
                                    )
                                    Text(
                                        text = ws.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                        color = if (selected) InkPrimary else InkSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }

                        if (state.warpStyle != TextWarpStyle.NONE) {
                            TextSliderRow(
                                label = "Lengkungan",
                                value = state.warpBend,
                                range = -1f..1f,
                                readout = "${if (state.warpBend > 0.005f) "+" else ""}${(state.warpBend * 100).roundToInt()}%"
                            ) { v ->
                                onUpdate { it.copy(warpBend = v) }
                            }
                            TextSliderRow(
                                label = "Distorsi H",
                                value = state.warpHorizontalDistort,
                                range = -1f..1f,
                                readout = "${if (state.warpHorizontalDistort > 0.005f) "+" else ""}${(state.warpHorizontalDistort * 100).roundToInt()}%"
                            ) { v ->
                                onUpdate { it.copy(warpHorizontalDistort = v) }
                            }
                            TextSliderRow(
                                label = "Distorsi V",
                                value = state.warpVerticalDistort,
                                range = -1f..1f,
                                readout = "${if (state.warpVerticalDistort > 0.005f) "+" else ""}${(state.warpVerticalDistort * 100).roundToInt()}%"
                            ) { v ->
                                onUpdate { it.copy(warpVerticalDistort = v) }
                            }
                        } else {
                            Text(
                                text = "Pilih gaya lengkungan untuk membentuk teks seperti Busur, Gelombang, atau Mata Ikan.",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    }
                }

                TextPanelTab.BACKGROUND -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Latar Belakang", style = MaterialTheme.typography.labelMedium, color = InkPrimary, modifier = Modifier.weight(1f))
                            TextOptionPill(
                                label = "Balon Komik",
                                onClick = {
                                    onUpdate {
                                        it.copy(
                                            bgEnabled = true,
                                            bgColor = 0xFFFFFFFF.toInt(),
                                            bgAlpha = 1f,
                                            bgCornerRadiusPx = 40f,
                                            bgPaddingPx = 28f,
                                            bgBorderWidthPx = 4f,
                                            bgBorderColor = 0xFF111214.toInt(),
                                            textColor = 0xFF111214.toInt()
                                        )
                                    }
                                },
                                testTag = "text_comic_bubble_preset"
                            )
                            Switch(
                                checked = state.bgEnabled,
                                onCheckedChange = { on -> onUpdate { it.copy(bgEnabled = on) } },
                                colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
                            )
                        }
                        if (state.bgEnabled) {
                            SwatchStrip(state.bgColor) { c -> onUpdate { it.copy(bgColor = c) } }
                            TextSliderRow("Opasitas", state.bgAlpha, 0.05f..1f, "${(state.bgAlpha * 100).roundToInt()}%") { v ->
                                onUpdate { it.copy(bgAlpha = v) }
                            }
                            TextSliderRow("Padding", state.bgPaddingPx, 4f..64f, "${state.bgPaddingPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(bgPaddingPx = v) }
                            }
                            TextSliderRow("Sudut", state.bgCornerRadiusPx, 0f..90f, "${state.bgCornerRadiusPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(bgCornerRadiusPx = v) }
                            }
                            TextSliderRow("Tepi", state.bgBorderWidthPx, 0f..14f, "${state.bgBorderWidthPx.roundToInt()} px") { v ->
                                onUpdate { it.copy(bgBorderWidthPx = v) }
                            }
                        }
                    }
                }

                TextPanelTab.SPACING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            CharacterField("VA", "Jarak huruf", state.letterSpacing * 1000f, -50f..600f, listOf(-50f, -25f, 0f, 25f, 50f, 100f, 200f, 400f),
                                { v -> onUpdate { it.copy(letterSpacing = v / 1000f) } }, Modifier.weight(1f), step = 5f)
                            CharacterField("A↕", "Jarak baris", state.lineHeightMul * 100f, 80f..220f, listOf(90f, 100f, 115f, 125f, 150f, 175f, 200f),
                                { v -> onUpdate { it.copy(lineHeightMul = v / 100f) } }, Modifier.weight(1f), suffix = "%")
                        }
                        CharacterField("¶↕", "Jarak paragraf", state.paragraphSpacingPx, 0f..80f, listOf(0f, 4f, 8f, 16f, 24f, 40f),
                            { v -> onUpdate { it.copy(paragraphSpacingPx = v) } }, suffix = " px")
                    }
                }

                TextPanelTab.ORDER -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextSliderRow("Rotasi", state.rotationDeg, -180f..180f, "${state.rotationDeg.roundToInt()}°") { v ->
                            onUpdate { it.copy(rotationDeg = TextTransformMatrix.normalizeAngle(v)) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(-90f to "-90°", 0f to "0°", 45f to "45°", 90f to "90°").forEach { (ang, lbl) ->
                                TextToggleChip(
                                    label = lbl,
                                    selected = abs(state.rotationDeg - ang) < 1f,
                                    onClick = { onUpdate { it.copy(rotationDeg = ang) } },
                                    tag = "text_rot_${ang.toInt()}"
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextOptionPill("Tampil", onClick = { onUpdate { it.copy(visible = !it.visible) } }, testTag = "text_vis_toggle", modifier = Modifier.weight(1f))
                            TextOptionPill("Naik", onClick = { onMoveLayerOrder(1) }, enabled = canMoveOrder, testTag = "text_order_up", modifier = Modifier.weight(1f))
                            TextOptionPill("Turun", onClick = { onMoveLayerOrder(-1) }, enabled = canMoveOrder, testTag = "text_order_down", modifier = Modifier.weight(1f))
                        }
                    }
                }

                TextPanelTab.FULL_TEXT -> {
                    FullTextScriptTab(tm = textManagement, callbacks = tmCallbacks)
                }

                TextPanelTab.QUEUE, TextPanelTab.SCRIPT -> {
                    ScriptQueueTab(tm = textManagement, callbacks = tmCallbacks)
                }

                TextPanelTab.TEXT_STYLES, TextPanelTab.PREFIX -> {
                    TextStyleHubTab(tm = textManagement, activeText = state, callbacks = tmCallbacks)
                }

                TextPanelTab.SETTINGS -> {
                    TextScriptSettingsTab(tm = textManagement, callbacks = tmCallbacks)
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Bottom scrollable icon + label tab strip (classic text tools + TypeR script management menus)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioBackdrop)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextTabItem(Icons.Rounded.Title, "Teks", state.activeTab == TextPanelTab.TEXT) {
                onUpdate { it.copy(activeTab = TextPanelTab.TEXT) }
            }
            TextTabItem(Icons.Rounded.Description, "Teks Lengkap", state.activeTab == TextPanelTab.FULL_TEXT) {
                onUpdate { it.copy(activeTab = TextPanelTab.FULL_TEXT) }
            }
            TextTabItem(Icons.Rounded.FormatSize, "Ukuran", state.activeTab == TextPanelTab.SIZE) {
                onUpdate { it.copy(activeTab = TextPanelTab.SIZE) }
            }
            TextTabItem(Icons.Rounded.BorderColor, "Karakter", state.activeTab == TextPanelTab.STYLE) {
                onUpdate { it.copy(activeTab = TextPanelTab.STYLE) }
            }
            TextTabItem(Icons.Rounded.FormatListBulleted, "Antrean Naskah", state.activeTab == TextPanelTab.QUEUE || state.activeTab == TextPanelTab.SCRIPT) {
                onUpdate { it.copy(activeTab = TextPanelTab.QUEUE) }
            }
            TextTabItem(Icons.Rounded.Style, "Gaya Teks", state.activeTab == TextPanelTab.TEXT_STYLES || state.activeTab == TextPanelTab.PREFIX) {
                onUpdate { it.copy(activeTab = TextPanelTab.TEXT_STYLES) }
            }
            TextTabItem(Icons.Rounded.Settings, "Pengaturan", state.activeTab == TextPanelTab.SETTINGS) {
                onUpdate { it.copy(activeTab = TextPanelTab.SETTINGS) }
            }
            TextTabItem(Icons.Rounded.Waves, "Warp", state.activeTab == TextPanelTab.WARP || state.warpStyle != TextWarpStyle.NONE) {
                onUpdate { it.copy(activeTab = TextPanelTab.WARP) }
            }
            TextTabItem(Icons.Rounded.SpaceBar, "Jarak Spasi", state.activeTab == TextPanelTab.SPACING) {
                onUpdate { it.copy(activeTab = TextPanelTab.SPACING) }
            }
            TextTabItem(Icons.Rounded.ArrowUpward, "Urut", state.activeTab == TextPanelTab.ORDER) {
                onUpdate { it.copy(activeTab = TextPanelTab.ORDER) }
            }
        }
    }

    if (fontDialogOpen) {
        FontPickerDialog(
            selectedBuiltIn = state.fontOption,
            selectedCustomFontId = state.customFontId,
            customFonts = customFonts,
            googleResults = googleFontResults,
            googleSearching = googleFontSearching,
            googleInstallingFamily = googleFontInstallingFamily,
            googleError = googleFontError,
            onSearchGoogle = onSearchGoogleFonts,
            onInstallGoogleFont = onInstallGoogleFont,
            finderResults = fontFinderResults,
            finderSearching = fontFinderSearching,
            finderInstallingId = fontFinderInstallingId,
            finderError = fontFinderError,
            onSearchFinder = onSearchFontFinder,
            onInstallFinder = onInstallFontFinder,
            openResults = openFontResults,
            openSearching = openFontSearching,
            openInstallingKey = openFontInstallingKey,
            openError = openFontError,
            onSearchOpen = onSearchOpenFonts,
            onInstallOpen = onInstallOpenFont,
            missingFontName = state.customFontName.takeIf { state.customFontId == null },
            onSelectBuiltIn = { opt ->
                fontDialogOpen = false
                onUpdate { it.copy(fontOption = opt, customFontId = null, customFontName = null) }
            },
            onSelectCustom = { rec ->
                fontDialogOpen = false
                onUpdate { it.copy(customFontId = rec.id, customFontName = rec.name) }
            },
            onDeleteCustom = { rec ->
                onDeleteFont(rec)
                if (state.customFontId == rec.id) {
                    onUpdate { it.copy(customFontId = null, customFontName = null) }
                }
            },
            onInstallFromDevice = onInstallFont,
            onDismiss = { fontDialogOpen = false }
        )
    }
    }
}

@Composable
private fun TextSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onValueChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            modifier = Modifier.width(66.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = AccentIvory,
                activeTrackColor = AccentIvory,
                inactiveTrackColor = StudioDivider
            ),
            modifier = Modifier.weight(1f).height(28.dp)
        )
        Text(
            text = readout,
            style = NumericReadoutStyle.copy(fontSize = 10.sp),
            color = InkPrimary,
            modifier = Modifier.width(46.dp),
            maxLines = 1
        )
    }
}

@Composable
private fun TextToggleChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) AccentIvory else StudioBackdrop)
            .border(1.dp, if (selected) AccentIvory else StudioDivider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) StudioBackdrop else InkSecondary, modifier = Modifier.size(14.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) StudioBackdrop else InkPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun TextOptionPill(
    label: String,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(50))
            .background(if (enabled) StudioBackdrop else StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(50))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = if (enabled) InkPrimary else InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TextTabItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .height(54.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) AccentCoral else InkPrimary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = if (selected) AccentCoral else InkSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun SwatchStrip(
    selectedColor: Int,
    onSelect: (Int) -> Unit
) {
    var showCustomColor by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        (TextSwatchPalette + listOf(0xFFEF4444.toInt(), 0xFFFF7A00.toInt(), 0xFFFFD166.toInt(), 0xFF22C55E.toInt(), 0xFF14B8A6.toInt(), 0xFF38BDF8.toInt(), 0xFF6366F1.toInt(), 0xFFA855F7.toInt(), 0xFFEC4899.toInt())).distinct().forEach { argb ->
            val selected = (argb and 0x00FFFFFF) == (selectedColor and 0x00FFFFFF)
            Box(Modifier.size(38.dp).clip(CircleShape).clickable { onSelect(argb) }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(27.dp).clip(CircleShape).background(Color(argb))
                    .border(if (selected) 2.dp else 1.dp, if (selected) AccentCoral else StudioDivider, CircleShape))
            }
        }
        Surface(Modifier.size(36.dp).clickable { showCustomColor = true }, shape = CircleShape, color = StudioCard, border = BorderStroke(1.dp, AccentCoral)) {
            Box(contentAlignment = Alignment.Center) { Text("+", color = AccentIvory, style = MaterialTheme.typography.titleMedium) }
        }
    }
    if (showCustomColor) {
        TextColorPickerDialog(
            color = selectedColor,
            onColorChange = onSelect,
            onDismiss = { showCustomColor = false }
        )
    }
}

@Composable
private fun WarpMiniPreviewIcon(
    style: TextWarpStyle,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier
            .width(42.dp)
            .height(22.dp)
    ) {
        val boxW = size.width * 0.68f
        val boxH = size.height * 0.42f
        val cx = size.width * 0.5f
        val cy = size.height * 0.54f
        val bend = if (style == TextWarpStyle.NONE) 0f else 0.58f
        val steps = 10

        listOf(-1f, 0f, 1f).forEach { v ->
            val path = androidx.compose.ui.graphics.Path()
            for (i in 0..steps) {
                val u = (i.toFloat() / steps) * 2f - 1f
                val (wx, wy) = TextWarpEngine.warpPoint(
                    u = u,
                    v = v,
                    widthPx = boxW,
                    heightPx = boxH,
                    style = style,
                    bendRaw = bend,
                    hDistRaw = 0f,
                    vDistRaw = 0f
                )
                val px = cx + wx
                val py = cy + wy
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(
                path = path,
                color = if (v == 0f) tint else tint.copy(alpha = 0.55f),
                style = Stroke(width = if (v == 0f) 1.8.dp.toPx() else 1.1.dp.toPx(), cap = StrokeCap.Round)
            )
        }
    }
}
