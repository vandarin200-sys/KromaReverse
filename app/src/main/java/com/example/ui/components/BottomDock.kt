package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.export.ExportFormat
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CanvasTool
import com.example.engine.model.DrawerTab
import com.example.engine.model.SelectionShape
import com.example.engine.model.ShapeDrawMode
import com.example.engine.model.ZoomAction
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
import kotlin.math.roundToInt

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
 * Single ultra-compact 54dp Bottom Tool Bar with unified contextual sub-mode strips:
 * [Tool Switcher] | [Active Tool Badge] | [Size/Opacity Ring] | [Color Swatch] | [Layers] | [Back ←]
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
    activeLayerName: String = "",
    layerCount: Int,
    brushSizePx: Float,
    brushOpacity: Float = 1f,
    brushColor: Int,
    brushMaskMode: Boolean = false,
    removePointCount: Int,
    cloneSourceLocked: Boolean,
    cloneSettingSource: Boolean = false,
    maskRevealMode: Boolean,
    selectionTolerance: Int,
    selectionState: CanvasSelection? = null,
    shapeDrawMode: ShapeDrawMode = ShapeDrawMode.RECT,
    shapeFilled: Boolean = true,
    cropResultWidthPx: Int = 0,
    cropResultHeightPx: Int = 0,
    cropModified: Boolean = false,
    onSelectTool: (CanvasTool) -> Unit = {},
    onSelectShapeMode: (ShapeDrawMode) -> Unit = {},
    onToggleShapeFilled: () -> Unit = {},
    onAddSolidColorLayer: () -> Unit = {},
    onZoomAction: (ZoomAction) -> Unit = {},
    onQuickAddText: () -> Unit = {},
    onResetCrop: () -> Unit = {},
    onCancelCrop: () -> Unit = {},
    onApplyCrop: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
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
    val usesBrushSize = isPaintGroupTool(activeTool) ||
        isRetouchGroupTool(activeTool) ||
        (activeTool == CanvasTool.SHAPE && (!shapeFilled || shapeDrawMode == ShapeDrawMode.LINE))
    val usesOpacityOnly = activeTool == CanvasTool.FILL || (activeTool == CanvasTool.SHAPE && shapeFilled && shapeDrawMode != ShapeDrawMode.LINE)
    val sizeRingInteractive = usesBrushSize || usesOpacityOnly

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioBackdrop)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // At most ONE contextual row above the 54dp BottomToolBar (never stacked!)
        when {
            showSizeStrip && sizeRingInteractive && !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (usesBrushSize) {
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
                            modifier = Modifier.width(42.dp)
                        )
                    }
                    Text(
                        text = if (usesBrushSize) "Op" else "Opasitas",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary
                    )
                    Slider(
                        value = brushOpacity,
                        onValueChange = onBrushOpacityChange,
                        valueRange = 0.05f..1f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentCoral,
                            activeTrackColor = AccentCoral,
                            inactiveTrackColor = StudioDivider
                        ),
                        modifier = Modifier.weight(if (usesBrushSize) 0.72f else 1f)
                    )
                    Text(
                        text = "${(brushOpacity * 100f).roundToInt()}%",
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(36.dp)
                    )
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Paint Suite: Kuas | Hapus | Noda | Mask (+ Hide/Reveal & Brush Picker)
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && isPaintGroupTool(activeTool) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioPillButton(
                        text = "Kuas",
                        selected = activeTool == CanvasTool.BRUSH && !brushMaskMode,
                        onClick = {
                            if (brushMaskMode) onToggleBrushMaskMode()
                            onSelectTool(CanvasTool.BRUSH)
                        },
                        tag = "submode_brush"
                    )
                    StudioPillButton(
                        text = "Hapus",
                        selected = activeTool == CanvasTool.ERASER,
                        onClick = { onSelectTool(CanvasTool.ERASER) },
                        tag = "submode_eraser"
                    )
                    StudioPillButton(
                        text = "Noda",
                        selected = activeTool == CanvasTool.SMUDGE,
                        onClick = { onSelectTool(CanvasTool.SMUDGE) },
                        tag = "submode_smudge"
                    )
                    StudioPillButton(
                        text = "Mask",
                        selected = activeTool == CanvasTool.BRUSH && brushMaskMode,
                        onClick = {
                            if (activeTool != CanvasTool.BRUSH) onSelectTool(CanvasTool.BRUSH)
                            if (!brushMaskMode) onToggleBrushMaskMode()
                        },
                        tag = "submode_mask"
                    )
                    if (activeTool == CanvasTool.BRUSH && brushMaskMode) {
                        StudioPillButton(
                            text = if (maskRevealMode) "Tampil" else "Tutup",
                            selected = maskRevealMode,
                            onClick = onToggleMaskMode,
                            tag = "subbar_mask_mode"
                        )
                    }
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
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Retouch Suite: Hapus Objek | Clone
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && isRetouchGroupTool(activeTool) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeLayerName.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenLayers()
                                }
                                .testTag("retouch_active_layer_pill"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(StudioCardElevated)
                                    .border(1.dp, StudioDivider, RoundedCornerShape(50))
                                    .padding(horizontal = 9.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Layers,
                                    contentDescription = "Layer aktif",
                                    tint = AccentIvory,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = activeLayerName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(width = 64.dp)
                                )
                            }
                        }
                        Box(Modifier.width(1.dp).height(20.dp).background(StudioDivider))
                    }
                    StudioPillButton(
                        text = "Hapus Objek",
                        selected = activeTool == CanvasTool.REMOVE,
                        onClick = { onSelectTool(CanvasTool.REMOVE) },
                        tag = "submode_remove"
                    )
                    StudioPillButton(
                        text = "Clone",
                        selected = activeTool == CanvasTool.CLONE,
                        onClick = { onSelectTool(CanvasTool.CLONE) },
                        tag = "submode_clone"
                    )
                    Box(Modifier.width(1.dp).height(20.dp).background(StudioDivider))
                    if (activeTool == CanvasTool.REMOVE) {
                        if (removePointCount > 0) {
                            StudioPillButton("Undo", false, onUndoRemoveStroke, "remove_undo_stroke")
                            StudioPillButton("Bersih", false, onClearRemove, "remove_clear", destructive = true)
                            StudioPillButton("Terapkan", true, onApplyRemove, "remove_apply")
                        } else {
                            Text(
                                text = "Oles area yang ingin dihapus",
                                style = MaterialTheme.typography.labelSmall,
                                color = InkMuted
                            )
                        }
                    } else {
                        StudioPillButton(
                            text = if (cloneSettingSource) "Ketuk sumber…" else "Ambil Sumber",
                            selected = cloneSettingSource,
                            onClick = onPickCloneSource,
                            tag = "clone_set_source"
                        )
                        StudioPillButton(
                            text = if (cloneSourceLocked) "Tetap" else "Ikut Gerak",
                            selected = cloneSourceLocked,
                            onClick = onToggleCloneLock,
                            tag = "clone_lock_toggle"
                        )
                    }
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Selection Suite: Kotak | Elips | Laso | Tongkat (+ action controls)
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && (
                isSelectionGroupTool(activeTool) ||
                    (selectionState != null && !isPaintGroupTool(activeTool) && !isShapeOrFillGroupTool(activeTool) && activeTool != CanvasTool.TEXT)
                ) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioPillButton("Kotak", activeTool == CanvasTool.RECT_SELECT, { onSelectTool(CanvasTool.RECT_SELECT) }, "submode_sel_rect")
                    StudioPillButton("Elips", activeTool == CanvasTool.ELLIPSE_SELECT, { onSelectTool(CanvasTool.ELLIPSE_SELECT) }, "submode_sel_ellipse")
                    StudioPillButton("Laso", activeTool == CanvasTool.LASSO, { onSelectTool(CanvasTool.LASSO) }, "submode_sel_lasso")
                    StudioPillButton("Tongkat", activeTool == CanvasTool.MAGIC_SELECT, { onSelectTool(CanvasTool.MAGIC_SELECT) }, "submode_sel_magic")
                    Box(Modifier.width(1.dp).height(20.dp).background(StudioDivider))
                    if (selectionState != null) {
                        StudioPillButton("Balik", selectionState.inverted, onInvertSelection, "sel_invert_btn")
                        StudioPillButton("Hapus Isi", false, onClearSelectionContent, "sel_clear_btn")
                        StudioPillButton("Batal", true, onDeselect, "sel_deselect_btn", destructive = true)
                    } else {
                        if (activeTool == CanvasTool.MAGIC_SELECT) {
                            Text(
                                text = "Tol $selectionTolerance",
                                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                                color = InkSecondary
                            )
                            StudioPillButton("−8", false, { onAdjustTolerance(-8) }, "tol_dec")
                            StudioPillButton("+8", false, { onAdjustTolerance(8) }, "tol_inc")
                        }
                        StudioPillButton("Semua", false, onSelectAll, "sel_all_btn")
                    }
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Shape & Fill Suite: Kotak | Elips | Garis | Ember Cat (+ Fill/Outline or Tolerance/+Solid)
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && isShapeOrFillGroupTool(activeTool) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioPillButton(
                        text = "Kotak",
                        selected = activeTool == CanvasTool.SHAPE && shapeDrawMode == ShapeDrawMode.RECT,
                        onClick = {
                            onSelectShapeMode(ShapeDrawMode.RECT)
                            if (activeTool != CanvasTool.SHAPE) onSelectTool(CanvasTool.SHAPE)
                        },
                        tag = "submode_shape_rect"
                    )
                    StudioPillButton(
                        text = "Elips",
                        selected = activeTool == CanvasTool.SHAPE && shapeDrawMode == ShapeDrawMode.ELLIPSE,
                        onClick = {
                            onSelectShapeMode(ShapeDrawMode.ELLIPSE)
                            if (activeTool != CanvasTool.SHAPE) onSelectTool(CanvasTool.SHAPE)
                        },
                        tag = "submode_shape_ellipse"
                    )
                    StudioPillButton(
                        text = "Garis",
                        selected = activeTool == CanvasTool.SHAPE && shapeDrawMode == ShapeDrawMode.LINE,
                        onClick = {
                            onSelectShapeMode(ShapeDrawMode.LINE)
                            if (activeTool != CanvasTool.SHAPE) onSelectTool(CanvasTool.SHAPE)
                        },
                        tag = "submode_shape_line"
                    )
                    StudioPillButton(
                        text = "Isi",
                        selected = activeTool == CanvasTool.FILL,
                        onClick = { onSelectTool(CanvasTool.FILL) },
                        tag = "submode_fill_bucket"
                    )
                    Box(Modifier.width(1.dp).height(20.dp).background(StudioDivider))
                    if (activeTool == CanvasTool.FILL) {
                        Text(
                            text = "Tol $selectionTolerance",
                            style = NumericReadoutStyle.copy(fontSize = 11.sp),
                            color = InkSecondary
                        )
                        StudioPillButton("−8", false, { onAdjustTolerance(-8) }, "fill_tol_dec")
                        StudioPillButton("+8", false, { onAdjustTolerance(8) }, "fill_tol_inc")
                        StudioPillButton("+ Solid", false, onAddSolidColorLayer, "fill_solid_layer_btn")
                    } else if (shapeDrawMode != ShapeDrawMode.LINE) {
                        StudioPillButton(
                            text = if (shapeFilled) "Padat" else "Garis Tepi",
                            selected = shapeFilled,
                            onClick = onToggleShapeFilled,
                            tag = "shape_fill_toggle"
                        )
                    } else {
                        Text(
                            text = "Tebal ${brushSizePx.roundToInt()} px",
                            style = NumericReadoutStyle.copy(fontSize = 11.sp),
                            color = InkSecondary,
                            modifier = Modifier.clickable { showSizeStrip = true }
                        )
                    }
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Transform / Navigation Suite (absorbs Hand & Zoom)
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && isTransformGroupTool(activeTool) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioPillButton("Pas", false, { onZoomAction(ZoomAction.FIT_SCREEN) }, "nav_fit_btn")
                    StudioPillButton("100%", false, { onZoomAction(ZoomAction.ACTUAL_100) }, "nav_100_btn")
                    StudioPillButton("−", false, { onZoomAction(ZoomAction.ZOOM_OUT) }, "nav_zoom_out")
                    StudioPillButton("+", false, { onZoomAction(ZoomAction.ZOOM_IN) }, "nav_zoom_in")
                    Box(Modifier.width(1.dp).height(20.dp).background(StudioDivider))
                    Text(
                        text = "1 jari geser · 2 jari putar & zoom",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        maxLines = 1
                    )
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Independent 4-Edge Crop / Canvas Resize Tool
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.CROP -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (cropResultWidthPx > 0 && cropResultHeightPx > 0) {
                            "${cropResultWidthPx}×${cropResultHeightPx}"
                        } else {
                            "Tarik 4 sisi"
                        },
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary,
                        maxLines = 1
                    )
                    if (cropModified) {
                        StudioPillButton("Reset", false, onResetCrop, "crop_reset_btn")
                    }
                    StudioPillButton("Batal", false, onCancelCrop, "crop_cancel_btn", destructive = true)
                    StudioPillButton("Terapkan", true, onApplyCrop, "crop_apply_btn")
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Text Tool
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.TEXT -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Ketuk kanvas untuk teks baru atau pilih teks",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton("+ Teks", true, onQuickAddText, "quick_add_text_btn")
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            }

            // Pipet / Eyedropper
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.LOUPE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color(brushColor))
                            .border(1.dp, AccentIvory, CircleShape)
                    )
                    Text(
                        text = String.format(Locale.US, "#%06X", 0xFFFFFF and brushColor),
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = InkPrimary
                    )
                    Text(
                        text = "· Tahan & geser di kanvas untuk ambil warna",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        maxLines = 1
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
            // 1. Tool Switcher / Categorized Popover Trigger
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

            // 2. Active Tool Quick-Badge (Brush Picker for painting tools, Tool Popover otherwise)
            BarIconSlot(
                selected = brushPickerOpen,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showSizeStrip = false
                    if (isPaintGroupTool(activeTool)) {
                        onToggleBrushPicker()
                    } else {
                        onToggleToolPopover()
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

            // 3. Brush Size / Opacity Ring (only active on tools that actually use brush size or opacity)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .alpha(if (sizeRingInteractive) 1f else 0.32f)
                    .clickable(enabled = sizeRingInteractive) {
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
                        .background(if (showSizeStrip && sizeRingInteractive) StudioCardElevated else StudioSheet)
                        .border(
                            width = 1.dp,
                            color = if (showSizeStrip && sizeRingInteractive) AccentCoral else InkSecondary,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                usesBrushSize -> "${brushSizePx.roundToInt()}"
                                usesOpacityOnly -> "${(brushOpacity * 100f).roundToInt()}"
                                else -> "—"
                            },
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
                            text = when {
                                usesBrushSize -> "px"
                                usesOpacityOnly -> "%"
                                else -> "px"
                            },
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

            // 5. Layers Icon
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

            // 6. Back / Save upward dropdown menu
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
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(18.dp)) },
                        text = { Text("Pengaturan", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onOpenSettings() },
                        modifier = Modifier.testTag("menu_settings")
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
