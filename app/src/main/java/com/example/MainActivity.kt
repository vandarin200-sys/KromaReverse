package com.example

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.engine.export.ExportFormat
import com.example.engine.model.ActiveInspector
import com.example.engine.model.DrawerTab
import com.example.ui.AppScreen
import com.example.ui.KromaUiState
import com.example.ui.KromaViewModel
import com.example.ui.components.ActionsPanel
import com.example.ui.components.AdjustCurvesPanel
import com.example.ui.components.AssetsVaultPanel
import com.example.ui.components.BottomToolBar
import com.example.ui.components.CanvasViewport
import com.example.ui.components.DocumentTabStrip
import com.example.ui.components.DrawerGripHandle
import com.example.ui.components.ImagePlacementOverlay
import com.example.ui.components.LandingScreen
import com.example.ui.components.LayersAtelierPanel
import com.example.ui.components.SheetActionRow
import com.example.ui.components.StudioMicroHeader
import com.example.ui.components.StylesPanel
import com.example.ui.components.ToolGridPopover
import com.example.ui.theme.AccentCoral
import com.example.ui.theme.AccentIvory
import com.example.ui.theme.InkMuted
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.InkSecondary
import com.example.ui.theme.KromaReverseTheme
import com.example.ui.theme.NumericReadoutStyle
import com.example.ui.theme.StudioBackdrop
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDivider
import com.example.ui.theme.StudioSheet

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            KromaReverseTheme {
                KromaAppRoot()
            }
        }
    }
}

@Composable
fun KromaAppRoot(vm: KromaViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var pendingExportDocId by remember { mutableStateOf<String?>(null) }

    DisposableEffect(context, vm) {
        val callbacks = object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                vm.onTrimMemory(level)
            }
            override fun onConfigurationChanged(newConfig: Configuration) = Unit
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                vm.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)
            }
        }
        context.applicationContext.registerComponentCallbacks(callbacks)
        onDispose {
            context.applicationContext.unregisterComponentCallbacks(callbacks)
        }
    }

    // Zero-permission Photo Picker for opening a photo as a new project/tab
    val homePhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.importPhotoAsNewProject(context, uri)
    }

    // Zero-permission Photo Picker for adding a photo layer inside the Editor
    val editorPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.importPhotoUriAsLayer(context, uri)
    }

    // SAF Document Picker for PSD/PSB/ATN/ASL/ABR/GRD/PAT/CUBE files
    val homeFileImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importDocumentUri(context, uri, openAsNewProject = true)
    }

    val editorFileImporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importDocumentUri(context, uri, openAsNewProject = false)
    }

    val pngExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PNG.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.PNG, docId)
    }

    val jpgExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.JPG.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.JPG, docId)
    }

    val psdExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportFormat.PSD.mimeType)
    ) { uri ->
        val docId = pendingExportDocId
        pendingExportDocId = null
        if (uri != null) vm.exportToUri(context, uri, ExportFormat.PSD, docId)
    }

    val launchExportForDoc: (String?, ExportFormat) -> Unit = { docId, format ->
        val targetDoc = if (docId != null) {
            state.openDocuments.firstOrNull { it.id == docId } ?: state.document
        } else {
            state.document
        }
        pendingExportDocId = targetDoc?.id
        val base = targetDoc?.name?.substringBeforeLast('.')?.replace(' ', '_') ?: "kroma_export"
        when (format) {
            ExportFormat.PNG -> pngExporter.launch("${base}.png")
            ExportFormat.JPG -> jpgExporter.launch("${base}.jpg")
            ExportFormat.PSD -> psdExporter.launch("${base}.psd")
        }
    }

    Crossfade(targetState = state.currentScreen, label = "screenTransition") { screen ->
        when (screen) {
            AppScreen.HOME -> LandingScreen(
                projects = state.recentProjects,
                onOpenProject = vm::openProject,
                onCreateBlank = vm::createBlankProject,
                onImportImage = {
                    homePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onImportFile = { homeFileImporter.launch(arrayOf("*/*")) },
                onDeleteProject = vm::deleteProject
            )

            AppScreen.EDITOR -> {
                BackHandler {
                    if (state.toolPopoverOpen) vm.dismissToolPopover() else vm.returnToHome()
                }
                KromaStudioScreen(
                    state = state,
                    vm = vm,
                    onCreateBlank = { vm.createBlankProject(960, 1280, "Untitled") },
                    onImportNewPhoto = {
                        homePhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onImportFile = { editorFileImporter.launch(arrayOf("*/*")) },
                    onImportPhoto = {
                        editorPhotoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onExport = { fmt -> launchExportForDoc(state.activeDocId, fmt) },
                    onExportDoc = { docId, fmt -> launchExportForDoc(docId, fmt) },
                    onBackToHome = vm::returnToHome
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KromaStudioScreen(
    state: KromaUiState,
    vm: KromaViewModel,
    onCreateBlank: () -> Unit,
    onImportNewPhoto: () -> Unit,
    onImportFile: () -> Unit,
    onImportPhoto: () -> Unit,
    onExport: (ExportFormat) -> Unit,
    onExportDoc: (String, ExportFormat) -> Unit,
    onBackToHome: () -> Unit
) {
    var overflowSheetOpen by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioBackdrop)
    ) {
        val isExpandedWidth = maxWidth >= 760.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Minimal 42dp top utility micro-header (NO title, NO +, NO Export button)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioBackdrop)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                StudioMicroHeader(
                    canUndo = state.canUndo,
                    canRedo = state.canRedo,
                    compareActive = state.compareSplitEnabled,
                    openDocCount = state.openDocuments.size,
                    onUndo = vm::undo,
                    onRedo = vm::redo,
                    onToggleCompare = vm::toggleCompareSplit,
                    onOpenOverflow = { overflowSheetOpen = true }
                )
            }

            // Photoshop-style horizontal Document Tab Strip directly below micro-header
            if (state.openDocuments.isNotEmpty()) {
                DocumentTabStrip(
                    openDocuments = state.openDocuments,
                    activeDocId = state.activeDocId,
                    dirtyFlags = state.dirtyFlags,
                    residencyTiers = state.residencyTiers,
                    cacheStatuses = state.cacheStatuses,
                    onSelectDocument = vm::switchToDocument,
                    onCloseDocument = vm::closeDocument,
                    onDuplicateDocument = vm::duplicateDocument,
                    onExportDocument = onExportDoc
                )
            }

            // Workspace + Floating 2-column ToolGridPopover above the single BottomToolBar
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isExpandedWidth) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                CanvasViewport(
                                    renderedBitmap = state.renderedPreview,
                                    beforeBitmap = state.beforePreview,
                                    diffMetrics = state.diffMetrics,
                                    activeTool = state.activeTool,
                                    compareSplitEnabled = state.compareSplitEnabled,
                                    compareSplitFraction = state.compareSplitFraction,
                                    diffHeatmapEnabled = state.diffHeatmapEnabled,
                                    loupe = state.loupe,
                                    hudMessage = state.hudMessage,
                                    canvasBackdropMode = state.canvasBackdropMode,
                                    canUndo = state.canUndo,
                                    canRedo = state.canRedo,
                                    removeMaskPoints = state.removeMaskPoints,
                                    removeBrushRadiusNorm = state.removeBrushRadiusNorm,
                                    showRetouchMaskOverlay = state.showRetouchMaskOverlay,
                                    cloneSourceNorm = state.cloneSourceNorm,
                                    cloneSettingSource = state.cloneSettingSource,
                                    onCompareSplitChange = vm::updateCompareSplit,
                                    onTwoFingerUndo = { vm.undo() },
                                    onThreeFingerRedo = { vm.redo() },
                                    onZoomChange = vm::updateZoomReadout,
                                    onPaintMask = vm::paintMaskStroke,
                                    onPaintRemove = vm::appendRemoveStrokePoint,
                                    onPaintClone = vm::paintCloneStroke,
                                    onUpdateLoupe = vm::updateLoupe,
                                    modifier = Modifier.fillMaxSize()
                                )
                                state.placementState?.let { pl ->
                                    val doc = state.document
                                    if (doc != null) {
                                        ImagePlacementOverlay(
                                            image = pl.bitmap,
                                            docWidth = doc.width,
                                            docHeight = doc.height,
                                            txNorm = pl.txNorm,
                                            tyNorm = pl.tyNorm,
                                            scale = pl.scale,
                                            rotationDeg = pl.rotationDeg,
                                            onTransformChange = vm::updatePlacement,
                                            onCancel = vm::cancelPlacement,
                                            onCommit = vm::commitPlacement
                                        )
                                    }
                                }
                            }
                            VerticalDivider(color = StudioDivider, thickness = 1.dp)
                            Column(
                                modifier = Modifier
                                    .width(360.dp)
                                    .fillMaxHeight()
                                    .background(StudioSheet)
                            ) {
                                DrawerContent(
                                    state = state,
                                    vm = vm,
                                    onImportAsset = onImportFile,
                                    onImportPhoto = onImportPhoto,
                                    onExport = onExport,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        val baseHeight = if (state.activeTab == DrawerTab.LAYERS) 384.dp else 310.dp
                        val tallHeight = if (state.activeTab == DrawerTab.LAYERS) 472.dp else 430.dp
                        val drawerHeight by animateDpAsState(
                            targetValue = if (state.drawerTall) tallHeight else baseHeight,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                            label = "drawerHeight"
                        )

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            CanvasViewport(
                                renderedBitmap = state.renderedPreview,
                                beforeBitmap = state.beforePreview,
                                diffMetrics = state.diffMetrics,
                                activeTool = state.activeTool,
                                compareSplitEnabled = state.compareSplitEnabled,
                                compareSplitFraction = state.compareSplitFraction,
                                diffHeatmapEnabled = state.diffHeatmapEnabled,
                                loupe = state.loupe,
                                hudMessage = state.hudMessage,
                                canvasBackdropMode = state.canvasBackdropMode,
                                canUndo = state.canUndo,
                                canRedo = state.canRedo,
                                removeMaskPoints = state.removeMaskPoints,
                                removeBrushRadiusNorm = state.removeBrushRadiusNorm,
                                showRetouchMaskOverlay = state.showRetouchMaskOverlay,
                                cloneSourceNorm = state.cloneSourceNorm,
                                cloneSettingSource = state.cloneSettingSource,
                                onCompareSplitChange = vm::updateCompareSplit,
                                onTwoFingerUndo = { vm.undo() },
                                onThreeFingerRedo = { vm.redo() },
                                onZoomChange = vm::updateZoomReadout,
                                onPaintMask = vm::paintMaskStroke,
                                onPaintRemove = vm::appendRemoveStrokePoint,
                                onPaintClone = vm::paintCloneStroke,
                                onUpdateLoupe = vm::updateLoupe,
                                modifier = Modifier.fillMaxSize()
                            )
                            state.placementState?.let { pl ->
                                val doc = state.document
                                if (doc != null) {
                                    ImagePlacementOverlay(
                                        image = pl.bitmap,
                                        docWidth = doc.width,
                                        docHeight = doc.height,
                                        txNorm = pl.txNorm,
                                        tyNorm = pl.tyNorm,
                                        scale = pl.scale,
                                        rotationDeg = pl.rotationDeg,
                                        onTransformChange = vm::updatePlacement,
                                        onCancel = vm::cancelPlacement,
                                        onCommit = vm::commitPlacement
                                    )
                                }
                            }
                        }

                        if (state.drawerExpanded) {
                            DrawerGripHandle(
                                expanded = true,
                                tall = state.drawerTall,
                                onToggleExpand = vm::toggleDrawerExpanded,
                                onSetTall = vm::setDrawerTall
                            )
                        }

                        AnimatedVisibility(
                            visible = state.drawerExpanded,
                            enter = expandVertically(spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium)),
                            exit = shrinkVertically(spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMedium))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(drawerHeight)
                                    .background(StudioSheet)
                            ) {
                                DrawerContent(
                                    state = state,
                                    vm = vm,
                                    onImportAsset = onImportFile,
                                    onImportPhoto = onImportPhoto,
                                    onExport = onExport,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                // Dismiss scrim + anchored 2-column ToolGridPopover right above BottomToolBar
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.toolPopoverOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() },
                                onClick = vm::dismissToolPopover
                            )
                    ) {
                        ToolGridPopover(
                            activeTool = state.activeTool,
                            activeInspector = state.activeInspector,
                            onSelectTool = vm::selectTool,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 6.dp, bottom = 2.dp)
                        )
                    }
                }
            }

            BottomToolBar(
                activeTool = state.activeTool,
                activeTab = state.activeTab,
                activeInspector = state.activeInspector,
                drawerExpanded = state.drawerExpanded,
                toolPopoverOpen = state.toolPopoverOpen,
                layerCount = state.document?.layers?.size ?: 0,
                brushSizePx = state.activeBrushSizePx,
                brushColor = state.activeBrushColor,
                removePointCount = state.removeMaskPoints.size,
                cloneSourceLocked = state.cloneSourceLocked,
                maskRevealMode = state.maskPaintReveal,
                selectionTolerance = state.selectionTolerance,
                onToggleToolPopover = vm::toggleToolPopover,
                onBrushSizeChange = vm::updateBrushSize,
                onBrushColorChange = vm::updateBrushColor,
                onUndoRemoveStroke = vm::undoRemoveStroke,
                onApplyRemove = vm::applyRemoveStroke,
                onClearRemove = vm::clearRemoveMask,
                onPickCloneSource = vm::startPickingCloneSource,
                onToggleCloneLock = vm::toggleCloneSourceLock,
                onToggleMaskMode = vm::toggleMaskPaintMode,
                onAdjustTolerance = vm::adjustSelectionTolerance,
                onToggleCollapsePanel = {
                    if (state.toolPopoverOpen) vm.dismissToolPopover() else vm.toggleDrawerExpanded()
                },
                onOpenLayers = { vm.selectTab(DrawerTab.LAYERS) },
                onExport = onExport,
                onBackToHome = onBackToHome
            )
        }
    }

    if (overflowSheetOpen) {
        val active = state.document
        ModalBottomSheet(
            onDismissRequest = { overflowSheetOpen = false },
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
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Dokumen",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (active != null) {
                        Text(
                            text = "${active.width}×${active.height} · ${(state.zoomReadout * 100).toInt()}%",
                            style = NumericReadoutStyle.copy(fontSize = 11.sp),
                            color = InkMuted
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.Rounded.NoteAdd, "Kanvas baru", InkPrimary) {
                    overflowSheetOpen = false
                    onCreateBlank()
                }
                SheetActionRow(Icons.Rounded.PhotoLibrary, "Buka foto sebagai tab baru", InkPrimary) {
                    overflowSheetOpen = false
                    onImportNewPhoto()
                }
                SheetActionRow(Icons.Rounded.AddPhotoAlternate, "Tambah foto (layer)", InkPrimary) {
                    overflowSheetOpen = false
                    onImportPhoto()
                }
                SheetActionRow(Icons.Rounded.FolderOpen, "Impor PSD / LUT / preset", InkPrimary) {
                    overflowSheetOpen = false
                    onImportFile()
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.Rounded.Image, "Simpan sebagai PNG", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.PNG)
                }
                SheetActionRow(Icons.Rounded.Photo, "Simpan sebagai JPG", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.JPG)
                }
                SheetActionRow(Icons.Rounded.Layers, "Simpan sebagai PSD", InkPrimary) {
                    overflowSheetOpen = false
                    onExport(ExportFormat.PSD)
                }

                HorizontalDivider(color = StudioDivider, thickness = 1.dp)

                SheetActionRow(Icons.AutoMirrored.Rounded.ArrowBack, "Kembali ke Beranda", AccentCoral) {
                    overflowSheetOpen = false
                    onBackToHome()
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun DrawerContent(
    state: KromaUiState,
    vm: KromaViewModel,
    onImportAsset: () -> Unit,
    onImportPhoto: () -> Unit,
    onExport: (ExportFormat) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        // Single contextual inspector switcher row when Adjust / Styles (ASL) / Actions (ATN) is active
        if (state.activeInspector != ActiveInspector.NONE) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(StudioBackdrop)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val items = listOf(
                    DrawerTab.ADJUST to "Adjust",
                    DrawerTab.STYLES to "FX / ASL",
                    DrawerTab.ACTIONS to "Actions",
                    DrawerTab.ASSETS to "Library"
                )
                items.forEach { (tab, label) ->
                    val selected = state.activeTab == tab
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                            .background(if (selected) StudioCardElevated else StudioBackdrop)
                            .clickable { vm.selectTab(tab) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (selected) AccentIvory else InkSecondary
                        )
                    }
                }
            }
            HorizontalDivider(color = StudioDivider, thickness = 1.dp)
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (state.activeTab) {
                DrawerTab.LAYERS -> LayersAtelierPanel(
                    state = state,
                    onSelectLayer = vm::selectLayer,
                    onSelectSelectionLayer = vm::selectSelectionLayer,
                    onToggleVisibility = vm::toggleLayerVisibility,
                    onOpacityChange = vm::updateLayerOpacity,
                    onFillChange = vm::updateLayerFill,
                    onBlendModeChange = vm::updateLayerBlendMode,
                    onToggleMask = vm::toggleLayerMask,
                    onToggleClip = vm::toggleLayerClip,
                    onToggleAlphaLock = vm::toggleLayerAlphaLock,
                    onMoveOrder = vm::moveLayerOrder,
                    onFlipHorizontal = vm::flipSelectedLayerHorizontal,
                    onFlipVertical = vm::flipSelectedLayerVertical,
                    onMergeDown = vm::mergeSelectedLayerDown,
                    onAddBlank = vm::addBlankLayer,
                    onAddDuplicate = vm::duplicateSelectedLayer,
                    onAddAdjustment = vm::addAdjustmentLayer,
                    onAddColorFill = vm::addSolidColorLayer,
                    onAddPhoto = onImportPhoto,
                    onDeleteSelected = vm::deleteSelectedLayer,
                    onSelectTool = vm::selectTool,
                    onSelectBackdrop = vm::setCanvasBackdropMode,
                    onStyleChange = vm::updateSelectedStyle,
                    onImportAsl = onImportAsset,
                    onExport = onExport
                )
                DrawerTab.ADJUST -> AdjustCurvesPanel(
                    state = state,
                    onSelectChannel = vm::selectCurveChannel,
                    onCurveChange = vm::updateCurvePoints,
                    onResetCurve = vm::resetActiveCurve,
                    onAdjustChange = vm::updateActiveAdjustment
                )
                DrawerTab.STYLES -> StylesPanel(
                    state = state,
                    onStyleChange = vm::updateSelectedStyle,
                    onApplyImportedStyle = vm::applyImportedStyle,
                    onImportAsl = onImportAsset
                )
                DrawerTab.ACTIONS -> ActionsPanel(
                    state = state,
                    onSelectSet = vm::selectActionSet,
                    onToggleStep = vm::toggleActionStepEnabled,
                    onRunSet = vm::runActionSet,
                    onRunStep = vm::runSingleActionStep,
                    onImportAtn = onImportAsset
                )
                DrawerTab.ASSETS -> AssetsVaultPanel(
                    state = state,
                    onSelectBrush = vm::selectBrush,
                    onToggleMaskPaintMode = vm::toggleMaskPaintMode,
                    onApplyGradient = vm::addGradientLayer,
                    onImportAsset = onImportAsset,
                    onSwitchPlate = vm::loadSamplePlate
                )
            }
        }
    }
}
