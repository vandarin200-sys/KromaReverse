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
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.example.engine.model.ShapePaths
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ZoomAction
import com.example.engine.retouch.QuadTransformMode
import com.example.engine.retouch.SpongeMode
import com.example.engine.retouch.ToneRange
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
            .background(Color.Transparent)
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
    removeSettings: com.example.engine.retouch.RemoveToolSettings = com.example.engine.retouch.RemoveToolSettings(),
    removePreview: com.example.engine.retouch.RemovePreviewState? = null,
    removeProcessingActive: Boolean = false,
    cloneSourceLocked: Boolean,
    cloneSettingSource: Boolean = false,
    toneRange: ToneRange = ToneRange.MIDTONES,
    spongeMode: SpongeMode = SpongeMode.SATURATE,
    quadTransformActive: Boolean = false,
    quadTransformMode: QuadTransformMode = QuadTransformMode.DISTORT,
    maskRevealMode: Boolean,
    selectionTolerance: Int,
    selectionState: CanvasSelection? = null,
    shapeDrawMode: ShapeDrawMode = ShapeDrawMode.RECT,
    shapeFilled: Boolean = true,
    cropResultWidthPx: Int = 0,
    cropResultHeightPx: Int = 0,
    cropModified: Boolean = false,
    vectorNodeCount: Int = 0,
    vectorClosed: Boolean = false,
    vectorFillEnabled: Boolean = false,
    toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    showSizeStripExternal: Boolean? = null,
    onShowSizeStripChange: ((Boolean) -> Unit)? = null,
    toolbarState: ToolbarRenderState? = null,
    toolbarCallbacks: ToolbarCallbacks? = null,
    onSelectTool: (CanvasTool) -> Unit = {},
    onSelectToneRange: (ToneRange) -> Unit = {},
    onSelectSpongeMode: (SpongeMode) -> Unit = {},
    onStartQuadTransform: () -> Unit = {},
    onSelectQuadTransformMode: (QuadTransformMode) -> Unit = {},
    onResetQuadTransform: () -> Unit = {},
    onCancelQuadTransform: () -> Unit = {},
    onApplyQuadTransform: () -> Unit = {},
    onSelectShapeMode: (ShapeDrawMode) -> Unit = {},
    onToggleShapeFilled: () -> Unit = {},
    onAddSolidColorLayer: () -> Unit = {},
    onOpenComicPanels: () -> Unit = {},
    onOpenSpeechBubbles: () -> Unit = {},
    onToggleVectorClosed: () -> Unit = {},
    onToggleVectorFill: () -> Unit = {},
    onUndoVectorNode: () -> Unit = {},
    onClearVectorPath: () -> Unit = {},
    onApplyVectorPath: () -> Unit = {},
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
    onToggleRemoveEraseMask: () -> Unit = {},
    onCycleRemoveMode: () -> Unit = {},
    onOpenRetouchSettings: () -> Unit = {},
    onToggleRemovePreviewCompare: () -> Unit = {},
    onRerunRemovePreview: () -> Unit = {},
    onDiscardRemovePreview: () -> Unit = {},
    onCommitRemovePreview: () -> Unit = {},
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
    var internalSizeStrip by remember { mutableStateOf(true) }
    val showSizeStrip = showSizeStripExternal ?: internalSizeStrip
    val setShowSizeStrip: (Boolean) -> Unit = { v ->
        if (onShowSizeStripChange != null) onShowSizeStripChange(v) else internalSizeStrip = v
    }

    val layersActive = drawerExpanded && activeTab == DrawerTab.LAYERS && activeInspector == ActiveInspector.NONE
    val usesBrushSize = isPaintGroupTool(activeTool) ||
        isRetouchGroupTool(activeTool) ||
        (activeTool == CanvasTool.VECTOR && !(vectorFillEnabled && vectorClosed)) ||
        (activeTool == CanvasTool.SHAPE && (!shapeFilled || shapeDrawMode == ShapeDrawMode.LINE))
    val usesOpacityOnly = activeTool == CanvasTool.FILL ||
        activeTool == CanvasTool.LASSO_FILL ||
        (activeTool == CanvasTool.VECTOR && vectorFillEnabled && vectorClosed) ||
        (activeTool == CanvasTool.SHAPE && shapeFilled && shapeDrawMode != ShapeDrawMode.LINE)
    val sizeRingInteractive = usesBrushSize || usesOpacityOnly

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Transparent)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        // At most ONE contextual row above the 54dp BottomToolBar (never stacked!)
        when {
            // Active 4-corner Free Distort / Perspective / Skew confirm bar (takes priority)
            quadTransformActive -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color.Transparent)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QuadTransformMode.entries.forEach { mode ->
                        StudioPillButton(
                            text = mode.label,
                            selected = quadTransformMode == mode,
                            onClick = { onSelectQuadTransformMode(mode) },
                            tag = "quad_mode_${mode.name.lowercase()}"
                        )
                    }
                    Box(Modifier.width(1.dp).height(20.dp).background(Color.Transparent))
                    StudioPillButton("Reset", false, onResetQuadTransform, "quad_reset_btn")
                    StudioPillButton("Batal", false, onCancelQuadTransform, "quad_cancel_btn", destructive = true)
                    StudioPillButton("Terapkan", true, onApplyQuadTransform, "quad_apply_btn")
                }
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }

            // Pending non-destructive Remove Before/After preview bar (takes priority)
            removePreview != null -> {
                RemovePreviewBar(
                    preview = removePreview,
                    onToggleCompare = onToggleRemovePreviewCompare,
                    onRerun = onRerunRemovePreview,
                    onDiscard = onDiscardRemovePreview,
                    onCommit = onCommitRemovePreview
                )
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }

            // Enhanced Remove-object contextual bar (Mask / Erase Mask / Mode / Settings / Apply)
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded &&
                (activeTool == CanvasTool.REMOVE || activeTool == CanvasTool.HEALING_BRUSH || activeTool == CanvasTool.CLONE) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color.Transparent)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeTool == CanvasTool.REMOVE) {
                        StudioPillButton(
                            text = if (removeSettings.eraseMaskMode) "Hapus Mask" else "Kuas Mask",
                            selected = removeSettings.eraseMaskMode,
                            onClick = onToggleRemoveEraseMask,
                            tag = "remove_erase_mask_toggle"
                        )
                        StudioPillButton(
                            text = removeSettings.algorithmMode.label,
                            selected = false,
                            onClick = onCycleRemoveMode,
                            tag = "remove_mode_cycle_btn"
                        )
                        StudioPillButton("AI", false, onOpenRetouchSettings, "remove_settings_btn")
                        if (removePointCount > 0 && !removeProcessingActive) {
                            Box(Modifier.width(1.dp).height(20.dp).background(Color.Transparent))
                            StudioPillButton("Undo", false, onUndoRemoveStroke, "remove_undo_stroke")
                            StudioPillButton("Bersih", false, onClearRemove, "remove_clear", destructive = true)
                            StudioPillButton("Terapkan", true, onApplyRemove, "remove_apply")
                        }
                    } else {
                        StudioPillButton(
                            text = if (cloneSettingSource) "Pilih Sumber…" else "Sumber",
                            selected = cloneSettingSource,
                            onClick = onPickCloneSource,
                            tag = "clone_pick_source_btn"
                        )
                        StudioPillButton(
                            text = if (cloneSourceLocked) "Tetap" else "Sejajar",
                            selected = cloneSourceLocked,
                            onClick = onToggleCloneLock,
                            tag = "clone_lock_toggle_btn"
                        )
                        StudioPillButton("Opsi", false, onOpenRetouchSettings, "retouch_settings_btn")
                    }
                }
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }

            // Tone retouch contextual bar: rentang Dodge/Burn atau mode Sponge
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded &&
                (activeTool == CanvasTool.DODGE || activeTool == CanvasTool.BURN || activeTool == CanvasTool.SPONGE) -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color.Transparent)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeTool == CanvasTool.SPONGE) {
                        SpongeMode.entries.forEach { mode ->
                            StudioPillButton(
                                text = mode.label,
                                selected = spongeMode == mode,
                                onClick = { onSelectSpongeMode(mode) },
                                tag = "sponge_mode_${mode.name.lowercase()}"
                            )
                        }
                    } else {
                        ToneRange.entries.forEach { range ->
                            StudioPillButton(
                                text = range.label,
                                selected = toneRange == range,
                                onClick = { onSelectToneRange(range) },
                                tag = "tone_range_${range.name.lowercase()}"
                            )
                        }
                    }
                }
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }

            // Active Vector Bezier path commit actions (shown only after nodes are placed)
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded &&
                activeTool == CanvasTool.VECTOR && vectorNodeCount > 0 -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color.Transparent)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (vectorNodeCount >= 3) {
                        StudioPillButton(
                            text = if (vectorClosed) "Terbuka" else "Tutup",
                            selected = vectorClosed,
                            onClick = onToggleVectorClosed,
                            tag = "vector_close_toggle"
                        )
                    }
                    if (vectorClosed && vectorNodeCount >= 3) {
                        StudioPillButton(
                            text = if (vectorFillEnabled) "Isi" else "Garis",
                            selected = vectorFillEnabled,
                            onClick = onToggleVectorFill,
                            tag = "vector_fill_toggle"
                        )
                    }
                    StudioPillButton("Undo", false, onUndoVectorNode, "vector_undo_node")
                    StudioPillButton("Bersih", false, onClearVectorPath, "vector_clear_btn", destructive = true)
                    if (vectorNodeCount >= 2) {
                        StudioPillButton("Terapkan", true, onApplyVectorPath, "vector_apply_btn")
                    }
                }
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }

            // Shape tool contextual strip: pilih bentuk & mode isi/garis
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded &&
                activeTool == CanvasTool.SHAPE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color.Transparent)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StudioPillButton(
                        text = if (shapeFilled) "Isi" else "Garis",
                        selected = shapeFilled,
                        onClick = onToggleShapeFilled,
                        tag = "shape_fill_toggle"
                    )
                    ShapeDrawMode.entries.forEach { mode ->
                        ShapeModePreviewButton(
                            mode = mode,
                            selected = shapeDrawMode == mode,
                            onClick = { onSelectShapeMode(mode) },
                            tag = "shape_mode_${mode.name.lowercase()}"
                        )
                    }
                }
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }

            // Independent 4-Edge Crop confirm bar
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded && activeTool == CanvasTool.CROP -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Color.Transparent)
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
                HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
            }
        }

        // Slider cepat ala ibisPaint, tepat di atas toolbar. Tombol ukuran menyembunyikan/menampilkannya.
        val usesTolerance = activeTool == CanvasTool.MAGIC_SELECT || activeTool == CanvasTool.FILL
        if (showSizeStrip && (sizeRingInteractive || usesTolerance) &&
            !toolPopoverOpen && !colorPickerOpen && !brushPickerOpen && !drawerExpanded &&
            !quadTransformActive && removePreview == null
        ) {
            BrushQuickSliders(
                showSize = usesBrushSize,
                // Hapus Objek dan Spot Heal tidak memakai opasitas.
                showOpacity = sizeRingInteractive && activeTool != CanvasTool.REMOVE && activeTool != CanvasTool.SPOT_HEAL,
                showTolerance = usesTolerance,
                sizePx = brushSizePx,
                opacity = brushOpacity,
                tolerance = selectionTolerance,
                onSizeChange = onBrushSizeChange,
                onOpacityChange = onBrushOpacityChange,
                onAdjustTolerance = onAdjustTolerance,
                // Ukuran dalam diameter piksel dokumen; radius mesin = ukuran / 2.
                sizeRange = when {
                    activeTool == CanvasTool.SPOT_HEAL -> 10f..57f
                    isRetouchGroupTool(activeTool) -> 10f..80f
                    else -> 1f..80f
                },
                minOpacity = if (activeTool == CanvasTool.CLONE || activeTool == CanvasTool.HEALING_BRUSH) 0.1f else 0.05f,
                opacityLabel = if (activeTool == CanvasTool.DODGE || activeTool == CanvasTool.BURN || activeTool == CanvasTool.SPONGE) "kekuatan" else "opasitas"
            )
        }

        HorizontalDivider(color = Color.Transparent, thickness = 1.dp)

        // Single 54dp Bottom Tool Bar (dynamic order & top/bottom transferable!)
        if (toolbarState != null && toolbarCallbacks != null) {
            val visibleBottom = visibleToolbarEntries(toolVisibility.bottomBarOrder, toolVisibility)
            if (visibleBottom.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .background(StudioBackdrop)
                        .testTag("bottom_toolbar_dynamic"),
                    contentAlignment = Alignment.Center
                ) {
                    DynamicToolbarRow(
                        entries = toolVisibility.bottomBarOrder,
                        state = toolbarState,
                        callbacks = toolbarCallbacks,
                        isTopBar = false,
                        modifier = Modifier.height(54.dp)
                    )
                }
            }
            return@Column
        }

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
                    onToggleToolPopover()
                },
                testTag = "bottom_tool_switcher",
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridView,
                    contentDescription = "Pilih alat",
                    tint = if (toolPopoverOpen) AccentCoral else AccentIvory,
                    modifier = Modifier.size(21.dp)
                )
            }

            // 2. Active Tool Quick-Badge (Brush Picker for painting tools, Tool Popover otherwise)
            BarIconSlot(
                selected = brushPickerOpen,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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

            // Brush size is controlled by the contextual slider above; no duplicate px badge here.

            // 4. Color Swatch Square (opens full "Warna" panel)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save WebP", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onExport(ExportFormat.WEBP) },
                        modifier = Modifier.testTag("menu_save_webp")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Photo, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp)) },
                        text = { Text("Save PDF", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onExport(ExportFormat.PDF) },
                        modifier = Modifier.testTag("menu_save_pdf")
                    )
                    DropdownMenuItem(
                        leadingIcon = { Icon(Icons.Rounded.Settings, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(18.dp)) },
                        text = { Text("Pengaturan", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = { backMenuOpen = false; onOpenSettings() },
                        modifier = Modifier.testTag("menu_settings")
                    )
                    HorizontalDivider(color = Color.Transparent, thickness = 1.dp)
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

@Composable
private fun ShapeModePreviewButton(
    mode: ShapeDrawMode,
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    modifier: Modifier = Modifier
) {
    val sizeDp = 44.dp
    Box(
        modifier = modifier
            .size(sizeDp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) AccentCoralSoft else StudioCard.copy(alpha = 0.78f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentCoral else StudioDivider.copy(alpha = 0.6f),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val strokeColor = if (selected) AccentCoral else AccentIvory
            if (mode == ShapeDrawMode.LINE) {
                drawLine(
                    color = strokeColor,
                    start = Offset(2f, size.height - 2f),
                    end = Offset(size.width - 2f, 2f),
                    strokeWidth = 2.5f,
                    cap = StrokeCap.Round
                )
            } else {
                val path = ShapePaths.build(mode, 2f, 2f, size.width - 2f, size.height - 2f)
                path?.asComposePath()?.let { composePath ->
                    drawPath(
                        path = composePath,
                        color = strokeColor,
                        style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
            }
        }
    }
}
