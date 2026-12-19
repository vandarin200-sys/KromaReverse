package com.example.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.export.ExportFormat
import com.example.engine.model.CanvasTool
import com.example.engine.model.DrawerTab
import com.example.ui.theme.AccentCoral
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
            .height(26.dp)
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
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
                .width(36.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(50))
                .background(if (expanded) InkMuted.copy(alpha = 0.55f) else AccentIvory.copy(alpha = 0.85f))
        )
    }
}

/**
 * Clean bottom dock with canvas tool rail, 5 editing tabs, and a trailing ← button
 * that opens an upward popup menu (Save PNG, Save JPG, Save PSD, Kembali ke Beranda).
 */
@Composable
fun BottomThumbDock(
    activeTool: CanvasTool,
    activeTab: DrawerTab,
    drawerExpanded: Boolean,
    removePointCount: Int = 0,
    showRetouchMask: Boolean = true,
    cloneSourceLocked: Boolean = false,
    maskRevealMode: Boolean = false,
    selectionTolerance: Int = 32,
    onApplyRemove: () -> Unit = {},
    onClearRemove: () -> Unit = {},
    onToggleRetouchMask: () -> Unit = {},
    onPickCloneSource: () -> Unit = {},
    onToggleCloneLock: () -> Unit = {},
    onToggleMaskMode: () -> Unit = {},
    onAdjustTolerance: (Int) -> Unit = {},
    onSelectTool: (CanvasTool) -> Unit,
    onSelectTab: (DrawerTab) -> Unit,
    onExport: (ExportFormat) -> Unit,
    onBackToHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var backMenuOpen by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioBackdrop)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        when (activeTool) {
            CanvasTool.REMOVE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (removePointCount == 0) "Brush over object" else "Selection ready",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(if (showRetouchMask) "Hide" else "Show", false, onToggleRetouchMask, "remove_toggle_mask")
                    StudioPillButton("Clear", false, onClearRemove, "remove_clear", destructive = true)
                    StudioPillButton("Apply", true, onApplyRemove, "remove_apply")
                }
            }
            CanvasTool.CLONE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (cloneSourceLocked) "Source locked" else "Tap to sample",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton("Set source", false, onPickCloneSource, "clone_set_source")
                    StudioPillButton(if (cloneSourceLocked) "Unlock" else "Lock", cloneSourceLocked, onToggleCloneLock, "clone_lock_toggle")
                }
            }
            CanvasTool.BRUSH -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Paint layer mask",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton(if (maskRevealMode) "Reveal" else "Hide", maskRevealMode, onToggleMaskMode, "subbar_mask_mode")
                }
            }
            CanvasTool.LASSO -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(StudioSheet)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Tolerance",
                        style = MaterialTheme.typography.bodySmall,
                        color = InkSecondary
                    )
                    Text(
                        text = "$selectionTolerance",
                        style = NumericReadoutStyle,
                        color = InkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioPillButton("−8", false, { onAdjustTolerance(-8) }, "tol_dec")
                    StudioPillButton("+8", false, { onAdjustTolerance(8) }, "tol_inc")
                }
            }
            else -> Unit
        }

        HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)

        // Canvas tool rail
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioSheet)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CanvasTool.entries.forEach { tool ->
                val selected = tool == activeTool
                val icon = when (tool) {
                    CanvasTool.PAN -> Icons.Rounded.OpenWith
                    CanvasTool.BRUSH -> Icons.Rounded.Brush
                    CanvasTool.REMOVE -> Icons.Rounded.Healing
                    CanvasTool.CLONE -> Icons.Rounded.ContentCopy
                    CanvasTool.LOUPE -> Icons.Rounded.Colorize
                    CanvasTool.LASSO -> Icons.Rounded.Gesture
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) StudioCardElevated else Color.Transparent)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTool(tool)
                        }
                        .testTag("tool_${tool.name.lowercase()}"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tool.label,
                        tint = if (selected) AccentIvory else InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tool.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (selected) InkPrimary else InkMuted,
                        maxLines = 1
                    )
                }
            }
        }

        HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)

        // Primary bottom navigation bar: 5 editing tabs + trailing ← upward menu
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .background(StudioBackdrop)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DrawerTab.entries.forEach { tab ->
                val active = drawerExpanded && tab == activeTab
                val icon = when (tab) {
                    DrawerTab.LAYERS -> if (active) Icons.Rounded.Layers else Icons.Outlined.Layers
                    DrawerTab.ADJUST -> if (active) Icons.Rounded.Tune else Icons.Outlined.Tune
                    DrawerTab.STYLES -> if (active) Icons.Rounded.AutoFixHigh else Icons.Outlined.AutoFixHigh
                    DrawerTab.ACTIONS -> if (active) Icons.Rounded.PlayCircle else Icons.Outlined.PlayCircleOutline
                    DrawerTab.ASSETS -> if (active) Icons.Rounded.Collections else Icons.Outlined.Collections
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTab(tab)
                        }
                        .testTag("tab_${tab.name.lowercase()}"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) StudioCard else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = tab.label,
                            tint = if (active) AccentIvory else InkMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (active) InkPrimary else InkMuted,
                        maxLines = 1
                    )
                }
            }

            // ← Back / Save upward dropdown menu (replaces Info tab)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(54.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            backMenuOpen = true
                        }
                        .testTag("tab_back_menu"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(40.dp)
                            .height(26.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (backMenuOpen) StudioCard else Color.Transparent),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Save or return home",
                            tint = if (backMenuOpen) AccentIvory else InkSecondary,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Back",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (backMenuOpen) InkPrimary else InkSecondary,
                        maxLines = 1
                    )
                }

                DropdownMenu(
                    expanded = backMenuOpen,
                    onDismissRequest = { backMenuOpen = false },
                    modifier = Modifier.background(StudioCardElevated)
                ) {
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.Image, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                        },
                        text = { Text("Save PNG", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = {
                            backMenuOpen = false
                            onExport(ExportFormat.PNG)
                        },
                        modifier = Modifier.testTag("menu_save_png")
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.Photo, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                        },
                        text = { Text("Save JPG", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = {
                            backMenuOpen = false
                            onExport(ExportFormat.JPG)
                        },
                        modifier = Modifier.testTag("menu_save_jpg")
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.Layers, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(18.dp))
                        },
                        text = { Text("Save PSD", style = MaterialTheme.typography.bodyMedium, color = InkPrimary) },
                        onClick = {
                            backMenuOpen = false
                            onExport(ExportFormat.PSD)
                        },
                        modifier = Modifier.testTag("menu_save_psd")
                    )
                    HorizontalDivider(color = StudioDivider, thickness = 0.75.dp)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Rounded.Home, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(18.dp))
                        },
                        text = { Text("Kembali ke Beranda", style = MaterialTheme.typography.bodyMedium, color = AccentCoral) },
                        onClick = {
                            backMenuOpen = false
                            onBackToHome()
                        },
                        modifier = Modifier.testTag("menu_back_home")
                    )
                }
            }
        }
    }
}
