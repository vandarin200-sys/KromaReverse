package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.data.CustomFontRecord
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextPanelTab
import com.example.engine.shader.TextRenderer
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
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

private enum class TextHandleMode {
    NONE,
    MOVE,
    ROTATE,
    RESIZE_WIDTH
}

/**
 * On-canvas live Text bounding box matching the ibisPaint reference screenshot:
 * - Dashed red/white box around live wrapped text (horizontal or vertical)
 * - Top circular black Rotate handle (connected by thin vertical stem)
 * - Right circular black Width Resize handle (<->)
 * - Dragging inside the box moves the text freely with center X/Y snap guides
 */
@Composable
fun TextCanvasOverlay(
    state: TextBoxState,
    docWidth: Int,
    docHeight: Int,
    zoom: Float,
    panOffset: Offset,
    onUpdate: ((TextBoxState) -> TextBoxState) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    val latestState by rememberUpdatedState(state)
    val latestZoom by rememberUpdatedState(zoom)
    val latestPan by rememberUpdatedState(panOffset)
    val latestOnUpdate by rememberUpdatedState(onUpdate)

    var snapX by remember { mutableStateOf(false) }
    var snapY by remember { mutableStateOf(false) }
    var snapAngle by remember { mutableStateOf(false) }

    fun computeDocRect(vpW: Float, vpH: Float): Rect {
        val pad = with(density) { 16.dp.toPx() }
        val availW = (vpW - pad * 2f).coerceAtLeast(1f)
        val availH = (vpH - pad * 2f).coerceAtLeast(1f)
        val fitScale = minOf(availW / docWidth.toFloat().coerceAtLeast(1f), availH / docHeight.toFloat().coerceAtLeast(1f))
        val drawW = docWidth * fitScale * latestZoom
        val drawH = docHeight * fitScale * latestZoom
        val left = (vpW - drawW) * 0.5f + latestPan.x
        val top = (vpH - drawH) * 0.5f + latestPan.y
        return Rect(left, top, left + drawW, top + drawH)
    }

    fun snapRotation(deg: Float): Pair<Float, Boolean> {
        val norm = ((deg + 180f) % 360f + 360f) % 360f - 180f
        val targets = floatArrayOf(-180f, -135f, -90f, -45f, 0f, 45f, 90f, 135f, 180f)
        for (t in targets) {
            if (abs(norm - t) <= 4.5f) return t to true
        }
        return norm to false
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(docWidth, docHeight) {
                val handleHitRadius = with(density) { 28.dp.toPx() }
                val stemLen = with(density) { 36.dp.toPx() }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val s = latestState
                    val rect = computeDocRect(size.width.toFloat(), size.height.toFloat())
                    if (rect.width <= 1f || rect.height <= 1f) return@awaitEachGesture

                    val cx = rect.left + s.centerNormX * rect.width
                    val cy = rect.top + s.centerNormY * rect.height
                    val measured = TextRenderer.measure(s, rect.width, fallbackPlaceholder = "Teks")
                    val halfW = measured.widthPx * 0.5f
                    val halfH = measured.heightPx * 0.5f
                    val rad = s.rotationDeg * PI / 180.0
                    val cosA = cos(rad).toFloat()
                    val sinA = sin(rad).toFloat()

                    // Rotate handle at top center + stem
                    val rotLocalX = 0f
                    val rotLocalY = -(halfH + stemLen)
                    val rotScreen = Offset(
                        cx + rotLocalX * cosA - rotLocalY * sinA,
                        cy + rotLocalX * sinA + rotLocalY * cosA
                    )

                    // Width resize handle at right center
                    val sizeGap = with(density) { 22.dp.toPx() }
                    val resLocalX = halfW + sizeGap
                    val resLocalY = 0f
                    val resScreen = Offset(
                        cx + resLocalX * cosA - resLocalY * sinA,
                        cy + resLocalX * sinA + resLocalY * cosA
                    )

                    // Local coords of down pointer inside text box
                    val dx = down.position.x - cx
                    val dy = down.position.y - cy
                    val localX = dx * cosA + dy * sinA
                    val localY = -dx * sinA + dy * cosA
                    val boxPad = with(density) { 18.dp.toPx() }

                    val mode = when {
                        (down.position - rotScreen).getDistance() <= handleHitRadius -> TextHandleMode.ROTATE
                        (down.position - resScreen).getDistance() <= handleHitRadius -> TextHandleMode.RESIZE_WIDTH
                        abs(localX) <= halfW + boxPad && abs(localY) <= halfH + boxPad -> TextHandleMode.MOVE
                        else -> TextHandleMode.MOVE
                    }

                    if (mode == TextHandleMode.ROTATE || mode == TextHandleMode.RESIZE_WIDTH) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    val startAngle = Math.toDegrees(atan2((down.position.y - cy).toDouble(), (down.position.x - cx).toDouble())).toFloat()
                    val startRot = s.rotationDeg
                    val startWidthNorm = s.boxWidthNorm
                    val startCenterX = s.centerNormX
                    val startCenterY = s.centerNormY
                    val startDown = down.position

                    var lastPos = down.position
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val ch = event.changes.firstOrNull { it.pressed } ?: break
                        val curPos = ch.position
                        if ((curPos - lastPos).getDistance() < 0.4f) continue
                        lastPos = curPos
                        ch.consume()

                        when (mode) {
                            TextHandleMode.MOVE -> {
                                val delta = curPos - startDown
                                var nx = (startCenterX + delta.x / rect.width).coerceIn(0.05f, 0.95f)
                                var ny = (startCenterY + delta.y / rect.height).coerceIn(0.05f, 0.95f)
                                val hitX = abs(nx - 0.5f) < 0.02f
                                val hitY = abs(ny - 0.5f) < 0.02f
                                if (hitX) nx = 0.5f
                                if (hitY) ny = 0.5f
                                if ((hitX && !snapX) || (hitY && !snapY)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                snapX = hitX
                                snapY = hitY
                                latestOnUpdate { it.copy(centerNormX = nx, centerNormY = ny) }
                            }
                            TextHandleMode.ROTATE -> {
                                val curAngle = Math.toDegrees(atan2((curPos.y - cy).toDouble(), (curPos.x - cx).toDouble())).toFloat()
                                val raw = startRot + (curAngle - startAngle)
                                val (snapped, didSnap) = snapRotation(raw)
                                if (didSnap && !snapAngle) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                snapAngle = didSnap
                                latestOnUpdate { it.copy(rotationDeg = snapped) }
                            }
                            TextHandleMode.RESIZE_WIDTH -> {
                                val dX = curPos.x - startDown.x
                                val dY = curPos.y - startDown.y
                                val projected = dX * cosA + dY * sinA
                                val nextW = (startWidthNorm + (projected * 2f) / rect.width).coerceIn(0.14f, 0.96f)
                                latestOnUpdate { it.copy(boxWidthNorm = nextW) }
                            }
                            TextHandleMode.NONE -> Unit
                        }
                    } while (event.changes.any { it.pressed })

                    snapX = false
                    snapY = false
                    snapAngle = false
                }
            }
            .testTag("text_canvas_overlay")
    ) {
        val rect = computeDocRect(size.width, size.height)
        if (rect.width <= 1f || rect.height <= 1f) return@Canvas

        val cx = rect.left + state.centerNormX * rect.width
        val cy = rect.top + state.centerNormY * rect.height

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

        // Draw live wrapped text via shared TextRenderer
        var measuredW = 0f
        var measuredH = 0f
        drawIntoCanvas { canvas ->
            val m = TextRenderer.drawTextBox(
                canvas = canvas.nativeCanvas,
                state = state,
                centerX = cx,
                centerY = cy,
                refWidthPx = rect.width,
                fallbackPlaceholder = "Teks"
            )
            measuredW = m.widthPx
            measuredH = m.heightPx
        }

        val halfW = measuredW * 0.5f
        val halfH = measuredH * 0.5f
        val stemLen = 36.dp.toPx()
        val sizeGap = 22.dp.toPx()
        val handleR = 14.dp.toPx()

        withTransform({
            translate(cx, cy)
            rotate(state.rotationDeg)
        }) {
            // Dashed white base + coral/red dashes matching the ibisPaint screenshot
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
            drawRect(
                color = Color.White.copy(alpha = 0.85f),
                topLeft = Offset(-halfW, -halfH),
                size = androidx.compose.ui.geometry.Size(measuredW, measuredH),
                style = Stroke(width = 1.6.dp.toPx())
            )
            drawRect(
                color = if (snapAngle) AccentIvory else AccentCoral,
                topLeft = Offset(-halfW, -halfH),
                size = androidx.compose.ui.geometry.Size(measuredW, measuredH),
                style = Stroke(width = 1.6.dp.toPx(), pathEffect = dashEffect)
            )

            // Vertical stem to top Rotate handle
            drawLine(
                color = InkPrimary.copy(alpha = 0.8f),
                start = Offset(0f, -halfH),
                end = Offset(0f, -(halfH + stemLen - handleR)),
                strokeWidth = 1.2.dp.toPx()
            )

            // Top circular dark Rotate handle
            val rotCenter = Offset(0f, -(halfH + stemLen))
            drawCircle(color = StudioBackdrop, radius = handleR, center = rotCenter)
            drawCircle(
                color = if (snapAngle) AccentCoral else AccentIvory.copy(alpha = 0.9f),
                radius = handleR,
                center = rotCenter,
                style = Stroke(width = 1.2.dp.toPx())
            )
            // Circular rotate arrow glyph inside handle
            drawArc(
                color = AccentIvory,
                startAngle = 30f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(rotCenter.x - 6.dp.toPx(), rotCenter.y - 6.dp.toPx()),
                size = androidx.compose.ui.geometry.Size(12.dp.toPx(), 12.dp.toPx()),
                style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
            )
            drawLine(
                color = AccentIvory,
                start = Offset(rotCenter.x + 5.2.dp.toPx(), rotCenter.y + 3.dp.toPx()),
                end = Offset(rotCenter.x + 6.8.dp.toPx(), rotCenter.y - 0.5.dp.toPx()),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round
            )

            // Right circular dark Width Resize handle (<->)
            val resCenter = Offset(halfW + sizeGap, 0f)
            drawCircle(color = StudioBackdrop, radius = handleR * 0.92f, center = resCenter)
            drawCircle(
                color = AccentIvory.copy(alpha = 0.9f),
                radius = handleR * 0.92f,
                center = resCenter,
                style = Stroke(width = 1.2.dp.toPx())
            )
            val arrowHalf = 6.dp.toPx()
            drawLine(
                color = AccentIvory,
                start = Offset(resCenter.x - arrowHalf, resCenter.y),
                end = Offset(resCenter.x + arrowHalf, resCenter.y),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = AccentIvory,
                start = Offset(resCenter.x - arrowHalf, resCenter.y),
                end = Offset(resCenter.x - arrowHalf + 3.dp.toPx(), resCenter.y - 3.dp.toPx()),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = null
            )
            drawLine(
                color = AccentIvory,
                start = Offset(resCenter.x - arrowHalf, resCenter.y),
                end = Offset(resCenter.x - arrowHalf + 3.dp.toPx(), resCenter.y + 3.dp.toPx()),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = AccentIvory,
                start = Offset(resCenter.x + arrowHalf, resCenter.y),
                end = Offset(resCenter.x + arrowHalf - 3.dp.toPx(), resCenter.y - 3.dp.toPx()),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = AccentIvory,
                start = Offset(resCenter.x + arrowHalf, resCenter.y),
                end = Offset(resCenter.x + arrowHalf - 3.dp.toPx(), resCenter.y + 3.dp.toPx()),
                strokeWidth = 1.7.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Floating "Teks" editor sheet matching the user's ibisPaint screenshot, adapted to KromaReverse's
 * calm darkroom/atelier surface hierarchy with crisp borders and zero ads.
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
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    var fontDialogOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.editingLayerId) {
        if (state.activeTab == TextPanelTab.TEXT) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(StudioSheet)
            .border(1.dp, StudioDivider, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .testTag("text_editor_panel")
    ) {
        // Header row: "Teks" left, Cancel × and Apply ✓ right (48dp touch targets)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Teks",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = InkPrimary,
                modifier = Modifier.weight(1f)
            )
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

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Active Tab Body
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            when (state.activeTab) {
                TextPanelTab.TEXT -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        // Crisp white multiline input box (high legibility just like screenshot)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(104.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFFF6F6F4))
                                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (state.text.isEmpty()) {
                                Text(
                                    text = "Ketik teks di sini...",
                                    style = TextStyle(color = Color(0xFF8A8E96), fontSize = 18.sp)
                                )
                            }
                            BasicTextField(
                                value = state.text,
                                onValueChange = { next -> onUpdate { it.copy(text = next) } },
                                textStyle = TextStyle(
                                    color = Color(0xFF111214),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(AccentCoral),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .focusRequester(focusRequester)
                                    .testTag("text_input_field")
                            )
                        }

                        // 3 Darkroom pill buttons directly below input: Fon | Rata Kiri/Tengah/Kanan | Horisontal/Vertikal
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val activeFontLabel = state.customFontName ?: state.fontOption.label
                            TextOptionPill(
                                label = "Fon · $activeFontLabel",
                                onClick = { fontDialogOpen = true },
                                testTag = "text_font_pill",
                                modifier = Modifier.weight(1f)
                            )
                            TextOptionPill(
                                label = state.align.label,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { it.copy(align = it.align.next()) }
                                },
                                testTag = "text_align_pill",
                                modifier = Modifier.weight(1f)
                            )
                            TextOptionPill(
                                label = state.orientation.label,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdate { it.copy(orientation = it.orientation.toggle()) }
                                },
                                testTag = "text_orientation_pill",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                TextPanelTab.SIZE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Ukuran Fon", style = MaterialTheme.typography.labelMedium, color = InkSecondary, modifier = Modifier.weight(1f))
                            Text("${state.fontSizePx.roundToInt()} px", style = NumericReadoutStyle.copy(fontSize = 12.sp), color = InkPrimary)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            IconButton(
                                onClick = { onUpdate { it.copy(fontSizePx = (it.fontSizePx - 4f).coerceIn(16f, 220f)) } }
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Perkecil teks", tint = InkPrimary)
                            }
                            Slider(
                                value = state.fontSizePx,
                                onValueChange = { v -> onUpdate { it.copy(fontSizePx = v) } },
                                valueRange = 16f..220f,
                                colors = SliderDefaults.colors(
                                    thumbColor = AccentIvory,
                                    activeTrackColor = AccentIvory,
                                    inactiveTrackColor = StudioDivider
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onUpdate { it.copy(fontSizePx = (it.fontSizePx + 4f).coerceIn(16f, 220f)) } }
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Perbesar teks", tint = InkPrimary)
                            }
                        }
                    }
                }

                TextPanelTab.STYLE -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Warna Teks", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                        SwatchStrip(
                            selectedColor = state.textColor,
                            onSelect = { c -> onUpdate { it.copy(textColor = c) } }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Garis Luar (Stroke)", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.weight(1f))
                            Text("${state.strokeWidthPx.roundToInt()} px", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary)
                        }
                        Slider(
                            value = state.strokeWidthPx,
                            onValueChange = { v -> onUpdate { it.copy(strokeWidthPx = v) } },
                            valueRange = 0f..18f,
                            colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider)
                        )
                        if (state.strokeWidthPx > 0.2f) {
                            SwatchStrip(
                                selectedColor = state.strokeColor,
                                onSelect = { c -> onUpdate { it.copy(strokeColor = c) } }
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
                            SwatchStrip(
                                selectedColor = state.bgColor,
                                onSelect = { c -> onUpdate { it.copy(bgColor = c) } }
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Sudut", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(64.dp))
                                Slider(
                                    value = state.bgCornerRadiusPx,
                                    onValueChange = { v -> onUpdate { it.copy(bgCornerRadiusPx = v) } },
                                    valueRange = 0f..90f,
                                    colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Tepi", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(64.dp))
                                Slider(
                                    value = state.bgBorderWidthPx,
                                    onValueChange = { v -> onUpdate { it.copy(bgBorderWidthPx = v) } },
                                    valueRange = 0f..14f,
                                    colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                TextPanelTab.SPACING -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Huruf", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(64.dp))
                            Slider(
                                value = state.letterSpacing,
                                onValueChange = { v -> onUpdate { it.copy(letterSpacing = v) } },
                                valueRange = -0.05f..0.6f,
                                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                                modifier = Modifier.weight(1f)
                            )
                            Text(String.format("%.2f", state.letterSpacing), style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary, modifier = Modifier.width(38.dp))
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Baris", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(64.dp))
                            Slider(
                                value = state.lineHeightMul,
                                onValueChange = { v -> onUpdate { it.copy(lineHeightMul = v) } },
                                valueRange = 0.8f..2.0f,
                                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                                modifier = Modifier.weight(1f)
                            )
                            Text(String.format("%.2f", state.lineHeightMul), style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary, modifier = Modifier.width(38.dp))
                        }
                    }
                }

                TextPanelTab.ORDER -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Rotasi", style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(56.dp))
                            Slider(
                                value = state.rotationDeg,
                                onValueChange = { v -> onUpdate { it.copy(rotationDeg = v) } },
                                valueRange = -180f..180f,
                                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
                                modifier = Modifier.weight(1f)
                            )
                            Text("${state.rotationDeg.roundToInt()}°", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary, modifier = Modifier.width(40.dp))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextOptionPill("Reset 0°", onClick = { onUpdate { it.copy(rotationDeg = 0f) } }, testTag = "text_reset_rot", modifier = Modifier.weight(1f))
                            TextOptionPill("Naik", onClick = { onMoveLayerOrder(1) }, enabled = canMoveOrder, testTag = "text_order_up", modifier = Modifier.weight(1f))
                            TextOptionPill("Turun", onClick = { onMoveLayerOrder(-1) }, enabled = canMoveOrder, testTag = "text_order_down", modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Bottom scrollable icon + label tab strip matching screenshot:
        // Teks | Ukuran | Gaya | Latar Belakang | Jarak Spasi | Urut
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
            TextTabItem(Icons.Rounded.FormatSize, "Ukuran", state.activeTab == TextPanelTab.SIZE) {
                onUpdate { it.copy(activeTab = TextPanelTab.SIZE) }
            }
            TextTabItem(Icons.Rounded.BorderColor, "Gaya", state.activeTab == TextPanelTab.STYLE) {
                onUpdate { it.copy(activeTab = TextPanelTab.STYLE) }
            }
            TextTabItem(Icons.Rounded.ViewAgenda, "Latar Belakang", state.activeTab == TextPanelTab.BACKGROUND) {
                onUpdate { it.copy(activeTab = TextPanelTab.BACKGROUND) }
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
            .height(48.dp)
            .padding(vertical = 4.dp)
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
            .height(56.dp)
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        TextSwatchPalette.forEach { argb ->
            val selected = argb == selectedColor
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(argb) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) AccentCoral else StudioDivider,
                            shape = CircleShape
                        )
                )
            }
        }
    }
}
