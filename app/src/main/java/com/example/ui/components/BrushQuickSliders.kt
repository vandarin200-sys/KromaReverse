package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioSheet
import kotlin.math.roundToInt

/**
 * Satu baris slider ala ibisPaint: nilai, tombol −, jalur tebal dengan pegangan bulat, tombol +.
 * [fraction] adalah posisi pegangan 0..1.
 */
@Composable
private fun QuickSliderRow(
    readout: String,
    fraction: Float,
    onFraction: (Float) -> Unit,
    onStep: (Int) -> Unit,
    name: String,
    tag: String,
    checkerboard: Boolean = false,
    caption: String = name
) {
    val latestOnFraction by rememberUpdatedState(onFraction)
    Row(
        modifier = Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Keep the numeric value readable regardless of whether the transparent dock
        // overlaps a light or dark part of the artwork.
        Box(
            modifier = Modifier
                .width(42.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xD91A1B20))
                .padding(horizontal = 4.dp, vertical = 3.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = readout,
                style = NumericReadoutStyle.copy(fontSize = 12.sp),
                color = Color.White,
                maxLines = 1,
                softWrap = false
            )
        }
        StepButton(false, "Kurangi $name") { onStep(-1) }
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(30.dp)
                .testTag(tag)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        fun report(x: Float) {
                            val radius = 10.dp.toPx()
                            latestOnFraction(((x - radius) / (size.width - radius * 2f).coerceAtLeast(1f)).coerceIn(0f, 1f))
                        }
                        val down = awaitFirstDown()
                        down.consume()
                        report(down.position.x)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                            report(change.position.x)
                        }
                    }
                }
        ) {
            val radius = 13.dp.toPx()
            val trackHeight = 6.dp.toPx()
            val top = (size.height - trackHeight) / 2f
            val thumbX = radius + (size.width - radius * 2f) * fraction.coerceIn(0f, 1f)
            val corner = CornerRadius(trackHeight / 2f)
            if (checkerboard) {
                val track = Path().apply { addRoundRect(RoundRect(0f, top, size.width, top + trackHeight, corner)) }
                clipPath(track) {
                    val cell = trackHeight / 2f
                    var column = 0
                    while (column * cell < size.width) {
                        for (row in 0..1) {
                            drawRect(
                                color = if ((column + row) % 2 == 0) Color.White else Color(0xFFBDBDBD),
                                topLeft = Offset(column * cell, top + row * cell),
                                size = Size(cell, cell)
                            )
                        }
                        column++
                    }
                    drawRect(
                        brush = Brush.horizontalGradient(listOf(Color.Transparent, Color.Black)),
                        topLeft = Offset(0f, top),
                        size = Size(size.width, trackHeight)
                    )
                }
            } else {
                drawRoundRect(Color(0xFF8B8D93), Offset(0f, top), Size(size.width, trackHeight), corner)
                drawRoundRect(Color(0xFF4F83D1), Offset(0f, top), Size(thumbX, trackHeight), corner)
            }
            drawCircle(Color.Black.copy(alpha = 0.35f), radius + 1.dp.toPx(), Offset(thumbX, size.height / 2f))
            drawCircle(Color(0xFF4F83D1), radius + 1.dp.toPx(), Offset(thumbX, size.height / 2f))
            drawCircle(Color.White, radius - 1.dp.toPx(), Offset(thumbX, size.height / 2f))
        }
        StepButton(true, "Tambah $name") { onStep(1) }
    }
}

@Composable
private fun StepButton(plus: Boolean, description: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier.size(25.dp).clip(CircleShape).background(Color.Black).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(if (plus) Icons.Rounded.Add else Icons.Rounded.Remove, contentDescription = description, tint = Color.White, modifier = Modifier.size(17.dp))
    }
}

/** Slider cepat yang selalu tampil di atas toolbar: ukuran, opasitas, atau toleransi sesuai alat. */
@Composable
fun BrushQuickSliders(
    showSize: Boolean,
    showOpacity: Boolean,
    showTolerance: Boolean,
    sizePx: Float,
    opacity: Float,
    tolerance: Int,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onAdjustTolerance: (Int) -> Unit,
    sizeRange: ClosedFloatingPointRange<Float> = 1f..80f,
    minOpacity: Float = 0.05f,
    opacityLabel: String = "opasitas"
) {
    val min = sizeRange.start
    val max = sizeRange.endInclusive
    val shownSize = sizePx.coerceIn(min, max)
    Column(Modifier.fillMaxWidth().background(Color.Transparent).padding(vertical = 2.dp).testTag("brush_quick_sliders")) {
        if (showSize) {
            // Skala kuadrat: ukuran kecil lebih mudah diatur dengan teliti.
            QuickSliderRow(
                readout = if (shownSize < 100f) String.format("%.1f", shownSize) else "${shownSize.roundToInt()}",
                fraction = ((shownSize - min) / (max - min)).coerceIn(0f, 1f),
                onFraction = { f -> onSizeChange(min + (max - min) * f) },
                onStep = { d -> onSizeChange((shownSize + d * if (shownSize + d * 0.1f < 10f) 0.5f else 1f).coerceIn(min, max)) },
                name = "ukuran",
                tag = "quick_size_slider"
            )
        }
        if (showOpacity) {
            val shownOpacity = opacity.coerceAtLeast(minOpacity)
            QuickSliderRow(
                readout = "${(shownOpacity * 100f).roundToInt()}",
                fraction = shownOpacity,
                onFraction = { f -> onOpacityChange(f.coerceIn(minOpacity, 1f)) },
                onStep = { d -> onOpacityChange((shownOpacity + d * 0.01f).coerceIn(minOpacity, 1f)) },
                name = opacityLabel,
                tag = "quick_opacity_slider",
                checkerboard = true
            )
        }
        if (showTolerance) {
            QuickSliderRow(
                readout = "$tolerance",
                fraction = (tolerance - 4) / 124f,
                onFraction = { f ->
                    val delta = (4 + f * 124f).roundToInt() - tolerance
                    if (delta != 0) onAdjustTolerance(delta)
                },
                onStep = onAdjustTolerance,
                name = "toleransi",
                tag = "quick_tolerance_slider"
            )
        }
    }
}
