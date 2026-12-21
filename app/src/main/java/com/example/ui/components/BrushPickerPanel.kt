package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.BrushTipPreset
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
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Darkroom floating Brush Studio popover with:
 * - Searchable brush list with live stroke-preview thumbnails
 * - Real-time Size, Opacity, Hardness, Spacing, and Scatter tuning sliders
 * - Save custom brush, duplicate, rename, delete
 * - Import (.abr / .json) and Export (.abr binary v2 / .json full fidelity)
 */
@Composable
fun BrushPickerPanel(
    brushes: List<BrushTipPreset>,
    activeBrushId: String,
    activeBrushSizePx: Float,
    activeBrushOpacity: Float,
    brushHardness: Float,
    brushSpacing: Float,
    brushScatter: Float,
    brushColor: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onSelectBrush: (String) -> Unit,
    onSizeChange: (Float) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onHardnessChange: (Float) -> Unit,
    onSpacingChange: (Float) -> Unit,
    onScatterChange: (Float) -> Unit,
    onCreateBrush: (String) -> Unit,
    onDuplicateBrush: (String) -> Unit,
    onRenameBrush: (String, String) -> Unit,
    onDeleteBrush: (String) -> Unit,
    onImportBrushes: () -> Unit,
    onExportAbr: (String?) -> Unit,
    onExportJson: (String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<BrushTipPreset?>(null) }
    var exportMenuOpen by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf("Semua") }

    val availableCategories = remember(brushes) {
        val core = listOf("Semua", "Pena", "Sketsa", "Airbrush", "Cat", "Tekstur")
        val extras = brushes.map { it.category }.distinct().filter { it !in core }
        core + extras
    }

    val filteredBrushes = remember(brushes, searchQuery, selectedCategory) {
        val q = searchQuery.trim()
        brushes.filter { preset ->
            val catMatch = selectedCategory == "Semua" || preset.category.equals(selectedCategory, ignoreCase = true)
            val qMatch = q.isEmpty() || preset.name.contains(q, ignoreCase = true) ||
                preset.source.contains(q, ignoreCase = true) ||
                preset.category.contains(q, ignoreCase = true)
            catMatch && qMatch
        }
    }

    val previewTint = remember(brushColor) {
        val lum = (Color(brushColor).red * 0.299f + Color(brushColor).green * 0.587f + Color(brushColor).blue * 0.114f)
        if (lum < 0.22f) AccentIvory else Color(brushColor)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
        color = StudioSheet,
        border = BorderStroke(1.dp, StudioDivider),
        tonalElevation = 6.dp
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Studio Kuas",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary
                    )
                    Text(
                        text = "${filteredBrushes.size} dari ${brushes.size} kuas",
                        style = NumericReadoutStyle.copy(fontSize = 10.sp),
                        color = InkMuted
                    )
                }

                IconButton(
                    onClick = onImportBrushes,
                    modifier = Modifier.testTag("brush_import_btn")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = "Impor kuas .abr atau .json", tint = AccentIvory, modifier = Modifier.size(20.dp))
                }

                Box {
                    IconButton(
                        onClick = { exportMenuOpen = true },
                        modifier = Modifier.testTag("brush_export_btn")
                    ) {
                        Icon(Icons.Rounded.FileUpload, contentDescription = "Ekspor kuas", tint = AccentIvory, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(
                        expanded = exportMenuOpen,
                        onDismissRequest = { exportMenuOpen = false },
                        modifier = Modifier.background(StudioCardElevated)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Ekspor semua (.abr Biner)", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportAbr(null) },
                            modifier = Modifier.testTag("brush_export_all_abr")
                        )
                        DropdownMenuItem(
                            text = { Text("Ekspor semua (.json Lengkap)", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportJson(null) },
                            modifier = Modifier.testTag("brush_export_all_json")
                        )
                        HorizontalDivider(color = StudioDivider)
                        DropdownMenuItem(
                            text = { Text("Ekspor kuas aktif (.abr)", color = InkSecondary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportAbr(activeBrushId) }
                        )
                        DropdownMenuItem(
                            text = { Text("Ekspor kuas aktif (.json)", color = InkSecondary, style = MaterialTheme.typography.bodySmall) },
                            onClick = { exportMenuOpen = false; onExportJson(activeBrushId) }
                        )
                    }
                }

                IconButton(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier.testTag("brush_create_btn")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Simpan kuas baru", tint = AccentCoral, modifier = Modifier.size(22.dp))
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("brush_picker_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup panel kuas", tint = InkSecondary, modifier = Modifier.size(20.dp))
                }
            }

            // Live search input
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("Cari kuas...", style = MaterialTheme.typography.bodySmall, color = InkMuted) },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = InkMuted, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall.copy(color = InkPrimary),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = StudioBackdrop,
                    unfocusedContainerColor = StudioBackdrop,
                    focusedBorderColor = AccentIvory.copy(alpha = 0.6f),
                    unfocusedBorderColor = StudioDivider
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
                    .testTag("brush_search_input")
            )

            // Category filter chip strip (Semua / Pena / Sketsa / Airbrush / Cat / Tekstur / Kustom)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                availableCategories.forEach { cat ->
                    val isSelected = selectedCategory == cat
                    Surface(
                        onClick = { selectedCategory = cat },
                        shape = RoundedCornerShape(50),
                        color = if (isSelected) AccentCoral.copy(alpha = 0.22f) else StudioCard,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) AccentCoral else StudioDivider
                        ),
                        modifier = Modifier.testTag("brush_cat_${cat.lowercase()}")
                    ) {
                        Text(
                            text = cat,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isSelected) AccentCoral else InkSecondary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Scrollable brush list with live stroke preview
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 140.dp, max = 248.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(filteredBrushes, key = { it.id }) { preset ->
                    val selected = preset.id == activeBrushId
                    var menuOpen by remember(preset.id) { mutableStateOf(false) }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) StudioCardElevated else StudioCard)
                            .border(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) AccentCoral else StudioDivider,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectBrush(preset.id) }
                            .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp)
                            .testTag("brush_item_${preset.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BrushStrokePreviewCanvas(
                            preset = preset,
                            strokeColor = previewTint,
                            modifier = Modifier
                                .width(88.dp)
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioBackdrop)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = preset.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                                color = InkPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${preset.diameterPx.roundToInt()}px · Keras ${(preset.hardness * 100).roundToInt()}% · ${preset.category}",
                                style = NumericReadoutStyle.copy(fontSize = 10.sp),
                                color = InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "Opsi kuas", tint = InkSecondary, modifier = Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                modifier = Modifier.background(StudioCardElevated)
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Duplikat", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                                    onClick = { menuOpen = false; onDuplicateBrush(preset.id) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ganti Nama", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                                    onClick = { menuOpen = false; renameTarget = preset }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ekspor .abr", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                                    onClick = { menuOpen = false; onExportAbr(preset.id) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Ekspor .json", color = InkPrimary, style = MaterialTheme.typography.bodySmall) },
                                    onClick = { menuOpen = false; onExportJson(preset.id) }
                                )
                                HorizontalDivider(color = StudioDivider)
                                DropdownMenuItem(
                                    text = { Text("Hapus", color = AccentCoral, style = MaterialTheme.typography.bodySmall) },
                                    onClick = { menuOpen = false; onDeleteBrush(preset.id) }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = StudioDivider, modifier = Modifier.padding(vertical = 4.dp))

            // Compact live brush tuning sliders
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                BrushParamSlider("Ukuran", activeBrushSizePx, 1f..80f, "${activeBrushSizePx.roundToInt()} px", onSizeChange)
                BrushParamSlider("Opasitas", activeBrushOpacity, 0.05f..1f, "${(activeBrushOpacity * 100).roundToInt()}%", onOpacityChange)
                BrushParamSlider("Kekerasan", brushHardness, 0.05f..1f, "${(brushHardness * 100).roundToInt()}%", onHardnessChange)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        BrushParamSlider("Spasi", brushSpacing, 0.02f..1f, "${(brushSpacing * 100).roundToInt()}%", onSpacingChange)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        BrushParamSlider("Sebar", brushScatter, 0f..1f, "${(brushScatter * 100).roundToInt()}%", onScatterChange)
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var newName by remember { mutableStateOf("Kuas Kustom") }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            containerColor = StudioCardElevated,
            title = { Text("Simpan Kuas Baru", color = InkPrimary, style = MaterialTheme.typography.titleSmall) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("Nama kuas") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("brush_create_name_input")
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onCreateBrush(newName)
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("brush_create_confirm")
                ) { Text("Simpan", color = AccentCoral) }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Batal", color = InkSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        var editedName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioCardElevated,
            title = { Text("Ganti Nama Kuas", color = InkPrimary, style = MaterialTheme.typography.titleSmall) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    label = { Text("Nama baru") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameBrush(target.id, editedName)
                    renameTarget = null
                }) { Text("Simpan", color = AccentCoral) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal", color = InkSecondary) }
            }
        )
    }
}

@Composable
private fun BrushParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().height(34.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            modifier = Modifier.width(56.dp),
            maxLines = 1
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
            modifier = Modifier.weight(1f)
        )
        Text(
            text = readout,
            style = NumericReadoutStyle.copy(fontSize = 10.sp),
            color = InkPrimary,
            modifier = Modifier.width(38.dp),
            maxLines = 1
        )
    }
}

@Composable
fun BrushStrokePreviewCanvas(
    preset: BrushTipPreset,
    strokeColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val pad = 10f
        val dabs = if (preset.scatter > 0.05f) 18 else (28f / (0.6f + preset.spacing * 2.2f)).toInt().coerceIn(8, 28)
        val baseRadius = ((preset.diameterPx / 80f) * 8f + 3f).coerceIn(3f, h * 0.34f)
        val softness = (1f - preset.hardness.coerceIn(0f, 1f))
        val alphaBase = preset.opacity.coerceIn(0.2f, 1f)

        for (i in 0..dabs) {
            val t = i.toFloat() / dabs.coerceAtLeast(1)
            val x = pad + (w - pad * 2f) * t
            val wave = sin(t * PI.toFloat() * 1.8f) * (h * 0.22f)
            val scatterSeed = (i * 19.7f).toDouble()
            val jx = if (preset.scatter > 0.02f) (sin(scatterSeed) * preset.scatter * 6f).toFloat() else 0f
            val jy = if (preset.scatter > 0.02f) (cos(scatterSeed * 1.3) * preset.scatter * 7f).toFloat() else 0f
            val taper = sin(t * PI.toFloat()).coerceIn(0.25f, 1f)
            val r = (baseRadius * (0.45f + 0.55f * taper)).coerceAtLeast(2f)
            val cx = x + jx
            val cy = h * 0.5f + wave + jy

            if (softness > 0.15f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            strokeColor.copy(alpha = alphaBase * 0.85f),
                            strokeColor.copy(alpha = alphaBase * (1f - softness) * 0.45f),
                            Color.Transparent
                        ),
                        center = Offset(cx, cy),
                        radius = r * (1f + softness * 0.65f)
                    ),
                    radius = r * (1f + softness * 0.65f),
                    center = Offset(cx, cy)
                )
            } else {
                drawCircle(
                    color = strokeColor.copy(alpha = alphaBase),
                    radius = r,
                    center = Offset(cx, cy)
                )
            }
        }
        // crisp hint stroke center for hard brushes
        if (preset.hardness > 0.85f && preset.scatter < 0.03f) {
            drawLine(
                color = strokeColor.copy(alpha = alphaBase * 0.35f),
                start = Offset(pad, h * 0.5f),
                end = Offset(pad + 2f, h * 0.5f),
                strokeWidth = 2f,
                cap = StrokeCap.Round
            )
        }
    }
}
