package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixNormal
import androidx.compose.material.icons.rounded.AutoFixOff
import androidx.compose.material.icons.rounded.BackHand
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ControlCamera
import androidx.compose.material.icons.rounded.ControlPointDuplicate
import androidx.compose.material.icons.rounded.CropFree
import androidx.compose.material.icons.rounded.CropRotate
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.Polyline
import androidx.compose.material.icons.rounded.Title
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasTool
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.ToolVisibilityConfig
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentCoralSoft
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

private data class PopoverToolEntry(
    val primaryTool: CanvasTool,
    val label: String,
    val icon: ImageVector,
    val groupTools: Set<CanvasTool> = setOf(primaryTool)
)

/**
 * Symmetrical 3×3 studio tool grid (9 tools; Pipet removed from menu and triggered via
 * long-pressing the Brush tool directly on the canvas).
 */
private val PopoverToolGridRows: List<List<PopoverToolEntry>> = listOf(
    listOf(
        PopoverToolEntry(
            primaryTool = CanvasTool.BRUSH,
            label = "Kuas",
            icon = Icons.Rounded.Draw,
            groupTools = setOf(CanvasTool.BRUSH, CanvasTool.ERASER, CanvasTool.SMUDGE)
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.REMOVE,
            label = "Retouch",
            icon = Icons.Rounded.AutoFixNormal,
            groupTools = setOf(
                CanvasTool.REMOVE,
                CanvasTool.CLONE,
                CanvasTool.DODGE,
                CanvasTool.BURN,
                CanvasTool.SPONGE
            )
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.RECT_SELECT,
            label = "Seleksi",
            icon = Icons.Rounded.CropFree,
            groupTools = setOf(
                CanvasTool.RECT_SELECT,
                CanvasTool.ELLIPSE_SELECT,
                CanvasTool.LASSO,
                CanvasTool.MAGIC_SELECT
            )
        )
    ),
    listOf(
        PopoverToolEntry(
            primaryTool = CanvasTool.SHAPE,
            label = "Bentuk",
            icon = Icons.Rounded.Category,
            groupTools = setOf(CanvasTool.SHAPE, CanvasTool.FILL, CanvasTool.LASSO_FILL, CanvasTool.VECTOR)
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.TEXT,
            label = "Teks",
            icon = Icons.Rounded.Title
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.CROP,
            label = "Potong",
            icon = Icons.Rounded.CropRotate
        )
    ),
    listOf(
        PopoverToolEntry(
            primaryTool = CanvasTool.PAN,
            label = "Kanvas",
            icon = Icons.Rounded.ControlCamera,
            groupTools = setOf(CanvasTool.PAN, CanvasTool.HAND, CanvasTool.ZOOM)
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.FX_FILTER,
            label = "Filter FX",
            icon = Icons.Rounded.Tune
        ),
        PopoverToolEntry(
            primaryTool = CanvasTool.ACTIONS,
            label = "Actions",
            icon = Icons.Rounded.Bolt
        )
    )
)

/** Shared tool group sets so UI visibility checks stay consistent across all surfaces. */
val PaintGroupTools: List<CanvasTool> = listOf(CanvasTool.BRUSH, CanvasTool.ERASER, CanvasTool.SMUDGE)
val RetouchGroupTools: List<CanvasTool> = listOf(
    CanvasTool.REMOVE, CanvasTool.CLONE, CanvasTool.DODGE, CanvasTool.BURN, CanvasTool.SPONGE
)
val SelectionGroupTools: List<CanvasTool> = listOf(
    CanvasTool.RECT_SELECT, CanvasTool.ELLIPSE_SELECT, CanvasTool.LASSO, CanvasTool.MAGIC_SELECT
)
val ShapeOrFillGroupTools: List<CanvasTool> = listOf(
    CanvasTool.SHAPE, CanvasTool.FILL, CanvasTool.LASSO_FILL, CanvasTool.VECTOR
)
val TransformGroupTools: List<CanvasTool> = listOf(CanvasTool.PAN, CanvasTool.HAND, CanvasTool.ZOOM)

/** Helper predicates shared between ToolGridPopover, StudioMicroHeader and BottomToolBar. */
fun isPaintGroupTool(tool: CanvasTool): Boolean = tool in PaintGroupTools

fun isRetouchGroupTool(tool: CanvasTool): Boolean = tool in RetouchGroupTools

fun isSelectionGroupTool(tool: CanvasTool): Boolean = tool in SelectionGroupTools

fun isShapeOrFillGroupTool(tool: CanvasTool): Boolean = tool in ShapeOrFillGroupTools

fun isTransformGroupTool(tool: CanvasTool): Boolean = tool in TransformGroupTools

/**
 * Unified modern icon helper shared between ToolGridPopover and BottomToolBar quick-badge.
 */
fun iconForCanvasTool(tool: CanvasTool): ImageVector = when (tool) {
    CanvasTool.PAN -> Icons.Rounded.ControlCamera
    CanvasTool.HAND -> Icons.Rounded.BackHand
    CanvasTool.ZOOM -> Icons.Rounded.ZoomIn
    CanvasTool.RECT_SELECT -> Icons.Rounded.CropFree
    CanvasTool.ELLIPSE_SELECT -> Icons.Rounded.Adjust
    CanvasTool.MAGIC_SELECT -> Icons.Rounded.AutoAwesome
    CanvasTool.LASSO -> Icons.Rounded.Gesture
    CanvasTool.FX_FILTER -> Icons.Rounded.Tune
    CanvasTool.BRUSH -> Icons.Rounded.Draw
    CanvasTool.ERASER -> Icons.Rounded.AutoFixOff
    CanvasTool.REMOVE -> Icons.Rounded.AutoFixNormal
    CanvasTool.CLONE -> Icons.Rounded.ControlPointDuplicate
    CanvasTool.DODGE -> Icons.Rounded.WbSunny
    CanvasTool.BURN -> Icons.Rounded.DarkMode
    CanvasTool.SPONGE -> Icons.Rounded.InvertColors
    CanvasTool.SMUDGE -> Icons.Rounded.WaterDrop
    CanvasTool.FILL -> Icons.Rounded.FormatColorFill
    CanvasTool.LASSO_FILL -> Icons.Rounded.FormatPaint
    CanvasTool.SHAPE -> Icons.Rounded.Category
    CanvasTool.VECTOR -> Icons.Rounded.Polyline
    CanvasTool.TEXT -> Icons.Rounded.Title
    CanvasTool.LOUPE -> Icons.Rounded.Colorize
    CanvasTool.CROP -> Icons.Rounded.CropRotate
    CanvasTool.ACTIONS -> Icons.Rounded.Bolt
}

/**
 * Redesigned symmetrical 3×3 studio Tools popover anchored above BottomToolBar.
 * - Clean icon-first square tiles with generous touch targets and clear active indicator
 * - Pipet removed from the menu and accessible anywhere by long-pressing the Brush on canvas
 */
@Composable
fun ToolGridPopover(
    activeTool: CanvasTool,
    activeInspector: ActiveInspector,
    onSelectTool: (CanvasTool) -> Unit,
    toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    onOpenSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val baseEntries = PopoverToolGridRows.flatten()
    val registeredTools = baseEntries.flatMap { it.groupTools }.toSet() + CanvasTool.LOUPE
    // Auto-include any future CanvasTool added outside PopoverToolGridRows
    val dynamicExtraEntries = CanvasTool.entries
        .filter { it !in registeredTools }
        .map { extra ->
            PopoverToolEntry(
                primaryTool = extra,
                label = extra.label,
                icon = iconForCanvasTool(extra),
                groupTools = setOf(extra)
            )
        }
    val visibleEntries = (baseEntries + dynamicExtraEntries).filter { entry ->
        val hasVisibleTool = toolVisibility.isAnyVisible(entry.groupTools)
        val hasVisibleComicAction = entry.primaryTool == CanvasTool.SHAPE && (
            toolVisibility.isActionVisible(StudioQuickAction.COMIC_PANELS) ||
                toolVisibility.isActionVisible(StudioQuickAction.SPEECH_BUBBLES)
            )
        hasVisibleTool || hasVisibleComicAction
    }
    val visibleRows = visibleEntries.chunked(3)
    val activeEntry = (baseEntries + dynamicExtraEntries).firstOrNull { isEntrySelected(it, activeTool, activeInspector) }

    Column(
        modifier = modifier
            .width(292.dp)
            .testTag("tool_grid_popover"),
        horizontalAlignment = Alignment.Start
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(StudioSheet.copy(alpha = 0.98f))
                .border(1.dp, StudioDivider, RoundedCornerShape(20.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact header showing current active tool + quick customize shortcut
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Alat Studio",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    ),
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (activeEntry != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(AccentCoralSoft)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(AccentCoral)
                        )
                        Text(
                            text = activeEntry.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = AccentCoral,
                            maxLines = 1
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(StudioCard)
                        .border(1.dp, StudioDivider, CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenSettings()
                        }
                        .testTag("popover_customize_tools_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Atur visibilitas alat",
                        tint = InkSecondary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            if (visibleRows.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 18.dp)
                        .testTag("popover_empty_state"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Semua alat disembunyikan",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = InkPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Aktifkan kembali alat melalui Pengaturan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted,
                        textAlign = TextAlign.Center
                    )
                    StudioPillButton(
                        text = "Atur Visibilitas",
                        selected = true,
                        onClick = onOpenSettings,
                        tag = "popover_empty_open_settings"
                    )
                }
            } else {
                // Dynamic symmetrical 3-column grid (reflows seamlessly when tools are hidden)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    visibleRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { entry ->
                                StudioToolTile(
                                    entry = entry,
                                    selected = isEntrySelected(entry, activeTool, activeInspector),
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val target = when {
                                            activeTool in entry.groupTools -> activeTool
                                            else -> toolVisibility.firstVisibleIn(entry.groupTools) ?: entry.primaryTool
                                        }
                                        onSelectTool(target)
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - row.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = StudioDivider.copy(alpha = 0.7f))

            // Subtle gesture hint for long-press eyedropper
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop.copy(alpha = 0.65f))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Colorize,
                    contentDescription = null,
                    tint = AccentCoral,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Tahan Kuas di kanvas untuk Pipet warna",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = InkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Crisp downward pointer triangle aimed directly at the Tool Switcher button
        Canvas(
            modifier = Modifier
                .padding(start = 24.dp)
                .size(width = 16.dp, height = 8.dp)
        ) {
            val triangle = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width * 0.5f, size.height)
                close()
            }
            drawPath(path = triangle, color = StudioSheet.copy(alpha = 0.98f))
            val outline = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width * 0.5f, size.height)
                lineTo(size.width, 0f)
            }
            drawPath(path = outline, color = StudioDivider, style = Stroke(width = 1.dp.toPx()))
        }
    }
}

private fun isEntrySelected(
    entry: PopoverToolEntry,
    activeTool: CanvasTool,
    activeInspector: ActiveInspector
): Boolean = when (entry.primaryTool) {
    CanvasTool.FX_FILTER -> activeInspector == ActiveInspector.ADJUST ||
        activeInspector == ActiveInspector.FILTER ||
        activeInspector == ActiveInspector.STYLE
    CanvasTool.ACTIONS -> activeInspector == ActiveInspector.ACTION
    else -> activeInspector == ActiveInspector.NONE && activeTool in entry.groupTools
}

@Composable
private fun StudioToolTile(
    entry: PopoverToolEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) StudioCardElevated else StudioCard.copy(alpha = 0.78f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentCoral else StudioDivider.copy(alpha = 0.6f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
            .testTag("popover_tool_${entry.primaryTool.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (selected) AccentCoralSoft else StudioBackdrop.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = entry.label,
                tint = if (selected) AccentCoral else AccentIvory,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.height(5.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (selected) InkPrimary else InkSecondary,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis
        )
    }
}
