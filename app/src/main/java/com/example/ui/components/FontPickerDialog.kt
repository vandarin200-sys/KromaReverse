package com.example.ui.components

import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.engine.data.CustomFontRecord
import com.example.engine.model.TextFontOption
import com.example.engine.shader.TextRenderer
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

/**
 * Large modal font picker box showing real visual font thumbnails (the preview text matches
 * the font's own name rendered in its real Typeface) plus a button to install .ttf/.otf fonts
 * directly from device storage via Android SAF.
 */
@Composable
fun FontPickerDialog(
    selectedBuiltIn: TextFontOption,
    selectedCustomFontId: String?,
    customFonts: List<CustomFontRecord>,
    onSelectBuiltIn: (TextFontOption) -> Unit,
    onSelectCustom: (CustomFontRecord) -> Unit,
    onDeleteCustom: (CustomFontRecord) -> Unit,
    onInstallFromDevice: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.78f)
                .clip(RoundedCornerShape(18.dp))
                .background(StudioSheet)
                .border(1.dp, StudioDivider, RoundedCornerShape(18.dp))
                .testTag("font_picker_dialog")
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(start = 18.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pilih Fon",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("font_picker_close")
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup", tint = InkSecondary, modifier = Modifier.size(22.dp))
                }
            }

            HorizontalDivider(color = StudioDivider, thickness = 1.dp)

            // Prominent button to install .ttf / .otf font from device
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(AccentIvory)
                    .clickable(onClick = onInstallFromDevice)
                    .padding(horizontal = 14.dp)
                    .testTag("install_device_font_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = StudioBackdrop, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Pasang Fon dari Perangkat (.ttf / .otf)",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = StudioBackdrop
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customFonts.isNotEmpty()) {
                    item {
                        Text(
                            text = "Fon Perangkat (${customFonts.size})",
                            style = MaterialTheme.typography.labelSmall,
                            color = InkSecondary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                        )
                    }
                    items(customFonts, key = { it.id }) { font ->
                        val tf = remember(font.id, font.filePath) {
                            TextRenderer.customTypefaceFor(font.id)
                                ?: runCatching { Typeface.createFromFile(font.filePath) }.getOrNull()
                        }
                        FontThumbnailCard(
                            fontName = font.name,
                            badge = "Perangkat",
                            typeface = tf,
                            selected = selectedCustomFontId == font.id,
                            onSelect = { onSelectCustom(font) },
                            onDelete = { onDeleteCustom(font) }
                        )
                    }
                }

                item {
                    Text(
                        text = "Fon Bawaan",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkSecondary,
                        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
                    )
                }

                items(TextFontOption.entries, key = { it.name }) { opt ->
                    val tf = remember(opt) { TextRenderer.typefaceFor(opt) }
                    FontThumbnailCard(
                        fontName = opt.label,
                        badge = "Bawaan",
                        typeface = tf,
                        selected = selectedCustomFontId == null && selectedBuiltIn == opt,
                        onSelect = { onSelectBuiltIn(opt) },
                        onDelete = null
                    )
                }

                item {
                    Spacer(Modifier.height(14.dp))
                }
            }
        }
    }
}

@Composable
private fun FontThumbnailCard(
    fontName: String,
    badge: String,
    typeface: Typeface?,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: (() -> Unit)?
) {
    val fontFamily = remember(typeface) {
        if (typeface != null) FontFamily(typeface) else FontFamily.Default
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) StudioCardElevated else StudioCard)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) AccentCoral else StudioDivider,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onSelect)
            .padding(start = 16.dp, end = if (onDelete != null) 4.dp else 14.dp, top = 12.dp, bottom = 12.dp)
            .testTag("font_card_${fontName.lowercase().replace(' ', '_')}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            // Crisp thumbnail rendering the font's own name in its actual Typeface
            Text(
                text = fontName,
                fontFamily = fontFamily,
                fontSize = 24.sp,
                lineHeight = 28.sp,
                color = Color(0xFFF6F6F4),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = badge,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (selected) AccentCoral else InkMuted
            )
        }

        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Dipilih",
                tint = AccentCoral,
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(20.dp)
            )
        }

        if (onDelete != null) {
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Hapus fon",
                    tint = InkMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
