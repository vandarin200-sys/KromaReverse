package com.example.ui.components

import com.example.ui.MissingFontLookup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.NavigateBefore
import androidx.compose.material.icons.rounded.NavigateNext
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.text.ScriptQueueFilter
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextScriptEngine
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextScriptSettings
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

/** Bundled callbacks connecting the 6 TypeR-inspired tabs cleanly to KromaViewModel and SAF launchers. */
data class TextManagementCallbacks(
    val onUpdateFullScript: (String) -> Unit = {},
    val onPasteFullScript: (String) -> Unit = {},
    val onSetSearch: (String, String?) -> Unit = { _, _ -> },
    val onReplaceAll: (Boolean) -> Unit = {},
    val onImportScriptTxt: () -> Unit = {},
    val onExportScriptTxt: () -> Unit = {},
    val onSelectPage: (Int) -> Unit = {},
    val onSelectLine: (Int, Boolean) -> Unit = { _, _ -> },
    val onQueueNext: () -> Unit = {},
    val onQueuePrev: () -> Unit = {},
    val onSmartInsertActive: () -> Unit = {},
    val onToggleLineProcessed: (Int) -> Unit = {},
    val onResetQueue: () -> Unit = {},
    val onSetQueueFilter: (ScriptQueueFilter) -> Unit = {},
    val onTogglePanelExpanded: () -> Unit = {},
    val onSetPanelExpanded: (Boolean) -> Unit = {},
    val onAddPrefix: (TextScriptPrefix) -> Unit = {},
    val onUpdatePrefix: (TextScriptPrefix) -> Unit = {},
    val onDeletePrefix: (String) -> Unit = {},
    val onTogglePrefixEnabled: (String) -> Unit = {},
    val onTogglePrefixIgnored: (String) -> Unit = {},
    val onApplyPrefix: (String) -> Unit = {},
    val onSelectFolder: (String?) -> Unit = {},
    val onAddFolder: (String, String?) -> Unit = { _, _ -> },
    val onDeleteFolder: (String) -> Unit = {},
    val onUpsertStyle: (TextStylePreset) -> Unit = {},
    val onDuplicateStyle: (String) -> Unit = {},
    val onRenameStyle: (String, String) -> Unit = { _, _ -> },
    val onDeleteStyle: (String) -> Unit = {},
    val onReorderStyle: (String, String) -> Unit = { _, _ -> },
    val onCopyStyleFromCanvas: (String, String?) -> Unit = { _, _ -> },
    val onApplyStyle: (String) -> Unit = {},
    val onImportStylesJson: () -> Unit = {},
    val onImportStylesFromUrl: (String) -> Unit = {},
    val onExportStylesJson: () -> Unit = {},
    val missingFontLookups: Map<String, MissingFontLookup> = emptyMap(),
    val onFindMissingFonts: (List<String>) -> Unit = {},
    val onInstallMissingFont: (String) -> Unit = {},
    val onUpdateSettings: ((TextScriptSettings) -> TextScriptSettings) -> Unit = {}
)

internal val PrefixSwatchColors = listOf(
    0xFFFFF3B0.toInt(),
    0xFF5C9276.toInt(),
    0xFF5888AC.toInt(),
    0xFFD45C48.toInt(),
    0xFFD99B26.toInt(),
    0xFF9C7EC9.toInt(),
    0xFF3E9E9E.toInt(),
    0xFFC27A48.toInt(),
    0xFF7A808A.toInt()
)

private val InlineBoldRegex = Regex("\\*\\*([^*]+)\\*\\*")
private val InlineItalicRegex = Regex("(?<!\\*)\\*([^*\\s][^*]*)\\*(?!\\*)")
private val InlineConditionalRegex = Regex("\\{\\{\\s*[^:{}]+\\s*:\\s*[^{}]*\\s*\\}\\}")

/** Highlights page headers, matched prefixes, conditional `{{TAG: ...}}` markers, and Markdown inline styling. */
private class ScriptSyntaxVisualTransformation(
    private val prefixes: List<TextScriptPrefix>
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val highlighted = buildAnnotatedString {
            append(raw)
            var lineStart = 0
            while (lineStart <= raw.length) {
                val nl = raw.indexOf('\n', lineStart)
                val lineEnd = if (nl < 0) raw.length else nl
                val line = raw.substring(lineStart, lineEnd)
                if (line.isNotBlank()) {
                    val header = TextScriptEngine.detectPageHeader(line)
                    if (header != null) {
                        addStyle(
                            SpanStyle(color = Color(0xFFD99B26), fontWeight = FontWeight.Bold),
                            lineStart,
                            lineEnd
                        )
                    } else {
                        val pm = TextScriptEngine.matchPrefix(line, prefixes, enabled = true)
                        if (pm != null) {
                            val leading = line.length - line.trimStart().length
                            val pStart = lineStart + leading
                            val pEnd = (pStart + pm.rawMatched.length).coerceAtMost(lineEnd)
                            addStyle(
                                SpanStyle(
                                    color = Color(pm.prefix.colorArgb),
                                    fontWeight = FontWeight.Bold,
                                    background = Color(pm.prefix.colorArgb).copy(alpha = 0.16f)
                                ),
                                pStart,
                                pEnd
                            )
                            if (pm.prefix.ignored) {
                                addStyle(
                                    SpanStyle(color = InkMuted, fontStyle = FontStyle.Italic),
                                    pEnd,
                                    lineEnd
                                )
                            }
                        }
                        InlineConditionalRegex.findAll(line).forEach { m ->
                            addStyle(
                                SpanStyle(
                                    color = AccentCoral,
                                    fontWeight = FontWeight.SemiBold,
                                    background = AccentCoralSoft
                                ),
                                lineStart + m.range.first,
                                (lineStart + m.range.last + 1).coerceAtMost(lineEnd)
                            )
                        }
                        InlineBoldRegex.findAll(line).forEach { m ->
                            addStyle(
                                SpanStyle(fontWeight = FontWeight.ExtraBold),
                                lineStart + m.range.first,
                                (lineStart + m.range.last + 1).coerceAtMost(lineEnd)
                            )
                        }
                        InlineItalicRegex.findAll(line).forEach { m ->
                            addStyle(
                                SpanStyle(fontStyle = FontStyle.Italic),
                                lineStart + m.range.first,
                                (lineStart + m.range.last + 1).coerceAtMost(lineEnd)
                            )
                        }
                    }
                }
                if (nl < 0) break
                lineStart = nl + 1
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

@Composable
internal fun TmSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp),
        color = InkMuted,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
internal fun TmActionChip(
    label: String,
    icon: ImageVector? = null,
    selected: Boolean = false,
    accent: Color = AccentIvory,
    testTag: String,
    tooltip: String = label,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) accent else StudioBackdrop)
            .border(1.dp, if (selected) accent else StudioDivider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp)
            .semantics { contentDescription = tooltip }
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (icon != null) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (selected) StudioBackdrop else InkSecondary,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = if (selected) StudioBackdrop else InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun TmInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    testTag: String = ""
) {
    Box(
        modifier = modifier
            .heightIn(min = 38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(StudioBackdrop)
            .border(1.dp, StudioDivider, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                maxLines = if (singleLine) 1 else 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            textStyle = TextStyle(color = InkPrimary, fontSize = 12.sp),
            cursorBrush = SolidColor(AccentCoral),
            modifier = Modifier
                .fillMaxWidth()
                .let { if (testTag.isNotEmpty()) it.testTag(testTag) else it }
        )
    }
}

@Composable
internal fun TmSwitchRow(
    label: String,
    subtitle: String? = null,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = InkPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkMuted,
                    maxLines = 2
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioBackdrop,
                checkedTrackColor = AccentIvory,
                uncheckedThumbColor = InkMuted,
                uncheckedTrackColor = StudioBackdrop
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

/** Tab 1: Teks Lengkap (Full Text) — multiline script editor with syntax highlighting, search/replace, TXT I/O. */
@Composable
fun FullTextScriptTab(
    tm: TextManagementState,
    callbacks: TextManagementCallbacks
) {
    val clipboard = LocalClipboardManager.current
    var showSearch by remember { mutableStateOf(false) }
    var caseSensitive by remember { mutableStateOf(false) }
    var jumpLineInput by remember { mutableStateOf("") }
    val (lineCount, charCount) = remember(tm.fullScriptText) { TextScriptEngine.scriptStats(tm.fullScriptText) }
    val syntaxTransform = remember(tm.prefixes) { ScriptSyntaxVisualTransformation(tm.prefixes) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Toolbar row: stats + paste + search + TXT import/export
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$lineCount brs · $charCount krk",
                style = NumericReadoutStyle.copy(fontSize = 10.sp),
                color = InkSecondary,
                modifier = Modifier.padding(end = 2.dp)
            )
            TmActionChip(
                label = "Tempel",
                icon = Icons.Rounded.ContentPaste,
                testTag = "fulltext_paste_btn",
                tooltip = "Tempel seluruh naskah dari clipboard"
            ) {
                val clip = clipboard.getText()?.text
                if (!clip.isNullOrEmpty()) callbacks.onPasteFullScript(clip)
            }
            TmActionChip(
                label = "Cari",
                icon = Icons.Rounded.Search,
                selected = showSearch,
                testTag = "fulltext_search_toggle",
                tooltip = "Cari dan ganti teks"
            ) { showSearch = !showSearch }
            TmActionChip(
                label = "Impor TXT",
                icon = Icons.Rounded.FileOpen,
                testTag = "fulltext_import_txt",
                onClick = callbacks.onImportScriptTxt
            )
            TmActionChip(
                label = "Ekspor TXT",
                icon = Icons.Rounded.Download,
                testTag = "fulltext_export_txt",
                onClick = callbacks.onExportScriptTxt
            )
        }

        // Optional Search & Replace bar
        if (showSearch) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioDivider, RoundedCornerShape(8.dp))
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TmInputBox(
                        value = tm.searchQuery,
                        onValueChange = { callbacks.onSetSearch(it, null) },
                        placeholder = "Cari...",
                        modifier = Modifier.weight(1f),
                        testTag = "fulltext_search_input"
                    )
                    TmInputBox(
                        value = tm.replaceQuery,
                        onValueChange = { callbacks.onSetSearch(tm.searchQuery, it) },
                        placeholder = "Ganti jadi...",
                        modifier = Modifier.weight(1f),
                        testTag = "fulltext_replace_input"
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TmActionChip(
                        label = "Aa",
                        selected = caseSensitive,
                        testTag = "fulltext_case_toggle",
                        tooltip = "Cocokkan huruf besar/kecil"
                    ) { caseSensitive = !caseSensitive }
                    TmActionChip(
                        label = "Ganti Semua",
                        icon = Icons.Rounded.FindReplace,
                        testTag = "fulltext_replace_all_btn"
                    ) { callbacks.onReplaceAll(caseSensitive) }
                    Spacer(Modifier.weight(1f))
                    TmInputBox(
                        value = jumpLineInput,
                        onValueChange = { jumpLineInput = it.filter(Char::isDigit).take(4) },
                        placeholder = "Brs#",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.width(62.dp),
                        testTag = "fulltext_jump_input"
                    )
                    TmActionChip(
                        label = "Lompat",
                        testTag = "fulltext_jump_btn"
                    ) {
                        val target = jumpLineInput.toIntOrNull()?.minus(1) ?: return@TmActionChip
                        callbacks.onSelectLine(target, false)
                    }
                }
            }
        }

        // Multiline syntax-highlighted script editor
        val editorHeight = if (tm.panelExpanded) 186.dp else 108.dp
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = editorHeight, max = 260.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioBackdrop)
                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                .padding(10.dp)
        ) {
            if (tm.fullScriptText.isEmpty()) {
                Text(
                    text = "Page 1\nREG: Halo, apa kabar?\nTHOUGHT: *Dia terlihat sibuk.*\nSHOUT: {{SHOUT: BERHENTI!}}\n// Catatan penerjemah (diabaikan)",
                    style = TextStyle(color = InkMuted, fontSize = 12.sp, lineHeight = 18.sp)
                )
            }
            BasicTextField(
                value = tm.fullScriptText,
                onValueChange = callbacks.onUpdateFullScript,
                visualTransformation = syntaxTransform,
                textStyle = TextStyle(color = InkPrimary, fontSize = 12.sp, lineHeight = 18.sp),
                cursorBrush = SolidColor(AccentCoral),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = editorHeight - 16.dp)
                    .testTag("fulltext_editor_field")
            )
        }

        // Detected page navigation pills
        if (tm.pages.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tm.pages.forEach { page ->
                    TmActionChip(
                        label = "${page.label} (${page.processedCount}/${page.lineCount})",
                        selected = page.pageNumber == tm.activePageNumber,
                        accent = AccentCoral,
                        testTag = "fulltext_page_${page.pageNumber}"
                    ) { callbacks.onSelectPage(page.pageNumber) }
                }
            }
        }
    }
}

/** Dialog for importing TypeR/Kroma prefix & style presets from a Google Drive link, URL, or raw JSON. */
@Composable
internal fun ImportStyleUrlDialog(
    onImport: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var input by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StudioCardElevated,
        title = {
            Text(
                text = "Impor Prefix & Styles",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = InkPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Tempel tautan Google Drive publik, URL file JSON (format TypeR exportedStyles / Kroma), atau isi JSON langsung.",
                    style = MaterialTheme.typography.bodySmall,
                    color = InkSecondary
                )
                TmInputBox(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = "https://drive.google.com/file/d/.../view",
                    singleLine = false,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp, max = 140.dp),
                    testTag = "import_style_url_input"
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TmActionChip(
                        label = "Tempel",
                        icon = Icons.Rounded.ContentPaste,
                        testTag = "import_style_url_paste"
                    ) {
                        val clip = clipboard.getText()?.text
                        if (!clip.isNullOrBlank()) input = clip.trim()
                    }
                }
            }
        },
        confirmButton = {
            TmActionChip(
                label = "Impor",
                selected = true,
                accent = AccentCoral,
                testTag = "import_style_url_confirm"
            ) {
                val value = input.trim()
                if (value.isNotEmpty()) {
                    onImport(value)
                    onDismiss()
                }
            }
        },
        dismissButton = {
            TmActionChip(
                label = "Batal",
                testTag = "import_style_url_cancel",
                onClick = onDismiss
            )
        }
    )
}

/** Reusable inline Prefix editor card styled to match StylePresetEditorCard. */
@Composable
internal fun PrefixEditorCard(
    editingPrefix: TextScriptPrefix?,
    styles: List<TextStylePreset>,
    defaultStyleId: String? = null,
    defaultColorArgb: Int = PrefixSwatchColors.first(),
    onSave: (TextScriptPrefix, isNew: Boolean) -> Unit,
    onClose: () -> Unit
) {
    var showColorPicker by remember { mutableStateOf(false) }
    var prefixInput by remember(editingPrefix?.id) { mutableStateOf(editingPrefix?.prefix.orEmpty()) }
    var descInput by remember(editingPrefix?.id) { mutableStateOf(editingPrefix?.description.orEmpty()) }
    var selectedColor by remember(editingPrefix?.id) { mutableStateOf(editingPrefix?.colorArgb ?: defaultColorArgb) }
    var selectedStyleId by remember(editingPrefix?.id) { mutableStateOf(editingPrefix?.styleId ?: defaultStyleId) }
    var ignoredInput by remember(editingPrefix?.id) { mutableStateOf(editingPrefix?.ignored ?: false) }
    var enabledInput by remember(editingPrefix?.id) { mutableStateOf(editingPrefix?.enabled ?: true) }
    var styleMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .testTag("prefix_editor_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (editingPrefix == null) "Prefix baru" else "Aturan prefix",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
                Text(
                    text = prefixInput.trim().ifBlank { "Tanpa nama" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TmActionChip(
                    label = "Simpan",
                    selected = true,
                    accent = AccentCoral,
                    testTag = "prefix_save_btn"
                ) {
                    val clean = prefixInput.trim()
                    if (clean.isEmpty()) return@TmActionChip
                    val model = TextScriptPrefix(
                        id = editingPrefix?.id ?: java.util.UUID.randomUUID().toString(),
                        prefix = clean,
                        styleId = selectedStyleId,
                        colorArgb = selectedColor,
                        enabled = enabledInput,
                        ignored = ignoredInput,
                        description = descInput.trim()
                    )
                    onSave(model, editingPrefix == null)
                    onClose()
                }
                TmActionChip(label = "Tutup", testTag = "prefix_editor_close", onClick = onClose)
            }
        }

        HorizontalDivider(color = StudioDivider)

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TmInputBox(
                value = prefixInput,
                onValueChange = { prefixInput = it },
                placeholder = "Mis. SFX:, //, SHOUT:",
                modifier = Modifier.weight(1.2f),
                testTag = "prefix_name_input"
            )
            TmInputBox(
                value = descInput,
                onValueChange = { descInput = it },
                placeholder = "Keterangan",
                modifier = Modifier.weight(1f),
                testTag = "prefix_desc_input"
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box {
                val linkedName = styles.firstOrNull { it.id == selectedStyleId }?.name ?: "Tanpa Style"
                TmActionChip(
                    label = "Style: $linkedName",
                    testTag = "prefix_style_dropdown_btn"
                ) { styleMenuOpen = true }
                DropdownMenu(
                    expanded = styleMenuOpen,
                    onDismissRequest = { styleMenuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    DropdownMenuItem(
                        text = { Text("Tanpa Style", color = InkSecondary, fontSize = 12.sp) },
                        onClick = { selectedStyleId = null; styleMenuOpen = false }
                    )
                    styles.forEach { st ->
                        DropdownMenuItem(
                            text = { Text(st.name, color = InkPrimary, fontSize = 12.sp) },
                            onClick = { selectedStyleId = st.id; styleMenuOpen = false }
                        )
                    }
                }
            }
            TmActionChip(
                label = if (ignoredInput) "Diabaikan" else "Normal",
                selected = ignoredInput,
                accent = AccentCoral,
                testTag = "prefix_ignore_toggle"
            ) { ignoredInput = !ignoredInput }
            TmActionChip(
                label = if (enabledInput) "Aktif" else "Nonaktif",
                selected = enabledInput,
                testTag = "prefix_enabled_toggle"
            ) { enabledInput = !enabledInput }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color(selectedColor))
                    .border(1.dp, StudioDivider, CircleShape)
                    .clickable { showColorPicker = true }
                    .semantics { contentDescription = "Pilih warna indikator prefix" }
            )
            TmActionChip(
                label = "Warna",
                testTag = "prefix_color_picker_btn"
            ) { showColorPicker = true }
        }
    }

    if (showColorPicker) {
        TextColorPickerDialog(
            color = selectedColor,
            onColorChange = { selectedColor = it },
            onDismiss = { showColorPicker = false }
        )
    }
}

/** Reusable compact Prefix rule row styled identically to Text Style preset rows. */
@Composable
internal fun PrefixRuleCard(
    prefix: TextScriptPrefix,
    styleName: String?,
    isEditing: Boolean,
    onToggleEnabled: () -> Unit,
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioCard)
            .border(
                width = 1.dp,
                color = if (isEditing) AccentCoral else StudioDivider,
                shape = RoundedCornerShape(8.dp)
            )
            .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp)
            .testTag("prefix_rule_row_${prefix.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(Color(prefix.colorArgb).copy(alpha = if (prefix.enabled) 1f else 0.4f))
                .border(1.dp, StudioDivider, CircleShape)
        )
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onApply)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = prefix.prefix,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (prefix.enabled) InkPrimary else InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (prefix.ignored) {
                    Text(
                        text = "ABAI",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                        color = AccentCoral,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(AccentCoralSoft)
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            val meta = buildString {
                append(if (styleName != null) "Style: $styleName" else "Tanpa Style")
                if (prefix.description.isNotBlank()) append(" · ${prefix.description}")
                if (!prefix.enabled) append(" · nonaktif")
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Switch(
            checked = prefix.enabled,
            onCheckedChange = { onToggleEnabled() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioBackdrop,
                checkedTrackColor = AccentIvory,
                uncheckedThumbColor = InkMuted,
                uncheckedTrackColor = StudioBackdrop
            ),
            modifier = Modifier.testTag("prefix_switch_${prefix.prefix}")
        )
        IconButton(
            onClick = onApply,
            modifier = Modifier.testTag("prefix_play_${prefix.prefix}")
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = "Terapkan prefix ${prefix.prefix} ke teks saat ini",
                tint = AccentCoral,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onEdit,
            modifier = Modifier.testTag("prefix_edit_${prefix.prefix}")
        ) {
            Icon(
                Icons.Rounded.Edit,
                contentDescription = "Edit prefix ${prefix.prefix}",
                tint = if (isEditing) AccentCoral else InkSecondary,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("prefix_delete_${prefix.prefix}")
        ) {
            Icon(
                Icons.Rounded.DeleteOutline,
                contentDescription = "Hapus prefix ${prefix.prefix}",
                tint = AccentCoral,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** Legacy standalone Prefix tab retained as a thin wrapper around the shared Prefix cards. */
@Composable
fun PrefixManagementTab(
    tm: TextManagementState,
    callbacks: TextManagementCallbacks
) {
    var editingId by remember { mutableStateOf<String?>(null) }
    var formOpen by remember { mutableStateOf(false) }
    var showUrlImportDialog by remember { mutableStateOf(false) }

    val activeCount = remember(tm.prefixes) { tm.prefixes.count { it.enabled } }
    val editingPrefix = editingId?.let { id -> tm.prefixes.firstOrNull { it.id == id } }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmActionChip(
                label = if (formOpen) "Tutup" else "Prefix",
                icon = if (formOpen) null else Icons.Rounded.Add,
                selected = formOpen,
                testTag = "prefix_add_toggle"
            ) {
                if (formOpen) {
                    formOpen = false
                    editingId = null
                } else {
                    editingId = null
                    formOpen = true
                }
            }
            TmActionChip(
                label = "Impor JSON",
                icon = Icons.Rounded.FileOpen,
                testTag = "prefix_import_json",
                onClick = callbacks.onImportStylesJson
            )
            TmActionChip(
                label = "Link / JSON",
                icon = Icons.Rounded.ContentPaste,
                testTag = "prefix_import_url"
            ) { showUrlImportDialog = true }
            TmActionChip(
                label = "Ekspor",
                icon = Icons.Rounded.Download,
                testTag = "prefix_export_json",
                onClick = callbacks.onExportStylesJson
            )
        }

        Text(
            text = "$activeCount/${tm.prefixes.size} aktif · otomatis dihapus saat masuk ke canvas",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        if (formOpen) {
            PrefixEditorCard(
                editingPrefix = editingPrefix,
                styles = tm.stylePresets,
                defaultStyleId = tm.stylePresets.firstOrNull()?.id,
                onSave = { model, isNew ->
                    if (isNew) callbacks.onAddPrefix(model) else callbacks.onUpdatePrefix(model)
                },
                onClose = {
                    formOpen = false
                    editingId = null
                }
            )
        }

        tm.prefixes.forEach { p ->
            val styleName = tm.stylePresets.firstOrNull { it.id == p.styleId }?.name
            PrefixRuleCard(
                prefix = p,
                styleName = styleName,
                isEditing = formOpen && editingId == p.id,
                onToggleEnabled = { callbacks.onTogglePrefixEnabled(p.id) },
                onApply = { callbacks.onApplyPrefix(p.id) },
                onEdit = {
                    editingId = p.id
                    formOpen = true
                },
                onDelete = { callbacks.onDeletePrefix(p.id) }
            )
        }
    }

    if (showUrlImportDialog) {
        ImportStyleUrlDialog(
            onImport = callbacks.onImportStylesFromUrl,
            onDismiss = { showUrlImportDialog = false }
        )
    }
}

/** Tab "Antrean Naskah": daftar baris naskah (dengan filter) sekaligus panel kerja antrean. */
@Composable
fun ScriptQueueTab(
    tm: TextManagementState,
    callbacks: TextManagementCallbacks
) {
    val pageLines = remember(tm.lines, tm.activePageNumber, tm.queueFilter) {
        tm.lines.filter { l ->
            l.pageNumber == tm.activePageNumber && when (tm.queueFilter) {
                ScriptQueueFilter.ALL -> !l.isPageHeader && !l.isBlank
                ScriptQueueFilter.PENDING -> !l.isPageHeader && !l.isBlank && !l.isIgnored && !l.processed
                ScriptQueueFilter.DONE -> !l.isPageHeader && !l.isBlank && l.processed
                ScriptQueueFilter.IGNORED -> !l.isPageHeader && !l.isBlank && l.isIgnored
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Status filter pills (Semua / Antre / Selesai / Diabaikan)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ScriptQueueFilter.entries.forEach { f ->
                TmActionChip(
                    label = f.label,
                    selected = tm.queueFilter == f,
                    testTag = "script_filter_${f.name}"
                ) { callbacks.onSetQueueFilter(f) }
            }
        }

        // Progress header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LinearProgressIndicator(
                progress = { tm.progressFraction },
                color = AccentIvory,
                trackColor = StudioDivider,
                modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
            )
            Text(
                text = "${tm.processedQueueCount}/${tm.totalQueueCount}",
                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                color = InkPrimary
            )
        }

        // Control strip: Prev / Smart Insert / Next / Reset
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TmActionChip(label = "Prev", icon = Icons.Rounded.NavigateBefore, testTag = "queue_prev_btn", onClick = callbacks.onQueuePrev)
            TmActionChip(
                label = "Masukkan",
                icon = Icons.Rounded.PlayArrow,
                selected = true,
                accent = AccentCoral,
                testTag = "queue_smart_insert_btn",
                onClick = callbacks.onSmartInsertActive
            )
            TmActionChip(label = "Next", icon = Icons.Rounded.NavigateNext, testTag = "queue_next_btn", onClick = callbacks.onQueueNext)
            TmActionChip(label = "Reset", icon = Icons.Rounded.RestartAlt, testTag = "queue_reset_btn", onClick = callbacks.onResetQueue)
        }

        // Page selector pills
        if (tm.pages.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tm.pages.forEach { pg ->
                    TmActionChip(
                        label = "${pg.label} (${pg.processedCount}/${pg.lineCount})",
                        selected = pg.pageNumber == tm.activePageNumber,
                        testTag = "queue_page_${pg.pageNumber}"
                    ) { callbacks.onSelectPage(pg.pageNumber) }
                }
            }
        }

        if (pageLines.isEmpty()) {
            Text(
                text = if (tm.queueFilter == ScriptQueueFilter.ALL) "Antrean kosong. Tambahkan naskah di tab 'Teks Lengkap' untuk memulai." else "Tidak ada baris untuk filter ini.",
                style = MaterialTheme.typography.bodySmall,
                color = InkMuted,
                modifier = Modifier.padding(vertical = 8.dp)
            )
            return@Column
        }

        pageLines.forEach { line ->
            val pfx = tm.prefixes.firstOrNull { it.id == line.matchedPrefixId }
            val matchedStyle = line.matchedStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
            val previewText = line.cleanText.ifBlank { line.rawText }.let {
                if (matchedStyle?.allCaps == true) it.uppercase(java.util.Locale.getDefault()) else it
            }
            val isActive = line.index == tm.activeLineIndex
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isActive) AccentCoralSoft else StudioCard)
                    .border(1.dp, if (isActive) AccentCoral else StudioDivider, RoundedCornerShape(8.dp))
                    .clickable { callbacks.onSelectLine(line.index, true) }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
                    .testTag("queue_item_${line.index}"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = line.processed,
                    onCheckedChange = { callbacks.onToggleLineProcessed(line.index) },
                    enabled = !line.isIgnored,
                    colors = CheckboxDefaults.colors(
                        checkedColor = AccentIvory,
                        checkmarkColor = StudioBackdrop,
                        uncheckedColor = InkMuted
                    ),
                    modifier = Modifier.testTag("queue_check_${line.index}")
                )
                if (pfx != null) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(pfx.colorArgb))
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
                    Text(
                        text = previewText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                            textDecoration = if (line.processed) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        color = when {
                            line.isIgnored -> InkMuted
                            line.processed -> InkSecondary
                            else -> InkPrimary
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildList {
                        pfx?.prefix?.let { add(it) }
                        matchedStyle?.name?.let { add(it) }
                        if (matchedStyle?.allCaps == true) add("ALL CAPS")
                        if (line.isIgnored) add("Diabaikan")
                        if (line.spans.isNotEmpty()) add("Format khusus")
                    }.joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = if (pfx != null) Color(pfx.colorArgb) else InkMuted
                        )
                    }
                }
                IconButton(
                    onClick = { callbacks.onSelectLine(line.index, true) },
                    modifier = Modifier.testTag("queue_load_${line.index}")
                ) {
                    Icon(
                        imageVector = if (line.processed) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                        contentDescription = "Muat baris ${line.index + 1} ke canvas",
                        tint = if (isActive) AccentCoral else InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
