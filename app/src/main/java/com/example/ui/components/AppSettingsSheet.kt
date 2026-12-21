package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.CanvasBackdropMode
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet
import kotlin.math.roundToInt

private val AppWorkspaceColors = listOf(
    0xFF14161A.toInt() to "Gelap",
    0xFF20232A.toInt() to "Abu",
    0xFF3A3E46.toInt() to "Studio",
    0xFF0B0C0E.toInt() to "Pekat",
    0xFFD8DAD6.toInt() to "Terang"
)

/**
 * Shared persisted App Settings modal accessible from both the Landing Page
 * and the Editor's Back (←) dropdown menu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsSheet(
    appearance: CanvasAppearanceSettings,
    backdropMode: CanvasBackdropMode,
    onUpdateAppearance: ((CanvasAppearanceSettings) -> CanvasAppearanceSettings) -> Unit,
    onChangeBackdropMode: (CanvasBackdropMode) -> Unit,
    onResetCoachMarks: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioSheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(34.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkMuted.copy(alpha = 0.5f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("app_settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Pengaturan",
                    tint = AccentCoral,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Pengaturan",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = InkPrimary
                )
            }

            // Section 1: Workspace & Backdrop
            Text("Ruang Kerja & Kanvas Default", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppWorkspaceColors.forEach { (argb, label) ->
                    val sel = appearance.workspaceColor == argb
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onUpdateAppearance { it.copy(workspaceColor = argb) } }
                            .padding(vertical = 4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(if (sel) 2.dp else 1.dp, if (sel) AccentCoral else StudioDivider, CircleShape)
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = if (sel) InkPrimary else InkMuted
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CanvasBackdropMode.entries.forEach { mode ->
                    StudioPillButton(
                        text = mode.label,
                        selected = backdropMode == mode,
                        onClick = { onChangeBackdropMode(mode) },
                        tag = "settings_backdrop_${mode.name.lowercase()}"
                    )
                }
            }

            HorizontalDivider(color = StudioDivider)

            // Section 2: Default Ruler, Grid & Visual Aids
            Text("Penggaris & Panduan Default", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
            AppSettingToggle("Penggaris (Ruler)", appearance.showRuler, "settings_toggle_ruler") { v ->
                onUpdateAppearance { it.copy(showRuler = v) }
            }
            AppSettingToggle("Tampilkan Grid", appearance.showGrid, "settings_toggle_grid") { v ->
                onUpdateAppearance { it.copy(showGrid = v) }
            }
            if (appearance.showGrid) {
                StudioSlider(
                    label = "Ukuran Grid",
                    value = appearance.gridSizePx.toFloat(),
                    valueRange = 16f..256f,
                    valueFormat = { "${it.roundToInt()} px" },
                    onValueChange = { v -> onUpdateAppearance { it.copy(gridSizePx = v.roundToInt()) } },
                    defaultValue = 64f
                )
            }
            AppSettingToggle("Snap ke Grid", appearance.snapToGrid, "settings_toggle_snap") { v ->
                onUpdateAppearance { it.copy(snapToGrid = v) }
            }
            AppSettingToggle("Guide Tengah", appearance.showCenterGuide, "settings_toggle_center_guide") { v ->
                onUpdateAppearance { it.copy(showCenterGuide = v) }
            }
            AppSettingToggle("Border Kanvas", appearance.showBorder, "settings_toggle_border") { v ->
                onUpdateAppearance { it.copy(showBorder = v) }
            }
            AppSettingToggle("Bayangan Kanvas", appearance.showShadow, "settings_toggle_shadow") { v ->
                onUpdateAppearance { it.copy(showShadow = v) }
            }

            HorizontalDivider(color = StudioDivider)

            // Section 3: Guidance Reset
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioCardElevated)
                    .border(1.dp, StudioDivider, RoundedCornerShape(12.dp))
                    .clickable { onResetCoachMarks() }
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .testTag("settings_reset_tips"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lightbulb,
                    contentDescription = null,
                    tint = AccentCoral,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text("Tampilkan Ulang Tips Panduan", style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
                    Text("Reset petunjuk awal saat membuka editor", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                }
            }

            Text(
                text = "KromaReverse Studio · Semua pengaturan tersimpan otomatis",
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted,
                modifier = Modifier.padding(top = 4.dp, bottom = 20.dp)
            )
        }
    }
}

@Composable
private fun AppSettingToggle(
    label: String,
    checked: Boolean,
    testTag: String,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = InkPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = StudioSheet,
                checkedTrackColor = AccentIvory,
                uncheckedThumbColor = InkMuted,
                uncheckedTrackColor = StudioCardElevated
            )
        )
    }
}
