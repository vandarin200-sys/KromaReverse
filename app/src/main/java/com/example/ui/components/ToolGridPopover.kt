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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.FormatColorFill
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Healing
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Polyline
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Square
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasTool
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

private data class PopoverToolEntry(
    val primaryTool: CanvasTool,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val groupTools: Set<CanvasTool> = setOf(primaryTool)
)

private data class PopoverToolSection(
    val title: String,
    val items: List<PopoverToolEntry>
)

private val PopoverSections: List<PopoverToolSection> = listOf(
    PopoverToolSection(
        title = "Navigasi & Kanvas",
        items = listOf(
            PopoverToolEntry(
                primaryTool = CanvasTool.PAN,
                label = "Transformasi",
                subtitle = "Geser, zoom & putar",
                icon = Icons.Rounded.OpenWith,
                groupTools = setOf(CanvasTool.PAN, CanvasTool.HAND, CanvasTool.ZOOM)
            ),
            PopoverToolEntry(
                primaryTool = CanvasTool.CROP,
                label = "Potong",
                subtitle = "Atur ulang bingkai",
                icon = Icons.Rounded.Crop
            )
        )
    ),
    PopoverToolSection(
        title = "Gambar & Retouch",
        items = listOf(
            PopoverToolEntry(
                primaryTool = CanvasTool.BRUSH,
                label = "Kuas",
                subtitle = "Gambar, hapus, noda",
                icon = Icons.Rounded.Brush,
                groupTools = setOf(CanvasTool.BRUSH, CanvasTool.ERASER, CanvasTool.SMUDGE)
            ),
            PopoverToolEntry(
                primaryTool = CanvasTool.REMOVE,
                label = "Retouch",
                subtitle = "Hapus objek & clone",
                icon = Icons.Rounded.Healing,
                groupTools = setOf(CanvasTool.REMOVE, CanvasTool.CLONE)
            )
        )
    ),
    PopoverToolSection(
        title = "Seleksi & Isi",
        items = listOf(
            PopoverToolEntry(
                primaryTool = CanvasTool.RECT_SELECT,
                label = "Seleksi",
                subtitle = "Kotak, elips, laso, wand",
                icon = Icons.Rounded.SelectAll,
                groupTools = setOf(
                    CanvasTool.RECT_SELECT,
                    CanvasTool.ELLIPSE_SELECT,
                    CanvasTool.LASSO,
                    CanvasTool.MAGIC_SELECT
                )
            ),
            PopoverToolEntry(
                primaryTool = CanvasTool.SHAPE,
                label = "Bentuk & Isi",
                subtitle = "Kotak, elips, garis, cat",
                icon = Icons.Rounded.Square,
                groupTools = setOf(CanvasTool.SHAPE, CanvasTool.FILL)
            )
        )
    ),
    PopoverToolSection(
        title = "Teks & Warna",
        items = listOf(
            PopoverToolEntry(
                primaryTool = CanvasTool.TEXT,
                label = "Teks",
                subtitle = "Tambah, edit & putar",
                icon = Icons.Rounded.TextFields
            ),
            PopoverToolEntry(
                primaryTool = CanvasTool.LOUPE,
                label = "Pipet",
                subtitle = "Ambil warna kanvas",
                icon = Icons.Rounded.Colorize
            )
        )
    ),
    PopoverToolSection(
        title = "Efek & Otomasi",
        items = listOf(
            PopoverToolEntry(
                primaryTool = CanvasTool.FX_FILTER,
                label = "Filter & FX",
                subtitle = "Warna & gaya layer",
                icon = Icons.Rounded.AutoFixHigh
            ),
            PopoverToolEntry(
                primaryTool = CanvasTool.ACTIONS,
                label = "Actions",
                subtitle = "Makro otomatis PSD",
                icon = Icons.Rounded.PlayCircle
            )
        )
    )
)

/** Helper predicates shared between ToolGridPopover and BottomToolBar. */
fun isPaintGroupTool(tool: CanvasTool): Boolean =
    tool == CanvasTool.BRUSH || tool == CanvasTool.ERASER || tool == CanvasTool.SMUDGE

fun isRetouchGroupTool(tool: CanvasTool): Boolean =
    tool == CanvasTool.REMOVE || tool == CanvasTool.CLONE

fun isSelectionGroupTool(tool: CanvasTool): Boolean =
    tool == CanvasTool.RECT_SELECT ||
        tool == CanvasTool.ELLIPSE_SELECT ||
        tool == CanvasTool.LASSO ||
        tool == CanvasTool.MAGIC_SELECT

fun isShapeOrFillGroupTool(tool: CanvasTool): Boolean =
    tool == CanvasTool.SHAPE || tool == CanvasTool.FILL

fun isTransformGroupTool(tool: CanvasTool): Boolean =
    tool == CanvasTool.PAN || tool == CanvasTool.HAND || tool == CanvasTool.ZOOM

/**
 * Icon helper shared between ToolGridPopover and BottomToolBar quick-badge.
 */
fun iconForCanvasTool(tool: CanvasTool): ImageVector = when (tool) {
    CanvasTool.PAN -> Icons.Rounded.OpenWith
    CanvasTool.HAND -> Icons.Rounded.PanTool
    CanvasTool.ZOOM -> Icons.Rounded.ZoomIn
    CanvasTool.RECT_SELECT -> Icons.Rounded.SelectAll
    CanvasTool.ELLIPSE_SELECT -> Icons.Rounded.RadioButtonUnchecked
    CanvasTool.MAGIC_SELECT -> Icons.Rounded.AutoAwesome
    CanvasTool.LASSO -> Icons.Rounded.Gesture
    CanvasTool.FX_FILTER -> Icons.Rounded.AutoFixHigh
    CanvasTool.BRUSH -> Icons.Rounded.Brush
    CanvasTool.ERASER -> Icons.Rounded.CleaningServices
    CanvasTool.REMOVE -> Icons.Rounded.Healing
    CanvasTool.CLONE -> Icons.Rounded.ContentCopy
    CanvasTool.SMUDGE -> Icons.Rounded.BlurOn
    CanvasTool.FILL -> Icons.Rounded.FormatColorFill
    CanvasTool.SHAPE -> Icons.Rounded.Square
    CanvasTool.VECTOR -> Icons.Rounded.Polyline
    CanvasTool.TEXT -> Icons.Rounded.TextFields
    CanvasTool.LOUPE -> Icons.Rounded.Colorize
    CanvasTool.CROP -> Icons.Rounded.Crop
    CanvasTool.ACTIONS -> Icons.Rounded.PlayCircle
}

/**
 * Consolidated, categorized Tool Popover anchored directly above BottomToolBar.
 * Replaces the old cluttered 20-button flat list with 10 crisp, unambiguous tools.
 */
@Composable
fun ToolGridPopover(
    activeTool: CanvasTool,
    activeInspector: ActiveInspector,
    onSelectTool: (CanvasTool) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .width(304.dp)
            .testTag("tool_grid_popover"),
        horizontalAlignment = Alignment.Start
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 468.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(StudioSheet.copy(alpha = 0.98f))
                .border(1.dp, StudioDivider, RoundedCornerShape(16.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PopoverSections.forEach { section ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = section.title.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = InkMuted,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        section.items.forEach { entry ->
                            PopoverCell(
                                entry = entry,
                                selected = isEntrySelected(entry, activeTool, activeInspector),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val target = if (activeTool in entry.groupTools) activeTool else entry.primaryTool
                                    onSelectTool(target)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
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
    CanvasTool.FX_FILTER -> activeInspector == ActiveInspector.ADJUST || activeInspector == ActiveInspector.STYLE
    CanvasTool.ACTIONS -> activeInspector == ActiveInspector.ACTION
    else -> activeInspector == ActiveInspector.NONE && activeTool in entry.groupTools
}

@Composable
private fun PopoverCell(
    entry: PopoverToolEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(if (selected) StudioCardElevated else Color.Transparent)
            .border(
                width = 1.dp,
                color = if (selected) AccentCoral.copy(alpha = 0.8f) else StudioDivider.copy(alpha = 0.55f),
                shape = RoundedCornerShape(11.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 8.dp)
            .testTag("popover_tool_${entry.primaryTool.name.lowercase()}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (selected) AccentCoral.copy(alpha = 0.16f) else StudioDivider.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = entry.icon,
                contentDescription = entry.label,
                tint = if (selected) AccentCoral else AccentIvory,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected) InkPrimary else AccentIvory,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, lineHeight = 11.sp),
                color = InkMuted,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
