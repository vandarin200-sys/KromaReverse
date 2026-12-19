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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.export.ExportFormat
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasTool
import com.example.engine.model.DrawerTab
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
 * [Tool Switcher] | [Active Tool Badge] | [Size Ring] | [Color Swatch] | [Collapse] | [Layers (N)] | [Back ←]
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
    layerCount: Int,
    brushSizePx: Float,
    brushColor: Int,
    removePointCount: Int,
    cloneSourceLocked: Boolean,
    maskRevealMode: Boolean,
    selectionTolerance: Int,
    onToggleToolPopover: () -> Unit,
    onBrushSizeChange: (Float) -> Unit,
    onBrushColorChange: (Int) -> Unit,
    onUndoRemoveStroke: () -> Unit,
    onApplyRemove: () -> Unit,
    onClearRemove: () -> Unit,
    onPickCloneSource: () -> Unit,
    onToggleCloneLock: () -> Unit,
    onToggleMaskMode: () -> Unit,
    onAdjustTolerance: (Int) -> Unit,
    onToggleCollapsePanel: () -> Unit,
    onOpenLayers: () -> Unit,
    onExport: (ExportFormat) -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var backMenuOpen by remember { mutableStateOf(false) }
    var showSizeStrip by remember { mutableStateOf(false) }
    var showColorStrip by remember { mutableStateOf(false) }

    val layersActive = drawerExpanded && activeTab == DrawerTab.LAYERS && activeInspector == ActiveInspector.NONE

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioBackdrop)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // At most ONE contextual row above the 54dp BottomToolBar (never stacked!)
        when {
            showSizeStrip && !toolPopoverOpen -> {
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
                        text = String.format(Locale.US, "%.1f", brushSizePx),
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        modifier = Modifier.width(34.dp)
                    )
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            showColorStrip && !toolPopoverOpen -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    QuickDarkroomSwatches.forEach { argb ->
                        val selected = argb == brushColor
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) AccentCoral else StudioDivider,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onBrushColorChange(argb)
                                    showColorStrip = false
                                }
                        )
                    }
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !drawerExpanded && activeTool == CanvasTool.REMOVE -> {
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
            !toolPopoverOpen && !drawerExpanded && activeTool == CanvasTool.CLONE -> {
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
            !toolPopoverOpen && !drawerExpanded && (activeTool == CanvasTool.LASSO || activeTool == CanvasTool.MAGIC_SELECT) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Toleransi", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                    Text("$selectionTolerance", style = NumericReadoutStyle.copy(fontSize = 11.sp), color = InkPrimary, modifier = Modifier.weight(1f))
                    StudioPillButton("−8", false, { onAdjustTolerance(-8) }, "tol_dec")
                    StudioPillButton("+8", false, { onAdjustTolerance(8) }, "tol_inc")
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }
            !toolPopoverOpen && !drawerExpanded && (activeTool == CanvasTool.BRUSH || activeTool == CanvasTool.ERASER) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (activeTool == CanvasTool.ERASER) "Mode Hapus Mask" else "Mode Kuas Mask",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    if (activeTool == CanvasTool.BRUSH) {
                        StudioPillButton(if (maskRevealMode) "Reveal" else "Hide", maskRevealMode, onToggleMaskMode, "subbar_mask_mode")
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f", brushSizePx),
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        modifier = Modifier.clickable { showSizeStrip = true }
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
                    showColorStrip = false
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

            // 2. Active Tool Quick-Badge
            BarIconSlot(
                selected = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showColorStrip = false
                    showSizeStrip = !showSizeStrip
                },
                testTag = "bottom_active_tool",
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = iconForCanvasTool(activeTool),
                    contentDescription = activeTool.label,
                    tint = InkPrimary,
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
                        showColorStrip = false
                        showSizeStrip = !showSizeStrip
                    }
                    .testTag("bottom_size_ring"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(if (showSizeStrip) StudioCardElevated else StudioSheet)
                        .border(
                            width = 1.dp,
                            color = if (showSizeStrip) AccentCoral else InkSecondary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", brushSizePx),
                        style = NumericReadoutStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = InkPrimary,
                        maxLines = 1
                    )
                }
            }

            // 4. Color Swatch Square
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showSizeStrip = false
                        showColorStrip = !showColorStrip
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
                            width = if (showColorStrip) 1.5.dp else 1.dp,
                            color = if (showColorStrip) AccentCoral else AccentIvory,
                            shape = RoundedCornerShape(5.dp)
                        )
                )
            }

            // 5. Hide / Collapse Panel
            BarIconSlot(
                selected = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showSizeStrip = false
                    showColorStrip = false
                    onToggleCollapsePanel()
                },
                testTag = "bottom_collapse_panel",
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (drawerExpanded || toolPopoverOpen) Icons.Rounded.KeyboardArrowDown else Icons.Rounded.KeyboardArrowUp,
                    contentDescription = "Sembunyikan panel",
                    tint = InkSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }

            // 6. Layers Icon + Layer Count Badge
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        showSizeStrip = false
                        showColorStrip = false
                        onOpenLayers()
                    }
                    .testTag("tab_layers"),
                contentAlignment = Alignment.Center
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (layersActive) Icons.Rounded.Layers else Icons.Outlined.Layers,
                        contentDescription = "Lapisan",
                        tint = if (layersActive) AccentCoral else AccentIvory,
                        modifier = Modifier.size(22.dp)
                    )
                    if (layerCount > 0) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(15.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (layersActive) AccentCoral else InkPrimary),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = layerCount.coerceAtMost(99).toString(),
                                style = NumericReadoutStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                color = StudioBackdrop
                            )
                        }
                    }
                }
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
