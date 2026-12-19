package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
    modifier: Modifier = Modifier
) {
    var showNewCanvasDialog by remember { mutableStateOf(false) }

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
            columns = GridCells.Adaptive(minSize = 156.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Header
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)) {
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
                        text = "${projects.size}",
                        style = NumericReadoutStyle,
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
                        onDelete = { onDeleteProject(project.id) }
                    )
                }
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showNewCanvasDialog) {
        AlertDialog(
            onDismissRequest = { showNewCanvasDialog = false },
            containerColor = StudioCardElevated,
            title = {
                Text("Pilih ukuran kanvas", style = MaterialTheme.typography.titleMedium, color = InkPrimary)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NewCanvasPresets.forEach { preset ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(StudioCard)
                                .clickable {
                                    showNewCanvasDialog = false
                                    onCreateBlank(preset.width, preset.height, "Kanvas ${preset.title}")
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(preset.title, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                            Text(preset.subtitle, style = NumericReadoutStyle, color = InkMuted)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showNewCanvasDialog = false }) {
                    Text("Batal", color = InkSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProjectCard(
    project: ProjectRecord,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbBitmap = remember(project.thumbnailPath, project.updatedAtMs) {
        project.thumbnailPath?.let { path ->
            runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioCard)
            .clickable(onClick = onOpen)
            .testTag("project_card_${project.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.85f)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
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
                Icon(Icons.Rounded.Image, contentDescription = null, tint = InkMuted, modifier = Modifier.size(30.dp))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 2.dp, top = 4.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${project.layerCount} layer · ${formatRelativeTime(project.updatedAtMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 1
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Hapus project",
                    tint = InkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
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
