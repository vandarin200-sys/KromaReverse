package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.data.ProjectRecord
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioAmbientGlow
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import kotlin.math.max

private data class CanvasPreset(val title: String, val subtitle: String, val width: Int, val height: Int)

private val NewCanvasPresets = listOf(
    CanvasPreset("Potret 3:4", "960 × 1280", 960, 1280),
    CanvasPreset("Persegi 1:1", "1080 × 1080", 1080, 1080),
    CanvasPreset("Cerita 9:16", "720 × 1280", 720, 1280),
    CanvasPreset("Lanskap 4:3", "1280 × 960", 1280, 960)
)

@Composable
fun LandingScreen(
    projects: List<ProjectRecord>,
    onOpenProject: (ProjectRecord) -> Unit,
    onCreateBlank: (width: Int, height: Int, label: String) -> Unit,
    onImportImage: () -> Unit,
    onImportFile: () -> Unit,
    onDeleteProject: (String) -> Unit,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showNewCanvasDialog by remember { mutableStateOf(false) }
    var projectPendingDelete by remember { mutableStateOf<ProjectRecord?>(null) }
    var customWidthText by remember { mutableStateOf("1080") }
    var customHeightText by remember { mutableStateOf("1080") }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(StudioBackdrop)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(StudioAmbientGlow, StudioBackdrop),
                        center = Offset(size.width * 0.5f, size.height * 0.12f),
                        radius = max(size.width, size.height) * 0.7f
                    )
                )
            }
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Header with Settings button
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "KromaReverse",
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 26.sp, letterSpacing = (-0.5).sp),
                            color = InkPrimary
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Pilih project sebelumnya atau mulai kanvas baru",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioCardElevated)
                            .clickable(onClick = onOpenSettings)
                            .testTag("home_settings_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Pengaturan",
                            tint = AccentIvory,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Primary action cards: Buat Baru & Masukkan Gambar
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Buat Baru (Primary ivory)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(104.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(AccentIvory)
                                .clickable { showNewCanvasDialog = true }
                                .padding(16.dp)
                                .testTag("home_create_new"),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = "Buat project baru",
                                tint = StudioBackdrop,
                                modifier = Modifier.size(26.dp)
                            )
                            Column {
                                Text("Buat Baru", style = MaterialTheme.typography.titleSmall, color = StudioBackdrop)
                                Text("Kanvas kosong", style = MaterialTheme.typography.labelSmall, color = StudioBackdrop.copy(alpha = 0.65f))
                            }
                        }

                        // Masukkan Gambar (Tonal card)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(104.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(StudioCardElevated)
                                .clickable(onClick = onImportImage)
                                .padding(16.dp)
                                .testTag("home_import_image"),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = "Masukkan gambar",
                                tint = InkPrimary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text("Masukkan Gambar", style = MaterialTheme.typography.titleSmall, color = InkPrimary)
                                Text("Dari galeri HP", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                            }
                        }
                    }

                    // Secondary compact row: Buka file PSD / Preset
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioCard)
                            .clickable(onClick = onImportFile)
                            .padding(horizontal = 16.dp)
                            .testTag("home_import_psd"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Buka file PSD / PSB", style = MaterialTheme.typography.labelMedium, color = InkPrimary)
                    }
                }
            }

            // Recent projects section header
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Project Sebelumnya",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary
                    )
                    Text(
                        text = if (projects.isEmpty()) "Belum ada" else "${projects.size} project · tahan untuk hapus",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = InkMuted
                    )
                }
            }

            if (projects.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(StudioCard)
                            .padding(vertical = 36.dp, horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(Icons.Rounded.Image, contentDescription = null, tint = InkMuted, modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("Belum ada project", style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text("Ketuk Buat Baru atau Masukkan Gambar untuk mulai.", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                }
            } else {
                items(projects, key = { it.id }) { project ->
                    ProjectCard(
                        project = project,
                        onOpen = { onOpenProject(project) },
                        onRequestDelete = { projectPendingDelete = project }
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showNewCanvasDialog) {
        val parsedW = customWidthText.toIntOrNull()
        val parsedH = customHeightText.toIntOrNull()
        val validSize = parsedW != null && parsedH != null && parsedW in 64..4096 && parsedH in 64..4096

        AlertDialog(
            onDismissRequest = { showNewCanvasDialog = false },
            containerColor = StudioCardElevated,
            title = {
                Text("Buat kanvas baru", style = MaterialTheme.typography.titleMedium, color = InkPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Custom width & height input row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = customWidthText,
                            onValueChange = { next -> customWidthText = next.filter { it.isDigit() }.take(4) },
                            label = { Text("Lebar (px)", fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentIvory,
                                unfocusedBorderColor = StudioDivider,
                                focusedTextColor = InkPrimary,
                                unfocusedTextColor = InkPrimary,
                                focusedLabelColor = AccentIvory,
                                unfocusedLabelColor = InkSecondary,
                                cursorColor = AccentCoral
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_canvas_width_input")
                        )
                        IconButton(
                            onClick = {
                                val tmp = customWidthText
                                customWidthText = customHeightText
                                customHeightText = tmp
                            },
                            modifier = Modifier.testTag("swap_canvas_size_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = "Tukar lebar dan tinggi",
                                tint = InkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        OutlinedTextField(
                            value = customHeightText,
                            onValueChange = { next -> customHeightText = next.filter { it.isDigit() }.take(4) },
                            label = { Text("Tinggi (px)", fontSize = 11.sp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = AccentIvory,
                                unfocusedBorderColor = StudioDivider,
                                focusedTextColor = InkPrimary,
                                unfocusedTextColor = InkPrimary,
                                focusedLabelColor = AccentIvory,
                                unfocusedLabelColor = InkSecondary,
                                cursorColor = AccentCoral
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("custom_canvas_height_input")
                        )
                    }

                    if (!validSize) {
                        Text(
                            text = "Masukkan ukuran antara 64 – 4096 px",
                            style = MaterialTheme.typography.labelSmall,
                            color = AccentCoral
                        )
                    }

                    HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                    Text("Preset cepat", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                    NewCanvasPresets.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(StudioCard)
                                .clickable {
                                    customWidthText = preset.width.toString()
                                    customHeightText = preset.height.toString()
                                    showNewCanvasDialog = false
                                    onCreateBlank(preset.width, preset.height, "Kanvas ${preset.title}")
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(preset.title, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                            Text(preset.subtitle, style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkMuted)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = validSize,
                    onClick = {
                        val w = parsedW ?: return@Button
                        val h = parsedH ?: return@Button
                        showNewCanvasDialog = false
                        onCreateBlank(w, h, "Kanvas ${w}×${h}")
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentIvory,
                        contentColor = StudioBackdrop
                    ),
                    modifier = Modifier.testTag("confirm_create_custom_canvas")
                ) {
                    Text("Buat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewCanvasDialog = false }) {
                    Text("Batal", color = InkSecondary)
                }
            }
        )
    }

    projectPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { projectPendingDelete = null },
            containerColor = StudioCardElevated,
            title = { Text("Hapus project?", style = MaterialTheme.typography.titleMedium, color = InkPrimary) },
            text = { Text("Project \"${target.name}\" akan dihapus dari daftar.", style = MaterialTheme.typography.bodyMedium, color = InkSecondary) },
            confirmButton = {
                TextButton(onClick = {
                    projectPendingDelete = null
                    onDeleteProject(target.id)
                }) {
                    Text("Hapus", color = AccentCoral)
                }
            },
            dismissButton = {
                TextButton(onClick = { projectPendingDelete = null }) {
                    Text("Batal", color = InkSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProjectCard(
    project: ProjectRecord,
    onOpen: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val thumbBitmap = remember(project.thumbnailPath, project.updatedAtMs) {
        project.thumbnailPath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCard)
            .combinedClickable(
                onClick = onOpen,
                onLongClick = onRequestDelete
            )
            .testTag("project_card_${project.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.85f)
                .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                .background(StudioBackdrop),
            contentAlignment = Alignment.Center
        ) {
            if (thumbBitmap != null && !thumbBitmap.isRecycled) {
                Image(
                    bitmap = thumbBitmap.asImageBitmap(),
                    contentDescription = project.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Rounded.Image, contentDescription = null, tint = InkMuted, modifier = Modifier.size(22.dp))
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 5.dp)
        ) {
            Text(
                text = project.name,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${project.layerCount}L",
                style = NumericReadoutStyle.copy(fontSize = 9.sp),
                color = InkMuted,
                maxLines = 1
            )
        }
    }
}

private fun formatRelativeTime(timestampMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "baru saja"
        diffSec < 3600L -> "${diffSec / 60L} mnt lalu"
        diffSec < 86_400L -> "${diffSec / 3600L} jam lalu"
        else -> "${diffSec / 86_400L} hari lalu"
    }
}
