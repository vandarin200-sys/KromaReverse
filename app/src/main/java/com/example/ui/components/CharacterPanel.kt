package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextOrientation
import com.example.engine.text.TextStylePreset
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioDivider
import kotlin.math.roundToInt

/** Palet & warna terbaru yang dipakai pemilih warna di alat Teks. */
data class TextColorPickerEnv(
    val savedColors: List<Int> = emptyList(),
    val recentColors: List<Int> = emptyList(),
    val onSaveColor: (Int) -> Unit = {}
)

val LocalTextColorPicker = compositionLocalOf { TextColorPickerEnv() }

/** Pemilih warna aplikasi (sama dengan milik kuas) dalam bentuk dialog. */
@Composable
fun TextColorPickerDialog(
    color: Int,
    onColorChange: (Int) -> Unit,
    onDismiss: () -> Unit,
    opacity: Float? = null,
    onOpacityChange: (Float) -> Unit = {}
) {
    val env = LocalTextColorPicker.current
    val previous = remember { color }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        ColorPickerPanel(
            selectedColor = color,
            previousColor = previous,
            opacity = opacity ?: 1f,
            showOpacity = opacity != null,
            savedPaletteColors = env.savedColors,
            recentColors = env.recentColors,
            onColorChange = onColorChange,
            onOpacityChange = onOpacityChange,
            onSaveCurrentColor = env.onSaveColor,
            onDismiss = onDismiss,
            modifier = Modifier.padding(12.dp).widthIn(max = 420.dp)
        )
    }
}

/** Nilai yang diedit panel Karakter; dipetakan dari/ke teks di kanvas maupun gaya teks. */
data class CharacterValues(
    val fontWeight: Int,
    val sizePx: Float,
    val leading: Float,
    val kerning: Float,
    val tracking: Float,
    val verticalScale: Float,
    val horizontalScale: Float,
    val baselinePx: Float,
    val textColor: Int,
    val strokeWidthPx: Float,
    val strokeColor: Int,
    val bold: Boolean,
    val italic: Boolean,
    val allCaps: Boolean,
    val underline: Boolean,
    val strikethrough: Boolean,
    val ligatures: Boolean,
    val antiAlias: Boolean,
    val align: TextAlignMode,
    val orientation: TextOrientation,
    val paragraphSpacingPx: Float? = null // null = tidak tersedia (gaya teks)
)

fun TextBoxState.toCharacter() = CharacterValues(
    fontWeight, fontSizePx, lineHeightMul, kerning, letterSpacing, scaleY, scaleX, baselineShiftPx,
    textColor, strokeWidthPx, strokeColor, bold, italic, allCaps, underline, strikethrough,
    ligatures, antiAlias, align, orientation, paragraphSpacingPx
)

fun TextBoxState.withCharacter(v: CharacterValues) = copy(
    fontWeight = v.fontWeight, fontSizePx = v.sizePx, lineHeightMul = v.leading, kerning = v.kerning,
    letterSpacing = v.tracking, scaleY = v.verticalScale, scaleX = v.horizontalScale,
    baselineShiftPx = v.baselinePx, textColor = v.textColor, strokeWidthPx = v.strokeWidthPx,
    strokeColor = v.strokeColor, bold = v.bold, italic = v.italic, allCaps = v.allCaps,
    underline = v.underline, strikethrough = v.strikethrough, ligatures = v.ligatures,
    antiAlias = v.antiAlias, align = v.align, orientation = v.orientation,
    paragraphSpacingPx = v.paragraphSpacingPx ?: paragraphSpacingPx
)

fun TextStylePreset.toCharacter() = CharacterValues(
    fontWeight, fontSizePx, lineHeightMul, kerning, tracking, verticalScale, horizontalScale, baselineShiftPx,
    textColor, strokeWidthPx, strokeColor, bold, italic, allCaps, underline, strikethrough,
    ligatures, antiAlias, align, orientation
)

fun TextStylePreset.withCharacter(v: CharacterValues) = copy(
    fontWeight = v.fontWeight, fontSizePx = v.sizePx, lineHeightMul = v.leading, kerning = v.kerning,
    tracking = v.tracking, verticalScale = v.verticalScale, horizontalScale = v.horizontalScale,
    baselineShiftPx = v.baselinePx, textColor = v.textColor, strokeWidthPx = v.strokeWidthPx,
    strokeColor = v.strokeColor, bold = v.bold, italic = v.italic, allCaps = v.allCaps,
    underline = v.underline, strikethrough = v.strikethrough, ligatures = v.ligatures,
    antiAlias = v.antiAlias, align = v.align, orientation = v.orientation
)

private fun formatNumber(value: Float, decimals: Int): String =
    if (decimals == 0) value.roundToInt().toString() else String.format("%.${decimals}f", value)

/**
 * Kolom angka ala Photoshop: simbol (geser kiri/kanan untuk mengubah), nilai yang bisa diketik,
 * garis bawah, dan panah berisi nilai siap pakai.
 */
@Composable
fun CharacterField(
    glyph: String,
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    presets: List<Float>,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    suffix: String = "",
    step: Float = 1f,
    decimals: Int = 0,
    zeroLabel: String? = null
) {
    val focus = LocalFocusManager.current
    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onChange)
    val shown = formatNumber(value, decimals)
    var focused by remember { mutableStateOf(false) }
    var typed by remember(shown) { mutableStateOf(shown) }
    var menuOpen by remember { mutableStateOf(false) }

    fun commit() {
        if (typed != shown) {
            val parsed = typed.replace(',', '.').toFloatOrNull()
            if (parsed != null) currentOnChange(parsed.coerceIn(range.start, range.endInclusive)) else typed = shown
        }
    }

    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(34.dp)) {
            Box(
                modifier = Modifier
                    .width(30.dp)
                    .height(34.dp)
                    .pointerInput(range, step) {
                        var start = 0f
                        var dragged = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { start = currentValue; dragged = 0f }
                        ) { change, amount ->
                            change.consume()
                            dragged += amount
                            val steps = (dragged / 5.dp.toPx()).roundToInt()
                            currentOnChange((start + steps * step).coerceIn(range.start, range.endInclusive))
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Text(glyph, style = TextStyle(color = InkSecondary, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            }
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (!focused && zeroLabel != null && value <= 0.01f) {
                    Text(zeroLabel, style = NumericReadoutStyle.copy(fontSize = 12.sp), color = InkPrimary, modifier = Modifier.weight(1f).clickable { menuOpen = true })
                } else {
                    BasicTextField(
                        value = typed,
                        onValueChange = { s -> typed = s.filter { it.isDigit() || it == '-' || it == '.' || it == ',' }.take(7) },
                        singleLine = true,
                        textStyle = NumericReadoutStyle.copy(fontSize = 12.sp, color = InkPrimary),
                        cursorBrush = SolidColor(AccentCoral),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { commit(); focus.clearFocus() }),
                        modifier = Modifier.weight(1f).onFocusChanged {
                            if (focused && !it.isFocused) commit()
                            focused = it.isFocused
                        }
                    )
                }
                Text(suffix, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkMuted, maxLines = 1)
            }
            Box {
                Box(Modifier.size(width = 24.dp, height = 34.dp).clickable { menuOpen = true }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Pilihan $label", tint = InkSecondary, modifier = Modifier.size(16.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, modifier = Modifier.heightIn(max = 260.dp)) {
                    presets.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(if (zeroLabel != null && preset == 0f) zeroLabel else formatNumber(preset, decimals) + suffix) },
                            onClick = {
                                menuOpen = false
                                focus.clearFocus()
                                currentOnChange(preset)
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider(color = StudioDivider)
    }
}

/** Kotak dropdown (font, ketebalan). */
@Composable
fun CharacterDropdownBox(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(StudioBackdrop)
            .border(1.dp, StudioDivider, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = InkPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ColorBox(label: String, color: Int, onClick: () -> Unit, tag: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = InkMuted)
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(vertical = 4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(color))
                .border(1.dp, InkSecondary, RoundedCornerShape(4.dp))
                .clickable(onClick = onClick)
                .testTag(tag)
        )
        HorizontalDivider(color = StudioDivider)
    }
}

@Composable
private fun FormatButton(
    text: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle()
) {
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (selected) AccentIvory else StudioBackdrop)
            .border(1.dp, if (selected) AccentIvory else StudioDivider, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = style.copy(color = if (selected) StudioBackdrop else InkPrimary, fontSize = 13.sp, textAlign = TextAlign.Center),
            maxLines = 1
        )
    }
}

@Composable
private fun PanelTab(text: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(end = 14.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal),
            color = if (selected) InkPrimary else InkMuted,
            modifier = Modifier.padding(vertical = 6.dp)
        )
        Box(Modifier.width(52.dp).height(2.dp).background(if (selected) AccentCoral else Color.Transparent))
    }
}

private val WeightNames = listOf(
    100 to "Thin", 200 to "Extra Light", 300 to "Light", 400 to "Regular", 500 to "Medium",
    600 to "Semibold", 700 to "Bold", 800 to "Extra Bold", 900 to "Black"
)

/** Panel "Karakter | Paragraf" bergaya Photoshop. */
@Composable
fun CharacterPanel(
    values: CharacterValues,
    fontName: String,
    onFontClick: () -> Unit,
    onChange: ((CharacterValues) -> CharacterValues) -> Unit,
    scaleRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    fontMenu: @Composable () -> Unit = {},
    textOpacity: Float? = null,
    onTextOpacityChange: (Float) -> Unit = {},
    // Return true when the color went to a text selection (span) instead of the whole layer.
    onTextColorSelected: ((Int) -> Boolean)? = null,
    onStrokeColorSelected: ((Int) -> Boolean)? = null
) {
    var paragraph by remember { mutableStateOf(false) }
    var weightMenu by remember { mutableStateOf(false) }
    // 0 = tertutup, 1 = warna teks, 2 = warna outline
    var picking by remember { mutableStateOf(0) }
    val gap = Arrangement.spacedBy(14.dp)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row {
            PanelTab("Karakter", !paragraph) { paragraph = false }
            PanelTab("Paragraf", paragraph) { paragraph = true }
        }

        if (paragraph) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextAlignMode.entries.forEach { mode ->
                    FormatButton(mode.label.removePrefix("Rata "), values.align == mode, "char_align_${mode.name}", { onChange { it.copy(align = mode) } }, Modifier.weight(1f))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextOrientation.entries.forEach { o ->
                    FormatButton(o.label, values.orientation == o, "char_orient_${o.name}", { onChange { it.copy(orientation = o) } }, Modifier.weight(1f))
                }
            }
            val spacing = values.paragraphSpacingPx
            if (spacing != null) {
                CharacterField("¶↕", "Jarak paragraf", spacing, 0f..80f, listOf(0f, 4f, 8f, 16f, 24f, 40f),
                    { v -> onChange { it.copy(paragraphSpacingPx = v) } }, suffix = " px")
            }
            return@Column
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1.4f)) {
                CharacterDropdownBox(fontName, onFontClick, Modifier.fillMaxWidth().testTag("char_font"))
                fontMenu()
            }
            Box(Modifier.weight(1f)) {
                val name = WeightNames.firstOrNull { it.first == values.fontWeight }?.second ?: ""
                CharacterDropdownBox("${values.fontWeight} $name", { weightMenu = true }, Modifier.fillMaxWidth().testTag("char_weight"))
                DropdownMenu(expanded = weightMenu, onDismissRequest = { weightMenu = false }) {
                    WeightNames.forEach { (w, label) ->
                        DropdownMenuItem(text = { Text("$w $label") }, onClick = {
                            weightMenu = false
                            onChange { it.copy(fontWeight = w, bold = w >= 700) }
                        })
                    }
                }
            }
        }

        Row(horizontalArrangement = gap) {
            CharacterField("tT", "Ukuran", values.sizePx, 16f..220f, listOf(18f, 24f, 32f, 40f, 48f, 56f, 64f, 72f, 96f, 128f, 180f),
                { v -> onChange { it.copy(sizePx = v) } }, Modifier.weight(1f), suffix = " px")
            CharacterField("A↕", "Leading", values.leading * 100f, 80f..220f, listOf(90f, 100f, 112f, 115f, 125f, 150f, 175f, 200f),
                { v -> onChange { it.copy(leading = v / 100f) } }, Modifier.weight(1f), suffix = "%")
        }
        // Kerning dan tracking memakai satuan 1/1000 em seperti Photoshop.
        Row(horizontalArrangement = gap) {
            CharacterField("V/A", "Kerning", values.kerning * 1000f, -100f..400f, listOf(-100f, -50f, -25f, 0f, 25f, 50f, 100f, 200f),
                { v -> onChange { it.copy(kerning = v / 1000f) } }, Modifier.weight(1f), step = 5f)
            CharacterField("VA", "Tracking", values.tracking * 1000f, -50f..600f, listOf(-50f, -25f, 0f, 25f, 50f, 100f, 200f, 400f),
                { v -> onChange { it.copy(tracking = v / 1000f) } }, Modifier.weight(1f), step = 5f)
        }
        HorizontalDivider(color = StudioDivider)
        val scales = listOf(50f, 75f, 90f, 100f, 110f, 125f, 150f, 200f)
        val percentRange = scaleRange.start * 100f..scaleRange.endInclusive * 100f
        Row(horizontalArrangement = gap) {
            CharacterField("T↕", "Skala vertikal", values.verticalScale * 100f, percentRange, scales,
                { v -> onChange { it.copy(verticalScale = v / 100f) } }, Modifier.weight(1f), suffix = "%")
            CharacterField("T↔", "Skala horizontal", values.horizontalScale * 100f, percentRange, scales,
                { v -> onChange { it.copy(horizontalScale = v / 100f) } }, Modifier.weight(1f), suffix = "%")
        }
        Row(horizontalArrangement = gap) {
            CharacterField("Aª", "Baseline shift", values.baselinePx, -40f..40f, listOf(-20f, -10f, -4f, 0f, 4f, 10f, 20f),
                { v -> onChange { it.copy(baselinePx = v) } }, Modifier.weight(1f), suffix = " px")
            ColorBox("Warna:", values.textColor, { picking = 1 }, "char_text_color", Modifier.weight(1f))
        }
        Row(horizontalArrangement = gap) {
            CharacterField("▣", "Outline", values.strokeWidthPx, 0f..18f, listOf(0f, 1f, 2f, 4f, 6f, 8f, 12f, 18f),
                { v -> onChange { it.copy(strokeWidthPx = v) } }, Modifier.weight(1f), suffix = " px")
            ColorBox("Warna outline:", values.strokeColor, { picking = 2 }, "char_stroke_color", Modifier.weight(1f))
        }
        HorizontalDivider(color = StudioDivider)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val w = Modifier.weight(1f)
            FormatButton("B", values.bold, "char_bold", { onChange { it.copy(bold = !it.bold, fontWeight = if (!it.bold) 700 else 400) } }, w, TextStyle(fontWeight = FontWeight.Black))
            FormatButton("I", values.italic, "char_italic", { onChange { it.copy(italic = !it.italic) } }, w, TextStyle(fontStyle = FontStyle.Italic))
            FormatButton("TT", values.allCaps, "char_all_caps", { onChange { it.copy(allCaps = !it.allCaps) } }, w)
            FormatButton("U", values.underline, "char_underline", { onChange { it.copy(underline = !it.underline) } }, w, TextStyle(textDecoration = TextDecoration.Underline))
            FormatButton("S", values.strikethrough, "char_strike", { onChange { it.copy(strikethrough = !it.strikethrough) } }, w, TextStyle(textDecoration = TextDecoration.LineThrough))
            FormatButton("fi", values.ligatures, "char_ligatures", { onChange { it.copy(ligatures = !it.ligatures) } }, w)
            FormatButton("aa", values.antiAlias, "char_antialias", { onChange { it.copy(antiAlias = !it.antiAlias) } }, w)
        }
    }

    if (picking == 1) {
        TextColorPickerDialog(
            color = values.textColor,
            onColorChange = { c -> if (onTextColorSelected?.invoke(c) != true) onChange { it.copy(textColor = c) } },
            onDismiss = { picking = 0 },
            opacity = textOpacity,
            onOpacityChange = onTextOpacityChange
        )
    } else if (picking == 2) {
        TextColorPickerDialog(
            color = values.strokeColor,
            onColorChange = { c ->
                if (onStrokeColorSelected?.invoke(c) != true) {
                    // Outline langsung terlihat saat warnanya dipilih.
                    onChange { it.copy(strokeColor = c, strokeWidthPx = if (it.strokeWidthPx <= 0.2f) 4f else it.strokeWidthPx) }
                }
            },
            onDismiss = { picking = 0 }
        )
    }
}
