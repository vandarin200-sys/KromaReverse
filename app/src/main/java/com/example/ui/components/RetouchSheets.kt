package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.retouch.DownloadableAiModel
import com.example.engine.retouch.LocalAiModelCatalog
import com.example.engine.retouch.LocalAiModelInfo
import com.example.engine.retouch.LocalAiModelKind
import com.example.engine.retouch.ModelDownloadState
import com.example.engine.retouch.RemoveAlgorithmMode
import com.example.engine.retouch.RemovePreviewState
import com.example.engine.retouch.RemoveProcessingState
import com.example.engine.retouch.RemoveToolSettings
import com.example.engine.retouch.RetouchQualityPreset
import com.example.ui.theme.NumericReadoutStyle
import kotlin.math.roundToInt

/**
 * Crisp non-blurring processing overlay shown while offline Remove / AI Inpainting runs.
 * Keeps the artwork sharp behind a light translucent scrim while clearly showing active engine,
 * current pipeline stage, numeric percentage, and an immediate Cancel button.
 */
@Composable
fun RemoveProcessingOverlay(
    state: RemoveProcessingState,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = state.active,
        enter = fadeIn() + scaleIn(initialScale = 0.94f),
        exit = fadeOut() + scaleOut(targetScale = 0.94f),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.42f))
                .clickable(enabled = true, onClick = {})
                .testTag("remove_processing_overlay"),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(min = 260.dp, max = 330.dp),
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
                tonalElevation = 8.dp,
                shadowElevation = 16.dp,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.indeterminate || state.progress <= 0.01f) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.6.dp,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            } else {
                                CircularProgressIndicator(
                                    progress = { state.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.size(26.dp),
                                    strokeWidth = 2.8.dp,
                                    color = MaterialTheme.colorScheme.secondary,
                                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Menghapus Objek…",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Text(
                                text = state.stageLabel.ifBlank { "Memproses area terpilih…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = if (state.indeterminate) "" else "${(state.progress.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                            style = NumericReadoutStyle.copy(
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }

                    if (state.indeterminate || state.progress <= 0.01f) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            strokeCap = StrokeCap.Round
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { state.progress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = MaterialTheme.colorScheme.secondary,
                            trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            strokeCap = StrokeCap.Round
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (state.engineBadge.isNotBlank()) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                    .border(
                                        0.75.dp,
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                        RoundedCornerShape(999.dp)
                                    )
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoFixHigh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = state.engineBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }

                        if (state.canCancel) {
                            TextButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("remove_cancel_processing_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Batalkan proses",
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Batal")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Contextual bar shown after Remove completes when non-destructive Before/After preview is active.
 */
@Composable
fun RemovePreviewBar(
    preview: RemovePreviewState,
    onToggleCompare: () -> Unit,
    onRerun: () -> Unit,
    onDiscard: () -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(MaterialTheme.colorScheme.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp)
            .testTag("remove_preview_bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Column(modifier = Modifier.padding(end = 4.dp)) {
            Text(
                text = if (preview.showBefore) "Asli (Sebelum)" else "Hasil (Sesudah)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (preview.showBefore) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.secondary
                },
                maxLines = 1
            )
            Text(
                text = "${preview.engineUsed} · ${preview.elapsedMs}ms",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        StudioPillButton(
            text = if (preview.showBefore) "Lihat Hasil" else "Banding",
            selected = preview.showBefore,
            onClick = onToggleCompare,
            tag = "remove_preview_compare_btn"
        )
        StudioPillButton(
            text = "Ulangi",
            selected = false,
            onClick = onRerun,
            tag = "remove_preview_rerun_btn"
        )
        StudioPillButton(
            text = "Batal",
            selected = false,
            onClick = onDiscard,
            tag = "remove_preview_discard_btn",
            destructive = true
        )
        StudioPillButton(
            text = "Simpan",
            selected = true,
            onClick = onCommit,
            tag = "remove_preview_commit_btn"
        )
    }
}

/**
 * Full offline Retouch & Local AI Model settings sheet.
 * Allows switching reconstruction modes, quality budget, mask feather/expand/shrink,
 * Clone/Healing flow & aligned controls, NNAPI toggle, and importing/deleting local
 * `.onnx` (LaMa) or `.krm` models via SAF without broad storage permissions.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetouchSettingsSheet(
    settings: RemoveToolSettings,
    models: List<LocalAiModelInfo>,
    activeOnnxModelId: String?,
    downloadState: ModelDownloadState = ModelDownloadState(),
    onUpdateSettings: (RemoveToolSettings) -> Unit,
    onSelectOnnxModel: (String?) -> Unit,
    onDownloadModel: (DownloadableAiModel) -> Unit = {},
    onCancelDownload: () -> Unit = {},
    onImportModelClick: () -> Unit,
    onDeleteModel: (LocalAiModelInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .testTag("retouch_settings_sheet")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Retouch & AI Lokal",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "100% offline · tanpa cloud atau internet",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("retouch_settings_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {

            // 1. Algorithm Mode
            Text(
                text = "Mode Rekonstruksi",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RemoveAlgorithmMode.entries.chunked(3).forEach { rowModes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowModes.forEach { mode ->
                            val selected = settings.algorithmMode == mode
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onUpdateSettings(settings.copy(algorithmMode = mode)) }
                                    .testTag("retouch_mode_${mode.name.lowercase()}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                border = androidx.compose.foundation.BorderStroke(
                                    if (selected) 1.5.dp else 0.75.dp,
                                    if (selected) {
                                        MaterialTheme.colorScheme.secondary
                                    } else {
                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                                    }
                                )
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    text = settings.algorithmMode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 2. Quality Budget
            Text(
                text = "Kualitas & Anggaran Memori",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RetouchQualityPreset.entries.forEach { preset ->
                    val selected = settings.qualityPreset == preset
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onUpdateSettings(settings.copy(qualityPreset = preset)) }
                            .testTag("retouch_quality_${preset.name.lowercase()}"),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = androidx.compose.foundation.BorderStroke(
                            if (selected) 1.5.dp else 0.75.dp,
                            if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            }
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = preset.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // 3. Mask Feather & Expand/Shrink
            LabeledRetouchSlider(
                label = "Feather Tepi Mask",
                valueText = "${settings.featherPx} px",
                value = settings.featherPx.toFloat(),
                range = 1f..12f,
                onValueChange = { onUpdateSettings(settings.copy(featherPx = it.roundToInt())) },
                tag = "retouch_feather_slider"
            )
            LabeledRetouchSlider(
                label = "Perluas / Ciutkan Mask",
                valueText = if (settings.expandPx > 0) "+${settings.expandPx} px" else "${settings.expandPx} px",
                value = settings.expandPx.toFloat(),
                range = -8f..12f,
                onValueChange = { onUpdateSettings(settings.copy(expandPx = it.roundToInt())) },
                tag = "retouch_expand_slider"
            )
            LabeledRetouchSlider(
                label = "Flow Clone / Healing",
                valueText = "${(settings.cloneFlow * 100f).roundToInt()}%",
                value = settings.cloneFlow,
                range = 0.1f..1f,
                onValueChange = { onUpdateSettings(settings.copy(cloneFlow = it)) },
                tag = "retouch_flow_slider"
            )

            // 4. Toggles
            RetouchToggleRow(
                title = "Pratinjau Sebelum Simpan",
                subtitle = "Bandingkan Sebelum/Sesudah sebelum mengubah layer",
                checked = settings.autoPreviewBeforeCommit,
                onCheckedChange = { onUpdateSettings(settings.copy(autoPreviewBeforeCommit = it)) },
                tag = "retouch_preview_toggle"
            )
            RetouchToggleRow(
                title = "Sampel Semua Layer",
                subtitle = "Gunakan layer terlihat lain sebagai konteks latar",
                checked = settings.sampleAllLayers,
                onCheckedChange = { onUpdateSettings(settings.copy(sampleAllLayers = it)) },
                tag = "retouch_sample_all_toggle"
            )
            RetouchToggleRow(
                title = "Akselerasi GPU/NPU (NNAPI)",
                subtitle = "Opsional untuk model LaMa ONNX; otomatis kembali ke CPU bila tak didukung",
                checked = settings.useNnapi,
                onCheckedChange = { onUpdateSettings(settings.copy(useNnapi = it)) },
                tag = "retouch_nnapi_toggle"
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))

            // 5. Local AI Model Manager
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Model AI Lokal",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                OutlinedButton(
                    onClick = onImportModelClick,
                    modifier = Modifier.testTag("retouch_import_model_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.UploadFile,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Impor File", maxLines = 1)
                }
            }

            LocalAiModelCatalog.entries.forEach { spec ->
                val isInstalled = models.any { it.id == "file:${spec.fileName}" }
                DownloadableModelCard(
                    spec = spec,
                    isInstalled = isInstalled,
                    downloadState = downloadState,
                    onDownloadClick = { onDownloadModel(spec) },
                    onCancelClick = onCancelDownload
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                models.forEach { model ->
                    val isSelected = when (model.kind) {
                        LocalAiModelKind.LAMA_ONNX -> activeOnnxModelId == model.id
                        LocalAiModelKind.KRM_NEURAL -> true
                        LocalAiModelKind.BUILTIN_RUST_HYBRID -> activeOnnxModelId == null
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(enabled = model.kind == LocalAiModelKind.LAMA_ONNX || model.kind == LocalAiModelKind.BUILTIN_RUST_HYBRID) {
                                if (model.kind == LocalAiModelKind.LAMA_ONNX) {
                                    onSelectOnnxModel(model.id)
                                } else {
                                    onSelectOnnxModel(null)
                                }
                            }
                            .testTag("retouch_model_row_${model.id}"),
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        border = androidx.compose.foundation.BorderStroke(
                            if (isSelected) 1.25.dp else 0.75.dp,
                            if (isSelected) {
                                MaterialTheme.colorScheme.secondary
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                            }
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isSelected) Icons.Rounded.CheckCircle else Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = if (isSelected) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(20.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = model.name,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeText = if (model.sizeBytes > 0L) {
                                    val mb = model.sizeBytes / (1024f * 1024f)
                                    " · ${"%.1f".format(mb)} MB"
                                } else {
                                    " · Bawaan"
                                }
                                Text(
                                    text = "${model.kind.label}$sizeText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            if (model.filePath != null) {
                                IconButton(
                                    onClick = { onDeleteModel(model) },
                                    modifier = Modifier.testTag("retouch_delete_model_${model.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Hapus model",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("retouch_settings_done_btn"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                )
            ) {
                Text("Selesai", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun DownloadableModelCard(
    spec: DownloadableAiModel,
    isInstalled: Boolean,
    downloadState: ModelDownloadState,
    onDownloadClick: () -> Unit,
    onCancelClick: () -> Unit,
    tagPrefix: String = "retouch"
) {
    val isDownloadingThis = downloadState.active && downloadState.modelId == spec.id
    val hasErrorThis = !downloadState.active && downloadState.modelId == spec.id && !downloadState.errorMessage.isNullOrBlank()
    val dlMb = downloadState.downloadedBytes / (1024f * 1024f)
    val totalMb = (downloadState.totalBytes.takeIf { it > 0L } ?: (spec.approxSizeMb.toLong() * 1024L * 1024L)) / (1024f * 1024f)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${tagPrefix}_download_card_${spec.id}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = androidx.compose.foundation.BorderStroke(
            width = if (isDownloadingThis) 1.25.dp else 0.75.dp,
            color = if (isDownloadingThis) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isInstalled) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
                    contentDescription = null,
                    tint = if (isInstalled) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = spec.displayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isInstalled) {
                            "Terpasang offline · siap dipakai tanpa internet"
                        } else {
                            "~${spec.approxSizeMb} MB · ${spec.description}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isDownloadingThis) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = downloadState.statusText.ifBlank { "Mengunduh…" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${"%.1f".format(dlMb)} / ${"%.0f".format(totalMb)} MB",
                            style = NumericReadoutStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    LinearProgressIndicator(
                        progress = { downloadState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MaterialTheme.colorScheme.secondary,
                        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                        strokeCap = StrokeCap.Round
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onCancelClick,
                            modifier = Modifier.testTag("${tagPrefix}_cancel_download_btn")
                        ) {
                            Text("Batalkan", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (!isInstalled) {
                if (hasErrorThis) {
                    Text(
                        text = downloadState.errorMessage.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onDownloadClick,
                    enabled = !downloadState.active,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("${tagPrefix}_download_model_btn"),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasErrorThis) "Coba Unduh Lagi (~${spec.approxSizeMb} MB)" else "Unduh Model AI Lokal (~${spec.approxSizeMb} MB)",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun LabeledRetouchSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    tag: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = valueText,
                style = NumericReadoutStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.secondary
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.secondary,
                activeTrackColor = MaterialTheme.colorScheme.secondary,
                inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
        )
    }
}

@Composable
private fun RetouchToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onSecondary,
                checkedTrackColor = MaterialTheme.colorScheme.secondary
            )
        )
    }
}
