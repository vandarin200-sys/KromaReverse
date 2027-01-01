package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Transform
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPainter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.retouch.FreeTransformGeometry
import com.example.engine.retouch.FreeTransformSession
import com.example.engine.retouch.SelectionEngine
import com.example.engine.retouch.TPoint
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

private enum class FreeTransformTab(val label: String, val icon: ImageVector) {
    MOVE("Pindah/Skala", Icons.Rounded.OpenWith),
    PERSPECTIVE("Perspektif", Icons.Rounded.Transform),
    MESH("Jaring", Icons.Rounded.GridOn)
}

private sealed interface Grab {
    data object Move : Grab
    data object Rotate : Grab
    data object Scale : Grab
    data class Corners(val indices: List<Int>) : Grab
    data class Mesh(val index: Int) : Grab
}

/** Delapan pegangan mode perspektif: empat sudut lalu empat titik tengah sisi. */
private val PerspectiveHandles = listOf(listOf(0), listOf(1), listOf(2), listOf(3), listOf(0, 1), listOf(1, 2), listOf(2, 3), listOf(3, 0))

private fun FreeTransformGeometry.handleDoc(indices: List<Int>): TPoint {
    val points = indices.map { cornerDoc(it) }
    return TPoint(points.map { it.x }.average().toFloat(), points.map { it.y }.average().toFloat())
}

/** Titik tombol putar: di luar sisi atas, searah dari pusat kotak. */
private fun rotateKnob(top: Offset, center: Offset, distance: Float): Offset {
    val dx = top.x - center.x
    val dy = top.y - center.y
    val len = hypot(dx, dy)
    return if (len < 1f) Offset(top.x, top.y - distance) else Offset(top.x + dx / len * distance, top.y + dy / len * distance)
}

/** Overlay Transformasi: kotak isi layer dengan pegangan, dan panel tiga mode. */
@Composable
fun FreeTransformOverlay(
    session: FreeTransformSession,
    docWidth: Int,
    docHeight: Int,
    viewportTransform: CanvasViewportTransform,
    onChange: (FreeTransformGeometry) -> Unit,
    onInterpolateChange: (Boolean) -> Unit,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    canvasGestures: CanvasGestureController? = null,
    modifier: Modifier = Modifier
) {
    var tab by remember(session.layerId) { mutableStateOf(FreeTransformTab.MOVE) }
    var expanded by remember(session.layerId) { mutableStateOf(false) }
    val latestSession by rememberUpdatedState(session)
    val latestViewport by rememberUpdatedState(viewportTransform)
    val latestOnChange by rememberUpdatedState(onChange)
    val latestGestures by rememberUpdatedState(canvasGestures)
    val rotateIcon = rememberVectorPainter(Icons.Rounded.Autorenew)

    Box(modifier.fillMaxSize()) {
        if (viewportTransform.isValid) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .testTag("free_transform_overlay")
                    .pointerInput(session.layerId, tab, docWidth, docHeight) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            val vt = latestViewport
                            if (!vt.isValid || latestSession.busy) return@awaitEachGesture
                            val pivot = Offset(vt.docLeft + vt.docWidthPx / 2f, vt.docTop + vt.docHeightPx / 2f)

                            fun unrotate(p: Offset): Offset {
                                if (abs(vt.rotationDeg) <= 0.02f) return p
                                val (x, y) = SelectionEngine.rotatePoint(p.x, p.y, pivot.x, pivot.y, -vt.rotationDeg)
                                return Offset(x, y)
                            }
                            fun toDoc(p: Offset) = TPoint(
                                (p.x - vt.docLeft) / vt.docWidthPx * docWidth,
                                (p.y - vt.docTop) / vt.docHeightPx * docHeight
                            )
                            fun toScreen(p: TPoint) = Offset(
                                vt.docLeft + p.x / docWidth * vt.docWidthPx,
                                vt.docTop + p.y / docHeight * vt.docHeightPx
                            )

                            val start = latestSession.geometry
                            val downScreen = unrotate(down.position)
                            val downDoc = toDoc(downScreen)
                            val reach = 26.dp.toPx()
                            fun near(p: Offset) = hypot(p.x - downScreen.x, p.y - downScreen.y)

                            val grab: Grab = when (tab) {
                                FreeTransformTab.MOVE -> {
                                    val center = toScreen(start.map(0.5f, 0.5f))
                                    val knob = rotateKnob(toScreen(start.map(0.5f, 0f)), center, 40.dp.toPx())
                                    when {
                                        near(knob) < reach -> Grab.Rotate
                                        (0..3).any { near(toScreen(start.cornerDoc(it))) < reach } -> Grab.Scale
                                        else -> Grab.Move
                                    }
                                }
                                FreeTransformTab.PERSPECTIVE -> PerspectiveHandles
                                    .map { it to near(toScreen(start.handleDoc(it))) }
                                    .filter { it.second < reach }
                                    .minByOrNull { it.second }
                                    ?.let { Grab.Corners(it.first) } ?: Grab.Move
                                FreeTransformTab.MESH -> start.mesh.indices
                                    .map { it to near(toScreen(start.meshDoc(it))) }
                                    .filter { it.second < reach }
                                    .minByOrNull { it.second }
                                    ?.let { Grab.Mesh(it.first) } ?: Grab.Move
                            }

                            val pivotDoc = start.place(TPoint(0.5f, 0.5f))
                            val downAngle = atan2(downDoc.y - pivotDoc.y, downDoc.x - pivotDoc.x)
                            val downDistance = hypot(downDoc.x - pivotDoc.x, downDoc.y - pivotDoc.y).coerceAtLeast(1f)
                            var twoFingers = false

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    // Dua jari selalu memutar/memperbesar canvas, bukan objeknya.
                                    if (!twoFingers) {
                                        twoFingers = true
                                        latestOnChange(start)
                                        latestGestures?.onStart?.invoke()
                                    }
                                    val centroid = event.calculateCentroid()
                                    if (centroid != Offset.Unspecified) {
                                        latestGestures?.onTransform?.invoke(centroid, event.calculatePan(), event.calculateZoom(), event.calculateRotation())
                                    }
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                if (twoFingers) {
                                    event.changes.forEach { it.consume() }
                                    continue
                                }
                                val change = pressed.first()
                                change.consume()
                                val now = unrotate(change.position)
                                if ((now - downScreen).getDistance() < 2f) continue
                                val doc = toDoc(now)
                                val next = when (grab) {
                                    Grab.Move -> start.copy(moveX = start.moveX + doc.x - downDoc.x, moveY = start.moveY + doc.y - downDoc.y)
                                    Grab.Scale -> {
                                        val ratio = hypot(doc.x - pivotDoc.x, doc.y - pivotDoc.y) / downDistance
                                        start.copy(scale = (start.scale * ratio).coerceIn(0.05f, 8f))
                                    }
                                    Grab.Rotate -> {
                                        val delta = Math.toDegrees((atan2(doc.y - pivotDoc.y, doc.x - pivotDoc.x) - downAngle).toDouble()).toFloat()
                                        var angle = start.angleDeg + delta
                                        while (angle > 180f) angle -= 360f
                                        while (angle < -180f) angle += 360f
                                        val snap = (angle / 90f).roundToInt() * 90f
                                        start.copy(angleDeg = if (abs(angle - snap) < 2.5f) snap else angle)
                                    }
                                    is Grab.Corners -> {
                                        val a = start.unplace(downDoc)
                                        val b = start.unplace(doc)
                                        start.withCorners(grab.indices.associateWith { TPoint(start.quad[it].x + b.x - a.x, start.quad[it].y + b.y - a.y) })
                                    }
                                    is Grab.Mesh -> start.withMeshPoint(grab.index, doc)
                                }
                                latestOnChange(next)
                            }
                        }
                    }
            ) {
                val vt = viewportTransform
                val geometry = session.geometry
                val pivot = Offset(vt.docLeft + vt.docWidthPx / 2f, vt.docTop + vt.docHeightPx / 2f)
                val sx = vt.docWidthPx / docWidth
                val sy = vt.docHeightPx / docHeight
                fun toScreen(p: TPoint) = Offset(vt.docLeft + p.x * sx, vt.docTop + p.y * sy)

                rotate(degrees = vt.rotationDeg, pivot = pivot) {
                    val steps = 32
                    val verts = geometry.vertices(steps)
                    for (i in verts.indices step 2) {
                        verts[i] = vt.docLeft + verts[i] * sx
                        verts[i + 1] = vt.docTop + verts[i + 1] * sy
                    }
                    if (!session.content.isRecycled) {
                        drawIntoCanvas { canvas ->
                            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                            paint.isFilterBitmap = session.interpolate
                            paint.alpha = (session.opacity.coerceIn(0f, 1f) * 255).roundToInt()
                            canvas.nativeCanvas.drawBitmapMesh(session.content, steps, steps, verts, 0, null, 0, paint)
                        }
                    }

                    // Garis luar (dan garis jaring) mengikuti bentuk yang sudah terdistorsi.
                    fun curve(u0: Float, v0: Float, u1: Float, v1: Float) {
                        val path = Path()
                        for (k in 0..24) {
                            val t = k / 24f
                            val p = toScreen(geometry.map(u0 + (u1 - u0) * t, v0 + (v1 - v0) * t))
                            if (k == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                        }
                        drawPath(path, AccentCoral, style = Stroke(width = 1.4.dp.toPx()))
                    }
                    if (tab == FreeTransformTab.MESH) {
                        for (i in 0..geometry.divX) curve(i / geometry.divX.toFloat(), 0f, i / geometry.divX.toFloat(), 1f)
                        for (j in 0..geometry.divY) curve(0f, j / geometry.divY.toFloat(), 1f, j / geometry.divY.toFloat())
                        geometry.mesh.indices.forEach { handle(toScreen(geometry.meshDoc(it))) }
                    } else {
                        curve(0f, 0f, 1f, 0f)
                        curve(1f, 0f, 1f, 1f)
                        curve(1f, 1f, 0f, 1f)
                        curve(0f, 1f, 0f, 0f)
                        if (tab == FreeTransformTab.PERSPECTIVE) {
                            PerspectiveHandles.forEach { handle(toScreen(geometry.handleDoc(it))) }
                        } else {
                            (0..3).forEach { handle(toScreen(geometry.cornerDoc(it))) }
                            val top = toScreen(geometry.map(0.5f, 0f))
                            val knob = rotateKnob(top, toScreen(geometry.map(0.5f, 0.5f)), 40.dp.toPx())
                            drawLine(InkPrimary, top, knob, strokeWidth = 1.2.dp.toPx())
                            drawCircle(StudioBackdrop, radius = 14.dp.toPx(), center = knob)
                            drawCircle(AccentIvory, radius = 14.dp.toPx(), center = knob, style = Stroke(1.3.dp.toPx()))
                            icon(rotateIcon, knob, 18.dp.toPx())
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(StudioSheet.copy(alpha = 0.94f))
                .testTag("free_transform_panel")
        ) {
            // Pegangan atas: ketuk atau geser untuk membuka/menutup panel, seperti menu lain.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .testTag("free_transform_handle")
                    .clickable { expanded = !expanded }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, dragAmount ->
                            if (dragAmount < -14f) expanded = true
                            else if (dragAmount > 14f) expanded = false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (expanded) InkMuted.copy(alpha = 0.55f) else AccentIvory.copy(alpha = 0.85f))
                )
            }
            Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onCancel, enabled = !session.busy, modifier = Modifier.testTag("free_transform_cancel")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Batal", tint = InkSecondary)
                }
                FreeTransformTab.entries.forEach { item ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                if (tab == item) expanded = !expanded else tab = item
                            }
                            .testTag("free_transform_tab_${item.name}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val tint = if (tab == item) AccentCoral else InkPrimary
                        Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                        Text(item.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = tint, maxLines = 1)
                    }
                }
                IconButton(onClick = onApply, enabled = !session.busy, modifier = Modifier.testTag("free_transform_apply")) {
                    Icon(Icons.Rounded.Check, contentDescription = "Terapkan", tint = AccentIvory)
                }
            }
            if (expanded) {
                val g = session.geometry
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    when (tab) {
                        FreeTransformTab.MOVE -> {
                            StepSlider("Pergerakan X", g.moveX, -docWidth.toFloat()..docWidth.toFloat(), 1f, "${g.moveX.roundToInt()} px") { onChange(g.copy(moveX = it)) }
                            StepSlider("Pergerakan Y", g.moveY, -docHeight.toFloat()..docHeight.toFloat(), 1f, "${g.moveY.roundToInt()} px") { onChange(g.copy(moveY = it)) }
                            StepSlider("Perbesar", g.scale * 100f, 5f..800f, 1f, "${(g.scale * 100).roundToInt()}%") { onChange(g.copy(scale = it / 100f)) }
                            StepSlider("Sudut", g.angleDeg, -180f..180f, 0.5f, String.format("%.1f°", g.angleDeg)) { onChange(g.copy(angleDeg = it)) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { onChange(g.copy(flipH = !g.flipH)) }) { Text("Balik Horizontal", color = AccentIvory) }
                                TextButton(onClick = { onChange(g.copy(flipV = !g.flipV)) }) { Text("Balik Vertikal", color = AccentIvory) }
                            }
                        }
                        FreeTransformTab.PERSPECTIVE -> SwitchRow("Perspektif", g.perspective) { onChange(g.copy(perspective = it)) }
                        FreeTransformTab.MESH -> {
                            StepSlider("Divisi X", g.divX.toFloat(), 1f..8f, 1f, "${g.divX}") {
                                if (it.roundToInt() != g.divX) onChange(g.withDivisions(it.roundToInt(), g.divY))
                            }
                            StepSlider("Divisi Y", g.divY.toFloat(), 1f..8f, 1f, "${g.divY}") {
                                if (it.roundToInt() != g.divY) onChange(g.withDivisions(g.divX, it.roundToInt()))
                            }
                            SwitchRow("Lengkung halus", g.smooth) { onChange(g.copy(smooth = it)) }
                        }
                    }
                    SwitchRow("Interpolasi", session.interpolate, onInterpolateChange)
                    TextButton(onClick = { onChange(g.reset()) }) { Text("Reset", color = AccentCoral) }
                }
            }
        }
    }
}

private fun DrawScope.handle(center: Offset) {
    drawCircle(StudioBackdrop, radius = 8.dp.toPx(), center = center)
    drawCircle(AccentCoral, radius = 6.dp.toPx(), center = center)
}

private fun DrawScope.icon(painter: VectorPainter, center: Offset, sizePx: Float) {
    translate(center.x - sizePx / 2f, center.y - sizePx / 2f) {
        with(painter) { draw(Size(sizePx, sizePx), colorFilter = ColorFilter.tint(AccentIvory)) }
    }
}

@Composable
private fun StepSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    readout: String,
    onChange: (Float) -> Unit
) {
    Column {
        Row {
            Text(label, style = MaterialTheme.typography.labelMedium, color = InkPrimary, modifier = Modifier.weight(1f))
            Text(readout, style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkSecondary)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange((value - step).coerceIn(range.start, range.endInclusive)) }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Remove, contentDescription = "Kurangi $label", tint = InkPrimary)
            }
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onChange,
                valueRange = range,
                colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentCoral, inactiveTrackColor = StudioDivider),
                modifier = Modifier.weight(1f).height(30.dp)
            )
            IconButton(onClick = { onChange((value + step).coerceIn(range.start, range.endInclusive)) }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "Tambah $label", tint = InkPrimary)
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = InkPrimary, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
