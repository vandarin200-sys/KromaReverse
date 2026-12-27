package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesomeMosaic
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.CanvasBackdropMode
import com.example.engine.model.CanvasTool
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolVisibilityGroup
import com.example.engine.model.ToolVisibilityItem
import com.example.engine.model.ToolbarBar
import com.example.engine.model.ToolbarEntry
import com.example.engine.retouch.DownloadableAiModel
import com.example.engine.retouch.LocalAiModelCatalog
import com.example.engine.retouch.LocalAiModelInfo
import com.example.engine.retouch.LocalAiModelKind
import com.example.engine.retouch.ModelDownloadState
import com.example.engine.retouch.RemoveAlgorithmMode
import com.example.engine.retouch.RemoveToolSettings
import com.example.engine.retouch.RetouchQualityPreset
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
import com.example.update.UpdateChannel
import kotlin.math.roundToInt

private enum class AppSettingsTab(
    val label: String,
    val icon: ImageVector,
    val tag: String
) {
    GENERAL("Umum", Icons.Rounded.Tune, "settings_tab_general"),
    TOOLBAR("Toolbar", Icons.Rounded.SwapVert, "settings_tab_toolbar"),
    TOOLS("Alat", Icons.Rounded.DashboardCustomize, "settings_tab_tools"),
    RETOUCH("AI & Retouch", Icons.Rounded.AutoFixHigh, "settings_tab_retouch")
}

private val AppWorkspaceColors = listOf(
    0xFF14161A.toInt() to "Gelap",
    0xFF20232A.toInt() to "Abu",
    0xFF3A3E46.toInt() to "Studio",
    0xFF0B0C0E.toInt() to "Pekat",
    0xFFD8DAD6.toInt() to "Terang"
)

/**
 * Clean, tabbed App Settings sheet accessible from Home, Editor menus, and ToolGridPopover.
 * Splits dense controls into 4 scannable categories (**Umum**, **Toolbar**, **Alat**,
 * **AI & Retouch**) with collapsible tool-visibility groups and uniform Material 3 card hierarchy.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsSheet(
    appearance: CanvasAppearanceSettings,
    backdropMode: CanvasBackdropMode,
    toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    removeSettings: RemoveToolSettings = RemoveToolSettings(),
    localAiModels: List<LocalAiModelInfo> = emptyList(),
    modelDownloadState: ModelDownloadState = ModelDownloadState(),
    currentVersionName: String = "",
    updateChannel: UpdateChannel = UpdateChannel.STABLE,
    onCheckUpdate: () -> Unit = {},
    onChangeUpdateChannel: (UpdateChannel) -> Unit = {},
    onUpdateAppearance: ((CanvasAppearanceSettings) -> CanvasAppearanceSettings) -> Unit,
    onChangeBackdropMode: (CanvasBackdropMode) -> Unit,
    onSetToolVisible: (CanvasTool, Boolean) -> Unit = { _, _ -> },
    onSetQuickActionVisible: (StudioQuickAction, Boolean) -> Unit = { _, _ -> },
    onMoveToolbarEntry: (ToolbarEntry, Int) -> Unit = { _, _ -> },
    onMoveToolbarEntryToBar: (ToolbarEntry, ToolbarBar) -> Unit = { _, _ -> },
    onUnpinToolbarTool: (CanvasTool) -> Unit = {},
    onResetToolbarOrder: () -> Unit = {},
    onShowAllTools: () -> Unit = {},
    onHideAllTools: () -> Unit = {},
    onResetToolVisibility: () -> Unit = {},
    onResetLayout: () -> Unit = {},
    onUpdateRemoveSettings: (RemoveToolSettings) -> Unit = {},
    onDownloadModel: (DownloadableAiModel) -> Unit = {},
    onCancelModelDownload: () -> Unit = {},
    onOpenRetouchSettings: () -> Unit = {},
    onResetCoachMarks: () -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(AppSettingsTab.GENERAL) }
    val groupedToolEntries = remember { ToolVisibilityConfig.groupedEntries() }
    var expandedToolGroup by remember {
        mutableStateOf<ToolVisibilityGroup?>(groupedToolEntries.firstOrNull()?.first)
    }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = StudioSheet,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(InkMuted.copy(alpha = 0.45f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .testTag("app_settings_sheet")
        ) {
            // Fixed clean header with close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(AccentCoralSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        tint = AccentCoral,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Pengaturan",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkPrimary
                    )
                    Text(
                        text = "Tersimpan otomatis di perangkat",
                        style = MaterialTheme.typography.labelSmall,
                        color = InkMuted
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("settings_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Tutup pengaturan",
                        tint = InkSecondary
                    )
                }
            }

            // Segmented category tab strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppSettingsTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { activeTab = tab }
                            .testTag(tab.tag),
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) AccentCoralSoft else StudioCard,
                        border = BorderStroke(
                            width = if (selected) 1.25.dp else 0.75.dp,
                            color = if (selected) AccentCoral else StudioDivider
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = null,
                                tint = if (selected) AccentCoral else InkSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) InkPrimary else InkSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = StudioDivider.copy(alpha = 0.7f))

            // Scrollable tab content body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "settings_tab_content"
                ) { tab ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (tab) {
                            AppSettingsTab.GENERAL -> GeneralSettingsTab(
                                appearance = appearance,
                                backdropMode = backdropMode,
                                currentVersionName = currentVersionName,
                                updateChannel = updateChannel,
                                onCheckUpdate = onCheckUpdate,
                                onChangeUpdateChannel = onChangeUpdateChannel,
                                onUpdateAppearance = onUpdateAppearance,
                                onChangeBackdropMode = onChangeBackdropMode,
                                onResetLayout = {
                                    onResetLayout()
                                    feedbackMessage = "Tata letak awal & alat dipulihkan"
                                },
                                onResetCoachMarks = onResetCoachMarks
                            )

                            AppSettingsTab.TOOLBAR -> {
                                ToolbarLayoutEditorSection(
                                    config = toolVisibility,
                                    onMoveEntry = onMoveToolbarEntry,
                                    onMoveEntryToBar = onMoveToolbarEntryToBar,
                                    onUnpinTool = onUnpinToolbarTool,
                                    onResetBarOrder = onResetToolbarOrder
                                )
                            }

                            AppSettingsTab.TOOLS -> ToolsVisibilityTab(
                                toolVisibility = toolVisibility,
                                groupedToolEntries = groupedToolEntries,
                                expandedGroup = expandedToolGroup,
                                feedbackMessage = feedbackMessage,
                                onToggleExpandGroup = { group ->
                                    expandedToolGroup = if (expandedToolGroup == group) null else group
                                },
                                onShowAllTools = {
                                    onShowAllTools()
                                    feedbackMessage = "Semua alat (${toolVisibility.totalCount}) ditampilkan"
                                },
                                onHideAllTools = {
                                    onHideAllTools()
                                    feedbackMessage = "Semua alat disembunyikan dari toolbar"
                                },
                                onResetToolVisibility = {
                                    onResetToolVisibility()
                                    feedbackMessage = "Visibilitas alat dikembalikan ke default"
                                },
                                onResetLayout = {
                                    onResetLayout()
                                    feedbackMessage = "Tata letak awal & alat dipulihkan"
                                },
                                onSetToolVisible = { tool, visible ->
                                    onSetToolVisible(tool, visible)
                                    feedbackMessage = if (visible) {
                                        "${tool.label} ditampilkan"
                                    } else {
                                        "${tool.label} disembunyikan (shortcut tetap aktif)"
                                    }
                                },
                                onSetQuickActionVisible = { action, visible ->
                                    onSetQuickActionVisible(action, visible)
                                    feedbackMessage = if (visible) {
                                        "${action.label} ditampilkan"
                                    } else {
                                        "${action.label} disembunyikan (shortcut tetap aktif)"
                                    }
                                }
                            )

                            AppSettingsTab.RETOUCH -> RetouchQuickSettingsTab(
                                removeSettings = removeSettings,
                                localAiModels = localAiModels,
                                modelDownloadState = modelDownloadState,
                                onUpdateRemoveSettings = onUpdateRemoveSettings,
                                onDownloadModel = onDownloadModel,
                                onCancelModelDownload = onCancelModelDownload,
                                onOpenFullRetouchSettings = {
                                    onDismiss()
                                    onOpenRetouchSettings()
                                }
                            )
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
                Text(
                    text = "KromaReverse Studio · Offline-first",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = InkMuted,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun GeneralSettingsTab(
    appearance: CanvasAppearanceSettings,
    backdropMode: CanvasBackdropMode,
    currentVersionName: String,
    updateChannel: UpdateChannel,
    onCheckUpdate: () -> Unit,
    onChangeUpdateChannel: (UpdateChannel) -> Unit,
    onUpdateAppearance: ((CanvasAppearanceSettings) -> CanvasAppearanceSettings) -> Unit,
    onChangeBackdropMode: (CanvasBackdropMode) -> Unit,
    onResetLayout: () -> Unit,
    onResetCoachMarks: () -> Unit
) {
    // Card 1: Workspace & Backdrop
    SettingsCard(
        icon = Icons.Rounded.Palette,
        title = "Ruang Kerja & Kanvas",
        subtitle = "Warna latar area kerja dan pola transparansi default"
    ) {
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
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (sel) StudioCardElevated else Color.Transparent)
                        .clickable { onUpdateAppearance { it.copy(workspaceColor = argb) } }
                        .padding(vertical = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (sel) 2.dp else 1.dp,
                                color = if (sel) AccentCoral else StudioDivider,
                                shape = CircleShape
                            )
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = if (sel) InkPrimary else InkMuted,
                        maxLines = 1
                    )
                }
            }
        }

        HorizontalDivider(color = StudioDivider.copy(alpha = 0.5f))

        Text(
            text = "Pola Dasar Kanvas",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = InkSecondary
        )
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
    }

    // Card 2: Ruler, Grid & Guides
    SettingsCard(
        icon = Icons.Rounded.GridOn,
        title = "Penggaris & Panduan",
        subtitle = "Alat bantu presisi saat menggambar atau menata teks"
    ) {
        AppSettingToggle("Penggaris (Ruler)", appearance.showRuler, "settings_toggle_ruler") { v ->
            onUpdateAppearance { it.copy(showRuler = v) }
        }
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
        AppSettingToggle("Tampilkan Grid", appearance.showGrid, "settings_toggle_grid") { v ->
            onUpdateAppearance { it.copy(showGrid = v) }
        }
        AnimatedVisibility(visible = appearance.showGrid) {
            Box(modifier = Modifier.padding(top = 4.dp, bottom = 6.dp)) {
                StudioSlider(
                    label = "Ukuran Grid",
                    value = appearance.gridSizePx.toFloat(),
                    valueRange = 16f..256f,
                    valueFormat = { "${it.roundToInt()} px" },
                    onValueChange = { v -> onUpdateAppearance { it.copy(gridSizePx = v.roundToInt()) } },
                    defaultValue = 64f
                )
            }
        }
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
        AppSettingToggle("Snap ke Grid", appearance.snapToGrid, "settings_toggle_snap") { v ->
            onUpdateAppearance { it.copy(snapToGrid = v) }
        }
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
        AppSettingToggle("Guide Tengah", appearance.showCenterGuide, "settings_toggle_center_guide") { v ->
            onUpdateAppearance { it.copy(showCenterGuide = v) }
        }
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.35f))
        AppSettingToggle("Border Kanvas", appearance.showBorder, "settings_toggle_border") { v ->
            onUpdateAppearance { it.copy(showBorder = v) }
        }
    }

    // Card 3: Quick Maintenance
    SettingsCard(
        icon = Icons.Rounded.RestartAlt,
        title = "Bantuan & Pemulihan",
        subtitle = "Pulihkan tata letak default atau tampilkan ulang panduan"
    ) {
        SettingsActionRow(
            icon = Icons.Rounded.Lightbulb,
            title = "Tampilkan Ulang Tips Panduan",
            subtitle = "Reset petunjuk awal saat membuka editor",
            tag = "settings_reset_tips",
            onClick = onResetCoachMarks
        )
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.4f))
        SettingsActionRow(
            icon = Icons.Rounded.RestartAlt,
            title = "Reset Tata Letak Studio",
            subtitle = "Kembalikan urutan toolbar & visibilitas alat ke awal",
            tag = "settings_reset_layout_general",
            onClick = onResetLayout
        )
    }

    // Card 4: App update
    SettingsCard(
        icon = Icons.Rounded.SystemUpdate,
        title = "Pembaruan Aplikasi",
        subtitle = "Versi terpasang v$currentVersionName"
    ) {
        Text(
            text = "Kanal Pembaruan",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = InkSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            UpdateChannel.entries.forEach { channel ->
                StudioPillButton(
                    text = channel.label,
                    selected = updateChannel == channel,
                    onClick = { onChangeUpdateChannel(channel) },
                    tag = "settings_update_channel_${channel.name.lowercase()}"
                )
            }
        }
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.4f))
        SettingsActionRow(
            icon = Icons.Rounded.SystemUpdate,
            title = "Periksa Pembaruan",
            subtitle = if (updateChannel == UpdateChannel.BETA) {
                "Periksa rilis stable dan beta terbaru"
            } else {
                "Periksa rilis stable terbaru"
            },
            tag = "settings_check_update",
            onClick = onCheckUpdate
        )
    }
}

@Composable
private fun ToolsVisibilityTab(
    toolVisibility: ToolVisibilityConfig,
    groupedToolEntries: List<Pair<ToolVisibilityGroup, List<ToolVisibilityItem>>>,
    expandedGroup: ToolVisibilityGroup?,
    feedbackMessage: String?,
    onToggleExpandGroup: (ToolVisibilityGroup) -> Unit,
    onShowAllTools: () -> Unit,
    onHideAllTools: () -> Unit,
    onResetToolVisibility: () -> Unit,
    onResetLayout: () -> Unit,
    onSetToolVisible: (CanvasTool, Boolean) -> Unit,
    onSetQuickActionVisible: (StudioQuickAction, Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("settings_tools_visibility_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DashboardCustomize,
                contentDescription = null,
                tint = AccentCoral,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Visibilitas Tools",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = InkPrimary
                )
                Text(
                    text = "Ketuk kategori untuk mengatur alat tanpa restart.",
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted
                )
            }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AccentCoralSoft)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
                    .testTag("settings_tools_count_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(AccentCoral)
                )
                Text(
                    text = "${toolVisibility.visibleCount}/${toolVisibility.totalCount}",
                    style = NumericReadoutStyle.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = AccentCoral
                )
            }
        }

        AnimatedVisibility(
            visible = feedbackMessage != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioBackdrop.copy(alpha = 0.85f))
                    .border(1.dp, AccentCoral.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .testTag("settings_tools_feedback"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = if (toolVisibility.isAllHidden) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = null,
                    tint = AccentCoral,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = feedbackMessage.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = InkPrimary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Compact 2×2 action grid
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioPillButton(
                text = "Tampilkan Semua",
                selected = toolVisibility.isAllVisible,
                onClick = onShowAllTools,
                tag = "settings_tools_show_all",
                modifier = Modifier.weight(1f)
            )
            StudioPillButton(
                text = "Sembunyikan",
                selected = toolVisibility.isAllHidden,
                onClick = onHideAllTools,
                tag = "settings_tools_hide_all",
                destructive = toolVisibility.isAllHidden,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StudioPillButton(
                text = "Default Alat",
                selected = false,
                onClick = onResetToolVisibility,
                tag = "settings_tools_reset_default",
                modifier = Modifier.weight(1f)
            )
            StudioPillButton(
                text = "Reset Layout",
                selected = false,
                onClick = onResetLayout,
                tag = "settings_reset_layout",
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(color = StudioDivider.copy(alpha = 0.6f))

        // Collapsible accordion groups for clean scannability
        groupedToolEntries.forEach { (group, items) ->
            val groupVisibleCount = items.count { toolVisibility.isItemVisible(it) }
            val isExpanded = expandedGroup == group
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioBackdrop.copy(alpha = 0.5f))
                    .border(
                        width = if (isExpanded) 1.dp else 0.75.dp,
                        color = if (isExpanded) AccentCoral.copy(alpha = 0.45f) else StudioDivider.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(12.dp)
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { onToggleExpandGroup(group) }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("settings_tool_group_${group.name.lowercase()}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        ),
                        color = if (isExpanded) InkPrimary else AccentIvory,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "$groupVisibleCount/${items.size}",
                        style = NumericReadoutStyle.copy(fontSize = 11.sp),
                        color = if (groupVisibleCount == 0) AccentCoral else InkMuted
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (isExpanded) "Tutup ${group.label}" else "Buka ${group.label}",
                        tint = InkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(
                    visible = isExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    ) {
                        HorizontalDivider(color = StudioDivider.copy(alpha = 0.4f))
                        items.forEachIndexed { index, item ->
                            val isVisible = toolVisibility.isItemVisible(item)
                            ToolVisibilityToggleRow(
                                label = item.label,
                                icon = iconForVisibilityItem(item),
                                checked = isVisible,
                                testTag = "settings_visibility_${item.testKey}",
                                onChange = { checked ->
                                    when (item) {
                                        is ToolVisibilityItem.CanvasToolItem -> onSetToolVisible(item.tool, checked)
                                        is ToolVisibilityItem.QuickActionItem -> onSetQuickActionVisible(item.action, checked)
                                    }
                                }
                            )
                            if (index < items.lastIndex) {
                                HorizontalDivider(color = StudioDivider.copy(alpha = 0.25f))
                            }
                        }
                    }
                }
            }
        }

        Text(
            text = "Menyembunyikan alat tidak menonaktifkan shortcut keyboard maupun fungsinya.",
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = InkMuted
        )
    }
}

@Composable
private fun RetouchQuickSettingsTab(
    removeSettings: RemoveToolSettings,
    localAiModels: List<LocalAiModelInfo>,
    modelDownloadState: ModelDownloadState,
    onUpdateRemoveSettings: (RemoveToolSettings) -> Unit,
    onDownloadModel: (DownloadableAiModel) -> Unit,
    onCancelModelDownload: () -> Unit,
    onOpenFullRetouchSettings: () -> Unit
) {
    val onnxCount = localAiModels.count { it.kind == LocalAiModelKind.LAMA_ONNX }
    val modelSummary = if (onnxCount > 0) {
        "$onnxCount model LaMa ONNX terpasang + Hybrid Rust"
    } else {
        "Mesin Hybrid Rust offline aktif (impor .onnx opsional)"
    }

    SettingsCard(
        icon = Icons.Rounded.AutoFixHigh,
        title = "Mode Hapus Objek",
        subtitle = removeSettings.algorithmMode.subtitle
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            RemoveAlgorithmMode.entries.chunked(3).forEach { rowModes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    rowModes.forEach { mode ->
                        val selected = removeSettings.algorithmMode == mode
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable { onUpdateRemoveSettings(removeSettings.copy(algorithmMode = mode)) }
                                .testTag("app_settings_retouch_mode_${mode.name.lowercase()}"),
                            shape = RoundedCornerShape(11.dp),
                            color = if (selected) AccentCoralSoft else StudioBackdrop.copy(alpha = 0.55f),
                            border = BorderStroke(
                                if (selected) 1.25.dp else 0.75.dp,
                                if (selected) AccentCoral else StudioDivider.copy(alpha = 0.6f)
                            )
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (selected) InkPrimary else InkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = StudioDivider.copy(alpha = 0.4f))

        Text(
            text = "Kualitas & Anggaran Memori",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = InkSecondary
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            RetouchQualityPreset.entries.forEach { preset ->
                val selected = removeSettings.qualityPreset == preset
                StudioPillButton(
                    text = preset.label,
                    selected = selected,
                    onClick = { onUpdateRemoveSettings(removeSettings.copy(qualityPreset = preset)) },
                    tag = "app_settings_retouch_quality_${preset.name.lowercase()}",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        HorizontalDivider(color = StudioDivider.copy(alpha = 0.4f))

        AppSettingToggle(
            label = "Pratinjau Sebelum Simpan",
            checked = removeSettings.autoPreviewBeforeCommit,
            testTag = "app_settings_retouch_preview_toggle"
        ) { v ->
            onUpdateRemoveSettings(removeSettings.copy(autoPreviewBeforeCommit = v))
        }
        HorizontalDivider(color = StudioDivider.copy(alpha = 0.3f))
        AppSettingToggle(
            label = "Akselerasi GPU/NPU (NNAPI)",
            checked = removeSettings.useNnapi,
            testTag = "app_settings_retouch_nnapi_toggle"
        ) { v ->
            onUpdateRemoveSettings(removeSettings.copy(useNnapi = v))
        }
    }

    SettingsCard(
        icon = Icons.Rounded.Memory,
        title = "Model AI Lokal",
        subtitle = modelSummary
    ) {
        LocalAiModelCatalog.entries.forEach { spec ->
            val isInstalled = localAiModels.any { it.id == "file:${spec.fileName}" }
            DownloadableModelCard(
                spec = spec,
                isInstalled = isInstalled,
                downloadState = modelDownloadState,
                onDownloadClick = { onDownloadModel(spec) },
                onCancelClick = onCancelModelDownload,
                tagPrefix = "app_settings"
            )
        }
        Button(
            onClick = onOpenFullRetouchSettings,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("app_settings_open_retouch_models"),
            colors = ButtonDefaults.buttonColors(
                containerColor = StudioBackdrop.copy(alpha = 0.7f),
                contentColor = InkPrimary
            ),
            border = BorderStroke(1.dp, StudioDivider),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Memory,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text("Kelola Model & Impor .onnx / .krm", fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun SettingsCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(StudioCard)
            .border(1.dp, StudioDivider, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AccentCoral,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp
                    ),
                    color = InkPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = InkMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        content()
    }
}

@Composable
private fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(StudioCardElevated),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = AccentCoral,
                modifier = Modifier.size(17.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = InkPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = InkMuted
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = InkMuted,
            modifier = Modifier.size(18.dp)
        )
    }
}

private fun iconForVisibilityItem(item: ToolVisibilityItem): ImageVector = when (item) {
    is ToolVisibilityItem.CanvasToolItem -> iconForCanvasTool(item.tool)
    is ToolVisibilityItem.QuickActionItem -> when (item.action) {
        StudioQuickAction.COMIC_PANELS -> Icons.Rounded.AutoAwesomeMosaic
        StudioQuickAction.SPEECH_BUBBLES -> Icons.Rounded.ChatBubbleOutline
    }
}

@Composable
private fun ToolVisibilityToggleRow(
    label: String,
    icon: ImageVector,
    checked: Boolean,
    testTag: String,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (checked) StudioCardElevated else StudioSheet),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (checked) AccentIvory else InkMuted.copy(alpha = 0.55f),
                modifier = Modifier.size(16.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = if (checked) InkPrimary else InkMuted
            )
            Text(
                text = if (checked) "Tampil" else "Tersembunyi",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = if (checked) AccentCoral.copy(alpha = 0.9f) else InkMuted.copy(alpha = 0.7f)
            )
        }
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
            .heightIn(min = 48.dp)
            .clickable { onChange(!checked) }
            .padding(vertical = 2.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
            color = InkPrimary,
            modifier = Modifier.weight(1f)
        )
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
