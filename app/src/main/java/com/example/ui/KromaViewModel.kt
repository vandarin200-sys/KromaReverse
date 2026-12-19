package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.engine.data.CustomFontRecord
import com.example.engine.data.FontRepository
import com.example.engine.data.ProjectRecord
import com.example.engine.data.ProjectRepository
import com.example.engine.data.SamplePlate
import com.example.engine.data.StudioPresets
import com.example.engine.export.ExportFormat
import com.example.engine.export.PsdExporter
import com.example.engine.model.ActionSet
import com.example.engine.model.ActiveInspector
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.CanvasTool
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurveChannel
import com.example.engine.model.CurvePoint
import com.example.engine.model.DrawerTab
import com.example.engine.model.FallbackNotice
import com.example.engine.model.GradientPreset
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerMask
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.LoupeState
import com.example.engine.model.Lut3D
import com.example.engine.model.PatternPreset
import com.example.engine.model.PixelDiffMetrics
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextPanelTab
import com.example.engine.parser.AbrParser
import com.example.engine.parser.AslParser
import com.example.engine.parser.AtnParser
import com.example.engine.parser.CubeLutParser
import com.example.engine.parser.GrdParser
import com.example.engine.parser.PatParser
import com.example.engine.parser.PsdParser
import com.example.engine.shader.ActionRunner
import com.example.engine.shader.CompositorEngine
import com.example.engine.shader.DiffValidator
import com.example.engine.shader.TextRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
    HOME,
    EDITOR
}

enum class DocResidencyTier {
    HOT,   // Strictly 1 active document: full-res working cache
    WARM,  // Up to 2 recent tabs: cached proxy bitmap for <16ms switch
    COLD   // Background tabs: thumbnail/manifest only; proxy trimmed on pressure
}

enum class DocCacheStatus {
    LOADING,
    CACHED,
    READY
}

/** Transient state for Free Transform Touch Placement Mode after importing an image layer. */
data class PlacementState(
    val layerId: String,
    val bitmap: Bitmap,
    val txNorm: Float = 0f,
    val tyNorm: Float = 0f,
    val scale: Float = 0.82f,
    val rotationDeg: Float = 0f
)

data class KromaUiState(
    val currentScreen: AppScreen = AppScreen.HOME,
    val recentProjects: List<ProjectRecord> = emptyList(),
    val openDocuments: List<KromaDocument> = emptyList(),
    val activeDocId: String? = null,
    val dirtyFlags: Map<String, Boolean> = emptyMap(),
    val residencyTiers: Map<String, DocResidencyTier> = emptyMap(),
    val cacheStatuses: Map<String, DocCacheStatus> = emptyMap(),
    val document: KromaDocument? = null,
    val renderedPreview: Bitmap? = null,
    val beforePreview: Bitmap? = null,
    val histogram: FloatArray = FloatArray(48),
    val selectedLayerId: String? = null,
    val activeTool: CanvasTool = CanvasTool.PAN,
    val activeTab: DrawerTab = DrawerTab.LAYERS,
    val drawerExpanded: Boolean = true,
    val drawerTall: Boolean = false,
    val compareSplitEnabled: Boolean = false,
    val compareSplitFraction: Float = 0.5f,
    val diffHeatmapEnabled: Boolean = false,
    val showFallbackWireframe: Boolean = false,
    val diffMetrics: PixelDiffMetrics? = null,
    val activeCurveChannel: CurveChannel = CurveChannel.RGB,
    val selectedSamplePlate: SamplePlate = SamplePlate.PORTRAIT,
    val actionSets: List<ActionSet> = StudioPresets.builtInActionSets(),
    val activeActionSetId: String = "set_darkroom_print",
    val importedStyles: List<ImportedLayerStyle> = emptyList(),
    val luts: List<Lut3D> = StudioPresets.builtInLuts(),
    val brushes: List<BrushTipPreset> = StudioPresets.builtInBrushes(),
    val activeBrushId: String = "b_soft",
    val maskPaintReveal: Boolean = false, // false = erase/hide mask (black), true = reveal (white)
    val gradients: List<GradientPreset> = StudioPresets.builtInGradients(),
    val patterns: List<PatternPreset> = StudioPresets.builtInPatterns(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isRendering: Boolean = false,
    val lastRenderMs: Long = 0L,
    val hudMessage: String? = null,
    val loupe: LoupeState = LoupeState(),
    val zoomReadout: Float = 1f,
    // Retouch & Remove contextual ergonomic state
    val removeMaskPoints: List<Pair<Float, Float>> = emptyList(),
    val removeBrushRadiusNorm: Float = 0.048f,
    val showRetouchMaskOverlay: Boolean = true,
    val cloneSourceNorm: Pair<Float, Float> = 0.35f to 0.35f,
    val cloneSourceLocked: Boolean = false,
    val cloneSettingSource: Boolean = false,
    val selectionTolerance: Int = 32,
    // 3-column "Lapisan" panel state
    val canvasBackdropMode: com.example.engine.model.CanvasBackdropMode = com.example.engine.model.CanvasBackdropMode.DARK_CHECK,
    val selectionLayerSelected: Boolean = false,
    val activeBrushSizePx: Float = 6.0f,
    val activeBrushOpacity: Float = 1.0f,
    val activeBrushColor: Int = Color.BLACK,
    val previousBrushColor: Int = Color.BLACK,
    val recentBrushColors: List<Int> = listOf(Color.BLACK),
    val savedPaletteColors: List<Int> = emptyList(),
    val colorPickerOpen: Boolean = false,
    val brushPaintMaskMode: Boolean = false,
    // Single-row BottomToolBar + 2-column ToolGridPopover & inspector state
    val toolPopoverOpen: Boolean = false,
    val activeInspector: ActiveInspector = ActiveInspector.NONE,
    // Interactive free-transform placement mode after camera/gallery layer import
    val placementState: PlacementState? = null,
    // Interactive live "Teks" tool overlay & bottom panel (ibisPaint single-tap flow)
    val activeTextEditor: TextBoxState? = null,
    val customFonts: List<CustomFontRecord> = emptyList()
)

class KromaViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(KromaUiState())
    val uiState: StateFlow<KromaUiState> = _uiState.asStateFlow()

    private val undoStacks = mutableMapOf<String, ArrayDeque<KromaDocument>>()
    private val redoStacks = mutableMapOf<String, ArrayDeque<KromaDocument>>()
    private val sessionDocCache = mutableMapOf<String, KromaDocument>()
    private val warmProxyCache = mutableMapOf<String, Bitmap>()
    private val docFocusTicks = mutableMapOf<String, Long>()
    private var focusTick = 1L
    private val maxWarmTabs = 2
    private var renderJob: Job? = null
    private var hudJob: Job? = null
    private var lastStrokeNorm: Pair<Float, Float>? = null
    private var strokeUndoRecorded = false
    private var smudgeSampleColor: Int = Color.TRANSPARENT

    private fun undoStackFor(docId: String): ArrayDeque<KromaDocument> =
        undoStacks.getOrPut(docId) { ArrayDeque() }

    private fun redoStackFor(docId: String): ArrayDeque<KromaDocument> =
        redoStacks.getOrPut(docId) { ArrayDeque() }

    private fun computeResidencyMap(
        docs: List<KromaDocument>,
        activeId: String?,
        warmLimit: Int = maxWarmTabs
    ): Map<String, DocResidencyTier> {
        val result = mutableMapOf<String, DocResidencyTier>()
        val others = docs.filter { it.id != activeId }
            .sortedByDescending { docFocusTicks[it.id] ?: 0L }
        if (activeId != null) result[activeId] = DocResidencyTier.HOT
        others.forEachIndexed { idx, d ->
            val tier = if (idx < warmLimit) DocResidencyTier.WARM else DocResidencyTier.COLD
            result[d.id] = tier
            if (tier == DocResidencyTier.COLD) {
                warmProxyCache.remove(d.id)
            }
        }
        return result
    }

    /** Android ComponentCallbacks2 memory pressure hook mapped to tiered eviction. */
    fun onTrimMemory(level: Int) {
        val state = _uiState.value
        val activeId = state.activeDocId
        when {
            level >= 15 -> {
                // RUNNING_CRITICAL / UI_HIDDEN: drop all non-active warm proxies & demote to COLD
                warmProxyCache.keys.retainAll(listOfNotNull(activeId).toSet())
                state.openDocuments.filter { it.id != activeId }.forEach {
                    undoStacks[it.id]?.clear()
                    redoStacks[it.id]?.clear()
                }
                _uiState.update { s ->
                    s.copy(
                        residencyTiers = computeResidencyMap(s.openDocuments, s.activeDocId, warmLimit = 0),
                        cacheStatuses = s.openDocuments.associate { d ->
                            d.id to (if (d.id == activeId) s.cacheStatuses[d.id] ?: DocCacheStatus.READY else DocCacheStatus.CACHED)
                        }
                    )
                }
            }
            level >= 10 -> {
                // RUNNING_LOW: keep at most 1 WARM proxy
                _uiState.update { s ->
                    s.copy(residencyTiers = computeResidencyMap(s.openDocuments, s.activeDocId, warmLimit = 1))
                }
            }
            level >= 5 -> {
                // RUNNING_MODERATE: trim history stacks on COLD docs
                state.openDocuments.filter { state.residencyTiers[it.id] == DocResidencyTier.COLD }.forEach { d ->
                    val u = undoStacks[d.id]
                    while (u != null && u.size > 4) u.removeFirst()
                }
            }
        }
    }

    private fun activateDocument(
        doc: KromaDocument,
        markDirty: Boolean? = null,
        resetHistory: Boolean = false
    ) {
        sessionDocCache[doc.id] = doc
        docFocusTicks[doc.id] = focusTick++
        if (resetHistory) {
            undoStackFor(doc.id).clear()
            redoStackFor(doc.id).clear()
        }
        val uStack = undoStackFor(doc.id)
        val rStack = redoStackFor(doc.id)
        // <16ms tab-switch fast path: surface cached proxy immediately before full composite runs
        val fastProxy = warmProxyCache[doc.id]?.takeIf { !it.isRecycled } ?: doc.referenceComposite
        _uiState.update { state ->
            val existingIdx = state.openDocuments.indexOfFirst { it.id == doc.id }
            val nextTabs = if (existingIdx >= 0) {
                state.openDocuments.toMutableList().apply { set(existingIdx, doc) }
            } else {
                state.openDocuments + doc
            }
            val nextDirty = if (markDirty != null) {
                state.dirtyFlags + (doc.id to markDirty)
            } else {
                state.dirtyFlags.putIfAbsentCopy(doc.id, false)
            }
            val nextTiers = computeResidencyMap(nextTabs, doc.id)
            val nextStatuses = state.cacheStatuses.toMutableMap().apply {
                nextTabs.forEach { d ->
                    if (d.id == doc.id) put(d.id, DocCacheStatus.LOADING)
                    else putIfAbsent(d.id, DocCacheStatus.CACHED)
                }
            }
            state.copy(
                currentScreen = AppScreen.EDITOR,
                openDocuments = nextTabs,
                activeDocId = doc.id,
                dirtyFlags = nextDirty,
                residencyTiers = nextTiers,
                cacheStatuses = nextStatuses,
                document = doc,
                renderedPreview = fastProxy ?: state.renderedPreview,
                selectedLayerId = doc.layers.firstOrNull { l -> l.id == state.selectedLayerId }?.id
                    ?: doc.layers.lastOrNull()?.id,
                beforePreview = doc.referenceComposite,
                canUndo = uStack.isNotEmpty(),
                canRedo = rStack.isNotEmpty(),
                diffMetrics = null,
                removeMaskPoints = emptyList(),
                drawerExpanded = true,
                activeTab = DrawerTab.LAYERS
            )
        }
        scheduleRender(doc, immediate = true)
    }

    private fun Map<String, Boolean>.putIfAbsentCopy(key: String, default: Boolean): Map<String, Boolean> =
        if (containsKey(key)) this else this + (key to default)

    init {
        viewModelScope.launch {
            val (projects, fonts) = withContext(Dispatchers.IO) {
                ProjectRepository.seedIfNeeded(getApplication()) to
                    FontRepository.loadAndRegister(getApplication())
            }
            _uiState.update { it.copy(recentProjects = projects, customFonts = fonts) }
        }
    }

    fun openProject(record: ProjectRecord) {
        viewModelScope.launch {
            val existing = _uiState.value.openDocuments.firstOrNull { it.id == record.id }
            val doc = existing ?: sessionDocCache[record.id] ?: withContext(Dispatchers.IO) {
                ProjectRepository.loadSavedDocument(getApplication(), record)
            } ?: return@launch
            activateDocument(doc, markDirty = if (existing != null) null else false, resetHistory = existing == null)
        }
    }

    fun switchToDocument(docId: String) {
        val state = _uiState.value
        if (state.activeDocId == docId) return
        val target = state.openDocuments.firstOrNull { it.id == docId } ?: return
        activateDocument(target, markDirty = null, resetHistory = false)
    }

    fun closeDocument(docId: String) {
        val state = _uiState.value
        val targetIdx = state.openDocuments.indexOfFirst { it.id == docId }
        if (targetIdx < 0) return
        val closingDoc = state.openDocuments[targetIdx]
        val isDirty = state.dirtyFlags[docId] == true
        val preview = if (state.activeDocId == docId) state.renderedPreview else closingDoc.referenceComposite

        if (state.openDocuments.size <= 1) {
            returnToHome()
            return
        }

        val remaining = state.openDocuments.filterNot { it.id == docId }
        val nextActive = if (state.activeDocId == docId) {
            remaining[targetIdx.coerceAtMost(remaining.lastIndex)]
        } else {
            state.document
        }

        undoStacks.remove(docId)
        redoStacks.remove(docId)
        warmProxyCache.remove(docId)
        docFocusTicks.remove(docId)
        sessionDocCache[closingDoc.id] = closingDoc

        _uiState.update { s ->
            s.copy(
                openDocuments = remaining,
                dirtyFlags = s.dirtyFlags - docId,
                residencyTiers = computeResidencyMap(remaining, nextActive?.id),
                cacheStatuses = s.cacheStatuses - docId,
                activeDocId = nextActive?.id,
                document = nextActive,
                renderedPreview = nextActive?.let { warmProxyCache[it.id] ?: it.referenceComposite } ?: s.renderedPreview,
                selectedLayerId = nextActive?.layers?.lastOrNull()?.id,
                beforePreview = nextActive?.referenceComposite,
                canUndo = nextActive?.let { undoStackFor(it.id).isNotEmpty() } ?: false,
                canRedo = nextActive?.let { redoStackFor(it.id).isNotEmpty() } ?: false,
                removeMaskPoints = if (state.activeDocId == docId) emptyList() else s.removeMaskPoints
            )
        }
        if (state.activeDocId == docId && nextActive != null) {
            scheduleRender(nextActive, immediate = true)
        }
        if (isDirty) {
            viewModelScope.launch {
                val updated = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), closingDoc, preview)
                }
                _uiState.update { it.copy(recentProjects = updated) }
            }
        }
        showHud("Dokumen ditutup")
    }

    fun duplicateDocument(docId: String) {
        val state = _uiState.value
        val source = state.openDocuments.firstOrNull { it.id == docId } ?: return
        val copiedLayers = source.layers.map { layer ->
            val bmpCopy = layer.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
            val maskCopy = layer.mask?.let { m ->
                m.copy(bitmap = m.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true))
            }
            layer.copy(
                id = java.util.UUID.randomUUID().toString(),
                bitmap = bmpCopy,
                mask = maskCopy
            )
        }
        val refCopy = source.referenceComposite?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, false)
        val duplicate = source.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${source.name.substringBeforeLast('.')} Copy",
            layers = copiedLayers,
            referenceComposite = refCopy
        )
        activateDocument(duplicate, markDirty = true, resetHistory = true)
        showHud("Duplikat dibuat")
    }

    fun createBlankProject(width: Int, height: Int, label: String) {
        val id = java.util.UUID.randomUUID().toString()
        val blankBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
        }
        val doc = KromaDocument(
            id = id,
            name = label,
            width = width,
            height = height,
            sourceFormat = "Canvas",
            layers = listOf(
                LayerNode(
                    name = "Background",
                    kind = LayerKind.RASTER,
                    bitmap = blankBmp,
                    blendMode = BlendMode.NORMAL,
                    opacity = 1f
                )
            ),
            referenceComposite = blankBmp.copy(Bitmap.Config.ARGB_8888, false)
        )
        activateDocument(doc, markDirty = true, resetHistory = true)
        showHud("Project baru siap")
    }

    fun returnToHome() {
        val state = _uiState.value
        val activeDoc = state.document
        val activePreview = state.renderedPreview
        val dirtyDocs = state.openDocuments.filter { state.dirtyFlags[it.id] == true || it.id == activeDoc?.id }
        dirtyDocs.forEach { sessionDocCache[it.id] = it }

        viewModelScope.launch {
            var latestProjects = state.recentProjects
            val cleared = mutableMapOf<String, Boolean>()
            for (d in dirtyDocs) {
                val preview = if (d.id == activeDoc?.id) activePreview else d.referenceComposite
                latestProjects = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), d, preview)
                }
                cleared[d.id] = false
            }
            _uiState.update {
                it.copy(
                    currentScreen = AppScreen.HOME,
                    recentProjects = latestProjects,
                    dirtyFlags = it.dirtyFlags + cleared,
                    loupe = it.loupe.copy(active = false),
                    removeMaskPoints = emptyList()
                )
            }
        }
    }

    fun deleteProject(id: String) {
        sessionDocCache.remove(id)
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                ProjectRepository.deleteProject(getApplication(), id)
            }
            _uiState.update { it.copy(recentProjects = updated) }
        }
    }

    fun loadSamplePlate(plate: SamplePlate) {
        viewModelScope.launch {
            val doc = withContext(Dispatchers.Default) {
                StudioPresets.loadSampleDocument(getApplication(), plate)
            }
            _uiState.update { it.copy(selectedSamplePlate = plate) }
            activateDocument(doc, markDirty = false, resetHistory = true)
            showHud("Loaded ${doc.name}")
        }
    }

    private fun pushHistory(previous: KromaDocument) {
        val uStack = undoStackFor(previous.id)
        val rStack = redoStackFor(previous.id)
        if (uStack.size >= 24) uStack.removeFirst()
        uStack.addLast(previous)
        rStack.clear()
        _uiState.update { it.copy(canUndo = uStack.isNotEmpty(), canRedo = false) }
    }

    private fun syncDocInState(
        next: KromaDocument,
        markDirty: Boolean = true,
        extra: (KromaUiState) -> KromaUiState = { it }
    ) {
        sessionDocCache[next.id] = next
        _uiState.update { state ->
            val updatedTabs = state.openDocuments.map { if (it.id == next.id) next else it }
            val nextDirty = if (markDirty) state.dirtyFlags + (next.id to true) else state.dirtyFlags
            val uStack = undoStackFor(next.id)
            val rStack = redoStackFor(next.id)
            extra(
                state.copy(
                    openDocuments = updatedTabs,
                    dirtyFlags = nextDirty,
                    document = if (state.activeDocId == next.id) next else state.document,
                    canUndo = if (state.activeDocId == next.id) uStack.isNotEmpty() else state.canUndo,
                    canRedo = if (state.activeDocId == next.id) rStack.isNotEmpty() else state.canRedo
                )
            )
        }
    }

    fun undo(): Boolean {
        val current = _uiState.value.document ?: return false
        val uStack = undoStackFor(current.id)
        val rStack = redoStackFor(current.id)
        if (uStack.isEmpty()) {
            showHud("Undo stack empty")
            return false
        }
        val prev = uStack.removeLast()
        rStack.addLast(current)
        syncDocInState(prev, markDirty = true) {
            it.copy(
                selectedLayerId = prev.layers.firstOrNull { l -> l.id == it.selectedLayerId }?.id
                    ?: prev.layers.lastOrNull()?.id
            )
        }
        scheduleRender(prev, immediate = true)
        showHud("Undo · ${uStack.size} left")
        return true
    }

    fun redo(): Boolean {
        val current = _uiState.value.document ?: return false
        val uStack = undoStackFor(current.id)
        val rStack = redoStackFor(current.id)
        if (rStack.isEmpty()) {
            showHud("Redo stack empty")
            return false
        }
        val next = rStack.removeLast()
        uStack.addLast(current)
        syncDocInState(next, markDirty = true) {
            it.copy(
                selectedLayerId = next.layers.firstOrNull { l -> l.id == it.selectedLayerId }?.id
                    ?: next.layers.lastOrNull()?.id
            )
        }
        scheduleRender(next, immediate = true)
        showHud("Redo · ${rStack.size} ahead")
        return true
    }

    private fun mutateDocument(
        recordUndo: Boolean = true,
        immediate: Boolean = false,
        transform: (KromaDocument) -> KromaDocument
    ) {
        val current = _uiState.value.document ?: return
        val next = transform(current)
        if (next === current) return
        if (recordUndo) pushHistory(current)
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = immediate)
    }

    private fun scheduleRender(doc: KromaDocument, immediate: Boolean = false) {
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            if (!immediate) delay(36L)
            _uiState.update { it.copy(isRendering = true) }
            val lutMap = _uiState.value.luts.associateBy { it.id }
            val wireframe = _uiState.value.showFallbackWireframe
            val result = withContext(Dispatchers.Default) {
                val t0 = System.nanoTime()
                val bmp = CompositorEngine.composite(doc, lutMap, maxDim = 680, showFallbackWireframe = wireframe)
                val hist = CompositorEngine.computeHistogram(bmp)
                val dur = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                val diff = if (_uiState.value.diffHeatmapEnabled && doc.referenceComposite != null) {
                    DiffValidator.compare(bmp, doc.referenceComposite, doc.sourceFormat)
                } else null
                Triple(bmp, hist, Pair(dur, diff))
            }
            warmProxyCache[doc.id] = result.first
            _uiState.update {
                it.copy(
                    renderedPreview = if (it.activeDocId == doc.id) result.first else it.renderedPreview,
                    histogram = if (it.activeDocId == doc.id) result.second else it.histogram,
                    lastRenderMs = result.third.first,
                    diffMetrics = result.third.second ?: it.diffMetrics,
                    cacheStatuses = it.cacheStatuses + (doc.id to DocCacheStatus.READY),
                    isRendering = false
                )
            }
        }
    }

    private fun inspectorForTab(tab: DrawerTab): ActiveInspector = when (tab) {
        DrawerTab.ADJUST -> ActiveInspector.ADJUST
        DrawerTab.STYLES -> ActiveInspector.STYLE
        DrawerTab.ACTIONS -> ActiveInspector.ACTION
        DrawerTab.LAYERS, DrawerTab.ASSETS -> ActiveInspector.NONE
    }

    fun selectTab(tab: DrawerTab) {
        _uiState.update { state ->
            if (state.activeTab == tab && state.drawerExpanded) {
                state.copy(
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    drawerExpanded = false,
                    drawerTall = false,
                    activeInspector = ActiveInspector.NONE
                )
            } else {
                state.copy(
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    activeTab = tab,
                    drawerExpanded = true,
                    activeInspector = inspectorForTab(tab)
                )
            }
        }
    }

    fun toggleToolPopover() {
        _uiState.update { state ->
            val opening = !state.toolPopoverOpen
            state.copy(
                toolPopoverOpen = opening,
                colorPickerOpen = if (opening) false else state.colorPickerOpen,
                // Prevent visual collision with any open inspector/layers drawer
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun dismissToolPopover() {
        _uiState.update { if (it.toolPopoverOpen) it.copy(toolPopoverOpen = false) else it }
    }

    fun toggleColorPicker() {
        _uiState.update { state ->
            val opening = !state.colorPickerOpen
            state.copy(
                colorPickerOpen = opening,
                previousBrushColor = if (opening) state.activeBrushColor else state.previousBrushColor,
                toolPopoverOpen = if (opening) false else state.toolPopoverOpen,
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun dismissColorPicker() {
        _uiState.update { s ->
            if (!s.colorPickerOpen) s
            else s.copy(
                colorPickerOpen = false,
                recentBrushColors = (listOf(s.activeBrushColor) + s.recentBrushColors.filterNot { it == s.activeBrushColor }).take(8)
            )
        }
    }

    fun savePaletteColor(color: Int) {
        _uiState.update { s ->
            if (color in s.savedPaletteColors) s
            else s.copy(savedPaletteColors = (s.savedPaletteColors + color).takeLast(15))
        }
        showHud("Warna disimpan ke palet")
    }

    fun toggleDrawerExpanded() {
        _uiState.update { state ->
            val next = !state.drawerExpanded
            state.copy(
                toolPopoverOpen = false,
                drawerExpanded = next,
                drawerTall = false,
                activeInspector = if (next) inspectorForTab(state.activeTab) else ActiveInspector.NONE
            )
        }
    }

    fun setDrawerTall(tall: Boolean) {
        _uiState.update { it.copy(toolPopoverOpen = false, drawerExpanded = true, drawerTall = tall) }
    }

    fun selectTool(tool: CanvasTool) {
        when (tool) {
            CanvasTool.FX_FILTER -> {
                _uiState.update {
                    it.copy(
                        toolPopoverOpen = false,
                        activeTab = DrawerTab.ADJUST,
                        activeInspector = ActiveInspector.ADJUST,
                        drawerExpanded = true,
                        loupe = it.loupe.copy(active = false)
                    )
                }
            }
            CanvasTool.ACTIONS -> {
                _uiState.update {
                    it.copy(
                        toolPopoverOpen = false,
                        activeTab = DrawerTab.ACTIONS,
                        activeInspector = ActiveInspector.ACTION,
                        drawerExpanded = true,
                        loupe = it.loupe.copy(active = false)
                    )
                }
            }
            CanvasTool.FILL -> {
                _uiState.update {
                    it.copy(
                        activeTool = tool,
                        toolPopoverOpen = false,
                        drawerExpanded = false,
                        activeInspector = ActiveInspector.NONE,
                        loupe = it.loupe.copy(active = false)
                    )
                }
                addSolidColorLayer()
            }
            else -> {
                _uiState.update {
                    it.copy(
                        activeTool = tool,
                        toolPopoverOpen = false,
                        drawerExpanded = false,
                        activeInspector = ActiveInspector.NONE,
                        activeTextEditor = if (tool == CanvasTool.TEXT) it.activeTextEditor else null,
                        maskPaintReveal = if (tool == CanvasTool.ERASER) false else it.maskPaintReveal,
                        loupe = it.loupe.copy(active = false)
                    )
                }
                if (tool == CanvasTool.TEXT) {
                    showHud("Ketuk kanvas sekali untuk teks")
                } else if (tool == CanvasTool.BRUSH) {
                    showHud(if (_uiState.value.brushPaintMaskMode) "Mode: Kuas Mask" else "Kuas siap · gambar di kanvas")
                }
            }
        }
    }

    fun updateBrushSize(px: Float) {
        val clamped = px.coerceIn(1f, 80f)
        val normRadius = (clamped / 640f).coerceIn(0.015f, 0.14f)
        _uiState.update { it.copy(activeBrushSizePx = clamped, removeBrushRadiusNorm = normRadius) }
    }

    fun updateBrushOpacity(opacity: Float) {
        _uiState.update { it.copy(activeBrushOpacity = opacity.coerceIn(0.05f, 1f)) }
    }

    fun toggleBrushMaskMode() {
        _uiState.update { it.copy(brushPaintMaskMode = !it.brushPaintMaskMode) }
        showHud(if (_uiState.value.brushPaintMaskMode) "Mode: Kuas Mask" else "Mode: Kuas Warna")
    }

    fun updateBrushColor(color: Int) {
        _uiState.update { s ->
            s.copy(
                activeBrushColor = color,
                recentBrushColors = (listOf(color) + s.recentBrushColors.filterNot { it == color }).take(8)
            )
        }
    }

    fun undoRemoveStroke() {
        _uiState.update { s ->
            if (s.removeMaskPoints.isEmpty()) s
            else s.copy(removeMaskPoints = s.removeMaskPoints.dropLast(12.coerceAtMost(s.removeMaskPoints.size)))
        }
    }

    fun selectLayer(id: String) {
        _uiState.update { it.copy(selectedLayerId = id) }
    }

    fun toggleLayerVisibility(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(visible = !it.visible) else it })
        }
    }

    fun updateLayerOpacity(id: String, opacity: Float, recordUndo: Boolean = false) {
        mutateDocument(recordUndo = recordUndo) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(opacity = opacity.coerceIn(0f, 1f)) else it })
        }
    }

    fun updateLayerBlendMode(id: String, mode: BlendMode) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(blendMode = mode) else it })
        }
        showHud("Blend · ${mode.displayName}")
    }

    fun toggleLayerClip(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(clippedToBelow = !it.clippedToBelow) else it })
        }
    }

    fun toggleLayerAlphaLock(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(alphaLock = !it.alphaLock) else it })
        }
        val locked = _uiState.value.document?.layers?.firstOrNull { it.id == id }?.alphaLock == true
        showHud(if (locked) "Alpha Lock aktif" else "Alpha Lock nonaktif")
    }

    fun updateLayerFill(id: String, fill: Float, recordUndo: Boolean = false) {
        mutateDocument(recordUndo = recordUndo) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(fill = fill.coerceIn(0f, 1f)) else it })
        }
    }

    fun setCanvasBackdropMode(mode: com.example.engine.model.CanvasBackdropMode) {
        _uiState.update { it.copy(canvasBackdropMode = mode) }
    }

    fun selectSelectionLayer(selected: Boolean) {
        _uiState.update { it.copy(selectionLayerSelected = selected) }
    }

    fun flipSelectedLayerHorizontal() {
        flipSelectedLayer(horizontal = true)
    }

    fun flipSelectedLayerVertical() {
        flipSelectedLayer(horizontal = false)
    }

    private fun flipSelectedLayer(horizontal: Boolean) {
        val state = _uiState.value
        val doc = state.document ?: return
        val targetId = state.selectedLayerId ?: doc.layers.lastOrNull()?.id ?: return
        val target = doc.layers.firstOrNull { it.id == targetId } ?: return
        val src = target.bitmap?.takeIf { !it.isRecycled } ?: run {
            showHud("Pilih layer gambar untuk flip")
            return
        }
        val matrix = android.graphics.Matrix().apply {
            if (horizontal) preScale(-1f, 1f) else preScale(1f, -1f)
        }
        val flipped = Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = d.layers.map { if (it.id == targetId) it.copy(bitmap = flipped) else it })
        }
        showHud(if (horizontal) "Layer dibalik horizontal" else "Layer dibalik vertikal")
    }

    fun mergeSelectedLayerDown() {
        val state = _uiState.value
        val doc = state.document ?: return
        val idx = doc.layers.indexOfFirst { it.id == state.selectedLayerId }
        if (idx <= 0) {
            showHud("Tidak ada layer di bawah untuk digabung")
            return
        }
        val top = doc.layers[idx]
        val bottom = doc.layers[idx - 1]
        val topBmp = top.bitmap?.takeIf { !it.isRecycled }
        val bottomBmp = bottom.bitmap?.takeIf { !it.isRecycled }
        if (topBmp == null || bottomBmp == null) {
            showHud("Merge hanya untuk layer gambar")
            return
        }
        val merged = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(merged)
        c.drawBitmap(bottomBmp, null, android.graphics.Rect(0, 0, doc.width, doc.height), null)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = ((top.opacity * top.fill).coerceIn(0f, 1f) * 255f).toInt()
        }
        c.drawBitmap(topBmp, null, android.graphics.Rect(0, 0, doc.width, doc.height), p)

        val nextLayers = doc.layers.toMutableList()
        nextLayers[idx - 1] = bottom.copy(bitmap = merged)
        nextLayers.removeAt(idx)
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = nextLayers)
        }
        _uiState.update { it.copy(selectedLayerId = bottom.id) }
        showHud("Layer digabung ke bawah")
    }

    fun toggleLayerMask(id: String) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers.map { l ->
                if (l.id != id) l else {
                    val m = l.mask ?: LayerMask(
                        enabled = true,
                        bitmap = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888).apply {
                            eraseColor(Color.WHITE)
                        }
                    )
                    l.copy(mask = m.copy(enabled = !m.enabled))
                }
            })
        }
    }

    fun moveLayerOrder(id: String, delta: Int) {
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            val list = doc.layers.toMutableList()
            val idx = list.indexOfFirst { it.id == id }
            if (idx < 0) return@mutateDocument doc
            val target = (idx + delta).coerceIn(0, list.lastIndex)
            if (target == idx) return@mutateDocument doc
            val item = list.removeAt(idx)
            list.add(target, item)
            doc.copy(layers = list)
        }
    }

    fun deleteSelectedLayer() {
        val sel = _uiState.value.selectedLayerId ?: return
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            if (doc.layers.size <= 1) {
                showHud("Keep at least 1 base layer")
                return@mutateDocument doc
            }
            val nextLayers = doc.layers.filterNot { it.id == sel }
            _uiState.update { it.copy(selectedLayerId = nextLayers.lastOrNull()?.id) }
            doc.copy(layers = nextLayers)
        }
    }

    fun addAdjustmentLayer() {
        val newLayer = LayerNode(
            name = "Color & Tone",
            kind = LayerKind.ADJUSTMENT,
            adjustment = AdjustmentParams()
        )
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.ADJUST, drawerExpanded = true) }
        showHud("Added adjustment layer")
    }

    fun addBlankLayer() {
        val state = _uiState.value
        val doc = state.document ?: return
        val blankBmp = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val count = doc.layers.count { it.kind == LayerKind.RASTER } + 1
        val newLayer = LayerNode(
            name = "Layer $count",
            kind = LayerKind.RASTER,
            bitmap = blankBmp,
            blendMode = BlendMode.NORMAL,
            opacity = 1f
        )
        val selectedId = state.selectedLayerId
        mutateDocument(recordUndo = true, immediate = true) { d ->
            val idx = d.layers.indexOfFirst { it.id == selectedId }
            val next = d.layers.toMutableList()
            if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
            d.copy(layers = next)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.LAYERS, drawerExpanded = true) }
        showHud("Layer kosong ditambahkan di atas")
    }

    fun addSolidColorLayer() {
        val newLayer = LayerNode(
            name = "Color Fill",
            kind = LayerKind.SOLID_COLOR,
            solidColor = Color.rgb(46, 62, 82),
            blendMode = BlendMode.SOFT_LIGHT,
            opacity = 0.35f
        )
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = d.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.LAYERS, drawerExpanded = true) }
        showHud("Added color fill layer")
    }

    fun duplicateSelectedLayer() {
        val state = _uiState.value
        val doc = state.document ?: return
        val target = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: doc.layers.lastOrNull() ?: return
        val dupBmp = target.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
        val dupMask = target.mask?.let { m ->
            m.copy(bitmap = m.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true))
        }
        val copyLayer = target.copy(
            id = java.util.UUID.randomUUID().toString(),
            name = "${target.name} Copy",
            bitmap = dupBmp,
            mask = dupMask
        )
        mutateDocument(recordUndo = true, immediate = true) { d ->
            val idx = d.layers.indexOfFirst { it.id == target.id }
            val next = d.layers.toMutableList()
            if (idx >= 0) next.add(idx + 1, copyLayer) else next.add(copyLayer)
            d.copy(layers = next)
        }
        _uiState.update { it.copy(selectedLayerId = copyLayer.id) }
        showHud("Duplicated layer")
    }

    fun addGradientLayer(preset: GradientPreset) {
        val newLayer = LayerNode(
            name = "GRD · ${preset.name}",
            kind = LayerKind.GRADIENT_FILL,
            gradientColors = preset.colors,
            gradientAngleDeg = preset.angleDeg,
            blendMode = BlendMode.SOFT_LIGHT,
            opacity = 0.45f
        )
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            doc.copy(layers = doc.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id) }
        showHud("Applied ${preset.name}")
    }

    fun addSimulatedFallbackLayer(kind: LayerKind) {
        val doc = _uiState.value.document ?: return
        val newLayer = LayerNode(
            name = if (kind == LayerKind.SMART_OBJECT) "SmartFilter_Stack.psb" else "Editorial_Type_Layer",
            kind = kind,
            opacity = 0.85f,
            fallbackNote = if (kind == LayerKind.SMART_OBJECT)
                "Proprietary Smart Object (SoLd) filter graph preserved read-only."
            else
                "Adobe Type Engine (TySh) glyph shaping flagged as honest fallback."
        )
        val notice = FallbackNotice(
            id = "fbk_${newLayer.id.take(6)}",
            sourceFormat = "PSD/${if (kind == LayerKind.SMART_OBJECT) "SoLd" else "TySh"}",
            featureTag = kind.shortLabel,
            title = newLayer.name,
            detail = newLayer.fallbackNote.orEmpty(),
            tier = CompatibilityTier.FALLBACK
        )
        mutateDocument(recordUndo = true, immediate = true) {
            it.copy(layers = it.layers + newLayer, fallbackNotices = it.fallbackNotices + notice)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, showFallbackWireframe = false) }
        showHud("Added placeholder layer")
    }

    fun selectCurveChannel(channel: CurveChannel) {
        _uiState.update { it.copy(activeCurveChannel = channel) }
    }

    fun updateActiveAdjustment(recordUndo: Boolean = false, transform: (AdjustmentParams) -> AdjustmentParams) {
        val state = _uiState.value
        val doc = state.document ?: return
        val targetId = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.ADJUSTMENT }?.id
            ?: doc.layers.indexOfLast { it.kind == LayerKind.ADJUSTMENT }.takeIf { it >= 0 }?.let { doc.layers[it].id }

        if (targetId != null) {
            mutateDocument(recordUndo = recordUndo) { d ->
                d.copy(layers = d.layers.map { l ->
                    if (l.id != targetId) l else l.copy(adjustment = transform(l.adjustment ?: AdjustmentParams()), visible = true)
                })
            }
        } else {
            val newLayer = LayerNode(
                name = "Grade & Curves",
                kind = LayerKind.ADJUSTMENT,
                adjustment = transform(AdjustmentParams())
            )
            mutateDocument(recordUndo = true, immediate = true) { d ->
                d.copy(layers = d.layers + newLayer)
            }
            _uiState.update { it.copy(selectedLayerId = newLayer.id) }
        }
    }

    fun updateCurvePoints(points: List<CurvePoint>, recordUndo: Boolean = false) {
        val channel = _uiState.value.activeCurveChannel
        updateActiveAdjustment(recordUndo = recordUndo) { it.withCurve(channel, points) }
    }

    fun resetActiveCurve() {
        val channel = _uiState.value.activeCurveChannel
        updateActiveAdjustment(recordUndo = true) { it.withCurve(channel, AdjustmentParams.defaultCurve()) }
        showHud("Reset ${channel.label} curve")
    }

    fun updateSelectedStyle(recordUndo: Boolean = false, transform: (LayerStyleSpec) -> LayerStyleSpec) {
        val doc = _uiState.value.document ?: return
        val targetId = doc.layers.firstOrNull { it.id == _uiState.value.selectedLayerId && it.kind == LayerKind.RASTER }?.id
            ?: doc.layers.firstOrNull { it.kind == LayerKind.RASTER }?.id ?: return
        mutateDocument(recordUndo = recordUndo) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == targetId) l.copy(style = transform(l.style)) else l
            })
        }
    }

    fun applyImportedStyle(preset: ImportedLayerStyle) {
        updateSelectedStyle(recordUndo = true) { preset.spec }
        showHud("Gaya diterapkan: ${preset.name}")
    }

    fun selectActionSet(id: String) {
        _uiState.update { it.copy(activeActionSetId = id) }
    }

    fun toggleActionStepEnabled(setId: String, stepId: String) {
        _uiState.update { s ->
            s.copy(actionSets = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(enabled = !st.enabled) else st
                })
            })
        }
    }

    fun runActionSet(setId: String) {
        val doc = _uiState.value.document ?: return
        val set = _uiState.value.actionSets.firstOrNull { it.id == setId } ?: return
        pushHistory(doc)
        val result = ActionRunner.executeSet(doc, set)
        syncDocInState(result.document, markDirty = true) { s ->
            s.copy(actionSets = s.actionSets.map { if (it.id == setId) result.updatedSet else it })
        }
        scheduleRender(result.document, immediate = true)
        val skipped = result.updatedSet.steps.count { it.status == com.example.engine.model.ActionStepStatus.SKIPPED_FALLBACK }
        showHud(if (skipped > 0) "Done · $skipped skipped" else "Applied ${set.name}")
    }

    fun runSingleActionStep(setId: String, stepId: String) {
        val doc = _uiState.value.document ?: return
        val set = _uiState.value.actionSets.firstOrNull { it.id == setId } ?: return
        pushHistory(doc)
        val result = ActionRunner.executeSingleStep(doc, set, stepId)
        syncDocInState(result.document, markDirty = true) { s ->
            s.copy(actionSets = s.actionSets.map { if (it.id == setId) result.updatedSet else it })
        }
        scheduleRender(result.document, immediate = true)
    }

    fun selectBrush(id: String) {
        _uiState.update { it.copy(activeBrushId = id) }
    }

    fun toggleMaskPaintMode() {
        _uiState.update { it.copy(maskPaintReveal = !it.maskPaintReveal) }
        showHud(if (_uiState.value.maskPaintReveal) "Mask: Reveal (White)" else "Mask: Hide (Black)")
    }

    /** Starts a real smooth brush/eraser/smudge stroke (or mask stroke when Mask mode is enabled). */
    fun beginBrushStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        lastStrokeNorm = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f)
        strokeUndoRecorded = false
        if (state.brushPaintMaskMode || state.selectionLayerSelected) {
            pushHistory(doc)
            strokeUndoRecorded = true
            paintMaskSegment(normX, normY, normX, normY)
            return
        }
        // Snapshot undo once per stroke before modifying pixels
        val targetDoc = ensurePaintableLayer(doc, state.selectedLayerId)
        pushHistory(doc)
        strokeUndoRecorded = true
        if (state.activeTool == CanvasTool.SMUDGE) {
            val layer = targetDoc.layers.firstOrNull { it.id == _uiState.value.selectedLayerId }
                ?: targetDoc.layers.lastOrNull { it.kind == LayerKind.RASTER }
            val bmp = layer?.bitmap?.takeIf { !it.isRecycled }
            smudgeSampleColor = if (bmp != null) {
                val px = (normX.coerceIn(0f, 1f) * (bmp.width - 1)).toInt()
                val py = (normY.coerceIn(0f, 1f) * (bmp.height - 1)).toInt()
                bmp.getPixel(px, py)
            } else Color.TRANSPARENT
        }
        paintLayerSegment(targetDoc, normX, normY, normX, normY, isFirstDab = true)
    }

    /** Continues the active stroke smoothly from the previous normalized point. */
    fun continueBrushStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val prev = lastStrokeNorm ?: (normX to normY)
        val cx = normX.coerceIn(0f, 1f)
        val cy = normY.coerceIn(0f, 1f)
        lastStrokeNorm = cx to cy

        if (state.brushPaintMaskMode || state.selectionLayerSelected) {
            paintMaskSegment(prev.first, prev.second, cx, cy)
            return
        }
        paintLayerSegment(doc, prev.first, prev.second, cx, cy, isFirstDab = false)
    }

    /** Finalizes the active stroke and triggers a crisp immediate composite refresh. */
    fun endBrushStroke() {
        lastStrokeNorm = null
        strokeUndoRecorded = false
        smudgeSampleColor = Color.TRANSPARENT
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    private fun ensurePaintableLayer(doc: KromaDocument, selectedId: String?): KromaDocument {
        val existing = doc.layers.firstOrNull { it.id == selectedId && it.kind == LayerKind.RASTER && !it.locked }
        if (existing != null) return doc
        val anyRaster = doc.layers.lastOrNull { it.kind == LayerKind.RASTER && !it.locked }
        if (anyRaster != null) {
            _uiState.update { it.copy(selectedLayerId = anyRaster.id) }
            return doc
        }
        val blankBmp = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val newLayer = LayerNode(
            name = "Layer Kuas",
            kind = LayerKind.RASTER,
            bitmap = blankBmp,
            blendMode = BlendMode.NORMAL,
            opacity = 1f
        )
        val nextDoc = doc.copy(layers = doc.layers + newLayer)
        syncDocInState(nextDoc, markDirty = true) { it.copy(selectedLayerId = newLayer.id) }
        return nextDoc
    }

    private fun paintLayerSegment(
        doc: KromaDocument,
        x0Norm: Float,
        y0Norm: Float,
        x1Norm: Float,
        y1Norm: Float,
        isFirstDab: Boolean
    ) {
        val state = _uiState.value
        val targetIdx = doc.layers.indexOfFirst { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
            .takeIf { it >= 0 }
            ?: doc.layers.indexOfLast { it.kind == LayerKind.RASTER }
        if (targetIdx < 0) return
        val layer = doc.layers[targetIdx]
        val existing = layer.bitmap
        val workBmp = if (existing != null && existing.isMutable && !existing.isRecycled && existing.config == Bitmap.Config.ARGB_8888) {
            if (isFirstDab) existing.copy(Bitmap.Config.ARGB_8888, true) else existing
        } else {
            val fresh = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            if (existing != null && !existing.isRecycled) {
                Canvas(fresh).drawBitmap(existing, null, android.graphics.Rect(0, 0, doc.width, doc.height), null)
            }
            fresh
        }

        val brushPreset = state.brushes.firstOrNull { it.id == state.activeBrushId }
        val hardness = brushPreset?.hardness ?: 0.85f
        val strokeWidth = (state.activeBrushSizePx * (workBmp.width / 320f)).coerceIn(2f, 260f)
        val alphaInt = (state.activeBrushOpacity.coerceIn(0.05f, 1f) * 255f).toInt().coerceIn(8, 255)
        val x0 = x0Norm * workBmp.width
        val y0 = y0Norm * workBmp.height
        val x1 = x1Norm * workBmp.width
        val y1 = y1Norm * workBmp.height

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            this.strokeWidth = strokeWidth
            style = if (isFirstDab && x0 == x1 && y0 == y1) Paint.Style.FILL else Paint.Style.STROKE
            when (state.activeTool) {
                CanvasTool.ERASER -> {
                    xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                    color = Color.TRANSPARENT
                }
                CanvasTool.SMUDGE -> {
                    val c = if (Color.alpha(smudgeSampleColor) > 8) smudgeSampleColor else state.activeBrushColor
                    color = Color.argb((alphaInt * 0.42f).toInt().coerceIn(10, 140), Color.red(c), Color.green(c), Color.blue(c))
                    maskFilter = android.graphics.BlurMaskFilter((strokeWidth * 0.45f).coerceAtLeast(2f), android.graphics.BlurMaskFilter.Blur.NORMAL)
                    if (layer.alphaLock) {
                        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
                    }
                }
                else -> {
                    color = Color.argb(
                        alphaInt,
                        Color.red(state.activeBrushColor),
                        Color.green(state.activeBrushColor),
                        Color.blue(state.activeBrushColor)
                    )
                    if (hardness < 0.85f) {
                        maskFilter = android.graphics.BlurMaskFilter(
                            (strokeWidth * 0.35f * (1f - hardness * 0.7f)).coerceAtLeast(1.5f),
                            android.graphics.BlurMaskFilter.Blur.NORMAL
                        )
                    }
                    if (layer.alphaLock) {
                        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP)
                    }
                }
            }
        }

        val canvas = Canvas(workBmp)
        if (paint.style == Paint.Style.FILL) {
            canvas.drawCircle(x1, y1, strokeWidth * 0.5f, paint)
        } else {
            canvas.drawLine(x0, y0, x1, y1, paint)
        }

        val updatedLayers = doc.layers.toMutableList()
        updatedLayers[targetIdx] = layer.copy(bitmap = workBmp)
        val updatedDoc = doc.copy(layers = updatedLayers)
        syncDocInState(updatedDoc, markDirty = true)
        scheduleRender(updatedDoc, immediate = false)
    }

    /** Paints a soft interpolated stroke onto the selected layer's mask bitmap. */
    fun paintMaskStroke(normX: Float, normY: Float) {
        paintMaskSegment(normX, normY, normX, normY)
    }

    private fun paintMaskSegment(x0Norm: Float, y0Norm: Float, x1Norm: Float, y1Norm: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val targetId = state.selectedLayerId ?: doc.layers.lastOrNull()?.id ?: return
        val brush = state.brushes.firstOrNull { it.id == state.activeBrushId } ?: state.brushes.first()
        val reveal = state.maskPaintReveal

        val layerIdx = doc.layers.indexOfFirst { it.id == targetId }
        if (layerIdx < 0) return
        val layer = doc.layers[layerIdx]
        val existingMask = layer.mask?.bitmap
        val maskBmp = if (existingMask != null && existingMask.isMutable && !existingMask.isRecycled) {
            existingMask
        } else {
            val fresh = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(fresh)
            if (existingMask != null && !existingMask.isRecycled) {
                c.drawBitmap(existingMask, 0f, 0f, null)
            } else {
                c.drawColor(Color.WHITE)
            }
            fresh
        }

        val strokeW = (state.activeBrushSizePx * (maskBmp.width / 320f)).coerceIn(4f, 220f)
        val shade = if (reveal) 255 else 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb((state.activeBrushOpacity * 160f).toInt().coerceIn(20, 220), shade, shade, shade)
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = strokeW
            maskFilter = if (brush.hardness < 0.85f) {
                android.graphics.BlurMaskFilter((strokeW * 0.3f * (1f - brush.hardness * 0.7f)).coerceAtLeast(2f), android.graphics.BlurMaskFilter.Blur.NORMAL)
            } else null
        }
        val c = Canvas(maskBmp)
        c.drawLine(x0Norm * maskBmp.width, y0Norm * maskBmp.height, x1Norm * maskBmp.width, y1Norm * maskBmp.height, paint)

        val updatedLayers = doc.layers.toMutableList()
        updatedLayers[layerIdx] = layer.copy(mask = (layer.mask ?: LayerMask(enabled = true)).copy(enabled = true, bitmap = maskBmp))
        val updatedDoc = doc.copy(layers = updatedLayers)
        syncDocInState(updatedDoc, markDirty = true)
        scheduleRender(updatedDoc, immediate = false)
    }

    /** Single-tap Text Tool: opens live editable TextBoxState right at the tapped coordinate. */
    fun openTextEditorAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        // Re-edit existing native text layer if user taps directly over it
        val hitExisting = doc.layers.lastOrNull { layer ->
            val ts = layer.textState ?: return@lastOrNull false
            val halfW = (ts.boxWidthNorm * 0.55f).coerceAtLeast(0.14f)
            val dx = kotlin.math.abs(normX - ts.centerNormX)
            val dy = kotlin.math.abs(normY - ts.centerNormY)
            dx <= halfW && dy <= 0.14f
        }
        val initial = hitExisting?.textState?.copy(
            editingLayerId = hitExisting.id,
            activeTab = TextPanelTab.TEXT
        ) ?: TextBoxState(
            editingLayerId = null,
            text = "",
            centerNormX = normX.coerceIn(0.12f, 0.88f),
            centerNormY = normY.coerceIn(0.12f, 0.88f),
            textColor = state.activeBrushColor,
            activeTab = TextPanelTab.TEXT
        )
        _uiState.update {
            it.copy(
                activeTextEditor = initial,
                drawerExpanded = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                activeInspector = ActiveInspector.NONE
            )
        }
    }

    fun updateTextEditor(transform: (TextBoxState) -> TextBoxState) {
        _uiState.update { s ->
            val cur = s.activeTextEditor ?: return@update s
            s.copy(activeTextEditor = transform(cur))
        }
    }

    fun cancelTextEditor() {
        _uiState.update { it.copy(activeTextEditor = null) }
    }

    fun moveEditingTextLayerOrder(delta: Int) {
        val editingId = _uiState.value.activeTextEditor?.editingLayerId ?: return
        moveLayerOrder(editingId, delta)
    }

    fun commitTextEditor() {
        val state = _uiState.value
        val editor = state.activeTextEditor ?: return
        val doc = state.document ?: return
        if (editor.text.isBlank()) {
            _uiState.update { it.copy(activeTextEditor = null) }
            showHud("Teks kosong dibatalkan")
            return
        }
        viewModelScope.launch {
            val rendered = withContext(Dispatchers.Default) {
                TextRenderer.renderLayerBitmap(doc.width, doc.height, editor)
            }
            val cleanName = editor.text.lineSequence().firstOrNull()?.trim()?.take(20).orEmpty().ifBlank { "Teks" }
            val existingId = editor.editingLayerId
            if (existingId != null && doc.layers.any { it.id == existingId }) {
                val updatedState = editor.copy(editingLayerId = existingId)
                mutateDocument(recordUndo = true, immediate = true) { d ->
                    d.copy(layers = d.layers.map { l ->
                        if (l.id == existingId) l.copy(name = cleanName, bitmap = rendered, textState = updatedState) else l
                    })
                }
                _uiState.update { it.copy(activeTextEditor = null, selectedLayerId = existingId) }
                showHud("Teks diperbarui")
            } else {
                val newId = java.util.UUID.randomUUID().toString()
                val newLayer = LayerNode(
                    id = newId,
                    name = cleanName,
                    kind = LayerKind.TYPE_LAYER,
                    bitmap = rendered,
                    textState = editor.copy(editingLayerId = newId),
                    blendMode = BlendMode.NORMAL,
                    opacity = 1f
                )
                val selectedId = state.selectedLayerId
                mutateDocument(recordUndo = true, immediate = true) { d ->
                    val idx = d.layers.indexOfFirst { it.id == selectedId }
                    val next = d.layers.toMutableList()
                    if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                    d.copy(layers = next)
                }
                _uiState.update { it.copy(activeTextEditor = null, selectedLayerId = newId) }
                showHud("Teks ditambahkan")
            }
        }
    }

    fun toggleCompareSplit() {
        _uiState.update { it.copy(compareSplitEnabled = !it.compareSplitEnabled, diffHeatmapEnabled = false) }
    }

    fun updateCompareSplit(fraction: Float) {
        _uiState.update { it.copy(compareSplitFraction = fraction.coerceIn(0.05f, 0.95f)) }
    }

    fun toggleDiffHeatmap() {
        val next = !_uiState.value.diffHeatmapEnabled
        _uiState.update { it.copy(diffHeatmapEnabled = next, compareSplitEnabled = false) }
        if (next) runPixelDiffValidation()
    }

    fun toggleFallbackWireframe() {
        val next = !_uiState.value.showFallbackWireframe
        _uiState.update { it.copy(showFallbackWireframe = next) }
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun runPixelDiffValidation() {
        val state = _uiState.value
        val doc = state.document ?: return
        val rendered = state.renderedPreview ?: return
        val ref = doc.referenceComposite ?: return
        viewModelScope.launch {
            val metrics = withContext(Dispatchers.Default) {
                DiffValidator.compare(rendered, ref, doc.sourceFormat)
            }
            _uiState.update { it.copy(diffMetrics = metrics) }
            showHud(String.format("Diff · PSNR %.1f dB · ΔE %.2f", metrics.psnrDb, metrics.meanDeltaE))
        }
    }

    fun updateLoupe(loupe: LoupeState) {
        _uiState.update { it.copy(loupe = loupe) }
    }

    fun toggleShowRetouchMask() {
        _uiState.update { it.copy(showRetouchMaskOverlay = !it.showRetouchMaskOverlay) }
    }

    fun toggleCloneSourceLock() {
        _uiState.update { it.copy(cloneSourceLocked = !it.cloneSourceLocked, cloneSettingSource = false) }
        showHud(if (_uiState.value.cloneSourceLocked) "Source reticle locked" else "Source reticle unlocked")
    }

    fun startPickingCloneSource() {
        _uiState.update { it.copy(cloneSettingSource = true, cloneSourceLocked = false) }
        showHud("Tap canvas to set Clone source")
    }

    fun setCloneSource(normX: Float, normY: Float) {
        _uiState.update {
            it.copy(
                cloneSourceNorm = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f),
                cloneSettingSource = false,
                cloneSourceLocked = true
            )
        }
        showHud("Clone source locked")
    }

    fun appendRemoveStrokePoint(normX: Float, normY: Float) {
        _uiState.update { s ->
            val pt = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f)
            s.copy(removeMaskPoints = (s.removeMaskPoints + pt).takeLast(320))
        }
    }

    fun clearRemoveMask() {
        _uiState.update { it.copy(removeMaskPoints = emptyList()) }
        showHud("Remove mask cleared")
    }

    fun applyRemoveStroke() {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.removeMaskPoints.isEmpty()) {
            showHud("Paint area to remove first")
            return
        }
        val targetIdx = doc.layers.indexOfFirst { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
            .takeIf { it >= 0 } ?: doc.layers.indexOfFirst { it.kind == LayerKind.RASTER }
        if (targetIdx < 0) return
        val targetLayer = doc.layers[targetIdx]
        val srcBmp = targetLayer.bitmap ?: return

        viewModelScope.launch {
            pushHistory(doc)
            val updatedBmp = withContext(Dispatchers.Default) {
                com.example.engine.retouch.PatchRemoveEngine.removeMaskedRegion(
                    source = srcBmp,
                    maskPointsNorm = state.removeMaskPoints,
                    brushRadiusNorm = state.removeBrushRadiusNorm,
                    featherPx = 5
                )
            }
            val nextLayers = doc.layers.toMutableList()
            nextLayers[targetIdx] = targetLayer.copy(bitmap = updatedBmp)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { it.copy(removeMaskPoints = emptyList()) }
            scheduleRender(nextDoc, immediate = true)
            showHud("Area removed")
        }
    }

    fun paintCloneStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.cloneSettingSource) {
            setCloneSource(normX, normY)
            return
        }
        val targetIdx = doc.layers.indexOfFirst { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
            .takeIf { it >= 0 } ?: doc.layers.indexOfFirst { it.kind == LayerKind.RASTER }
        if (targetIdx < 0) return
        val targetLayer = doc.layers[targetIdx]
        val srcBmp = targetLayer.bitmap ?: return
        val updated = com.example.engine.retouch.PatchRemoveEngine.cloneStampDab(
            target = srcBmp,
            srcNormX = state.cloneSourceNorm.first,
            srcNormY = state.cloneSourceNorm.second,
            dstNormX = normX,
            dstNormY = normY,
            radiusNorm = state.removeBrushRadiusNorm
        )
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRender(nextDoc, immediate = false)
    }

    fun adjustSelectionTolerance(delta: Int) {
        _uiState.update { it.copy(selectionTolerance = (it.selectionTolerance + delta).coerceIn(4, 128)) }
    }

    fun updateZoomReadout(zoom: Float) {
        _uiState.update { it.copy(zoomReadout = zoom) }
    }

    /** Opens a photo from the Photo Picker as a brand-new project directly in the editor. */
    fun importPhotoAsNewProject(context: Context, uri: Uri) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()
            } ?: run {
                showHud("Gagal membuka gambar")
                return@launch
            }
            val bounded = if (maxOf(bmp.width, bmp.height) > 1200) {
                val sc = 1200f / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * sc).toInt(), (bmp.height * sc).toInt(), true)
            } else bmp
            val rawName = queryDisplayName(context, uri) ?: "untitled.jpg"
            val doc = KromaDocument(
                id = java.util.UUID.randomUUID().toString(),
                name = rawName.take(32).ifBlank { "untitled.jpg" },
                width = bounded.width,
                height = bounded.height,
                sourceFormat = "Photo",
                layers = listOf(
                    LayerNode(
                        name = "Foto Utama",
                        kind = LayerKind.RASTER,
                        bitmap = bounded,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    )
                ),
                referenceComposite = bounded.copy(Bitmap.Config.ARGB_8888, false)
            )
            activateDocument(doc, markDirty = true, resetHistory = true)
            showHud("Gambar dimuat")
        }
    }

    /** Routes any real Photoshop file imported via Android Storage Access Framework (zero storage permissions). */
    fun importDocumentUri(context: Context, uri: Uri, openAsNewProject: Boolean = false) {
        viewModelScope.launch {
            val name = queryDisplayName(context, uri) ?: "Imported_Asset"
            val ext = name.substringAfterLast('.', "").lowercase()
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                showHud("Could not read $name")
                return@launch
            }
            when (ext) {
                "psd", "psb" -> {
                    PsdParser.parse(name, bytes).onSuccess { parsed ->
                        activateDocument(parsed, markDirty = false, resetHistory = true)
                        showHud("Parsed ${parsed.sourceFormat} · ${parsed.layers.size} layers")
                    }.onFailure { err ->
                        showHud("PSD parse error: ${err.message}")
                    }
                }
                "atn" -> {
                    AtnParser.parseAll(name, bytes).onSuccess { sets ->
                        _uiState.update {
                            it.copy(
                                actionSets = sets + it.actionSets,
                                activeActionSetId = sets.first().id,
                                activeTab = DrawerTab.ACTIONS,
                                activeInspector = ActiveInspector.ACTION,
                                drawerExpanded = true,
                                toolPopoverOpen = false
                            )
                        }
                        val totalSteps = sets.sumOf { it.steps.size }
                        showHud("Impor .atn · ${sets.size} action ($totalSteps langkah)")
                    }.onFailure { showHud("ATN error: ${it.message}") }
                }
                "asl" -> {
                    AslParser.parseLibrary(name, bytes).onSuccess { styles ->
                        val first = styles.first()
                        updateSelectedStyle(recordUndo = true) { first.spec }
                        _uiState.update {
                            it.copy(
                                importedStyles = styles + it.importedStyles,
                                activeTab = DrawerTab.STYLES,
                                activeInspector = ActiveInspector.STYLE,
                                drawerExpanded = true,
                                toolPopoverOpen = false
                            )
                        }
                        showHud("Impor .asl · ${styles.size} gaya")
                    }.onFailure { showHud("ASL error: ${it.message}") }
                }
                "abr" -> {
                    AbrParser.parse(name, bytes).onSuccess { tips ->
                        _uiState.update {
                            it.copy(
                                brushes = tips + it.brushes,
                                activeBrushId = tips.firstOrNull()?.id ?: it.activeBrushId,
                                activeTab = DrawerTab.ASSETS,
                                drawerExpanded = true
                            )
                        }
                        showHud("Imported .abr · ${tips.size} tips")
                    }.onFailure { showHud("ABR error: ${it.message}") }
                }
                "grd" -> {
                    GrdParser.parse(name, bytes).onSuccess { grads ->
                        _uiState.update {
                            it.copy(gradients = grads + it.gradients, activeTab = DrawerTab.ASSETS, drawerExpanded = true)
                        }
                        showHud("Imported .grd · ${grads.size} ramps")
                    }.onFailure { showHud("GRD error: ${it.message}") }
                }
                "pat" -> {
                    PatParser.parse(name, bytes).onSuccess { pats ->
                        _uiState.update {
                            it.copy(patterns = pats + it.patterns, activeTab = DrawerTab.ASSETS, drawerExpanded = true)
                        }
                        showHud("Imported .pat · ${pats.size} tiles")
                    }.onFailure { showHud("PAT error: ${it.message}") }
                }
                "cube" -> {
                    CubeLutParser.parse(name, bytes).onSuccess { lut ->
                        _uiState.update { it.copy(luts = listOf(lut) + it.luts) }
                        updateActiveAdjustment(recordUndo = true) { it.copy(lutId = lut.id, lutIntensity = 0.78f) }
                        showHud("Applied 3D LUT · ${lut.size}³")
                    }.onFailure { showHud("LUT error: ${it.message}") }
                }
                else -> {
                    if (openAsNewProject) importPhotoAsNewProject(context, uri)
                    else importPhotoUriAsLayer(context, uri, name)
                }
            }
        }
    }

    /** Zero-permission Android Photo Picker layer import with automatic Touch Placement Mode. */
    fun importPhotoUriAsLayer(context: Context, uri: Uri, forcedName: String? = null) {
        viewModelScope.launch {
            val state = _uiState.value
            val currentDoc = state.document ?: return@launch
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()
            } ?: run {
                showHud("Gagal membuka gambar")
                return@launch
            }
            val bounded = if (maxOf(bmp.width, bmp.height) > 1200) {
                val sc = 1200f / maxOf(bmp.width, bmp.height)
                Bitmap.createScaledBitmap(bmp, (bmp.width * sc).toInt(), (bmp.height * sc).toInt(), true)
            } else bmp

            val layerName = forcedName ?: queryDisplayName(context, uri) ?: "Imported_Plate.png"
            val newLayer = LayerNode(
                name = layerName.take(28),
                kind = LayerKind.RASTER,
                bitmap = Bitmap.createBitmap(currentDoc.width, currentDoc.height, Bitmap.Config.ARGB_8888),
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            val selectedId = state.selectedLayerId
            mutateDocument(recordUndo = true, immediate = true) { doc ->
                val idx = doc.layers.indexOfFirst { it.id == selectedId }
                val next = doc.layers.toMutableList()
                if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                doc.copy(layers = next)
            }
            _uiState.update {
                it.copy(
                    selectedLayerId = newLayer.id,
                    activeTab = DrawerTab.LAYERS,
                    drawerExpanded = true,
                    placementState = PlacementState(
                        layerId = newLayer.id,
                        bitmap = bounded,
                        txNorm = 0f,
                        tyNorm = 0f,
                        scale = 0.82f,
                        rotationDeg = 0f
                    )
                )
            }
            showHud("Geser / cubit / putar · tekan Selesai")
        }
    }

    fun updatePlacement(txNorm: Float, tyNorm: Float, scale: Float, rotationDeg: Float) {
        _uiState.update { s ->
            val pl = s.placementState ?: return@update s
            s.copy(
                placementState = pl.copy(
                    txNorm = txNorm.coerceIn(-0.8f, 0.8f),
                    tyNorm = tyNorm.coerceIn(-0.8f, 0.8f),
                    scale = scale.coerceIn(0.15f, 6.0f),
                    rotationDeg = rotationDeg
                )
            )
        }
    }

    fun cancelPlacement() {
        val state = _uiState.value
        val pl = state.placementState ?: return
        val doc = state.document
        if (doc != null) {
            val nextLayers = doc.layers.filterNot { it.id == pl.layerId }
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(
                    placementState = null,
                    selectedLayerId = nextLayers.lastOrNull()?.id
                )
            }
            scheduleRender(nextDoc, immediate = true)
        } else {
            _uiState.update { it.copy(placementState = null) }
        }
        showHud("Penempatan dibatalkan")
    }

    fun commitPlacement() {
        val state = _uiState.value
        val pl = state.placementState ?: return
        val doc = state.document ?: return
        viewModelScope.launch {
            val baked = withContext(Dispatchers.Default) {
                val out = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                val src = pl.bitmap
                if (!src.isRecycled && src.width > 0 && src.height > 0) {
                    val imgAspect = src.width.toFloat() / src.height.toFloat().coerceAtLeast(1f)
                    val baseW = minOf(doc.width.toFloat(), doc.height.toFloat() * imgAspect)
                    val baseH = baseW / imgAspect
                    val uniformScale = (baseW / src.width.toFloat()) * pl.scale
                    val cx = doc.width * 0.5f + pl.txNorm * doc.width
                    val cy = doc.height * 0.5f + pl.tyNorm * doc.height

                    val matrix = android.graphics.Matrix().apply {
                        postTranslate(-src.width * 0.5f, -src.height * 0.5f)
                        postScale(uniformScale, uniformScale)
                        postRotate(pl.rotationDeg)
                        postTranslate(cx, cy)
                    }
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    canvas.drawBitmap(src, matrix, paint)
                }
                out
            }
            val nextLayers = doc.layers.map { l ->
                if (l.id == pl.layerId) l.copy(bitmap = baked) else l
            }
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(placementState = null, selectedLayerId = pl.layerId)
            }
            scheduleRender(nextDoc, immediate = true)
            showHud("Gambar ditempatkan")
        }
    }

    fun exportToUri(context: Context, uri: Uri, format: ExportFormat, targetDocId: String? = null) {
        viewModelScope.launch {
            val state = _uiState.value
            val doc = if (targetDocId != null) {
                state.openDocuments.firstOrNull { it.id == targetDocId } ?: state.document
            } else {
                state.document
            } ?: return@launch
            val lutMap = state.luts.associateBy { it.id }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val full = CompositorEngine.composite(doc, lutMap, maxDim = 1440, showFallbackWireframe = false)
                    val saved = context.contentResolver.openOutputStream(uri)?.use { out ->
                        when (format) {
                            ExportFormat.PNG -> PsdExporter.writePng(full, out)
                            ExportFormat.JPG -> PsdExporter.writeJpg(full, out)
                            ExportFormat.PSD -> {
                                PsdExporter.writeBasicPsdV1(full, out)
                                true
                            }
                        }
                    } ?: false
                    full.recycle()
                    saved
                }.getOrDefault(false)
            }
            if (ok) {
                _uiState.update { s -> s.copy(dirtyFlags = s.dirtyFlags + (doc.id to false)) }
            }
            showHud(if (ok) "Tersimpan sebagai ${format.label}" else "Gagal menyimpan")
        }
    }

    fun showHud(message: String) {
        hudJob?.cancel()
        _uiState.update { it.copy(hudMessage = message) }
        hudJob = viewModelScope.launch {
            delay(2200L)
            _uiState.update { it.copy(hudMessage = null) }
        }
    }

    fun installFontUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FontRepository.importFontFromUri(context, uri)
            }
            result.onSuccess { rec ->
                _uiState.update { s ->
                    val nextFonts = listOf(rec) + s.customFonts.filterNot { it.id == rec.id }
                    val nextEditor = s.activeTextEditor?.copy(
                        customFontId = rec.id,
                        customFontName = rec.name
                    )
                    s.copy(customFonts = nextFonts, activeTextEditor = nextEditor)
                }
                showHud("Fon dipasang: ${rec.name}")
            }.onFailure { err ->
                showHud(err.message ?: "Gagal memasang fon")
            }
        }
    }

    fun deleteCustomFont(context: Context, record: CustomFontRecord) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                FontRepository.deleteFont(context, record.id)
            }
            _uiState.update { s ->
                val nextEditor = s.activeTextEditor?.let { ed ->
                    if (ed.customFontId == record.id) {
                        ed.copy(customFontId = null, customFontName = null)
                    } else {
                        ed
                    }
                }
                s.copy(customFonts = updated, activeTextEditor = nextEditor)
            }
            showHud("Fon dihapus: ${record.name}")
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
