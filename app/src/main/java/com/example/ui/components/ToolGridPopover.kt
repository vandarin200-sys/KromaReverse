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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.ActiveInspector
import com.example.engine.model.CanvasTool
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

private data class PopoverToolEntry(
    val tool: CanvasTool,
    val label: String,
    val icon: ImageVector
)

private val PopoverRows: List<Pair<PopoverToolEntry, PopoverToolEntry>> = listOf(
    PopoverToolEntry(CanvasTool.PAN, "Transformasi", Icons.Rounded.OpenWith) to
        PopoverToolEntry(CanvasTool.HAND, "Tangan", Icons.Rounded.PanTool),
    PopoverToolEntry(CanvasTool.ZOOM, "Zoom", Icons.Rounded.ZoomIn) to
        PopoverToolEntry(CanvasTool.CROP, "Potong", Icons.Rounded.Crop),
    PopoverToolEntry(CanvasTool.RECT_SELECT, "Kotak Sel", Icons.Rounded.SelectAll) to
        PopoverToolEntry(CanvasTool.ELLIPSE_SELECT, "Elips Sel", Icons.Rounded.RadioButtonUnchecked),
    PopoverToolEntry(CanvasTool.LASSO, "Laso", Icons.Rounded.Gesture) to
        PopoverToolEntry(CanvasTool.MAGIC_SELECT, "Tongkat", Icons.Rounded.AutoAwesome),
    PopoverToolEntry(CanvasTool.BRUSH, "Kuas", Icons.Rounded.Brush) to
        PopoverToolEntry(CanvasTool.ERASER, "Hapus", Icons.Rounded.CleaningServices),
    PopoverToolEntry(CanvasTool.REMOVE, "Remove", Icons.Rounded.Healing) to
        PopoverToolEntry(CanvasTool.CLONE, "Clone", Icons.Rounded.ContentCopy),
    PopoverToolEntry(CanvasTool.SMUDGE, "Noda", Icons.Rounded.BlurOn) to
        PopoverToolEntry(CanvasTool.FILL, "Ember Cat", Icons.Rounded.FormatColorFill),
    PopoverToolEntry(CanvasTool.SHAPE, "Bentuk", Icons.Rounded.Square) to
        PopoverToolEntry(CanvasTool.TEXT, "Teks", Icons.Rounded.TextFields),
    PopoverToolEntry(CanvasTool.VECTOR, "Vektor", Icons.Rounded.Polyline) to
        PopoverToolEntry(CanvasTool.LOUPE, "Pipet", Icons.Rounded.Colorize),
    PopoverToolEntry(CanvasTool.FX_FILTER, "Filter FX", Icons.Rounded.AutoFixHigh) to
        PopoverToolEntry(CanvasTool.ACTIONS, "Actions", Icons.Rounded.PlayCircle)
)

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
 * Compact 2-column ibisPaint-inspired Tool Grid Popover anchored directly above BottomToolBar.
 * Darkroom neutral surface, crisp 1px border, zero neon glow, with downward pointer arrow
 * aimed at the leftmost Tool Switcher trigger.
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
            .width(224.dp)
            .testTag("tool_grid_popover"),
        horizontalAlignment = Alignment.Start
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 448.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(StudioSheet.copy(alpha = 0.97f))
                .border(1.dp, StudioDivider, RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            PopoverRows.forEach { (left, right) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PopoverCell(
                        entry = left,
                        selected = isEntrySelected(left.tool, activeTool, activeInspector),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTool(left.tool)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PopoverCell(
                        entry = right,
                        selected = isEntrySelected(right.tool, activeTool, activeInspector),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelectTool(right.tool)
                        },
                        modifier = Modifier.weight(1f)
                    )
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
            drawPath(path = triangle, color = StudioSheet.copy(alpha = 0.96f))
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
    entryTool: CanvasTool,
    activeTool: CanvasTool,
    activeInspector: ActiveInspector
): Boolean = when (entryTool) {
    CanvasTool.FX_FILTER -> activeInspector == ActiveInspector.ADJUST || activeInspector == ActiveInspector.STYLE
    CanvasTool.ACTIONS -> activeInspector == ActiveInspector.ACTION
    else -> entryTool == activeTool && activeInspector == ActiveInspector.NONE
}

@Composable
private fun PopoverCell(
    entry: PopoverToolEntry,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) StudioCardElevated else Color.Transparent)
            .border(
                width = if (selected) 1.dp else 0.dp,
                color = if (selected) AccentCoral.copy(alpha = 0.7f) else Color.Transparent,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
            .testTag("popover_tool_${entry.tool.name.lowercase()}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = entry.icon,
            contentDescription = entry.label,
            tint = if (selected) AccentCoral else AccentIvory,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = entry.label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
            color = if (selected) InkPrimary else InkSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
