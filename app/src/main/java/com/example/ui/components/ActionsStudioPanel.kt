package com.example.ui.components

import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.LibraryFilterTab
import com.example.engine.model.LibrarySourceCategory
import com.example.ui.KromaUiState
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.AccentSage
import com.example.ui.theme.AccentSageSoft
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.roundToInt

/**
 * Photoshop-style Actions Studio Panel with Action Sets/Folders, expandable Actions & Steps,
 * Enable/Disable + Interactive Dialog toggle, real-time Record/Stop, Play Step / From Step /
 * Action / Set, ATN v16 & JSON Import/Export, and non-silent Playback Report error banner.
 */
@Composable
fun ActionsStudioPanel(
    state: KromaUiState,
    onSelectSet: (String) -> Unit,
    onToggleExpanded: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onCreateAction: (name: String, folderName: String) -> Unit,
    onRenameAction: (String, String) -> Unit,
    onDuplicateAction: (String) -> Unit,
    onDeleteAction: (String) -> Unit,
    onStartRecording: (String?) -> Unit,
    onStopRecording: () -> Unit,
    onStopPlayback: () -> Unit,
    onRunSet: (String, String?) -> Unit,
    onPlayFolder: (String) -> Unit,
    onRunStep: (String, String) -> Unit,
    onSelectStep: (String?) -> Unit,
    onToggleStep: (String, String) -> Unit,
    onToggleStepDialog: (String, String) -> Unit,
    onMoveStep: (String, String, Int) -> Unit,
    onDeleteStep: (String, String) -> Unit,
    onUpdateStepOp: (String, String, ActionOp, String) -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (LibraryFilterTab) -> Unit,
    onDismissReport: () -> Unit,
    onImportFile: () -> Unit,
    onExportAtn: (String?) -> Unit,
    onExportJson: () -> Unit,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var createDialogOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ActionSet?>(null) }
    var editStepTarget by remember { mutableStateOf<Pair<String, ActionStep>?>(null) }

    val filteredActions = remember(state.actionSets, state.actionSearchQuery, state.actionFilterTab) {
        val q = state.actionSearchQuery.trim().lowercase()
        state.actionSets.filter { set ->
            val matchFilter = when (state.actionFilterTab) {
                LibraryFilterTab.ALL -> true
                LibraryFilterTab.BUILT_IN -> set.category == LibrarySourceCategory.BUILT_IN
                LibraryFilterTab.USER -> set.category == LibrarySourceCategory.USER
                LibraryFilterTab.IMPORTED -> set.category == LibrarySourceCategory.IMPORTED
                LibraryFilterTab.FAVORITES -> set.favorite
                LibraryFilterTab.RECENT -> true
            }
            val matchQuery = q.isEmpty() ||
                set.name.lowercase().contains(q) ||
                set.folderName.lowercase().contains(q) ||
                set.steps.any { it.name.lowercase().contains(q) }
            matchFilter && matchQuery
        }.let { list ->
            if (state.actionFilterTab == LibraryFilterTab.RECENT) list.sortedByDescending { it.createdAtMs } else list
        }
    }

    val groupedByFolder = remember(filteredActions) {
        filteredActions.groupBy { it.folderName.ifBlank { "Default Set" } }
    }

    var showSteps by remember { mutableStateOf(false) }
    val activeSet = state.actionSets.firstOrNull { it.id == state.activeActionSetId }

    Dialog(
        onDismissRequest = { if (showSteps) showSteps = false else onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(StudioBackdrop)
                .padding(12.dp)
                .testTag("actions_studio_screen"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header sama dengan halaman Style
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("actions_close_btn")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup", tint = InkPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Action · ${activeSet?.name ?: "Belum dipilih"}",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeSet?.let { "${it.steps.size} langkah · ${it.folderName}" }
                            ?: "${state.actionSets.size} action",
                        style = NumericReadoutStyle.copy(fontSize = 10.sp),
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                var menuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("actions_more_btn")) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Lainnya", tint = InkPrimary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Impor .atn/.json") }, onClick = { menuOpen = false; onImportFile() })
                        DropdownMenuItem(text = { Text("Ekspor .atn") }, onClick = { menuOpen = false; onExportAtn(state.activeActionSetId) })
                        DropdownMenuItem(text = { Text("Ekspor .json") }, onClick = { menuOpen = false; onExportJson() })
                    }
                }
            }

            // Pengganti area preview: empat tombol besar 2 x 2
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleActionButton("Jalankan", "actions_run_all_btn", Modifier.weight(1f).height(44.dp)) {
                    activeSet?.let { onRunSet(it.id, null) }
                }
                StyleActionButton(
                    if (state.isRecordingAction) "Stop Rekam" else "Rekam",
                    "actions_record_btn",
                    Modifier.weight(1f).height(44.dp)
                ) {
                    if (state.isRecordingAction) onStopRecording() else onStartRecording(state.activeActionSetId)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleActionButton(
                    if (showSteps) "Daftar Action" else "Atur Langkah",
                    "actions_edit_steps_btn",
                    Modifier.weight(1f).height(44.dp)
                ) { showSteps = !showSteps && activeSet != null }
                StyleActionButton("Buat Action", "actions_create_btn", Modifier.weight(1f).height(44.dp)) {
                    createDialogOpen = true
                }
            }

        // Recording or active playback banner
        if (state.isRecordingAction) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AccentCoralSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(AccentCoral))
                Text(
                    "Merekam operasi editing…",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = AccentCoral,
                    modifier = Modifier.weight(1f)
                )
                StudioPillButton(text = "Stop", selected = false, onClick = onStopRecording, tag = "action_stop_rec_banner", destructive = true)
            }
        } else if (state.activePlaybackStepLabel != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AccentSageSoft)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Menjalankan: ${state.activePlaybackStepLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AccentSage,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                StudioPillButton(text = "Stop", selected = false, onClick = onStopPlayback, tag = "action_stop_play_banner")
            }
        }

        // Playback report summary (never hides failures!)
        state.actionPlaybackReport?.let { rep ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (rep.hasFailure) AccentCoralSoft else StudioCardElevated)
                    .border(1.dp, if (rep.hasFailure) AccentCoral else StudioDivider, RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (rep.hasFailure) "Gagal: ${rep.failedStepName}" else "Selesai · ${rep.actionName}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = if (rep.hasFailure) AccentCoral else InkPrimary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onDismissReport, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Tutup laporan", tint = InkSecondary, modifier = Modifier.size(16.dp))
                    }
                }
                Text(
                    text = "Sukses ${rep.executedSteps.size} · Lewati ${rep.skippedSteps.size} · Sisa ${rep.pendingSteps.size} · ${rep.totalDurationMs} ms",
                    style = NumericReadoutStyle.copy(fontSize = 10.sp),
                    color = InkSecondary
                )
                rep.failureReason?.let { reason ->
                    Text(text = "Alasan: $reason", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = AccentCoral)
                }
            }
        }

            // Kartu bawah: semua action, atau langkah action terpilih
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioCard)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (showSteps && activeSet != null) {
                    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        ActionSetCard(
                            set = activeSet.copy(expanded = true),
                            isActive = true,
                            selectedStepId = state.selectedActionStepId,
                            onSelect = {},
                            onToggleExpand = { showSteps = false },
                            onToggleFavorite = { onToggleFavorite(activeSet.id) },
                            onPlay = { onRunSet(activeSet.id, null) },
                            onPlayFromStep = { stepId -> onRunSet(activeSet.id, stepId) },
                            onRename = { renameTarget = activeSet },
                            onDuplicate = { onDuplicateAction(activeSet.id) },
                            onDelete = { showSteps = false; onDeleteAction(activeSet.id) },
                            onExportAtn = { onExportAtn(activeSet.id) },
                            onSelectStep = onSelectStep,
                            onToggleStep = { stepId -> onToggleStep(activeSet.id, stepId) },
                            onToggleStepDialog = { stepId -> onToggleStepDialog(activeSet.id, stepId) },
                            onRunStep = { stepId -> onRunStep(activeSet.id, stepId) },
                            onEditStep = { st -> editStepTarget = activeSet.id to st },
                            onMoveStep = { stepId, d -> onMoveStep(activeSet.id, stepId, d) },
                            onDeleteStep = { stepId -> onDeleteStep(activeSet.id, stepId) }
                        )
                    }
                } else {
                    OutlinedTextField(
                        value = state.actionSearchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        placeholder = { Text("Cari action (${state.actionSets.size})...", fontSize = 12.sp, color = InkMuted) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = InkPrimary),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentIvory,
                            unfocusedBorderColor = StudioDivider,
                            focusedContainerColor = StudioBackdrop,
                            unfocusedContainerColor = StudioBackdrop
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("actions_search_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LibraryFilterTab.entries.forEach { tab ->
                            StudioPillButton(
                                text = tab.label,
                                selected = state.actionFilterTab == tab,
                                onClick = { onFilterChange(tab) },
                                tag = "action_filter_${tab.name.lowercase()}"
                            )
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier.fillMaxWidth().weight(1f).testTag("actions_grid"),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        groupedByFolder.forEach { (folderName, sets) ->
                            item(key = "folder_$folderName", span = { GridItemSpan(maxLineSpan) }) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "$folderName · ${sets.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = InkMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { onPlayFolder(folderName) },
                                        modifier = Modifier.size(32.dp).testTag("play_folder_${folderName.replace(' ', '_')}")
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Jalankan seluruh set", tint = InkSecondary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            items(sets, key = { it.id }) { set ->
                                ActionTile(
                                    set = set,
                                    isActive = set.id == state.activeActionSetId,
                                    onSelect = { onSelectSet(set.id) },
                                    onOpen = { onSelectSet(set.id); showSteps = true }
                                )
                            }
                        }
                    }
                    if (groupedByFolder.isEmpty()) {
                        Text("Tidak ada action yang cocok.", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    }
                }
            }
        }
    }

    if (createDialogOpen) {
        var name by remember { mutableStateOf("Action Baru") }
        var folder by remember { mutableStateOf("User Actions") }
        AlertDialog(
            onDismissRequest = { createDialogOpen = false },
            containerColor = StudioSheet,
            title = { Text("Action Baru", color = InkPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Nama Action", color = InkSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                    )
                    OutlinedTextField(
                        value = folder,
                        onValueChange = { folder = it },
                        label = { Text("Folder / Set", color = InkSecondary) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onCreateAction(name, folder)
                    createDialogOpen = false
                }) { Text("Buat", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { createDialogOpen = false }) { Text("Batal", color = InkSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        var nextName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioSheet,
            title = { Text("Ganti Nama Action", color = InkPrimary) },
            text = {
                OutlinedTextField(
                    value = nextName,
                    onValueChange = { nextName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onRenameAction(target.id, nextName)
                    renameTarget = null
                }) { Text("Simpan", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal", color = InkSecondary) }
            }
        )
    }

    editStepTarget?.let { (setId, step) ->
        StepParamEditorDialog(
            step = step,
            onApply = { newOp, summary ->
                onUpdateStepOp(setId, step.id, newOp, summary)
                editStepTarget = null
            },
            onDismiss = { editStepTarget = null }
        )
    }
}

/** Ubin action bergaya ubin style: ketuk untuk memilih, tahan untuk membuka langkahnya. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ActionTile(
    set: ActionSet,
    isActive: Boolean,
    onSelect: () -> Unit,
    onOpen: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onSelect, onLongClick = onOpen)
            .testTag("action_tile_${set.id}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isActive) StudioCardElevated else StudioCard)
                .border(
                    if (isActive) 1.5.dp else 1.dp,
                    if (isActive) AccentIvory else StudioDivider,
                    RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(22.dp))
                Text("${set.steps.size}", style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkMuted)
            }
            if (set.favorite) {
                Icon(
                    Icons.Rounded.Star,
                    contentDescription = "Favorit",
                    tint = AccentIvory,
                    modifier = Modifier.align(Alignment.TopEnd).padding(5.dp).size(11.dp)
                )
            }
        }
        Text(
            text = set.name,
            style = NumericReadoutStyle.copy(fontSize = 10.sp),
            color = if (isActive) InkPrimary else InkSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionSetCard(
    set: ActionSet,
    isActive: Boolean,
    selectedStepId: String?,
    onSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlay: () -> Unit,
    onPlayFromStep: (String) -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onExportAtn: () -> Unit,
    onSelectStep: (String?) -> Unit,
    onToggleStep: (String) -> Unit,
    onToggleStepDialog: (String) -> Unit,
    onRunStep: (String) -> Unit,
    onEditStep: (ActionStep) -> Unit,
    onMoveStep: (String, Int) -> Unit,
    onDeleteStep: (String) -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) StudioCardElevated else StudioCard)
            .border(1.dp, if (isActive) AccentIvory.copy(alpha = 0.45f) else StudioDivider, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onSelect() }
                .padding(start = 2.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleExpand) {
                Icon(
                    if (set.expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                    contentDescription = "Expand action",
                    tint = InkSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = set.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${set.steps.size} langkah · ${set.category.label}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 1
                )
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    if (set.favorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "Favorit",
                    tint = if (set.favorite) AccentIvory else InkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onPlay) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Jalankan action", tint = AccentSage, modifier = Modifier.size(20.dp))
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Menu action", tint = InkSecondary, modifier = Modifier.size(18.dp))
                }
                DropdownMenu(
                    expanded = menuOpen,
                    onDismissRequest = { menuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    DropdownMenuItem(text = { Text("Ganti nama", color = InkPrimary) }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Duplikat", color = InkPrimary) }, onClick = { menuOpen = false; onDuplicate() })
                    DropdownMenuItem(text = { Text("Ekspor .atn", color = InkPrimary) }, onClick = { menuOpen = false; onExportAtn() })
                    DropdownMenuItem(text = { Text("Hapus", color = AccentCoral) }, onClick = { menuOpen = false; onDelete() })
                }
            }
        }

        if (set.expanded) {
            if (set.steps.isEmpty()) {
                Text(
                    text = "Belum ada langkah — tekan ● untuk mulai merekam.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    modifier = Modifier.padding(start = 42.dp, bottom = 8.dp, end = 12.dp)
                )
            } else {
                set.steps.forEachIndexed { idx, step ->
                    val stepSelected = step.id == selectedStepId
                    val statusColor = when (step.status) {
                        ActionStepStatus.EXECUTED, ActionStepStatus.EMULATED -> AccentSage
                        ActionStepStatus.ERROR -> AccentCoral
                        ActionStepStatus.SKIPPED_FALLBACK -> AccentIvory
                        ActionStepStatus.IDLE -> InkMuted
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (stepSelected) AccentIvory.copy(alpha = 0.09f) else Color.Transparent)
                            .clickable { onSelectStep(step.id) }
                            .padding(start = 12.dp, end = 4.dp, top = 1.dp, bottom = 1.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onToggleStep(step.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                if (step.enabled) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
                                contentDescription = "Aktifkan langkah",
                                tint = if (step.enabled) AccentIvory else InkMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clickable { onToggleStepDialog(step.id) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Tune,
                                contentDescription = "Dialog interaktif",
                                tint = if (step.withDialog) AccentCoral else InkMuted,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = step.name,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = if (step.enabled) InkPrimary else InkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val sub = buildString {
                                if (step.paramsSummary.isNotBlank()) append(step.paramsSummary)
                                if (step.lastDurationMs > 0L) {
                                    if (isNotEmpty()) append(" · ")
                                    append("${step.lastDurationMs}ms")
                                }
                                if (step.lastError != null) append(" · ${step.lastError}")
                            }
                            if (sub.isNotBlank()) {
                                Text(sub, style = NumericReadoutStyle.copy(fontSize = 9.sp), color = if (step.lastError != null) AccentCoral else InkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (step.status != ActionStepStatus.IDLE) {
                            Text(step.status.badge, style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp), color = statusColor, modifier = Modifier.padding(end = 2.dp))
                        }
                        if (stepSelected) {
                            IconButton(onClick = { onRunStep(step.id) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Jalankan 1 langkah", tint = AccentSage, modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onEditStep(step) }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit parameter", tint = AccentIvory, modifier = Modifier.size(15.dp))
                            }
                            if (idx > 0) {
                                IconButton(onClick = { onMoveStep(step.id, -1) }) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Naik", tint = InkSecondary, modifier = Modifier.size(15.dp))
                                }
                            }
                            if (idx < set.steps.lastIndex) {
                                IconButton(onClick = { onMoveStep(step.id, 1) }) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Turun", tint = InkSecondary, modifier = Modifier.size(15.dp))
                                }
                            }
                            IconButton(onClick = { onDeleteStep(step.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus langkah", tint = AccentCoral, modifier = Modifier.size(15.dp))
                            }
                        } else {
                            IconButton(onClick = { onPlayFromStep(step.id) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Jalankan dari sini", tint = InkMuted, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun StepParamEditorDialog(
    step: ActionStep,
    onApply: (ActionOp, String) -> Unit,
    onDismiss: () -> Unit
) {
    val op = step.op
    var v1 by remember(step.id) {
        mutableFloatStateOf(
            when (op) {
                is ActionOp.AddExposure -> op.ev
                is ActionOp.AddContrast -> op.delta
                is ActionOp.SetSaturation -> op.sat
                is ActionOp.SetVibrance -> op.vibrance
                is ActionOp.AddGrain -> op.amount
                is ActionOp.AddVignette -> op.amount
                is ActionOp.SetLayerOpacity -> op.opacity
                is ActionOp.GaussianBlur -> op.radiusPx
                is ActionOp.Sharpen -> op.amount
                else -> 0f
            }
        )
    }

    val config: Triple<String, ClosedFloatingPointRange<Float>, (Float) -> Pair<ActionOp, String>>? = when (op) {
        is ActionOp.AddExposure -> Triple("Exposure (EV)", -2f..2f) { ActionOp.AddExposure(it) to String.format("%+.2f EV", it) }
        is ActionOp.AddContrast -> Triple("Contrast", -1f..1f) { ActionOp.AddContrast(it) to String.format("%+.2f", it) }
        is ActionOp.SetSaturation -> Triple("Saturation", -1f..1f) { ActionOp.SetSaturation(it) to String.format("%+.2f", it) }
        is ActionOp.SetVibrance -> Triple("Vibrance", -1f..1f) { ActionOp.SetVibrance(it) to String.format("%+.2f", it) }
        is ActionOp.AddGrain -> Triple("Grain", 0f..1f) { ActionOp.AddGrain(it) to "${(it * 100).roundToInt()}%" }
        is ActionOp.AddVignette -> Triple("Vignette", 0f..1f) { ActionOp.AddVignette(it) to "${(it * 100).roundToInt()}%" }
        is ActionOp.SetLayerOpacity -> Triple("Opacity", 0f..1f) { ActionOp.SetLayerOpacity(it) to "${(it * 100).roundToInt()}%" }
        is ActionOp.GaussianBlur -> Triple("Blur Radius (px)", 0.5f..25f) { ActionOp.GaussianBlur(it) to "${it.roundToInt()} px" }
        is ActionOp.Sharpen -> Triple("Sharpen", 0f..2f) { ActionOp.Sharpen(it) to String.format("%.2f", it) }
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioSheet,
        title = { Text(step.name, color = InkPrimary) },
        text = {
            if (config == null) {
                Text("Langkah '${step.eventId}' tidak memiliki parameter numerik untuk diubah.", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(config.first, style = MaterialTheme.typography.labelMedium, color = InkSecondary)
                    Slider(
                        value = v1.coerceIn(config.second.start, config.second.endInclusive),
                        onValueChange = { v1 = it },
                        valueRange = config.second,
                        colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider)
                    )
                    Text(config.third(v1).second, style = NumericReadoutStyle, color = InkPrimary)
                }
            }
        },
        confirmButton = {
            if (config != null) {
                TextButton(onClick = {
                    val (nextOp, sum) = config.third(v1)
                    onApply(nextOp, sum)
                }) { Text("Simpan", color = AccentIvory) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup", color = InkSecondary) }
        }
    )
}
