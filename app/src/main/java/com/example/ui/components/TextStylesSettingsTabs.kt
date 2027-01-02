package com.example.ui.components

import androidx.compose.material.icons.rounded.Search
import com.example.engine.data.FontFinderMatcher
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextStylePreset
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import kotlin.math.roundToInt

/** Combined "Gaya Teks" tab: single unified tool managing both text style presets and their prefix rules. */
@Composable
fun TextStyleHubTab(
    tm: TextManagementState,
    activeText: TextBoxState,
    callbacks: TextManagementCallbacks
) {
    TextStylesManagerTab(tm = tm, activeText = activeText, callbacks = callbacks)
}

/**
 * Single unified Text Style & Prefix Manager.
 * Every preset owns its typography, folder, effects, AND prefix rule(s) (including active/ignore
 * toggles and script highlight color) inside one list and one editor — no separate Prefix tool.
 */
@Composable
fun TextStylesManagerTab(
    tm: TextManagementState,
    activeText: TextBoxState,
    callbacks: TextManagementCallbacks
) {
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showCopyFromCanvas by remember { mutableStateOf(false) }
    var showUrlImportDialog by remember { mutableStateOf(false) }
    var copyStyleName by remember { mutableStateOf("") }
    var editingStyleId by remember { mutableStateOf<String?>(null) }

    var draggingStyleId by remember { mutableStateOf<String?>(null) }
    var dragAccumY by remember { mutableFloatStateOf(0f) }

    val sortedStyles = remember(tm.stylePresets, tm.selectedFolderId) {
        val all = tm.stylePresets.sortedBy { it.sortOrder }
        val sel = tm.selectedFolderId ?: return@remember all
        val childIds = tm.styleFolders.filter { it.parentId == sel }.map { it.id }.toSet()
        all.filter { it.folderId == sel || it.folderId in childIds }
    }

    val styleIds = remember(tm.stylePresets) { tm.stylePresets.map { it.id }.toSet() }
    val unlinkedImportedPrefixes = remember(tm.prefixes, styleIds, tm.selectedFolderId) {
        if (tm.selectedFolderId != null) emptyList()
        else tm.prefixes.filter { it.styleId == null || it.styleId !in styleIds }
    }

    val editingStyle = editingStyleId?.let { id -> tm.stylePresets.firstOrNull { it.id == id } }

    fun createNewStyle() {
        val created = TextStylePreset(
            name = "Gaya ${tm.stylePresets.size + 1}",
            folderId = tm.selectedFolderId,
            sortOrder = tm.stylePresets.size,
            textColor = activeText.textColor,
            fontOption = activeText.fontOption
        )
        callbacks.onUpsertStyle(created)
        editingStyleId = created.id
    }

    fun promotePrefixToStyle(prefix: TextScriptPrefix) {
        val created = TextStylePreset(
            name = prefix.description.ifBlank { prefix.prefix.trimEnd(':').ifBlank { prefix.prefix } },
            folderId = null,
            sortOrder = tm.stylePresets.size,
            assignedPrefix = prefix.prefix,
            textColor = activeText.textColor,
            fontOption = activeText.fontOption
        )
        callbacks.onUpsertStyle(created)
        callbacks.onUpdatePrefix(prefix.copy(styleId = created.id))
        editingStyleId = created.id
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Single unified toolbar (no separate Prefix button)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmActionChip(
                label = "Baru",
                icon = Icons.Rounded.Add,
                selected = true,
                accent = AccentCoral,
                testTag = "styles_new_btn",
                onClick = ::createNewStyle
            )
            TmActionChip(
                label = "Salin Layer",
                icon = Icons.Rounded.Colorize,
                selected = showCopyFromCanvas,
                testTag = "styles_copy_canvas_btn"
            ) {
                showCopyFromCanvas = !showCopyFromCanvas
                if (showCopyFromCanvas) showNewFolder = false
            }
            TmActionChip(
                label = "Folder",
                icon = Icons.Rounded.CreateNewFolder,
                selected = showNewFolder,
                testTag = "styles_new_folder_btn"
            ) {
                showNewFolder = !showNewFolder
                if (showNewFolder) showCopyFromCanvas = false
            }
            TmActionChip(
                label = "Impor JSON",
                icon = Icons.Rounded.FileOpen,
                testTag = "styles_import_json",
                onClick = callbacks.onImportStylesJson
            )
            TmActionChip(
                label = "Link / JSON",
                icon = Icons.Rounded.ContentCopy,
                testTag = "styles_import_url"
            ) { showUrlImportDialog = true }
            TmActionChip(
                label = "Ekspor",
                icon = Icons.Rounded.Download,
                testTag = "styles_export_json",
                onClick = callbacks.onExportStylesJson
            )
        }

        if (showNewFolder) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TmInputBox(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    placeholder = if (tm.selectedFolderId != null) "Nama subfolder..." else "Nama folder...",
                    modifier = Modifier.weight(1f),
                    testTag = "styles_folder_input"
                )
                TmActionChip(label = "Buat", selected = true, testTag = "styles_folder_create_btn") {
                    if (newFolderName.isNotBlank()) {
                        callbacks.onAddFolder(newFolderName.trim(), tm.selectedFolderId)
                        newFolderName = ""
                        showNewFolder = false
                    }
                }
            }
        }

        if (showCopyFromCanvas) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                TmInputBox(
                    value = copyStyleName,
                    onValueChange = { copyStyleName = it },
                    placeholder = "Nama gaya dari layer aktif...",
                    modifier = Modifier.weight(1f),
                    testTag = "styles_copy_name_input"
                )
                TmActionChip(label = "Simpan", selected = true, testTag = "styles_copy_save_btn") {
                    callbacks.onCopyStyleFromCanvas(copyStyleName.ifBlank { "Gaya Canvas" }, tm.selectedFolderId)
                    copyStyleName = ""
                    showCopyFromCanvas = false
                }
            }
        }

        // Folder chips (only when folders exist so the panel stays clean when empty)
        if (tm.styleFolders.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TmActionChip(
                    label = "Semua",
                    selected = tm.selectedFolderId == null,
                    testTag = "styles_folder_all"
                ) { callbacks.onSelectFolder(null) }
                tm.styleFolders.sortedBy { it.sortOrder }.forEach { fld ->
                    val isChild = fld.parentId != null
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TmActionChip(
                            label = if (isChild) "↳ ${fld.name}" else fld.name,
                            icon = Icons.Rounded.Folder,
                            selected = tm.selectedFolderId == fld.id,
                            testTag = "styles_folder_${fld.id}"
                        ) { callbacks.onSelectFolder(fld.id) }
                        if (tm.selectedFolderId == fld.id) {
                            IconButton(
                                onClick = { callbacks.onDeleteFolder(fld.id) },
                                modifier = Modifier.testTag("styles_delete_folder_${fld.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Hapus folder ${fld.name}",
                                    tint = AccentCoral,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        MissingFontsCard(tm.stylePresets, callbacks)

        // Single unified editor for both Style typography AND Prefix rules
        if (editingStyle != null) {
            val linkedToEditing = remember(tm.prefixes, editingStyle.id) {
                tm.prefixes.filter { it.styleId == editingStyle.id }
            }
            val editIndex = sortedStyles.indexOfFirst { it.id == editingStyle.id }
            StylePresetEditorCard(
                preset = editingStyle,
                linkedPrefixes = linkedToEditing,
                canMoveUp = editIndex > 0,
                canMoveDown = editIndex in 0 until sortedStyles.lastIndex,
                onSave = { callbacks.onUpsertStyle(it) },
                onApply = { callbacks.onApplyStyle(editingStyle.id) },
                onMoveUp = {
                    if (editIndex > 0) callbacks.onReorderStyle(editingStyle.id, sortedStyles[editIndex - 1].id)
                },
                onMoveDown = {
                    if (editIndex in 0 until sortedStyles.lastIndex) {
                        callbacks.onReorderStyle(editingStyle.id, sortedStyles[editIndex + 1].id)
                    }
                },
                onAddPrefix = { token, colorArgb, ignored ->
                    callbacks.onAddPrefix(
                        TextScriptPrefix(
                            prefix = token,
                            styleId = editingStyle.id,
                            colorArgb = colorArgb,
                            enabled = true,
                            ignored = ignored
                        )
                    )
                    if (editingStyle.assignedPrefix.isBlank()) {
                        callbacks.onUpsertStyle(editingStyle.copy(assignedPrefix = token))
                    }
                },
                onUpdatePrefix = { updated -> callbacks.onUpdatePrefix(updated) },
                onDeletePrefix = { p ->
                    callbacks.onDeletePrefix(p.id)
                    if (p.prefix.equals(editingStyle.assignedPrefix.trim(), ignoreCase = true)) {
                        val fallback = linkedToEditing.firstOrNull { it.id != p.id }?.prefix.orEmpty()
                        callbacks.onUpsertStyle(editingStyle.copy(assignedPrefix = fallback))
                    }
                },
                onClose = { editingStyleId = null }
            )
        }

        // Empty state (single unified message)
        if (sortedStyles.isEmpty() && unlinkedImportedPrefixes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (tm.selectedFolderId != null) {
                        "Folder ini belum berisi gaya teks."
                    } else {
                        "Belum ada gaya teks."
                    },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary
                )
                Text(
                    text = "Buat gaya teks sekaligus atur prefix-nya di satu tempat, atau impor dari file JSON.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 16.sp),
                    color = InkMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TmActionChip(
                        label = "Buat Gaya",
                        icon = Icons.Rounded.Add,
                        selected = true,
                        accent = AccentCoral,
                        testTag = "styles_empty_new_btn",
                        onClick = ::createNewStyle
                    )
                    TmActionChip(
                        label = "Impor JSON",
                        icon = Icons.Rounded.FileOpen,
                        testTag = "styles_empty_import_btn",
                        onClick = callbacks.onImportStylesJson
                    )
                }
            }
        }

        // Unified card list: every Text Style shows its linked Prefix badges inside the same card
        sortedStyles.forEachIndexed { idx, st ->
            val isDragging = draggingStyleId == st.id
            val isEditing = editingStyleId == st.id
            val linkedPrefixes = remember(tm.prefixes, st.id) {
                tm.prefixes.filter { it.styleId == st.id }
            }
            val anyIgnored = linkedPrefixes.isNotEmpty() && linkedPrefixes.all { it.ignored }
            val allDisabled = linkedPrefixes.isNotEmpty() && linkedPrefixes.none { it.enabled }
            val prefixSwatchColor = linkedPrefixes.firstOrNull { it.enabled }?.colorArgb
                ?: linkedPrefixes.firstOrNull()?.colorArgb

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, if (isDragging) dragAccumY.roundToInt() else 0) }
                    .zIndex(if (isDragging) 4f else 0f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isDragging) StudioCardElevated else StudioCard)
                    .border(
                        1.dp,
                        if (isDragging || isEditing) AccentCoral else StudioDivider,
                        RoundedCornerShape(10.dp)
                    )
                    .padding(start = 2.dp, end = 2.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("style_preset_row_${st.id}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.DragHandle,
                    contentDescription = "Tahan dan seret untuk mengurutkan ${st.name}",
                    tint = if (isDragging) AccentCoral else InkMuted,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .padding(horizontal = 6.dp)
                        .pointerInput(st.id, sortedStyles) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    draggingStyleId = st.id
                                    dragAccumY = 0f
                                },
                                onDragEnd = {
                                    draggingStyleId = null
                                    dragAccumY = 0f
                                },
                                onDragCancel = {
                                    draggingStyleId = null
                                    dragAccumY = 0f
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    dragAccumY += dragAmount.y
                                    val rowStepPx = 120f
                                    if (dragAccumY > rowStepPx && idx < sortedStyles.lastIndex) {
                                        callbacks.onReorderStyle(st.id, sortedStyles[idx + 1].id)
                                        dragAccumY = 0f
                                    } else if (dragAccumY < -rowStepPx && idx > 0) {
                                        callbacks.onReorderStyle(st.id, sortedStyles[idx - 1].id)
                                        dragAccumY = 0f
                                    }
                                }
                            )
                        }
                )
                val swatchFill = prefixSwatchColor?.let {
                    Color(it).copy(alpha = if (allDisabled) 0.4f else 1f)
                } ?: StudioBackdrop
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(swatchFill)
                        .border(1.dp, StudioDivider, CircleShape)
                )
                Spacer(Modifier.width(9.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { callbacks.onApplyStyle(st.id) },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = st.name,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (allDisabled) InkMuted else InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (anyIgnored) {
                            Text(
                                text = "ABAI",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = AccentCoral,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(AccentCoralSoft)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    val fontLabel = st.customFontName ?: st.fontOption.label
                    val fontMissing = st.customFontId == null && !st.customFontName.isNullOrBlank()
                    val info = buildString {
                        if (anyIgnored) {
                            append("Diabaikan saat masuk antrean")
                        } else {
                            append(fontLabel)
                            if (fontMissing) append(" *")
                            append(" · ${st.fontSizePx.roundToInt()}px")
                            if (st.allCaps) append(" · TT")
                        }
                    }
                    Text(
                        text = info,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (fontMissing && !anyIgnored) AccentCoral.copy(alpha = 0.85f) else InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (linkedPrefixes.isNotEmpty() || st.assignedPrefix.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (linkedPrefixes.isNotEmpty()) {
                                linkedPrefixes.forEach { lp ->
                                    LinkedPrefixBadge(
                                        prefix = lp.prefix,
                                        colorArgb = lp.colorArgb,
                                        enabled = lp.enabled,
                                        ignored = lp.ignored,
                                        onClick = { editingStyleId = st.id }
                                    )
                                }
                            } else {
                                LinkedPrefixBadge(
                                    prefix = st.assignedPrefix,
                                    colorArgb = prefixSwatchColor ?: PrefixSwatchColors.first(),
                                    enabled = true,
                                    ignored = false,
                                    onClick = { editingStyleId = st.id }
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = { callbacks.onApplyStyle(st.id) },
                    modifier = Modifier.testTag("style_play_${st.id}")
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = "Terapkan gaya ${st.name}",
                        tint = AccentCoral,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { editingStyleId = if (isEditing) null else st.id },
                    modifier = Modifier.testTag("style_edit_${st.id}")
                ) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Edit gaya ${st.name}",
                        tint = if (isEditing) AccentCoral else InkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(onClick = { callbacks.onDuplicateStyle(st.id) }) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = "Duplikasi gaya ${st.name}",
                        tint = InkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                IconButton(
                    onClick = {
                        linkedPrefixes.forEach { callbacks.onDeletePrefix(it.id) }
                        callbacks.onDeleteStyle(st.id)
                        if (editingStyleId == st.id) editingStyleId = null
                    },
                    modifier = Modifier.testTag("style_delete_${st.id}")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Hapus gaya ${st.name}",
                        tint = AccentCoral,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Seamless handling for any unlinked prefix brought in via external JSON import — no separate section header
        unlinkedImportedPrefixes.forEach { p ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                    .padding(start = 12.dp, end = 2.dp, top = 5.dp, bottom = 5.dp)
                    .testTag("style_unlinked_prefix_${p.id}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Color(p.colorArgb).copy(alpha = if (p.enabled) 1f else 0.4f))
                        .border(1.dp, StudioDivider, CircleShape)
                )
                Spacer(Modifier.width(9.dp))
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { promotePrefixToStyle(p) },
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = p.prefix,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (p.enabled) InkPrimary else InkMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (p.ignored) {
                            Text(
                                text = "ABAI",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = AccentCoral,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(AccentCoralSoft)
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = p.description.ifBlank { "Ketuk edit untuk melengkapi gaya teks" },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = { callbacks.onApplyPrefix(p.id) }) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = "Terapkan ${p.prefix}", tint = AccentCoral, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = { promotePrefixToStyle(p) }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${p.prefix}", tint = InkSecondary, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { callbacks.onDeletePrefix(p.id) }) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus ${p.prefix}", tint = AccentCoral, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    if (showUrlImportDialog) {
        ImportStyleUrlDialog(
            onImport = callbacks.onImportStylesFromUrl,
            onDismiss = { showUrlImportDialog = false }
        )
    }
}

@Composable
private fun LinkedPrefixBadge(
    prefix: String,
    colorArgb: Int,
    enabled: Boolean,
    ignored: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(StudioBackdrop)
            .border(1.dp, StudioDivider, RoundedCornerShape(5.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(Color(colorArgb).copy(alpha = if (enabled) 1f else 0.4f))
        )
        Text(
            text = if (ignored) "$prefix · ABAI" else prefix,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
            color = if (enabled) InkSecondary else InkMuted,
            maxLines = 1
        )
    }
}

/** Lists fonts that styles ask for but are not installed, with Font FindeR suggestions. */
@Composable
private fun MissingFontsCard(styles: List<TextStylePreset>, callbacks: TextManagementCallbacks) {
    val missing = styles.filter { it.customFontId == null }
        .mapNotNull { it.customFontName?.takeIf { name -> name.isNotBlank() && !FontFinderMatcher.isGeneric(name) } }
        .distinct()
    if (missing.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioCard)
            .border(1.dp, AccentCoral, RoundedCornerShape(8.dp))
            .padding(8.dp)
            .testTag("missing_fonts_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text("${missing.size} fon belum terpasang", style = MaterialTheme.typography.labelSmall, color = AccentCoral)
        TmActionChip(label = "Cari di Font FindeR", icon = Icons.Rounded.Search, testTag = "missing_fonts_search") {
            callbacks.onFindMissingFonts(missing)
        }
        missing.forEach { name ->
            val lookup = callbacks.missingFontLookups[name]
            val candidateName = lookup?.candidateName
            val exact = lookup?.exact == true
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.bodySmall, color = InkPrimary, maxLines = 1)
                    val note = when {
                        lookup == null -> null
                        lookup.searching -> "Mencari..."
                        lookup.installing -> "Memasang..."
                        lookup.message != null -> lookup.message
                        candidateName != null -> {
                            val provider = lookup.openMatch?.result?.provider ?: "Font FindeR"
                            if (exact) "Ditemukan: $candidateName ($provider)" else "Mirip: $candidateName ($provider)"
                        }
                        else -> null
                    }
                    if (note != null) {
                        Text(note, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = InkSecondary)
                    }
                }
                if (lookup != null && lookup.hasInstall && !lookup.installing) {
                    TmActionChip(label = "Pasang", selected = exact, testTag = "missing_font_install") {
                        callbacks.onInstallMissingFont(name)
                    }
                }
            }
        }
    }
}

/** Single unified editor combining Text Style name, Prefix rules (color, active, ignore), typography, and effects. */
@Composable
private fun StylePresetEditorCard(
    preset: TextStylePreset,
    linkedPrefixes: List<TextScriptPrefix>,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSave: (TextStylePreset) -> Unit,
    onApply: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onAddPrefix: (token: String, colorArgb: Int, ignored: Boolean) -> Unit,
    onUpdatePrefix: (TextScriptPrefix) -> Unit,
    onDeletePrefix: (TextScriptPrefix) -> Unit,
    onClose: () -> Unit
) {
    var nameDraft by remember(preset.id) { mutableStateOf(preset.name) }
    var newPrefixToken by remember(preset.id) { mutableStateOf("") }
    var showPrefixColorPicker by remember(preset.id) { mutableStateOf(false) }
    var pendingPrefixColor by remember(preset.id) {
        mutableStateOf(linkedPrefixes.firstOrNull()?.colorArgb ?: PrefixSwatchColors.first())
    }
    var pendingIgnored by remember(preset.id) {
        mutableStateOf(linkedPrefixes.firstOrNull()?.ignored ?: false)
    }
    val allEnabled = linkedPrefixes.isEmpty() || linkedPrefixes.any { it.enabled }
    val allIgnored = linkedPrefixes.isNotEmpty() && linkedPrefixes.all { it.ignored }
    val markerColor = linkedPrefixes.firstOrNull()?.colorArgb ?: pendingPrefixColor

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioCard)
            .border(1.dp, AccentCoral.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("style_editor_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header + actions
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "Edit Gaya Teks",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = InkPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TmActionChip(
                    label = "Pakai",
                    selected = true,
                    accent = AccentCoral,
                    testTag = "style_editor_apply",
                    onClick = onApply
                )
                TmActionChip(
                    label = "Tutup",
                    testTag = "style_editor_close",
                    onClick = onClose
                )
            }
        }

        // Direct inline Name input
        TmInputBox(
            value = nameDraft,
            onValueChange = { next ->
                nameDraft = next
                if (next.isNotBlank()) onSave(preset.copy(name = next.trim()))
            },
            placeholder = "Nama gaya teks...",
            testTag = "style_editor_name"
        )

        // Merged Prefix controls right inside the same editor
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TmSectionLabel("Prefix & Deteksi Naskah")
            if (linkedPrefixes.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    linkedPrefixes.forEach { lp ->
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(StudioBackdrop)
                                .border(1.dp, StudioDivider, RoundedCornerShape(7.dp))
                                .padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(Color(lp.colorArgb).copy(alpha = if (lp.enabled) 1f else 0.4f))
                            )
                            Text(
                                text = lp.prefix,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = if (lp.enabled) InkPrimary else InkMuted,
                                maxLines = 1
                            )
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .clickable { onDeletePrefix(lp) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Hapus prefix ${lp.prefix}",
                                    tint = InkMuted,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TmInputBox(
                    value = newPrefixToken,
                    onValueChange = { newPrefixToken = it },
                    placeholder = "Tambah prefix (mis. REG:, SHOUT:, //)",
                    modifier = Modifier.weight(1f),
                    testTag = "style_editor_prefix"
                )
                TmActionChip(
                    label = "Tambah",
                    icon = Icons.Rounded.Add,
                    selected = newPrefixToken.isNotBlank(),
                    testTag = "style_editor_prefix_add"
                ) {
                    val clean = newPrefixToken.trim()
                    if (clean.isNotEmpty()) {
                        onAddPrefix(clean, markerColor, pendingIgnored)
                        newPrefixToken = ""
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(Color(markerColor))
                        .border(1.dp, StudioDivider, CircleShape)
                        .clickable { showPrefixColorPicker = true }
                )
                TmActionChip(
                    label = "Warna",
                    testTag = "style_editor_prefix_color"
                ) { showPrefixColorPicker = true }
                TmActionChip(
                    label = if (allEnabled) "Aktif" else "Nonaktif",
                    selected = allEnabled,
                    testTag = "style_editor_prefix_enabled"
                ) {
                    val target = !allEnabled
                    linkedPrefixes.forEach { onUpdatePrefix(it.copy(enabled = target)) }
                }
                TmActionChip(
                    label = "Abaikan",
                    selected = if (linkedPrefixes.isNotEmpty()) allIgnored else pendingIgnored,
                    accent = AccentCoral,
                    testTag = "style_editor_prefix_ignore"
                ) {
                    val next = !(if (linkedPrefixes.isNotEmpty()) allIgnored else pendingIgnored)
                    pendingIgnored = next
                    linkedPrefixes.forEach { onUpdatePrefix(it.copy(ignored = next)) }
                }
            }
        }

        HorizontalDivider(color = StudioDivider)

        // Typography controls
        var fontMenuOpen by remember { mutableStateOf(false) }
        CharacterPanel(
            values = preset.toCharacter(),
            fontName = preset.customFontName ?: preset.fontOption.label,
            onFontClick = { fontMenuOpen = true },
            onChange = { change -> onSave(preset.withCharacter(change(preset.toCharacter()))) },
            scaleRange = 0.5f..2f,
            fontMenu = {
                DropdownMenu(expanded = fontMenuOpen, onDismissRequest = { fontMenuOpen = false }) {
                    TextFontOption.entries.forEach { opt ->
                        DropdownMenuItem(text = { Text(opt.label) }, onClick = {
                            fontMenuOpen = false
                            onSave(preset.copy(fontOption = opt, customFontId = null, customFontName = null))
                        })
                    }
                }
            }
        )

        if (!preset.customFontName.isNullOrBlank()) {
            val missing = preset.customFontId == null
            Text(
                text = if (missing) {
                    "Fon asli: ${preset.customFontName} (belum terpasang, memakai ${preset.fontOption.label})"
                } else {
                    "Fon terpasang: ${preset.customFontName}"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (missing) AccentCoral else InkSecondary,
                maxLines = 2
            )
        }

        // Effects & order row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TmActionChip(label = "Bayangan", selected = preset.shadowEnabled, testTag = "style_shadow") {
                onSave(preset.copy(shadowEnabled = !preset.shadowEnabled))
            }
            TmActionChip(label = "Latar", selected = preset.bgEnabled, testTag = "style_bg") {
                onSave(preset.copy(bgEnabled = !preset.bgEnabled))
            }
            if (canMoveUp) {
                TmActionChip(label = "Naik", icon = Icons.Rounded.ArrowUpward, testTag = "style_up_${preset.id}", onClick = onMoveUp)
            }
            if (canMoveDown) {
                TmActionChip(label = "Turun", icon = Icons.Rounded.ArrowDownward, testTag = "style_down_${preset.id}", onClick = onMoveDown)
            }
        }
    }

    if (showPrefixColorPicker) {
        TextColorPickerDialog(
            color = markerColor,
            onColorChange = { nextColor ->
                pendingPrefixColor = nextColor
                linkedPrefixes.forEach { onUpdatePrefix(it.copy(colorArgb = nextColor)) }
            },
            onDismiss = { showPrefixColorPicker = false }
        )
    }
}

@Composable
private fun StyleSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = InkSecondary, modifier = Modifier.width(64.dp), maxLines = 1)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
            modifier = Modifier.weight(1f).height(32.dp)
        )
        Text(readout, style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkPrimary, modifier = Modifier.width(44.dp), maxLines = 1)
    }
}

/** Tab 6: Text Settings (Pengaturan) — matching rules, automation, auto-resize, default style, keyboard shortcuts, MIT note. */
@Composable
fun TextScriptSettingsTab(
    tm: TextManagementState,
    callbacks: TextManagementCallbacks
) {
    val s = tm.settings
    var defaultStyleMenuOpen by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TmSectionLabel("Deteksi & Pemasukan Cerdas")
        TmSwitchRow("Prefix Matching", "Deteksi prefix otomatis dari naskah", s.prefixMatchingEnabled, "set_prefix_matching") { v ->
            callbacks.onUpdateSettings { it.copy(prefixMatchingEnabled = v) }
        }
        TmSwitchRow("Auto Style Selection", "Terapkan style yang terhubung dengan prefix", s.autoStyleSelection, "set_auto_style") { v ->
            callbacks.onUpdateSettings { it.copy(autoStyleSelection = v) }
        }
        TmSwitchRow("Auto Text Insertion", "Ketuk canvas otomatis mengisi baris aktif antrean", s.autoTextInsertion, "set_auto_insert") { v ->
            callbacks.onUpdateSettings { it.copy(autoTextInsertion = v) }
        }
        TmSwitchRow("Auto Advance", "Otomatis lanjut ke baris berikutnya setelah diterapkan", s.autoAdvance, "set_auto_advance") { v ->
            callbacks.onUpdateSettings { it.copy(autoAdvance = v) }
        }
        TmSwitchRow("Auto Resize", "Perkecil font bertahap bila teks tidak muat di bubble", s.autoResize, "set_auto_resize") { v ->
            callbacks.onUpdateSettings { it.copy(autoResize = v) }
        }
        StyleSlider(
            label = "Min Skala",
            value = s.minFontScale,
            range = 0.25f..1f,
            readout = "${(s.minFontScale * 100).roundToInt()}%"
        ) { v -> callbacks.onUpdateSettings { it.copy(minFontScale = v) } }

        HorizontalDivider(color = StudioDivider, modifier = Modifier.padding(vertical = 4.dp))
        TmSectionLabel("Antrean & Penyimpanan")
        TmSwitchRow("Lewati Baris Kosong", null, s.skipBlankLines, "set_skip_blank") { v ->
            callbacks.onUpdateSettings { it.copy(skipBlankLines = v) }
        }
        TmSwitchRow("Auto Save Progress", "Simpan naskah, style, dan progres secara lokal", s.autoSaveProgress, "set_auto_save") { v ->
            callbacks.onUpdateSettings { it.copy(autoSaveProgress = v) }
        }

        // Default alignment + Default style picker
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmActionChip(
                label = "Rata: ${s.defaultAlign.label}",
                testTag = "set_default_align"
            ) { callbacks.onUpdateSettings { it.copy(defaultAlign = it.defaultAlign.next()) } }
            Box {
                val styleName = tm.stylePresets.firstOrNull { it.id == s.defaultStyleId }?.name ?: "Default"
                TmActionChip(
                    label = "Style: $styleName",
                    testTag = "set_default_style_btn"
                ) { defaultStyleMenuOpen = true }
                DropdownMenu(
                    expanded = defaultStyleMenuOpen,
                    onDismissRequest = { defaultStyleMenuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    tm.stylePresets.forEach { st ->
                        DropdownMenuItem(
                            text = { Text(st.name, color = InkPrimary, fontSize = 12.sp) },
                            onClick = {
                                callbacks.onUpdateSettings { it.copy(defaultStyleId = st.id) }
                                defaultStyleMenuOpen = false
                            }
                        )
                    }
                }
            }
        }


        Spacer(Modifier.height(4.dp))
        Text(
            text = "Konsep alur kerja terinspirasi dari ScanR/TypeR (Lisensi MIT).",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = InkMuted,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

