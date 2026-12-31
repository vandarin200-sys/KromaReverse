package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.ScatterPlot
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.brush.BrushStabilizerConfig
import com.example.engine.model.BrushAdvancedSettings
import com.example.engine.model.BrushBlendModeOption
import com.example.engine.model.BrushStrokeMode
import com.example.engine.model.BrushTexturePattern
import com.example.engine.model.BrushTipPreset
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
import java.util.Locale
import kotlin.math.roundToInt

enum class BrushSettingsTab(val label: String, val icon: ImageVector) {
    BASIC("Dasar", Icons.Rounded.Brush),
    FADE("Pudar", Icons.Rounded.Gradient),
    SHAPE("Bentuk", Icons.Rounded.RadioButtonChecked),
    JITTER("Kerlipan", Icons.Rounded.ScatterPlot),
    TYPE("Jenis", Icons.Rounded.Layers),
    DYNAMICS("Dinamis", Icons.Rounded.ShowChart),
    SETTINGS("Pengaturan", Icons.Rounded.Settings)
}

@Composable
fun BrushSettingsTabsPanel(
    preset: BrushTipPreset,
    hardness: Float,
    spacing: Float,
    scatter: Float,
    stabilizer: BrushStabilizerConfig,
    onHardnessChange: (Float) -> Unit,
    onSpacingChange: (Float) -> Unit,
    onScatterChange: (Float) -> Unit,
    onUpdatePreset: ((BrushTipPreset) -> BrushTipPreset) -> Unit,
    onUpdateStabilizer: ((BrushStabilizerConfig) -> BrushStabilizerConfig) -> Unit,
    onPickJitterColor: () -> Unit,
    onResetBrush: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember { mutableStateOf(BrushSettingsTab.BASIC) }
    val adv = preset.advanced
    val updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit = { transform ->
        onUpdatePreset { p -> p.copy(advanced = transform(p.advanced)) }
    }

    Column(modifier = modifier.background(StudioSheet)) {
        // 7-tab ibisPaint-inspired icon strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioBackdrop)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BrushSettingsTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) StudioCardElevated else Color.Transparent)
                        .clickable { activeTab = tab }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("brush_settings_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) AccentCoral else InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) InkPrimary else InkMuted,
                        maxLines = 1
                    )
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(if (selected) AccentCoral else Color.Transparent)
                    )
                }
            }
        }
        HorizontalDivider(color = StudioDivider)

        // Scrollable body for active tab
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (activeTab) {
                BrushSettingsTab.BASIC -> BasicTabContent(adv, updateAdv, onResetBrush)
                BrushSettingsTab.FADE -> FadeTabContent(adv, updateAdv, stabilizer, onUpdateStabilizer)
                BrushSettingsTab.SHAPE -> ShapeTabContent(
                    preset = preset,
                    adv = adv,
                    hardness = hardness,
                    spacing = spacing,
                    onHardnessChange = onHardnessChange,
                    onSpacingChange = onSpacingChange,
                    onUpdatePreset = onUpdatePreset,
                    updateAdv = updateAdv
                )
                BrushSettingsTab.JITTER -> JitterTabContent(
                    adv = adv,
                    scatter = scatter,
                    onScatterChange = onScatterChange,
                    updateAdv = updateAdv,
                    onPickJitterColor = onPickJitterColor
                )
                BrushSettingsTab.TYPE -> TypeTabContent(adv, updateAdv)
                BrushSettingsTab.DYNAMICS -> DynamicsTabContent(adv, updateAdv)
                BrushSettingsTab.SETTINGS -> SettingsTabContent(
                    preset = preset,
                    adv = adv,
                    stabilizer = stabilizer,
                    updateAdv = updateAdv,
                    onUpdateStabilizer = onUpdateStabilizer,
                    onResetBrush = onResetBrush,
                    onRename = onRename,
                    onDuplicate = onDuplicate,
                    onDelete = onDelete
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun BasicTabContent(
    adv: BrushAdvancedSettings,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit,
    onResetBrush: () -> Unit
) {
    SettingsSliderRow("Ketebalan Awal", adv.startThickness, 0f..1f, 0.05f, "${(adv.startThickness * 100).roundToInt()}%", "bs_start_thickness") { v ->
        updateAdv { it.copy(startThickness = v) }
    }
    SettingsSliderRow("Ketebalan Akhir", adv.endThickness, 0f..1f, 0.05f, "${(adv.endThickness * 100).roundToInt()}%", "bs_end_thickness") { v ->
        updateAdv { it.copy(endThickness = v) }
    }
    SettingsSliderRow("Kelegapan Awal", adv.startOpacity, 0f..1f, 0.05f, "${(adv.startOpacity * 100).roundToInt()}%", "bs_start_opacity") { v ->
        updateAdv { it.copy(startOpacity = v) }
    }
    SettingsSliderRow("Kelegapan Akhir", adv.endOpacity, 0f..1f, 0.05f, "${(adv.endOpacity * 100).roundToInt()}%", "bs_end_opacity") { v ->
        updateAdv { it.copy(endOpacity = v) }
    }
    Spacer(Modifier.height(4.dp))
    FullWidthActionButton("Atur Ulang Kuas", Icons.Rounded.RestartAlt, "bs_reset_basic", onResetBrush)
}

@Composable
private fun FadeTabContent(
    adv: BrushAdvancedSettings,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit,
    stabilizer: BrushStabilizerConfig,
    onUpdateStabilizer: ((BrushStabilizerConfig) -> BrushStabilizerConfig) -> Unit
) {
    SettingsSliderRow("Kelegapan Awal", adv.startOpacity, 0f..1f, 0.05f, "${(adv.startOpacity * 100).roundToInt()}%", "bs_fade_start_opac") { v ->
        updateAdv { it.copy(startOpacity = v) }
    }
    SettingsSliderRow("Kelegapan Akhir", adv.endOpacity, 0f..1f, 0.05f, "${(adv.endOpacity * 100).roundToInt()}%", "bs_fade_end_opac") { v ->
        updateAdv { it.copy(endOpacity = v) }
    }
    SettingsSliderRow("Durasi Awal Pudar", adv.fadeInLength, 0f..1f, 0.05f, "${(adv.fadeInLength * 100).roundToInt()}%", "bs_fade_in_dur") { v ->
        updateAdv { it.copy(fadeInLength = v) }
    }
    SettingsSliderRow("Durasi Akhir Pudar", adv.fadeOutLength, 0f..1f, 0.05f, "${(adv.fadeOutLength * 100).roundToInt()}%", "bs_fade_out_dur") { v ->
        updateAdv { it.copy(fadeOutLength = v) }
    }
    SettingsSwitchRow("Paksa Pudar Akhir", adv.forceFadeEnd, "bs_force_fade_end") { on ->
        updateAdv { it.copy(forceFadeEnd = on) }
    }

    SettingsSectionHeader("Blur")
    SettingsSliderRow("Tingkat Blur", adv.blurAmount, 0f..1f, 0.05f, "${(adv.blurAmount * 100).roundToInt()}%", "bs_blur_amount") { v ->
        updateAdv { it.copy(blurAmount = v) }
    }
    SettingsSliderRow("Blur Awal", adv.blurStart, 0f..1f, 0.05f, "${(adv.blurStart * 100).roundToInt()}%", "bs_blur_start") { v ->
        updateAdv { it.copy(blurStart = v) }
    }
    SettingsSliderRow("Blur Tengah", adv.blurMid, 0f..1f, 0.05f, "${(adv.blurMid * 100).roundToInt()}%", "bs_blur_mid") { v ->
        updateAdv { it.copy(blurMid = v) }
    }
    SettingsSliderRow("Blur Akhir", adv.blurEnd, 0f..1f, 0.05f, "${(adv.blurEnd * 100).roundToInt()}%", "bs_blur_end") { v ->
        updateAdv { it.copy(blurEnd = v) }
    }
    SettingsSliderRow("Blur Kerlipan", adv.blurJitter, 0f..1f, 0.05f, "${(adv.blurJitter * 100).roundToInt()}%", "bs_blur_jitter") { v ->
        updateAdv { it.copy(blurJitter = v) }
    }

    SettingsSectionHeader("Pengaturan Paksa Pudar Khusus")
    SettingsSwitchRow("Paksa Pudar Khusus", adv.customForceFade, "bs_custom_force_fade") { on ->
        updateAdv { it.copy(customForceFade = on) }
    }
    SettingsSwitchRow("Paksa Pudar", stabilizer.forceFadeEnabled || adv.forceFadeEnabled, "bs_force_fade") { on ->
        updateAdv { it.copy(forceFadeEnabled = on) }
        onUpdateStabilizer { it.copy(forceFadeEnabled = on) }
    }
    SettingsSliderRow("Panjang Awal", adv.customFadeInPct, 0f..1f, 0.05f, "${(adv.customFadeInPct * 100).roundToInt()}%", "bs_custom_fade_in") { v ->
        updateAdv { it.copy(customFadeInPct = v) }
        onUpdateStabilizer { it.copy(forceFadeLength = v.coerceIn(0.05f, 1f)) }
    }
    SettingsSliderRow("Panjang Akhir", adv.customFadeOutPct, 0f..1f, 0.05f, "${(adv.customFadeOutPct * 100).roundToInt()}%", "bs_custom_fade_out") { v ->
        updateAdv { it.copy(customFadeOutPct = v) }
    }
}

@Composable
private fun ShapeTabContent(
    preset: BrushTipPreset,
    adv: BrushAdvancedSettings,
    hardness: Float,
    spacing: Float,
    onHardnessChange: (Float) -> Unit,
    onSpacingChange: (Float) -> Unit,
    onUpdatePreset: ((BrushTipPreset) -> BrushTipPreset) -> Unit,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit
) {
    SettingsSliderRow("Spasi", spacing, 0.02f..0.8f, 0.02f, "${(spacing * 100).roundToInt()}%", "bs_spacing", onSpacingChange)
    SettingsSliderRow("Kelegapan Pola", adv.patternOpacity, 0.05f..1f, 0.05f, "${(adv.patternOpacity * 100).roundToInt()}%", "bs_pattern_opac") { v ->
        updateAdv { it.copy(patternOpacity = v) }
    }
    SettingsSwitchRow("Saturasi Kelegapan", adv.saturateOpacity, "bs_saturate_opac") { on ->
        updateAdv { it.copy(saturateOpacity = on) }
    }
    SettingsSwitchRow("Turunkan Opasitas", adv.lowerOpacity, "bs_lower_opac") { on ->
        updateAdv { it.copy(lowerOpacity = on) }
    }
    SettingsSliderRow("Sudut Awal", preset.nibAngleDeg, -90f..90f, 5f, "${preset.nibAngleDeg.roundToInt()}°", "bs_nib_angle") { v ->
        onUpdatePreset { it.copy(nibAngleDeg = v) }
    }
    SettingsSwitchRow("Mengikuti Rotasi", adv.followRotation, "bs_follow_rot") { on ->
        updateAdv { it.copy(followRotation = on) }
    }
    SettingsSliderRow("Aspek", preset.aspectRatio, 0.16f..1f, 0.04f, "${(preset.aspectRatio * 100).roundToInt()}%", "bs_aspect") { v ->
        onUpdatePreset { it.copy(aspectRatio = v) }
    }
    SettingsSwitchRow("Antialias", adv.antialias, "bs_antialias") { on ->
        updateAdv { it.copy(antialias = on) }
    }

    SettingsSectionHeader("Lanjutan")
    SettingsSliderRow("Kekerasan", hardness, 0.05f..1f, 0.05f, "${(hardness * 100).roundToInt()}%", "brush_detail_hardness", onHardnessChange)
    SettingsSliderRow("Titik", adv.dotAmount, 0f..1f, 0.05f, "${(adv.dotAmount * 100).roundToInt()}%", "bs_dot") { v ->
        updateAdv { it.copy(dotAmount = v) }
    }
    SettingsSwitchRow("Tambahkan Opasitas", adv.addOpacity, "bs_add_opac") { on ->
        updateAdv { it.copy(addOpacity = on) }
    }
    SettingsSwitchRow("Kelegapan Konstan", adv.constantOpacity, "bs_const_opac") { on ->
        updateAdv { it.copy(constantOpacity = on) }
    }
    SettingsSwitchRow("Spasi untuk < 3 px", adv.spacingUnder3px, "bs_space_under3") { on ->
        updateAdv { it.copy(spacingUnder3px = on) }
    }
    SettingsSliderRow("Spasi Maks", adv.maxSpacingPx, 1f..60f, 1f, "${adv.maxSpacingPx.roundToInt()}px", "bs_max_spacing") { v ->
        updateAdv { it.copy(maxSpacingPx = v) }
    }
}

@Composable
private fun JitterTabContent(
    adv: BrushAdvancedSettings,
    scatter: Float,
    onScatterChange: (Float) -> Unit,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit,
    onPickJitterColor: () -> Unit
) {
    SettingsSwitchRow("Variasi Vertikal", adv.verticalJitterLock, "bs_vert_jitter") { on ->
        updateAdv { it.copy(verticalJitterLock = on) }
    }
    SettingsSliderRow("Ketebalan Kerlipan", adv.thicknessJitter, 0f..1f, 0.05f, "${(adv.thicknessJitter * 100).roundToInt()}%", "bs_thick_jitter") { v ->
        updateAdv { it.copy(thicknessJitter = v) }
    }
    SettingsSliderRow("Kelegapan Kerlipan", adv.opacityJitter, 0f..1f, 0.05f, "${(adv.opacityJitter * 100).roundToInt()}%", "bs_opac_jitter") { v ->
        updateAdv { it.copy(opacityJitter = v) }
    }
    SettingsSliderRow("Spasi Kerlipan", adv.spacingJitter, 0f..1f, 0.05f, "${(adv.spacingJitter * 100).roundToInt()}%", "bs_space_jitter") { v ->
        updateAdv { it.copy(spacingJitter = v) }
    }
    SettingsSliderRow("Sudut Kerlipan", adv.angleJitter, 0f..1f, 0.05f, "${(adv.angleJitter * 100).roundToInt()}%", "bs_angle_jitter") { v ->
        updateAdv { it.copy(angleJitter = v) }
    }

    // Warna Kerlipan — opens the app's existing ColorPickerPanel!
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Warna Kerlipan",
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
            color = InkPrimary,
            modifier = Modifier.weight(1f)
        )
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(width = 46.dp, height = 28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Color(adv.jitterColorArgb))
                .border(1.5.dp, if (adv.jitterColorEnabled) AccentCoral else AccentIvory.copy(alpha = 0.6f), RoundedCornerShape(7.dp))
                .clickable(onClick = onPickJitterColor)
                .testTag("bs_jitter_color_picker"),
            contentAlignment = Alignment.Center
        ) {}
        Switch(
            checked = adv.jitterColorEnabled,
            onCheckedChange = { on -> updateAdv { it.copy(jitterColorEnabled = on) } },
            colors = studioSwitchColors(),
            modifier = Modifier.testTag("bs_jitter_color_toggle")
        )
    }

    SettingsSliderRow("Kecerahan Kerlipan", adv.brightnessJitter, 0f..1f, 0.05f, "${(adv.brightnessJitter * 100).roundToInt()}%", "bs_bright_jitter") { v ->
        updateAdv { it.copy(brightnessJitter = v) }
    }

    SettingsSectionHeader("Pencaran")
    SettingsSwitchRow("Pencaran", adv.scatterEnabled || scatter > 0.01f, "bs_scatter_toggle") { on ->
        updateAdv { it.copy(scatterEnabled = on) }
        if (!on) onScatterChange(0f) else if (scatter < 0.05f) onScatterChange(0.25f)
    }
    SettingsSliderRow("Sebar", scatter, 0f..1f, 0.05f, "${(scatter * 100).roundToInt()}%", "brush_detail_scatter", onScatterChange)
    SettingsSliderRow("Ukuran Partikel", adv.particleSizePct, 0.01f..1f, 0.02f, "${(adv.particleSizePct * 100).roundToInt()}%", "bs_particle_size") { v ->
        updateAdv { it.copy(particleSizePct = v) }
    }
    SettingsSliderRow("Densitas Partikel", adv.particleDensity.toFloat(), 1f..20f, 1f, "${adv.particleDensity}", "bs_particle_density") { v ->
        updateAdv { it.copy(particleDensity = v.roundToInt().coerceIn(1, 20)) }
    }
    SettingsSliderRow("Deviasi Partikel", adv.particleDeviation, 0f..1f, 0.05f, "${(adv.particleDeviation * 100).roundToInt()}%", "bs_particle_dev") { v ->
        updateAdv { it.copy(particleDeviation = v) }
    }
    SettingsSwitchRow("Sudut Dari Pusat", adv.angleFromCenter, "bs_angle_center") { on ->
        updateAdv { it.copy(angleFromCenter = on) }
    }
}

@Composable
private fun TypeTabContent(
    adv: BrushAdvancedSettings,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit
) {
    Text(
        text = "Jenis Kuas",
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
        color = InkSecondary
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioBackdrop)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        BrushStrokeMode.entries.forEach { mode ->
            val selected = adv.strokeMode == mode
            Box(
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (selected) AccentIvory else Color.Transparent)
                    .clickable { updateAdv { it.copy(strokeMode = mode) } }
                    .testTag("bs_mode_${mode.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (selected) StudioBackdrop else InkSecondary,
                    maxLines = 1
                )
            }
        }
    }
    SettingsSwitchRow("Pisahkan Tiap Sapuan", adv.separateStrokes, "bs_separate_strokes") { on ->
        updateAdv { it.copy(separateStrokes = on) }
    }

    SettingsSectionHeader("Tekstur")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BrushTexturePattern.entries.forEach { pat ->
            val selected = adv.texturePattern == pat
            StudioPillButton(
                text = pat.label,
                selected = selected,
                onClick = {
                    updateAdv {
                        val nextOpac = if (pat != BrushTexturePattern.NONE && it.textureOpacity < 0.05f) 0.45f else it.textureOpacity
                        it.copy(texturePattern = pat, textureOpacity = nextOpac)
                    }
                },
                tag = "bs_tex_${pat.name.lowercase()}"
            )
        }
    }
    SettingsSliderRow("Kelegapan", adv.textureOpacity, 0f..1f, 0.05f, "${(adv.textureOpacity * 100).roundToInt()}%", "bs_tex_opac") { v ->
        updateAdv { it.copy(textureOpacity = v) }
    }
    SettingsSliderRow("Batas Bawah", adv.textureThreshold, 0f..1f, 0.05f, "${(adv.textureThreshold * 100).roundToInt()}%", "bs_tex_thresh") { v ->
        updateAdv { it.copy(textureThreshold = v) }
    }
    SettingsSwitchRow("Ukuran Tekstur Mutlak", adv.textureAbsoluteSize, "bs_tex_abs") { on ->
        updateAdv { it.copy(textureAbsoluteSize = on) }
    }
    SettingsSliderRow("Skala", adv.textureScale, 0.25f..3f, 0.1f, "${(adv.textureScale * 100).roundToInt()}%", "bs_tex_scale") { v ->
        updateAdv { it.copy(textureScale = v) }
    }
    SettingsSliderRow("Sudut", adv.textureAngleDeg, -180f..180f, 10f, "${adv.textureAngleDeg.roundToInt()}°", "bs_tex_angle") { v ->
        updateAdv { it.copy(textureAngleDeg = v) }
    }
    SettingsSwitchRow("Bergerak", adv.textureMoving, "bs_tex_moving") { on ->
        updateAdv { it.copy(textureMoving = on) }
    }
    SettingsSwitchRow("Antialias Tekstur", adv.textureAntialias, "bs_tex_aa") { on ->
        updateAdv { it.copy(textureAntialias = on) }
    }
    SettingsSwitchRow("Balikkan", adv.textureInvert, "bs_tex_invert") { on ->
        updateAdv { it.copy(textureInvert = on) }
    }
}

@Composable
private fun DynamicsTabContent(
    adv: BrushAdvancedSettings,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit
) {
    SettingsSectionHeader("Kecepatan")
    SettingsSliderRow("Kec. - Ketebalan", adv.speedThickness, -1f..1f, 0.05f, "${(adv.speedThickness * 100).roundToInt()}%", "bs_spd_thick") { v ->
        updateAdv { it.copy(speedThickness = v) }
    }
    SettingsSliderRow("Kec. - Kelegapan", adv.speedOpacity, -1f..1f, 0.05f, "${(adv.speedOpacity * 100).roundToInt()}%", "bs_spd_opac") { v ->
        updateAdv { it.copy(speedOpacity = v) }
    }
    SettingsSliderRow("Kec. - Blur", adv.speedBlur, -1f..1f, 0.05f, "${(adv.speedBlur * 100).roundToInt()}%", "bs_spd_blur") { v ->
        updateAdv { it.copy(speedBlur = v) }
    }

    SettingsSectionHeader("Tekanan Pena")
    SettingsSliderRow("Tek. - Ketebalan", adv.pressureThickness, -1f..1f, 0.05f, "${(adv.pressureThickness * 100).roundToInt()}%", "bs_prs_thick") { v ->
        updateAdv { it.copy(pressureThickness = v) }
    }
    SettingsSliderRow("Tek. - Kelegapan", adv.pressureOpacity, -1f..1f, 0.05f, "${(adv.pressureOpacity * 100).roundToInt()}%", "bs_prs_opac") { v ->
        updateAdv { it.copy(pressureOpacity = v) }
    }

    SettingsSectionHeader("Penyesuaian Tekanan")
    SettingsSwitchRow("Ketebalan", adv.customThicknessCurve, "bs_curve_thick_toggle") { on ->
        updateAdv { it.copy(customThicknessCurve = on) }
    }
    PressureCurveEditor(
        yAxisLabel = "Ketebalan",
        enabled = adv.customThicknessCurve,
        midX = adv.thicknessCurveMidX,
        midY = adv.thicknessCurveMidY,
        testTag = "bs_curve_thick_graph",
        onControlChange = { nx, ny ->
            updateAdv { it.copy(customThicknessCurve = true, thicknessCurveMidX = nx, thicknessCurveMidY = ny) }
        }
    )

    SettingsSwitchRow("Opasitas", adv.customOpacityCurve, "bs_curve_opac_toggle") { on ->
        updateAdv { it.copy(customOpacityCurve = on) }
    }
    PressureCurveEditor(
        yAxisLabel = "Opasitas",
        enabled = adv.customOpacityCurve,
        midX = adv.opacityCurveMidX,
        midY = adv.opacityCurveMidY,
        testTag = "bs_curve_opac_graph",
        onControlChange = { nx, ny ->
            updateAdv { it.copy(customOpacityCurve = true, opacityCurveMidX = nx, opacityCurveMidY = ny) }
        }
    )
}

@Composable
private fun SettingsTabContent(
    preset: BrushTipPreset,
    adv: BrushAdvancedSettings,
    stabilizer: BrushStabilizerConfig,
    updateAdv: ((BrushAdvancedSettings) -> BrushAdvancedSettings) -> Unit,
    onUpdateStabilizer: ((BrushStabilizerConfig) -> BrushStabilizerConfig) -> Unit,
    onResetBrush: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var blendMenuOpen by remember { mutableStateOf(false) }

    FullWidthActionButton("Atur Ulang Kuas", Icons.Rounded.RestartAlt, "bs_reset_settings", onResetBrush)

    SettingsSectionHeader("Pengaturan")
    SettingsSliderRow("Ketebalan Min", adv.minSizePx, 0.3f..20f, 0.5f, String.format(Locale.US, "%.1fpx", adv.minSizePx), "bs_min_size") { v ->
        updateAdv { it.copy(minSizePx = v.coerceAtMost(it.maxSizePx - 1f)) }
    }
    SettingsSliderRow("Ketebalan Maks", adv.maxSizePx, 10f..200f, 5f, "${adv.maxSizePx.roundToInt()}px", "bs_max_size") { v ->
        updateAdv { it.copy(maxSizePx = v.coerceAtLeast(it.minSizePx + 1f)) }
    }

    // Modus Pemaduan dropdown
    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioCard)
                .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
                .clickable { blendMenuOpen = true }
                .padding(horizontal = 12.dp)
                .testTag("bs_blend_mode_dropdown"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Modus Pemaduan", style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp), color = InkSecondary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(adv.blendMode.label, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), color = InkPrimary)
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, tint = InkSecondary, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(
            expanded = blendMenuOpen,
            onDismissRequest = { blendMenuOpen = false },
            modifier = Modifier.background(StudioCardElevated)
        ) {
            BrushBlendModeOption.entries.forEach { mode ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = mode.label,
                            color = if (mode == adv.blendMode) AccentCoral else InkPrimary,
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    onClick = {
                        updateAdv { it.copy(blendMode = mode) }
                        blendMenuOpen = false
                    }
                )
            }
        }
    }

    SettingsSwitchRow("Nonaktifkan Prediksi Goresan", adv.disableStrokePrediction, "bs_disable_pred") { on ->
        updateAdv { it.copy(disableStrokePrediction = on) }
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StudioPillButton("Duplikat", false, onDuplicate, "brush_detail_dup", modifier = Modifier.weight(1f))
        StudioPillButton("Ganti Nama", false, onRename, "brush_detail_rename", modifier = Modifier.weight(1f))
    }

    SettingsSectionHeader("Stabilizer")
    SettingsSwitchRow("Stabilizer Khusus", adv.customStabilizer, "bs_custom_stab") { on ->
        updateAdv { it.copy(customStabilizer = on) }
    }
    SettingsSliderRow("Stabilizer", stabilizer.strength, 0f..0.95f, 0.05f, "${(stabilizer.strength * 100).roundToInt()}%", "brush_stabilizer_slider") { v ->
        onUpdateStabilizer { it.copy(strength = v) }
    }
    SettingsSliderRow("Tali", stabilizer.lazyStringNorm, 0f..1f, 0.05f, "${(stabilizer.lazyStringNorm * 100).roundToInt()}%", "brush_lazy_string_slider") { v ->
        onUpdateStabilizer { it.copy(lazyStringNorm = v) }
    }
    SettingsSliderRow("Fade", stabilizer.forceFadeLength, 0.05f..1f, 0.05f, "${(stabilizer.forceFadeLength * 100).roundToInt()}%", "brush_fade_length_slider") { v ->
        onUpdateStabilizer { it.copy(forceFadeLength = v) }
    }

    if (!preset.isBuiltIn) {
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioCard)
                .clickable(onClick = onDelete)
                .padding(horizontal = 12.dp)
                .testTag("brush_detail_delete"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = AccentCoral, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Hapus Kuas", style = MaterialTheme.typography.labelSmall, color = AccentCoral)
        }
    }
}

@Composable
private fun PressureCurveEditor(
    yAxisLabel: String,
    enabled: Boolean,
    midX: Float,
    midY: Float,
    testTag: String,
    onControlChange: (Float, Float) -> Unit
) {
    val lineColor = if (enabled) AccentCoral else InkMuted
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(StudioBackdrop)
            .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
            .padding(8.dp)
            .pointerInput(enabled) {
                detectTapGestures { pos ->
                    val nx = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                    val ny = (1f - pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onControlChange(nx, ny)
                }
            }
            .pointerInput(enabled) {
                detectDragGestures { change, _ ->
                    change.consume()
                    val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f)
                    val ny = (1f - change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onControlChange(nx, ny)
                }
            }
            .testTag(testTag)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            // Grid lines
            for (i in 1..3) {
                val gx = w * i / 4f
                val gy = h * i / 4f
                drawLine(StudioDivider.copy(alpha = 0.55f), Offset(gx, 0f), Offset(gx, h), strokeWidth = 1f)
                drawLine(StudioDivider.copy(alpha = 0.55f), Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            }
            // Linear baseline
            drawLine(StudioDivider, Offset(0f, h), Offset(w, 0f), strokeWidth = 1.5f)
            // Quadratic Bezier curve
            val cx = midX.coerceIn(0.05f, 0.95f) * w
            val cy = (1f - midY.coerceIn(0f, 1f)) * h
            val path = Path().apply {
                moveTo(0f, h)
                quadraticTo(cx, cy, w, 0f)
            }
            drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            // Control point handle
            drawCircle(StudioBackdrop, radius = 8.dp.toPx(), center = Offset(cx, cy))
            drawCircle(lineColor, radius = 6.dp.toPx(), center = Offset(cx, cy))
        }
        Text(
            text = yAxisLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = InkMuted,
            modifier = Modifier.align(Alignment.TopStart)
        )
        Text(
            text = "Tekanan Pena",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = InkMuted,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
        HorizontalDivider(color = StudioDivider)
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp, fontWeight = FontWeight.Bold),
            color = AccentIvory.copy(alpha = 0.85f)
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
            color = InkPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = studioSwitchColors(),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    readout: String,
    testTag: String,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = readout,
                style = NumericReadoutStyle.copy(fontSize = 11.sp),
                color = InkPrimary,
                textAlign = TextAlign.End
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(StudioCard)
                    .clickable { onValueChange((value - step).coerceIn(range.start, range.endInclusive)) },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Kurangi $label", tint = InkPrimary, modifier = Modifier.size(14.dp))
            }
            Slider(
                value = value.coerceIn(range.start, range.endInclusive),
                onValueChange = onValueChange,
                valueRange = range,
                colors = SliderDefaults.colors(
                    thumbColor = AccentIvory,
                    activeTrackColor = AccentIvory,
                    inactiveTrackColor = StudioDivider
                ),
                modifier = Modifier.weight(1f).testTag(testTag)
            )
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(StudioCard)
                    .clickable { onValueChange((value + step).coerceIn(range.start, range.endInclusive)) },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Tambah $label", tint = InkPrimary, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun FullWidthActionButton(
    label: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = AccentIvory, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = InkPrimary
        )
    }
}

@Composable
private fun studioSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = StudioBackdrop,
    checkedTrackColor = AccentCoral,
    uncheckedThumbColor = InkSecondary,
    uncheckedTrackColor = StudioBackdrop,
    uncheckedBorderColor = StudioDivider
)
