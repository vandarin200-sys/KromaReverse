package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.export.ExportFormat
import com.example.engine.model.KromaDocument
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

/**
 * Photoshop-style crisp Document Tab Strip placed directly beneath the micro header.
 * Format: | 01 | | 02 | | 03 | ...
 * - Uses tabular-nums centered indices with optional mini thumbnail.
 * - Automatically compacts to index-only width when > 6 open files on narrow viewports.
 * - Active tab elevates 1 surface step and displays a solid 2dp bottom indicator (zero glow/pills).
 * - Tap = switch, Long-press = context sheet (Close, Duplicate, Save PNG/JPG/PSD),
 *   Swipe-up or × = close.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DocumentTabStrip(
    openDocuments: List<KromaDocument>,
    activeDocId: String?,
    dirtyFlags: Map<String, Boolean>,
    onSelectDocument: (String) -> Unit,
    onCloseDocument: (String) -> Unit,
    onDuplicateDocument: (String) -> Unit,
    onExportDocument: (String, ExportFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var contextDoc by remember { mutableStateOf<KromaDocument?>(null) }

    val activeIndex = openDocuments.indexOfFirst { it.id == activeDocId }
    LaunchedEffect(activeIndex, openDocuments.size) {
        if (activeIndex >= 0) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(StudioBackdrop)
    ) {
        // Responsive density rule: hide mini thumbnail & tighten width when >6 docs on narrow screens
        val compactMode = openDocuments.size > 6 && maxWidth < 520.dp
        val showThumbs = !compactMode && openDocuments.size <= 8
        val tabMinWidth = if (compactMode) 52.dp else if (showThumbs) 78.dp else 60.dp

        LazyRow(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            itemsIndexed(openDocuments, key = { _, doc -> doc.id }) { idx, doc ->
                val isActive = doc.id == activeDocId
                val isDirty = dirtyFlags[doc.id] == true
                val indexLabel = (idx + 1).toString().padStart(2, '0')
                val tabBg by animateColorAsState(
                    targetValue = if (isActive) StudioCardElevated else StudioSheet,
                    animationSpec = tween(140),
                    label = "tabBg"
                )
                var dragSum by remember(doc.id) { mutableFloatStateOf(0f) }

                Row(
                    modifier = Modifier
                        .height(38.dp)
                        .testTag("doc_tab_${indexLabel}")
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(min = tabMinWidth)
                            .fillMaxHeight()
                            .background(tabBg)
                            .pointerInput(doc.id, openDocuments.size) {
                                detectVerticalDragGestures(
                                    onDragStart = { dragSum = 0f },
                                    onDragEnd = {
                                        if (dragSum < -38f) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onCloseDocument(doc.id)
                                        }
                                        dragSum = 0f
                                    },
                                    onDragCancel = { dragSum = 0f },
                                    onVerticalDrag = { _, dragAmount -> dragSum += dragAmount }
                                )
                            }
                            .combinedClickable(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSelectDocument(doc.id)
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    contextDoc = doc
                                }
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxHeight()
                                .padding(horizontal = if (compactMode) 6.dp else 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (showThumbs) {
                                val thumb = remember(doc.id, doc.referenceComposite, doc.layers.firstOrNull()?.bitmap) {
                                    doc.referenceComposite ?: doc.layers.firstOrNull { it.bitmap != null && !it.bitmap.isRecycled }?.bitmap
                                }
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .background(StudioBackdrop)
                                ) {
                                    if (thumb != null && !thumb.isRecycled) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = doc.name,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.matchParentSize()
                                        )
                                    }
                                }
                                Spacer(Modifier.width(6.dp))
                            }

                            Text(
                                text = indexLabel,
                                style = NumericReadoutStyle.copy(
                                    fontSize = 11.sp,
                                    letterSpacing = 0.6.sp
                                ),
                                color = if (isActive) InkPrimary else InkMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )

                            if (isDirty) {
                                Spacer(Modifier.width(3.dp))
                                Box(
                                    modifier = Modifier
                                        .size(4.dp)
                                        .background(AccentCoral, CircleShape)
                                )
                            }

                            if (isActive && !compactMode && openDocuments.size > 1) {
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(16.dp)
                                        .combinedClickable(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onCloseDocument(doc.id)
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Tutup dokumen $indexLabel",
                                        tint = InkSecondary,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }
                        }

                        // Crisp 2dp solid bottom indicator on active tab (strictly no glow/neon)
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(2.dp)
                                    .background(AccentIvory)
                            )
                        }
                    }

                    // Crisp 1px vertical separator between tabs
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(StudioDivider)
                    )
                }
            }
        }

        // Right-edge subtle fade cue when > 6 docs overflow horizontally
        if (listState.canScrollForward) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(24.dp)
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, StudioBackdrop.copy(alpha = 0.9f))
                        )
                    )
            )
        }

        HorizontalDivider(
            color = StudioDivider,
            thickness = 1.dp,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }

    // Long-press document context sheet (Close, Duplicate, Save/Export)
    contextDoc?.let { target ->
        val targetIndex = openDocuments.indexOfFirst { it.id == target.id }
        val badge = if (targetIndex >= 0) (targetIndex + 1).toString().padStart(2, '0') else "--"
        ModalBottomSheet(
            onDismissRequest = { contextDoc = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = StudioSheet,
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 8.dp)
                        .width(34.dp)
                        .height(3.dp)
                        .background(InkMuted.copy(alpha = 0.5f))
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = badge,
                        style = NumericReadoutStyle.copy(fontSize = 12.sp),
                        color = AccentIvory,
                        modifier = Modifier
                            .background(StudioCardElevated)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = target.name.substringBeforeLast('.').ifBlank { target.name },
                            style = MaterialTheme.typography.titleSmall,
                            color = InkPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${target.width}×${target.height} · ${target.layers.size} layer",
                            style = NumericReadoutStyle.copy(fontSize = 10.sp),
                            color = InkMuted
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.Rounded.ContentCopy, "Duplikat dokumen", InkPrimary) {
                    contextDoc = null
                    onDuplicateDocument(target.id)
                }
                SheetActionRow(Icons.Rounded.Image, "Simpan sebagai PNG", InkPrimary) {
                    contextDoc = null
                    onExportDocument(target.id, ExportFormat.PNG)
                }
                SheetActionRow(Icons.Rounded.Photo, "Simpan sebagai JPG", InkPrimary) {
                    contextDoc = null
                    onExportDocument(target.id, ExportFormat.JPG)
                }
                SheetActionRow(Icons.Rounded.Layers, "Simpan sebagai PSD", InkPrimary) {
                    contextDoc = null
                    onExportDocument(target.id, ExportFormat.PSD)
                }
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)
                SheetActionRow(Icons.Rounded.Close, "Tutup dokumen", AccentCoral) {
                    contextDoc = null
                    onCloseDocument(target.id)
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun SheetActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = tint)
    }
}
