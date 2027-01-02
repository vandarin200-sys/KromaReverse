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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.example.engine.brush.BrushEngine
import com.example.engine.brush.EraserEngine
import com.example.engine.brush.BrushStabilizer
import com.example.engine.brush.BrushStabilizerConfig
import com.example.engine.core.AdaptiveResourceManager
import com.example.engine.core.BitmapByteLruCache
import com.example.engine.core.BufferPool
import com.example.engine.core.PerformanceMonitor
import com.example.engine.core.PerformanceSnapshot
import com.example.engine.core.TempStorageCleaner
import com.example.ui.components.configureBrushPreviewCacheBytes
import com.example.ui.components.trimBrushPreviewCache
import com.example.engine.data.ActionStyleLibraryRepository
import com.example.engine.data.CustomFontRecord
import com.example.engine.data.FinderFamily
import com.example.engine.data.FinderMatch
import com.example.engine.data.FontFinderMatcher
import com.example.engine.data.FontFinderRepository
import com.example.engine.data.FontRepository
import com.example.engine.data.GoogleFontResult
import com.example.engine.data.OpenFontMatch
import com.example.engine.data.OpenFontRepository
import com.example.engine.data.OpenFontResult
import com.example.engine.data.ProjectGroup
import com.example.engine.data.ProjectRecord
import com.example.engine.data.ProjectRepository
import com.example.engine.data.SamplePlate
import com.example.engine.data.StudioPresets
import com.example.engine.data.TextManagementRepository
import com.example.engine.text.ScriptQueueFilter
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextScriptEngine
import com.example.engine.text.TextScriptLine
import com.example.engine.text.TextScriptPage
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextScriptSettings
import com.example.engine.text.TextStyleFolder
import com.example.engine.text.TextStylePreset
import com.example.engine.core.NativeRustCore
import com.example.engine.export.ExportFormat
import com.example.engine.export.GifEncoder
import com.example.engine.export.PsdExporter
import com.example.engine.filter.StudioFilterCategory
import com.example.engine.filter.StudioFilterEngine
import com.example.engine.filter.StudioFilterKind
import com.example.engine.filter.StudioFilterParams
import com.example.engine.filter.StudioFilterUiState
import com.example.engine.comic.BubbleTailDir
import com.example.engine.comic.ComicAndVectorEngine
import com.example.engine.comic.ComicPanelPreset
import com.example.engine.comic.ComicSheetTab
import com.example.engine.comic.SpeechBubbleStyle
import com.example.engine.comic.VectorPathState
import com.example.engine.retouch.DownloadableAiModel
import com.example.engine.retouch.LocalAiModelInfo
import com.example.engine.retouch.LocalAiModelKind
import com.example.engine.retouch.ModelDownloadState
import com.example.engine.retouch.OnnxLamaEngine
import com.example.engine.retouch.PatchRemoveEngine
import com.example.engine.retouch.PerspectiveTransformEngine
import com.example.engine.retouch.QuadCornersNorm
import com.example.engine.retouch.QuadTransformMode
import com.example.engine.retouch.QuadTransformState
import com.example.engine.retouch.FreeTransformGeometry
import com.example.engine.retouch.FreeTransformRenderer
import com.example.engine.retouch.FreeTransformSession
import com.example.engine.retouch.RemoveAlgorithmMode
import com.example.engine.retouch.RemovePreviewState
import com.example.engine.retouch.RemoveProcessingState
import com.example.engine.retouch.RemoveToolSettings
import com.example.engine.retouch.RetouchQualityPreset
import com.example.engine.retouch.SpongeMode
import com.example.engine.retouch.ToneRange
import com.example.engine.retouch.ToneRetouchEngine
import com.example.engine.retouch.ToneRetouchMode
import java.util.concurrent.atomic.AtomicBoolean
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionPlaybackReport
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActiveInspector
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.CanvasAppearanceSettings
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CanvasTool
import com.example.engine.model.CanvasViewportTransform
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurveChannel
import com.example.engine.model.CurvePoint
import com.example.engine.model.DrawerTab
import com.example.engine.model.DrawingRulerState
import com.example.engine.model.DrawingRulerType
import com.example.engine.model.FallbackNotice
import com.example.engine.model.RulerGeometry
import com.example.engine.model.RulerGuidePreset
import com.example.engine.model.SymmetryRulerType
import com.example.engine.model.GradientPreset
import com.example.engine.model.HistoryEntry
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.TextHitTest
import com.example.engine.model.LayerMask
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.LibraryFilterTab
import com.example.engine.model.LibrarySortMode
import com.example.engine.model.LibrarySourceCategory
import com.example.engine.model.LoupeState
import com.example.engine.model.Lut3D
import com.example.engine.model.PatternPreset
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.PixelDiffMetrics
import com.example.engine.model.SelectionShape
import com.example.engine.model.ShapeDrawMode
import com.example.engine.model.ShapePaths
import com.example.engine.model.StudioQuickAction
import com.example.engine.model.StylePatternItem
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextPanelTab
import com.example.engine.model.TextTransformMatrix
import com.example.engine.model.ToolVisibilityConfig
import com.example.engine.model.ToolbarBar
import com.example.engine.model.ToolbarEntry
import com.example.engine.model.ZoomAction
import com.example.engine.model.ZoomCommandEvent
import com.example.engine.retouch.FloodFillEngine
import com.example.engine.retouch.ImageImportPreset
import com.example.engine.retouch.ImageDecoderService
import com.example.engine.retouch.ImageImportProcessor
import com.example.engine.retouch.SelectionEngine
import com.example.ui.components.CropEdge
import com.example.ui.components.CropFrameState
import com.example.engine.parser.AbrParser
import com.example.engine.parser.AbrWriter
import com.example.engine.parser.AslParser
import com.example.engine.parser.AtnAslWriter
import com.example.engine.parser.AtnParser
import com.example.engine.parser.CubeLutParser
import com.example.engine.parser.GrdParser
import com.example.engine.parser.PatParser
import com.example.engine.parser.PsdParser
import com.example.engine.shader.ActionRunner
import com.example.engine.shader.CompositorEngine
import com.example.engine.shader.DiffValidator
import com.example.engine.shader.LayerStyleRenderer
import com.example.engine.shader.TextRenderer
import java.util.UUID
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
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

/** Font FindeR lookup state of one missing font. */
data class MissingFontLookup(
    val searching: Boolean = false,
    val installing: Boolean = false,
    val match: FinderMatch? = null,
    val openMatch: OpenFontMatch? = null,
    val message: String? = null
) {
    /** Name of the provider's font that can be installed, or null when nothing matched. */
    val candidateName: String? get() = match?.font?.name ?: openMatch?.displayName
    val exact: Boolean get() = match?.exact ?: (openMatch?.exact == true)
    val hasInstall: Boolean get() = match != null || openMatch != null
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
    val projectGroups: List<ProjectGroup> = emptyList(),
    val activeGroupId: String? = null,
    val groupGalleryOpen: Boolean = false,
    val openDocuments: List<KromaDocument> = emptyList(),
    val activeDocId: String? = null,
    val dirtyFlags: Map<String, Boolean> = emptyMap(),
    val residencyTiers: Map<String, DocResidencyTier> = emptyMap(),
    val cacheStatuses: Map<String, DocCacheStatus> = emptyMap(),
    val document: KromaDocument? = null,
    val renderedPreview: Bitmap? = null,
    val previewExcludedLayerIds: Set<String> = emptySet(),
    val beforePreview: Bitmap? = null,
    val histogram: FloatArray = FloatArray(48),
    val selectedLayerId: String? = null,
    val activeTool: CanvasTool = CanvasTool.PAN,
    val groupPrimaryTools: Map<CanvasTool, CanvasTool> = emptyMap(),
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
    val activeBrushId: String = "b_digital_pen",
    val maskPaintReveal: Boolean = false, // false = erase/hide mask (black), true = reveal (white)
    val gradients: List<GradientPreset> = StudioPresets.builtInGradients(),
    val patterns: List<PatternPreset> = StudioPresets.builtInPatterns(),
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isRendering: Boolean = false,
    val isReturningHome: Boolean = false,
    val lastRenderMs: Long = 0L,
    val hudMessage: String? = null,
    val loupe: LoupeState = LoupeState(),
    // Retouch & Remove contextual ergonomic state
    val removeMaskPoints: List<Pair<Float, Float>> = emptyList(),
    val removeBrushRadiusNorm: Float = 0.048f,
    val showRetouchMaskOverlay: Boolean = true,
    val removeToolSettings: RemoveToolSettings = RemoveToolSettings(),
    val removeProcessing: RemoveProcessingState = RemoveProcessingState(),
    val removePreview: RemovePreviewState? = null,
    val retouchSettingsOpen: Boolean = false,
    val localAiModels: List<LocalAiModelInfo> = emptyList(),
    val activeOnnxModelId: String? = null,
    val modelDownloadState: ModelDownloadState = ModelDownloadState(),
    val cloneSourceNorm: Pair<Float, Float> = 0.35f to 0.35f,
    val cloneSourceLocked: Boolean = false,
    val cloneSettingSource: Boolean = false,
    val toneRange: ToneRange = ToneRange.MIDTONES,
    val spongeMode: SpongeMode = SpongeMode.SATURATE,
    val selectionTolerance: Int = 32,
    val shapeDrawMode: ShapeDrawMode = ShapeDrawMode.RECT,
    val shapeFilled: Boolean = true,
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
    val jitterColorPickerOpen: Boolean = false,
    val brushPickerOpen: Boolean = false,
    val brushSearchQuery: String = "",
    val brushScatter: Float = 0f,
    val brushPaintMaskMode: Boolean = false,
    // Single-row BottomToolBar + 2-column ToolGridPopover & inspector state
    val toolPopoverOpen: Boolean = false,
    val activeInspector: ActiveInspector = ActiveInspector.NONE,
    // Interactive free-transform placement mode after camera/gallery layer import
    val placementState: PlacementState? = null,
    // Interactive live "Teks" tool overlay & bottom panel (ibisPaint single-tap flow)
    val activeTextEditor: TextBoxState? = null,
    // Post-commit interactive rotate/resize/move state for the currently selected TYPE_LAYER
    val activeTextTransform: TextBoxState? = null,
    val transformingTextLayerId: String? = null,
    // True when user taps outside the active text rectangle to detach/hide it while staying on the text layer
    val textSelectionDetached: Boolean = false,
    // Anchors the floating "Tambah Teks" tooltip pill after tapping empty canvas in Text tool
    val pendingAddTextNorm: Pair<Float, Float>? = null,
    // Remembered active font applied automatically when creating new text layers
    val lastUsedFontOption: com.example.engine.model.TextFontOption = com.example.engine.model.TextFontOption.SANS_BOLD,
    val lastUsedCustomFontId: String? = null,
    val lastUsedCustomFontName: String? = null,
    val lastUsedFontWeight: Int = 700,
    val lastUsedBold: Boolean = false,
    val lastUsedItalic: Boolean = false,
    val customFonts: List<CustomFontRecord> = emptyList(),
    // Live Google Fonts catalog search & download state
    val googleFontResults: List<GoogleFontResult> = emptyList(),
    val googleFontSearching: Boolean = false,
    val googleFontInstallingFamily: String? = null,
    val googleFontError: String? = null,
    val fontFinderResults: List<FinderFamily> = emptyList(),
    val fontFinderSearching: Boolean = false,
    val fontFinderInstallingId: Long? = null,
    val fontFinderError: String? = null,
    // Live search across open-license providers (Fontsource, Jinero, Google Fonts)
    val openFontResults: List<OpenFontResult> = emptyList(),
    val openFontSearching: Boolean = false,
    val openFontInstallingKey: String? = null,
    val openFontError: String? = null,
    val missingFontLookups: Map<String, MissingFontLookup> = emptyMap(),
    // Advanced Canvas appearance, zoom commands & rulers/guides
    val canvasAppearance: CanvasAppearanceSettings = CanvasAppearanceSettings(),
    val zoomCommand: ZoomCommandEvent? = null,
    val showCanvasSettingsSheet: Boolean = false,
    val showAppSettingsSheet: Boolean = false,
    val rulerPopoverOpen: Boolean = false,
    val drawingRuler: DrawingRulerState = DrawingRulerState(),
    val cropFrame: CropFrameState = CropFrameState(),
    // Advanced Layer management, multi-select, clipboard & search
    val selectedLayerIds: Set<String> = emptySet(),
    val layerClipboard: List<LayerNode>? = null,
    // Salinan piksel untuk tombol Salin / Tempel di toolbar atas
    val selectionClipboard: Bitmap? = null,
    val selectionClipboardOffset: Pair<Int, Int>? = null,
    val layerSearchQuery: String = "",
    // Selection & editing dynamics
    val selectionState: CanvasSelection? = null,
    val secondaryColor: Int = Color.WHITE,
    val brushHardness: Float = 1.0f,
    val brushFlow: Float = 1.0f,
    val brushSpacing: Float = 0.15f,
    // History panel & numeric transform / crop dialogs
    val historyEntries: List<HistoryEntry> = listOf(HistoryEntry(label = "Dokumen dibuka")),
    val historyIndex: Int = 0,
    val showHistorySheet: Boolean = false,
    val showTransformDialog: Boolean = false,
    // Advanced Actions Studio & Recording Engine
    val isRecordingAction: Boolean = false,
    val recordingActionId: String? = null,
    val selectedActionStepId: String? = null,
    val actionPlaybackReport: ActionPlaybackReport? = null,
    val activePlaybackStepLabel: String? = null,
    val actionSearchQuery: String = "",
    val actionFilterTab: LibraryFilterTab = LibraryFilterTab.ALL,
    // Advanced Layer Styles Studio & Pattern Library
    val stylePatterns: List<StylePatternItem> = ActionStyleLibraryRepository.defaultPatterns(),
    val styleSearchQuery: String = "",
    val styleFilterTab: LibraryFilterTab = LibraryFilterTab.ALL,
    val styleSortMode: LibrarySortMode = LibrarySortMode.NEWEST,
    // Offline Studio Filters live preview state
    val studioFilter: StudioFilterUiState = StudioFilterUiState(),
    // Interactive 4-corner Free Distort / Perspective / Skew transform state
    val quadTransform: QuadTransformState = QuadTransformState(),
    val quadTransformPreviewBitmap: Bitmap? = null,
    val freeTransform: FreeTransformSession? = null,
    // Phase 5: Comic panel divider, speech bubbles & interactive Bezier vector path
    val showComicSheet: Boolean = false,
    val comicSheetTab: ComicSheetTab = ComicSheetTab.PANELS,
    val vectorPath: VectorPathState = VectorPathState(),
    // Customizable Tools Visibility (persisted locally via SharedPreferences)
    val toolVisibility: ToolVisibilityConfig = ToolVisibilityConfig.DEFAULT,
    // Phase 6: Brush Stabilizer (smoothing, lazy string, force fade)
    val brushStabilizer: BrushStabilizerConfig = BrushStabilizerConfig(),
    // Phase 7: Workflow overlays (Navigator Mini-Map, Reference Window, Timelapse)
    val showNavigatorMiniMap: Boolean = false,
    val showReferenceWindow: Boolean = false,
    val referenceBitmap: Bitmap? = null,
    val showTimelapseSheet: Boolean = false,
    val timelapseFrames: List<Bitmap> = emptyList(),
    // TypeR-inspired Text Management System (Full Text, Prefix, Script, Queue, Styles, Settings)
    val textManagement: TextManagementState = TextManagementRepository.defaultState()
)

class KromaViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(KromaUiState())
    val uiState: StateFlow<KromaUiState> = _uiState.asStateFlow()

    private val adaptiveBudget = AdaptiveResourceManager.resolveBudget(application)
    private val brushStrokeDispatcher = kotlinx.coroutines.Dispatchers.Default.limitedParallelism(1)

    /** Commands sent from the UI thread to the single stroke worker. Bounded ring buffer: oldest samples dropped under backpressure. */
    private sealed interface StrokeCmd {
        data class Sample(val x: Float, val y: Float, val pressure: Float, val timestampMs: Long = 0L) : StrokeCmd
        data object End : StrokeCmd
    }
    /** Satu goresan piksel. Goresan diproses berurutan agar tidak saling menimpa. */
    private class StrokeRun(
        val seq: Int,
        val docId: String,
        val layerId: String,
        val params: com.example.engine.brush.StrokeParams,
        val commands: kotlinx.coroutines.channels.Channel<StrokeCmd>,
        val ink: com.example.engine.brush.LiveInkStroke?
    ) {
        @Volatile var cancelled = false
        var source: Bitmap? = null
        val samples = mutableListOf<Triple<Float, Float, Float>>()
    }
    private var activeStroke: StrokeRun? = null
    private var strokeWorkerJob: kotlinx.coroutines.Job? = null
    /** Short-horizon predictor for the active stroke. Preview-only; never committed. */
    private var strokePredictor: com.example.engine.brush.MotionPredictor? = null

    /** Preview-only prediction for the active stroke; never committed. */
    fun predictActiveStroke(horizonMs: Long = com.example.engine.brush.MotionPredictor.MAX_HORIZON_MS): Pair<Float, Float>? =
        strokePredictor?.predict(horizonMs)

    val canPredictActiveStroke: Boolean get() = strokePredictor?.canPredict == true
    @Volatile private var strokeSeq: Int = 0
    private var committedStrokeSeq: Int = 0
    private var eraserRevealCache: Pair<List<Any?>, Bitmap>? = null
    private var eraserRevealJob: Pair<List<Any?>, kotlinx.coroutines.Job>? = null
    /** Tinta yang belum masuk ke gambar gabungan; digambar langsung oleh kanvas. */
    val liveInk = androidx.compose.runtime.mutableStateListOf<com.example.engine.brush.LiveInkStroke>()
    private val strokeMainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val pendingStrokeFrame = java.util.concurrent.atomic.AtomicReference<StrokeFrame?>(null)
    private val strokeFramePosted = java.util.concurrent.atomic.AtomicBoolean(false)

    data class StrokeFrame(val docId: String, val bitmap: Bitmap)
    val strokeFrame = androidx.compose.runtime.mutableStateOf<StrokeFrame?>(null)
    private var strokePreviewCache: Pair<List<Any?>, com.example.engine.brush.StrokePreview>? = null
    private var strokePreviewJob: kotlinx.coroutines.Job? = null
    private var lastLivePreviewMs: Long = 0L
    private val undoStacks = mutableMapOf<String, ArrayDeque<KromaDocument>>()
    private val redoStacks = mutableMapOf<String, ArrayDeque<KromaDocument>>()
    private val textQueueUndoMeta = mutableMapOf<String, ArrayDeque<Int?>>()
    private val textQueueRedoMeta = mutableMapOf<String, ArrayDeque<Int?>>()
    private var pendingCommitQueueLineIndex: Int? = null
    private val sessionDocCache = mutableMapOf<String, KromaDocument>()
    private val warmProxyCache = BitmapByteLruCache(adaptiveBudget.maxProxyCacheBytes)
    private val docFocusTicks = mutableMapOf<String, Long>()
    private var focusTick = 1L
    private val maxWarmTabs = adaptiveBudget.maxWarmTabs
    private var renderJob: Job? = null
    /** Satu composite pada satu waktu: render baru menunggu render lama yang sudah dibatalkan selesai. */
    private val renderCompositeMutex = Mutex()
    /** Pratinjau resolusi ringan per status riwayat, supaya undo/redo langsung tampil. */
    private val historyPreviews =
        com.example.engine.render.HistoryPreviewCache(adaptiveBudget.maxProxyCacheBytes)
    /** Bitmap undo/redo yang sedang dipakai untuk menggambar mask pada satu goresan (copy-on-write). */
    private var maskStrokeBitmap: Bitmap? = null
    private var maskStrokeDocId: String? = null
    private var maskStrokeLayerId: String? = null
    private var maskStrokeSource: Bitmap? = null
    /** Monotonic render version; stale results are discarded. */
    private var renderVersionCounter: Long = 0L
    private val projectAutosaveJobs = mutableMapOf<String, Job>()
    private var liveRenderInFlight: Boolean = false
    private var pendingLiveDoc: KromaDocument? = null
    private var lastLiveRenderMs: Long = 0L
    private var timelapseJob: Job? = null
    private var hudJob: Job? = null
    private var lastStrokeNorm: Pair<Float, Float>? = null
    private var strokeAnchorNorm: Pair<Float, Float>? = null
    private var strokeUndoRecorded = false
    private var smudgeSampleColor: Int = Color.TRANSPARENT
    private val brushStabilizerEngine = BrushStabilizer()
    private val timelapseByDoc = mutableMapOf<String, MutableList<Bitmap>>()
    private val lastTimelapseCaptureMs = mutableMapOf<String, Long>()
    private var isCommittingText = false
    private var textEditInitialDoc: KromaDocument? = null
    private var pendingSelectLayerAfterCommit: String? = null
    private var isCommittingTextTransform = false
    private var textTransformInitialDoc: KromaDocument? = null
    private val removeStrokeHistory = mutableListOf<Int>()
    private var lastRemoveNorm: Pair<Float, Float>? = null
    private var textTransformCommitJob: Job? = null
    private var removeJob: Job? = null
    private var modelDownloadJob: Job? = null
    private val modelDownloadCancelled = java.util.concurrent.atomic.AtomicBoolean(false)
    private var removeCancelled = AtomicBoolean(false)
    private var lastAppliedRemovePoints: List<Pair<Float, Float>> = emptyList()
    private var lastAppliedRemoveLayerId: String? = null
    private var cloneStrokeStarted = false
    private var cloneStrokeLabel: String? = null
    private var cloneStrokeIsHealing = false
    private var cloneStrokeDabCount = 0
    private var cloneStrokeDstStart: Pair<Float, Float>? = null
    private var cloneStrokeSrcStart: Pair<Float, Float>? = null
    private var cloneSourceSnapshot: Bitmap? = null
    private var cloneWorkingBitmap: Bitmap? = null
    private var cloneTargetLayerIdx: Int = -1
    private var spotHealStrokeStarted = false
    private var spotHealWorkingBitmap: Bitmap? = null
    private var spotHealSourceSnapshot: Bitmap? = null
    private var spotHealDabCount = 0
    private var spotHealTargetLayerIdx: Int = -1
    private var toneStrokeStarted = false
    private var toneStrokeLabel: String? = null
    private var toneDabCount = 0
    private var toneAccum: ByteArray? = null
    private var toneWorkingBitmap: Bitmap? = null
    private var toneTargetLayerIdx: Int = -1
    private var filterPreviewJob: Job? = null
    private var filterPreviewOriginalBitmap: Bitmap? = null
    private var filterPreviewLayerId: String? = null
    private var filterPreviewDocId: String? = null
    private var filterPreviewRenderedBitmap: Bitmap? = null
    private var actionRunJob: Job? = null
    private val actionsPersister = LatestValuePersister<List<ActionSet>> { sets ->
        ActionStyleLibraryRepository.saveActions(getApplication(), sets)
    }
    private val stylesPersister = LatestValuePersister<List<ImportedLayerStyle>> { styles ->
        ActionStyleLibraryRepository.saveStyles(getApplication(), styles)
    }
    private val patternsPersister = LatestValuePersister<List<StylePatternItem>> { patterns ->
        ActionStyleLibraryRepository.savePatterns(getApplication(), patterns)
    }
    private val brushesPersister = LatestValuePersister<List<BrushTipPreset>> { brushes ->
        ActionStyleLibraryRepository.saveBrushes(getApplication(), brushes)
    }

    /**
     * Serializes disk persistence per library and coalesces rapid edits to the latest snapshot,
     * so concurrent/out-of-order writes can never overwrite newer actions/styles/brushes with older data.
     */
    private inner class LatestValuePersister<T>(private val save: (T) -> Unit) {
        private val lock = Any()
        private var pending: Holder<T>? = null
        private var job: Job? = null

        fun submit(value: T) {
            synchronized(lock) {
                pending = Holder(value)
                if (job?.isActive == true) return
                job = viewModelScope.launch(Dispatchers.IO) {
                    while (true) {
                        val next = synchronized(lock) {
                            val item = pending
                            pending = null
                            if (item == null) job = null
                            item
                        } ?: return@launch
                        runCatching { save(next.value) }
                    }
                }
            }
        }
    }

    private class Holder<T>(val value: T)

    private fun undoStackFor(docId: String): ArrayDeque<KromaDocument> =
        undoStacks.getOrPut(docId) { ArrayDeque() }

    private fun redoStackFor(docId: String): ArrayDeque<KromaDocument> =
        redoStacks.getOrPut(docId) { ArrayDeque() }

    private fun undoQueueMetaFor(docId: String): ArrayDeque<Int?> =
        textQueueUndoMeta.getOrPut(docId) { ArrayDeque() }

    private fun redoQueueMetaFor(docId: String): ArrayDeque<Int?> =
        textQueueRedoMeta.getOrPut(docId) { ArrayDeque() }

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
                // RUNNING_CRITICAL / UI_HIDDEN: drop all non-active warm proxies, trim pools & caches
                warmProxyCache.retainOnly(activeId)
                historyPreviews.clear()
                com.example.engine.shader.CompositorEngine.clearLayerCaches()
                BufferPool.clear()
                trimBrushPreviewCache(clearAll = true)
                filterPreviewRenderedBitmap = null
                timelapseByDoc.clear()
                lastTimelapseCaptureMs.clear()
                state.openDocuments.filter { it.id != activeId }.forEach {
                    undoStacks[it.id]?.clear()
                    redoStacks[it.id]?.clear()
                    textQueueUndoMeta[it.id]?.clear()
                    textQueueRedoMeta[it.id]?.clear()
                }
                OnnxLamaEngine.release()
                if (level >= 20) {
                    val cacheDir = getApplication<Application>().cacheDir
                    viewModelScope.launch(Dispatchers.IO) {
                        TempStorageCleaner.cleanStaleTempFiles(cacheDir)
                    }
                }
                _uiState.update { s ->
                    s.copy(
                        residencyTiers = computeResidencyMap(s.openDocuments, s.activeDocId, warmLimit = 0),
                        timelapseFrames = emptyList(),
                        cacheStatuses = s.openDocuments.associate { d ->
                            d.id to (if (d.id == activeId) s.cacheStatuses[d.id] ?: DocCacheStatus.READY else DocCacheStatus.CACHED)
                        }
                    )
                }
            }
            level >= 10 -> {
                // RUNNING_LOW: keep at most 1 WARM proxy and halve pool/brush caches
                OnnxLamaEngine.release()
                historyPreviews.clear()
                com.example.engine.shader.CompositorEngine.clearLayerCaches()
                BufferPool.trimTo(adaptiveBudget.maxBufferPoolBytes / 2L)
                trimBrushPreviewCache(clearAll = false)
                timelapseByDoc.keys.toList().filter { it != activeId }.forEach { timelapseByDoc.remove(it) }
                _uiState.update { s ->
                    s.copy(residencyTiers = computeResidencyMap(s.openDocuments, s.activeDocId, warmLimit = minOf(1, maxWarmTabs)))
                }
            }
            level >= 5 -> {
                // RUNNING_MODERATE: trim history stacks on COLD docs
                BufferPool.trimTo((adaptiveBudget.maxBufferPoolBytes * 3L) / 4L)
                state.openDocuments.filter { state.residencyTiers[it.id] == DocResidencyTier.COLD }.forEach { d ->
                    val u = undoStacks[d.id]
                    val q = textQueueUndoMeta[d.id]
                    while (u != null && u.size > 4) {
                        u.removeFirst()
                        if (q != null && q.isNotEmpty()) q.removeFirst()
                    }
                }
            }
        }
    }

    fun performanceSnapshot(): PerformanceSnapshot =
        PerformanceMonitor.snapshot(
            tier = adaptiveBudget.tier,
            proxyCache = warmProxyCache,
            lastRenderMs = _uiState.value.lastRenderMs
        )

    override fun onCleared() {
        renderJob?.cancel()
        projectAutosaveJobs.values.forEach { it.cancel() }
        timelapseJob?.cancel()
        hudJob?.cancel()
        filterPreviewJob?.cancel()
        removeJob?.cancel()
        removeCancelled.set(true)
        OnnxLamaEngine.terminateActiveRuns()
        textTransformCommitJob?.cancel()
        modelDownloadJob?.cancel()
        modelDownloadCancelled.set(true)
        OnnxLamaEngine.release()
        warmProxyCache.clear()
        historyPreviews.clear()
        com.example.engine.shader.CompositorEngine.clearLayerCaches()
        sessionDocCache.clear()
        undoStacks.clear()
        redoStacks.clear()
        textQueueUndoMeta.clear()
        textQueueRedoMeta.clear()
        timelapseByDoc.clear()
        lastTimelapseCaptureMs.clear()
        filterPreviewRenderedBitmap = null
        filterPreviewOriginalBitmap = null
        BufferPool.clear()
        trimBrushPreviewCache(clearAll = true)
        super.onCleared()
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
            undoQueueMetaFor(doc.id).clear()
            redoQueueMetaFor(doc.id).clear()
        }
        val uStack = undoStackFor(doc.id)
        val rStack = redoStackFor(doc.id)
        // <16ms tab-switch fast path: surface cached proxy immediately before full composite runs
        val fastProxy = warmProxyCache.get(doc.id)?.takeIf { !it.isRecycled } ?: doc.referenceComposite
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
                activeTab = DrawerTab.LAYERS,
                timelapseFrames = timelapseByDoc[doc.id]?.filter { !it.isRecycled }.orEmpty()
            )
        }
        scheduleRender(doc, immediate = true)
    }

    private fun Map<String, Boolean>.putIfAbsentCopy(key: String, default: Boolean): Map<String, Boolean> =
        if (containsKey(key)) this else this + (key to default)

    init {
        BufferPool.configureMaxBytes(adaptiveBudget.maxBufferPoolBytes)
        com.example.engine.shader.CompositorEngine.configureLayerCache((adaptiveBudget.maxBufferPoolBytes * 3L).coerceIn(16L * 1024L * 1024L, 96L * 1024L * 1024L).toInt())
        configureBrushPreviewCacheBytes(adaptiveBudget.maxBrushCacheBytes)
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val (projects, fonts, savedActions, savedStyles, savedPatterns, savedBrushes) = withContext(Dispatchers.IO) {
                // Reload embedded ASL pattern textures saved during import so Pattern Overlay stays faithful after restart.
                LayerStyleRenderer.setPatternCacheDir(java.io.File(ctx.filesDir, "kroma_libraries/asl_patterns"))
                LayerStyleRenderer.loadPersistedPatterns()
                Tuple6(
                    ProjectRepository.seedIfNeeded(ctx),
                    FontRepository.loadAndRegister(ctx),
                    ActionStyleLibraryRepository.loadActions(ctx),
                    ActionStyleLibraryRepository.loadStyles(ctx),
                    ActionStyleLibraryRepository.loadPatterns(ctx),
                    ActionStyleLibraryRepository.loadBrushes(ctx)
                )
            }
            val savedGroups = withContext(Dispatchers.IO) { ProjectRepository.loadGroups(ctx) }
            val savedTextManagement = withContext(Dispatchers.IO) { TextManagementRepository.load(ctx) }
            val prefs = ctx.getSharedPreferences(TEXT_PREFS_NAME, Context.MODE_PRIVATE)
            val savedOptionName = prefs.getString(PREF_FONT_OPTION, com.example.engine.model.TextFontOption.SANS_BOLD.name)
            val savedOption = runCatching {
                com.example.engine.model.TextFontOption.valueOf(savedOptionName ?: com.example.engine.model.TextFontOption.SANS_BOLD.name)
            }.getOrDefault(com.example.engine.model.TextFontOption.SANS_BOLD)
            val savedCustomIdRaw = prefs.getString(PREF_CUSTOM_FONT_ID, null)?.takeIf { it.isNotBlank() }
            val matchedCustom = savedCustomIdRaw?.let { id -> fonts.firstOrNull { it.id == id } }
            val savedWeight = prefs.getInt(PREF_FONT_WEIGHT, 700).coerceIn(100, 900)
            val savedBold = prefs.getBoolean(PREF_FONT_BOLD, false)
            val savedItalic = prefs.getBoolean(PREF_FONT_ITALIC, false)
            val appPrefs = ctx.getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            val savedBackdropName = appPrefs.getString(PREF_BACKDROP_MODE, com.example.engine.model.CanvasBackdropMode.DARK_CHECK.name)
            val savedBackdrop = runCatching {
                com.example.engine.model.CanvasBackdropMode.valueOf(savedBackdropName ?: com.example.engine.model.CanvasBackdropMode.DARK_CHECK.name)
            }.getOrDefault(com.example.engine.model.CanvasBackdropMode.DARK_CHECK)
            val savedAppearance = CanvasAppearanceSettings(
                workspaceColor = appPrefs.getInt(PREF_WORKSPACE_COLOR, 0xFF14161A.toInt()),
                showBorder = appPrefs.getBoolean(PREF_SHOW_BORDER, true),
                showShadow = false,
                showRuler = appPrefs.getBoolean(PREF_SHOW_RULER, false),
                showGrid = appPrefs.getBoolean(PREF_SHOW_GRID, false),
                gridSizePx = appPrefs.getInt(PREF_GRID_SIZE_PX, 64).coerceIn(16, 256),
                snapToGrid = appPrefs.getBoolean(PREF_SNAP_TO_GRID, false),
                showCenterGuide = appPrefs.getBoolean(PREF_SHOW_CENTER_GUIDE, true)
            )
            val savedRuler = DrawingRulerState(
                rulerColor = appPrefs.getInt(PREF_RULER_COLOR, 0xFFE53935.toInt()),
                symmetryColor = appPrefs.getInt(PREF_SYMMETRY_COLOR, 0xFF1E88E5.toInt()),
                spacingPx = appPrefs.getFloat(PREF_RULER_SPACING_PX, 96f).coerceIn(36f, 220f)
            )
            val savedToolVisibility = ToolVisibilityConfig.decodeFromPrefs(
                hiddenToolNames = appPrefs.getStringSet(PREF_HIDDEN_TOOLS, null),
                hiddenActionNames = appPrefs.getStringSet(PREF_HIDDEN_ACTIONS, null),
                topOrderRaw = appPrefs.getString(PREF_TOP_BAR_ORDER, null),
                bottomOrderRaw = appPrefs.getString(PREF_BOTTOM_BAR_ORDER, null),
                leftOrderRaw = appPrefs.getString(PREF_LEFT_BAR_ORDER, null),
                rightOrderRaw = appPrefs.getString(PREF_RIGHT_BAR_ORDER, null)
            )
            val savedStabilizer = BrushStabilizerConfig(
                strength = appPrefs.getFloat(PREF_STAB_STRENGTH, 0f).coerceIn(0f, 1f),
                lazyStringNorm = appPrefs.getFloat(PREF_STAB_LAZY, 0f).coerceIn(0f, 1f),
                forceFadeEnabled = appPrefs.getBoolean(PREF_STAB_FADE_ENABLED, false),
                forceFadeLength = appPrefs.getFloat(PREF_STAB_FADE_LEN, 0.35f).coerceIn(0.05f, 1f)
            )
            val savedGroupPrimaryRaw = appPrefs.getString(PREF_GROUP_PRIMARY_TOOLS, null)
            val savedGroupPrimary = savedGroupPrimaryRaw.orEmpty()
                .split(",")
                .mapNotNull { pair ->
                    val parts = pair.split(":")
                    if (parts.size != 2) return@mapNotNull null
                    val anchor = runCatching { CanvasTool.valueOf(parts[0]) }.getOrNull()
                    val selected = runCatching { CanvasTool.valueOf(parts[1]) }.getOrNull()
                    if (anchor != null && selected != null) anchor to selected else null
                }
                .toMap()
            _uiState.update {
                it.copy(
                    recentProjects = projects,
                    projectGroups = savedGroups,
                    customFonts = fonts,
                    canvasBackdropMode = savedBackdrop,
                    canvasAppearance = savedAppearance,
                    drawingRuler = savedRuler,
                    toolVisibility = savedToolVisibility,
                    groupPrimaryTools = savedGroupPrimary,
                    brushStabilizer = savedStabilizer,
                    lastUsedFontOption = savedOption,
                    lastUsedCustomFontId = matchedCustom?.id,
                    lastUsedCustomFontName = matchedCustom?.name,
                    lastUsedFontWeight = savedWeight,
                    lastUsedBold = savedBold,
                    lastUsedItalic = savedItalic,
                    actionSets = if (!savedActions.isNullOrEmpty()) savedActions else it.actionSets,
                    activeActionSetId = savedActions?.firstOrNull()?.id ?: it.activeActionSetId,
                    importedStyles = savedStyles,
                    stylePatterns = savedPatterns,
                    brushes = if (!savedBrushes.isNullOrEmpty()) {
                        val defaultList = StudioPresets.builtInBrushes()
                        val defaultById = defaultList.associateBy { it.id }
                        val legacyRemovedIds = setOf("b_stipple", "b_sponge", "b_noise_fog")
                        val customBrushes = savedBrushes.filter { b ->
                            !defaultById.containsKey(b.id) && b.id !in legacyRemovedIds
                        }.map { it.copy(isBuiltIn = false) }
                        val mergedBuiltIns = defaultList.map { def ->
                            val saved = savedBrushes.firstOrNull { it.id == def.id }
                            if (saved != null) {
                                def.copy(diameterPx = saved.diameterPx, opacity = saved.opacity)
                            } else def
                        }
                        mergedBuiltIns + customBrushes
                    } else it.brushes,
                    textManagement = if (it.textManagement.fullScriptText.isNotEmpty()) it.textManagement else savedTextManagement
                )
            }
        }
    }

    private fun persistLastUsedFont(
        fontOption: com.example.engine.model.TextFontOption,
        customFontId: String?,
        customFontName: String?,
        fontWeight: Int,
        bold: Boolean,
        italic: Boolean
    ) {
        val prefs = getApplication<Application>().getSharedPreferences(TEXT_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(PREF_FONT_OPTION, fontOption.name)
            .putString(PREF_CUSTOM_FONT_ID, customFontId.orEmpty())
            .putString(PREF_CUSTOM_FONT_NAME, customFontName.orEmpty())
            .putInt(PREF_FONT_WEIGHT, fontWeight)
            .putBoolean(PREF_FONT_BOLD, bold)
            .putBoolean(PREF_FONT_ITALIC, italic)
            .apply()
    }

    private data class Tuple6<A, B, C, D, E, F>(val a: A, val b: B, val c: C, val d: D, val e: E, val f: F)

    fun toggleGroupGallery(open: Boolean? = null) {
        _uiState.update { s ->
            val canOpen = s.activeGroupId != null && s.recentProjects.any { it.groupId == s.activeGroupId }
            val next = if (!canOpen) false else (open ?: !s.groupGalleryOpen)
            s.copy(groupGalleryOpen = next)
        }
    }

    fun openProject(record: ProjectRecord, enteredGroupId: String? = null) {
        viewModelScope.launch {
            val prevState = _uiState.value
            val prevDoc = prevState.document
            val prevDirty = prevDoc != null && prevState.dirtyFlags[prevDoc.id] == true
            val prevPreview = prevState.renderedPreview
            if (prevDoc != null && prevDoc.id != record.id && prevDirty) {
                sessionDocCache[prevDoc.id] = prevDoc
                val savedProjects = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), prevDoc, prevPreview)
                }
                _uiState.update {
                    it.copy(
                        recentProjects = savedProjects,
                        dirtyFlags = it.dirtyFlags + (prevDoc.id to false)
                    )
                }
            }
            val existing = _uiState.value.openDocuments.firstOrNull { it.id == record.id }
            val doc = existing ?: sessionDocCache[record.id] ?: withContext(Dispatchers.IO) {
                ProjectRepository.loadSavedDocument(getApplication(), record)
            } ?: return@launch
            _uiState.update {
                it.copy(
                    activeGroupId = enteredGroupId,
                    groupGalleryOpen = false
                )
            }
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
                renderedPreview = nextActive?.let { warmProxyCache.get(it.id) ?: it.referenceComposite } ?: s.renderedPreview,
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

    fun createBlankProject(width: Int, height: Int, label: String, groupId: String? = null) {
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
        _uiState.update {
            it.copy(
                activeGroupId = groupId?.takeIf { g -> g.isNotBlank() },
                groupGalleryOpen = false
            )
        }
        activateDocument(doc, markDirty = true, resetHistory = true)
        if (!groupId.isNullOrBlank()) {
            viewModelScope.launch {
                val updated = withContext(Dispatchers.IO) {
                    ProjectRepository.saveSnapshot(getApplication(), doc, doc.referenceComposite)
                    ProjectRepository.assignProjectToGroup(getApplication(), id, groupId)
                }
                _uiState.update { it.copy(recentProjects = updated) }
            }
        }
        showHud("Project baru siap")
    }

    fun returnToHome() {
        val state = _uiState.value
        if (state.currentScreen == AppScreen.HOME) return
        val activeDoc = state.document
        val activePreview = state.renderedPreview
        val savedIdsAtExit = state.recentProjects.mapTo(HashSet()) { it.id }
        val candidatesAtExit = (state.openDocuments + listOfNotNull(activeDoc)).distinctBy { it.id }
        val pendingSaveDocs = candidatesAtExit.filter { d ->
            state.dirtyFlags[d.id] == true || d.id !in savedIdsAtExit
        }
        pendingSaveDocs.forEach { sessionDocCache[it.id] = it }

        abortStrokeWorker()
        renderJob?.cancel()
        pendingSaveDocs.forEach { projectAutosaveJobs.remove(it.id)?.cancel() }
        _uiState.update {
            it.copy(
                isReturningHome = false,
                currentScreen = AppScreen.HOME,
                activeGroupId = null,
                groupGalleryOpen = false,
                loupe = it.loupe.copy(active = false),
                removeMaskPoints = emptyList()
            )
        }
        viewModelScope.launch {
            var latestProjects = state.recentProjects
            val cleared = mutableMapOf<String, Boolean>()
            try {
                strokeWorkerJob?.join()
                val latest = _uiState.value
                val savedIds = latest.recentProjects.mapTo(HashSet()) { it.id }
                val candidates = (latest.openDocuments + listOfNotNull(latest.document)).distinctBy { it.id }
                val docsToSave = candidates.filter { d ->
                    latest.dirtyFlags[d.id] == true || d.id !in savedIds
                }
                docsToSave.forEach { sessionDocCache[it.id] = it }
                for (d in docsToSave) {
                    val preview = if (d.id == activeDoc?.id) {
                        activePreview?.takeIf { !it.isRecycled }
                            ?: latest.renderedPreview?.takeIf { !it.isRecycled }
                            ?: d.referenceComposite?.takeIf { !it.isRecycled }
                    } else {
                        d.referenceComposite?.takeIf { !it.isRecycled }
                    }
                    val saved = withContext(Dispatchers.IO) {
                        runCatching { ProjectRepository.saveSnapshot(getApplication(), d, preview) }.getOrNull()
                    }
                    if (saved != null) {
                        latestProjects = saved
                        cleared[d.id] = false
                    }
                }
            } finally {
                _uiState.update {
                    it.copy(
                        recentProjects = latestProjects,
                        dirtyFlags = it.dirtyFlags + cleared,
                        isReturningHome = false
                    )
                }
            }
        }
    }

    fun deleteProject(id: String) {
        projectAutosaveJobs.remove(id)?.cancel()
        sessionDocCache.remove(id)
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                ProjectRepository.deleteProject(getApplication(), id)
            }
            _uiState.update { it.copy(recentProjects = updated) }
        }
    }

    fun renameProject(id: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        sessionDocCache[id]?.let { cached ->
            sessionDocCache[id] = cached.copy(name = trimmed)
        }
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                ProjectRepository.renameProject(getApplication(), id, trimmed)
            }
            _uiState.update { s ->
                s.copy(
                    recentProjects = updated,
                    openDocuments = s.openDocuments.map { d -> if (d.id == id) d.copy(name = trimmed) else d },
                    document = s.document?.let { d -> if (d.id == id) d.copy(name = trimmed) else d }
                )
            }
            showHud("Nama project diperbarui")
        }
    }

    fun createProjectGroup(name: String, colorArgb: Int, onCreated: ((ProjectGroup) -> Unit)? = null) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val (groups, created) = withContext(Dispatchers.IO) {
                ProjectRepository.createGroup(getApplication(), trimmed, colorArgb)
            }
            _uiState.update { it.copy(projectGroups = groups) }
            onCreated?.invoke(created)
            showHud("Grup \"${created.name}\" dibuat")
        }
    }

    fun updateProjectGroup(groupId: String, newName: String, newColorArgb: Int) {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            val groups = withContext(Dispatchers.IO) {
                ProjectRepository.updateGroup(getApplication(), groupId, trimmed, newColorArgb)
            }
            _uiState.update { it.copy(projectGroups = groups) }
            showHud("Grup diperbarui")
        }
    }

    fun deleteProjectGroup(groupId: String) {
        val affected = _uiState.value.recentProjects.filter { it.groupId == groupId }.map { it.id }
        affected.forEach { id ->
            projectAutosaveJobs.remove(id)?.cancel()
            sessionDocCache.remove(id)
        }
        viewModelScope.launch {
            val (groups, projects) = withContext(Dispatchers.IO) {
                ProjectRepository.deleteGroup(getApplication(), groupId)
            }
            _uiState.update {
                it.copy(
                    projectGroups = groups,
                    recentProjects = projects,
                    activeGroupId = if (it.activeGroupId == groupId) null else it.activeGroupId,
                    groupGalleryOpen = if (it.activeGroupId == groupId) false else it.groupGalleryOpen
                )
            }
            showHud("Grup dihapus")
        }
    }

    fun assignProjectToGroup(projectId: String, groupId: String?) {
        viewModelScope.launch {
            val projects = withContext(Dispatchers.IO) {
                ProjectRepository.assignProjectToGroup(getApplication(), projectId, groupId)
            }
            _uiState.update { it.copy(recentProjects = projects) }
            val label = _uiState.value.projectGroups.firstOrNull { it.id == groupId }?.name ?: "Tanpa Grup"
            showHud("Dipindahkan ke $label")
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

    private val historyLabelStacks = mutableMapOf<String, MutableList<HistoryEntry>>()

    private fun historyLabelsFor(docId: String): MutableList<HistoryEntry> =
        historyLabelStacks.getOrPut(docId) { mutableListOf(HistoryEntry(label = "Dokumen dibuka")) }

    private fun pushHistory(previous: KromaDocument, label: String = "Perubahan") {
        val uStack = undoStackFor(previous.id)
        val rStack = redoStackFor(previous.id)
        val qUndo = undoQueueMetaFor(previous.id)
        val qRedo = redoQueueMetaFor(previous.id)
        val labels = historyLabelsFor(previous.id)
        if (uStack.size >= adaptiveBudget.maxUndoDepth) {
            uStack.removeFirst()
            if (qUndo.isNotEmpty()) qUndo.removeFirst()
            if (labels.size > 1) labels.removeAt(1)
        }
        uStack.addLast(previous)
        qUndo.addLast(pendingCommitQueueLineIndex)
        pendingCommitQueueLineIndex = null
        rStack.clear()
        qRedo.clear()
        // Trim any redo history labels beyond current index
        while (labels.size > uStack.size) labels.removeAt(labels.lastIndex)
        labels.add(HistoryEntry(label = label))
        _uiState.update {
            it.copy(
                canUndo = uStack.isNotEmpty(),
                canRedo = false,
                historyEntries = labels.toList(),
                historyIndex = labels.lastIndex
            )
        }
    }

    private fun scheduleProjectAutosave(docId: String, immediate: Boolean = false) {
        projectAutosaveJobs[docId]?.cancel()
        projectAutosaveJobs[docId] = viewModelScope.launch {
            if (!immediate) delay(2500L)
            while (!immediate && activeStroke != null) {
                delay(500L)
            }
            val snapshot = _uiState.value
            val doc = snapshot.openDocuments.firstOrNull { it.id == docId }
                ?: snapshot.document?.takeIf { it.id == docId }
                ?: sessionDocCache[docId]
                ?: return@launch
            val preview = if (snapshot.activeDocId == docId) {
                snapshot.renderedPreview?.takeIf { !it.isRecycled }
            } else {
                doc.referenceComposite?.takeIf { !it.isRecycled }
            }
            val updated = withContext(Dispatchers.IO) {
                ProjectRepository.saveSnapshot(getApplication(), doc, preview)
            }
            _uiState.update { state ->
                val stillSame = state.document?.let { it.id == docId && it === doc } == true ||
                    state.openDocuments.any { it.id == docId && it === doc }
                state.copy(
                    recentProjects = updated,
                    dirtyFlags = if (stillSame) state.dirtyFlags + (docId to false) else state.dirtyFlags
                )
            }
            projectAutosaveJobs.remove(docId)
        }
    }

    /** Flush dirty/open documents when Android sends the editor to the background. */
    fun saveOpenProjectsNow() {
        val snapshot = _uiState.value
        val docs = snapshot.openDocuments.filter { snapshot.dirtyFlags[it.id] == true || it.id == snapshot.activeDocId }
        docs.forEach { doc ->
            projectAutosaveJobs[doc.id]?.cancel()
            projectAutosaveJobs[doc.id] = viewModelScope.launch(Dispatchers.IO) {
                val current = _uiState.value
                val latest = current.openDocuments.firstOrNull { it.id == doc.id }
                    ?: current.document?.takeIf { it.id == doc.id }
                    ?: doc
                val preview = if (current.activeDocId == doc.id) current.renderedPreview else latest.referenceComposite
                val updated = ProjectRepository.saveSnapshot(getApplication(), latest, preview?.takeIf { !it.isRecycled })
                withContext(Dispatchers.Main) {
                    _uiState.update { it.copy(recentProjects = updated) }
                    projectAutosaveJobs.remove(doc.id)
                }
            }
        }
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
        trimHistoryByBytes(next)
        if (markDirty) scheduleProjectAutosave(next.id)
    }

    fun undo(): Boolean {
        if (_uiState.value.freeTransform != null) {
            cancelFreeTransform()
            return true
        }
        val current = _uiState.value.document ?: return false
        val uStack = undoStackFor(current.id)
        val rStack = redoStackFor(current.id)
        if (uStack.isEmpty()) {
            showHud("Undo stack empty")
            return false
        }
        val prev = uStack.removeLast()
        rStack.addLast(current)
        val qUndo = undoQueueMetaFor(current.id)
        val qRedo = redoQueueMetaFor(current.id)
        val restoredQueueLineIdx = if (qUndo.isNotEmpty()) qUndo.removeLast() else null
        qRedo.addLast(restoredQueueLineIdx)
        val labels = historyLabelsFor(current.id)
        syncDocInState(prev, markDirty = true) {
            it.copy(
                selectedLayerId = prev.layers.firstOrNull { l -> l.id == it.selectedLayerId }?.id
                    ?: prev.layers.lastOrNull()?.id,
                historyEntries = labels.toList(),
                historyIndex = uStack.size.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
            )
        }
        if (restoredQueueLineIdx != null) {
            restoreQueueLineOnUndo(restoredQueueLineIdx)
        }
        renderHistoryStep(prev)
        showHud(
            if (restoredQueueLineIdx != null) "Undo · baris dikembalikan ke antrean"
            else "Undo · ${uStack.size} tersisa"
        )
        return true
    }

    fun redo(): Boolean {
        if (_uiState.value.freeTransform != null) return false
        val current = _uiState.value.document ?: return false
        val uStack = undoStackFor(current.id)
        val rStack = redoStackFor(current.id)
        if (rStack.isEmpty()) {
            showHud("Redo stack empty")
            return false
        }
        val next = rStack.removeLast()
        uStack.addLast(current)
        val qUndo = undoQueueMetaFor(current.id)
        val qRedo = redoQueueMetaFor(current.id)
        val reapplyQueueLineIdx = if (qRedo.isNotEmpty()) qRedo.removeLast() else null
        qUndo.addLast(reapplyQueueLineIdx)
        val labels = historyLabelsFor(current.id)
        syncDocInState(next, markDirty = true) {
            it.copy(
                selectedLayerId = next.layers.firstOrNull { l -> l.id == it.selectedLayerId }?.id
                    ?: next.layers.lastOrNull()?.id,
                historyEntries = labels.toList(),
                historyIndex = uStack.size.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
            )
        }
        if (reapplyQueueLineIdx != null) {
            markQueueLineProcessedAndAdvance(reapplyQueueLineIdx, advance = _uiState.value.textManagement.settings.autoAdvance)
        }
        renderHistoryStep(next)
        showHud("Redo · ${rStack.size} di depan")
        return true
    }

    /** Kunci pengaturan render yang memengaruhi hasil gambar gabungan. */
    private fun previewRenderKey(state: KromaUiState): Any = state.luts to state.showFallbackWireframe

    /**
     * Signature isi dokumen untuk kunci cache pratinjau riwayat. Dua snapshot dengan isi yang sama
     * (layer, bitmap generation, mask, posisi, blend, style, teks, penyesuaian) menghasilkan kunci sama.
     */
    private fun historySignature(doc: KromaDocument): String = buildString(256) {
        append(doc.id).append('|').append(doc.width).append('x').append(doc.height).append('|')
        for (l in doc.layers) {
            append(l.id).append(',').append(l.kind.ordinal).append(',')
            append(l.bitmap?.generationId ?: -1).append(',').append(l.bitmap?.width ?: 0).append('x').append(l.bitmap?.height ?: 0).append(',')
            append(l.mask?.enabled ?: 0).append(',').append(l.mask?.inverted ?: 0).append(',').append(l.mask?.bitmap?.generationId ?: -1).append(',')
            append(l.visible).append(',').append(l.opacity).append(',').append(l.fill).append(',')
            append(l.blendMode.ordinal).append(',').append(l.parentId ?: "").append(',').append(l.clippedToBelow).append(',')
            append(l.offsetX).append(',').append(l.offsetY).append(',').append(l.scaleX).append(',').append(l.scaleY).append(',').append(l.rotationDeg).append(',')
            append(l.effectsVisible).append(',').append(l.style.hashCode()).append(',')
            append(l.adjustment?.hashCode() ?: 0).append(',').append(l.solidColor).append(',')
            append(l.gradientAngleDeg).append(',').append(l.gradientColors.contentHashCode()).append(',')
            append(l.textState?.hashCode() ?: 0).append(';')
        }
    }

    /**
     * Batasi memori undo/redo berdasarkan byte bitmap yang hanya dirujuk riwayat (tidak dipakai
     * dokumen aktif). Entri paling lama dibuang lebih dulu; minimal satu entri selalu disisakan.
     */
    private fun trimHistoryByBytes(currentDoc: KromaDocument) {
        val stack = undoStacks[currentDoc.id] ?: return
        if (stack.size <= 1) return
        val budget = (adaptiveBudget.maxProxyCacheBytes * 2L).coerceAtLeast(16L * 1024L * 1024L)
        val live = java.util.IdentityHashMap<Bitmap, Boolean>()
        fun addDocRefs(doc: KromaDocument) {
            for (l in doc.layers) {
                l.bitmap?.takeIf { !it.isRecycled }?.let { live[it] = true }
                l.mask?.bitmap?.takeIf { !it.isRecycled }?.let { live[it] = true }
            }
        }
        addDocRefs(currentDoc)
        val xStack = undoStackFor(currentDoc.id)
        val yStack = redoStackFor(currentDoc.id)
        val costs = java.util.IdentityHashMap<Bitmap, Long>()
        fun historyBytes(): Long {
            costs.clear()
            for (snap in xStack) for (l in snap.layers) {
                l.bitmap?.takeIf { !it.isRecycled && !live.containsKey(it) }?.let { costs[it] = it.byteCount.toLong() }
                l.mask?.bitmap?.takeIf { !it.isRecycled && !live.containsKey(it) }?.let { costs[it] = it.byteCount.toLong() }
            }
            for (snap in yStack) for (l in snap.layers) {
                l.bitmap?.takeIf { !it.isRecycled && !live.containsKey(it) }?.let { costs[it] = it.byteCount.toLong() }
                l.mask?.bitmap?.takeIf { !it.isRecycled && !live.containsKey(it) }?.let { costs[it] = it.byteCount.toLong() }
            }
            var total = 0L
            for (v in costs.values) total += v
            return total
        }
        var guard = 0
        while (xStack.size > 1 && guard++ < 64 && historyBytes() > budget) {
            xStack.removeFirst()
            undoQueueMetaFor(currentDoc.id).let { if (it.isNotEmpty()) it.removeFirst() }
            val labels = historyLabelsFor(currentDoc.id)
            if (labels.size > 1) labels.removeAt(1)
        }
    }

    /** Simpan hasil gabungan (diperkecil bila terlalu besar) agar status ini bisa tampil seketika. */
    private suspend fun rememberHistoryPreview(doc: KromaDocument, renderKey: Any, full: Bitmap) {
        val small = withContext(Dispatchers.Default) {
            if (full.isRecycled) return@withContext null
            // Batasi per piksel, bukan sisi terpanjang, supaya strip komik yang tinggi tidak buram.
            // Jatah per entri sepertiga cache, sehingga sebelum/sesudah goresan muat sekaligus.
            val maxPixels = adaptiveBudget.maxProxyCacheBytes / 3L / 4L
            val pixels = full.width.toLong() * full.height
            if (pixels <= maxPixels) full else {
                val ratio = kotlin.math.sqrt(maxPixels.toFloat() / pixels)
                Bitmap.createScaledBitmap(
                    full,
                    (full.width * ratio).toInt().coerceAtLeast(1),
                    (full.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            }
        } ?: return
        historyPreviews.put(historySignature(doc), renderKey, small)
    }

    /**
     * Tampilkan hasil undo/redo secepat mungkin: pakai pratinjau tersimpan bila ada, kalau tidak
     * render ringan dulu. Gambar resolusi penuh menyusul di latar belakang.
     */
    private fun renderHistoryStep(doc: KromaDocument) {
        val state = _uiState.value
        // Saat ada layer yang disembunyikan sementara (edit teks/transform), cache tidak cocok.
        val hasExcludedLayer = state.activeTextEditor?.editingLayerId != null ||
            state.transformingTextLayerId != null
        val cached = if (hasExcludedLayer) null else historyPreviews.get(historySignature(doc), previewRenderKey(state))
        if (cached != null) {
            // Buang tinta/frame goresan lama agar tidak menimpa gambar yang dipulihkan.
            if (activeStroke == null && strokeWorkerJob?.isActive != true) {
                liveInk.removeAll { it.docId == doc.id }
                strokeFrame.value = null
            }
            _uiState.update {
                if (it.activeDocId == doc.id) it.copy(renderedPreview = cached) else it
            }
        }
        scheduleRender(doc, immediate = true, quickPassFirst = cached == null, isHistoryStep = true)
    }

    fun jumpToHistory(targetIndex: Int) {
        val currentIdx = _uiState.value.historyIndex
        if (targetIndex == currentIdx) return
        if (targetIndex < currentIdx) {
            repeat(currentIdx - targetIndex) { if (!undo()) return }
        } else {
            repeat(targetIndex - currentIdx) { if (!redo()) return }
        }
    }

    private fun mutateDocument(
        recordUndo: Boolean = true,
        immediate: Boolean = false,
        invalidationType: com.example.engine.render.DocumentInvalidationManager.InvalidationType = com.example.engine.render.DocumentInvalidationManager.InvalidationType.DOCUMENT_STRUCTURE_DIRTY,
        transform: (KromaDocument) -> KromaDocument
    ) {
        val current = _uiState.value.document ?: return
        val next = transform(current)
        if (next === current) return
        if (recordUndo) pushHistory(current)
        com.example.engine.render.DocumentInvalidationManager.submit(
            docId = next.id,
            type = invalidationType
        )
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = immediate)
    }

    private fun scheduleRenderLive(doc: KromaDocument) {
        if (liveRenderInFlight && renderJob?.isActive == true) {
            pendingLiveDoc = doc
            return
        }
        pendingLiveDoc = null
        lastLiveRenderMs = System.currentTimeMillis()
        scheduleRender(doc, immediate = true, isLivePreview = true)
    }

    private fun scheduleRender(
        doc: KromaDocument,
        immediate: Boolean = false,
        excludedOverride: Set<String>? = null,
        isLivePreview: Boolean = false,
        quickPassFirst: Boolean = false,
        isHistoryStep: Boolean = false,
        preRenderedQuick: android.graphics.Bitmap? = null
    ) {
        renderJob?.cancel()
        // Bump token kanal UI lebih dulu supaya blend native render lama berhenti sebelum
        // render baru menunggu kunci composite.
        com.example.engine.shader.NativePixelEngine.newRenderToken(0)
        val thisRenderVersion = ++renderVersionCounter
        // Gambar gabungan ini memuat semua goresan yang sudah ter-commit sampai titik ini.
        val includedStrokeSeq = committedStrokeSeq
        liveRenderInFlight = isLivePreview
        if (!isLivePreview) pendingLiveDoc = null
        renderJob = viewModelScope.launch {
            try {
                if (!immediate) delay(36L)
                if (!isLivePreview) {
                    _uiState.update { it.copy(isRendering = true) }
                }
                val lutMap = _uiState.value.luts.associateBy { it.id }
                val wireframe = _uiState.value.showFallbackWireframe
                val curState = _uiState.value
                val excludedIds = excludedOverride ?: setOfNotNull(
                    curState.activeTextEditor?.editingLayerId,
                    curState.transformingTextLayerId,
                    curState.freeTransform?.takeIf { it.docId == doc.id }?.layerId
                )
                // Hasil akhir memakai batas piksel saja (bukan batas sisi terpanjang) supaya seluruh
                // anggaran memori terpakai dan goresan tetap tajam setelah dilepas.
                val targetMaxDim = if (isLivePreview) adaptiveBudget.previewMaxDimLive else maxOf(doc.width, doc.height)
                val targetMaxPixels = if (isLivePreview) adaptiveBudget.previewMaxPixelsLive else adaptiveBudget.previewMaxPixelsHq
                if (quickPassFirst || preRenderedQuick != null) {
                    // Hasil goresan yang baru di-commit bisa langsung dipakai dari cache pratinjau
                    // tanpa composite ulang; pass HQ tetap berjalan sesudahnya.
                    val quick = preRenderedQuick ?: withContext(Dispatchers.Default) {
                        renderCompositeMutex.withLock {
                            CompositorEngine.composite(
                                doc = doc,
                                lutCatalog = lutMap,
                                maxDim = adaptiveBudget.previewMaxDimLive,
                                showFallbackWireframe = wireframe,
                                excludedLayerIds = excludedIds,
                                maxPixels = adaptiveBudget.previewMaxPixelsLive,
                                job = coroutineContext[Job]
                            )
                        }
                    }
                    if (thisRenderVersion != renderVersionCounter) return@launch
                    if (excludedIds.isEmpty()) {
                        historyPreviews.put(historySignature(doc), previewRenderKey(curState), quick)
                    }
                    // Tinta vektor pena tegas tetap dipertahankan sampai hasil HQ siap supaya
                    // goresan tidak berubah blur/bergerigi saat jari dilepas (frame "quick"
                    // memakai buffer pratinjau beresolusi lebih rendah).
                    liveInk.removeAll { it.seq <= includedStrokeSeq && !it.wantsVectorFastPath }
                    val crispOverlayRemaining = liveInk.any { it.seq <= includedStrokeSeq && it.wantsVectorFastPath }
                    if (!crispOverlayRemaining && activeStroke == null && (strokeWorkerJob?.isActive != true || includedStrokeSeq == strokeSeq)) {
                        strokeFrame.value = null
                    }
                    _uiState.update {
                        if (it.activeDocId == doc.id) it.copy(renderedPreview = quick, previewExcludedLayerIds = excludedIds) else it
                    }
                }
                val result = withContext(Dispatchers.Default) {
                    renderCompositeMutex.withLock {
                        val t0 = System.nanoTime()
                        val bmp = CompositorEngine.composite(
                            doc = doc,
                            lutCatalog = lutMap,
                            maxDim = targetMaxDim,
                            showFallbackWireframe = wireframe,
                            excludedLayerIds = excludedIds,
                            maxPixels = targetMaxPixels,
                            job = coroutineContext[Job]
                        )
                        val hist = if (isLivePreview || activeStroke != null || isHistoryStep) null else CompositorEngine.computeHistogram(bmp)
                        val dur = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)
                        val diff = if (!isLivePreview && !isHistoryStep && _uiState.value.diffHeatmapEnabled && doc.referenceComposite != null) {
                            DiffValidator.compare(bmp, doc.referenceComposite, doc.sourceFormat)
                        } else null
                        Triple(bmp, hist, Pair(dur, diff))
                    }
                }
                if (excludedIds.isEmpty()) {
                    warmProxyCache.put(doc.id, result.first)
                }
                // Buang hasil yang sudah kedaluwarsa: versi render tidak lagi yang terbaru.
                if (thisRenderVersion != renderVersionCounter) return@launch
                // Hasil gabungan menggantikan tinta dan frame goresan yang sudah termuat.
                liveInk.removeAll { it.seq <= includedStrokeSeq }
                if (activeStroke == null && (strokeWorkerJob?.isActive != true || includedStrokeSeq == strokeSeq)) {
                    strokeFrame.value = null
                }
                _uiState.update {
                    it.copy(
                        renderedPreview = if (it.activeDocId == doc.id) result.first else it.renderedPreview,
                        previewExcludedLayerIds = if (it.activeDocId == doc.id) excludedIds else it.previewExcludedLayerIds,
                        histogram = if (it.activeDocId == doc.id) (result.second ?: it.histogram) else it.histogram,
                        lastRenderMs = result.third.first,
                        diffMetrics = result.third.second ?: it.diffMetrics,
                        cacheStatuses = it.cacheStatuses + (doc.id to DocCacheStatus.READY),
                        isRendering = false
                    )
                }
                if (!isLivePreview && excludedIds.isEmpty()) {
                    rememberHistoryPreview(doc, previewRenderKey(curState), result.first)
                }
            } finally {
                if (thisRenderVersion == renderVersionCounter && _uiState.value.isRendering) {
                    _uiState.update { it.copy(isRendering = false) }
                }
                if (isLivePreview) {
                    liveRenderInFlight = false
                    val queued = pendingLiveDoc
                    if (queued != null && queued.id == _uiState.value.activeDocId) {
                        pendingLiveDoc = null
                        scheduleRenderLive(queued)
                    }
                }
            }
        }
    }

    private fun inspectorForTab(tab: DrawerTab): ActiveInspector = when (tab) {
        DrawerTab.ADJUST -> ActiveInspector.ADJUST
        DrawerTab.FILTERS -> ActiveInspector.FILTER
        DrawerTab.STYLES -> ActiveInspector.STYLE
        DrawerTab.ACTIONS -> ActiveInspector.ACTION
        DrawerTab.LAYERS, DrawerTab.ASSETS -> ActiveInspector.NONE
    }

    fun selectTab(tab: DrawerTab) {
        val leavingFilter = (_uiState.value.activeTab == DrawerTab.FILTERS) &&
            (tab != DrawerTab.FILTERS || _uiState.value.drawerExpanded)
        if (leavingFilter) cancelStudioFilterIfActive(showFeedback = false)
        _uiState.update { state ->
            if (state.activeTab == tab && state.drawerExpanded) {
                state.copy(
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    brushPickerOpen = false,
                    drawerExpanded = false,
                    drawerTall = false,
                    activeInspector = ActiveInspector.NONE
                )
            } else {
                state.copy(
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    brushPickerOpen = false,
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
                brushPickerOpen = if (opening) false else state.brushPickerOpen,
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
                brushPickerOpen = if (opening) false else state.brushPickerOpen,
                previousBrushColor = if (opening) state.activeBrushColor else state.previousBrushColor,
                toolPopoverOpen = if (opening) false else state.toolPopoverOpen,
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun toggleBrushPicker() {
        _uiState.update { state ->
            val opening = !state.brushPickerOpen
            state.copy(
                brushPickerOpen = opening,
                colorPickerOpen = if (opening) false else state.colorPickerOpen,
                toolPopoverOpen = if (opening) false else state.toolPopoverOpen,
                drawerExpanded = if (opening) false else state.drawerExpanded,
                activeInspector = if (opening) ActiveInspector.NONE else state.activeInspector
            )
        }
    }

    fun dismissBrushPicker() {
        _uiState.update {
            if (it.brushPickerOpen || it.jitterColorPickerOpen) {
                it.copy(brushPickerOpen = false, jitterColorPickerOpen = false)
            } else it
        }
    }

    fun openJitterColorPicker() {
        _uiState.update { it.copy(jitterColorPickerOpen = true) }
    }

    fun dismissJitterColorPicker() {
        _uiState.update { it.copy(jitterColorPickerOpen = false) }
    }

    fun updateBrushJitterColor(colorArgb: Int) {
        updateActiveBrushPreset { p ->
            p.copy(
                advanced = p.advanced.copy(
                    jitterColorEnabled = true,
                    jitterColorArgb = colorArgb or (0xFF shl 24)
                )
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
        if (_uiState.value.drawerExpanded) {
            cancelStudioFilterIfActive(showFeedback = false)
        }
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
        if (tool != CanvasTool.PAN) commitFreeTransform()
        if (tool != CanvasTool.BRUSH && tool != CanvasTool.ERASER && tool != CanvasTool.SMUDGE) strokePreviewCache = null
        if (tool != CanvasTool.ERASER) {
            eraserRevealCache = null
        } else {
            _uiState.value.document?.let { doc ->
                _uiState.value.selectedLayerId?.let { attachEraserReveal(null, doc, it) }
            }
        }
        cancelStudioFilterIfActive(showFeedback = false)
        val resolvedTool = when (tool) {
            CanvasTool.HAND, CanvasTool.ZOOM -> CanvasTool.PAN
            else -> tool
        }
        val groupAnchor = com.example.ui.components.groupAnchorFor(tool)
        if (groupAnchor != null) {
            val nextMap = _uiState.value.groupPrimaryTools + (groupAnchor to tool)
            _uiState.update { it.copy(groupPrimaryTools = nextMap) }
            val encoded = nextMap.entries.joinToString(",") { "${it.key.name}:${it.value.name}" }
            getApplication<Application>()
                .getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(PREF_GROUP_PRIMARY_TOOLS, encoded)
                .apply()
        }
        when (resolvedTool) {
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
            else -> {
                _uiState.update {
                    it.copy(
                        activeTool = resolvedTool,
                        toolPopoverOpen = false,
                        drawerExpanded = false,
                        activeInspector = ActiveInspector.NONE,
                        activeTextEditor = if (resolvedTool == CanvasTool.TEXT) it.activeTextEditor else null,
                        activeTextTransform = if (resolvedTool == CanvasTool.TEXT || resolvedTool == CanvasTool.PAN) it.activeTextTransform else null,
                        transformingTextLayerId = if (resolvedTool == CanvasTool.TEXT || resolvedTool == CanvasTool.PAN) it.transformingTextLayerId else null,
                        textSelectionDetached = if (resolvedTool == CanvasTool.TEXT) false else it.textSelectionDetached,
                        pendingAddTextNorm = if (resolvedTool == CanvasTool.TEXT) it.pendingAddTextNorm else null,
                        maskPaintReveal = if (resolvedTool == CanvasTool.ERASER) false else it.maskPaintReveal,
                        cloneSettingSource = if (resolvedTool == CanvasTool.CLONE) it.cloneSettingSource else false,
                        cropFrame = if (resolvedTool == CanvasTool.CROP) CropFrameState() else it.cropFrame,
                        loupe = it.loupe.copy(active = false)
                    )
                }
                when (resolvedTool) {
                    CanvasTool.TEXT -> showHud("Ketuk teks untuk memilih, ketuk kosong untuk tambah")
                    CanvasTool.BRUSH -> showHud(if (_uiState.value.brushPaintMaskMode) "Mode: Kuas Mask" else "Kuas siap · gambar di kanvas")
                    CanvasTool.FILL -> showHud("Ketuk area di kanvas untuk mengisi warna")
                    CanvasTool.MAGIC_SELECT -> showHud("Ketuk area warna yang ingin diseleksi")
                    CanvasTool.REMOVE -> showHud("Oles area yang ingin dihapus, lalu Terapkan")
                    CanvasTool.CLONE -> showHud("Ketuk Ambil Sumber untuk menentukan titik kloning")
                    CanvasTool.SPOT_HEAL -> showHud("Ketuk atau oles noda untuk menyembuhkan")
                    CanvasTool.HEALING_BRUSH -> showHud("Pilih Sumber lalu oles area untuk menyembuhkan")
                    CanvasTool.DODGE -> showHud("Dodge siap · oles untuk mencerahkan (${_uiState.value.toneRange.label})")
                    CanvasTool.BURN -> showHud("Burn siap · oles untuk menggelapkan (${_uiState.value.toneRange.label})")
                    CanvasTool.SPONGE -> showHud("Sponge siap · mode ${_uiState.value.spongeMode.label}")
                    CanvasTool.LASSO_FILL -> showHud("Tarik bebas untuk mengisi area warna")
                    CanvasTool.VECTOR -> showHud("Pen Bezier · ketuk kanvas untuk titik, tarik untuk kurva")
                    CanvasTool.CROP -> showHud("Tarik pegangan atas/bawah/kiri/kanan secara terpisah")
                    else -> Unit
                }
            }
        }
    }

    fun setShapeDrawMode(mode: ShapeDrawMode) {
        _uiState.update { it.copy(shapeDrawMode = mode, activeTool = CanvasTool.SHAPE) }
    }

    fun toggleShapeFilled() {
        _uiState.update { it.copy(shapeFilled = !it.shapeFilled) }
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

    // Choosing a colour does not count as using it: dragging the wheel would flood the recents.
    fun updateBrushColor(color: Int) {
        _uiState.update { it.copy(activeBrushColor = color) }
    }

    /** Puts a colour that was just painted or typed with at the top of the palette. */
    private fun rememberUsedColor(color: Int) {
        _uiState.update { s ->
            s.copy(recentBrushColors = (listOf(color) + s.recentBrushColors.filterNot { it == color }).take(8))
        }
    }

    fun undoRemoveStroke() {
        _uiState.update { s ->
            if (s.removeMaskPoints.isEmpty()) {
                removeStrokeHistory.clear()
                lastRemoveNorm = null
                s
            } else {
                val cutIdx = if (removeStrokeHistory.isNotEmpty()) {
                    removeStrokeHistory.removeAt(removeStrokeHistory.lastIndex).coerceIn(0, s.removeMaskPoints.size)
                } else {
                    (s.removeMaskPoints.size - 16).coerceAtLeast(0)
                }
                lastRemoveNorm = null
                s.copy(removeMaskPoints = s.removeMaskPoints.take(cutIdx))
            }
        }
    }

    fun selectLayer(id: String) {
        val editor = _uiState.value.activeTextEditor
        if (editor != null && editor.editingLayerId != id) {
            pendingSelectLayerAfterCommit = id
            commitTextEditor()
            return
        }
        if (filterPreviewLayerId != null && filterPreviewLayerId != id) {
            cancelStudioFilterIfActive(showFeedback = false)
        }
        val state = _uiState.value
        val hadTransform = state.transformingTextLayerId != null && state.transformingTextLayerId != id
        if (hadTransform) textTransformInitialDoc = null
        val selectedTextState = state.document?.layers
            ?.firstOrNull { it.id == id && it.kind == LayerKind.TYPE_LAYER }
            ?.textState
        _uiState.update {
            it.copy(
                selectedLayerId = id,
                activeTextTransform = if (hadTransform) null else it.activeTextTransform,
                transformingTextLayerId = if (hadTransform) null else it.transformingTextLayerId,
                textSelectionDetached = false,
                pendingAddTextNorm = null,
                lastUsedFontOption = selectedTextState?.fontOption ?: it.lastUsedFontOption,
                lastUsedCustomFontId = if (selectedTextState != null) selectedTextState.customFontId else it.lastUsedCustomFontId,
                lastUsedCustomFontName = if (selectedTextState != null) selectedTextState.customFontName else it.lastUsedCustomFontName,
                lastUsedFontWeight = selectedTextState?.fontWeight ?: it.lastUsedFontWeight,
                lastUsedBold = selectedTextState?.bold ?: it.lastUsedBold,
                lastUsedItalic = selectedTextState?.italic ?: it.lastUsedItalic
            )
        }
        if (selectedTextState != null) {
            persistLastUsedFont(
                selectedTextState.fontOption,
                selectedTextState.customFontId,
                selectedTextState.customFontName,
                selectedTextState.fontWeight,
                selectedTextState.bold,
                selectedTextState.italic
            )
        }
    }

    fun toggleLayerVisibility(id: String) {
        mutateDocument(recordUndo = true, immediate = true, invalidationType = com.example.engine.render.DocumentInvalidationManager.InvalidationType.VISIBILITY_DIRTY) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(visible = !it.visible) else it })
        }
        val nowVisible = _uiState.value.document?.layers?.firstOrNull { it.id == id }?.visible == true
        recordActionIfActive(if (nowVisible) "Show Layer" else "Hide Layer", "Vis ", ActionOp.SetLayerVisibility(nowVisible), if (nowVisible) "Visible" else "Hidden", targetLayerId = id)
    }

    fun updateLayerOpacity(id: String, opacity: Float, recordUndo: Boolean = false) {
        val clamped = opacity.coerceIn(0f, 1f)
        mutateDocument(recordUndo = recordUndo, invalidationType = com.example.engine.render.DocumentInvalidationManager.InvalidationType.BLEND_DIRTY) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(opacity = clamped) else it })
        }
        if (recordUndo) {
            recordActionIfActive("Layer Opacity", "Opct", ActionOp.SetLayerOpacity(clamped), "${(clamped * 100).toInt()}%", targetLayerId = id)
        }
    }

    fun updateLayerBlendMode(id: String, mode: BlendMode) {
        mutateDocument(recordUndo = true, immediate = true, invalidationType = com.example.engine.render.DocumentInvalidationManager.InvalidationType.BLEND_DIRTY) { doc ->
            doc.copy(layers = doc.layers.map { if (it.id == id) it.copy(blendMode = mode) else it })
        }
        val op = _uiState.value.document?.layers?.firstOrNull { it.id == id }?.opacity ?: 1f
        recordActionIfActive("Blend Mode", "Md  ", ActionOp.SetTopBlendMode(mode, op), mode.displayName, targetLayerId = id)
        showHud("Blend · ${mode.displayName}")
    }

    fun toggleLayerClip(id: String) {
        mutateDocument(recordUndo = true, immediate = true, invalidationType = com.example.engine.render.DocumentInvalidationManager.InvalidationType.BLEND_DIRTY) { doc ->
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
        getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(PREF_BACKDROP_MODE, mode.name)
            .apply()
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
        if (target.kind == LayerKind.TYPE_LAYER && target.textState != null) {
            mutateDocument(recordUndo = true, immediate = true) { d ->
                d.copy(layers = d.layers.map { l ->
                    if (l.id != targetId) l
                    else l.copy(textState = l.textState?.copy(
                        scaleX = (l.textState.scaleX * if (horizontal) -1f else 1f),
                        scaleY = (l.textState.scaleY * if (horizontal) 1f else -1f)
                    ))
                })
            }
            showHud(if (horizontal) "Teks dibalik horizontal" else "Teks dibalik vertikal")
            return
        }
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
        recordActionIfActive(if (horizontal) "Flip Horizontal" else "Flip Vertical", if (horizontal) "FlpH" else "FlpV", ActionOp.FlipLayer(horizontal), targetLayerId = targetId)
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
        recordActionIfActive("Merge Down", "Mrg2", ActionOp.MergeDown, targetLayerId = bottom.id)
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
            com.example.engine.model.LayerTreeOps.moveLayerOrder(doc, id, delta)
        }
        recordActionIfActive(if (delta >= 0) "Move Layer Up" else "Move Layer Down", "Move", ActionOp.MoveLayerOrder(delta), "${delta}", targetLayerId = id)
    }

    fun deleteSelectedLayer() {
        val sel = _uiState.value.selectedLayerId ?: return
        val delName = _uiState.value.document?.layers?.firstOrNull { it.id == sel }?.name
        mutateDocument(recordUndo = true, immediate = true) { doc ->
            if (doc.layers.size <= 1) {
                showHud("Keep at least 1 base layer")
                return@mutateDocument doc
            }
            val nextDoc = com.example.engine.model.LayerTreeOps.deleteLayer(doc, sel)
            if (nextDoc.layers.isEmpty()) {
                showHud("Keep at least 1 base layer")
                return@mutateDocument doc
            }
            _uiState.update { it.copy(selectedLayerId = nextDoc.layers.lastOrNull()?.id) }
            nextDoc
        }
        recordActionIfActive("Delete Layer", "Dlt ", ActionOp.DeleteLayer(delName), delName.orEmpty(), targetLayerId = sel)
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
        recordActionIfActive("New Layer", "Mk  ", ActionOp.AddBlankLayer(newLayer.name), newLayer.name, targetLayerId = newLayer.id)
        showHud("Layer kosong ditambahkan di atas")
    }

    fun addSolidColorLayer() {
        val state = _uiState.value
        val newLayer = LayerNode(
            name = "Warna Solid",
            kind = LayerKind.SOLID_COLOR,
            solidColor = state.activeBrushColor,
            blendMode = BlendMode.NORMAL,
            opacity = state.activeBrushOpacity.coerceIn(0.05f, 1f)
        )
        mutateDocument(recordUndo = true, immediate = true) { d ->
            d.copy(layers = d.layers + newLayer)
        }
        _uiState.update { it.copy(selectedLayerId = newLayer.id, activeTab = DrawerTab.LAYERS, drawerExpanded = true) }
        recordActionIfActive("Solid Color Layer", "Solid", ActionOp.AddSolidColorLayer(newLayer.solidColor, newLayer.opacity, newLayer.blendMode), newLayer.name, targetLayerId = newLayer.id)
        showHud("Layer warna solid ditambahkan")
    }

    fun duplicateSelectedLayer() {
        val state = _uiState.value
        val doc = state.document ?: return
        val target = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: doc.layers.lastOrNull() ?: return
        val (nextDoc, newId) = com.example.engine.model.LayerTreeOps.duplicateLayer(doc, target.id)
        if (nextDoc === doc) return
        pushHistory(doc, "Duplikat layer")
        syncDocInState(nextDoc, markDirty = true) { it.copy(selectedLayerId = newId) }
        scheduleRender(nextDoc, immediate = true)
        val copied = nextDoc.layers.firstOrNull { it.id == newId }
        recordActionIfActive("Duplicate Layer", "Dplc", ActionOp.DuplicateLayer("Copy"), copied?.name.orEmpty(), targetLayerId = newId)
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
            if (recordUndo) {
                val params = _uiState.value.document?.layers?.firstOrNull { it.id == targetId }?.adjustment
                if (params != null) recordActionIfActive("Adjustment", "Adj ", ActionOp.ApplyAdjustmentLayer(params), "Adjust", targetLayerId = targetId)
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
            recordActionIfActive("Adjustment", "Adj ", ActionOp.ApplyAdjustmentLayer(newLayer.adjustment ?: AdjustmentParams()), "Adjust", targetLayerId = newLayer.id)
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

    private fun resolveStyleTargetLayerId(doc: KromaDocument): String? {
        val sel = doc.layers.firstOrNull { it.id == _uiState.value.selectedLayerId }
        if (sel != null && sel.kind != LayerKind.GROUP && sel.kind != LayerKind.ADJUSTMENT) return sel.id
        return doc.layers.lastOrNull {
            it.kind == LayerKind.TYPE_LAYER || it.kind == LayerKind.RASTER || it.kind == LayerKind.SMART_OBJECT
        }?.id
    }

    fun updateSelectedStyle(recordUndo: Boolean = false, transform: (LayerStyleSpec) -> LayerStyleSpec) {
        val doc = _uiState.value.document ?: return
        val targetId = resolveStyleTargetLayerId(doc) ?: return
        mutateDocument(recordUndo = recordUndo) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id != targetId) l else {
                    val nextStyle = transform(l.style)
                    val active = nextStyle.hasAnyActive()
                    l.copy(
                        style = nextStyle,
                        effectsVisible = if (active) true else l.effectsVisible,
                        appliedStyleId = if (active) l.appliedStyleId else null,
                        appliedStyleName = when {
                            !active -> null
                            l.appliedStyleName != null -> l.appliedStyleName
                            else -> "Kustom FX"
                        },
                        stylesExpanded = if (active) true else l.stylesExpanded
                    )
                }
            })
        }
    }

    private var styleColorEditUndoDoc: KromaDocument? = null

    fun beginStyleColorEdit() {
        if (styleColorEditUndoDoc == null) {
            styleColorEditUndoDoc = _uiState.value.document
        }
    }

    fun commitStyleColorEdit() {
        val previous = styleColorEditUndoDoc
        styleColorEditUndoDoc = null
        if (previous != null) {
            pushHistory(previous, "Ubah Warna Style")
        }
    }

    fun applyImportedStyle(preset: ImportedLayerStyle) {
        val doc = _uiState.value.document
        if (doc != null) {
            val targetId = resolveStyleTargetLayerId(doc)
            if (targetId != null) {
                mutateDocument(recordUndo = true) { d ->
                    d.copy(layers = d.layers.map { l ->
                        if (l.id == targetId) {
                            l.copy(
                                style = preset.spec,
                                fill = preset.spec.fillOpacity ?: l.fill,
                                appliedStyleId = preset.id,
                                appliedStyleName = preset.name,
                                stylesExpanded = true,
                                effectsVisible = true
                            )
                        } else l
                    })
                }
            }
        }
        val now = System.currentTimeMillis()
        _uiState.update { s ->
            val updated = s.importedStyles.map { if (it.id == preset.id) it.copy(lastUsedAtMs = now) else it }
            persistStylesAsync(updated)
            s.copy(importedStyles = updated)
        }
        recordActionIfActive(
            name = "Apply Style: ${preset.name}",
            eventId = "setd",
            op = ActionOp.ApplyLayerStyle(preset.name, preset.spec),
            paramsSummary = preset.spec.summaryLabels().joinToString(" · ").ifBlank { preset.name }
        )
        showHud("Gaya diterapkan: ${preset.name}")
    }

    fun toggleLayerStylesExpanded(layerId: String) {
        val doc = _uiState.value.document ?: return
        val next = doc.copy(layers = doc.layers.map { l ->
            if (l.id == layerId) l.copy(stylesExpanded = !l.stylesExpanded) else l
        })
        syncDocInState(next, markDirty = false)
    }

    fun toggleLayerEffectsVisible(layerId: String) {
        mutateDocument(recordUndo = true) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == layerId) l.copy(effectsVisible = !l.effectsVisible) else l
            })
        }
    }

    fun toggleLayerEffect(layerId: String, effectKey: String) {
        mutateDocument(recordUndo = true) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id != layerId) l else {
                    val s = l.style
                    val nextStyle = when (effectKey) {
                        "sofi" -> s.copy(colorOverlayEnabled = !s.colorOverlayEnabled)
                        "grfl" -> s.copy(gradientOverlayEnabled = !s.gradientOverlayEnabled)
                        "pat" -> s.copy(patternOverlayEnabled = !s.patternOverlayEnabled)
                        "frfx" -> s.copy(strokeEnabled = !s.strokeEnabled)
                        "drsh" -> s.copy(dropShadowEnabled = !s.dropShadowEnabled)
                        "irsh" -> s.copy(innerShadowEnabled = !s.innerShadowEnabled)
                        "orgl" -> s.copy(outerGlowEnabled = !s.outerGlowEnabled)
                        "irgl" -> s.copy(innerGlowEnabled = !s.innerGlowEnabled)
                        "ebbl" -> s.copy(bevelEmbossDeclared = !s.bevelEmbossDeclared)
                        "satin" -> s.copy(satinEnabled = !s.satinEnabled)
                        "blend" -> s.copy(blendIfThisBlack = 0f, blendIfThisWhite = 1f, blendIfUnderBlack = 0f, blendIfUnderWhite = 1f)
                        else -> s
                    }
                    val active = nextStyle.hasAnyActive()
                    l.copy(
                        style = nextStyle,
                        appliedStyleId = if (active) l.appliedStyleId else null,
                        appliedStyleName = if (active) l.appliedStyleName else null
                    )
                }
            })
        }
    }

    fun clearLayerStyle(layerId: String) {
        mutateDocument(recordUndo = true) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == layerId) {
                    l.copy(
                        style = LayerStyleSpec(),
                        appliedStyleId = null,
                        appliedStyleName = null,
                        effectsVisible = true
                    )
                } else l
            })
        }
        showHud("Style layer dihapus")
    }

    fun openStylesForLayer(layerId: String) {
        _uiState.update {
            it.copy(
                selectedLayerId = layerId,
                selectionLayerSelected = false,
                activeTab = DrawerTab.STYLES,
                activeInspector = ActiveInspector.STYLE,
                drawerExpanded = true
            )
        }
    }

    fun selectActionSet(id: String) {
        _uiState.update { it.copy(activeActionSetId = id, selectedActionStepId = null) }
    }

    fun toggleActionStepEnabled(setId: String, stepId: String) {
        _uiState.update { s ->
            val nextSets = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(enabled = !st.enabled) else st
                })
            }
            persistActionsAsync(nextSets)
            s.copy(actionSets = nextSets)
        }
    }

    private fun isActionPlaybackBusy(): Boolean {
        if (actionRunJob?.isActive == true) {
            showHud("Action masih berjalan. Tekan Stop untuk menghentikan.")
            return true
        }
        return false
    }

    /**
     * Runs action playback off the main thread so heavy steps (Content-Aware Fill, filters, big layers)
     * never freeze the UI / trigger ANR. Progress and final state are published through StateFlow
     * (thread-safe CAS updates); document sync and render scheduling happen back on Main after withContext.
     */
    private fun <T> launchActionPlayback(
        initialLabel: String,
        work: (reportProgress: (Int, Int, String) -> Unit) -> T,
        applyResult: (T) -> Unit,
        hudForResult: (T) -> String? = { null },
        onFailure: (Throwable) -> Unit = { t ->
            showHud("Action gagal: ${t.message ?: t.javaClass.simpleName}")
        }
    ) {
        ActionRunner.cancelRequested = false
        _uiState.update { it.copy(activePlaybackStepLabel = initialLabel, actionPlaybackReport = null) }
        actionRunJob = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.Default) {
                    work { currentIdx, total, stepName ->
                        val label = if (currentIdx > 0 && total > 0) "$currentIdx/$total · $stepName" else stepName
                        _uiState.update { s -> s.copy(activePlaybackStepLabel = label) }
                    }
                }
                applyResult(result)
                hudForResult(result)?.let { showHud(it) }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                _uiState.update { it.copy(activePlaybackStepLabel = null) }
                throw ce
            } catch (t: Throwable) {
                _uiState.update { it.copy(activePlaybackStepLabel = null) }
                onFailure(t)
            }
        }
    }

    fun runActionSet(setId: String, fromStepId: String? = null) {
        if (isActionPlaybackBusy()) return
        val state = _uiState.value
        val doc = state.document ?: return
        val set = state.actionSets.firstOrNull { it.id == setId } ?: return
        pushHistory(doc, "Run Action: ${set.name}")
        val activeLayerId = state.selectedLayerId
        val initialSelection = state.selectionState
        launchActionPlayback(
            initialLabel = set.name,
            work = { reportProgress ->
                ActionRunner.executeSet(
                    doc = doc,
                    set = set,
                    fromStepId = fromStepId,
                    activeLayerId = activeLayerId,
                    initialSelection = initialSelection,
                    onProgress = reportProgress,
                    resetCancel = false
                )
            },
            applyResult = { result ->
                syncDocInState(result.document, markDirty = true) { s ->
                    val nextSets = s.actionSets.map { if (it.id == setId) result.updatedSet else it }
                    s.copy(
                        actionSets = nextSets,
                        actionPlaybackReport = result.report,
                        activePlaybackStepLabel = null,
                        selectionState = if (result.selectionChanged) result.updatedSelection else s.selectionState
                    )
                }
                scheduleRender(result.document, immediate = true)
            },
            hudForResult = { result ->
                val rep = result.report
                when {
                    rep.hasFailure -> "Error di '${rep.failedStepName}': ${rep.failureReason}"
                    rep.stoppedEarly -> "Action dihentikan · ${rep.executedSteps.size} langkah selesai"
                    rep.skippedSteps.isNotEmpty() -> "Selesai · ${rep.executedSteps.size} sukses, ${rep.skippedSteps.size} dilewati"
                    else -> "Action selesai (${rep.executedSteps.size} langkah · ${rep.totalDurationMs} ms)"
                }
            }
        )
    }

    fun runSingleActionStep(setId: String, stepId: String) {
        if (isActionPlaybackBusy()) return
        val state = _uiState.value
        val doc = state.document ?: return
        val set = state.actionSets.firstOrNull { it.id == setId } ?: return
        pushHistory(doc, "Run Step")
        val activeLayerId = state.selectedLayerId
        val initialSelection = state.selectionState
        launchActionPlayback(
            initialLabel = set.steps.firstOrNull { it.id == stepId }?.name ?: "Langkah",
            work = { _ ->
                ActionRunner.executeSingleStep(
                    doc = doc,
                    set = set,
                    stepId = stepId,
                    activeLayerId = activeLayerId,
                    initialSelection = initialSelection,
                    resetCancel = false
                )
            },
            applyResult = { result ->
                syncDocInState(result.document, markDirty = true) { s ->
                    val nextSets = s.actionSets.map { if (it.id == setId) result.updatedSet else it }
                    s.copy(
                        actionSets = nextSets,
                        actionPlaybackReport = result.report,
                        activePlaybackStepLabel = null,
                        selectionState = if (result.selectionChanged) result.updatedSelection else s.selectionState
                    )
                }
                scheduleRender(result.document, immediate = true)
            },
            hudForResult = { result ->
                if (result.report.hasFailure) "Error: ${result.report.failureReason}" else null
            }
        )
    }

    fun selectBrush(id: String) {
        _uiState.update { s ->
            val chosen = s.brushes.firstOrNull { it.id == id }
            if (chosen == null) s.copy(activeBrushId = id)
            else s.copy(
                activeBrushId = chosen.id,
                activeBrushSizePx = chosen.diameterPx.coerceIn(1f, 80f),
                activeBrushOpacity = chosen.opacity.coerceIn(0.05f, 1f),
                brushHardness = chosen.hardness.coerceIn(0.05f, 1f),
                brushSpacing = chosen.spacing.coerceIn(0.02f, 1f),
                brushScatter = chosen.scatter.coerceIn(0f, 1f)
            )
        }
        _uiState.value.brushes.firstOrNull { it.id == id }?.let { showHud("Kuas: ${it.name}") }
    }

    private fun persistBrushesAsync(brushes: List<BrushTipPreset>) {
        brushesPersister.submit(brushes.toList())
    }

    fun updateBrushSearchQuery(q: String) {
        _uiState.update { it.copy(brushSearchQuery = q) }
    }

    fun updateBrushScatter(v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) it.copy(scatter = clamped) else it }
            persistBrushesAsync(updated)
            s.copy(brushScatter = clamped, brushes = updated)
        }
    }

    fun updateActiveBrushPreset(transform: (BrushTipPreset) -> BrushTipPreset) {
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) transform(it) else it }
            persistBrushesAsync(updated)
            s.copy(brushes = updated)
        }
    }

    fun resetActiveBrush() {
        _uiState.update { s ->
            val active = s.brushes.firstOrNull { it.id == s.activeBrushId } ?: return@update s
            val factory = StudioPresets.builtInBrushes().firstOrNull { it.id == active.id }
            val resetPreset = if (factory != null) {
                factory
            } else {
                active.copy(
                    hardness = 0.9f,
                    spacing = 0.05f,
                    opacity = 1f,
                    scatter = 0f,
                    advanced = com.example.engine.model.BrushAdvancedSettings.DEFAULT
                )
            }
            val updated = s.brushes.map { if (it.id == active.id) resetPreset else it }
            persistBrushesAsync(updated)
            s.copy(
                brushes = updated,
                activeBrushSizePx = resetPreset.diameterPx.coerceIn(1f, 80f),
                activeBrushOpacity = resetPreset.opacity.coerceIn(0.05f, 1f),
                brushHardness = resetPreset.hardness.coerceIn(0.05f, 1f),
                brushSpacing = resetPreset.spacing.coerceIn(0.02f, 1f),
                brushScatter = resetPreset.scatter.coerceIn(0f, 1f)
            )
        }
        showHud("Pengaturan kuas direset")
    }

    fun createCustomBrush(name: String) {
        val state = _uiState.value
        val activePreset = state.brushes.firstOrNull { it.id == state.activeBrushId }
        val clean = name.trim().ifBlank { "Kuas Kustom ${state.brushes.count { !it.isBuiltIn } + 1}" }
        val preset = BrushTipPreset(
            id = "brush_u_${java.util.UUID.randomUUID().toString().take(8)}",
            name = clean,
            diameterPx = state.activeBrushSizePx.coerceIn(1f, 200f),
            hardness = state.brushHardness.coerceIn(0.05f, 1f),
            spacing = state.brushSpacing.coerceIn(0.02f, 1f),
            opacity = state.activeBrushOpacity.coerceIn(0.05f, 1f),
            scatter = state.brushScatter.coerceIn(0f, 1f),
            tier = if (state.brushScatter > 0.05f) CompatibilityTier.EMULATED else CompatibilityTier.NATIVE_GPU,
            source = "Kustom",
            category = "Kustom",
            styleKind = activePreset?.styleKind ?: com.example.engine.model.BrushStyleKind.TAPER_PEN,
            aspectRatio = activePreset?.aspectRatio ?: 1f,
            nibAngleDeg = activePreset?.nibAngleDeg ?: 38f,
            taperAmount = activePreset?.taperAmount ?: 0.5f,
            grainStrength = activePreset?.grainStrength ?: 0f,
            bleedAmount = activePreset?.bleedAmount ?: 0f,
            isBuiltIn = false
        )
        _uiState.update { s ->
            val next = listOf(preset) + s.brushes
            persistBrushesAsync(next)
            s.copy(brushes = next, activeBrushId = preset.id)
        }
        showHud("Kuas '$clean' disimpan")
    }

    fun duplicateBrush(id: String) {
        val src = _uiState.value.brushes.firstOrNull { it.id == id } ?: return
        val copy = src.copy(
            id = "brush_c_${java.util.UUID.randomUUID().toString().take(8)}",
            name = "${src.name} (Kustom)",
            source = "Kustom",
            category = "Kustom",
            isBuiltIn = false
        )
        _uiState.update { s ->
            val next = listOf(copy) + s.brushes
            persistBrushesAsync(next)
            s.copy(brushes = next, activeBrushId = copy.id)
        }
        showHud("Kuas diduplikasi: ${copy.name}")
    }

    fun renameBrush(id: String, newName: String) {
        val clean = newName.trim().ifBlank { return }
        _uiState.update { s ->
            val next = s.brushes.map { if (it.id == id) it.copy(name = clean) else it }
            persistBrushesAsync(next)
            s.copy(brushes = next)
        }
        showHud("Nama kuas diubah: $clean")
    }

    fun deleteBrush(id: String) {
        val cur = _uiState.value.brushes
        if (cur.size <= 1) {
            showHud("Minimal 1 kuas harus tersisa")
            return
        }
        _uiState.update { s ->
            val next = s.brushes.filterNot { it.id == id }
            persistBrushesAsync(next)
            val nextActive = if (s.activeBrushId == id) next.first().id else s.activeBrushId
            s.copy(brushes = next, activeBrushId = nextActive)
        }
        showHud("Kuas dihapus")
    }

    fun importBrushesUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val name = queryDisplayName(context, uri) ?: "brushes.abr"
            val ext = name.substringAfterLast('.', "").lowercase()
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                showHud("Gagal membaca $name")
                return@launch
            }
            val result = withContext(Dispatchers.Default) {
                if (ext == "json") {
                    ActionStyleLibraryRepository.deserializeBrushesJson(String(bytes, Charsets.UTF_8))
                } else {
                    AbrParser.parse(name, bytes)
                }
            }
            result.onSuccess { tips ->
                if (tips.isEmpty()) {
                    showHud("Tidak ada kuas ditemukan di $name")
                } else {
                    _uiState.update { s ->
                        val next = tips + s.brushes
                        persistBrushesAsync(next)
                        val first = tips.firstOrNull()
                        if (first == null) {
                            s.copy(brushes = next)
                        } else {
                            s.copy(
                                brushes = next,
                                activeBrushId = first.id,
                                activeBrushSizePx = first.diameterPx.coerceIn(1f, 80f),
                                activeBrushOpacity = first.opacity.coerceIn(0.05f, 1f),
                                brushHardness = first.hardness.coerceIn(0.05f, 1f),
                                brushSpacing = first.spacing.coerceIn(0.02f, 1f),
                                brushScatter = first.scatter.coerceIn(0f, 1f)
                            )
                        }
                    }
                    showHud("Impor berhasil · ${tips.size} kuas dari $name")
                }
            }.onFailure { err ->
                showHud("Gagal impor kuas: ${err.message}")
            }
        }
    }

    fun exportBrushesAbrToUri(context: Context, uri: Uri, singleBrushId: String? = null) {
        viewModelScope.launch {
            val targets = if (singleBrushId != null) {
                _uiState.value.brushes.filter { it.id == singleBrushId }
            } else {
                _uiState.value.brushes
            }
            if (targets.isEmpty()) {
                showHud("Tidak ada kuas untuk diekspor")
                return@launch
            }
            val report = AbrWriter.exportAbr(targets)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(report.bytes)
                        it.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            showHud(
                when {
                    !ok -> "Gagal mengekspor .abr"
                    report.skippedItems.isNotEmpty() -> "Ekspor .abr · ${report.exportedCount} kuas (${report.skippedItems.size} catatan)"
                    else -> "Ekspor .abr · ${report.exportedCount} kuas tersimpan"
                }
            )
        }
    }

    fun exportBrushesJsonToUri(context: Context, uri: Uri, singleBrushId: String? = null) {
        viewModelScope.launch {
            val targets = if (singleBrushId != null) {
                _uiState.value.brushes.filter { it.id == singleBrushId }
            } else {
                _uiState.value.brushes
            }
            if (targets.isEmpty()) {
                showHud("Tidak ada kuas untuk diekspor")
                return@launch
            }
            val raw = ActionStyleLibraryRepository.serializeBrushesJson(targets)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(raw.toByteArray(Charsets.UTF_8))
                        it.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            showHud(if (ok) "Ekspor .json · ${targets.size} kuas lengkap" else "Gagal mengekspor .json")
        }
    }

    fun toggleMaskPaintMode() {
        _uiState.update { it.copy(maskPaintReveal = !it.maskPaintReveal) }
        showHud(if (_uiState.value.maskPaintReveal) "Mask: Reveal (White)" else "Mask: Hide (Black)")
    }

    /** Starts a real smooth brush/eraser/smudge stroke (or mask stroke when Mask mode is enabled). */
    fun beginBrushStroke(normX: Float, normY: Float, pressure: Float = 1f, timestampMs: Long = 0L) {
        val ts = if (timestampMs > 0L) timestampMs else System.currentTimeMillis()
        val state = _uiState.value
        if (state.isReturningHome) return
        val doc = state.document ?: return
        com.example.engine.render.DocumentInvalidationManager.submit(doc.id, com.example.engine.render.DocumentInvalidationManager.InvalidationType.PIXEL_DIRTY)
        val sx = normX.coerceIn(0f, 1f)
        val sy = normY.coerceIn(0f, 1f)
        val p = pressure.coerceIn(0.05f, 1f)
        strokePredictor = com.example.engine.brush.MotionPredictor()
        strokePredictor?.reset()
        strokeAnchorNorm = sx to sy
        lastStrokeNorm = sx to sy
        strokeUndoRecorded = false
        brushStabilizerEngine.reset(sx, sy, ts)
        if (state.brushPaintMaskMode || state.selectionLayerSelected) {
            pushHistory(doc)
            strokeUndoRecorded = true
            resetMaskStrokeBuffer()
            paintMaskSegment(sx, sy, sx, sy)
            return
        }
        // Riwayat undo dicatat saat commit, sehingga goresan yang batal tidak meninggalkan jejak.
        val targetDoc = ensurePaintableLayer(doc, state.selectedLayerId)
        val selectedId = _uiState.value.selectedLayerId
        val targetIdx = targetDoc.layers.indexOfFirst { it.id == selectedId && it.kind == LayerKind.RASTER }
            .takeIf { it >= 0 }
            ?: targetDoc.layers.indexOfLast { it.kind == LayerKind.RASTER }
        if (targetIdx < 0) return
        val layer = targetDoc.layers[targetIdx]
        val preset = state.brushes.firstOrNull { it.id == state.activeBrushId }
            ?: BrushTipPreset("fallback", "Dip Pen", 6f, 0.94f, 0.03f, 1f)
        val params = com.example.engine.brush.StrokeParams(
            docWidth = targetDoc.width,
            docHeight = targetDoc.height,
            preset = preset,
            colorArgb = state.activeBrushColor,
            opacity = state.activeBrushOpacity.coerceIn(0.02f, 1f),
            hardness = state.brushHardness.coerceIn(0.05f, 1f),
            spacing = state.brushSpacing.coerceIn(0.02f, 1f),
            scatter = state.brushScatter.coerceIn(0f, 1f),
            sizePx = state.activeBrushSizePx.coerceIn(1f, 200f),
            flow = state.brushFlow.coerceIn(0.05f, 1f),
            isEraser = state.activeTool == CanvasTool.ERASER,
            isSmudge = state.activeTool == CanvasTool.SMUDGE,
            alphaLock = layer.alphaLock,
            ruler = state.drawingRuler,
            stabilizer = state.brushStabilizer
        )
        activeStroke?.let { endBrushStroke() }
        val seq = ++strokeSeq
        var ink: com.example.engine.brush.LiveInkStroke? = null
        if (layer.visible && com.example.engine.brush.LiveInkStroke.supports(params)) {
            ink = com.example.engine.brush.LiveInkStroke(seq, targetDoc.id, params, layer.opacity * layer.fill)
            ink.begin(sx, sy, p, ts)
            if (params.isEraser) attachEraserReveal(ink, targetDoc, layer.id)
            liveInk.add(ink)
            strokeFrame.value = null
        }
        val run = StrokeRun(
            seq, targetDoc.id, layer.id, params,
            kotlinx.coroutines.channels.Channel(capacity = 128, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST),
            ink
        )
        activeStroke = run
        run.commands.trySend(StrokeCmd.Sample(sx, sy, p, ts))
        val previous = strokeWorkerJob
        strokeWorkerJob = viewModelScope.launch(brushStrokeDispatcher) {
            previous?.join()
            runStrokeWorker(run)
        }
    }

    /** Continues the active stroke smoothly from the previous normalized point. */
    fun continueBrushStroke(normX: Float, normY: Float, pressure: Float = 1f, timestampMs: Long = 0L) {
        val ts = if (timestampMs > 0L) timestampMs else System.currentTimeMillis()
        val state = _uiState.value
        val doc = state.document ?: return
        val rawX = normX.coerceIn(0f, 1f)
        val rawY = normY.coerceIn(0f, 1f)
        if (state.brushPaintMaskMode || state.selectionLayerSelected) {
            val prev = lastStrokeNorm ?: (rawX to rawY)
            val anchor = strokeAnchorNorm ?: prev
            val stab = state.brushStabilizer
            val (inX, inY) = if (state.drawingRuler.type == DrawingRulerType.OFF &&
                (stab.isSmoothingActive || stab.forceFadeEnabled)
            ) {
                brushStabilizerEngine.advance(rawX, rawY, stab, ts) ?: return
            } else {
                rawX to rawY
            }
            val (cx, cy) = RulerGeometry.snapStrokePoint(
                ruler = state.drawingRuler,
                startNormX = anchor.first,
                startNormY = anchor.second,
                curNormX = inX,
                curNormY = inY,
                docW = doc.width,
                docH = doc.height
            )
            lastStrokeNorm = cx to cy
            strokePredictor?.update(rawX, rawY, ts)
            paintMaskSegment(prev.first, prev.second, cx, cy)
            return
        }
        // Tinta diperbarui langsung; pengecatan bitmap berjalan di worker.
        val run = activeStroke ?: return
        val p = pressure.coerceIn(0.05f, 1f)
        run.ink?.add(rawX, rawY, p, ts)
        strokePredictor?.update(rawX, rawY, ts)
        run.commands.trySend(StrokeCmd.Sample(rawX, rawY, p, ts))
    }

    /** Menutup goresan; worker mengecat dan meng-commit di belakang. */
    fun endBrushStroke() {
        activeStroke?.let { run ->
            run.ink?.finish()
            run.commands.trySend(StrokeCmd.End)
            run.commands.close()
        }
        activeStroke = null
        lastStrokeNorm = null
        strokeAnchorNorm = null
        strokeUndoRecorded = false
        smudgeSampleColor = Color.TRANSPARENT
        brushStabilizerEngine.clear()
        strokePredictor?.invalidate()
        strokePredictor = null
        resetMaskStrokeBuffer()
        _uiState.value.document?.let { com.example.engine.render.DocumentInvalidationManager.submit(it.id, com.example.engine.render.DocumentInvalidationManager.InvalidationType.PIXEL_DIRTY) }
    }

    /** Lepas buffer mask goresan aktif tanpa me-recycle, karena dokumen masih merujuknya. */
    private fun resetMaskStrokeBuffer() {
        maskStrokeBitmap = null
        maskStrokeDocId = null
        maskStrokeLayerId = null
        maskStrokeSource = null
    }

    /** Membatalkan goresan yang sedang berjalan tanpa commit. */
    private fun abortStrokeWorker() {
        activeStroke?.let { run ->
            run.cancelled = true
            run.commands.close()
            run.ink?.let { liveInk.remove(it) }
        }
        activeStroke = null
        pendingStrokeFrame.set(null)
        strokeFrame.value = null
        strokePredictor?.invalidate()
        strokePredictor = null
        resetMaskStrokeBuffer()
    }

    private fun rollbackInitialStroke() {
        val doc = _uiState.value.document
        val shouldRollback = strokeUndoRecorded && doc != null
        strokeUndoRecorded = false
        if (shouldRollback && doc != null) {
            val stack = undoStackFor(doc.id)
            if (stack.isNotEmpty()) {
                val prev = stack.removeLast()
                val labels = historyLabelsFor(doc.id)
                if (labels.size > 1) labels.removeAt(labels.lastIndex)
                syncDocInState(prev, markDirty = stack.isNotEmpty())
                scheduleRender(prev, immediate = true)
            }
        }
    }

    /**
     * Rolls back the initial accidental dab when a user holds the Brush tool still
     * to trigger the long-press Pipet (Eyedropper), leaving zero dot and clean history.
     */
    fun cancelBrushStrokeForLoupe() {
        abortStrokeWorker()
        lastStrokeNorm = null
        strokeAnchorNorm = null
        smudgeSampleColor = Color.TRANSPARENT
        brushStabilizerEngine.clear()
        rollbackInitialStroke()
    }

    /** Cancels the active stroke and rolls back any partially applied pixels. */
    fun cancelBrushStroke() {
        abortStrokeWorker()
        strokePreviewJob?.cancel()
        strokePreviewJob = null
        lastStrokeNorm = null
        strokeAnchorNorm = null
        smudgeSampleColor = Color.TRANSPARENT
        brushStabilizerEngine.clear()
        rollbackInitialStroke()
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

    private suspend fun runStrokeWorker(
        run: StrokeRun
    ) {
        if (run.cancelled) return
        val channel = run.commands
        // Ambil bitmap layer setelah goresan sebelumnya ter-commit.
        val startLayer = _uiState.value.openDocuments.firstOrNull { it.id == run.docId }
            ?.layers?.firstOrNull { it.id == run.layerId }
        val original = startLayer?.bitmap?.takeIf { !it.isRecycled }
        run.source = startLayer?.bitmap
        // Layer yang terpotong/bergeser diletakkan di posisi aslinya, bukan diregangkan.
        val base = if (startLayer != null && original != null) {
            com.example.engine.retouch.FreeTransformRenderer.materialize(
                startLayer, original, run.params.docWidth, run.params.docHeight
            )
        } else original
        if (startLayer == null) {
            withContext(Dispatchers.Main.immediate) { run.ink?.let { liveInk.remove(it) } }
            return
        }
        val session = com.example.engine.brush.BrushStrokeSession(run.params, base, sourceOwned = base !== original)
        var started = false
        var finished = false
        var previewPrepared = false
        var preview: com.example.engine.brush.StrokePreview? = null
        val dirty = android.graphics.RectF()
        val pendingDirty = android.graphics.RectF()
        var lastFallbackMs = 0L
        // Interval frame fallback menyesuaikan lama composite supaya worker tetap sempat mengecat.
        var fallbackIntervalMs = 8L
        try {
            loop@ while (true) {
                val received = channel.receiveCatching()
                if (received.isClosed) break@loop
                var cmd: StrokeCmd? = received.getOrNull()
                var end = false
                while (cmd != null) {
                    when (cmd) {
                        is StrokeCmd.Sample -> {
                            run.samples.add(Triple(cmd.x, cmd.y, cmd.pressure))
                            if (!started) {
                                session.begin(cmd.x, cmd.y, cmd.pressure, cmd.timestampMs)
                                started = true
                            } else {
                                session.add(cmd.x, cmd.y, cmd.pressure, cmd.timestampMs)
                            }
                        }
                        StrokeCmd.End -> end = true
                    }
                    if (end) break
                    cmd = channel.tryReceive().getOrNull()
                }
                coroutineContext.ensureActive()
                if (end && !finished && started) {
                    session.finish()
                    finished = true
                }
                // Siapkan cache bawah/atas juga untuk mode LiveInkStroke supaya frame commit siap.
                if (started && !previewPrepared && !run.cancelled) {
                    previewPrepared = true
                    preview = prepareStrokePreview()
                }
                if (started && run.ink == null && !run.cancelled) {
                    val gotDirty = session.takeDirty(dirty)
                    if (gotDirty) {
                        if (pendingDirty.isEmpty) pendingDirty.set(dirty) else pendingDirty.union(dirty)
                    }
                    val hasDirty = !pendingDirty.isEmpty
                    val state = _uiState.value
                    val doc = state.document?.takeIf { it.id == run.docId }
                    val layer = doc?.layers?.firstOrNull { it.id == run.layerId }
                    val working = session.workingBitmap
                    if (hasDirty && doc != null && layer != null && working != null && !working.isRecycled) {
                        val live = preview
                        if (live != null) {
                            live.markDirty(pendingDirty)
                            pendingDirty.setEmpty()
                            publishStrokeFrame(run, StrokeFrame(doc.id, live.render(working, layer.opacity * layer.fill)))
                        } else {
                            val now = System.currentTimeMillis()
                            if (now - lastFallbackMs >= fallbackIntervalMs || end) {
                                lastFallbackMs = now
                                pendingDirty.setEmpty()
                                val tookMs = renderFallbackStrokeFrame(run, doc, layer.id, working)
                                fallbackIntervalMs = (tookMs * 2L).coerceIn(8L, 250L)
                            }
                        }
                    }
                }
                if (end) break@loop
            }
            coroutineContext.ensureActive()
            if (!run.cancelled && started) {
                if (!finished) {
                    session.finish()
                    finished = true
                }
                commitStroke(session, run)
            }
        } finally {
            session.dispose()
        }
    }

    /** Posts one preview frame to the main thread, coalescing bursts to at most one pending frame. */
    private fun publishStrokeFrame(run: StrokeRun, frame: StrokeFrame) {
        if (run.cancelled || run.seq != strokeSeq) return
        pendingStrokeFrame.set(frame)
        if (strokeFramePosted.compareAndSet(false, true)) {
            strokeMainHandler.postAtFrontOfQueue {
                strokeFramePosted.set(false)
                val next = pendingStrokeFrame.getAndSet(null) ?: return@postAtFrontOfQueue
                if (!run.cancelled && run.seq == strokeSeq && committedStrokeSeq < run.seq) {
                    strokeFrame.value = next
                }
            }
        }
    }

    /** Full composite fallback for documents where below/above split is not possible. */
    private suspend fun renderFallbackStrokeFrame(
        run: StrokeRun,
        doc: KromaDocument,
        layerId: String,
        working: Bitmap
    ): Long {
        val t0 = System.currentTimeMillis()
        val idx = doc.layers.indexOfFirst { it.id == layerId }
        if (idx < 0) return 0L
        val tempLayers = doc.layers.toMutableList()
        tempLayers[idx] = tempLayers[idx].copy(
            bitmap = working, offsetX = 0, offsetY = 0, scaleX = 1f, scaleY = 1f, rotationDeg = 0f
        )
        val tempDoc = doc.copy(layers = tempLayers)
        val state = _uiState.value
        val lutMap = state.luts.associateBy { it.id }
        try {
            val bmp = CompositorEngine.composite(
                doc = tempDoc,
                lutCatalog = lutMap,
                maxDim = maxOf(doc.width, doc.height),
                showFallbackWireframe = state.showFallbackWireframe,
                maxPixels = adaptiveBudget.previewMaxPixelsHq,
                job = kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job],
                cancelChannel = 1
            )
            if (!bmp.isRecycled) publishStrokeFrame(run, StrokeFrame(doc.id, bmp))
        } catch (e: OutOfMemoryError) {
        }
        return System.currentTimeMillis() - t0
    }

    /** Commits the working bitmap once, on the main thread, as a single document update. */
    private suspend fun commitStroke(session: com.example.engine.brush.BrushStrokeSession, run: StrokeRun) {
        val working = session.takeWorkingBitmap() ?: return
        withContext(Dispatchers.Main.immediate) {
            val doc = _uiState.value.openDocuments.firstOrNull { it.id == run.docId }
            val idx = doc?.layers?.indexOfFirst { it.id == run.layerId && it.kind == LayerKind.RASTER } ?: -1
            if (run.cancelled || doc == null || idx < 0 || doc.layers[idx].bitmap !== run.source) {
                if (!working.isRecycled) working.recycle()
                run.ink?.let { liveInk.remove(it) }
                if (activeStroke == null) strokeFrame.value = null
                return@withContext
            }
            pushHistory(doc)
            val updatedLayers = doc.layers.toMutableList()
            updatedLayers[idx] = doc.layers[idx].copy(
                bitmap = working, offsetX = 0, offsetY = 0, scaleX = 1f, scaleY = 1f, rotationDeg = 0f
            )
            val updatedDoc = doc.copy(layers = updatedLayers)
            committedStrokeSeq = run.seq
            pendingStrokeFrame.set(null)
            syncDocInState(updatedDoc, markDirty = true)
            if (_uiState.value.isRecordingAction) {
                recordActionIfActive(
                    "Brush Stroke",
                    "Strk",
                    ActionOp.RecordedBrushStroke(run.params.preset.name, run.samples.size, run.params.isEraser, run.params.isSmudge),
                    "${run.params.preset.name} · ${run.samples.size} titik",
                    targetLayerId = run.layerId
                )
            }
            if (!run.params.isEraser && !run.params.isSmudge) {
                rememberUsedColor(run.params.colorArgb)
            }
            if (_uiState.value.activeDocId == updatedDoc.id) {
                // Tinta dan frame goresan tetap tampil sampai gambar gabungan HQ selesai.
                // Frame "quick" beresolusi rendah sebelumnya langsung menggantikan tinta dan
                // membuat semua jenis kuas tampak blur/bergerigi tepat saat jari dilepas.
                scheduleRender(updatedDoc, immediate = true)
            } else {
                run.ink?.let { liveInk.remove(it) }
            }
        }
    }

    /** Menyiapkan isi dokumen tanpa layer target untuk tinta penghapus, sekali per susunan layer. */
    private fun attachEraserReveal(
        ink: com.example.engine.brush.LiveInkStroke?,
        doc: KromaDocument,
        targetId: String
    ) {
        val state = _uiState.value
        val key: List<Any?> = listOf(doc.id, doc.width, doc.height) + doc.layers.map { l ->
            if (l.id == targetId) l.copy(bitmap = null)
            else listOf(l, l.bitmap?.generationId, l.mask?.bitmap?.generationId)
        }
        eraserRevealCache?.let { (cachedKey, bitmap) ->
            if (cachedKey == key) {
                ink?.reveal = bitmap
                return
            }
        }
        if (eraserRevealJob?.let { it.first == key && it.second.isActive } == true) return
        eraserRevealCache = null
        val job = viewModelScope.launch {
            val bitmap = withContext(Dispatchers.Default) {
                try {
                    val composed = CompositorEngine.composite(
                        doc = doc,
                        lutCatalog = state.luts.associateBy { it.id },
                        maxDim = maxOf(doc.width, doc.height),
                        showFallbackWireframe = state.showFallbackWireframe,
                        excludedLayerIds = setOf(targetId),
                        maxPixels = adaptiveBudget.previewMaxPixelsHq
                    )
                    // Area transparan diberi abu muda supaya hasil hapus tetap terlihat.
                    Bitmap.createBitmap(composed.width, composed.height, Bitmap.Config.ARGB_8888).also { flat ->
                        Canvas(flat).apply {
                            drawColor(0xFFE4E5E8.toInt())
                            drawBitmap(composed, 0f, 0f, null)
                        }
                        composed.recycle()
                    }
                } catch (e: OutOfMemoryError) {
                    null
                }
            } ?: return@launch
            eraserRevealCache = key to bitmap
            liveInk.filter { it.params.isEraser && it.docId == doc.id }.forEach { it.reveal = bitmap }
        }
        eraserRevealJob = key to job
    }

    /** Kunci cache pratinjau goresan; bitmap layer target sengaja tidak ikut karena selalu digambar penuh. */
    private fun strokePreviewKey(state: KromaUiState, doc: KromaDocument, targetId: String): List<Any?> =
        listOf(doc.id, doc.width, doc.height, state.showFallbackWireframe) +
            doc.layers.map { l ->
                if (l.id == targetId) l.copy(bitmap = null)
                else listOf(l, l.bitmap?.generationId, l.mask?.bitmap?.generationId)
            }

    /** Menggabung layer selain target satu kali; dipakai ulang selama layer lain tidak berubah. */
    private suspend fun prepareStrokePreview(): com.example.engine.brush.StrokePreview? {
        val state = _uiState.value
        val doc = state.document ?: return null
        val targetId = state.selectedLayerId ?: return null
        if (state.diffHeatmapEnabled || state.activeTextEditor != null) return null
        val split = com.example.engine.brush.planStrokeSplit(doc, targetId) ?: return null
        // Live preview budget keeps per-frame blending cheap; the crisp HQ composite follows on commit.
        val maxDim = adaptiveBudget.previewMaxDimLive
        val maxPixels = minOf(adaptiveBudget.previewMaxPixelsLive, 2_200_000L)
        val key = strokePreviewKey(state, doc, targetId)
        strokePreviewCache?.let { (cachedKey, cached) ->
            // Isi layer target bisa sudah berubah (undo, goresan batal), jadi selalu gambar penuh.
            if (cachedKey == key) return cached.also { it.invalidateAll() }
            cached.release()
        }
        strokePreviewCache = null
        return try {
            val scale = com.example.engine.retouch.SelectionEngine.computeSmartPreviewScale(
                doc.width, doc.height, maxDim = maxDim, maxPixels = maxPixels
            )
            val lutMap = state.luts.associateBy { it.id }
            fun part(excluded: Set<String>?): Bitmap? = excluded?.let {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxDim,
                    showFallbackWireframe = state.showFallbackWireframe,
                    excludedLayerIds = it,
                    maxPixels = maxPixels
                )
            }
            com.example.engine.brush.StrokePreview(
                below = part(split.excludeForBelow),
                above = part(split.excludeForAbove),
                width = (doc.width * scale).toInt().coerceAtLeast(1),
                height = (doc.height * scale).toInt().coerceAtLeast(1),
                scale = scale
            ).also { strokePreviewCache = key to it }
        } catch (e: OutOfMemoryError) {
            null
        }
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
        val reusable = maskStrokeBitmap?.takeIf {
            !it.isRecycled && maskStrokeDocId == doc.id && maskStrokeLayerId == targetId && maskStrokeSource === existingMask
        }
        // Copy-on-write: snapshot undo mungkin masih memegang bitmap mask lama, jadi jangan
        // pernah melukis ke bitmap yang sudah ada. Salin sekali per goresan.
        val maskBmp = reusable ?: run {
            val fresh = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            val c = Canvas(fresh)
            if (existingMask != null && !existingMask.isRecycled) {
                c.drawBitmap(existingMask, 0f, 0f, null)
            } else {
                c.drawColor(Color.WHITE)
            }
            maskStrokeBitmap = fresh
            maskStrokeDocId = doc.id
            maskStrokeLayerId = targetId
            maskStrokeSource = existingMask
            fresh
        }

        val strokeW = (state.activeBrushSizePx).coerceIn(4f, 220f)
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

    /**
     * Single-tap Text Tool:
     * - If user taps directly inside an existing rotated/scaled text layer's bounding box, opens that layer
     *   for non-destructive re-editing (and hides it from renderedPreview so it is NEVER duplicated).
     * - Otherwise starts a brand-new TextBoxState with its own unique ID so every new text input creates
     *   strictly ONE dedicated TYPE_LAYER named after the text.
     */
    fun openTextEditorAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.activeTextEditor != null || isCommittingText) return

        val docW = doc.width.toFloat().coerceAtLeast(1f)
        val docH = doc.height.toFloat().coerceAtLeast(1f)
        val tapX = normX * docW
        val tapY = normY * docH

        val hitExisting = TextHitTest.topTextAt(doc, tapX, tapY, docW * 0.025f)

        if (hitExisting != null) {
            editTextLayer(hitExisting.id)
        } else {
            openNewTextEditorAt(normX, normY)
        }
    }

    /**
     * ibisPaint-style single-tap Text Tool handler:
     * - If a text rectangle is currently attached (visible) and user taps outside it:
     *   detaches/hides the rectangle EVEN while staying on the text layer!
     * - If detached and user taps directly on an existing text layer: selects and re-attaches its rectangle.
     * - If detached (or on a non-text layer) and user taps empty canvas: shows the floating "Tambah Teks" pill
     *   at the tapped location. Tapping that pill opens a new text layer directly above the current layer.
     */
    fun handleTextToolCanvasTap(normX: Float, normY: Float, tappedOutsideSelectedBox: Boolean = false) {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.activeTextEditor != null || isCommittingText) return

        val docW = doc.width.toFloat().coerceAtLeast(1f)
        val docH = doc.height.toFloat().coerceAtLeast(1f)
        val tapX = normX * docW
        val tapY = normY * docH

        val currentSelectedText = doc.layers.firstOrNull {
            it.id == state.selectedLayerId &&
                it.kind == LayerKind.TYPE_LAYER &&
                it.visible &&
                !it.locked &&
                it.textState != null &&
                it.textState.text.isNotEmpty()
        }
        val isAttachedToText = currentSelectedText != null && !state.textSelectionDetached

        val rawHit = TextHitTest.topTextAt(doc, tapX, tapY, docW * 0.025f)
        val hitExisting = if (tappedOutsideSelectedBox && rawHit?.id == currentSelectedText?.id) null else rawHit

        when {
            isAttachedToText && hitExisting != null -> {
                if (state.activeTool == CanvasTool.TEXT) {
                    if (hitExisting.id == currentSelectedText.id) {
                        editTextLayer(hitExisting.id)
                    } else {
                        _uiState.update {
                            it.copy(
                                selectedLayerId = hitExisting.id,
                                textSelectionDetached = false,
                                pendingAddTextNorm = null
                            )
                        }
                    }
                } else {
                    // Alat Geser: lepas seleksi (bukan pindah teks).
                    _uiState.update {
                        it.copy(
                            textSelectionDetached = true,
                            pendingAddTextNorm = null
                        )
                    }
                    showHud("Seleksi dilepas · ketuk kosong untuk teks baru")
                }
            }
            isAttachedToText -> {
                // Tapping outside detaches the text rectangle while keeping selectedLayerId on the current text layer
                // so the next new text layer created sits right ABOVE it.
                _uiState.update {
                    it.copy(
                        textSelectionDetached = true,
                        pendingAddTextNorm = null
                    )
                }
                showHud("Seleksi dilepas · ketuk kosong untuk teks baru")
            }
            hitExisting != null -> {
                if (state.activeTool == CanvasTool.TEXT) {
                    // Re-attach/memilih area teks yang diketuk; editor dibuka pada ketukan berikutnya.
                    _uiState.update {
                        it.copy(
                            selectedLayerId = hitExisting.id,
                            textSelectionDetached = false,
                            pendingAddTextNorm = null
                        )
                    }
                } else {
                    // Alat Geser: lepas seleksi.
                    _uiState.update {
                        it.copy(
                            textSelectionDetached = true,
                            pendingAddTextNorm = null
                        )
                    }
                    showHud("Seleksi dilepas · ketuk kosong untuk teks baru")
                }
            }
            else -> {
                if (state.activeTool == CanvasTool.TEXT) {
                    if (state.pendingAddTextNorm != null) {
                        // Ketuk kosong kedua kali: tutup tombol "Tambah Teks".
                        dismissAddTextPrompt()
                    } else {
                        // Show floating "Tambah Teks" tooltip at tapped spot
                        _uiState.update {
                            it.copy(
                                pendingAddTextNorm = TextScriptEngine.safeNormCenter(normX) to TextScriptEngine.safeNormCenter(normY)
                            )
                        }
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            textSelectionDetached = true,
                            pendingAddTextNorm = null
                        )
                    }
                }
            }
        }
    }

    fun confirmAddTextAtPrompt() {
        val pt = _uiState.value.pendingAddTextNorm ?: return
        _uiState.update { it.copy(pendingAddTextNorm = null) }
        openNewTextEditorAt(pt.first, pt.second)
    }

    fun dismissAddTextPrompt() {
        if (_uiState.value.pendingAddTextNorm != null) {
            _uiState.update { it.copy(pendingAddTextNorm = null) }
        }
    }

    fun detachTextSelection() {
        _uiState.update {
            it.copy(
                textSelectionDetached = true,
                pendingAddTextNorm = null
            )
        }
        showHud("Seleksi dilepas · ketuk kosong untuk teks baru")
    }

    private fun openNewTextEditorAt(normX: Float, normY: Float) {
        val state = _uiState.value
        if (state.activeTextEditor != null || isCommittingText) return
        val doc = state.document ?: return
        val docW = doc.width.toFloat().coerceAtLeast(1f)
        textEditInitialDoc = null
        val validCustom = state.lastUsedCustomFontId?.let { cid ->
            state.customFonts.firstOrNull { it.id == cid }
        }
        val tm = state.textManagement
        val base = TextBoxState(
            id = UUID.randomUUID().toString(),
            editingLayerId = null,
            text = "",
            centerNormX = TextScriptEngine.safeNormCenter(normX),
            centerNormY = TextScriptEngine.safeNormCenter(normY),
            align = tm.settings.defaultAlign,
            textColor = state.activeBrushColor,
            fontOption = state.lastUsedFontOption,
            customFontId = validCustom?.id,
            customFontName = validCustom?.name,
            fontWeight = state.lastUsedFontWeight,
            bold = state.lastUsedBold,
            italic = state.lastUsedItalic,
            activeTab = TextPanelTab.TEXT
        )

        // Smart Text Insertion when Auto Text Insertion is enabled and an unprocessed queue line exists
        val smartLine = if (tm.settings.autoTextInsertion) pickActiveQueueLineForInsertion(tm) else null
        val initial = if (smartLine != null) {
            buildSmartTextStateForLine(base, smartLine, tm, docW)
        } else {
            base
        }

        _uiState.update {
            it.copy(
                activeTextEditor = initial,
                textSelectionDetached = false,
                pendingAddTextNorm = null,
                textManagement = if (smartLine != null && smartLine.index != it.textManagement.activeLineIndex) {
                    it.textManagement.copy(
                        activeLineIndex = smartLine.index,
                        activePageNumber = smartLine.pageNumber
                    )
                } else it.textManagement,
                drawerExpanded = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                activeInspector = ActiveInspector.NONE
            )
        }
        if (smartLine != null) {
            val pfx = smartLine.matchedPrefixText?.let { "$it → " } ?: ""
            showHud("Teks antrean dimasukkan · $pfx${smartLine.cleanText.take(20)}")
        }
    }

    fun onTextTapped(layerId: String) {
        val state = _uiState.value
        val editor = state.activeTextEditor
        if (editor != null) {
            if (editor.editingLayerId == layerId) return
            // Tutup editor saat ini, lalu tampilkan area teks yang diketuk (tanpa membuka editor).
            pendingSelectLayerAfterCommit = layerId
            commitTextEditor()
        } else {
            // Tampilkan area teks yang diketuk; editor dibuka pada ketukan berikutnya.
            selectLayer(layerId)
        }
    }

    fun onTextTappedAt(normX: Float, normY: Float) {
        val doc = _uiState.value.document ?: return
        val hit = TextHitTest.topTextAt(doc, normX * doc.width, normY * doc.height, doc.width * 0.025f)
        if (hit != null) onTextTapped(hit.id) else commitTextEditor()
    }

    fun hasTextAt(normX: Float, normY: Float): Boolean {
        val doc = _uiState.value.document ?: return false
        return TextHitTest.topTextAt(doc, normX * doc.width, normY * doc.height, doc.width * 0.025f) != null
    }

    fun handlePanTextDoubleTap(normX: Float, normY: Float): Boolean {
        val doc = _uiState.value.document ?: return false
        val hit = TextHitTest.topTextAt(doc, normX * doc.width, normY * doc.height, doc.width * 0.025f) ?: return false
        _uiState.update { it.copy(activeTool = CanvasTool.TEXT) }
        editTextLayer(hit.id)
        return true
    }

    /** Opens an existing text layer for non-destructive editing while hiding it in the compositor preview. */
    fun editTextLayer(layerId: String) {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == layerId && it.kind == LayerKind.TYPE_LAYER } ?: return
        if (layer.locked) {
            showHud("Layer terkunci")
            return
        }
        val ts = layer.textState ?: return
        textEditInitialDoc = doc
        val editor = ts.copy(
            editingLayerId = layer.id,
            activeTab = TextPanelTab.TEXT
        )
        _uiState.update {
            it.copy(
                selectedLayerId = layer.id,
                activeTool = CanvasTool.TEXT,
                activeTextEditor = editor,
                activeTextTransform = null,
                transformingTextLayerId = null,
                textSelectionDetached = false,
                pendingAddTextNorm = null,
                lastUsedFontOption = ts.fontOption,
                lastUsedCustomFontId = ts.customFontId,
                lastUsedCustomFontName = ts.customFontName,
                lastUsedFontWeight = ts.fontWeight,
                lastUsedBold = ts.bold,
                lastUsedItalic = ts.italic,
                drawerExpanded = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                activeInspector = ActiveInspector.NONE
            )
        }
        persistLastUsedFont(ts.fontOption, ts.customFontId, ts.customFontName, ts.fontWeight, ts.bold, ts.italic)
        // Hide the committed text layer from renderedPreview immediately so only TextCanvasOverlay renders it
        scheduleRender(doc, immediate = true, excludedOverride = setOf(layer.id))
    }

    fun updateTextEditor(transform: (TextBoxState) -> TextBoxState) {
        var fontChangedTo: TextBoxState? = null
        _uiState.update { s ->
            val cur = s.activeTextEditor ?: return@update s
            val updated = transform(cur).copy(
                id = cur.id,
                editingLayerId = cur.editingLayerId
            )
            val fontChanged = updated.fontOption != cur.fontOption ||
                updated.customFontId != cur.customFontId ||
                updated.customFontName != cur.customFontName ||
                updated.fontWeight != cur.fontWeight ||
                updated.bold != cur.bold ||
                updated.italic != cur.italic
            if (fontChanged) fontChangedTo = updated
            // Preserve consistent object ID and editingLayerId across all style/font/transform updates
            s.copy(
                activeTextEditor = updated,
                lastUsedFontOption = if (fontChanged) updated.fontOption else s.lastUsedFontOption,
                lastUsedCustomFontId = if (fontChanged) updated.customFontId else s.lastUsedCustomFontId,
                lastUsedCustomFontName = if (fontChanged) updated.customFontName else s.lastUsedCustomFontName,
                lastUsedFontWeight = if (fontChanged) updated.fontWeight else s.lastUsedFontWeight,
                lastUsedBold = if (fontChanged) updated.bold else s.lastUsedBold,
                lastUsedItalic = if (fontChanged) updated.italic else s.lastUsedItalic
            )
        }
        fontChangedTo?.let {
            persistLastUsedFont(it.fontOption, it.customFontId, it.customFontName, it.fontWeight, it.bold, it.italic)
        }
    }

    fun cancelTextEditor() {
        val doc = _uiState.value.document
        textEditInitialDoc = null
        _uiState.update { it.copy(activeTextEditor = null) }
        if (doc != null) {
            scheduleRender(doc, immediate = true, excludedOverride = emptySet())
        }
    }

    fun moveEditingTextLayerOrder(delta: Int) {
        val editingId = _uiState.value.activeTextEditor?.editingLayerId ?: return
        moveLayerOrder(editingId, delta)
    }

    /**
     * Atomically commits the active TextBoxState as a single non-destructive TYPE_LAYER named
     * after the text content. Guards against double-tap duplication and swaps renderedPreview
     * in the SAME state update that clears activeTextEditor so zero duplicate/flicker frames occur.
     */
    fun commitTextEditor(thenEdit: String? = null) {
        if (isCommittingText) return
        val state = _uiState.value
        val editor = state.activeTextEditor ?: return
        val doc = state.document ?: return
        if (editor.text.isBlank()) {
            cancelTextEditor()
            showHud("Teks kosong dibatalkan")
            if (thenEdit != null) editTextLayer(thenEdit)
            val pending = pendingSelectLayerAfterCommit
            pendingSelectLayerAfterCommit = null
            if (pending != null) _uiState.update { it.copy(selectedLayerId = pending) }
            return
        }

        isCommittingText = true
        // Text colour goes first, so it ends up above the outline colour in the palette.
        if (editor.strokeWidthPx > 0f) rememberUsedColor(editor.strokeColor)
        rememberUsedColor(editor.textColor)
        val prevSnapshot = textEditInitialDoc ?: doc
        textEditInitialDoc = null

        viewModelScope.launch {
            try {
                val cleanName = editor.layerDisplayName("Teks")
                val existingId = editor.editingLayerId
                val existingIndex = if (existingId != null) doc.layers.indexOfFirst { it.id == existingId } else -1
                val oldLayer = if (existingIndex >= 0) doc.layers.getOrNull(existingIndex) else null
                val oldTextState = oldLayer?.textState
                val oldDisplayName = oldTextState?.layerDisplayName("Teks")
                val layerName = if (existingIndex >= 0 && oldLayer != null && oldLayer.name != oldDisplayName) oldLayer.name else cleanName
                val unchanged = oldTextState != null &&
                    editor.copy(activeTab = com.example.engine.model.TextPanelTab.TEXT, editingLayerId = null) ==
                    oldTextState.copy(activeTab = com.example.engine.model.TextPanelTab.TEXT, editingLayerId = null)

                val targetId: String
                val nextDoc: KromaDocument
                val historyLabel: String
                val hudText: String

                if (existingIndex >= 0) {
                    targetId = existingId!!
                    val updatedState = editor.copy(editingLayerId = targetId)
                    val updatedLayers = doc.layers.map { l ->
                        if (l.id == targetId) {
                            l.copy(
                                name = layerName,
                                bitmap = null, // Non-destructive: rendered directly from textState
                                textState = updatedState,
                                visible = updatedState.visible
                            )
                        } else l
                    }
                    nextDoc = doc.copy(layers = updatedLayers)
                    historyLabel = "Edit teks: $cleanName"
                    hudText = "Teks diperbarui"
                } else {
                    targetId = UUID.randomUUID().toString()
                    val newState = editor.copy(id = editor.id, editingLayerId = targetId)
                    val newLayer = LayerNode(
                        id = targetId,
                        name = cleanName,
                        kind = LayerKind.TYPE_LAYER,
                        bitmap = null, // Non-destructive vector/text layer
                        textState = newState,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f,
                        visible = newState.visible
                    )
                    val idx = doc.layers.indexOfFirst { it.id == state.selectedLayerId }
                    val nextLayers = doc.layers.toMutableList()
                    if (idx >= 0) nextLayers.add(idx + 1, newLayer) else nextLayers.add(newLayer)
                    nextDoc = doc.copy(layers = nextLayers)
                    historyLabel = "Tambah teks: $cleanName"
                    hudText = "Layer teks ditambahkan: $cleanName"
                }

                val lutMap = state.luts.associateBy { it.id }
                val wireframe = state.showFallbackWireframe
                val composed = withContext(Dispatchers.Default) {
                    CompositorEngine.composite(
                        doc = nextDoc,
                        lutCatalog = lutMap,
                        maxDim = adaptiveBudget.previewMaxDimHq,
                        showFallbackWireframe = wireframe,
                        excludedLayerIds = emptySet(),
                        maxPixels = adaptiveBudget.previewMaxPixelsHq
                    )
                }
                val hist = withContext(Dispatchers.Default) { CompositorEngine.computeHistogram(composed) }

                val newlyCompletedQueueLine = editor.sourceQueueLineIndex?.takeIf { idx ->
                    state.textManagement.lines.any { it.index == idx && !it.processed }
                }
                pendingCommitQueueLineIndex = newlyCompletedQueueLine

                // Jika dokumen berubah selama komposit, terapkan perubahan layer target ke dokumen TERBARU.
                val latestDocAtCommit = _uiState.value.document
                val docChangedDuringCommit = latestDocAtCommit != null && latestDocAtCommit !== doc

                val targetLayerStillExists = if (existingIndex >= 0) {
                    (latestDocAtCommit ?: doc).layers.any { it.id == targetId }
                } else true

                if (docChangedDuringCommit && existingIndex >= 0 && !targetLayerStillExists) {
                    showHud("Layer teks sudah dihapus")
                    _uiState.update { it.copy(activeTextEditor = null) }
                    return@launch
                }

                val finalDoc: KromaDocument
                val finalComposed: android.graphics.Bitmap
                val finalHist: FloatArray
                if (docChangedDuringCommit) {
                    val baseDoc = latestDocAtCommit!!
                    val rebuiltDoc = if (existingIndex >= 0) {
                        baseDoc.copy(
                            layers = baseDoc.layers.map { l ->
                                if (l.id == targetId) {
                                    l.copy(
                                        name = layerName,
                                        bitmap = null,
                                        textState = editor.copy(editingLayerId = targetId),
                                        visible = editor.visible
                                    )
                                } else l
                            }
                        )
                    } else {
                        val newState = editor.copy(id = editor.id, editingLayerId = targetId)
                        val newLayer = LayerNode(
                            id = targetId,
                            name = layerName,
                            kind = LayerKind.TYPE_LAYER,
                            bitmap = null,
                            textState = newState,
                            blendMode = BlendMode.NORMAL,
                            opacity = 1f,
                            visible = newState.visible
                        )
                        val idx = baseDoc.layers.indexOfFirst { it.id == state.selectedLayerId }
                        val nextLayers = baseDoc.layers.toMutableList()
                        if (idx >= 0) nextLayers.add(idx + 1, newLayer) else nextLayers.add(newLayer)
                        baseDoc.copy(layers = nextLayers)
                    }
                    val recomposed = withContext(Dispatchers.Default) {
                        CompositorEngine.composite(
                            doc = rebuiltDoc,
                            lutCatalog = lutMap,
                            maxDim = adaptiveBudget.previewMaxDimHq,
                            showFallbackWireframe = wireframe,
                            excludedLayerIds = emptySet(),
                            maxPixels = adaptiveBudget.previewMaxPixelsHq
                        )
                    }
                    val recomputedHist = withContext(Dispatchers.Default) { CompositorEngine.computeHistogram(recomposed) }
                    finalDoc = rebuiltDoc
                    finalComposed = recomposed
                    finalHist = recomputedHist
                    if (!unchanged) pushHistory(prevSnapshot, historyLabel)
                    warmProxyCache.put(finalDoc.id, finalComposed)
                    rememberHistoryPreview(finalDoc, previewRenderKey(state), finalComposed)
                } else {
                    finalDoc = nextDoc
                    finalComposed = composed
                    finalHist = hist
                    if (!unchanged) pushHistory(prevSnapshot, historyLabel)
                    warmProxyCache.put(finalDoc.id, finalComposed)
                    rememberHistoryPreview(finalDoc, previewRenderKey(state), finalComposed)
                }

                syncDocInState(finalDoc, markDirty = true) { s ->
                    s.copy(
                        activeTextEditor = null,
                        selectedLayerId = targetId,
                        textSelectionDetached = false,
                        pendingAddTextNorm = null,
                        lastUsedFontOption = editor.fontOption,
                        lastUsedCustomFontId = editor.customFontId,
                        lastUsedCustomFontName = editor.customFontName,
                        lastUsedFontWeight = editor.fontWeight,
                        lastUsedBold = editor.bold,
                        lastUsedItalic = editor.italic,
                        renderedPreview = if (s.activeDocId == finalDoc.id) finalComposed else s.renderedPreview,
                        previewExcludedLayerIds = if (s.activeDocId == finalDoc.id) emptySet() else s.previewExcludedLayerIds,
                        histogram = if (s.activeDocId == finalDoc.id) finalHist else s.histogram,
                        cacheStatuses = s.cacheStatuses + (finalDoc.id to DocCacheStatus.READY),
                        isRendering = false
                    )
                }
                if (newlyCompletedQueueLine != null) {
                    markQueueLineProcessedAndAdvance(
                        lineIndex = newlyCompletedQueueLine,
                        advance = state.textManagement.settings.autoAdvance
                    )
                }
                persistLastUsedFont(
                    editor.fontOption,
                    editor.customFontId,
                    editor.customFontName,
                    editor.fontWeight,
                    editor.bold,
                    editor.italic
                )
                if (existingIndex < 0) {
                    recordActionIfActive("Add Text", "Text", ActionOp.AddTextOp(editor.text, editor.fontSizePx, editor.textColor), cleanName, targetLayerId = targetId)
                }
                showHud(hudText)
            } finally {
                pendingCommitQueueLineIndex = null
                isCommittingText = false
                val pending = pendingSelectLayerAfterCommit
                pendingSelectLayerAfterCommit = null
                if (pending != null) _uiState.update { it.copy(selectedLayerId = pending) }
                if (thenEdit != null) editTextLayer(thenEdit)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // TypeR-inspired Text Management System (Full Text, Prefix, Script, Queue, Styles, Settings)
    // ---------------------------------------------------------------------------------------------

    private fun updateTextManagement(
        persist: Boolean = true,
        transform: (TextManagementState) -> TextManagementState
    ) {
        var snapshotToSave: TextManagementState? = null
        _uiState.update { s ->
            val next = transform(s.textManagement)
            if (persist && next.settings.autoSaveProgress) snapshotToSave = next
            s.copy(textManagement = next)
        }
        snapshotToSave?.let { toSave ->
            runCatching { TextManagementRepository.save(getApplication(), toSave) }
        }
    }

    private fun recomputePages(lines: List<TextScriptLine>): List<TextScriptPage> {
        val pageMap = linkedMapOf<Int, Pair<String, MutableList<TextScriptLine>>>()
        for (l in lines) {
            val entry = pageMap.getOrPut(l.pageNumber) { l.pageLabel to mutableListOf() }
            if (!l.isPageHeader) entry.second.add(l)
        }
        return pageMap.entries.sortedBy { it.key }.map { (num, pair) ->
            val q = pair.second.filter { !it.isBlank && !it.isIgnored }
            TextScriptPage(
                pageNumber = num,
                label = pair.first,
                lineCount = q.size,
                processedCount = q.count { it.processed }
            )
        }
    }

    private fun reparseTextManagement(
        current: TextManagementState,
        rawScript: String = current.fullScriptText,
        prefixes: List<TextScriptPrefix> = current.prefixes,
        styles: List<TextStylePreset> = current.stylePresets,
        settings: TextScriptSettings = current.settings,
        preservePageNumber: Int? = current.activePageNumber,
        preserveLineIndex: Int? = current.activeLineIndex
    ): TextManagementState {
        val prevProcessed = current.lines.associate { it.index to (it.rawText to it.processed) }
        val (lines, pages, activePair) = TextScriptEngine.parseScript(
            rawScript = rawScript,
            prefixes = prefixes,
            styles = styles,
            settings = settings,
            previousProcessedRawByIdx = prevProcessed,
            preservePageNumber = preservePageNumber,
            preserveLineIndex = preserveLineIndex
        )
        return current.copy(
            fullScriptText = rawScript,
            lines = lines,
            pages = pages,
            activePageNumber = activePair.first,
            activeLineIndex = activePair.second,
            prefixes = prefixes,
            stylePresets = styles,
            settings = settings
        )
    }

    private fun pickActiveQueueLineForInsertion(tm: TextManagementState): TextScriptLine? {
        val current = tm.activeLine
        if (current != null && !current.isPageHeader && !current.isBlank && !current.isIgnored && !current.processed) {
            return current
        }
        val samePageNext = TextScriptEngine.findNextQueueLineIndex(
            lines = tm.lines,
            pageNumber = tm.activePageNumber,
            fromIndexExclusive = (current?.index ?: -1) - 1,
            preferUnprocessed = true
        )
        if (samePageNext != null) {
            return tm.lines.firstOrNull { it.index == samePageNext }
        }
        return tm.queueableLines.firstOrNull { !it.processed }
    }

    private fun buildSmartTextStateForLine(
        base: TextBoxState,
        line: TextScriptLine,
        tm: TextManagementState,
        docWidthPx: Float,
        targetWidthNorm: Float = 0.72f,
        targetHeightNorm: Float = 0.36f
    ): TextBoxState {
        val matchedPreset = if (tm.settings.autoStyleSelection) {
            line.matchedStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
                ?: tm.settings.defaultStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
        } else {
            tm.settings.defaultStyleId?.let { sid -> tm.stylePresets.firstOrNull { it.id == sid } }
        }

        val styled = if (matchedPreset != null) {
            TextScriptEngine.applyPresetToTextState(
                base = base,
                preset = matchedPreset,
                textOverride = line.cleanText,
                spansOverride = line.spans
            )
        } else {
            base.copy(
                text = line.cleanText,
                align = tm.settings.defaultAlign,
                styledSpans = line.spans
            )
        }

        val fittedSize = if (tm.settings.autoResize) {
            TextScriptEngine.computeAutoFitFontSize(
                state = styled,
                refWidthPx = docWidthPx.coerceAtLeast(320f),
                targetWidthNorm = targetWidthNorm,
                targetHeightNorm = targetHeightNorm,
                minFontScale = tm.settings.minFontScale
            )
        } else styled.fontSizePx

        return styled.copy(
            fontSizePx = fittedSize,
            boxWidthNorm = targetWidthNorm,
            sourceQueueLineIndex = line.index,
            detectedPrefixLabel = line.matchedPrefixText
        )
    }

    private fun restoreQueueLineOnUndo(lineIndex: Int) {
        updateTextManagement { tm ->
            val target = tm.lines.firstOrNull { it.index == lineIndex } ?: return@updateTextManagement tm
            val nextLines = tm.lines.map { l ->
                if (l.index == lineIndex) l.copy(processed = false) else l
            }
            tm.copy(
                lines = nextLines,
                pages = recomputePages(nextLines),
                activePageNumber = target.pageNumber,
                activeLineIndex = lineIndex
            )
        }
    }

    private fun markQueueLineProcessedAndAdvance(lineIndex: Int, advance: Boolean) {
        updateTextManagement { tm ->
            if (tm.lines.none { it.index == lineIndex }) return@updateTextManagement tm
            val nextLines = tm.lines.map { l ->
                if (l.index == lineIndex) l.copy(processed = true) else l
            }
            val nextPages = recomputePages(nextLines)
            var nextPage = tm.activePageNumber
            var nextActive = tm.activeLineIndex
            if (advance) {
                val samePage = TextScriptEngine.findNextQueueLineIndex(
                    lines = nextLines,
                    pageNumber = tm.activePageNumber,
                    fromIndexExclusive = lineIndex,
                    preferUnprocessed = true
                )
                if (samePage != null) {
                    nextActive = samePage
                } else {
                    val otherUnprocessed = nextLines.firstOrNull { !it.isPageHeader && !it.isBlank && !it.isIgnored && !it.processed }
                    if (otherUnprocessed != null) {
                        nextPage = otherUnprocessed.pageNumber
                        nextActive = otherUnprocessed.index
                    }
                }
            }
            tm.copy(
                lines = nextLines,
                pages = nextPages,
                activePageNumber = nextPage,
                activeLineIndex = nextActive
            )
        }
    }

    /**
     * Keep the active canvas text editor in sync with the currently selected script line.
     * The management tabs own a separate script state; without this bridge, edits are only
     * visible in the script/queue UI and the canvas keeps rendering the previous editor text
     * until the user presses Smart Insert manually.
     */
    private fun syncActiveScriptLineToTextEditor() {
        val snapshot = _uiState.value
        val editor = snapshot.activeTextEditor ?: return
        val doc = snapshot.document ?: return
        val tm = snapshot.textManagement
        val line = tm.activeLine ?: return
        if (line.isPageHeader || line.isBlank || line.isIgnored) return
        updateTextEditor { current ->
            buildSmartTextStateForLine(current, line, tm, doc.width.toFloat())
        }
    }

    fun updateFullScript(rawScript: String) {
        updateTextManagement { tm ->
            reparseTextManagement(tm, rawScript = rawScript)
        }
        syncActiveScriptLineToTextEditor()
    }

    fun pasteFullScript(rawScript: String) {
        updateTextManagement { tm ->
            reparseTextManagement(tm, rawScript = rawScript)
        }
        syncActiveScriptLineToTextEditor()
        val (lineCount, charCount) = TextScriptEngine.scriptStats(rawScript)
        showHud("Naskah dimuat · $lineCount baris, $charCount karakter")
    }

    fun setScriptSearchQuery(search: String, replace: String? = null) {
        updateTextManagement(persist = false) { tm ->
            tm.copy(
                searchQuery = search,
                replaceQuery = replace ?: tm.replaceQuery
            )
        }
    }

    fun replaceAllInFullScript(caseSensitive: Boolean = false) {
        val tm = _uiState.value.textManagement
        if (tm.searchQuery.isEmpty()) {
            showHud("Masukkan kata yang ingin dicari")
            return
        }
        val (updated, count) = TextScriptEngine.findAndReplace(
            fullScript = tm.fullScriptText,
            query = tm.searchQuery,
            replacement = tm.replaceQuery,
            caseSensitive = caseSensitive
        )
        if (count > 0) {
            updateTextManagement { cur -> reparseTextManagement(cur, rawScript = updated) }
            syncActiveScriptLineToTextEditor()
            showHud("$count teks berhasil diganti")
        } else {
            showHud("Kata tidak ditemukan")
        }
    }

    fun setScriptQueueFilter(filter: ScriptQueueFilter) {
        updateTextManagement(persist = false) { it.copy(queueFilter = filter) }
    }

    fun toggleTextPanelExpanded() {
        updateTextManagement(persist = false) { it.copy(panelExpanded = !it.panelExpanded) }
    }

    fun setTextPanelExpanded(expanded: Boolean) {
        updateTextManagement(persist = false) { it.copy(panelExpanded = expanded) }
    }

    fun selectScriptPage(pageNumber: Int) {
        updateTextManagement { tm ->
            val firstIdx = TextScriptEngine.findNextQueueLineIndex(
                lines = tm.lines,
                pageNumber = pageNumber,
                fromIndexExclusive = -1,
                preferUnprocessed = true
            ) ?: tm.lines.firstOrNull { it.pageNumber == pageNumber && !it.isPageHeader && !it.isBlank && !it.isIgnored }?.index
                ?: tm.activeLineIndex
            tm.copy(activePageNumber = pageNumber, activeLineIndex = firstIdx)
        }
        syncActiveScriptLineToTextEditor()
    }

    fun selectScriptLine(lineIndex: Int, loadIntoEditor: Boolean = false) {
        val tm = _uiState.value.textManagement
        val line = tm.lines.firstOrNull { it.index == lineIndex } ?: return
        updateTextManagement { cur ->
            cur.copy(activePageNumber = line.pageNumber, activeLineIndex = line.index)
        }
        if (loadIntoEditor && !line.isPageHeader && !line.isBlank) {
            loadQueueLineIntoEditor(line.index)
        }
    }

    fun stepQueueNext() {
        val tm = _uiState.value.textManagement
        val nextSamePage = TextScriptEngine.findNextQueueLineIndex(
            lines = tm.lines,
            pageNumber = tm.activePageNumber,
            fromIndexExclusive = tm.activeLineIndex,
            preferUnprocessed = false
        )
        if (nextSamePage != null) {
            selectScriptLine(nextSamePage, loadIntoEditor = _uiState.value.activeTextEditor != null)
            return
        }
        // Jump to next page with queueable lines
        val nextPageLine = tm.queueableLines.firstOrNull { it.pageNumber > tm.activePageNumber }
        if (nextPageLine != null) {
            selectScriptLine(nextPageLine.index, loadIntoEditor = _uiState.value.activeTextEditor != null)
            showHud("Pindah ke ${nextPageLine.pageLabel}")
        } else {
            showHud("Sudah di akhir antrean")
        }
    }

    fun stepQueuePrev() {
        val tm = _uiState.value.textManagement
        val prevSamePage = TextScriptEngine.findPrevQueueLineIndex(
            lines = tm.lines,
            pageNumber = tm.activePageNumber,
            fromIndexExclusive = tm.activeLineIndex
        )
        if (prevSamePage != null) {
            selectScriptLine(prevSamePage, loadIntoEditor = _uiState.value.activeTextEditor != null)
            return
        }
        val prevPageLine = tm.queueableLines.lastOrNull { it.pageNumber < tm.activePageNumber }
        if (prevPageLine != null) {
            selectScriptLine(prevPageLine.index, loadIntoEditor = _uiState.value.activeTextEditor != null)
            showHud("Kembali ke ${prevPageLine.pageLabel}")
        } else {
            showHud("Sudah di awal antrean")
        }
    }

    fun toggleQueueLineProcessed(lineIndex: Int) {
        updateTextManagement { tm ->
            val nextLines = tm.lines.map { l ->
                if (l.index == lineIndex) l.copy(processed = !l.processed) else l
            }
            tm.copy(lines = nextLines, pages = recomputePages(nextLines))
        }
    }

    fun resetQueueProgress() {
        updateTextManagement { tm ->
            val nextLines = tm.lines.map { it.copy(processed = false) }
            val firstQueueIdx = nextLines.firstOrNull { !it.isPageHeader && !it.isBlank && !it.isIgnored }?.index ?: -1
            val firstPage = nextLines.firstOrNull { it.index == firstQueueIdx }?.pageNumber ?: 1
            tm.copy(
                lines = nextLines,
                pages = recomputePages(nextLines),
                activePageNumber = firstPage,
                activeLineIndex = firstQueueIdx
            )
        }
        showHud("Progres antrean direset")
    }

    fun loadQueueLineIntoEditor(lineIndex: Int) {
        val state = _uiState.value
        val doc = state.document ?: return
        val tm = state.textManagement
        val line = tm.lines.firstOrNull { it.index == lineIndex && !it.isPageHeader && !it.isBlank } ?: return
        val docW = doc.width.toFloat().coerceAtLeast(320f)
        val curEditor = state.activeTextEditor
        if (curEditor != null) {
            val nextEditor = buildSmartTextStateForLine(
                base = curEditor.copy(activeTab = TextPanelTab.TEXT),
                line = line,
                tm = tm,
                docWidthPx = docW
            )
            _uiState.update {
                it.copy(
                    activeTextEditor = nextEditor,
                    textManagement = it.textManagement.copy(
                        activeLineIndex = line.index,
                        activePageNumber = line.pageNumber
                    )
                )
            }
        } else {
            val validCustom = state.lastUsedCustomFontId?.let { cid ->
                state.customFonts.firstOrNull { it.id == cid }
            }
            val base = TextBoxState(
                id = UUID.randomUUID().toString(),
                editingLayerId = null,
                text = "",
                centerNormX = 0.5f,
                centerNormY = 0.5f,
                align = tm.settings.defaultAlign,
                textColor = state.activeBrushColor,
                fontOption = state.lastUsedFontOption,
                customFontId = validCustom?.id,
                customFontName = validCustom?.name,
                fontWeight = state.lastUsedFontWeight,
                bold = state.lastUsedBold,
                italic = state.lastUsedItalic,
                activeTab = TextPanelTab.TEXT
            )
            val nextEditor = buildSmartTextStateForLine(base, line, tm, docW)
            _uiState.update {
                it.copy(
                    activeTextEditor = nextEditor,
                    textManagement = it.textManagement.copy(
                        activeLineIndex = line.index,
                        activePageNumber = line.pageNumber
                    ),
                    drawerExpanded = false,
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    activeInspector = ActiveInspector.NONE
                )
            }
        }
        val pfx = line.matchedPrefixText?.let { "$it → " } ?: ""
        showHud("Dimuat · $pfx${line.cleanText.take(22)}")
    }

    fun smartInsertActiveLine() {
        val tm = _uiState.value.textManagement
        val target = pickActiveQueueLineForInsertion(tm)
            ?: tm.activeLine?.takeIf { !it.isPageHeader && !it.isBlank }
        if (target == null) {
            showHud("Tidak ada baris teks dalam antrean")
            return
        }
        loadQueueLineIntoEditor(target.index)
    }

    fun openTextManagementTab(tab: TextPanelTab) {
        val state = _uiState.value
        val doc = state.document
        if (state.activeTextEditor != null) {
            updateTextEditor { it.copy(activeTab = tab) }
        } else if (doc != null) {
            val validCustom = state.lastUsedCustomFontId?.let { cid ->
                state.customFonts.firstOrNull { it.id == cid }
            }
            val editor = TextBoxState(
                id = UUID.randomUUID().toString(),
                text = "",
                centerNormX = 0.5f,
                centerNormY = 0.5f,
                align = state.textManagement.settings.defaultAlign,
                textColor = state.activeBrushColor,
                fontOption = state.lastUsedFontOption,
                customFontId = validCustom?.id,
                customFontName = validCustom?.name,
                fontWeight = state.lastUsedFontWeight,
                bold = state.lastUsedBold,
                italic = state.lastUsedItalic,
                activeTab = tab
            )
            _uiState.update {
                it.copy(
                    activeTool = CanvasTool.TEXT,
                    activeTextEditor = editor,
                    drawerExpanded = false,
                    toolPopoverOpen = false,
                    colorPickerOpen = false,
                    activeInspector = ActiveInspector.NONE
                )
            }
        }
    }

    // --- Prefix CRUD ---

    fun addScriptPrefix(prefix: TextScriptPrefix) {
        if (prefix.prefix.isBlank()) return
        updateTextManagement { tm ->
            val next = tm.prefixes + prefix
            reparseTextManagement(tm, prefixes = next)
        }
        syncActiveScriptLineToTextEditor()
        showHud("Prefix '${prefix.prefix}' ditambahkan")
    }

    fun updateScriptPrefix(updated: TextScriptPrefix) {
        updateTextManagement { tm ->
            val next = tm.prefixes.map { if (it.id == updated.id) updated else it }
            reparseTextManagement(tm, prefixes = next)
        }
        syncActiveScriptLineToTextEditor()
    }

    fun deleteScriptPrefix(prefixId: String) {
        updateTextManagement { tm ->
            val next = tm.prefixes.filterNot { it.id == prefixId }
            reparseTextManagement(tm, prefixes = next)
        }
        syncActiveScriptLineToTextEditor()
        showHud("Prefix dihapus")
    }

    fun toggleScriptPrefixEnabled(prefixId: String) {
        updateTextManagement { tm ->
            val next = tm.prefixes.map { if (it.id == prefixId) it.copy(enabled = !it.enabled) else it }
            reparseTextManagement(tm, prefixes = next)
        }
        syncActiveScriptLineToTextEditor()
    }

    fun toggleScriptPrefixIgnored(prefixId: String) {
        updateTextManagement { tm ->
            val next = tm.prefixes.map { if (it.id == prefixId) it.copy(ignored = !it.ignored) else it }
            reparseTextManagement(tm, prefixes = next)
        }
        syncActiveScriptLineToTextEditor()
    }

    // --- Style Folders & Presets CRUD ---

    fun selectStyleFolder(folderId: String?) {
        updateTextManagement(persist = false) { it.copy(selectedFolderId = folderId) }
    }

    fun addStyleFolder(name: String, parentId: String? = null) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val folder = TextStyleFolder(
            name = clean,
            parentId = parentId,
            sortOrder = _uiState.value.textManagement.styleFolders.size
        )
        updateTextManagement { tm ->
            tm.copy(styleFolders = tm.styleFolders + folder, selectedFolderId = folder.id)
        }
        showHud("Folder '$clean' dibuat")
    }

    fun deleteStyleFolder(folderId: String) {
        updateTextManagement { tm ->
            val removeIds = mutableSetOf(folderId)
            var changed = true
            while (changed) {
                changed = false
                tm.styleFolders.forEach { f ->
                    if (f.parentId in removeIds && removeIds.add(f.id)) changed = true
                }
            }
            val nextFolders = tm.styleFolders.filterNot { it.id in removeIds }
            val nextStyles = tm.stylePresets.map { s ->
                if (s.folderId in removeIds) s.copy(folderId = null) else s
            }
            tm.copy(
                styleFolders = nextFolders,
                stylePresets = nextStyles,
                selectedFolderId = if (tm.selectedFolderId in removeIds) null else tm.selectedFolderId
            )
        }
        showHud("Folder dihapus")
    }

    fun createOrUpdateTextStyle(preset: TextStylePreset) {
        updateTextManagement { tm ->
            val exists = tm.stylePresets.any { it.id == preset.id }
            val nextStyles = if (exists) {
                tm.stylePresets.map { if (it.id == preset.id) preset else it }
            } else {
                tm.stylePresets + preset.copy(sortOrder = tm.stylePresets.size)
            }
            reparseTextManagement(tm, styles = nextStyles)
        }
        syncActiveScriptLineToTextEditor()
    }

    fun duplicateTextStyle(styleId: String) {
        updateTextManagement { tm ->
            val src = tm.stylePresets.firstOrNull { it.id == styleId } ?: return@updateTextManagement tm
            val copy = src.copy(
                id = UUID.randomUUID().toString(),
                name = "${src.name} Salinan",
                sortOrder = tm.stylePresets.size
            )
            tm.copy(stylePresets = tm.stylePresets + copy)
        }
        showHud("Style diduplikasi")
    }

    fun renameTextStyle(styleId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        updateTextManagement { tm ->
            tm.copy(stylePresets = tm.stylePresets.map { if (it.id == styleId) it.copy(name = clean) else it })
        }
    }

    fun deleteTextStyle(styleId: String) {
        updateTextManagement { tm ->
            val nextStyles = tm.stylePresets.filterNot { it.id == styleId }
            val nextPrefixes = tm.prefixes.map { p -> if (p.styleId == styleId) p.copy(styleId = null) else p }
            val nextSettings = if (tm.settings.defaultStyleId == styleId) {
                tm.settings.copy(defaultStyleId = nextStyles.firstOrNull()?.id)
            } else tm.settings
            reparseTextManagement(tm, prefixes = nextPrefixes, styles = nextStyles, settings = nextSettings)
        }
        syncActiveScriptLineToTextEditor()
        showHud("Style dihapus")
    }

    fun reorderTextStyle(fromId: String, toId: String) {
        if (fromId == toId) return
        updateTextManagement { tm ->
            val list = tm.stylePresets.sortedBy { it.sortOrder }.toMutableList()
            val fromIdx = list.indexOfFirst { it.id == fromId }
            val toIdx = list.indexOfFirst { it.id == toId }
            if (fromIdx < 0 || toIdx < 0) return@updateTextManagement tm
            val item = list.removeAt(fromIdx)
            list.add(toIdx, item)
            val reindexed = list.mapIndexed { idx, p -> p.copy(sortOrder = idx) }
            tm.copy(stylePresets = reindexed)
        }
    }

    fun copyStyleFromActiveText(name: String, folderId: String? = null) {
        val editor = _uiState.value.activeTextEditor
            ?: _uiState.value.document?.layers?.firstOrNull { it.id == _uiState.value.selectedLayerId }?.textState
        if (editor == null) {
            showHud("Pilih layer teks terlebih dahulu")
            return
        }
        val cleanName = name.trim().ifBlank { "Style dari Canvas" }
        val preset = TextScriptEngine.buildPresetFromTextState(
            state = editor,
            name = cleanName,
            folderId = folderId ?: _uiState.value.textManagement.selectedFolderId
        )
        createOrUpdateTextStyle(preset)
        showHud("Style '$cleanName' disimpan")
    }

    fun applyTextStylePreset(styleId: String) {
        val preset = _uiState.value.textManagement.stylePresets.firstOrNull { it.id == styleId } ?: return
        updateTextEditor { cur ->
            TextScriptEngine.applyPresetToTextState(cur, preset)
        }
        showHud("Style diterapkan: ${preset.name}")
    }

    fun applyTextPrefix(prefixId: String) {
        val tm = _uiState.value.textManagement
        val prefix = tm.prefixes.firstOrNull { it.id == prefixId } ?: return
        val preset = prefix.styleId?.let { id -> tm.stylePresets.firstOrNull { it.id == id } }
        if (preset != null) {
            updateTextEditor { cur -> TextScriptEngine.applyPresetToTextState(cur, preset).copy(detectedPrefixLabel = prefix.prefix) }
            showHud("Prefix '${prefix.prefix}' diterapkan · ${preset.name}")
        } else {
            updateTextEditor { com.example.engine.model.TextSpanOps.applyPrefixColor(it, prefix.colorArgb).copy(detectedPrefixLabel = prefix.prefix) }
            showHud("Prefix '${prefix.prefix}' diterapkan")
        }
    }

    fun updateTextScriptSettings(transform: (TextScriptSettings) -> TextScriptSettings) {
        updateTextManagement { tm ->
            val nextSettings = transform(tm.settings)
            reparseTextManagement(tm, settings = nextSettings)
        }
        syncActiveScriptLineToTextEditor()
    }

    // --- TXT Script & JSON Styles Import/Export (SAF) ---

    fun importScriptTxtUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (content == null) {
                showHud("Gagal membaca file TXT")
                return@launch
            }
            pasteFullScript(content)
        }
    }

    fun exportScriptTxtUri(context: Context, uri: Uri) {
        val scriptText = _uiState.value.textManagement.fullScriptText
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(scriptText)
                    } != null
                }.getOrDefault(false)
            }
            showHud(if (ok) "Naskah TXT berhasil diekspor" else "Gagal mengekspor TXT")
        }
    }

    private fun applyImportedStylePack(pack: TextManagementRepository.ImportedStylePack) {
        updateTextManagement { tm ->
            val mergedFolders = (tm.styleFolders.filterNot { ex -> pack.folders.any { it.id == ex.id } } + pack.folders)
                .mapIndexed { idx, f -> f.copy(sortOrder = idx) }
            val mergedStyles = if (pack.styles.isNotEmpty()) {
                val baseOffset = tm.stylePresets.size
                val existingFiltered = tm.stylePresets.filterNot { ex -> pack.styles.any { it.id == ex.id } }
                existingFiltered + pack.styles.mapIndexed { idx, s -> s.copy(sortOrder = baseOffset + idx) }
            } else tm.stylePresets

            val mergedPrefixes = if (pack.prefixes.isNotEmpty()) {
                val incomingIds = pack.prefixes.map { it.id }.toSet()
                val incomingActiveTokens = pack.prefixes
                    .filter { it.enabled }
                    .map { it.prefix.trim().lowercase() }
                    .toSet()
                val existingUpdated = tm.prefixes
                    .filterNot { it.id in incomingIds }
                    .map { ex ->
                        if (ex.enabled && !ex.ignored && ex.prefix.trim().lowercase() in incomingActiveTokens) {
                            ex.copy(enabled = false)
                        } else ex
                    }
                existingUpdated + pack.prefixes
            } else tm.prefixes

            val nextFolderId = pack.folders.firstOrNull()?.id ?: tm.selectedFolderId
            reparseTextManagement(
                tm.copy(styleFolders = mergedFolders, selectedFolderId = nextFolderId),
                prefixes = mergedPrefixes,
                styles = mergedStyles
            )
        }
        syncActiveScriptLineToTextEditor()
        val missingNote = if (pack.unmatchedFontNames.isNotEmpty()) {
            " · ${pack.unmatchedFontNames.size} fon belum terpasang"
        } else ""
        showHud("Impor '${pack.packName}' · ${pack.styles.size} style · ${pack.prefixes.size} prefix$missingNote")
    }

    fun importTextStylesFromJsonText(raw: String) {
        val installed = _uiState.value.customFonts
        TextManagementRepository.importStylePackJson(raw, installed)
            .onSuccess { pack -> applyImportedStylePack(pack) }
            .onFailure { showHud("JSON tidak valid: ${it.message ?: "format salah"}") }
    }

    fun importTextStylesFromUrl(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            showHud("Masukkan tautan Google Drive, URL JSON, atau teks JSON")
            return
        }
        // Allow directly pasting raw JSON into the same dialog
        if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            importTextStylesFromJsonText(trimmed)
            return
        }
        val downloadUrl = TextManagementRepository.convertGoogleDriveUrlToDownloadUrl(trimmed)
        if (!downloadUrl.startsWith("https://", ignoreCase = true) && !downloadUrl.startsWith("http://", ignoreCase = true)) {
            showHud("URL harus diawali https:// atau tempel isi JSON")
            return
        }
        showHud("Mengunduh preset dari tautan...")
        val installed = _uiState.value.customFonts
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    var currentUrl = downloadUrl
                    var redirects = 0
                    while (redirects < 6) {
                        val conn = (java.net.URL(currentUrl).openConnection() as java.net.HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 12000
                            readTimeout = 15000
                            instanceFollowRedirects = false
                            setRequestProperty("User-Agent", "KromaReverse/1.0")
                        }
                        try {
                            val code = conn.responseCode
                            if (code in 300..399) {
                                val loc = conn.getHeaderField("Location") ?: error("Redirect kosong (HTTP $code)")
                                currentUrl = java.net.URL(java.net.URL(currentUrl), loc).toString()
                                redirects++
                                continue
                            }
                            check(code in 200..299) { "Gagal mengunduh (HTTP $code)" }
                            return@runCatching conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        } finally {
                            conn.disconnect()
                        }
                    }
                    error("Terlalu banyak redirect dari tautan")
                }
            }
            result.onSuccess { raw ->
                TextManagementRepository.importStylePackJson(raw, installed)
                    .onSuccess { pack -> applyImportedStylePack(pack) }
                    .onFailure { showHud("JSON tidak valid: ${it.message ?: "format salah"}") }
            }.onFailure { err ->
                showHud(err.message ?: "Gagal mengunduh file JSON")
            }
        }
    }

    fun importTextStylesJsonUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }.getOrNull()
            }
            if (raw.isNullOrBlank()) {
                showHud("Gagal membaca file JSON")
                return@launch
            }
            importTextStylesFromJsonText(raw)
        }
    }

    private fun autoLinkInstalledFontToStyles(rec: CustomFontRecord) {
        linkStylesToFont(rec.name, rec)
    }

    /** Points styles still asking for [wantedName] at the installed font [rec]. */
    private fun linkStylesToFont(wantedName: String, rec: CustomFontRecord) {
        val installedKey = TextManagementRepository.normalizeFontKey(wantedName)
        if (installedKey.isEmpty()) return
        var linkedCount = 0
        updateTextManagement { tm ->
            val nextStyles = tm.stylePresets.map { st ->
                val wanted = st.customFontName
                if (st.customFontId == null && !wanted.isNullOrBlank() &&
                    TextManagementRepository.normalizeFontKey(wanted) == installedKey
                ) {
                    linkedCount++
                    st.copy(customFontId = rec.id, customFontName = rec.name)
                } else st
            }
            if (linkedCount > 0) reparseTextManagement(tm, styles = nextStyles) else tm
        }
        if (linkedCount > 0) syncActiveScriptLineToTextEditor()
    }

    fun exportTextStylesJsonUri(context: Context, uri: Uri) {
        val tm = _uiState.value.textManagement
        val json = TextManagementRepository.exportStylesJson(
            folders = tm.styleFolders,
            styles = tm.stylePresets,
            prefixes = tm.prefixes
        )
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use {
                        it.write(json)
                    } != null
                }.getOrDefault(false)
            }
            showHud(if (ok) "Text Styles JSON berhasil diekspor" else "Gagal mengekspor JSON")
        }
    }

    /** Begins a direct rotate/resize/move gesture on an already-committed TYPE_LAYER. */
    fun beginTextLayerTransform(layerId: String) {
        val state = _uiState.value
        if (state.activeTextEditor != null) return
        // Cancel any pending commit composite so consecutive drags/rotations never feel locked
        textTransformCommitJob?.cancel()
        isCommittingTextTransform = false
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == layerId && it.kind == LayerKind.TYPE_LAYER && !it.locked } ?: return
        val ts = if (state.transformingTextLayerId == layerId && state.activeTextTransform != null) {
            state.activeTextTransform
        } else {
            layer.textState
        } ?: return
        if (textTransformInitialDoc == null) {
            textTransformInitialDoc = doc
        }
        _uiState.update {
            it.copy(
                selectedLayerId = layer.id,
                transformingTextLayerId = layer.id,
                activeTextTransform = ts.copy(editingLayerId = layer.id)
            )
        }
        scheduleRender(doc, immediate = true, excludedOverride = setOf(layer.id))
    }

    fun updateTextLayerTransform(transform: (TextBoxState) -> TextBoxState) {
        _uiState.update { s ->
            val cur = s.activeTextTransform ?: return@update s
            val updated = transform(cur)
            s.copy(
                activeTextTransform = updated.copy(
                    id = cur.id,
                    editingLayerId = cur.editingLayerId
                )
            )
        }
    }

    /** Commits the post-edit text transform cleanly with a single undo step and non-blocking re-grab. */
    fun commitTextLayerTransform() {
        val state = _uiState.value
        val layerId = state.transformingTextLayerId ?: return
        val updatedTs = state.activeTextTransform ?: return
        val doc = state.document ?: return
        val prevSnapshot = textTransformInitialDoc ?: doc

        val origLayer = doc.layers.firstOrNull { it.id == layerId } ?: run {
            textTransformInitialDoc = null
            _uiState.update { it.copy(activeTextTransform = null, transformingTextLayerId = null) }
            scheduleRender(doc, immediate = true, excludedOverride = emptySet())
            return
        }
        val origTs = prevSnapshot.layers.firstOrNull { it.id == layerId }?.textState ?: origLayer.textState
        val changed = origTs == null ||
            kotlin.math.abs(origTs.centerNormX - updatedTs.centerNormX) > 1e-4f ||
            kotlin.math.abs(origTs.centerNormY - updatedTs.centerNormY) > 1e-4f ||
            kotlin.math.abs(origTs.rotationDeg - updatedTs.rotationDeg) > 1e-3f ||
            kotlin.math.abs(origTs.scaleX - updatedTs.scaleX) > 1e-4f ||
            kotlin.math.abs(origTs.scaleY - updatedTs.scaleY) > 1e-4f ||
            kotlin.math.abs(origTs.skewX - updatedTs.skewX) > 1e-4f ||
            kotlin.math.abs(origTs.skewY - updatedTs.skewY) > 1e-4f ||
            kotlin.math.abs(origTs.boxWidthNorm - updatedTs.boxWidthNorm) > 1e-4f ||
            origTs.boxWidthManual != updatedTs.boxWidthManual

        val nextDoc = if (changed) {
            doc.copy(
                layers = doc.layers.map { l ->
                    if (l.id == layerId) {
                        l.copy(
                            bitmap = null,
                            textState = updatedTs.copy(editingLayerId = layerId)
                        )
                    } else l
                }
            )
        } else doc

        // Update document textState immediately so re-grabbing never jumps back while background compositing runs
        if (changed) {
            syncDocInState(nextDoc, markDirty = true)
        }

        textTransformCommitJob?.cancel()
        isCommittingTextTransform = true
        renderJob?.cancel()
        textTransformCommitJob = viewModelScope.launch {
            try {
                val lutMap = state.luts.associateBy { it.id }
                val wireframe = state.showFallbackWireframe
                val latestDocForTransform = _uiState.value.document
                val layerStillExists = latestDocForTransform?.layers?.any { it.id == layerId } ?: doc.layers.any { it.id == layerId }
                if (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == false) {
                    return@launch
                }
                if (!layerStillExists) {
                    showHud("Layer teks sudah dihapus")
                    textTransformInitialDoc = null
                    _uiState.update { it.copy(activeTextTransform = null, transformingTextLayerId = null) }
                    return@launch
                }
                val finalDoc = if (latestDocForTransform != null && latestDocForTransform !== nextDoc) {
                    latestDocForTransform.copy(
                        layers = latestDocForTransform.layers.map { l ->
                            if (l.id == layerId) {
                                l.copy(
                                    bitmap = null,
                                    textState = updatedTs.copy(editingLayerId = layerId)
                                )
                            } else l
                        }
                    )
                } else nextDoc
                val composed = withContext(Dispatchers.Default) {
                    CompositorEngine.composite(
                        doc = finalDoc,
                        lutCatalog = lutMap,
                        maxDim = adaptiveBudget.previewMaxDimHq,
                        showFallbackWireframe = wireframe,
                        excludedLayerIds = emptySet(),
                        maxPixels = adaptiveBudget.previewMaxPixelsHq
                    )
                }
                val hist = withContext(Dispatchers.Default) { CompositorEngine.computeHistogram(composed) }
                if (kotlinx.coroutines.currentCoroutineContext()[Job]?.isActive == false) {
                    return@launch
                }
                textTransformInitialDoc = null
                if (changed) pushHistory(prevSnapshot, "Transform teks: ${origLayer.name}")
                warmProxyCache.put(finalDoc.id, composed)
                rememberHistoryPreview(finalDoc, previewRenderKey(state), composed)
                syncDocInState(finalDoc, markDirty = changed) { s ->
                    s.copy(
                        activeTextTransform = null,
                        transformingTextLayerId = null,
                        renderedPreview = if (s.activeDocId == finalDoc.id) composed else s.renderedPreview,
                        previewExcludedLayerIds = if (s.activeDocId == finalDoc.id) emptySet() else s.previewExcludedLayerIds,
                        histogram = if (s.activeDocId == nextDoc.id) hist else s.histogram,
                        cacheStatuses = s.cacheStatuses + (nextDoc.id to DocCacheStatus.READY),
                        isRendering = false
                    )
                }
            } finally {
                isCommittingTextTransform = false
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

    fun commitLoupeColor(colorArgb: Int, hex: String) {
        val cleanColor = Color.rgb(Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        _uiState.update {
            it.copy(
                activeBrushColor = cleanColor,
                recentBrushColors = (listOf(cleanColor) + it.recentBrushColors.filterNot { c -> c == cleanColor }).take(8),
                loupe = it.loupe.copy(active = false)
            )
        }
        showHud("Pipet: $hex")
    }

    fun toggleShowRetouchMask() {
        _uiState.update { it.copy(showRetouchMaskOverlay = !it.showRetouchMaskOverlay) }
    }

    fun toggleCloneSourceLock() {
        val next = !_uiState.value.cloneSourceLocked
        _uiState.update { it.copy(cloneSourceLocked = next, cloneSettingSource = false) }
        showHud(if (next) "Sumber Clone: Tetap" else "Sumber Clone: Ikut gerak")
    }

    fun startPickingCloneSource() {
        _uiState.update { it.copy(cloneSettingSource = true) }
        val toolLabel = if (_uiState.value.activeTool == CanvasTool.HEALING_BRUSH) "Healing" else "Clone"
        showHud("Ketuk kanvas untuk menentukan sumber $toolLabel")
    }

    fun setCloneSource(normX: Float, normY: Float) {
        _uiState.update {
            it.copy(
                cloneSourceNorm = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f),
                cloneSettingSource = false
            )
        }
        showHud("Sumber Clone diatur")
    }

    fun toggleRetouchSettingsSheet(open: Boolean) {
        if (open) refreshLocalAiModels()
        _uiState.update { it.copy(retouchSettingsOpen = open) }
    }

    fun updateRemoveToolSettings(settings: RemoveToolSettings) {
        _uiState.update {
            it.copy(
                removeToolSettings = settings,
                cloneSourceLocked = !settings.cloneAligned
            )
        }
    }

    fun toggleRemoveEraseMaskMode() {
        _uiState.update { s ->
            val next = !s.removeToolSettings.eraseMaskMode
            s.copy(removeToolSettings = s.removeToolSettings.copy(eraseMaskMode = next))
        }
    }

    fun cycleRemoveAlgorithmMode() {
        val entries = RemoveAlgorithmMode.entries
        _uiState.update { s ->
            val idx = entries.indexOf(s.removeToolSettings.algorithmMode)
            val next = entries[(idx + 1) % entries.size]
            s.copy(removeToolSettings = s.removeToolSettings.copy(algorithmMode = next))
        }
        val label = _uiState.value.removeToolSettings.algorithmMode.label
        showHud("Mode Hapus: $label")
    }

    fun refreshLocalAiModels() {
        val ctx = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            val models = OnnxLamaEngine.listAvailableModels(ctx)
            var selectedPath: String? = null
            _uiState.update { s ->
                val activeId = s.activeOnnxModelId
                val stillValid = activeId != null && models.any { it.id == activeId && it.kind == LocalAiModelKind.LAMA_ONNX }
                val autoOnnx = if (stillValid) activeId else models.firstOrNull { it.kind == LocalAiModelKind.LAMA_ONNX }?.id
                selectedPath = models.firstOrNull { it.id == autoOnnx && it.kind == LocalAiModelKind.LAMA_ONNX }?.filePath
                s.copy(localAiModels = models, activeOnnxModelId = autoOnnx)
            }
            // Warm the session off the UI thread so the first Remove stroke avoids model-load latency.
            selectedPath?.let { path -> runCatching { OnnxLamaEngine.ensureSessionLoaded(path, _uiState.value.removeToolSettings.useNnapi) } }
        }
    }

    fun selectActiveOnnxModel(modelId: String?) {
        if (modelId == null) OnnxLamaEngine.release() else {
            val path = _uiState.value.localAiModels.firstOrNull { it.id == modelId && it.kind == LocalAiModelKind.LAMA_ONNX }?.filePath
            if (path != null) viewModelScope.launch(Dispatchers.IO) {
                runCatching { OnnxLamaEngine.ensureSessionLoaded(path, _uiState.value.removeToolSettings.useNnapi) }
            }
        }
        _uiState.update { it.copy(activeOnnxModelId = modelId) }
        val name = _uiState.value.localAiModels.firstOrNull { it.id == modelId }?.name ?: "Hybrid Rust Lokal"
        showHud("Mesin AI: $name")
    }

    fun importLocalAiModel(context: Context, uri: Uri) {
        val displayName = resolveDisplayName(context, uri)
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    removeProcessing = RemoveProcessingState(
                        active = true,
                        stageLabel = "Menyalin & memvalidasi model lokal…",
                        progress = 0.35f,
                        engineBadge = "Offline Import",
                        canCancel = false,
                        indeterminate = true
                    )
                )
            }
            val result = withContext(Dispatchers.IO) {
                OnnxLamaEngine.importModelFromUri(context, uri, displayName)
            }
            _uiState.update { it.copy(removeProcessing = RemoveProcessingState()) }
            result.onSuccess { info ->
                refreshLocalAiModels()
                if (info.kind == LocalAiModelKind.LAMA_ONNX) {
                    _uiState.update { it.copy(activeOnnxModelId = info.id) }
                }
                showHud("Model lokal siap: ${info.name}")
            }.onFailure { err ->
                showHud(err.message ?: "Gagal mengimpor model lokal")
            }
        }
    }

    fun deleteLocalAiModel(info: LocalAiModelInfo) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = OnnxLamaEngine.deleteModel(info)
            if (ok) {
                refreshLocalAiModels()
                withContext(Dispatchers.Main) {
                    showHud("Model dihapus: ${info.name}")
                }
            }
        }
    }

    fun downloadLocalAiModel(spec: DownloadableAiModel) {
        if (_uiState.value.modelDownloadState.active) {
            showHud("Unduhan model sedang berlangsung…")
            return
        }
        val ctx = getApplication<Application>()
        modelDownloadJob?.cancel()
        modelDownloadCancelled.set(false)
        _uiState.update {
            it.copy(
                modelDownloadState = ModelDownloadState(
                    active = true,
                    modelId = spec.id,
                    fileName = spec.fileName,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = spec.approxSizeMb.toLong() * 1024L * 1024L,
                    statusText = "Menghubungkan ke server model…",
                    errorMessage = null
                )
            )
        }
        modelDownloadJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                OnnxLamaEngine.downloadModel(
                    context = ctx,
                    spec = spec,
                    cancelled = modelDownloadCancelled,
                    onProgress = { downloaded, total, statusText ->
                        if (!modelDownloadCancelled.get()) {
                            val pct = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            _uiState.update { s ->
                                s.copy(
                                    modelDownloadState = s.modelDownloadState.copy(
                                        active = true,
                                        progress = pct,
                                        downloadedBytes = downloaded,
                                        totalBytes = total,
                                        statusText = statusText,
                                        errorMessage = null
                                    )
                                )
                            }
                        }
                    }
                )
            }
            if (modelDownloadCancelled.get()) {
                _uiState.update { it.copy(modelDownloadState = ModelDownloadState()) }
                showHud("Unduhan model dibatalkan")
                return@launch
            }
            result.onSuccess { info ->
                _uiState.update {
                    it.copy(
                        modelDownloadState = ModelDownloadState(),
                        activeOnnxModelId = info.id
                    )
                }
                refreshLocalAiModels()
                showHud("Model siap offline: ${spec.displayName}")
            }.onFailure { err ->
                val msg = err.message ?: "Gagal mengunduh model AI lokal"
                _uiState.update {
                    it.copy(
                        modelDownloadState = ModelDownloadState(
                            active = false,
                            modelId = spec.id,
                            fileName = spec.fileName,
                            errorMessage = msg
                        )
                    )
                }
                showHud(msg)
            }
        }
    }

    fun cancelModelDownload() {
        modelDownloadCancelled.set(true)
        modelDownloadJob?.cancel()
        _uiState.update { it.copy(modelDownloadState = ModelDownloadState()) }
        showHud("Unduhan model dibatalkan")
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    fun beginRemoveStroke() {
        val count = _uiState.value.removeMaskPoints.size
        if (!_uiState.value.removeToolSettings.eraseMaskMode) {
            if (removeStrokeHistory.isEmpty() || removeStrokeHistory.last() != count) {
                removeStrokeHistory.add(count)
            }
        }
        lastRemoveNorm = null
    }

    fun appendRemoveStrokePoint(normX: Float, normY: Float) {
        val eraseMode = _uiState.value.removeToolSettings.eraseMaskMode
        _uiState.update { s ->
            val target = normX.coerceIn(0f, 1f) to normY.coerceIn(0f, 1f)
            if (eraseMode) {
                val r = s.removeBrushRadiusNorm.coerceAtLeast(0.02f) * 1.15f
                val rSq = r * r
                val filtered = s.removeMaskPoints.filterNot { pt ->
                    val dx = pt.first - target.first
                    val dy = pt.second - target.second
                    dx * dx + dy * dy <= rSq
                }
                lastRemoveNorm = target
                return@update s.copy(removeMaskPoints = filtered)
            }
            val prev = lastRemoveNorm
            val added = if (prev != null) {
                val dx = target.first - prev.first
                val dy = target.second - prev.second
                val dist = kotlin.math.hypot(dx, dy)
                val step = (s.removeBrushRadiusNorm * 0.42f).coerceAtLeast(0.008f)
                if (dist > step && dist < 0.35f) {
                    val count = (dist / step).toInt().coerceAtMost(24)
                    (1..count).map { i ->
                        val t = i.toFloat() / count.toFloat()
                        (prev.first + dx * t).coerceIn(0f, 1f) to (prev.second + dy * t).coerceIn(0f, 1f)
                    }
                } else {
                    listOf(target)
                }
            } else {
                listOf(target)
            }
            lastRemoveNorm = target
            s.copy(removeMaskPoints = (s.removeMaskPoints + added).takeLast(900))
        }
    }

    fun clearRemoveMask() {
        removeStrokeHistory.clear()
        lastRemoveNorm = null
        _uiState.update {
            it.copy(
                removeMaskPoints = emptyList(),
                removeToolSettings = it.removeToolSettings.copy(eraseMaskMode = false)
            )
        }
        showHud("Masker hapus dibersihkan")
    }

    fun cancelRemoveProcessing() {
        removeCancelled.set(true)
        OnnxLamaEngine.terminateActiveRuns()
        removeJob?.cancel()
        _uiState.update { it.copy(removeProcessing = RemoveProcessingState(), isRendering = false) }
        showHud("Proses hapus dibatalkan")
    }

    fun toggleRemovePreviewCompare() {
        _uiState.update { s ->
            val p = s.removePreview ?: return@update s
            s.copy(removePreview = p.copy(showBefore = !p.showBefore))
        }
    }

    fun discardRemovePreview() {
        _uiState.update { it.copy(removePreview = null) }
        showHud("Pratinjau dibatalkan")
    }

    fun commitRemovePreview() {
        val state = _uiState.value
        val preview = state.removePreview ?: return
        val doc = state.document ?: return
        val idx = doc.layers.indexOfFirst { it.id == preview.layerId }
        if (idx < 0) {
            _uiState.update { it.copy(removePreview = null) }
            return
        }
        pushHistory(doc, "Hapus Objek")
        val nextLayers = doc.layers.toMutableList()
        nextLayers[idx] = nextLayers[idx].copy(bitmap = preview.resultBitmap)
        val nextDoc = doc.copy(layers = nextLayers)
        removeStrokeHistory.clear()
        lastRemoveNorm = null
        lastAppliedRemovePoints = emptyList()
        lastAppliedRemoveLayerId = null
        syncDocInState(nextDoc, markDirty = true) {
            it.copy(removeMaskPoints = emptyList(), removePreview = null)
        }
        scheduleRender(nextDoc, immediate = true)
        showHud("Disimpan (${preview.engineUsed}) · ${preview.layerName}")
    }

    fun rerunRemovePreview() {
        val state = _uiState.value
        val preview = state.removePreview ?: return
        if (lastAppliedRemovePoints.isEmpty()) {
            discardRemovePreview()
            return
        }
        val doc = state.document ?: return
        val idx = doc.layers.indexOfFirst { it.id == (lastAppliedRemoveLayerId ?: preview.layerId) }
        if (idx < 0) return
        val points = lastAppliedRemovePoints
        _uiState.update { it.copy(removePreview = null, removeMaskPoints = points) }
        applyRemoveStroke()
    }

    private fun resolveRetouchLayerIndex(doc: KromaDocument, selectedId: String?): Int? {
        if (selectedId == null) {
            showHud("Pilih layer gambar terlebih dahulu")
            return null
        }
        val selected = doc.layers.indexOfFirst { it.id == selectedId }
        if (selected < 0) {
            showHud("Pilih layer gambar terlebih dahulu")
            return null
        }
        val layer = doc.layers[selected]
        if (layer.kind != LayerKind.RASTER) {
            showHud("Layer \"${layer.name}\" bukan layer gambar")
            return null
        }
        if (!layer.visible) {
            showHud("Layer \"${layer.name}\" tersembunyi · tampilkan dulu")
            return null
        }
        if (layer.locked) {
            showHud("Layer \"${layer.name}\" terkunci · buka kunci dulu")
            return null
        }
        if (layer.bitmap == null || layer.bitmap.isRecycled) {
            showHud("Layer \"${layer.name}\" belum memiliki gambar")
            return null
        }
        return selected
    }

    fun applyRemoveStroke() {
        val state = _uiState.value
        if (state.removeProcessing.active || removeJob?.isActive == true) return
        val doc = state.document ?: return
        if (state.removeMaskPoints.isEmpty()) {
            showHud("Oles area yang ingin dihapus terlebih dahulu")
            return
        }
        val targetIdx = resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        val targetLayer = doc.layers[targetIdx]
        val srcBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return
        val pointsSnapshot = state.removeMaskPoints.toList()
        val radiusNorm = state.removeBrushRadiusNorm
        val settings = state.removeToolSettings
        val lutMap = state.luts.associateBy { it.id }
        val hasNeighborLayers = settings.sampleAllLayers && doc.layers.size > 1
        val activeOnnxPath = state.localAiModels
            .firstOrNull { it.id == state.activeOnnxModelId && it.kind == LocalAiModelKind.LAMA_ONNX }
            ?.filePath
            ?: state.localAiModels.firstOrNull { it.kind == LocalAiModelKind.LAMA_ONNX }?.filePath

        removeJob?.cancel()
        removeCancelled = AtomicBoolean(false)
        val cancelFlag = removeCancelled
        lastAppliedRemovePoints = pointsSnapshot
        lastAppliedRemoveLayerId = targetLayer.id

        removeJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    removeProcessing = RemoveProcessingState(
                        active = true,
                        stageLabel = "Menyiapkan area & konteks…",
                        progress = 0.04f,
                        engineBadge = if (activeOnnxPath != null) "LaMa AI Lokal" else settings.algorithmMode.label,
                        canCancel = true
                    )
                )
            }
            val result = try {
                withContext(Dispatchers.Default) {
                    var contextBmp: Bitmap? = null
                    try {
                        contextBmp = if (hasNeighborLayers) {
                            CompositorEngine.composite(
                                doc = doc,
                                lutCatalog = lutMap,
                                maxDim = maxOf(srcBmp.width, srcBmp.height)
                                    .coerceAtMost(minOf(adaptiveBudget.maxRemoveContextDim, settings.qualityPreset.maxContextDim)),
                                showFallbackWireframe = false,
                                excludedLayerIds = setOf(targetLayer.id),
                                maxPixels = adaptiveBudget.previewMaxPixelsHq
                            )
                        } else null
                        PatchRemoveEngine.removeMaskedRegionWithOptions(
                            source = srcBmp,
                            maskPointsNorm = pointsSnapshot,
                            brushRadiusNorm = radiusNorm,
                            settings = settings,
                            contextReference = contextBmp,
                            activeOnnxModelPath = activeOnnxPath,
                            cancelled = cancelFlag,
                            onProgress = { progress, stageLabel, engineBadge ->
                                if (!cancelFlag.get()) {
                                    _uiState.update { s ->
                                        s.copy(
                                            removeProcessing = RemoveProcessingState(
                                                active = true,
                                                stageLabel = stageLabel,
                                                indeterminate = stageLabel.startsWith("Menjalankan inferensi") && " bagian " !in stageLabel,
                                                progress = progress.coerceIn(0f, 1f),
                                                engineBadge = engineBadge,
                                                canCancel = true
                                            )
                                        )
                                    }
                                }
                            }
                        )
                    } finally {
                        if (contextBmp != null && contextBmp !== srcBmp && !contextBmp.isRecycled) {
                            contextBmp.recycle()
                        }
                    }
                }
            } catch (error: Throwable) {
                _uiState.update { it.copy(removeProcessing = RemoveProcessingState()) }
                if (!cancelFlag.get()) {
                    showHud(
                        if (error is OutOfMemoryError) "Memori tidak cukup untuk Retouch. Coba kualitas Cepat atau area lebih kecil."
                        else "Retouch gagal: ${error.message?.take(100) ?: error.javaClass.simpleName}"
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(removeProcessing = RemoveProcessingState()) }
            if (result.cancelled || cancelFlag.get()) return@launch

            if (settings.autoPreviewBeforeCommit) {
                val fallbackMetrics = result.metrics ?: com.example.engine.retouch.RegionMetrics(
                    holePixels = 0,
                    holeFraction = 0f,
                    edgeDensity = 0f,
                    lowChromaRatio = 0f,
                    isMangaLike = false,
                    isHalftoneLike = false,
                    isSmallSpot = false,
                    isGradientOrFlat = false,
                    recommendedMode = settings.algorithmMode
                )
                _uiState.update {
                    it.copy(
                        removePreview = RemovePreviewState(
                            layerId = targetLayer.id,
                            layerName = targetLayer.name,
                            originalBitmap = srcBmp,
                            resultBitmap = result.bitmap,
                            engineUsed = result.engineTag,
                            elapsedMs = result.elapsedMs,
                            metrics = fallbackMetrics,
                            showBefore = false
                        )
                    )
                }
                showHud("Pratinjau siap · ${result.engineTag} (${result.elapsedMs}ms)")
            } else {
                pushHistory(doc, "Hapus Objek")
                val nextLayers = doc.layers.toMutableList()
                nextLayers[targetIdx] = targetLayer.copy(bitmap = result.bitmap)
                val nextDoc = doc.copy(layers = nextLayers)
                removeStrokeHistory.clear()
                lastRemoveNorm = null
                syncDocInState(nextDoc, markDirty = true) { it.copy(removeMaskPoints = emptyList()) }
                scheduleRender(nextDoc, immediate = true)
                showHud("Dihapus (${result.engineTag}) · ${result.elapsedMs}ms")
            }
        }
    }

    private fun retouchRadiusNorm(doc: KromaDocument, brushSizePx: Float): Float {
        val minDim = minOf(doc.width, doc.height).coerceAtLeast(1).toFloat()
        return ((brushSizePx * 0.5f) / minDim).coerceIn(2f / minDim, 220f / minDim)
    }

    /** Flattens visible raster layers once per stroke for Clone / Healing "Sampel Semua Layer". */
    private fun buildCloneSourceSnapshot(doc: KromaDocument, fallback: Bitmap): Bitmap {
        val w = fallback.width
        val h = fallback.height
        val settings = _uiState.value.removeToolSettings
        val compatibleVisible = doc.layers.count {
            it.visible && it.kind == LayerKind.RASTER && it.bitmap != null &&
                !it.bitmap.isRecycled && it.bitmap.width == w && it.bitmap.height == h
        }
        if (!settings.sampleAllLayers || compatibleVisible <= 1) {
            return fallback.copy(Bitmap.Config.ARGB_8888, false)
        }
        val comp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(comp)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
        for (layer in doc.layers) {
            if (!layer.visible || layer.kind != LayerKind.RASTER) continue
            val bmp = layer.bitmap?.takeIf { !it.isRecycled && it.width == w && it.height == h } ?: continue
            paint.alpha = (layer.opacity.coerceIn(0f, 1f) * 255f).toInt().coerceIn(0, 255)
            canvas.drawBitmap(bmp, 0f, 0f, paint)
        }
        return comp
    }

    private fun rollbackRetouchStroke(docId: String, label: String) {
        val stack = undoStackFor(docId)
        if (stack.isEmpty()) return
        val prev = stack.removeLast()
        val labels = historyLabelsFor(docId)
        if (labels.size > 1 && labels.last().label == label) labels.removeAt(labels.lastIndex)
        syncDocInState(prev, markDirty = stack.isNotEmpty()) {
            it.copy(
                historyEntries = labels.toList(),
                historyIndex = stack.size.coerceIn(0, (labels.size - 1).coerceAtLeast(0))
            )
        }
        scheduleRender(prev, immediate = true)
    }

    fun paintSpotHealStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        val targetIdx = if (spotHealStrokeStarted && spotHealTargetLayerIdx in doc.layers.indices) {
            spotHealTargetLayerIdx
        } else {
            resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        }
        val targetLayer = doc.layers[targetIdx]
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return
        if (!spotHealStrokeStarted) {
            pushHistory(doc, "Spot Heal")
            spotHealStrokeStarted = true
            spotHealTargetLayerIdx = targetIdx
            spotHealWorkingBitmap = existingBmp.copy(Bitmap.Config.ARGB_8888, true)
            spotHealSourceSnapshot = existingBmp.copy(Bitmap.Config.ARGB_8888, false)
            spotHealDabCount = 0
        }
        val workBmp = spotHealWorkingBitmap ?: existingBmp.copy(Bitmap.Config.ARGB_8888, true).also {
            spotHealWorkingBitmap = it
        }
        val updated = PatchRemoveEngine.spotHealDab(
            target = workBmp,
            normX = nx,
            normY = ny,
            radiusNorm = retouchRadiusNorm(doc, state.activeBrushSizePx),
            hardness = state.brushHardness.coerceIn(0.15f, 0.9f),
            sourceSnapshot = spotHealSourceSnapshot,
            selection = state.selectionState
        )
        spotHealWorkingBitmap = updated
        spotHealDabCount++
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRenderLive(nextDoc)
    }

    fun endSpotHealStroke() {
        if (!spotHealStrokeStarted) return
        spotHealStrokeStarted = false
        if (_uiState.value.isRecordingAction) recordActionIfActive("Spot Heal", "Heal", ActionOp.RecordedRetouchStroke("Spot Heal", spotHealDabCount))
        spotHealWorkingBitmap = null
        spotHealSourceSnapshot = null
        spotHealTargetLayerIdx = -1
        spotHealDabCount = 0
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun cancelSpotHealStroke() {
        if (!spotHealStrokeStarted) return
        val docId = _uiState.value.document?.id
        spotHealStrokeStarted = false
        spotHealWorkingBitmap = null
        spotHealSourceSnapshot = null
        spotHealTargetLayerIdx = -1
        spotHealDabCount = 0
        if (docId != null) rollbackRetouchStroke(docId, "Spot Heal")
    }

    fun paintCloneStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        if (state.cloneSettingSource) {
            setCloneSource(nx, ny)
            return
        }
        val isHealing = state.activeTool == CanvasTool.HEALING_BRUSH
        val targetIdx = if (cloneStrokeStarted && cloneTargetLayerIdx in doc.layers.indices) {
            cloneTargetLayerIdx
        } else {
            resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        }
        val targetLayer = doc.layers[targetIdx]
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return

        if (!cloneStrokeStarted) {
            val label = if (isHealing) "Healing Brush" else "Clone"
            pushHistory(doc, label)
            cloneStrokeStarted = true
            cloneStrokeLabel = label
            cloneStrokeIsHealing = isHealing
            cloneTargetLayerIdx = targetIdx
            cloneStrokeDstStart = nx to ny
            cloneStrokeSrcStart = state.cloneSourceNorm
            cloneSourceSnapshot = buildCloneSourceSnapshot(doc, existingBmp)
            cloneWorkingBitmap = existingBmp.copy(Bitmap.Config.ARGB_8888, true)
            cloneStrokeDabCount = 0
        }

        val dstStart = cloneStrokeDstStart ?: (nx to ny)
        val srcStart = cloneStrokeSrcStart ?: state.cloneSourceNorm
        val sampleSrcX = if (state.cloneSourceLocked) {
            state.cloneSourceNorm.first
        } else {
            (srcStart.first + (nx - dstStart.first)).coerceIn(0f, 1f)
        }
        val sampleSrcY = if (state.cloneSourceLocked) {
            state.cloneSourceNorm.second
        } else {
            (srcStart.second + (ny - dstStart.second)).coerceIn(0f, 1f)
        }

        val workBmp = cloneWorkingBitmap ?: existingBmp.copy(Bitmap.Config.ARGB_8888, true).also {
            cloneWorkingBitmap = it
        }
        val flow = state.removeToolSettings.cloneFlow.coerceIn(0.1f, 1f)
        val radiusNorm = retouchRadiusNorm(doc, state.activeBrushSizePx)
        val updated = if (isHealing) {
            PatchRemoveEngine.healingBrushDab(
                target = workBmp,
                srcNormX = sampleSrcX,
                srcNormY = sampleSrcY,
                dstNormX = nx,
                dstNormY = ny,
                radiusNorm = radiusNorm,
                hardness = state.brushHardness.coerceIn(0.1f, 0.95f),
                opacity = state.activeBrushOpacity.coerceIn(0.1f, 1f),
                flow = flow,
                sourceSnapshot = cloneSourceSnapshot,
                selection = state.selectionState
            )
        } else {
            PatchRemoveEngine.cloneStampDab(
                target = workBmp,
                srcNormX = sampleSrcX,
                srcNormY = sampleSrcY,
                dstNormX = nx,
                dstNormY = ny,
                radiusNorm = radiusNorm,
                hardness = state.brushHardness.coerceIn(0.1f, 0.95f),
                opacity = state.activeBrushOpacity.coerceIn(0.1f, 1f),
                flow = flow,
                sourceSnapshot = cloneSourceSnapshot,
                selection = state.selectionState
            )
        }
        cloneWorkingBitmap = updated
        cloneStrokeDabCount++
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRenderLive(nextDoc)
    }

    fun endCloneStroke() {
        if (!cloneStrokeStarted) return
        cloneStrokeStarted = false
        if (_uiState.value.isRecordingAction) {
            if (cloneStrokeIsHealing) {
                recordActionIfActive("Healing Brush", "Heal", ActionOp.RecordedRetouchStroke("Healing Brush", cloneStrokeDabCount))
            } else {
                recordActionIfActive("Clone Stamp", "Clon", ActionOp.RecordedRetouchStroke("Clone Stamp", cloneStrokeDabCount))
            }
        }
        cloneStrokeLabel = null
        cloneStrokeIsHealing = false
        cloneStrokeDabCount = 0
        cloneStrokeDstStart = null
        cloneStrokeSrcStart = null
        cloneSourceSnapshot = null
        cloneWorkingBitmap = null
        cloneTargetLayerIdx = -1
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun cancelCloneStroke() {
        if (!cloneStrokeStarted) return
        val docId = _uiState.value.document?.id
        val label = cloneStrokeLabel ?: if (cloneStrokeIsHealing) "Healing Brush" else "Clone"
        cloneStrokeStarted = false
        cloneStrokeLabel = null
        cloneStrokeIsHealing = false
        cloneStrokeDabCount = 0
        cloneStrokeDstStart = null
        cloneStrokeSrcStart = null
        cloneSourceSnapshot = null
        cloneWorkingBitmap = null
        cloneTargetLayerIdx = -1
        if (docId != null) rollbackRetouchStroke(docId, label)
    }

    fun setToneRange(range: ToneRange) {
        _uiState.update { it.copy(toneRange = range) }
        showHud("Rentang: ${range.label}")
    }

    fun setSpongeMode(mode: SpongeMode) {
        _uiState.update { it.copy(spongeMode = mode) }
        showHud("Sponge: ${mode.label}")
    }

    fun paintToneRetouchStroke(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val mode = when (state.activeTool) {
            CanvasTool.DODGE -> ToneRetouchMode.DODGE
            CanvasTool.BURN -> ToneRetouchMode.BURN
            CanvasTool.SPONGE -> ToneRetouchMode.SPONGE
            else -> return
        }
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        val targetIdx = if (toneStrokeStarted && toneTargetLayerIdx in doc.layers.indices) {
            toneTargetLayerIdx
        } else {
            resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        }
        val targetLayer = doc.layers[targetIdx]
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return

        if (!toneStrokeStarted) {
            val label = when (mode) {
                ToneRetouchMode.DODGE -> "Dodge (${state.toneRange.label})"
                ToneRetouchMode.BURN -> "Burn (${state.toneRange.label})"
                ToneRetouchMode.SPONGE -> "Sponge (${state.spongeMode.label})"
            }
            pushHistory(doc, label)
            toneStrokeStarted = true
            toneStrokeLabel = label
            toneDabCount = 0
            toneTargetLayerIdx = targetIdx
            toneWorkingBitmap = existingBmp.copy(Bitmap.Config.ARGB_8888, true)
            toneAccum = ByteArray(existingBmp.width * existingBmp.height)
        }

        val workBmp = toneWorkingBitmap ?: existingBmp.copy(Bitmap.Config.ARGB_8888, true).also {
            toneWorkingBitmap = it
        }
        val accum = toneAccum ?: ByteArray(workBmp.width * workBmp.height).also { toneAccum = it }
        val radiusNorm = retouchRadiusNorm(doc, state.activeBrushSizePx)
        val updated = ToneRetouchEngine.applyToneStrokeDab(
            target = workBmp,
            accum = accum,
            normX = nx,
            normY = ny,
            radiusNorm = radiusNorm,
            mode = mode,
            range = state.toneRange,
            spongeMode = state.spongeMode,
            hardness = state.brushHardness.coerceIn(0.08f, 0.90f),
            strength = state.activeBrushOpacity.coerceIn(0.05f, 1f),
            selection = state.selectionState,
            docWidth = doc.width,
            docHeight = doc.height
        )
        toneWorkingBitmap = updated
        toneDabCount++
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRenderLive(nextDoc)
    }

    fun endToneRetouchStroke() {
        if (!toneStrokeStarted) return
        val label = toneStrokeLabel ?: "Tone Retouch"
        toneStrokeStarted = false
        if (_uiState.value.isRecordingAction) recordActionIfActive(label, "Tone", ActionOp.RecordedRetouchStroke(label, toneDabCount))
        toneStrokeLabel = null
        toneDabCount = 0
        toneAccum = null
        toneWorkingBitmap = null
        toneTargetLayerIdx = -1
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun cancelToneRetouchStroke() {
        if (!toneStrokeStarted) return
        val docId = _uiState.value.document?.id
        val label = toneStrokeLabel ?: "Tone Retouch"
        toneStrokeStarted = false
        toneStrokeLabel = null
        toneDabCount = 0
        toneAccum = null
        toneWorkingBitmap = null
        toneTargetLayerIdx = -1
        if (docId != null) rollbackRetouchStroke(docId, label)
    }

    fun lassoFillPolygon(polygonNorm: List<Pair<Float, Float>>) {
        val state = _uiState.value
        val doc = state.document ?: return
        if (polygonNorm.size < 3) return
        val targetIdx = resolveRetouchLayerIndex(doc, state.selectedLayerId) ?: return
        val targetLayer = doc.layers[targetIdx]
        rememberUsedColor(state.activeBrushColor)
        val existingBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: return

        pushHistory(doc, "Lasso Isi")
        val updated = ToneRetouchEngine.fillLassoPolygon(
            source = existingBmp,
            polygonNorm = polygonNorm,
            color = state.activeBrushColor,
            opacity = state.activeBrushOpacity,
            alphaLock = targetLayer.alphaLock,
            selection = state.selectionState
        )
        val nextLayers = doc.layers.toMutableList()
        nextLayers[targetIdx] = targetLayer.copy(bitmap = updated)
        val nextDoc = doc.copy(layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRender(nextDoc, immediate = true)
        showHud("Area diisi · ${targetLayer.name}")
    }

    fun adjustSelectionTolerance(delta: Int) {
        _uiState.update { it.copy(selectionTolerance = (it.selectionTolerance + delta).coerceIn(4, 128)) }
    }

    // Terpisah dari uiState: nilai ini berubah tiap frame saat pinch.
    private val _zoomReadout = MutableStateFlow(1f)
    val zoomReadout: StateFlow<Float> = _zoomReadout.asStateFlow()

    fun updateZoomReadout(zoom: Float) {
        _zoomReadout.value = zoom
    }

    /** Opens a photo from the Photo Picker as a brand-new project directly in the editor. */
    fun importPhotoAsNewProject(
        context: Context,
        uri: Uri,
        preset: ImageImportPreset = ImageImportPreset.ORIGINAL
    ) {
        viewModelScope.launch {
            val processed = withContext(Dispatchers.IO) {
                runCatching {
                    val decoded = ImageDecoderService.decodeUri(context, uri) ?: return@runCatching null
                    val bounded = ImageImportProcessor.boundBitmapPreservingAspect(decoded)
                    if (bounded !== decoded && !decoded.isRecycled) decoded.recycle()
                    val presetOut = ImageImportProcessor.applyPreset(bounded, preset)
                    if (presetOut !== bounded && !bounded.isRecycled) bounded.recycle()
                    presetOut
                }.getOrNull()
            } ?: run {
                showHud("Gagal membuka gambar")
                return@launch
            }
            val rawName = queryDisplayName(context, uri) ?: "untitled.jpg"
            val doc = KromaDocument(
                id = java.util.UUID.randomUUID().toString(),
                name = rawName.take(32).ifBlank { "untitled.jpg" },
                width = processed.width,
                height = processed.height,
                sourceFormat = "Photo",
                layers = listOf(
                    LayerNode(
                        name = when (preset) {
                            ImageImportPreset.ORIGINAL -> "Foto Utama"
                            ImageImportPreset.EXTRACT_LINE_ART -> "Garis Ekstrak"
                            ImageImportPreset.REMOVE_BACKGROUND -> "Subjek (Tanpa Latar)"
                        },
                        kind = LayerKind.RASTER,
                        bitmap = processed,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    )
                ),
                referenceComposite = processed
            )
            activateDocument(doc, markDirty = true, resetHistory = true)
            showHud(
                when (preset) {
                    ImageImportPreset.ORIGINAL -> "Gambar dimuat (${processed.width}×${processed.height})"
                    ImageImportPreset.EXTRACT_LINE_ART -> "Garis diekstrak (${processed.width}×${processed.height})"
                    ImageImportPreset.REMOVE_BACKGROUND -> "Latar dihapus (${processed.width}×${processed.height})"
                }
            )
        }
    }

    /**
     * Imports multiple images at once from the zero-permission Android Photo Picker,
     * automatically creates a brand-new [ProjectGroup], saves all images into it,
     * and opens the first image inside that group so the top-bar Group Gallery tool works immediately.
     */
    fun importMultiplePhotosAsNewGroup(context: Context, uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            importPhotoAsNewProject(context, uris.first(), ImageImportPreset.ORIGINAL)
            return
        }
        viewModelScope.launch {
            showHud("Mengimpor ${uris.size} gambar ke grup baru...")
            val existingCount = _uiState.value.projectGroups.size
            val groupPalette = intArrayOf(
                0xFFE86E50.toInt(),
                0xFFE3A84B.toInt(),
                0xFF5CB88A.toInt(),
                0xFF4BA3E3.toInt(),
                0xFF7B93B2.toInt(),
                0xFF9E7BFF.toInt(),
                0xFFE06C9F.toInt()
            )
            val color = groupPalette[existingCount % groupPalette.size]
            val groupName = "Grup ${existingCount + 1}"

            val (groups, createdGroup) = withContext(Dispatchers.IO) {
                ProjectRepository.createGroup(context, groupName, color)
            }
            _uiState.update { it.copy(projectGroups = groups) }

            val importResult = importUrisIntoGroupInternal(context, uris, createdGroup.id)
            val firstDoc = importResult.first
            val latestProjects = importResult.second
            val importedCount = importResult.third

            if (firstDoc == null || importedCount == 0) {
                val (cleanGroups, cleanProjects) = withContext(Dispatchers.IO) {
                    ProjectRepository.deleteGroup(context, createdGroup.id)
                }
                _uiState.update { it.copy(projectGroups = cleanGroups, recentProjects = cleanProjects) }
                showHud("Gagal mengimpor gambar")
                return@launch
            }

            _uiState.update {
                it.copy(
                    recentProjects = latestProjects,
                    activeGroupId = createdGroup.id,
                    groupGalleryOpen = false
                )
            }
            activateDocument(firstDoc, markDirty = false, resetHistory = true)
            showHud("Grup \"${createdGroup.name}\" dibuat ($importedCount gambar)")
        }
    }

    /** Appends one or more picked images directly into an existing [ProjectGroup]. */
    fun importMultiplePhotosIntoGroup(context: Context, uris: List<Uri>, targetGroupId: String) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            showHud("Menambahkan ${uris.size} gambar ke grup...")
            val (_, latestProjects, importedCount) = importUrisIntoGroupInternal(context, uris, targetGroupId)
            if (importedCount == 0) {
                showHud("Gagal menambahkan gambar")
                return@launch
            }
            _uiState.update { it.copy(recentProjects = latestProjects) }
            showHud("$importedCount gambar ditambahkan ke grup")
        }
    }

    private suspend fun importUrisIntoGroupInternal(
        context: Context,
        uris: List<Uri>,
        groupId: String
    ): Triple<KromaDocument?, List<ProjectRecord>, Int> = withContext(Dispatchers.IO) {
        var firstDoc: KromaDocument? = null
        var latestProjects = _uiState.value.recentProjects
        var count = 0
        uris.forEachIndexed { idx, uri ->
            val processed = runCatching {
                val decoded = ImageDecoderService.decodeUri(context, uri) ?: return@runCatching null
                val bounded = ImageImportProcessor.boundBitmapPreservingAspect(decoded)
                if (bounded !== decoded && !decoded.isRecycled) decoded.recycle()
                bounded
            }.getOrNull() ?: return@forEachIndexed

            val rawName = queryDisplayName(context, uri) ?: "gambar_${(idx + 1).toString().padStart(2, '0')}.jpg"
            val docId = java.util.UUID.randomUUID().toString()
            val refBmp = processed
            val doc = KromaDocument(
                id = docId,
                name = rawName.take(32).ifBlank { "gambar_${(idx + 1).toString().padStart(2, '0')}.jpg" },
                width = processed.width,
                height = processed.height,
                sourceFormat = "Photo",
                layers = listOf(
                    LayerNode(
                        name = "Foto Utama",
                        kind = LayerKind.RASTER,
                        bitmap = processed,
                        blendMode = BlendMode.NORMAL,
                        opacity = 1f
                    )
                ),
                referenceComposite = refBmp
            )
            ProjectRepository.saveSnapshot(context, doc, refBmp)
            latestProjects = ProjectRepository.assignProjectToGroup(context, docId, groupId)
            count++
            if (firstDoc == null) {
                firstDoc = doc
            } else {
                // Free memory right away for non-active imported docs; reload on demand from disk
                if (!processed.isRecycled) processed.recycle()
                if (!refBmp.isRecycled) refBmp.recycle()
            }
        }
        Triple(firstDoc, latestProjects, count)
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
                    val parsedResult = withContext(Dispatchers.Default) {
                        PsdParser.parse(name, bytes).map { matchPsdFonts(context, it) }
                    }
                    parsedResult.onSuccess { parsed ->
                        activateDocument(parsed, markDirty = false, resetHistory = true)
                        showHud("Parsed ${parsed.sourceFormat} · ${parsed.layers.size} layers")
                    }.onFailure { err ->
                        showHud("PSD parse error: ${err.message}")
                    }
                }
                "atn" -> {
                    val parsedResult = withContext(Dispatchers.Default) { AtnParser.parseAll(name, bytes) }
                    parsedResult.onSuccess { rawSets ->
                        if (rawSets.isEmpty()) {
                            showHud("ATN kosong: tidak ada action ditemukan")
                        } else {
                            val sets = rawSets.map {
                                it.copy(category = LibrarySourceCategory.IMPORTED, folderName = name.substringBeforeLast('.'))
                            }
                            _uiState.update {
                                val nextSets = sets + it.actionSets
                                persistActionsAsync(nextSets)
                                it.copy(
                                    actionSets = nextSets,
                                    activeActionSetId = sets.firstOrNull()?.id ?: it.activeActionSetId,
                                    activeTab = DrawerTab.ACTIONS,
                                    activeInspector = ActiveInspector.ACTION,
                                    drawerExpanded = true,
                                    toolPopoverOpen = false
                                )
                            }
                            val totalSteps = sets.sumOf { it.steps.size }
                            val unsup = sets.sumOf { s -> s.steps.count { st -> st.op is ActionOp.UnsupportedAdobeStep } }
                            showHud(
                                if (unsup > 0) "Impor .atn · ${sets.size} action ($totalSteps langkah, $unsup tidak didukung)"
                                else "Impor .atn · ${sets.size} action ($totalSteps langkah)"
                            )
                        }
                    }.onFailure { showHud("ATN error: ${it.message}") }
                }
                "json" -> {
                    val raw = withContext(Dispatchers.IO) { String(bytes, Charsets.UTF_8) }
                    if (ActionStyleLibraryRepository.looksLikeBrushJson(raw)) {
                        val parsedResult = withContext(Dispatchers.Default) { ActionStyleLibraryRepository.deserializeBrushesJson(raw) }
                        parsedResult.onSuccess { tips ->
                            if (tips.isEmpty()) {
                                showHud("JSON kuas kosong: tidak ada kuas untuk diimpor")
                            } else {
                                _uiState.update { s ->
                                    val next = tips + s.brushes
                                    persistBrushesAsync(next)
                                    val first = tips.firstOrNull() ?: s.brushes.firstOrNull()
                                    if (first == null) {
                                        s.copy(brushes = next)
                                    } else {
                                        s.copy(
                                            brushes = next,
                                            activeBrushId = first.id,
                                            activeBrushSizePx = first.diameterPx.coerceIn(1f, 80f),
                                            activeBrushOpacity = first.opacity.coerceIn(0.05f, 1f),
                                            brushHardness = first.hardness.coerceIn(0.05f, 1f),
                                            brushSpacing = first.spacing.coerceIn(0.02f, 1f),
                                            brushScatter = first.scatter.coerceIn(0f, 1f),
                                            activeTab = DrawerTab.ASSETS,
                                            drawerExpanded = true
                                        )
                                    }
                                }
                                showHud("Impor kuas JSON · ${tips.size} kuas")
                            }
                        }.onFailure { showHud("Format JSON kuas tidak valid: ${it.message}") }
                    } else {
                        val parsedResult = withContext(Dispatchers.Default) { ActionStyleLibraryRepository.deserializeActionsJson(raw) }
                        parsedResult.onSuccess { loaded ->
                            if (loaded.isEmpty()) {
                                showHud("JSON action kosong: tidak ada action untuk diimpor")
                            } else {
                                val tagged = loaded.map { it.copy(category = LibrarySourceCategory.IMPORTED) }
                                _uiState.update {
                                    val nextSets = tagged + it.actionSets
                                    persistActionsAsync(nextSets)
                                    it.copy(
                                        actionSets = nextSets,
                                        activeActionSetId = tagged.firstOrNull()?.id ?: it.activeActionSetId,
                                        activeTab = DrawerTab.ACTIONS,
                                        activeInspector = ActiveInspector.ACTION,
                                        drawerExpanded = true
                                    )
                                }
                                showHud("Impor native · ${tagged.size} action")
                            }
                        }.onFailure { showHud("Format JSON tidak valid: ${it.message}") }
                    }
                }
                "asl" -> {
                    val parsedResult = withContext(Dispatchers.Default) { AslParser.parseLibrary(name, bytes) }
                    parsedResult.onSuccess { rawStyles ->
                        if (rawStyles.isEmpty()) {
                            showHud("ASL kosong: tidak ada layer style yang bisa diimpor")
                        } else {
                            val imported = rawStyles.map {
                                it.copy(
                                    category = LibrarySourceCategory.IMPORTED,
                                    createdAtMs = System.currentTimeMillis()
                                )
                            }
                            var firstApplied: ImportedLayerStyle? = null
                            var addedCount = 0
                            _uiState.update { s ->
                                val existingByKey = s.importedStyles.associateBy {
                                    it.name.trim().lowercase() to it.sourceFile.trim().lowercase()
                                }
                                val mergedNew = mutableListOf<ImportedLayerStyle>()
                                val replacedKeys = mutableSetOf<Pair<String, String>>()
                                imported.forEach { st ->
                                    val key = st.name.trim().lowercase() to st.sourceFile.trim().lowercase()
                                    val existing = existingByKey[key]
                                    if (existing != null) {
                                        replacedKeys.add(key)
                                        val updated = existing.copy(spec = st.spec, category = LibrarySourceCategory.IMPORTED)
                                        mergedNew.add(updated)
                                        if (firstApplied == null) firstApplied = updated
                                    } else {
                                        mergedNew.add(st)
                                        addedCount++
                                        if (firstApplied == null) firstApplied = st
                                    }
                                }
                                val remaining = s.importedStyles.filterNot {
                                    (it.name.trim().lowercase() to it.sourceFile.trim().lowercase()) in replacedKeys
                                }
                                val nextStyles = mergedNew + remaining
                                persistStylesAsync(nextStyles)
                                s.copy(
                                    importedStyles = nextStyles,
                                    activeTab = DrawerTab.STYLES,
                                    activeInspector = ActiveInspector.STYLE,
                                    drawerExpanded = true,
                                    toolPopoverOpen = false
                                )
                            }
                            firstApplied?.let { applyImportedStyle(it) }
                            showHud(
                                if (addedCount > 0) "Impor .asl · $addedCount gaya baru tersimpan permanen"
                                else "Impor .asl · ${imported.size} gaya diperbarui & tersimpan"
                            )
                        }
                    }.onFailure { showHud("ASL error: ${it.message}") }
                }
                "abr" -> {
                    val parsedResult = withContext(Dispatchers.Default) { AbrParser.parse(name, bytes) }
                    parsedResult.onSuccess { tips ->
                        if (tips.isEmpty()) {
                            showHud("ABR kosong: tidak ada kuas ditemukan")
                        } else {
                            _uiState.update {
                                val next = tips + it.brushes
                                persistBrushesAsync(next)
                                val first = tips.firstOrNull()
                                it.copy(
                                    brushes = next,
                                    activeBrushId = first?.id ?: it.activeBrushId,
                                    activeBrushSizePx = first?.diameterPx?.coerceIn(1f, 80f) ?: it.activeBrushSizePx,
                                    activeBrushOpacity = first?.opacity?.coerceIn(0.05f, 1f) ?: it.activeBrushOpacity,
                                    brushHardness = first?.hardness?.coerceIn(0.05f, 1f) ?: it.brushHardness,
                                    brushSpacing = first?.spacing?.coerceIn(0.02f, 1f) ?: it.brushSpacing,
                                    brushScatter = first?.scatter?.coerceIn(0f, 1f) ?: it.brushScatter,
                                    activeTab = DrawerTab.ASSETS,
                                    drawerExpanded = true
                                )
                            }
                            showHud("Impor .abr · ${tips.size} kuas tersimpan")
                        }
                    }.onFailure { showHud("ABR error: ${it.message}") }
                }
                "grd" -> {
                    val parsedResult = withContext(Dispatchers.Default) { GrdParser.parse(name, bytes) }
                    parsedResult.onSuccess { grads ->
                        if (grads.isEmpty()) {
                            showHud("GRD kosong: tidak ada gradient ditemukan")
                        } else {
                            _uiState.update {
                                it.copy(gradients = grads + it.gradients, activeTab = DrawerTab.ASSETS, drawerExpanded = true)
                            }
                            showHud("Imported .grd · ${grads.size} ramps")
                        }
                    }.onFailure { showHud("GRD error: ${it.message}") }
                }
                "pat" -> {
                    val parsedResult = withContext(Dispatchers.Default) { PatParser.parse(name, bytes) }
                    parsedResult.onSuccess { pats ->
                        if (pats.isEmpty()) {
                            showHud("PAT kosong: tidak ada pattern ditemukan")
                        } else {
                            _uiState.update {
                                it.copy(patterns = pats + it.patterns, activeTab = DrawerTab.ASSETS, drawerExpanded = true)
                            }
                            showHud("Imported .pat · ${pats.size} tiles")
                        }
                    }.onFailure { showHud("PAT error: ${it.message}") }
                }
                "cube" -> {
                    val parsedResult = withContext(Dispatchers.Default) { CubeLutParser.parse(name, bytes) }
                    parsedResult.onSuccess { lut ->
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

    /** Impor gambar sebagai layer baru yang langsung masuk tool Transformasi. */
    fun importPhotoUriAsLayer(context: Context, uri: Uri, forcedName: String? = null) {
        viewModelScope.launch {
            val docId = _uiState.value.document?.id ?: return@launch
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    ImageDecoderService.decodeUri(context, uri)
                }.getOrNull()
            } ?: run {
                showHud("Gagal membuka gambar")
                return@launch
            }
            val bounded = withContext(Dispatchers.Default) {
                val scaled = ImageImportProcessor.boundBitmapPreservingAspect(bmp)
                if (scaled !== bmp && !bmp.isRecycled) bmp.recycle()
                scaled
            }

            // Sesi transformasi yang masih terbuka tidak boleh tertimpa oleh gambar baru.
            val state = _uiState.value
            val currentDoc = state.document?.takeIf { it.id == docId } ?: return@launch
            if (state.freeTransform != null || state.quadTransform.active) {
                showHud("Terapkan transformasi yang aktif dulu")
                return@launch
            }

            val layerName = forcedName ?: queryDisplayName(context, uri) ?: "Imported_Plate.png"
            val newLayer = LayerNode(
                name = layerName.take(28),
                kind = LayerKind.RASTER,
                bitmap = Bitmap.createBitmap(currentDoc.width, currentDoc.height, Bitmap.Config.ARGB_8888),
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            val selectedId = state.selectedLayerId
            // Pas di tengah kanvas (82%), tetapi piksel aslinya tetap disimpan penuh sampai diterapkan.
            val fit = minOf(
                currentDoc.width.toFloat() / bounded.width,
                currentDoc.height.toFloat() / bounded.height
            ) * 0.82f
            val width = bounded.width * fit
            val height = bounded.height * fit

            selectTool(CanvasTool.PAN)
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
                    drawerExpanded = false,
                    activeInspector = ActiveInspector.NONE,
                    toolPopoverOpen = false,
                    freeTransform = FreeTransformSession(
                        docId = currentDoc.id,
                        layerId = newLayer.id,
                        sourceBitmap = newLayer.bitmap!!,
                        content = bounded,
                        geometry = FreeTransformGeometry(
                            (currentDoc.width - width) / 2f,
                            (currentDoc.height - height) / 2f,
                            width,
                            height
                        ),
                        opacity = 1f,
                        isImport = true,
                        sourceUri = uri.toString()
                    )
                )
            }
            _uiState.value.document?.let { scheduleRender(it, immediate = true) }
            showHud("Atur posisi gambar, lalu terapkan")
        }
    }

    /** Membatalkan impor: layer baru dibuang beserta catatan undo penambahannya. */
    private fun discardImportedLayer(session: FreeTransformSession) {
        val doc = _uiState.value.document?.takeIf { it.id == session.docId } ?: return
        val index = doc.layers.indexOfFirst { it.id == session.layerId }
        if (index < 0 || doc.layers[index].bitmap !== session.sourceBitmap) return
        val nextLayers = doc.layers.filterNot { it.id == session.layerId }
        val uStack = undoStackFor(doc.id)
        if (uStack.lastOrNull()?.layers?.none { it.id == session.layerId } == true) {
            uStack.removeLast()
            val qUndo = undoQueueMetaFor(doc.id)
            if (qUndo.isNotEmpty()) qUndo.removeLast()
            val labels = historyLabelsFor(doc.id)
            if (labels.size > 1) labels.removeAt(labels.lastIndex)
            _uiState.update {
                it.copy(
                    canUndo = uStack.isNotEmpty(),
                    historyEntries = labels.toList(),
                    historyIndex = labels.lastIndex
                )
            }
        }
        syncDocInState(doc.copy(layers = nextLayers), markDirty = true) {
            it.copy(selectedLayerId = nextLayers.getOrNull((index - 1).coerceAtLeast(0))?.id)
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
            var psdLayersLost = 0
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val exportMaxDim = maxOf(doc.width, doc.height).coerceIn(1, 8192)
                    val full = CompositorEngine.composite(
                        doc = doc,
                        lutCatalog = lutMap,
                        maxDim = exportMaxDim,
                        showFallbackWireframe = false,
                        maxPixels = Long.MAX_VALUE
                    )
                    try {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            val wrote = when (format) {
                                ExportFormat.PNG -> PsdExporter.writePng(full, out)
                                ExportFormat.JPG -> PsdExporter.writeJpg(full, out)
                                ExportFormat.WEBP -> PsdExporter.writeWebp(full, out)
                                ExportFormat.PDF -> PsdExporter.writePdf(full, out)
                                ExportFormat.GIF -> PsdExporter.writeGif(full, out)
                                ExportFormat.PSD, ExportFormat.PSB -> {
                                    val buffer = java.io.ByteArrayOutputStream()
                                    PsdExporter.writeLayeredPsdV1(doc, full, buffer)
                                    val psb = format == ExportFormat.PSB
                                    val finished = NativeRustCore.psdFinishExport(buffer.toByteArray(), doc.sourcePsd, psb)
                                    psdLayersLost = finished?.second ?: 0
                                    when {
                                        finished != null -> { out.write(finished.first); true }
                                        psb -> false
                                        else -> { buffer.writeTo(out); true }
                                    }
                                }
                            }
                            out.flush()
                            wrote
                        } ?: false
                    } finally {
                        if (!full.isRecycled) full.recycle()
                    }
                }.getOrDefault(false)
            }
            if (ok) {
                _uiState.update { s -> s.copy(dirtyFlags = s.dirtyFlags + (doc.id to false)) }
            }
            showHud(
                when {
                    !ok -> "Gagal menyimpan ${format.label}"
                    psdLayersLost > 0 -> "Tersimpan. $psdLayersLost layer yang diubah disimpan sebagai piksel biasa"
                    else -> "Tersimpan sebagai ${format.label}"
                }
            )
        }
    }

    /** Exports every project in [groupId] as images/PSD inside one ZIP file chosen by [uri]. */
    fun exportGroupZipToUri(context: Context, uri: Uri, groupId: String, format: ExportFormat) {
        viewModelScope.launch {
            val state = _uiState.value
            val records = state.recentProjects.filter { it.groupId == groupId }
            if (records.isEmpty()) {
                showHud("Grup ini belum punya gambar")
                return@launch
            }
            if (format != ExportFormat.PNG &&
                format != ExportFormat.JPG &&
                format != ExportFormat.WEBP &&
                format != ExportFormat.PSD
            ) {
                showHud("Format ZIP tidak didukung")
                return@launch
            }
            showHud("Mengekspor ${records.size} file ke ZIP (${format.label})...")
            val lutMap = state.luts.associateBy { it.id }
            val activeDoc = state.document
            val activeDocId = state.activeDocId
            val exported = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { rawOut ->
                        java.util.zip.ZipOutputStream(java.io.BufferedOutputStream(rawOut)).use { zip ->
                            val usedNames = HashSet<String>()
                            var okCount = 0
                            records.forEachIndexed { index, rec ->
                                val doc = if (rec.id == activeDocId && activeDoc != null) {
                                    activeDoc
                                } else {
                                    ProjectRepository.loadSavedDocument(context, rec)
                                } ?: return@forEachIndexed
                                val maxDim = maxOf(doc.width, doc.height).coerceIn(1, 8192)
                                val full = runCatching {
                                    CompositorEngine.composite(
                                        doc = doc,
                                        lutCatalog = lutMap,
                                        maxDim = maxDim,
                                        showFallbackWireframe = false,
                                        maxPixels = Long.MAX_VALUE
                                    )
                                }.getOrNull() ?: return@forEachIndexed
                                try {
                                    val entryName = uniqueExportName(rec.name, index, format.extension, usedNames)
                                    val bytes = encodeExportBytes(doc, full, format)
                                    if (bytes != null) {
                                        zip.putNextEntry(java.util.zip.ZipEntry(entryName))
                                        zip.write(bytes)
                                        zip.closeEntry()
                                        okCount++
                                    }
                                } finally {
                                    if (!full.isRecycled) full.recycle()
                                }
                            }
                            zip.finish()
                            okCount
                        }
                    }
                }.getOrNull() ?: 0
            }
            showHud(
                if (exported > 0) "$exported file diekspor ke ZIP (${format.label})"
                else "Gagal mengekspor grup"
            )
        }
    }

    /** Exports every project in [groupId] as individual JPG/PNG/WebP/PSD files inside [treeUri]. */
    fun exportGroupToFolder(context: Context, treeUri: Uri, groupId: String, format: ExportFormat) {
        viewModelScope.launch {
            val state = _uiState.value
            val records = state.recentProjects.filter { it.groupId == groupId }
            if (records.isEmpty()) {
                showHud("Grup ini belum punya gambar")
                return@launch
            }
            if (format != ExportFormat.PNG &&
                format != ExportFormat.JPG &&
                format != ExportFormat.WEBP &&
                format != ExportFormat.PSD
            ) {
                showHud("Format tidak didukung")
                return@launch
            }
            showHud("Mengekspor ${records.size} file sebagai ${format.label}...")
            val lutMap = state.luts.associateBy { it.id }
            val activeDoc = state.document
            val activeDocId = state.activeDocId
            val exported = withContext(Dispatchers.IO) {
                runCatching {
                    val treeDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
                    val parentUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
                    val usedNames = HashSet<String>()
                    var okCount = 0
                    records.forEachIndexed { index, rec ->
                        val doc = if (rec.id == activeDocId && activeDoc != null) {
                            activeDoc
                        } else {
                            ProjectRepository.loadSavedDocument(context, rec)
                        } ?: return@forEachIndexed
                        val maxDim = maxOf(doc.width, doc.height).coerceIn(1, 8192)
                        val full = runCatching {
                            CompositorEngine.composite(
                                doc = doc,
                                lutCatalog = lutMap,
                                maxDim = maxDim,
                                showFallbackWireframe = false,
                                maxPixels = Long.MAX_VALUE
                            )
                        }.getOrNull() ?: return@forEachIndexed
                        try {
                            val entryName = uniqueExportName(rec.name, index, format.extension, usedNames)
                            val targetUri = android.provider.DocumentsContract.createDocument(
                                context.contentResolver,
                                parentUri,
                                format.mimeType,
                                entryName
                            ) ?: return@forEachIndexed
                            val bytes = encodeExportBytes(doc, full, format)
                            if (bytes != null) {
                                val wrote = context.contentResolver.openOutputStream(targetUri)?.use { out ->
                                    out.write(bytes)
                                    out.flush()
                                    true
                                } ?: false
                                if (wrote) okCount++
                            }
                        } finally {
                            if (!full.isRecycled) full.recycle()
                        }
                    }
                    okCount
                }.getOrNull() ?: 0
            }
            showHud(
                when {
                    exported == records.size -> "$exported file diekspor sebagai ${format.label}"
                    exported > 0 -> "$exported dari ${records.size} file diekspor sebagai ${format.label}"
                    else -> "Gagal mengekspor grup"
                }
            )
        }
    }

    private fun uniqueExportName(rawName: String, index: Int, ext: String, used: MutableSet<String>): String {
        val clean = rawName.trim()
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .ifBlank { "gambar${index + 1}" }
        var candidate = "$clean.$ext"
        var suffix = 2
        while (!used.add(candidate.lowercase())) {
            candidate = "${clean}_${suffix++}.$ext"
        }
        return candidate
    }

    private fun encodeExportBytes(
        doc: KromaDocument,
        full: Bitmap,
        format: ExportFormat
    ): ByteArray? = runCatching {
        when (format) {
            ExportFormat.PNG -> java.io.ByteArrayOutputStream().use { buf ->
                if (PsdExporter.writePng(full, buf)) buf.toByteArray() else null
            }
            ExportFormat.JPG -> java.io.ByteArrayOutputStream().use { buf ->
                if (PsdExporter.writeJpg(full, buf)) buf.toByteArray() else null
            }
            ExportFormat.WEBP -> java.io.ByteArrayOutputStream().use { buf ->
                if (PsdExporter.writeWebp(full, buf)) buf.toByteArray() else null
            }
            ExportFormat.PSD -> {
                val buffer = java.io.ByteArrayOutputStream()
                PsdExporter.writeLayeredPsdV1(doc, full, buffer)
                val raw = buffer.toByteArray()
                NativeRustCore.psdFinishExport(raw, doc.sourcePsd, false)?.first ?: raw
            }
            else -> null
        }
    }.getOrNull()

    /** Attaches installed fonts to imported PSD text; only exact family and style matches. */
    private fun matchPsdFonts(context: Context, doc: KromaDocument): KromaDocument {
        val fonts = FontRepository.loadAndRegister(context)
        val matchedFonts = HashSet<String>()
        val layers = doc.layers.map { layer ->
            val state = layer.textState
            val wanted = state?.customFontName
            if (state == null || wanted == null || state.customFontId != null) return@map layer
            val index = NativeRustCore.psdMatchFont(wanted, fonts.map { it.name })
            if (index < 0) return@map layer
            val font = fonts.getOrNull(index) ?: return@map layer
            matchedFonts.add(wanted)
            layer.copy(textState = state.copy(customFontId = font.id))
        }
        // Drop the "font not available" notice once the requested font has been matched
        // to an installed font, so the user is not told a fallback is in use.
        val matchedNoticeTitles = matchedFonts.map { "Font tidak tersedia: $it" }.toSet()
        return doc.copy(
            layers = layers,
            fallbackNotices = doc.fallbackNotices.filter { it.title !in matchedNoticeTitles }
        )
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
                    s.copy(
                        customFonts = nextFonts,
                        activeTextEditor = nextEditor,
                        lastUsedCustomFontId = rec.id,
                        lastUsedCustomFontName = rec.name
                    )
                }
                autoLinkInstalledFontToStyles(rec)
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, rec.id, rec.name, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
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
            var clearedLastUsed = false
            _uiState.update { s ->
                val nextEditor = s.activeTextEditor?.let { ed ->
                    if (ed.customFontId == record.id) {
                        ed.copy(customFontId = null, customFontName = null)
                    } else {
                        ed
                    }
                }
                val clearLast = s.lastUsedCustomFontId == record.id
                if (clearLast) clearedLastUsed = true
                s.copy(
                    customFonts = updated,
                    activeTextEditor = nextEditor,
                    lastUsedCustomFontId = if (clearLast) null else s.lastUsedCustomFontId,
                    lastUsedCustomFontName = if (clearLast) null else s.lastUsedCustomFontName
                )
            }
            if (clearedLastUsed) {
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, null, null, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
            }
            showHud("Fon dihapus: ${record.name}")
        }
    }

    private var fontFinderSearchJob: Job? = null

    fun searchFontFinder(query: String) {
        val q = query.trim()
        fontFinderSearchJob?.cancel()
        _uiState.update {
            it.copy(fontFinderResults = emptyList(), fontFinderSearching = q.length >= 2, fontFinderError = null)
        }
        if (q.length < 2) return
        fontFinderSearchJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { FontFinderRepository.search(q) } }
            ensureActive()
            _uiState.update {
                it.copy(
                    fontFinderResults = result.getOrDefault(emptyList()),
                    fontFinderSearching = false,
                    fontFinderError = result.exceptionOrNull()?.let { "Gagal menghubungi Font FindeR" }
                )
            }
        }
    }

    /** Installs every variant of a family and applies its default one to the active text. */
    fun installFontFinderFamily(context: Context, family: FinderFamily) {
        if (_uiState.value.fontFinderInstallingId != null) return
        _uiState.update { it.copy(fontFinderInstallingId = family.id, fontFinderError = null) }
        viewModelScope.launch {
            val results = withContext(Dispatchers.IO) {
                family.fonts.map { font -> font to runCatching { FontFinderRepository.install(context, font) } }
            }
            val installed = results.mapNotNull { it.second.getOrNull() }
            val selected = results.firstOrNull { it.first == family.defaultFont }?.second?.getOrNull()
                ?: installed.firstOrNull()
            val fonts = withContext(Dispatchers.IO) { FontRepository.loadAndRegister(context) }
            _uiState.update { s ->
                s.copy(
                    customFonts = fonts,
                    fontFinderInstallingId = null,
                    fontFinderError = if (selected == null) "Gagal mengunduh fon ${family.family}" else null,
                    activeTextEditor = if (selected == null) s.activeTextEditor
                    else s.activeTextEditor?.copy(customFontId = selected.id, customFontName = selected.name),
                    lastUsedCustomFontId = selected?.id ?: s.lastUsedCustomFontId,
                    lastUsedCustomFontName = selected?.name ?: s.lastUsedCustomFontName
                )
            }
            installed.forEach { autoLinkInstalledFontToStyles(it) }
            if (selected != null) {
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, selected.id, selected.name, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
                showHud("Fon terpasang: ${family.family} (${installed.size})")
            }
        }
    }

    private var openFontSearchJob: Job? = null

    /** Searches Fontsource, Jinero and Google Fonts for the font picker dialog. */
    fun searchOpenFonts(query: String) {
        val q = query.trim()
        openFontSearchJob?.cancel()
        _uiState.update {
            it.copy(openFontResults = emptyList(), openFontSearching = q.length >= 2, openFontError = null)
        }
        if (q.length < 2) return
        openFontSearchJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { OpenFontRepository.search(q) }
            ensureActive()
            _uiState.update {
                it.copy(
                    openFontResults = result.getOrDefault(emptyList()),
                    openFontSearching = false,
                    openFontError = result.exceptionOrNull()?.let { "Gagal menghubungi sumber fon terbuka" }
                )
            }
        }
    }

    fun installOpenFont(context: Context, result: OpenFontResult) {
        if (_uiState.value.openFontInstallingKey != null) return
        _uiState.update { it.copy(openFontInstallingKey = result.key, openFontError = null) }
        viewModelScope.launch {
            val installed = withContext(Dispatchers.IO) {
                runCatching { OpenFontRepository.install(context, result) }
            }
            val fonts = withContext(Dispatchers.IO) { FontRepository.loadAndRegister(context) }
            installed.onSuccess { rec ->
                _uiState.update { s ->
                    s.copy(
                        customFonts = listOf(rec) + s.customFonts.filterNot { it.id == rec.id },
                        openFontInstallingKey = null,
                        openFontError = null,
                        activeTextEditor = s.activeTextEditor?.copy(customFontId = rec.id, customFontName = rec.name),
                        lastUsedCustomFontId = rec.id,
                        lastUsedCustomFontName = rec.name
                    )
                }
                autoLinkInstalledFontToStyles(rec)
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, rec.id, rec.name, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
                showHud("Fon terpasang: ${rec.name}")
            }.onFailure { err ->
                _uiState.update { s ->
                    s.copy(
                        customFonts = fonts,
                        openFontInstallingKey = null,
                        openFontError = err.message ?: "Gagal mengunduh fon ${result.family}"
                    )
                }
                showHud(err.message ?: "Gagal mengunduh fon")
            }
        }
    }

    private fun setMissingLookup(name: String, lookup: MissingFontLookup) {
        _uiState.update { it.copy(missingFontLookups = it.missingFontLookups + (name to lookup)) }
    }

    /** Looks up fonts that styles ask for but are not installed. Nothing is downloaded yet. */
    fun findMissingFonts(names: List<String>) {
        val pending = names.filter { name ->
            val current = _uiState.value.missingFontLookups[name]
            current == null || (!current.searching && !current.installing && !current.hasInstall)
        }
        if (pending.isEmpty()) return
        pending.forEach { setMissingLookup(it, MissingFontLookup(searching = true)) }
        viewModelScope.launch {
            pending.forEach { name ->
                val finderResult = withContext(Dispatchers.IO) {
                    runCatching { FontFinderMatcher.findMatch(name) { FontFinderRepository.search(it) } }
                }
                val finder = finderResult.getOrNull()
                // Try the open providers when Font FindeR has no exact match.
                val open = if (finder?.exact == true) null else withContext(Dispatchers.IO) {
                    runCatching { OpenFontRepository.findMatch(name) }.getOrNull()
                }
                val useOpen = open != null && (finder == null || open.exact || open.score > finder.score)
                val match = if (useOpen) null else finder
                val openMatch = if (useOpen) open else null
                setMissingLookup(
                    name,
                    MissingFontLookup(
                        match = match,
                        openMatch = openMatch,
                        message = when {
                            match != null || openMatch != null -> null
                            finderResult.isFailure -> "Gagal menghubungi Font FindeR"
                            else -> "Tidak ditemukan di sumber fon"
                        }
                    )
                )
            }
        }
    }

    fun installMissingFont(context: Context, name: String) {
        val lookup = _uiState.value.missingFontLookups[name] ?: return
        if (lookup.installing) return
        val finderMatch = lookup.match
        val openMatch = lookup.openMatch
        if (finderMatch == null && openMatch == null) return
        setMissingLookup(name, lookup.copy(installing = true, message = null))
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    if (finderMatch != null) FontFinderRepository.install(context, finderMatch.font)
                    else OpenFontRepository.install(context, openMatch!!.result)
                }
            }
            result.onSuccess { rec ->
                _uiState.update { s ->
                    s.copy(
                        customFonts = listOf(rec) + s.customFonts.filterNot { it.id == rec.id },
                        missingFontLookups = s.missingFontLookups - name
                    )
                }
                linkStylesToFont(name, rec)
                showHud("Fon terpasang: ${rec.name}")
            }.onFailure {
                setMissingLookup(name, lookup.copy(installing = false, message = it.message ?: "Gagal mengunduh"))
            }
        }
    }

    fun searchGoogleFonts(query: String) {
        val q = query.trim()
        if (q.length < 2) {
            _uiState.update {
                it.copy(googleFontResults = emptyList(), googleFontSearching = false, googleFontError = null)
            }
            return
        }
        _uiState.update { it.copy(googleFontSearching = true, googleFontError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FontRepository.searchGoogleFonts(q)
            }
            result.onSuccess { list ->
                _uiState.update {
                    it.copy(googleFontResults = list, googleFontSearching = false, googleFontError = null)
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        googleFontResults = emptyList(),
                        googleFontSearching = false,
                        googleFontError = err.message ?: "Gagal menghubungi Google Fonts"
                    )
                }
            }
        }
    }

    fun installGoogleFont(context: Context, family: String) {
        _uiState.update { it.copy(googleFontInstallingFamily = family, googleFontError = null) }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                FontRepository.downloadAndInstallGoogleFont(context, family)
            }
            result.onSuccess { rec ->
                _uiState.update { s ->
                    val nextFonts = listOf(rec) + s.customFonts.filterNot { it.id == rec.id }
                    val nextEditor = s.activeTextEditor?.copy(
                        customFontId = rec.id,
                        customFontName = rec.name
                    )
                    s.copy(
                        customFonts = nextFonts,
                        activeTextEditor = nextEditor,
                        lastUsedCustomFontId = rec.id,
                        lastUsedCustomFontName = rec.name,
                        googleFontInstallingFamily = null,
                        googleFontError = null
                    )
                }
                autoLinkInstalledFontToStyles(rec)
                val st = _uiState.value
                persistLastUsedFont(st.lastUsedFontOption, rec.id, rec.name, st.lastUsedFontWeight, st.lastUsedBold, st.lastUsedItalic)
                showHud("Fon terpasang: ${rec.name}")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        googleFontInstallingFamily = null,
                        googleFontError = err.message ?: "Gagal mengunduh fon $family"
                    )
                }
                showHud(err.message ?: "Gagal mengunduh fon")
            }
        }
    }

    // --- Canvas Appearance, Zoom Commands & Guides ---
    fun sendZoomCommand(action: ZoomAction, customPercent: Float = 100f) {
        _uiState.update { it.copy(zoomCommand = ZoomCommandEvent(action = action, customPercent = customPercent)) }
    }

    fun updateCanvasAppearance(transform: (CanvasAppearanceSettings) -> CanvasAppearanceSettings) {
        var nextAppearance: CanvasAppearanceSettings? = null
        _uiState.update {
            val next = transform(it.canvasAppearance)
            nextAppearance = next
            it.copy(canvasAppearance = next)
        }
        nextAppearance?.let { app ->
            getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_WORKSPACE_COLOR, app.workspaceColor)
                .putBoolean(PREF_SHOW_BORDER, app.showBorder)
                .putBoolean(PREF_SHOW_SHADOW, app.showShadow)
                .putBoolean(PREF_SHOW_RULER, app.showRuler)
                .putBoolean(PREF_SHOW_GRID, app.showGrid)
                .putInt(PREF_GRID_SIZE_PX, app.gridSizePx)
                .putBoolean(PREF_SNAP_TO_GRID, app.snapToGrid)
                .putBoolean(PREF_SHOW_CENTER_GUIDE, app.showCenterGuide)
                .apply()
        }
    }

    fun toggleCanvasSettingsSheet(open: Boolean? = null) {
        _uiState.update { it.copy(showCanvasSettingsSheet = open ?: !it.showCanvasSettingsSheet) }
    }

    fun toggleAppSettingsSheet(open: Boolean? = null) {
        val next = open ?: !_uiState.value.showAppSettingsSheet
        if (next) refreshLocalAiModels()
        _uiState.update { it.copy(showAppSettingsSheet = next) }
    }

    // -------------------------------------------------------------------------
    // Customizable Tools Visibility (Settings / Preferences, instant + persisted)
    // -------------------------------------------------------------------------

    private fun persistToolVisibility(config: ToolVisibilityConfig) {
        getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(PREF_HIDDEN_TOOLS, config.encodeHiddenTools())
            .putStringSet(PREF_HIDDEN_ACTIONS, config.encodeHiddenActions())
            .putString(PREF_TOP_BAR_ORDER, config.encodeTopBarOrder())
            .putString(PREF_BOTTOM_BAR_ORDER, config.encodeBottomBarOrder())
            .putString(PREF_LEFT_BAR_ORDER, config.encodeLeftBarOrder())
            .putString(PREF_RIGHT_BAR_ORDER, config.encodeRightBarOrder())
            .apply()
    }

    fun moveToolbarEntry(entry: ToolbarEntry, delta: Int) {
        val next = _uiState.value.toolVisibility.moveEntry(entry, delta)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
    }

    fun moveToolbarEntryToBar(entry: ToolbarEntry, targetBar: ToolbarBar) {
        val next = _uiState.value.toolVisibility.moveEntryToBar(entry, targetBar)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("${entry.label} dipindah ke ${targetBar.label}")
    }

    fun unpinToolbarTool(tool: CanvasTool) {
        val next = _uiState.value.toolVisibility.unpinTool(tool)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("${tool.label} dilepas dari toolbar")
    }

    fun resetToolbarOrder() {
        val next = _uiState.value.toolVisibility.resetBarOrder()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Posisi toolbar atas & bawah dikembalikan ke awal")
    }

    fun setToolVisible(tool: CanvasTool, visible: Boolean) {
        val next = _uiState.value.toolVisibility.setToolVisible(tool, visible)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud(if (visible) "${tool.label} ditampilkan" else "${tool.label} disembunyikan")
    }

    fun setQuickActionVisible(action: StudioQuickAction, visible: Boolean) {
        val next = _uiState.value.toolVisibility.setActionVisible(action, visible)
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud(if (visible) "${action.label} ditampilkan" else "${action.label} disembunyikan")
    }

    fun showAllTools() {
        val next = _uiState.value.toolVisibility.showAll()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Semua alat ditampilkan")
    }

    fun hideAllTools() {
        val next = _uiState.value.toolVisibility.hideAll()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Semua alat disembunyikan")
    }

    fun resetToolVisibilityToDefault() {
        val next = _uiState.value.toolVisibility.resetToDefault()
        _uiState.update { it.copy(toolVisibility = next) }
        persistToolVisibility(next)
        showHud("Visibilitas & posisi alat dikembalikan ke default")
    }

    fun resetStudioLayout() {
        val nextVisibility = ToolVisibilityConfig.DEFAULT
        persistToolVisibility(nextVisibility)
        _uiState.update { s ->
            s.copy(
                toolVisibility = nextVisibility,
                activeTool = CanvasTool.PAN,
                activeTab = DrawerTab.LAYERS,
                activeInspector = ActiveInspector.NONE,
                drawerExpanded = true,
                drawerTall = false,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                brushPickerOpen = false,
                rulerPopoverOpen = false,
                compareSplitEnabled = false,
                zoomCommand = ZoomCommandEvent(action = ZoomAction.FIT_SCREEN, customPercent = 100f)
            )
        }
        showHud("Tata letak awal dipulihkan")
    }

    fun toggleRulerPopover(open: Boolean? = null) {
        _uiState.update { s ->
            val next = open ?: !s.rulerPopoverOpen
            s.copy(
                rulerPopoverOpen = next,
                toolPopoverOpen = if (next) false else s.toolPopoverOpen,
                colorPickerOpen = if (next) false else s.colorPickerOpen,
                brushPickerOpen = if (next) false else s.brushPickerOpen
            )
        }
    }

    fun updateDrawingRuler(transform: (DrawingRulerState) -> DrawingRulerState) {
        var nextRuler: DrawingRulerState? = null
        _uiState.update { s ->
            val next = transform(s.drawingRuler)
            nextRuler = next
            s.copy(drawingRuler = next)
        }
        nextRuler?.let { r ->
            getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(PREF_RULER_COLOR, r.rulerColor)
                .putInt(PREF_SYMMETRY_COLOR, r.symmetryColor)
                .putFloat(PREF_RULER_SPACING_PX, r.spacingPx)
                .apply()
        }
    }

    fun addStraightRulerPreset() {
        _uiState.update { s ->
            val r = s.drawingRuler
            val idx = r.savedStraightRulers.size + 1
            val preset = RulerGuidePreset(
                id = java.util.UUID.randomUUID().toString(),
                name = "Lurus $idx",
                centerNormX = r.centerNormX,
                centerNormY = r.centerNormY,
                angleDeg = r.angleDeg
            )
            s.copy(
                drawingRuler = r.copy(
                    type = DrawingRulerType.STRAIGHT,
                    savedStraightRulers = r.savedStraightRulers + preset,
                    selectedPresetId = preset.id
                )
            )
        }
        showHud("Penggaris lurus ditambahkan")
    }

    fun selectStraightRulerPreset(preset: RulerGuidePreset) {
        _uiState.update { s ->
            s.copy(
                drawingRuler = s.drawingRuler.copy(
                    type = DrawingRulerType.STRAIGHT,
                    centerNormX = preset.centerNormX,
                    centerNormY = preset.centerNormY,
                    angleDeg = preset.angleDeg,
                    selectedPresetId = preset.id
                )
            )
        }
    }

    fun deleteSelectedStraightRulerPreset() {
        _uiState.update { s ->
            val r = s.drawingRuler
            val targetId = r.selectedPresetId ?: r.savedStraightRulers.lastOrNull()?.id ?: return@update s
            val nextList = r.savedStraightRulers.filterNot { it.id == targetId }
            s.copy(
                drawingRuler = r.copy(
                    savedStraightRulers = nextList,
                    selectedPresetId = nextList.lastOrNull()?.id
                )
            )
        }
        showHud("Penggaris lurus dihapus")
    }

    fun addHorizontalGuide(normY: Float = 0.5f) {
        val clamped = normY.coerceIn(0.02f, 0.98f)
        _uiState.update { s ->
            s.copy(canvasAppearance = s.canvasAppearance.copy(horizontalGuidesNorm = s.canvasAppearance.horizontalGuidesNorm + clamped))
        }
        showHud("Guide horizontal ditambahkan")
    }

    fun addVerticalGuide(normX: Float = 0.5f) {
        val clamped = normX.coerceIn(0.02f, 0.98f)
        _uiState.update { s ->
            s.copy(canvasAppearance = s.canvasAppearance.copy(verticalGuidesNorm = s.canvasAppearance.verticalGuidesNorm + clamped))
        }
        showHud("Guide vertikal ditambahkan")
    }

    fun clearGuides() {
        _uiState.update { s ->
            s.copy(canvasAppearance = s.canvasAppearance.copy(horizontalGuidesNorm = emptyList(), verticalGuidesNorm = emptyList()))
        }
        showHud("Semua guide dibersihkan")
    }

    // --- History / Transform Dialog toggles ---
    fun toggleHistorySheet(open: Boolean? = null) {
        _uiState.update { it.copy(showHistorySheet = open ?: !it.showHistorySheet) }
    }

    fun toggleTransformDialog(open: Boolean? = null) {
        _uiState.update { it.copy(showTransformDialog = open ?: !it.showTransformDialog) }
    }

    // --- 4-Corner Free Distort / Perspective / Skew Transform (Phase 4) ---
    fun startQuadTransform() {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
            ?: run {
                showHud("Pilih layer raster untuk Transform 4-Sudut")
                return
            }
        val bmp = layer.bitmap?.takeIf { !it.isRecycled } ?: run {
            showHud("Layer terpilih belum memiliki gambar raster")
            return
        }
        val lutMap = state.luts.associateBy { it.id }

        viewModelScope.launch {
            val bgWithoutLayer = withContext(Dispatchers.Default) {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxOf(doc.width, doc.height).coerceAtMost(adaptiveBudget.previewMaxDimHq),
                    showFallbackWireframe = false,
                    excludedLayerIds = setOf(layer.id),
                    maxPixels = adaptiveBudget.previewMaxPixelsHq
                )
            }
            _uiState.update { s ->
                s.copy(
                    drawerExpanded = false,
                    activeInspector = ActiveInspector.NONE,
                    toolPopoverOpen = false,
                    showTransformDialog = false,
                    renderedPreview = bgWithoutLayer,
                    quadTransform = QuadTransformState(
                        active = true,
                        targetLayerId = layer.id,
                        targetLayerName = layer.name,
                        mode = QuadTransformMode.DISTORT,
                        corners = QuadCornersNorm.full()
                    ),
                    quadTransformPreviewBitmap = bmp
                )
            }
            showHud("Tarik 4 sudut untuk mengatur ${layer.name}")
        }
    }

    fun selectQuadTransformMode(mode: QuadTransformMode) {
        _uiState.update { s ->
            s.copy(quadTransform = s.quadTransform.copy(mode = mode))
        }
        showHud("Mode: ${mode.label}")
    }

    fun updateQuadTransformCorners(corners: QuadCornersNorm) {
        _uiState.update { s ->
            if (!s.quadTransform.active) s
            else s.copy(quadTransform = s.quadTransform.copy(corners = corners))
        }
    }

    fun resetQuadTransform() {
        _uiState.update { s ->
            s.copy(quadTransform = s.quadTransform.copy(corners = QuadCornersNorm.full()))
        }
    }

    fun cancelQuadTransform() {
        val doc = _uiState.value.document
        _uiState.update { s ->
            s.copy(
                quadTransform = QuadTransformState(),
                quadTransformPreviewBitmap = null
            )
        }
        if (doc != null) scheduleRender(doc, immediate = true)
        showHud("Transform 4-Sudut dibatalkan")
    }

    fun applyQuadTransform() {
        val state = _uiState.value
        val doc = state.document ?: return
        val qt = state.quadTransform
        if (!qt.active) return
        val targetId = qt.targetLayerId ?: return
        val targetIdx = doc.layers.indexOfFirst { it.id == targetId }
        if (targetIdx < 0) {
            cancelQuadTransform()
            return
        }
        val targetLayer = doc.layers[targetIdx]
        val srcBmp = targetLayer.bitmap?.takeIf { !it.isRecycled } ?: run {
            cancelQuadTransform()
            return
        }

        if (qt.corners.isIdentity()) {
            cancelQuadTransform()
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isRendering = true) }
            pushHistory(doc, "Transform ${qt.mode.label}")
            val warped = withContext(Dispatchers.Default) {
                PerspectiveTransformEngine.warpBitmap(
                    source = srcBmp,
                    dstCorners = qt.corners,
                    outputWidth = srcBmp.width,
                    outputHeight = srcBmp.height
                )
            }
            val nextLayers = doc.layers.toMutableList()
            nextLayers[targetIdx] = targetLayer.copy(bitmap = warped)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(
                    quadTransform = QuadTransformState(),
                    quadTransformPreviewBitmap = null
                )
            }
            scheduleRender(nextDoc, immediate = true)
            showHud("Transform ${qt.mode.label} diterapkan · ${targetLayer.name}")
        }
    }

    // --- Transformasi bebas: Pindah/Skala, Perspektif, Jaring ---
    /** Dipakai saat pengguna sendiri memilih alat dari toolbar/menu. */
    fun pickTool(tool: CanvasTool) {
        selectTool(tool)
        if (tool == CanvasTool.PAN) startFreeTransform()
    }

    fun startFreeTransform() {
        val state = _uiState.value
        val doc = state.document ?: return
        if (state.freeTransform != null || state.quadTransform.active) return
        val layer = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: return
        if (layer.kind == LayerKind.TYPE_LAYER) {
            startTextFreeTransform(doc, layer)
            return
        }
        val src = layer.bitmap?.takeIf { !it.isRecycled }
        if (layer.kind != LayerKind.RASTER || src == null) {
            showHud("Pilih layer gambar untuk Transformasi")
            return
        }
        if (layer.locked || !layer.visible) {
            showHud(if (layer.locked) "Layer terkunci" else "Layer disembunyikan")
            return
        }
        viewModelScope.launch {
            val prepared = try {
                withContext(Dispatchers.Default) {
                    val full = FreeTransformRenderer.materialize(layer, src, doc.width, doc.height)
                    FreeTransformRenderer.contentBounds(full)?.let { b ->
                        Bitmap.createBitmap(full, b.left, b.top, b.width(), b.height()) to b
                    }
                }
            } catch (e: OutOfMemoryError) {
                showHud("Memori tidak cukup untuk Transformasi")
                return@launch
            }
            if (prepared == null) {
                showHud("Layer ini masih kosong")
                return@launch
            }
            val current = _uiState.value
            if (current.document?.id != doc.id || current.activeTool != CanvasTool.PAN || current.freeTransform != null) return@launch
            val (content, b) = prepared
            _uiState.update {
                it.copy(
                    drawerExpanded = false,
                    activeInspector = ActiveInspector.NONE,
                    toolPopoverOpen = false,
                    freeTransform = FreeTransformSession(
                        docId = doc.id,
                        layerId = layer.id,
                        sourceBitmap = src,
                        content = content,
                        geometry = FreeTransformGeometry(b.left.toFloat(), b.top.toFloat(), b.width().toFloat(), b.height().toFloat()),
                        opacity = layer.opacity
                    )
                )
            }
            // Layer yang ditransformasi tidak ikut dirender; overlay yang menggambarnya.
            current.document?.let { scheduleRender(it, immediate = true) }
        }
    }

    private fun startTextFreeTransform(doc: KromaDocument, layer: LayerNode) {
        val ts = layer.textState?.takeIf { it.text.isNotEmpty() } ?: return
        if (layer.locked || !layer.visible) {
            showHud(if (layer.locked) "Layer terkunci" else "Layer disembunyikan")
            return
        }
        viewModelScope.launch {
            val prepared = try {
                withContext(Dispatchers.Default) {
                    val full = TextRenderer.renderLayerBitmap(
                        doc.width, doc.height, ts.copy(freeform = null, opacity = 1f, visible = true)
                    )
                    FreeTransformRenderer.contentBounds(full)?.let { b ->
                        Bitmap.createBitmap(full, b.left, b.top, b.width(), b.height()) to b
                    }
                }
            } catch (e: OutOfMemoryError) {
                showHud("Memori tidak cukup untuk Transformasi")
                return@launch
            }
            if (prepared == null) {
                showHud("Layer ini masih kosong")
                return@launch
            }
            val current = _uiState.value
            if (current.document?.id != doc.id || current.activeTool != CanvasTool.PAN || current.freeTransform != null) return@launch
            val (content, b) = prepared
            val left = b.left.toFloat()
            val top = b.top.toFloat()
            val width = b.width().toFloat()
            val height = b.height().toFloat()
            val geometry = ts.freeform?.copy(left = left, top = top, width = width, height = height)
                ?: FreeTransformGeometry(left, top, width, height)
            _uiState.update {
                it.copy(
                    drawerExpanded = false,
                    activeInspector = ActiveInspector.NONE,
                    toolPopoverOpen = false,
                    activeTextTransform = null,
                    transformingTextLayerId = null,
                    freeTransform = FreeTransformSession(
                        docId = doc.id,
                        layerId = layer.id,
                        sourceBitmap = content,
                        content = content,
                        geometry = geometry,
                        opacity = layer.opacity * ts.opacity,
                        textSource = ts
                    )
                )
            }
            current.document?.let { scheduleRender(it, immediate = true) }
        }
    }

    private fun commitTextFreeTransform(session: FreeTransformSession, ts: TextBoxState) {
        val doc = _uiState.value.document
        val layer = doc?.layers?.firstOrNull { it.id == session.layerId }
        if (doc == null || doc.id != session.docId || layer?.textState !== ts || session.geometry == session.startGeometry) {
            cancelFreeTransform()
            return
        }
        val g = session.geometry
        // Pergeseran masuk ke posisi teks; sisanya disimpan agar bisa diubah lagi.
        val shape = g.copy(moveX = 0f, moveY = 0f)
        val nextText = ts.copy(
            centerNormX = ts.centerNormX + g.moveX / doc.width,
            centerNormY = ts.centerNormY + g.moveY / doc.height,
            freeform = shape.takeUnless { it.isIdentity() }
        )
        pushHistory(doc, "Transformasi")
        val next = doc.copy(layers = doc.layers.map { l ->
            if (l.id != session.layerId) l else l.copy(textState = nextText)
        })
        syncDocInState(next, markDirty = true) { it.copy(freeTransform = null) }
        scheduleRender(next, immediate = true)
    }

    fun updateFreeTransform(geometry: FreeTransformGeometry) {
        _uiState.update { s ->
            val session = s.freeTransform?.takeIf { !it.busy } ?: return@update s
            s.copy(freeTransform = session.copy(geometry = geometry))
        }
    }

    fun setFreeTransformInterpolate(value: Boolean) {
        _uiState.update { s -> s.copy(freeTransform = s.freeTransform?.copy(interpolate = value)) }
    }

    fun cancelFreeTransform() {
        val session = _uiState.value.freeTransform ?: return
        _uiState.update { it.copy(freeTransform = null) }
        if (session.isImport) discardImportedLayer(session)
        _uiState.value.document?.let { scheduleRender(it, immediate = true) }
    }

    fun commitFreeTransform() {
        val session = _uiState.value.freeTransform ?: return
        if (session.busy) return
        session.textSource?.let {
            commitTextFreeTransform(session, it)
            return
        }
        val doc = _uiState.value.document
        // Gambar impor harus tetap digambar walau tidak digeser sama sekali.
        if (doc == null || doc.id != session.docId || (!session.isImport && session.geometry.isIdentity())) {
            cancelFreeTransform()
            return
        }
        _uiState.update { it.copy(freeTransform = session.copy(busy = true)) }
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.Default) { FreeTransformRenderer.render(session, doc.width, doc.height) }
            } catch (e: OutOfMemoryError) {
                showHud("Memori tidak cukup untuk menerapkan Transformasi")
                null
            }
            val current = _uiState.value.document
            val layer = current?.layers?.firstOrNull { it.id == session.layerId }
            if (result == null || current == null || current.id != session.docId || layer?.bitmap !== session.sourceBitmap) {
                cancelFreeTransform()
                return@launch
            }
            // Impor sudah punya satu catatan undo, jadi sekali Undo langsung membuang gambarnya.
            if (!session.isImport) pushHistory(current, "Transformasi")
            val next = current.copy(layers = current.layers.map { l ->
                if (l.id != session.layerId) l
                else l.copy(bitmap = result, offsetX = 0, offsetY = 0, scaleX = 1f, scaleY = 1f, rotationDeg = 0f)
            })
            syncDocInState(next, markDirty = true) { it.copy(freeTransform = null) }
            scheduleRender(next, immediate = true)
            if (session.isImport) {
                recordActionIfActive(
                    name = "Import Image",
                    eventId = "Impt",
                    op = ActionOp.ImportImageLayer(
                        sourceUri = session.sourceUri.orEmpty(),
                        left = session.geometry.left,
                        top = session.geometry.top,
                        width = session.geometry.width,
                        height = session.geometry.height,
                        scale = session.geometry.scale,
                        rotationDeg = session.geometry.angleDeg
                    ),
                    paramsSummary = "${session.sourceUri ?: "image"} @ ${session.geometry.left.toInt()},${session.geometry.top.toInt()}",
                    targetLayerId = session.layerId
                )
            }
        }
    }

    // --- Color FG/BG & Brush Dynamics ---
    fun swapColors() {
        _uiState.update { s ->
            s.copy(
                activeBrushColor = s.secondaryColor,
                previousBrushColor = s.activeBrushColor,
                secondaryColor = s.activeBrushColor
            )
        }
        showHud("Warna depan/belakang ditukar")
    }

    fun resetDefaultColors() {
        _uiState.update { s ->
            s.copy(activeBrushColor = Color.BLACK, secondaryColor = Color.WHITE, previousBrushColor = s.activeBrushColor)
        }
        showHud("Warna reset: Hitam / Putih")
    }

    fun updateBrushHardness(v: Float) {
        val clamped = v.coerceIn(0.05f, 1f)
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) it.copy(hardness = clamped) else it }
            persistBrushesAsync(updated)
            s.copy(brushHardness = clamped, brushes = updated)
        }
    }
    fun updateBrushFlow(v: Float) { _uiState.update { it.copy(brushFlow = v.coerceIn(0.05f, 1f)) } }
    fun updateBrushSpacing(v: Float) {
        val clamped = v.coerceIn(0.02f, 1f)
        _uiState.update { s ->
            val updated = s.brushes.map { if (it.id == s.activeBrushId) it.copy(spacing = clamped) else it }
            persistBrushesAsync(updated)
            s.copy(brushSpacing = clamped, brushes = updated)
        }
    }

    // --- Selection Operations ---
    fun setSelection(sel: CanvasSelection?) {
        _uiState.update { it.copy(selectionState = sel) }
        if (sel != null && sel.shape == SelectionShape.LASSO && sel.polygonNorm.size >= 3) {
            recordActionIfActive(
                "Lasso Selection",
                "setd",
                ActionOp.SelectOp(SelectionShape.LASSO, clear = false, polygonNorm = sel.polygonNorm),
                "Lasso"
            )
        }
    }

    fun selectAll() {
        _uiState.update { it.copy(selectionState = CanvasSelection(shape = SelectionShape.ALL)) }
        recordActionIfActive("Select All", "setd", ActionOp.SelectOp(SelectionShape.ALL, clear = false), "All")
        showHud("Semua area dipilih")
    }

    fun deselect() {
        _uiState.update { it.copy(selectionState = null, removeMaskPoints = emptyList()) }
        recordActionIfActive("Deselect", "setd", ActionOp.SelectOp(SelectionShape.ALL, clear = true), "None")
        showHud("Seleksi dibatalkan")
    }

    fun invertSelection() {
        val cur = _uiState.value.selectionState ?: CanvasSelection(shape = SelectionShape.ALL)
        _uiState.update { it.copy(selectionState = cur.copy(inverted = !cur.inverted)) }
        recordActionIfActive("Invert Selection", "InvS", ActionOp.InvertSelection, "Invert")
        showHud("Seleksi dibalik")
    }

    fun expandSelection(deltaPx: Float) {
        val cur = _uiState.value.selectionState ?: return
        _uiState.update { it.copy(selectionState = cur.copy(expandPx = (cur.expandPx + deltaPx).coerceIn(-80f, 120f))) }
        recordActionIfActive(if (deltaPx >= 0) "Expand Selection" else "Contract Selection", "ModS", ActionOp.ModifySelection(deltaPx), "${deltaPx.toInt()} px")
        showHud(if (deltaPx >= 0) "Seleksi diperluas" else "Seleksi diperkecil")
    }

    // --- Advanced Layer Management ---
    fun updateLayerSearchQuery(q: String) {
        _uiState.update { it.copy(layerSearchQuery = q) }
    }

    fun renameLayer(layerId: String, newName: String) {
        val clean = newName.trim().ifBlank { return }
        val doc = _uiState.value.document ?: return
        pushHistory(doc, "Ganti nama layer")
        val next = doc.copy(layers = doc.layers.map { if (it.id == layerId) it.copy(name = clean) else it })
        syncDocInState(next, markDirty = true)
        recordActionIfActive("Rename Layer", "setd", ActionOp.RenameLayer(clean), clean, targetLayerId = layerId)
        showHud("Nama diubah: $clean")
    }

    fun toggleLayerLock(layerId: String) {
        val doc = _uiState.value.document ?: return
        pushHistory(doc, "Kunci layer")
        val next = doc.copy(layers = doc.layers.map { if (it.id == layerId) it.copy(locked = !it.locked) else it })
        syncDocInState(next, markDirty = true)
        val nowLocked = next.layers.firstOrNull { it.id == layerId }?.locked == true
        recordActionIfActive(if (nowLocked) "Lock Layer" else "Unlock Layer", "Lock", ActionOp.SetLayerLock(nowLocked), if (nowLocked) "Locked" else "Unlocked", targetLayerId = layerId)
    }

    fun toggleMultiSelectLayer(layerId: String) {
        _uiState.update { s ->
            val cur = s.selectedLayerIds
            val next = if (layerId in cur) cur - layerId else cur + layerId
            s.copy(selectedLayerIds = next)
        }
    }

    fun toggleGroupExpanded(groupId: String) {
        mutateDocument(recordUndo = false, immediate = false) { d ->
            d.copy(layers = d.layers.map { if (it.id == groupId) it.copy(expanded = !it.expanded) else it })
        }
    }

    fun groupSelectedLayers() {
        val state = _uiState.value
        val doc = state.document ?: return
        val targets = state.selectedLayerIds.ifEmpty {
            listOfNotNull(state.selectedLayerId).toSet()
        }
        if (targets.isEmpty()) return
        val groupNode = LayerNode(
            name = "Grup ${doc.layers.count { it.kind == LayerKind.GROUP } + 1}",
            kind = LayerKind.GROUP,
            expanded = true
        )
        pushHistory(doc, "Grup layer")
        val insertIdx = (doc.layers.indexOfLast { it.id in targets } + 1).coerceIn(0, doc.layers.size)
        val updated = doc.layers.map { if (it.id in targets) it.copy(parentId = groupNode.id) else it }.toMutableList()
        updated.add(insertIdx.coerceIn(0, updated.size), groupNode)
        val next = doc.copy(layers = updated)
        syncDocInState(next, markDirty = true) {
            it.copy(selectedLayerId = groupNode.id, selectedLayerIds = emptySet())
        }
        scheduleRender(next, immediate = true)
        showHud("Grup dibuat (${targets.size} layer)")
    }

    fun ungroupLayer(groupId: String) {
        val doc = _uiState.value.document ?: return
        val group = doc.layers.firstOrNull { it.id == groupId && it.kind == LayerKind.GROUP } ?: return
        pushHistory(doc, "Buka grup")
        val next = doc.copy(
            layers = doc.layers
                .filterNot { it.id == groupId }
                .map { if (it.parentId == groupId) it.copy(parentId = group.parentId) else it }
        )
        syncDocInState(next, markDirty = true) {
            it.copy(selectedLayerId = next.layers.lastOrNull()?.id)
        }
        scheduleRender(next, immediate = true)
        showHud("Grup dilepas")
    }

    fun mergeVisibleLayers() {
        val state = _uiState.value
        val doc = state.document ?: return
        viewModelScope.launch {
            val lutMap = state.luts.associateBy { it.id }
            val merged = withContext(Dispatchers.Default) {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxOf(doc.width, doc.height).coerceAtLeast(1),
                    showFallbackWireframe = false,
                    maxPixels = Long.MAX_VALUE
                )
            }
            pushHistory(doc, "Gabung visible")
            val next = com.example.engine.model.LayerTreeOps.mergeVisible(doc, merged)
            syncDocInState(next, markDirty = true) { it.copy(selectedLayerId = next.layers.lastOrNull()?.id) }
            scheduleRender(next, immediate = true)
            showHud("Layer visible digabung")
        }
    }

    fun flattenImage() {
        val state = _uiState.value
        val doc = state.document ?: return
        viewModelScope.launch {
            val lutMap = state.luts.associateBy { it.id }
            val flat = withContext(Dispatchers.Default) {
                CompositorEngine.composite(
                    doc = doc,
                    lutCatalog = lutMap,
                    maxDim = maxOf(doc.width, doc.height).coerceAtLeast(1),
                    showFallbackWireframe = false,
                    maxPixels = Long.MAX_VALUE
                )
            }
            pushHistory(doc, "Flatten gambar")
            val flatNode = LayerNode(name = "Background", kind = LayerKind.RASTER, bitmap = flat)
            val next = doc.copy(layers = listOf(flatNode))
            syncDocInState(next, markDirty = true) { it.copy(selectedLayerId = flatNode.id, selectedLayerIds = emptySet()) }
            scheduleRender(next, immediate = true)
            showHud("Gambar diratakan (Flatten)")
        }
    }

    fun copyLayer(layerId: String) {
        val doc = _uiState.value.document ?: return
        val layer = doc.layers.firstOrNull { it.id == layerId } ?: return
        val subtree = com.example.engine.model.LayerTreeOps.copySubtree(doc.layers, layerId)
        if (subtree.isEmpty()) return
        _uiState.update { it.copy(layerClipboard = subtree) }
        showHud("Layer disalin: ${layer.name}")
    }

    fun pasteLayer() {
        val clip = _uiState.value.layerClipboard ?: run {
            showHud("Clipboard layer kosong")
            return
        }
        val doc = _uiState.value.document ?: return
        val (next, newId) = com.example.engine.model.LayerTreeOps.pasteSubtree(doc, clip)
        if (newId == null) return
        pushHistory(doc, "Tempel layer")
        syncDocInState(next, markDirty = true) { it.copy(selectedLayerId = newId) }
        scheduleRender(next, immediate = true)
        showHud("Layer ditempel")
    }

    /**
     * Salin piksel dari layer terpilih. Jika ada seleksi (kotak, elips, laso, tongkat),
     * hanya area seleksi yang disalin; tanpa seleksi, seluruh isi layer disalin.
     */
    fun copyContentToClipboard() {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == state.selectedLayerId } ?: doc.layers.lastOrNull()
        if (layer == null) {
            showHud("Tidak ada layer untuk disalin")
            return
        }
        if (layer.kind != LayerKind.RASTER && layer.kind != LayerKind.TYPE_LAYER) {
            showHud("Layer ini tidak bisa disalin")
            return
        }
        if (layer.locked || !layer.visible) {
            showHud(if (layer.locked) "Layer terkunci" else "Layer disembunyikan")
            return
        }
        val sel = state.selectionState
        viewModelScope.launch {
            val copied = withContext(Dispatchers.Default) {
                runCatching { buildClipboardPixels(doc, layer, sel) }.getOrNull()
            }
            if (copied == null) {
                showHud("Tidak ada piksel untuk disalin")
                return@launch
            }
            _uiState.update {
                it.copy(selectionClipboard = copied.first, selectionClipboardOffset = copied.second)
            }
            showHud("Disalin · ${copied.first.width} × ${copied.first.height} px")
        }
    }

    private fun buildClipboardPixels(
        doc: KromaDocument,
        layer: LayerNode,
        sel: CanvasSelection?
    ): Pair<Bitmap, Pair<Int, Int>>? {
        val full: Bitmap = if (layer.kind == LayerKind.TYPE_LAYER) {
            val ts = layer.textState ?: return null
            TextRenderer.renderLayerBitmap(
                doc.width,
                doc.height,
                ts.copy(freeform = null, opacity = 1f, visible = true)
            )
        } else {
            val src = layer.bitmap?.takeIf { !it.isRecycled } ?: return null
            FreeTransformRenderer.materialize(layer, src, doc.width, doc.height)
        }
        val w = full.width
        val h = full.height
        val masked = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(masked)
        val path = selectionClipPath(sel, w.toFloat(), h.toFloat())
        if (path != null) {
            canvas.save()
            if (sel?.inverted == true) {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    canvas.clipOutPath(path)
                } else {
                    @Suppress("DEPRECATION")
                    canvas.clipPath(path, android.graphics.Region.Op.DIFFERENCE)
                }
            } else {
                canvas.clipPath(path)
            }
        }
        canvas.drawBitmap(full, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (path != null) canvas.restore()
        if (full !== layer.bitmap) full.recycle()
        val bounds = FreeTransformRenderer.contentBounds(masked)
        if (bounds == null) {
            masked.recycle()
            return null
        }
        val cropped = Bitmap.createBitmap(masked, bounds.left, bounds.top, bounds.width(), bounds.height())
        if (cropped !== masked) masked.recycle()
        return cropped to (bounds.left to bounds.top)
    }

    private fun selectionClipPath(sel: CanvasSelection?, w: Float, h: Float): android.graphics.Path? {
        if (sel == null) return null
        return when (sel.shape) {
            SelectionShape.ALL -> null
            SelectionShape.RECT -> android.graphics.Path().apply {
                val r = sel.normalizedRect()
                addRect(r.left * w, r.top * h, r.right * w, r.bottom * h, android.graphics.Path.Direction.CW)
            }
            SelectionShape.ELLIPSE -> android.graphics.Path().apply {
                val r = sel.normalizedRect()
                addOval(r.left * w, r.top * h, r.right * w, r.bottom * h, android.graphics.Path.Direction.CW)
            }
            SelectionShape.LASSO -> if (sel.polygonNorm.size >= 3) {
                android.graphics.Path().apply {
                    val p0 = sel.polygonNorm.first()
                    moveTo(p0.first * w, p0.second * h)
                    for (i in 1 until sel.polygonNorm.size) {
                        val p = sel.polygonNorm[i]
                        lineTo(p.first * w, p.second * h)
                    }
                    close()
                }
            } else null
        }
    }

    /** Tempel hasil salinan terakhir sebagai layer raster baru di posisi asalnya. */
    fun pasteContentFromClipboard() {
        val state = _uiState.value
        val doc = state.document ?: return
        val clip = state.selectionClipboard?.takeIf { !it.isRecycled } ?: run {
            showHud("Belum ada yang disalin")
            return
        }
        if (state.freeTransform != null || state.quadTransform.active) {
            showHud("Terapkan transformasi yang aktif dulu")
            return
        }
        val pasted = try {
            clip.copy(Bitmap.Config.ARGB_8888, false)
        } catch (e: OutOfMemoryError) {
            null
        }
        if (pasted == null) {
            showHud("Memori tidak cukup untuk menempel")
            return
        }
        val (oxRaw, oyRaw) = state.selectionClipboardOffset ?: (0 to 0)
        val ox = oxRaw.coerceIn(1 - pasted.width, doc.width - 1)
        val oy = oyRaw.coerceIn(1 - pasted.height, doc.height - 1)
        val newLayer = LayerNode(
            name = "Tempelan ${doc.layers.size + 1}",
            kind = LayerKind.RASTER,
            bitmap = pasted,
            offsetX = ox,
            offsetY = oy,
            blendMode = BlendMode.NORMAL,
            opacity = 1f
        )
        val selectedIdx = doc.layers.indexOfFirst { it.id == state.selectedLayerId }
        val nextLayers = doc.layers.toMutableList()
        if (selectedIdx >= 0) nextLayers.add(selectedIdx + 1, newLayer) else nextLayers.add(newLayer)
        val next = doc.copy(layers = nextLayers)
        pushHistory(doc, "Tempel")
        syncDocInState(next, markDirty = true) {
            it.copy(selectedLayerId = newLayer.id, selectedLayerIds = emptySet())
        }
        scheduleRender(next, immediate = true)
        showHud("Ditempel sebagai layer baru")
    }

    fun clearLayer(layerId: String) {
        val doc = _uiState.value.document ?: return
        val target = doc.layers.firstOrNull { it.id == layerId } ?: return
        if (target.locked) {
            showHud("Layer terkunci")
            return
        }
        val sel = _uiState.value.selectionState
        pushHistory(doc, "Bersihkan layer")
        val nextLayers = doc.layers.map { l ->
            if (l.id != layerId) l
            else if (sel != null && l.bitmap != null && !l.bitmap.isRecycled) {
                val bmp = l.bitmap.copy(Bitmap.Config.ARGB_8888, true)
                val pixels = IntArray(bmp.width * bmp.height)
                bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                val invW = 1f / bmp.width.coerceAtLeast(1)
                val invH = 1f / bmp.height.coerceAtLeast(1)
                for (y in 0 until bmp.height) {
                    val row = y * bmp.width
                    for (x in 0 until bmp.width) {
                        if (SelectionEngine.contains(sel, x * invW, y * invH, doc.width, doc.height)) {
                            pixels[row + x] = Color.TRANSPARENT
                        }
                    }
                }
                bmp.setPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                l.copy(bitmap = bmp)
            } else {
                l.copy(bitmap = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888))
            }
        }
        val next = doc.copy(layers = nextLayers)
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = true)
        showHud(if (sel != null) "Area seleksi dibersihkan" else "Layer dibersihkan")
    }

    fun updateLayerTransform(
        layerId: String,
        offsetX: Int,
        offsetY: Int,
        scaleX: Float,
        scaleY: Float,
        rotationDeg: Float,
        recordUndo: Boolean = true
    ) {
        val doc = _uiState.value.document ?: return
        val target = doc.layers.firstOrNull { it.id == layerId } ?: return
        if (target.locked) {
            showHud("Layer terkunci")
            return
        }
        if (recordUndo) pushHistory(doc, "Transform layer")
        val next = doc.copy(layers = doc.layers.map { l ->
            if (l.id != layerId) l
            else if (l.kind == LayerKind.TYPE_LAYER && l.textState != null) {
                val ts = l.textState
                val docW = doc.width.toFloat().coerceAtLeast(1f)
                val docH = doc.height.toFloat().coerceAtLeast(1f)
                l.copy(
                    textState = ts.copy(
                        centerNormX = (0.5f + offsetX / docW).coerceIn(0.02f, 0.98f),
                        centerNormY = (0.5f + offsetY / docH).coerceIn(0.02f, 0.98f),
                        scaleX = scaleX.coerceIn(0.05f, 8f),
                        scaleY = scaleY.coerceIn(0.05f, 8f),
                        rotationDeg = rotationDeg
                    )
                )
            } else l.copy(
                offsetX = offsetX,
                offsetY = offsetY,
                scaleX = scaleX.coerceIn(0.05f, 8f),
                scaleY = scaleY.coerceIn(0.05f, 8f),
                rotationDeg = rotationDeg
            )
        })
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = recordUndo)
        if (recordUndo) {
            recordActionIfActive(
                "Transform Layer",
                "Trnf",
                ActionOp.TransformLayer(offsetX, offsetY, scaleX, scaleY, rotationDeg),
                "${offsetX},${offsetY} · ${rotationDeg.toInt()}°",
                targetLayerId = layerId
            )
        }
    }

    // --- Independent 4-Edge Crop / Canvas Resize & Draw Shape ---
    fun updateCropEdge(edge: CropEdge, deltaNorm: Float) {
        _uiState.update { s ->
            val doc = s.document ?: return@update s
            val minFracW = (32f / doc.width.coerceAtLeast(1)).coerceAtMost(0.5f)
            val minFracH = (32f / doc.height.coerceAtLeast(1)).coerceAtMost(0.5f)
            val maxExpand = 1.5f
            val cur = s.cropFrame
            // Strictly modify ONLY the requested edge — never combine or alter the other 3 edges
            val next = when (edge) {
                CropEdge.TOP -> cur.copy(
                    topNorm = (cur.topNorm + deltaNorm).coerceIn(-maxExpand, cur.bottomNorm - minFracH)
                )
                CropEdge.BOTTOM -> cur.copy(
                    bottomNorm = (cur.bottomNorm + deltaNorm).coerceIn(cur.topNorm + minFracH, 1f + maxExpand)
                )
                CropEdge.LEFT -> cur.copy(
                    leftNorm = (cur.leftNorm + deltaNorm).coerceIn(-maxExpand, cur.rightNorm - minFracW)
                )
                CropEdge.RIGHT -> cur.copy(
                    rightNorm = (cur.rightNorm + deltaNorm).coerceIn(cur.leftNorm + minFracW, 1f + maxExpand)
                )
            }
            s.copy(cropFrame = next)
        }
    }

    fun resetCropFrame() {
        _uiState.update { it.copy(cropFrame = CropFrameState()) }
    }

    fun cancelCropTool() {
        _uiState.update { it.copy(cropFrame = CropFrameState(), activeTool = CanvasTool.PAN) }
    }

    fun applyCropFrame() {
        val state = _uiState.value
        val f = state.cropFrame
        if (!f.isModified()) {
            _uiState.update { it.copy(activeTool = CanvasTool.PAN) }
            showHud("Ukuran kanvas tidak berubah")
            return
        }
        cropDocument(f.leftNorm, f.topNorm, f.rightNorm, f.bottomNorm)
        _uiState.update { it.copy(cropFrame = CropFrameState(), activeTool = CanvasTool.PAN) }
    }

    fun cropDocument(leftNorm: Float, topNorm: Float, rightNorm: Float, bottomNorm: Float) {
        val doc = _uiState.value.document ?: return
        val l = minOf(leftNorm, rightNorm).coerceIn(-1.5f, 2.4f)
        val r = maxOf(leftNorm, rightNorm).coerceIn(l + (32f / doc.width.coerceAtLeast(1)), 2.5f)
        val t = minOf(topNorm, bottomNorm).coerceIn(-1.5f, 2.4f)
        val b = maxOf(topNorm, bottomNorm).coerceIn(t + (32f / doc.height.coerceAtLeast(1)), 2.5f)

        val x0 = (l * doc.width).toInt()
        val y0 = (t * doc.height).toInt()
        val newW = ((r - l) * doc.width).toInt().coerceIn(32, 8192)
        val newH = ((b - t) * doc.height).toInt().coerceIn(32, 8192)

        pushHistory(doc, "Potong/ubah ukuran kanvas")
        val nextLayers = com.example.engine.model.CropOps.cropLayers(
            layers = doc.layers,
            docWidth = doc.width,
            docHeight = doc.height,
            x0 = x0,
            y0 = y0,
            newW = newW,
            newH = newH
        )
        val nextDoc = doc.copy(width = newW, height = newH, layers = nextLayers)
        syncDocInState(nextDoc, markDirty = true)
        scheduleRender(nextDoc, immediate = true)
        sendZoomCommand(ZoomAction.FIT_SCREEN)
        recordActionIfActive("Crop", "Crop", ActionOp.CropNormalized(l, t, r, b), "${newW}×${newH}")
        showHud("Kanvas diperbarui: ${newW}×${newH} px")
    }

    fun floodFillAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val doc = state.document ?: return
        val selected = doc.layers.firstOrNull { it.id == state.selectedLayerId }
        if (selected != null && selected.locked) {
            showHud("Layer terkunci")
            return
        }
        val targetRaster = selected?.takeIf { it.kind == LayerKind.RASTER && it.bitmap != null && !it.bitmap.isRecycled }
        val refBmp = state.renderedPreview?.takeIf { !it.isRecycled }
        val fillColor = state.activeBrushColor
        rememberUsedColor(fillColor)
        val fillOpacity = state.activeBrushOpacity
        val tolerance = state.selectionTolerance
        val activeSel = state.selectionState

        viewModelScope.launch {
            val baseBmp = if (targetRaster != null && targetRaster.bitmap != null) {
                targetRaster.bitmap
            } else {
                Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
            }
            val filled = withContext(Dispatchers.Default) {
                FloodFillEngine.floodFill(
                    target = baseBmp,
                    normX = normX,
                    normY = normY,
                    fillColor = fillColor,
                    opacity = fillOpacity,
                    tolerance = tolerance,
                    selection = activeSel,
                    referenceForBoundary = if (targetRaster == null) refBmp else null
                )
            }
            pushHistory(doc, "Ember cat")
            val next = if (targetRaster != null) {
                doc.copy(layers = doc.layers.map { if (it.id == targetRaster.id) it.copy(bitmap = filled) else it })
            } else {
                val newLayer = LayerNode(name = "Isi ${doc.layers.size + 1}", kind = LayerKind.RASTER, bitmap = filled)
                doc.copy(layers = doc.layers + newLayer)
            }
            syncDocInState(next, markDirty = true)
            scheduleRender(next, immediate = true)
            if (_uiState.value.isRecordingAction) recordActionIfActive("Flood Fill", "Fill", ActionOp.FillColor(fillColor, fillOpacity), "Fill", targetLayerId = targetRaster?.id)
            showHud("Area diisi warna")
        }
    }

    fun magicSelectAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val source = state.renderedPreview?.takeIf { !it.isRecycled }
            ?: state.document?.layers?.lastOrNull { it.kind == LayerKind.RASTER && it.bitmap != null && !it.bitmap.isRecycled }?.bitmap
            ?: return
        val tolerance = state.selectionTolerance
        viewModelScope.launch {
            val sel = withContext(Dispatchers.Default) {
                FloodFillEngine.magicWandSelect(source, normX, normY, tolerance)
            }
            if (sel != null) {
                setSelection(sel)
                if (_uiState.value.isRecordingAction) recordActionIfActive("Magic Wand", "Wand", ActionOp.MagicWandSelect(normX * (state.document?.width ?: 1).toFloat(), normY * (state.document?.height ?: 1).toFloat(), tolerance), "Magic Wand", targetLayerId = null)
                showHud("Area diseleksi (tol $tolerance)")
            } else {
                showHud("Tidak ada area yang cocok")
            }
        }
    }

    fun drawShapeOnActiveLayer(
        isEllipse: Boolean,
        startNorm: Pair<Float, Float>,
        endNorm: Pair<Float, Float>
    ) {
        val state = _uiState.value
        val doc = state.document ?: return
        rememberUsedColor(state.activeBrushColor)
        val mode = if (isEllipse) ShapeDrawMode.ELLIPSE else state.shapeDrawMode
        val filled = state.shapeFilled && mode != ShapeDrawMode.LINE
        val sx = startNorm.first * doc.width
        val sy = startNorm.second * doc.height
        val ex = endNorm.first * doc.width
        val ey = endNorm.second * doc.height
        val x0 = minOf(sx, ex)
        val y0 = minOf(sy, ey)
        val x1 = maxOf(sx, ex)
        val y1 = maxOf(sy, ey)
        if (mode == ShapeDrawMode.LINE) {
            if (kotlin.math.hypot((ex - sx).toDouble(), (ey - sy).toDouble()) < 6.0) return
        } else if (x1 - x0 < 6f || y1 - y0 < 6f) {
            return
        }

        val target = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER && !it.locked }
        val baseBmp = target?.bitmap?.let { if (!it.isRecycled) it.copy(Bitmap.Config.ARGB_8888, true) else null }
            ?: Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(baseBmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = state.activeBrushColor
            alpha = (state.activeBrushOpacity * 255).toInt().coerceIn(1, 255)
            style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
            strokeWidth = state.activeBrushSizePx.coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        if (mode == ShapeDrawMode.LINE) {
            p.style = Paint.Style.STROKE
            c.drawLine(sx, sy, ex, ey, p)
        } else {
            val path = ShapePaths.build(mode, x0, y0, x1, y1)
            if (path != null) c.drawPath(path, p)
        }

        val label = "Gambar ${mode.label.lowercase()}"
        pushHistory(doc, label)
        val next = if (target != null) {
            doc.copy(layers = doc.layers.map { if (it.id == target.id) it.copy(bitmap = baseBmp) else it })
        } else {
            val newLayer = LayerNode(name = "Bentuk ${doc.layers.size + 1}", kind = LayerKind.RASTER, bitmap = baseBmp)
            doc.copy(layers = doc.layers + newLayer)
        }
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = true)
    }

    // =========================================================================
    // ADVANCED ACTIONS STUDIO: RECORDING, EDITING, FOLDERS, PLAYBACK & EXPORT
    // =========================================================================
    private fun persistActionsAsync(sets: List<ActionSet>) {
        actionsPersister.submit(sets.toList())
    }

    private fun persistStylesAsync(styles: List<ImportedLayerStyle>) {
        stylesPersister.submit(styles.toList())
    }

    private fun persistPatternsAsync(patterns: List<StylePatternItem>) {
        patternsPersister.submit(patterns.toList())
    }

    fun recordActionIfActive(
        name: String,
        eventId: String,
        op: ActionOp,
        paramsSummary: String = "",
        tier: CompatibilityTier = CompatibilityTier.NATIVE_GPU,
        targetLayerId: String? = null
    ) {
        val state = _uiState.value
        if (!state.isRecordingAction) return
        if (isActionPlaybackBusy()) return
        val recId = state.recordingActionId ?: state.activeActionSetId
        val targetLayerName = state.document?.layers?.firstOrNull { it.id == state.selectedLayerId }?.name
        val step = ActionStep(
            name = name,
            eventId = eventId,
            tier = tier,
            op = op,
            enabled = true,
            paramsSummary = paramsSummary,
            targetLayerName = targetLayerName,
            targetLayerId = targetLayerId ?: state.selectedLayerId
        )
        _uiState.update { s ->
            if (!s.isRecordingAction) return@update s
            val next = s.actionSets.map { set ->
                if (set.id != recId) set else set.copy(steps = set.steps + step)
            }
            persistActionsAsync(next)
            s.copy(actionSets = next, selectedActionStepId = step.id)
        }
    }

    fun createNewAction(name: String, folderName: String = "User Actions") {
        val trimmed = name.trim().ifBlank { "Action Baru" }
        val newSet = ActionSet(
            name = trimmed,
            source = "User",
            category = LibrarySourceCategory.USER,
            folderName = folderName.ifBlank { "User Actions" },
            steps = emptyList()
        )
        _uiState.update { s ->
            val next = listOf(newSet) + s.actionSets
            persistActionsAsync(next)
            s.copy(actionSets = next, activeActionSetId = newSet.id, selectedActionStepId = null)
        }
        showHud("Action '$trimmed' dibuat")
    }

    fun startRecordingAction(setId: String? = null) {
        if (isActionPlaybackBusy()) {
            showHud("Tunggu playback selesai")
            return
        }
        val state = _uiState.value
        var targetId = setId ?: state.activeActionSetId
        if (state.actionSets.none { it.id == targetId }) {
            createNewAction("Rekaman ${_uiState.value.actionSets.size + 1}")
            targetId = _uiState.value.activeActionSetId
        }
        _uiState.update { it.copy(isRecordingAction = true, recordingActionId = targetId, activeActionSetId = targetId) }
        showHud("Merekam Action…")
    }

    fun stopRecordingAction() {
        _uiState.update { it.copy(isRecordingAction = false, recordingActionId = null) }
        showHud("Perekaman dihentikan")
    }

    fun stopPlayback() {
        ActionRunner.cancelRequested = true
        showHud("Menghentikan playback…")
    }

    private data class FolderPlaybackResult(
        val document: KromaDocument,
        val updatedSets: Map<String, ActionSet>,
        val report: ActionPlaybackReport,
        val selection: CanvasSelection?,
        val selectionChanged: Boolean
    )

    fun playEntireFolder(folderName: String) {
        if (isActionPlaybackBusy()) return
        val state = _uiState.value
        val doc = state.document ?: return
        val actionsInFolder = state.actionSets.filter { it.folderName == folderName }
        if (actionsInFolder.isEmpty()) return
        pushHistory(doc, "Run Set: $folderName")
        val activeLayerId = state.selectedLayerId
        val initialSelection = state.selectionState
        launchActionPlayback(
            initialLabel = "Set: $folderName",
            work = { reportProgress ->
                var curDoc = doc
                var curSelection = initialSelection
                var selectionChanged = false
                val executedAll = mutableListOf<String>()
                val skippedAll = mutableListOf<String>()
                val pendingAll = mutableListOf<String>()
                val updatedMap = mutableMapOf<String, ActionSet>()
                var totalMs = 0L
                var failName: String? = null
                var failReason: String? = null
                var stoppedEarly = false
                for ((idx, act) in actionsInFolder.withIndex()) {
                    if (ActionRunner.cancelRequested) {
                        stoppedEarly = true
                        for (rest in actionsInFolder.drop(idx)) pendingAll += rest.steps.map { it.name }
                        break
                    }
                    reportProgress(idx + 1, actionsInFolder.size, act.name)
                    val res = ActionRunner.executeSet(
                        doc = curDoc,
                        set = act,
                        activeLayerId = activeLayerId,
                        initialSelection = curSelection,
                        resetCancel = false,
                        onProgress = { ci, ct, sn ->
                            reportProgress(idx + 1, actionsInFolder.size, "${act.name} · $ci/$ct $sn")
                        }
                    )
                    curDoc = res.document
                    if (res.selectionChanged) {
                        curSelection = res.updatedSelection
                        selectionChanged = true
                    }
                    updatedMap[act.id] = res.updatedSet
                    executedAll += res.report.executedSteps
                    skippedAll += res.report.skippedSteps
                    pendingAll += res.report.pendingSteps
                    totalMs += res.report.totalDurationMs
                    if (res.report.hasFailure) {
                        failName = "${act.name} → ${res.report.failedStepName}"
                        failReason = res.report.failureReason
                        break
                    }
                    if (res.report.stoppedEarly || ActionRunner.cancelRequested) {
                        stoppedEarly = true
                        for (rest in actionsInFolder.drop(idx + 1)) pendingAll += rest.steps.map { it.name }
                        break
                    }
                }
                FolderPlaybackResult(
                    document = curDoc,
                    updatedSets = updatedMap,
                    report = ActionPlaybackReport(
                        actionName = "Set: $folderName",
                        totalSteps = actionsInFolder.sumOf { it.steps.size },
                        executedSteps = executedAll,
                        skippedSteps = skippedAll,
                        pendingSteps = pendingAll,
                        failedStepName = failName,
                        failureReason = failReason,
                        totalDurationMs = totalMs,
                        stoppedEarly = stoppedEarly
                    ),
                    selection = curSelection,
                    selectionChanged = selectionChanged
                )
            },
            applyResult = { result ->
                syncDocInState(result.document, markDirty = true) { s ->
                    s.copy(
                        actionSets = s.actionSets.map { result.updatedSets[it.id] ?: it },
                        actionPlaybackReport = result.report,
                        activePlaybackStepLabel = null,
                        selectionState = if (result.selectionChanged) result.selection else s.selectionState
                    )
                }
                scheduleRender(result.document, immediate = true)
            },
            hudForResult = { result ->
                val rep = result.report
                when {
                    rep.hasFailure -> "Gagal di '${rep.failedStepName}': ${rep.failureReason}"
                    rep.stoppedEarly -> "Set '$folderName' dihentikan (${rep.executedSteps.size} langkah)"
                    rep.skippedSteps.isNotEmpty() -> "Set '$folderName' selesai · ${rep.executedSteps.size} sukses, ${rep.skippedSteps.size} dilewati"
                    else -> "Set '$folderName' selesai (${rep.executedSteps.size} langkah)"
                }
            }
        )
    }

    fun dismissPlaybackReport() {
        _uiState.update { it.copy(actionPlaybackReport = null) }
    }

    fun selectActionStep(stepId: String?) {
        _uiState.update { it.copy(selectedActionStepId = stepId) }
    }

    fun toggleActionExpanded(setId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { if (it.id == setId) it.copy(expanded = !it.expanded) else it }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun toggleActionFavorite(setId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { if (it.id == setId) it.copy(favorite = !it.favorite) else it }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun renameAction(setId: String, newName: String) {
        val trimmed = newName.trim().ifBlank { return }
        _uiState.update { s ->
            val next = s.actionSets.map { if (it.id == setId) it.copy(name = trimmed) else it }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun duplicateAction(setId: String) {
        _uiState.update { s ->
            val target = s.actionSets.firstOrNull { it.id == setId } ?: return@update s
            val copy = target.copy(
                id = UUID.randomUUID().toString(),
                name = "${target.name} Copy",
                category = LibrarySourceCategory.USER,
                createdAtMs = System.currentTimeMillis(),
                steps = target.steps.map { it.copy(id = UUID.randomUUID().toString()) }
            )
            val next = listOf(copy) + s.actionSets
            persistActionsAsync(next)
            s.copy(actionSets = next, activeActionSetId = copy.id)
        }
        showHud("Action diduplikat")
    }

    fun deleteAction(setId: String) {
        _uiState.update { s ->
            val next = s.actionSets.filterNot { it.id == setId }
            persistActionsAsync(next)
            s.copy(
                actionSets = next,
                activeActionSetId = if (s.activeActionSetId == setId) next.firstOrNull()?.id.orEmpty() else s.activeActionSetId
            )
        }
        showHud("Action dihapus")
    }

    fun deleteActionStep(setId: String, stepId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.filterNot { it.id == stepId })
            }
            persistActionsAsync(next)
            s.copy(actionSets = next, selectedActionStepId = null)
        }
    }

    fun moveActionStep(setId: String, stepId: String, delta: Int) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else {
                    val idx = set.steps.indexOfFirst { it.id == stepId }
                    if (idx < 0) set else {
                        val dst = (idx + delta).coerceIn(0, set.steps.lastIndex)
                        val mut = set.steps.toMutableList()
                        val item = mut.removeAt(idx)
                        mut.add(dst, item)
                        set.copy(steps = mut)
                    }
                }
            }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun toggleActionStepDialog(setId: String, stepId: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(withDialog = !st.withDialog) else st
                })
            }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun updateActionStepOp(setId: String, stepId: String, newOp: ActionOp, newSummary: String) {
        _uiState.update { s ->
            val next = s.actionSets.map { set ->
                if (set.id != setId) set else set.copy(steps = set.steps.map { st ->
                    if (st.id == stepId) st.copy(op = newOp, paramsSummary = newSummary) else st
                })
            }
            persistActionsAsync(next)
            s.copy(actionSets = next)
        }
    }

    fun updateActionSearchQuery(q: String) { _uiState.update { it.copy(actionSearchQuery = q) } }
    fun updateActionFilterTab(tab: LibraryFilterTab) { _uiState.update { it.copy(actionFilterTab = tab) } }

    fun exportAtnToUri(context: Context, uri: Uri, setId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val targets = if (setId != null) state.actionSets.filter { it.id == setId } else state.actionSets
            val report = AtnAslWriter.exportAtn("KromaReverse", targets)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(report.bytes)
                    it.flush()
                } ?: error("Tidak dapat membuka file tujuan")
            }.onSuccess {
                val msg = if (report.skippedItems.isNotEmpty()) {
                    "Ekspor .atn · ${report.exportedCount} langkah (${report.skippedItems.size} dilewati)"
                } else "Ekspor .atn berhasil (${report.exportedCount} langkah)"
                withContext(Dispatchers.Main) { showHud(msg) }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { showHud("Gagal ekspor .atn: ${err.message}") }
            }
        }
    }

    fun exportActionsJsonToUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val raw = ActionStyleLibraryRepository.serializeActionsJson(_uiState.value.actionSets)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(raw.toByteArray(Charsets.UTF_8))
                    it.flush()
                } ?: error("Tidak dapat membuka file tujuan")
            }.onSuccess {
                withContext(Dispatchers.Main) { showHud("Action Library disimpan (.json)") }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { showHud("Gagal simpan: ${err.message}") }
            }
        }
    }

    // =========================================================================
    // ADVANCED LAYER STYLES STUDIO: LIBRARY, RASTERIZE, PATTERNS & ASL EXPORT
    // =========================================================================
    fun saveCurrentStylePreset(name: String) {
        val doc = _uiState.value.document ?: return
        val targetId = resolveStyleTargetLayerId(doc) ?: return
        val target = doc.layers.firstOrNull { it.id == targetId } ?: return
        val preset = ImportedLayerStyle(
            name = name.trim().ifBlank { "Style ${_uiState.value.importedStyles.size + 1}" },
            sourceFile = "User",
            spec = target.style.copy(fillOpacity = target.fill),
            category = LibrarySourceCategory.USER,
            createdAtMs = System.currentTimeMillis()
        )
        _uiState.update { s ->
            val next = listOf(preset) + s.importedStyles
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
        mutateDocument(recordUndo = false) { d ->
            d.copy(layers = d.layers.map { l ->
                if (l.id == target.id) l.copy(appliedStyleId = preset.id, appliedStyleName = preset.name, stylesExpanded = true) else l
            })
        }
        showHud("Gaya '${preset.name}' disimpan")
    }

    fun duplicateStylePreset(id: String) {
        _uiState.update { s ->
            val src = s.importedStyles.firstOrNull { it.id == id } ?: return@update s
            val copy = src.copy(
                id = UUID.randomUUID().toString(),
                name = "${src.name} Copy",
                category = LibrarySourceCategory.USER,
                createdAtMs = System.currentTimeMillis()
            )
            val next = listOf(copy) + s.importedStyles
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
    }

    fun renameStylePreset(id: String, newName: String) {
        val trimmed = newName.trim().ifBlank { return }
        _uiState.update { s ->
            val next = s.importedStyles.map { if (it.id == id) it.copy(name = trimmed) else it }
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
    }

    fun deleteStylePreset(id: String) {
        _uiState.update { s ->
            val next = s.importedStyles.filterNot { it.id == id }
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
        showHud("Preset gaya dihapus")
    }

    fun toggleStyleFavorite(id: String) {
        _uiState.update { s ->
            val next = s.importedStyles.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
            persistStylesAsync(next)
            s.copy(importedStyles = next)
        }
    }

    fun resetSelectedLayerStyle() {
        updateSelectedStyle(recordUndo = true) { LayerStyleSpec() }
        recordActionIfActive("Reset Layer Style", "setd", ActionOp.ApplyLayerStyle("Reset", LayerStyleSpec()), "Reset semua FX")
        showHud("Semua efek layer direset")
    }

    fun rasterizeSelectedLayerStyle() {
        val doc = _uiState.value.document ?: return
        val targetId = resolveStyleTargetLayerId(doc) ?: return
        val target = doc.layers.firstOrNull { it.id == targetId } ?: return
        if (!target.style.hasAnyActive()) return
        val textState = target.textState
        val isStyledTextWithBg = target.kind == LayerKind.TYPE_LAYER && textState != null && textState.bgEnabled
        val src = when {
            target.kind == LayerKind.TYPE_LAYER && textState != null -> {
                TextRenderer.renderLayerBitmap(
                    doc.width, doc.height, textState,
                    includeBackground = !isStyledTextWithBg,
                    includeGlyphs = true
                )
            }
            else -> target.bitmap?.takeIf { !it.isRecycled } ?: return
        }
        pushHistory(doc, "Rasterisasi FX")
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (isStyledTextWithBg && textState != null) {
            val bg = TextRenderer.renderLayerBitmap(
                doc.width, doc.height, textState,
                includeBackground = true,
                includeGlyphs = false
            )
            c.drawBitmap(bg, 0f, 0f, null)
            bg.recycle()
        }
        LayerStyleRenderer.renderUnderEffects(src, target.style, 1f)?.let {
            c.drawBitmap(it, 0f, 0f, null)
            it.recycle()
        }
        val over = LayerStyleRenderer.renderOverlayEffects(src, target.style, 1f)
        c.drawBitmap(over ?: src, 0f, 0f, null)
        over?.recycle()
        if (src !== target.bitmap) src.recycle()
        val next = doc.copy(layers = doc.layers.map {
            if (it.id == target.id) it.copy(
                kind = LayerKind.RASTER,
                bitmap = out,
                textState = null,
                style = LayerStyleSpec(),
                appliedStyleId = null,
                appliedStyleName = null,
                effectsVisible = true
            ) else it
        })
        syncDocInState(next, markDirty = true)
        scheduleRender(next, immediate = true)
        showHud("Layer Style dirasterisasi permanen")
    }

    fun updateStyleSearchQuery(q: String) { _uiState.update { it.copy(styleSearchQuery = q) } }
    fun updateStyleFilterTab(tab: LibraryFilterTab) { _uiState.update { it.copy(styleFilterTab = tab) } }
    fun updateStyleSortMode(mode: LibrarySortMode) { _uiState.update { it.copy(styleSortMode = mode) } }

    fun importPatternUri(context: Context, uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val name = queryDisplayName(context, uri)?.substringBeforeLast('.') ?: "Pattern"
            val dir = java.io.File(context.filesDir, "kroma_patterns").apply { if (!exists()) mkdirs() }
            val dst = java.io.File(dir, "pat_${System.currentTimeMillis()}.png")
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dst.outputStream().use { input.copyTo(it) }
                }
                dst.exists() && dst.length() > 0
            }.getOrDefault(false)
            if (ok) {
                val item = StylePatternItem(name = name, kind = PatternStyleKind.CANVAS, customImagePath = dst.absolutePath)
                withContext(Dispatchers.Main) {
                    _uiState.update { s ->
                        val next = listOf(item) + s.stylePatterns
                        persistPatternsAsync(next)
                        s.copy(stylePatterns = next)
                    }
                    showHud("Pattern '$name' diimpor")
                }
            }
        }
    }

    fun exportAslToUri(context: Context, uri: Uri, styleId: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = _uiState.value
            val targets = if (styleId != null) state.importedStyles.filter { it.id == styleId }
            else state.importedStyles
            val report = AtnAslWriter.exportAsl(targets)
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(report.bytes)
                    it.flush()
                } ?: error("Tidak dapat membuka file tujuan")
            }.onSuccess {
                withContext(Dispatchers.Main) { showHud("Ekspor .asl berhasil (${report.exportedCount} gaya)") }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { showHud("Gagal ekspor .asl: ${err.message}") }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Offline Studio Filters (Phase 1): live preview, compare, cancel, apply
    // -------------------------------------------------------------------------

    fun selectFilterCategory(category: StudioFilterCategory) {
        _uiState.update { s ->
            s.copy(studioFilter = s.studioFilter.copy(selectedCategory = category))
        }
    }

    fun selectStudioFilter(kind: StudioFilterKind) {
        val state = _uiState.value
        val doc = state.document ?: return
        val layer = doc.layers.firstOrNull { it.id == state.selectedLayerId && it.kind == LayerKind.RASTER }
        val layerBmp = layer?.bitmap?.takeIf { !it.isRecycled }
        if (layer == null || layerBmp == null) {
            showHud("Pilih layer raster terlebih dahulu")
            return
        }

        // Capture untouched original bitmap once per preview session
        if (filterPreviewLayerId != layer.id || filterPreviewDocId != doc.id || filterPreviewOriginalBitmap == null) {
            filterPreviewOriginalBitmap = layerBmp
            filterPreviewLayerId = layer.id
            filterPreviewDocId = doc.id
            filterPreviewRenderedBitmap = null
        }

        val defaults = kind.defaultParams()
        _uiState.update { s ->
            s.copy(
                studioFilter = s.studioFilter.copy(
                    selectedCategory = kind.category,
                    selectedFilter = kind,
                    params = defaults,
                    comparingOriginal = false,
                    targetLayerName = layer.name,
                    respectsSelection = s.selectionState != null
                )
            )
        }
        scheduleStudioFilterPreview(kind, defaults, debounceMs = 0L)
    }

    fun updateStudioFilterParams(params: StudioFilterParams, finished: Boolean) {
        val kind = _uiState.value.studioFilter.selectedFilter ?: return
        _uiState.update { s ->
            s.copy(
                studioFilter = s.studioFilter.copy(
                    params = params,
                    comparingOriginal = false
                )
            )
        }
        scheduleStudioFilterPreview(kind, params, debounceMs = if (finished) 0L else 48L)
    }

    fun resetStudioFilterParams() {
        val kind = _uiState.value.studioFilter.selectedFilter ?: return
        val defaults = kind.defaultParams()
        _uiState.update { s ->
            s.copy(
                studioFilter = s.studioFilter.copy(
                    params = defaults,
                    comparingOriginal = false
                )
            )
        }
        scheduleStudioFilterPreview(kind, defaults, debounceMs = 0L)
    }

    fun toggleStudioFilterCompare() {
        val state = _uiState.value
        val doc = state.document ?: return
        val orig = filterPreviewOriginalBitmap ?: return
        val targetId = filterPreviewLayerId ?: return
        val showOriginal = !state.studioFilter.comparingOriginal
        val bmpToDisplay = if (showOriginal) orig else (filterPreviewRenderedBitmap ?: orig)

        val idx = doc.layers.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            val nextLayers = doc.layers.toMutableList()
            nextLayers[idx] = nextLayers[idx].copy(bitmap = bmpToDisplay)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = false) { s ->
                s.copy(studioFilter = s.studioFilter.copy(comparingOriginal = showOriginal))
            }
            scheduleRender(nextDoc, immediate = true)
        }
    }

    private fun scheduleStudioFilterPreview(
        kind: StudioFilterKind,
        params: StudioFilterParams,
        debounceMs: Long
    ) {
        val orig = filterPreviewOriginalBitmap?.takeIf { !it.isRecycled } ?: return
        val targetId = filterPreviewLayerId ?: return
        val targetDocId = filterPreviewDocId ?: return
        val selectionSnapshot = _uiState.value.selectionState

        filterPreviewJob?.cancel()
        filterPreviewRenderedBitmap = null
        filterPreviewJob = viewModelScope.launch {
            if (debounceMs > 0L) kotlinx.coroutines.delay(debounceMs)
            _uiState.update { s ->
                s.copy(studioFilter = s.studioFilter.copy(isProcessing = true))
            }
            val rendered = withContext(Dispatchers.Default) {
                val docW = _uiState.value.document?.width ?: orig.width
                val docH = _uiState.value.document?.height ?: orig.height
                StudioFilterEngine.applyFilter(
                    source = orig,
                    kind = kind,
                    params = params,
                    selection = selectionSnapshot,
                    docWidth = docW,
                    docHeight = docH
                )
            }
            // Verify user hasn't cancelled or switched docs/layers mid-render
            val curDoc = _uiState.value.document
            if (curDoc == null || curDoc.id != targetDocId || filterPreviewLayerId != targetId) {
                return@launch
            }
            val idx = curDoc.layers.indexOfFirst { it.id == targetId }
            if (idx < 0) return@launch
            filterPreviewRenderedBitmap = rendered
            val nextLayers = curDoc.layers.toMutableList()
            nextLayers[idx] = nextLayers[idx].copy(bitmap = rendered)
            val previewDoc = curDoc.copy(layers = nextLayers)
            syncDocInState(previewDoc, markDirty = false) { s ->
                s.copy(studioFilter = s.studioFilter.copy(isProcessing = false, comparingOriginal = false))
            }
            scheduleRender(previewDoc, immediate = true)
        }
    }

    fun cancelStudioFilter() {
        cancelStudioFilterIfActive(showFeedback = true)
    }

    private fun cancelStudioFilterIfActive(showFeedback: Boolean) {
        filterPreviewJob?.cancel()
        filterPreviewJob = null
        val orig = filterPreviewOriginalBitmap
        val targetId = filterPreviewLayerId
        val targetDocId = filterPreviewDocId
        val hadFilter = _uiState.value.studioFilter.selectedFilter != null || orig != null

        filterPreviewOriginalBitmap = null
        filterPreviewRenderedBitmap = null
        filterPreviewLayerId = null
        filterPreviewDocId = null

        if (!hadFilter) return

        val curDoc = _uiState.value.document
        if (curDoc != null && orig != null && targetId != null && curDoc.id == targetDocId) {
            val idx = curDoc.layers.indexOfFirst { it.id == targetId }
            if (idx >= 0) {
                val nextLayers = curDoc.layers.toMutableList()
                nextLayers[idx] = nextLayers[idx].copy(bitmap = orig)
                val restoredDoc = curDoc.copy(layers = nextLayers)
                syncDocInState(restoredDoc, markDirty = false) { s ->
                    s.copy(studioFilter = s.studioFilter.copy(selectedFilter = null, comparingOriginal = false, isProcessing = false))
                }
                scheduleRender(restoredDoc, immediate = true)
                if (showFeedback) showHud("Preview filter dibatalkan")
                return
            }
        }
        _uiState.update { s ->
            s.copy(studioFilter = s.studioFilter.copy(selectedFilter = null, comparingOriginal = false, isProcessing = false))
        }
    }

    fun applyStudioFilter() {
        val state = _uiState.value
        val kind = state.studioFilter.selectedFilter ?: return
        val params = state.studioFilter.params
        val curDoc = state.document ?: return
        val targetId = filterPreviewLayerId ?: state.selectedLayerId ?: return
        val orig = filterPreviewOriginalBitmap?.takeIf { !it.isRecycled }
            ?: curDoc.layers.firstOrNull { it.id == targetId }?.bitmap?.takeIf { !it.isRecycled }
            ?: return
        val targetIdx = curDoc.layers.indexOfFirst { it.id == targetId }
        if (targetIdx < 0) return
        val targetLayerName = curDoc.layers[targetIdx].name
        val selectionSnapshot = state.selectionState

        filterPreviewJob?.cancel()
        filterPreviewJob = null

        viewModelScope.launch {
            _uiState.update { s ->
                s.copy(isRendering = true, studioFilter = s.studioFilter.copy(isProcessing = true))
            }
            // Push untouched original document onto Undo stack so Undo restores cleanly
            val origLayers = curDoc.layers.toMutableList()
            origLayers[targetIdx] = origLayers[targetIdx].copy(bitmap = orig)
            val originalDoc = curDoc.copy(layers = origLayers)
            pushHistory(originalDoc, "Filter: ${kind.label}")

            val finalBmp = filterPreviewRenderedBitmap?.takeIf { !it.isRecycled }
                ?: withContext(Dispatchers.Default) {
                    StudioFilterEngine.applyFilter(
                        source = orig,
                        kind = kind,
                        params = params,
                        selection = selectionSnapshot,
                        docWidth = curDoc.width,
                        docHeight = curDoc.height
                    )
                }

            val nextLayers = curDoc.layers.toMutableList()
            nextLayers[targetIdx] = nextLayers[targetIdx].copy(bitmap = finalBmp)
            val committedDoc = curDoc.copy(layers = nextLayers)

            filterPreviewOriginalBitmap = null
            filterPreviewRenderedBitmap = null
            filterPreviewLayerId = null
            filterPreviewDocId = null

            syncDocInState(committedDoc, markDirty = true) { s ->
                s.copy(
                    studioFilter = s.studioFilter.copy(
                        selectedFilter = null,
                        comparingOriginal = false,
                        isProcessing = false
                    )
                )
            }
            scheduleRender(committedDoc, immediate = true)
            showHud("Filter ${kind.label} diterapkan · $targetLayerName")
        }
    }

    // -------------------------------------------------------------------------
    // Phase 5: Comic Panel Divider, Speech Bubbles & Bezier Pen Tool
    // -------------------------------------------------------------------------

    fun openComicSheet(tab: ComicSheetTab) {
        _uiState.update {
            it.copy(
                showComicSheet = true,
                comicSheetTab = tab,
                toolPopoverOpen = false,
                colorPickerOpen = false,
                brushPickerOpen = false
            )
        }
    }

    fun dismissComicSheet() {
        _uiState.update { it.copy(showComicSheet = false) }
    }

    fun createComicPanelLayer(
        preset: ComicPanelPreset,
        marginNorm: Float,
        gutterNorm: Float,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillWhiteGutters: Boolean
    ) {
        val state = _uiState.value
        val doc = state.document ?: return
        val selectedId = state.selectedLayerId
        _uiState.update { it.copy(showComicSheet = false) }

        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                ComicAndVectorEngine.renderComicPanelLayer(
                    width = doc.width,
                    height = doc.height,
                    preset = preset,
                    marginNorm = marginNorm,
                    gutterNorm = gutterNorm,
                    strokeWidthPx = strokeWidthPx,
                    strokeColor = strokeColor,
                    fillWhiteGutters = fillWhiteGutters
                )
            }
            val newLayer = LayerNode(
                name = "Panel Komik",
                kind = LayerKind.RASTER,
                bitmap = bmp,
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            mutateDocument(recordUndo = true, immediate = true) { d ->
                val idx = d.layers.indexOfFirst { it.id == selectedId }
                val next = d.layers.toMutableList()
                if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                d.copy(layers = next)
            }
            _uiState.update { it.copy(selectedLayerId = newLayer.id) }
            showHud("Panel komik (${preset.label}) dibuat")
        }
    }

    fun createSpeechBubbleLayer(
        style: SpeechBubbleStyle,
        tailDir: BubbleTailDir,
        strokeWidthPx: Float,
        strokeColor: Int,
        fillColor: Int
    ) {
        val state = _uiState.value
        val doc = state.document ?: return
        val selectedId = state.selectedLayerId
        _uiState.update { it.copy(showComicSheet = false) }

        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                ComicAndVectorEngine.renderSpeechBubbleLayer(
                    width = doc.width,
                    height = doc.height,
                    style = style,
                    tailDir = tailDir,
                    strokeWidthPx = strokeWidthPx,
                    strokeColor = strokeColor,
                    fillColor = fillColor
                )
            }
            val newLayer = LayerNode(
                name = "Balon Kata",
                kind = LayerKind.RASTER,
                bitmap = bmp,
                blendMode = BlendMode.NORMAL,
                opacity = 1f
            )
            mutateDocument(recordUndo = true, immediate = true) { d ->
                val idx = d.layers.indexOfFirst { it.id == selectedId }
                val next = d.layers.toMutableList()
                if (idx >= 0) next.add(idx + 1, newLayer) else next.add(newLayer)
                d.copy(layers = next)
            }
            _uiState.update { it.copy(selectedLayerId = newLayer.id) }
            showHud("Balon kata (${style.label}) ditambahkan")
        }
    }

    fun updateVectorPath(next: VectorPathState) {
        _uiState.update { it.copy(vectorPath = next) }
    }

    fun toggleVectorClosed() {
        _uiState.update { s ->
            val vp = s.vectorPath
            if (vp.nodes.size < 3) s
            else {
                val nextClosed = !vp.closed
                s.copy(
                    vectorPath = vp.copy(
                        closed = nextClosed,
                        fillEnabled = if (nextClosed) vp.fillEnabled else false
                    )
                )
            }
        }
    }

    fun toggleVectorFill() {
        _uiState.update { s ->
            val vp = s.vectorPath
            if (!vp.closed || vp.nodes.size < 3) s
            else s.copy(vectorPath = vp.copy(fillEnabled = !vp.fillEnabled))
        }
    }

    fun undoVectorNode() {
        _uiState.update { s ->
            val vp = s.vectorPath
            if (vp.nodes.isEmpty()) s
            else {
                val remaining = vp.nodes.dropLast(1)
                val nextClosed = if (remaining.size < 3) false else vp.closed
                s.copy(
                    vectorPath = vp.copy(
                        nodes = remaining,
                        selectedNodeIndex = remaining.lastIndex,
                        closed = nextClosed,
                        fillEnabled = if (nextClosed) vp.fillEnabled else false
                    )
                )
            }
        }
    }

    fun clearVectorPath() {
        _uiState.update { it.copy(vectorPath = VectorPathState()) }
        showHud("Jalur kurva dibersihkan")
    }

    fun applyVectorPath() {
        val state = _uiState.value
        val doc = state.document ?: return
        val vp = state.vectorPath
        if (vp.nodes.size < 2) {
            showHud("Tambahkan minimal 2 titik kurva")
            return
        }
        val idx = resolveRetouchLayerIndex(doc, state.selectedLayerId)
        if (idx == null) {
            showHud("Pilih layer raster untuk menerapkan kurva")
            return
        }
        val target = doc.layers[idx]
        val srcBmp = target.bitmap?.takeIf { !it.isRecycled } ?: return
        val strokeWidthPx = (state.activeBrushSizePx).coerceAtLeast(1.5f)
        val strokeColor = state.activeBrushColor
        val opacity = state.activeBrushOpacity

        pushHistory(doc, "Kurva Vektor")
        viewModelScope.launch {
            val rendered = withContext(Dispatchers.Default) {
                ComicAndVectorEngine.renderVectorPathOntoBitmap(
                    source = srcBmp,
                    nodes = vp.nodes,
                    closed = vp.closed,
                    strokeWidthPx = strokeWidthPx,
                    strokeColor = strokeColor,
                    fillEnabled = vp.fillEnabled,
                    opacity = opacity,
                    alphaLock = target.alphaLock
                )
            }
            val nextLayers = doc.layers.toMutableList()
            nextLayers[idx] = target.copy(bitmap = rendered)
            val nextDoc = doc.copy(layers = nextLayers)
            syncDocInState(nextDoc, markDirty = true) { s ->
                s.copy(vectorPath = VectorPathState())
            }
            scheduleRender(nextDoc, immediate = true)
            showHud("Kurva vektor diterapkan · ${target.name}")
        }
    }

    // ── Phase 6: Brush Stabilizer persistence & updates ─────────────────────

    fun updateBrushStabilizer(transform: (BrushStabilizerConfig) -> BrushStabilizerConfig) {
        val next = transform(_uiState.value.brushStabilizer).let {
            it.copy(
                strength = it.strength.coerceIn(0f, 1f),
                lazyStringNorm = it.lazyStringNorm.coerceIn(0f, 1f),
                forceFadeLength = it.forceFadeLength.coerceIn(0.05f, 1f)
            )
        }
        _uiState.update { it.copy(brushStabilizer = next) }
        getApplication<Application>().getSharedPreferences(APP_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(PREF_STAB_STRENGTH, next.strength)
            .putFloat(PREF_STAB_LAZY, next.lazyStringNorm)
            .putBoolean(PREF_STAB_FADE_ENABLED, next.forceFadeEnabled)
            .putFloat(PREF_STAB_FADE_LEN, next.forceFadeLength)
            .apply()
    }

    // ── Phase 7: Navigator Mini-Map, Reference Window & Timelapse ───────────

    fun toggleNavigatorMiniMap(open: Boolean? = null) {
        _uiState.update { it.copy(showNavigatorMiniMap = open ?: !it.showNavigatorMiniMap) }
    }

    fun toggleReferenceWindow(open: Boolean? = null) {
        _uiState.update { it.copy(showReferenceWindow = open ?: !it.showReferenceWindow) }
    }

    fun loadReferencePhotoUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    } ?: return@runCatching null
                    val maxDim = 720
                    val longest = maxOf(raw.width, raw.height).coerceAtLeast(1)
                    if (longest <= maxDim) raw
                    else {
                        val ratio = maxDim.toFloat() / longest
                        val w = (raw.width * ratio).toInt().coerceAtLeast(1)
                        val h = (raw.height * ratio).toInt().coerceAtLeast(1)
                        Bitmap.createScaledBitmap(raw, w, h, true).also {
                            if (it !== raw) raw.recycle()
                        }
                    }
                }.getOrNull()
            }
            if (decoded != null) {
                _uiState.update { it.copy(referenceBitmap = decoded, showReferenceWindow = true) }
                showHud("Referensi dimuat")
            } else {
                showHud("Gagal memuat foto referensi")
            }
        }
    }

    fun snapshotCanvasToReference() {
        val src = _uiState.value.renderedPreview?.takeIf { !it.isRecycled }
        if (src == null) {
            showHud("Kanvas belum siap disalin ke referensi")
            return
        }
        val copy = src.copy(Bitmap.Config.ARGB_8888, false)
        _uiState.update { it.copy(referenceBitmap = copy, showReferenceWindow = true) }
        showHud("Kanvas disalin ke jendela referensi")
    }

    private fun captureTimelapseFrameIfDue(docId: String, preview: Bitmap) {
        if (preview.isRecycled || preview.width <= 0 || preview.height <= 0) return
        if (timelapseJob?.isActive == true) return
        val now = System.currentTimeMillis()
        val lastMs = lastTimelapseCaptureMs[docId] ?: 0L
        val existing = timelapseByDoc[docId]
        if (!existing.isNullOrEmpty() && (now - lastMs) < 1500L) return
        lastTimelapseCaptureMs[docId] = now
        val srcW = preview.width
        val srcH = preview.height
        timelapseJob = viewModelScope.launch {
            val thumb = withContext(Dispatchers.Default) {
                if (preview.isRecycled) return@withContext null
                val maxDim = 320
                val longest = maxOf(srcW, srcH).coerceAtLeast(1)
                val scale = (maxDim.toFloat() / longest).coerceAtMost(1f)
                val w = (srcW * scale).toInt().coerceAtLeast(1)
                val h = (srcH * scale).toInt().coerceAtLeast(1)
                runCatching {
                    Bitmap.createScaledBitmap(preview, w, h, true)
                }.getOrNull()
            } ?: return@launch
            val frames = timelapseByDoc.getOrPut(docId) { mutableListOf() }
            frames.add(thumb)
            while (frames.size > adaptiveBudget.maxTimelapseFrames) {
                frames.removeAt(0)
            }
            if (_uiState.value.activeDocId == docId) {
                _uiState.update { it.copy(timelapseFrames = frames.filter { bmp -> !bmp.isRecycled }) }
            }
        }
    }

    fun openTimelapseSheet() {
        val state = _uiState.value
        val docId = state.activeDocId
        val frames = if (docId != null) {
            val list = timelapseByDoc.getOrPut(docId) { mutableListOf() }
            if (list.isEmpty()) {
                state.renderedPreview?.takeIf { !it.isRecycled }?.let { bmp ->
                    val maxDim = 320
                    val longest = maxOf(bmp.width, bmp.height).coerceAtLeast(1)
                    val scale = (maxDim.toFloat() / longest).coerceAtMost(1f)
                    val w = (bmp.width * scale).toInt().coerceAtLeast(1)
                    val h = (bmp.height * scale).toInt().coerceAtLeast(1)
                    runCatching { Bitmap.createScaledBitmap(bmp, w, h, true) }.getOrNull()?.let { list.add(it) }
                }
            }
            list.filter { !it.isRecycled }
        } else emptyList()
        _uiState.update { it.copy(showTimelapseSheet = true, timelapseFrames = frames) }
    }

    fun dismissTimelapseSheet() {
        _uiState.update { it.copy(showTimelapseSheet = false) }
    }

    fun clearTimelapseFrames() {
        val docId = _uiState.value.activeDocId ?: return
        timelapseByDoc.remove(docId)
        lastTimelapseCaptureMs.remove(docId)
        _uiState.update { it.copy(timelapseFrames = emptyList()) }
        showHud("Frame timelapse dibersihkan")
    }

    fun exportTimelapseGifToUri(context: Context, uri: Uri, delayCs: Int) {
        viewModelScope.launch {
            val docId = _uiState.value.activeDocId
            val frames = (docId?.let { timelapseByDoc[it] } ?: emptyList())
                .filter { !it.isRecycled }
            if (frames.isEmpty()) {
                showHud("Belum ada frame timelapse untuk diekspor")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        GifEncoder.writeAnimatedGif(frames, delayCs = delayCs.coerceIn(4, 100), out = out, maxDim = 480, loop = true)
                    } ?: false
                }.getOrDefault(false)
            }
            showHud(if (ok) "Timelapse GIF tersimpan (${frames.size} frame)" else "Gagal mengekspor GIF timelapse")
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        private const val TEXT_PREFS_NAME = "kroma_text_prefs"
        private const val PREF_FONT_OPTION = "last_font_option"
        private const val PREF_CUSTOM_FONT_ID = "last_custom_font_id"
        private const val PREF_CUSTOM_FONT_NAME = "last_custom_font_name"
        private const val PREF_FONT_WEIGHT = "last_font_weight"
        private const val PREF_FONT_BOLD = "last_font_bold"
        private const val PREF_FONT_ITALIC = "last_font_italic"

        private const val APP_PREFS_NAME = "kroma_app_prefs"
        private const val PREF_WORKSPACE_COLOR = "workspace_color"
        private const val PREF_BACKDROP_MODE = "backdrop_mode"
        private const val PREF_SHOW_BORDER = "show_border"
        private const val PREF_SHOW_SHADOW = "show_shadow"
        private const val PREF_SHOW_RULER = "show_ruler"
        private const val PREF_SHOW_GRID = "show_grid"
        private const val PREF_GRID_SIZE_PX = "grid_size_px"
        private const val PREF_SNAP_TO_GRID = "snap_to_grid"
        private const val PREF_SHOW_CENTER_GUIDE = "show_center_guide"
        private const val PREF_RULER_COLOR = "ruler_color"
        private const val PREF_SYMMETRY_COLOR = "symmetry_color"
        private const val PREF_RULER_SPACING_PX = "ruler_spacing_px"
        private const val PREF_HIDDEN_TOOLS = "hidden_tools"
        private const val PREF_HIDDEN_ACTIONS = "hidden_quick_actions"
        private const val PREF_TOP_BAR_ORDER = "toolbar_top_order"
        private const val PREF_BOTTOM_BAR_ORDER = "toolbar_bottom_order"
        private const val PREF_LEFT_BAR_ORDER = "toolbar_left_order"
        private const val PREF_RIGHT_BAR_ORDER = "toolbar_right_order"
        private const val PREF_GROUP_PRIMARY_TOOLS = "group_primary_tools"
        private const val PREF_STAB_STRENGTH = "brush_stab_strength"
        private const val PREF_STAB_LAZY = "brush_stab_lazy"
        private const val PREF_STAB_FADE_ENABLED = "brush_stab_fade_enabled"
        private const val PREF_STAB_FADE_LEN = "brush_stab_fade_len"
    }
}
