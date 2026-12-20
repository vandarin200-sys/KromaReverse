package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.example.engine.export.ExportFormat
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CanvasTool
import com.example.engine.model.DrawerTab
import com.example.engine.model.SelectionShape
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import java.util.Locale

private val QuickDarkroomSwatches = listOf(
    android.graphics.Color.BLACK,
    android.graphics.Color.WHITE,
    android.graphics.Color.rgb(42, 46, 54),
    android.graphics.Color.rgb(122, 128, 138),
    android.graphics.Color.rgb(212, 92, 72),
    android.graphics.Color.rgb(214, 178, 96),
    android.graphics.Color.rgb(88, 136, 172),
    android.graphics.Color.rgb(92, 146, 118)
)

@Composable
fun DrawerGripHandle(
    expanded: Boolean,
    tall: Boolean,
    onToggleExpand: () -> Unit,
    onSetTall: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(22.dp)
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(StudioSheet)
            .clickable { onToggleExpand() }
            .pointerInput(expanded, tall) {
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -14f && !tall) onSetTall(true)
                    else if (dragAmount > 14f && tall) onSetTall(false)
                    else if (dragAmount > 22f && expanded && !tall) onToggleExpand()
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
}

/**
 * Single ultra-compact 54dp Bottom Tool Bar inspired by ibisPaint:
 * [Tool Switcher] | [Active Tool Badge] | [Size Ring] | [Color Swatch] | [Layers] | [Back ←]
 *
 * Strictly zero permanent stacked rows; at most 1 lightweight contextual strip appears above the bar
 * when the user adjusts Size, Color, or an active contextual tool (e.g., Remove / Clone / Lasso).
 */
@Composable
fun BottomToolBar(
    activeTool: CanvasTool,
    activeTab: DrawerTab,
    activeInspector: ActiveInspector,
    drawerExpanded: Boolean,
    toolPopoverOpen: Boolean,
    colorPickerOpen: Boolean = false,
    brushPickerOpen: Boolean = false,
    activeBrushName: String = "Kuas",
    layerCount: Int,
    brushSizePx: Float,
    brushOpacity: Float = 1f,
    brushColor: Int,
    brushMaskMode: Boolean = false,
    removePointCount: Int,
    cloneSourceLocked: Boolean,
    maskRevealMode: Boolean,
    selectionTolerance: Int,
    selectionState: CanvasSelection? = null,
    onToggleToolPopover: () -> Unit,
    onToggleColorPicker: () -> Unit = {},
    onToggleBrushPicker: () -> Unit = {},
    onBrushSizeChange: (Float) -> Unit,
    onBrushOpacityChange: (Float) -> Unit = {},
    onBrushColorChange: (Int) -> Unit,
    onToggleBrushMaskMode: () -> Unit = {},
    onUndoRemoveStroke: () -> Unit,
    onApplyRemove: () -> Unit,
    onClearRemove: () -> Unit,
    onPickCloneSource: () -> Unit,
    onToggleCloneLock: () -> Unit,
    onToggleMaskMode: () -> Unit,
    onAdjustTolerance: (Int) -> Unit,
    onSelectAll: () -> Unit = {},
    onDeselect: () -> Unit = {},
    onInvertSelection: () -> Unit = {},
    onClearSelectionContent: () -> Unit = {},
    onToggleCollapsePanel: () -> Unit,
    onOpenLayers: () -> Unit,
    onExport: (ExportFormat) -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var backMenuOpen by remember { mutableStateOf(false) }
    var showSizeStrip by remember { mutableStateOf(false) }

    val layersActive = drawerExpanded && activeTab == DrawerTab.LAYERS && activeInspector == ActiveInspector.NONE

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioBackdrop)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // At most ONE contextual row above the 54dp BottomToolBar (never stacked!)
        when {
            showSizeStrip && !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Ukuran",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary
                    )
                    Slider(
                        value = brushSizePx,
                        onValueChange = onBrushSizeChange,
                        valueRange = 1f..80f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentIvory,
                            activeTrackColor = AccentIvory,
                            inactiveTrackColor = StudioDivider
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${brushSizePx.roundToInt()} px",
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(48.dp)
                    )
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.REMOVE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.0f px", brushSizePx),
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        modifier = Modifier.clickable { showSizeStrip = true }
                    )
                    Spacer(Modifier.weight(1f))
                    StudioPillButton("Undo", false, onUndoRemoveStroke, "remove_undo_stroke")
                    StudioPillButton("Hapus", false, onClearRemove, "remove_clear", destructive = true)
                    StudioPillButton("Terapkan", true, onApplyRemove, "remove_apply")
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.CLONE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (cloneSourceLocked) "Sumber terkunci" else "Ketuk ambil sumber",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton("Sumber", false, onPickCloneSource, "clone_set_source")
                    StudioPillButton(if (cloneSourceLocked) "Buka" else "Kunci", cloneSourceLocked, onToggleCloneLock, "clone_lock_toggle")
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && (
                activeTool == CanvasTool.RECT_SELECT ||
                    activeTool == CanvasTool.ELLIPSE_SELECT ||
                    activeTool == CanvasTool.LASSO ||
                    activeTool == CanvasTool.MAGIC_SELECT ||
                    (selectionState != null && activeTool != CanvasTool.BRUSH && activeTool != CanvasTool.ERASER && activeTool != CanvasTool.SMUDGE && activeTool != CanvasTool.TEXT)
                ) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (selectionState != null) {
                        val shapeLabel = when (selectionState.shape) {
                            SelectionShape.RECT -> "Kotak"
                            SelectionShape.ELLIPSE -> "Elips"
                            SelectionShape.LASSO -> "Laso"
                            SelectionShape.ALL -> "Semua"
                        }
                        Text(
                            text = if (selectionState.inverted) "$shapeLabel·B" else shapeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        StudioPillButton("Balik", selectionState.inverted, onInvertSelection, "sel_invert_btn")
                        StudioPillButton("Hapus Isi", false, onClearSelectionContent, "sel_clear_btn")
                        StudioPillButton("Batal", true, onDeselect, "sel_deselect_btn", destructive = true)
                    } else {
                        val isMagicOrLasso = activeTool == CanvasTool.LASSO || activeTool == CanvasTool.MAGIC_SELECT
                        Text(
                            text = if (isMagicOrLasso) "Toleransi $selectionTolerance" else "Tarik area di kanvas",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        if (isMagicOrLasso) {
                            StudioPillButton("−8", false, { onAdjustTolerance(-8) }, "tol_dec")
                            StudioPillButton("+8", false, { onAdjustTolerance(8) }, "tol_inc")
                        }
                        StudioPillButton("Semua", false, onSelectAll, "sel_all_btn")
                    }
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.ERASER || activeTool == CanvasTool.SMUDGE) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val shortBrush = if (activeBrushName.length > 10) activeBrushName.take(9) + "…" else activeBrushName
                    StudioPillButton(
                        text = "$shortBrush ▾",
                        selected = brushPickerOpen,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showSizeStrip = false
                            onToggleBrushPicker()
                        },
                        tag = "subbar_brush_picker_btn"
                    )
                    if (activeTool == CanvasTool.BRUSH) {
                        StudioPillButton(
                            if (brushMaskMode) "Mask" else "Kuas",
                            !brushMaskMode,
                            onToggleBrushMaskMode,
                            "subbar_brush_target_mode"
                        )
                    }
                    if (activeTool == CanvasTool.BRUSH && brushMaskMode) {
                        StudioPillButton(if (maskRevealMode) "Reveal" else "Hide", maskRevealMode, onToggleMaskMode, "subbar_mask_mode")
                    }
                    Slider(
                        value = brushOpacity,
                        onValueChange = onBrushOpacityChange,
                        valueRange = 0.05f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentIvory,
                            activeTrackColor = AccentIvory,
                            inactiveTrackColor = StudioDivider
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${(brushOpacity * 100f).roundToInt()}%",
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(46.dp)
                    )
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.TEXT -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "Ketuk kanvas sekali untuk memasukkan teks",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary
                    )
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 1.dp)

        // Single 54dp Bottom Tool Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(StudioBackdrop)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Tool Switcher / 2-Column Popover Trigger
            BarIconSlot(
                selected = toolPopoverOpen,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showSizeStrip = false
                    onToggleToolPopover()
                },
                testTag = "bottom_tool_switcher",
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SwapHoriz,
                    contentDescription = "Pilih alat",
                    tint = if (toolPopoverOpen) AccentCoral else AccentIvory,
                    modifier = Modifier.size(22.dp)
                )
            }

            // 2. Active Tool Quick-Badge (opens Brush Picker for painting tools)
            BarIconSlot(
                selected = brushPickerOpen,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.ERASER || activeTool == CanvasTool.SMUDGE) {
                        showSizeStrip = false
                        onToggleBrushPicker()
                    } else {
                        showSizeStrip = !showSizeStrip
                    }
                },
                testTag = "bottom_active_tool",
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = iconForCanvasTool(activeTool),
                    contentDescription = activeTool.label,
                    tint = if (brushPickerOpen) AccentCoral else InkPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }

            // 3. Brush Size Ring (tabular numeric readout)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showSizeStrip = !showSizeStrip
                    }
                    .testTag("bottom_size_ring"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (showSizeStrip) StudioCardElevated else StudioSheet)
                        .border(
                            width = 1.dp,
                            color = if (showSizeStrip) AccentCoral else InkSecondary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "${brushSizePx.roundToInt()}",
                            style = NumericReadoutStyle.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 10.sp
                            ),
                            color = InkPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = "px",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 7.sp,
                                lineHeight = 7.sp
                            ),
                            color = InkMuted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 4. Color Swatch Square (opens full "Warna" panel)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showSizeStrip = false
                        onToggleColorPicker()
                    }
                    .testTag("bottom_color_swatch"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(brushColor))
                        .border(
                            width = if (colorPickerOpen) 1.5.dp else 1.dp,
                            color = if (colorPickerOpen) AccentCoral else AccentIvory,
                            shape = RoundedCornerShape(5.dp)
                        )
                )
            }

            // 5. Layers Icon (clean, no numeric count badge)
            BarIconSlot(
                selected = layersActive,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showSizeStrip = false
                    onOpenLayers()
                },
                testTag = "tab_layers",
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (layersActive) Icons.Rounded.Layers else Icons.Outlined.Layers,
                    contentDescription = "Lapisan",
                    tint = if (layersActive) AccentCoral else AccentIvory,
                    modifier = Modifier.size(22.dp)
                )
            }

            // 7. Back / Save upward dropdown menu
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                BarIconSlot(
                    selected = backMenuOpen,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        backMenuOpen = true
                    },
                    testTag = "tab_back_menu",
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Simpan atau kembali",
                        tint = if (backMenuOpen) AccentIvory else InkSecondary,
                        modifier = Modifier.size(21.dp)
                    )
                }

                DropdownMenu(
                    expanded = backMenuOpen,
                    onDismissRequest = { backMenuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save PNG", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onExport(ExportFormat.PNG) },
                        modifier = Modifier.testTag("menu_save_png")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Photo, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save JPG", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onExport(ExportFormat.JPG) },
                        modifier = Modifier.testTag("menu_save_jpg")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Layers, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save PSD", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onExport(ExportFormat.PSD) },
                        modifier = Modifier.testTag("menu_save_psd")
                    )
                    HorizontalDivider(color = StudioDivider, thickness = 1.dp)
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Home, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(18.dp)) },
                        text = { Text("Kembali ke Beranda", style = MaterialTheme.typography.bodyMedium, color = AccentCoral) },
                        onClick = { backMenuOpen = false; onBackToHome() },
                        modifier = Modifier.testTag("menu_back_home")
                    )
                }
            }
        }
    }
}

@Composable
private fun BarIconSlot(
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) StudioCardElevated else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
