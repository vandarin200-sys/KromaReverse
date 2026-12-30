package com.example.ui.components

import android.graphics.Bitmap
import android.util.LruCache
import kotlin.math.hypot
import kotlin.math.abs
import com.example.engine.retouch.FreeTransformRenderer
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import com.example.engine.shader.TextRenderer
import com.example.engine.model.LayerNode
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.fillMaxHeight
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.model.BevelDirection
import com.example.engine.model.BevelStyle
import com.example.engine.model.BlendMode
import com.example.engine.model.ContourCurve
import com.example.engine.model.GlowTechnique
import com.example.engine.model.GradientColorStop
import com.example.engine.model.GradientOverlayStyle
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.InnerGlowSource
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.LibraryFilterTab
import com.example.engine.model.LibrarySortMode
import com.example.engine.model.LibrarySourceCategory
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.StrokeFillType
import com.example.engine.model.StrokePosition
import com.example.engine.shader.LayerStyleRenderer
import com.example.ui.KromaUiState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private const val STYLE_PREVIEW_THUMB_PX = 144
private const val STYLE_PREVIEW_CACHE_BYTES = 6 * 1024 * 1024

/**
 * Bounded in-memory cache for rendered style thumbnails.
 * Never recycles evicted bitmaps because Compose may still hold a reference to an ImageBitmap
 * wrapping the same underlying Bitmap; letting GC reclaim them avoids "trying to use a recycled bitmap" crashes.
 */
private val stylePreviewCache = object : LruCache<String, Bitmap>(STYLE_PREVIEW_CACHE_BYTES) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
}

private fun stylePreviewKey(preset: ImportedLayerStyle): String =
    "${preset.id}:${preset.spec.hashCode()}"

private fun renderStylePreviewCached(preset: ImportedLayerStyle): ImageBitmap? {
    val key = stylePreviewKey(preset)
    stylePreviewCache.get(key)?.let { return it.asImageBitmap() }
    val rendered = runCatching {
        LayerStyleRenderer.renderStylePreviewBitmap(preset.spec, STYLE_PREVIEW_THUMB_PX)
    }.getOrNull() ?: return null
    stylePreviewCache.put(key, rendered)
    return rendered.asImageBitmap()
}

private val StyleSwatches = listOf(
    0xFF000000.toInt(),
    0xFFFFFFFF.toInt(),
    0xFFD99B26.toInt(),
    0xFFD45C48.toInt(),
    0xFF5888AC.toInt(),
    0xFF5C9276.toInt(),
    0xFF7B68EE.toInt(),
    0xFF282C34.toInt()
)

private val QuickBlendModes = listOf(
    BlendMode.NORMAL,
    BlendMode.MULTIPLY,
    BlendMode.SCREEN,
    BlendMode.OVERLAY,
    BlendMode.SOFT_LIGHT,
    BlendMode.HARD_LIGHT,
    BlendMode.COLOR_DODGE,
    BlendMode.COLOR_BURN,
    BlendMode.LINEAR_DODGE,
    BlendMode.DARKEN,
    BlendMode.LIGHTEN,
    BlendMode.COLOR
)

/**
 * Photoshop-style Layer Styles Studio Panel:
 * - Full screen: live preview (top left), three actions (top right), style list (bottom)
 * - Style Library with Search, Filter, Sort, real live "fx" thumbnails, Import/Export .asl
 * - Blending Options (General Blend, Advanced Opacity, Blend If This/Underlying sliders)
 * - ALL 10 Effects (Drop Shadow, Inner Shadow, Outer Glow, Inner Glow, Bevel & Emboss + Contour/Texture,
 *   Satin, Color Overlay, Gradient Overlay w/ multi-stop editor, Pattern Overlay w/ import, Stroke w/ Color/Gradient/Pattern)
 * - Reset All, Rasterize Layer Style, Save Preset
 */
@Composable
fun LayerStylesStudioPanel(
    state: KromaUiState,
    onStyleChange: (Boolean, (LayerStyleSpec) -> LayerStyleSpec) -> Unit,
    onApplyImportedStyle: (ImportedLayerStyle) -> Unit,
    onSavePreset: (String) -> Unit,
    onDuplicatePreset: (String) -> Unit,
    onRenamePreset: (String, String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onResetAll: () -> Unit,
    onRasterize: () -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterChange: (LibraryFilterTab) -> Unit,
    onSortChange: (LibrarySortMode) -> Unit,
    onImportAsl: () -> Unit,
    onExportAsl: (String?) -> Unit,
    onImportPattern: () -> Unit,
    onSavePaletteColor: (Int) -> Unit = {},
    onBeginStyleColorEdit: () -> Unit = {},
    onCommitStyleColorEdit: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val doc = state.document
    val layer = doc?.layers?.firstOrNull { it.id == state.selectedLayerId } ?: doc?.layers?.lastOrNull()
    val spec = layer?.style ?: LayerStyleSpec()

    var colorEdit by remember { mutableStateOf<StyleColorEdit?>(null) }
    var colorEditChanged by remember { mutableStateOf(false) }
    fun openColorEdit(key: String, stopIndex: Int? = null) {
        colorEditChanged = false
        colorEdit = StyleColorEdit(key, stopIndex, currentStyleColor(spec, key, stopIndex))
        onBeginStyleColorEdit()
    }
    fun closeColorEdit() {
        if (colorEditChanged) onCommitStyleColorEdit()
        colorEdit = null
        colorEditChanged = false
    }

    var editingEffects by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var expandedSection by remember { mutableStateOf<String?>("drsh") }
    var saveDialogOpen by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ImportedLayerStyle?>(null) }

    val filteredStyles = remember(state.importedStyles, state.styleSearchQuery, state.styleFilterTab, state.styleSortMode) {
        val q = state.styleSearchQuery.trim().lowercase()
        val matched = state.importedStyles.filter { st ->
            val okFilter = when (state.styleFilterTab) {
                LibraryFilterTab.ALL -> true
                LibraryFilterTab.BUILT_IN -> st.category == LibrarySourceCategory.BUILT_IN
                LibraryFilterTab.USER -> st.category == LibrarySourceCategory.USER
                LibraryFilterTab.IMPORTED -> st.category == LibrarySourceCategory.IMPORTED
                LibraryFilterTab.FAVORITES -> st.favorite
                LibraryFilterTab.RECENT -> st.lastUsedAtMs > 0L
            }
            val okQuery = q.isEmpty() || st.name.lowercase().contains(q)
            okFilter && okQuery
        }
        when (state.styleSortMode) {
            LibrarySortMode.NAME -> matched.sortedBy { it.name.lowercase() }
            LibrarySortMode.NEWEST -> matched.sortedByDescending { maxOf(it.lastUsedAtMs, it.createdAtMs) }
            LibrarySortMode.EFFECT_COUNT -> matched.sortedByDescending { it.spec.activeCount() }
        }
    }

    Dialog(
        onDismissRequest = {
            when {
                colorEdit != null -> closeColorEdit()
                editingEffects -> editingEffects = false
                else -> onClose()
            }
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(StudioBackdrop)
                .padding(12.dp)
                .testTag("style_studio_screen"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("style_close_btn")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Tutup", tint = InkPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Style · ${layer?.name ?: "Layer"}",
                        style = MaterialTheme.typography.titleSmall,
                        color = InkPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append("${spec.activeCount()} efek aktif")
                            layer?.appliedStyleName?.takeIf { it.isNotBlank() }?.let { append(" · $it") }
                        },
                        style = NumericReadoutStyle.copy(fontSize = 10.sp),
                        color = InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("style_more_btn")) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Lainnya", tint = InkPrimary)
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Impor .asl") }, onClick = { menuOpen = false; onImportAsl() })
                        DropdownMenuItem(text = { Text("Ekspor .asl") }, onClick = { menuOpen = false; onExportAsl(null) })
                        DropdownMenuItem(text = { Text("Reset style layer") }, onClick = { menuOpen = false; onResetAll() })
                    }
                }
            }

            // Preview on the left, three actions on the right
            Row(
                modifier = Modifier.fillMaxWidth().height(190.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StyleLivePreview(
                    layer = layer,
                    docWidth = doc?.width ?: 0,
                    docHeight = doc?.height ?: 0,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                Column(
                    modifier = Modifier.width(112.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StyleActionButton(if (editingEffects) "Daftar Style" else "Atur Efek", "style_edit_effects_btn", Modifier.height(40.dp)) {
                        editingEffects = !editingEffects
                    }
                    StyleActionButton("Simpan Style", "style_save_btn", Modifier.height(40.dp)) { saveDialogOpen = true }
                    StyleActionButton("Rasterize", "style_rasterize_btn", Modifier.height(40.dp), onRasterize)
                    StyleActionButton("Impor .asl", "style_import_asl_btn", Modifier.height(40.dp), onImportAsl)
                }
            }

            // Bottom: every style, or the effect controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioCard)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (editingEffects) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Blending Options + Blend If
                        EffectSectionCard(
                            title = "Blending Options & Blend If",
                            enabled = spec.hasBlendIfActive() || spec.generalBlendMode != BlendMode.NORMAL || spec.advancedBlendOpacity < 0.99f,
                            expanded = expandedSection == "blend",
                            onToggleExpand = { expandedSection = if (expandedSection == "blend") null else "blend" },
                            onToggleEnable = { on -> if (!on) onStyleChange(true) { it.copy(blendIfThisBlack = 0f, blendIfThisWhite = 1f, blendIfUnderBlack = 0f, blendIfUnderWhite = 1f, advancedBlendOpacity = 1f, generalBlendMode = BlendMode.NORMAL) } },
                            onReset = { onStyleChange(true) { it.copy(blendIfThisBlack = 0f, blendIfThisWhite = 1f, blendIfUnderBlack = 0f, blendIfUnderWhite = 1f, advancedBlendOpacity = 1f, generalBlendMode = BlendMode.NORMAL) } }
                        ) {
                            BlendModePickerRow("General Blend", spec.generalBlendMode) { m -> onStyleChange(true) { it.copy(generalBlendMode = m) } }
                            StyleSlider("Adv Opacity", spec.advancedBlendOpacity, 0f..1f, "${(spec.advancedBlendOpacity * 100).roundToInt()}%") { v ->
                                onStyleChange(false) { it.copy(advancedBlendOpacity = v) }
                            }
                            Text("Blend If — This Layer", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                            StyleSlider("Shadow", spec.blendIfThisBlack, 0f..1f, "${(spec.blendIfThisBlack * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfThisBlack = v) } }
                            StyleSlider("Highlight", spec.blendIfThisWhite, 0f..1f, "${(spec.blendIfThisWhite * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfThisWhite = v) } }
                            Text("Blend If — Underlying", style = MaterialTheme.typography.labelSmall, color = InkSecondary)
                            StyleSlider("Shadow", spec.blendIfUnderBlack, 0f..1f, "${(spec.blendIfUnderBlack * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfUnderBlack = v) } }
                            StyleSlider("Highlight", spec.blendIfUnderWhite, 0f..1f, "${(spec.blendIfUnderWhite * 255).roundToInt()}") { v -> onStyleChange(false) { it.copy(blendIfUnderWhite = v) } }
                            StyleSlider("Feather", spec.blendIfFeather, 0f..0.3f, "${(spec.blendIfFeather * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(blendIfFeather = v) } }
                        }

                        // 1. Drop Shadow
                        EffectSectionCard(
                            title = "Drop Shadow",
                            enabled = spec.dropShadowEnabled,
                            expanded = expandedSection == "drsh",
                            onToggleExpand = { expandedSection = if (expandedSection == "drsh") null else "drsh" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(dropShadowEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(dropShadowColor = 0xFF000000.toInt(), dropShadowOpacity = 0.55f, dropShadowBlend = BlendMode.MULTIPLY, dropShadowAngleDeg = 135f, dropShadowDistancePx = 12f, dropShadowSpread = 0f, dropShadowBlurPx = 18f, dropShadowContour = ContourCurve.LINEAR, dropShadowNoise = 0f) } }
                        ) {
                            BlendModePickerRow("Blend", spec.dropShadowBlend) { m -> onStyleChange(true) { it.copy(dropShadowBlend = m) } }
                            StyleColorField("Warna", spec.dropShadowColor) { openColorEdit("dropShadow") }
                            StyleSlider("Opacity", spec.dropShadowOpacity, 0f..1f, "${(spec.dropShadowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(dropShadowOpacity = v) } }
                            StyleSlider("Angle", spec.dropShadowAngleDeg, -180f..180f, "${spec.dropShadowAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(dropShadowAngleDeg = v) } }
                            StyleSwitchRow("Use Global Light", spec.dropShadowUseGlobalLight) { on -> onStyleChange(true) { it.copy(dropShadowUseGlobalLight = on) } }
                            StyleSlider("Distance", spec.dropShadowDistancePx, 0f..80f, "${spec.dropShadowDistancePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(dropShadowDistancePx = v) } }
                            StyleSlider("Spread", spec.dropShadowSpread, 0f..1f, "${(spec.dropShadowSpread * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(dropShadowSpread = v) } }
                            StyleSlider("Size", spec.dropShadowBlurPx, 0f..80f, "${spec.dropShadowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(dropShadowBlurPx = v) } }
                            ContourPickerRow(spec.dropShadowContour) { c -> onStyleChange(true) { it.copy(dropShadowContour = c) } }
                            StyleSlider("Noise", spec.dropShadowNoise, 0f..1f, "${(spec.dropShadowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(dropShadowNoise = v) } }
                            StyleSwitchRow("Layer Knocks Out", spec.dropShadowKnockOut) { on -> onStyleChange(true) { it.copy(dropShadowKnockOut = on) } }
                        }

                        // 2. Inner Shadow
                        EffectSectionCard(
                            title = "Inner Shadow",
                            enabled = spec.innerShadowEnabled,
                            expanded = expandedSection == "irsh",
                            onToggleExpand = { expandedSection = if (expandedSection == "irsh") null else "irsh" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(innerShadowEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(innerShadowColor = 0xFF000000.toInt(), innerShadowOpacity = 0.35f, innerShadowAngleDeg = 135f, innerShadowDistancePx = 6f, innerShadowChoke = 0f, innerShadowBlurPx = 10f, innerShadowNoise = 0f) } }
                        ) {
                            BlendModePickerRow("Blend", spec.innerShadowBlend) { m -> onStyleChange(true) { it.copy(innerShadowBlend = m) } }
                            StyleColorField("Warna", spec.innerShadowColor) { openColorEdit("innerShadow") }
                            StyleSlider("Opacity", spec.innerShadowOpacity, 0f..1f, "${(spec.innerShadowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerShadowOpacity = v) } }
                            StyleSlider("Angle", spec.innerShadowAngleDeg, -180f..180f, "${spec.innerShadowAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(innerShadowAngleDeg = v) } }
                            StyleSwitchRow("Use Global Light", spec.innerShadowUseGlobalLight) { on -> onStyleChange(true) { it.copy(innerShadowUseGlobalLight = on) } }
                            StyleSlider("Distance", spec.innerShadowDistancePx, 0f..60f, "${spec.innerShadowDistancePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(innerShadowDistancePx = v) } }
                            StyleSlider("Choke", spec.innerShadowChoke, 0f..1f, "${(spec.innerShadowChoke * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerShadowChoke = v) } }
                            StyleSlider("Size", spec.innerShadowBlurPx, 0f..60f, "${spec.innerShadowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(innerShadowBlurPx = v) } }
                            ContourPickerRow(spec.innerShadowContour) { c -> onStyleChange(true) { it.copy(innerShadowContour = c) } }
                            StyleSlider("Noise", spec.innerShadowNoise, 0f..1f, "${(spec.innerShadowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerShadowNoise = v) } }
                        }

                        // 3. Outer Glow
                        EffectSectionCard(
                            title = "Outer Glow",
                            enabled = spec.outerGlowEnabled,
                            expanded = expandedSection == "orgl",
                            onToggleExpand = { expandedSection = if (expandedSection == "orgl") null else "orgl" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(outerGlowEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(outerGlowColor = 0xFFD99B26.toInt(), outerGlowOpacity = 0.45f, outerGlowSpread = 0f, outerGlowBlurPx = 20f, outerGlowRange = 0.5f, outerGlowNoise = 0f, outerGlowJitter = 0f) } }
                        ) {
                            BlendModePickerRow("Blend", spec.outerGlowBlend) { m -> onStyleChange(true) { it.copy(outerGlowBlend = m) } }
                            StyleSwitchRow("Gunakan Gradien", spec.outerGlowUseGradient) { on -> onStyleChange(true) { it.copy(outerGlowUseGradient = on) } }
                            StyleColorField("Warna", spec.outerGlowColor) { openColorEdit("outerGlow") }
                            EnumPillRow("Teknik", GlowTechnique.entries, spec.outerGlowTechnique, { it.label }) { t -> onStyleChange(true) { it.copy(outerGlowTechnique = t) } }
                            StyleSlider("Opacity", spec.outerGlowOpacity, 0f..1f, "${(spec.outerGlowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowOpacity = v) } }
                            StyleSlider("Spread", spec.outerGlowSpread, 0f..1f, "${(spec.outerGlowSpread * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowSpread = v) } }
                            StyleSlider("Size", spec.outerGlowBlurPx, 0f..80f, "${spec.outerGlowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(outerGlowBlurPx = v) } }
                            StyleSlider("Range", spec.outerGlowRange, 0.05f..1f, "${(spec.outerGlowRange * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowRange = v) } }
                            ContourPickerRow(spec.outerGlowContour) { c -> onStyleChange(true) { it.copy(outerGlowContour = c) } }
                            StyleSlider("Noise", spec.outerGlowNoise, 0f..1f, "${(spec.outerGlowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowNoise = v) } }
                            StyleSlider("Jitter", spec.outerGlowJitter, 0f..1f, "${(spec.outerGlowJitter * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(outerGlowJitter = v) } }
                        }

                        // 4. Inner Glow
                        EffectSectionCard(
                            title = "Inner Glow",
                            enabled = spec.innerGlowEnabled,
                            expanded = expandedSection == "irgl",
                            onToggleExpand = { expandedSection = if (expandedSection == "irgl") null else "irgl" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(innerGlowEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(innerGlowColor = 0xFFFFFFFF.toInt(), innerGlowOpacity = 0.35f, innerGlowChoke = 0f, innerGlowBlurPx = 12f, innerGlowRange = 0.5f) } }
                        ) {
                            BlendModePickerRow("Blend", spec.innerGlowBlend) { m -> onStyleChange(true) { it.copy(innerGlowBlend = m) } }
                            StyleSwitchRow("Gunakan Gradien", spec.innerGlowUseGradient) { on -> onStyleChange(true) { it.copy(innerGlowUseGradient = on) } }
                            StyleColorField("Warna", spec.innerGlowColor) { openColorEdit("innerGlow") }
                            EnumPillRow("Source", InnerGlowSource.entries, spec.innerGlowSource, { it.label }) { src -> onStyleChange(true) { it.copy(innerGlowSource = src) } }
                            EnumPillRow("Teknik", GlowTechnique.entries, spec.innerGlowTechnique, { it.label }) { t -> onStyleChange(true) { it.copy(innerGlowTechnique = t) } }
                            StyleSlider("Opacity", spec.innerGlowOpacity, 0f..1f, "${(spec.innerGlowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowOpacity = v) } }
                            StyleSlider("Choke", spec.innerGlowChoke, 0f..1f, "${(spec.innerGlowChoke * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowChoke = v) } }
                            StyleSlider("Size", spec.innerGlowBlurPx, 0f..60f, "${spec.innerGlowBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(innerGlowBlurPx = v) } }
                            StyleSlider("Range", spec.innerGlowRange, 0.05f..1f, "${(spec.innerGlowRange * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowRange = v) } }
                            ContourPickerRow(spec.innerGlowContour) { c -> onStyleChange(true) { it.copy(innerGlowContour = c) } }
                            StyleSlider("Noise", spec.innerGlowNoise, 0f..1f, "${(spec.innerGlowNoise * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(innerGlowNoise = v) } }
                        }

                        // 5. Bevel & Emboss + Contour / Texture
                        EffectSectionCard(
                            title = "Bevel & Emboss",
                            enabled = spec.bevelEmbossDeclared,
                            expanded = expandedSection == "ebbl",
                            onToggleExpand = { expandedSection = if (expandedSection == "ebbl") null else "ebbl" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(bevelEmbossDeclared = on) } },
                            onReset = { onStyleChange(true) { it.copy(bevelStyle = BevelStyle.INNER_BEVEL, bevelDepth = 0.5f, bevelSizePx = 6f, bevelSoftenPx = 1f, bevelAngleDeg = 120f, bevelAltitudeDeg = 30f, bevelContourEnabled = false, bevelTextureEnabled = false) } }
                        ) {
                            EnumPillRow("Style", BevelStyle.entries, spec.bevelStyle, { it.label }) { st -> onStyleChange(true) { it.copy(bevelStyle = st) } }
                            EnumPillRow("Teknik", GlowTechnique.entries, spec.bevelTechnique, { it.label }) { t -> onStyleChange(true) { it.copy(bevelTechnique = t) } }
                            EnumPillRow("Arah", BevelDirection.entries, spec.bevelDirection, { it.label }) { d -> onStyleChange(true) { it.copy(bevelDirection = d) } }
                            StyleSlider("Depth", spec.bevelDepth, 0f..2f, "${(spec.bevelDepth * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelDepth = v) } }
                            StyleSlider("Size", spec.bevelSizePx, 0f..40f, "${spec.bevelSizePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(bevelSizePx = v) } }
                            StyleSlider("Soften", spec.bevelSoftenPx, 0f..16f, "${spec.bevelSoftenPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(bevelSoftenPx = v) } }
                            StyleSlider("Angle", spec.bevelAngleDeg, -180f..180f, "${spec.bevelAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(bevelAngleDeg = v) } }
                            StyleSlider("Altitude", spec.bevelAltitudeDeg, 0f..90f, "${spec.bevelAltitudeDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(bevelAltitudeDeg = v) } }
                            StyleSwitchRow("Use Global Light", spec.bevelUseGlobalLight) { on -> onStyleChange(true) { it.copy(bevelUseGlobalLight = on) } }
                            ContourPickerRow(spec.bevelGlossContour) { c -> onStyleChange(true) { it.copy(bevelGlossContour = c) } }
                            StyleSlider("Highlight Op", spec.bevelHighlightOpacity, 0f..1f, "${(spec.bevelHighlightOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelHighlightOpacity = v) } }
                            StyleColorField("Warna", spec.bevelHighlightColor) { openColorEdit("bevelHighlight") }
                            StyleSlider("Shadow Op", spec.bevelShadowOpacity, 0f..1f, "${(spec.bevelShadowOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelShadowOpacity = v) } }
                            StyleColorField("Warna", spec.bevelShadowColor) { openColorEdit("bevelShadow") }
                            StyleSwitchRow("Contour", spec.bevelContourEnabled) { on -> onStyleChange(true) { it.copy(bevelContourEnabled = on) } }
                            StyleSwitchRow("Texture", spec.bevelTextureEnabled) { on -> onStyleChange(true) { it.copy(bevelTextureEnabled = on) } }
                            if (spec.bevelTextureEnabled) {
                                EnumPillRow("Pola", PatternStyleKind.entries, spec.bevelTextureKind, { it.label }) { k -> onStyleChange(true) { it.copy(bevelTextureKind = k) } }
                                StyleSlider("Tex Depth", spec.bevelTextureDepth, 0f..1f, "${(spec.bevelTextureDepth * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(bevelTextureDepth = v) } }
                            }
                        }

                        // 6. Satin
                        EffectSectionCard(
                            title = "Satin",
                            enabled = spec.satinEnabled,
                            expanded = expandedSection == "satin",
                            onToggleExpand = { expandedSection = if (expandedSection == "satin") null else "satin" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(satinEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(satinColor = 0xFF000000.toInt(), satinOpacity = 0.35f, satinAngleDeg = 19f, satinDistancePx = 11f, satinBlurPx = 14f, satinInvert = true) } }
                        ) {
                            BlendModePickerRow("Blend", spec.satinBlend) { m -> onStyleChange(true) { it.copy(satinBlend = m) } }
                            StyleColorField("Warna", spec.satinColor) { openColorEdit("satin") }
                            StyleSlider("Opacity", spec.satinOpacity, 0f..1f, "${(spec.satinOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(satinOpacity = v) } }
                            StyleSlider("Angle", spec.satinAngleDeg, -180f..180f, "${spec.satinAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(satinAngleDeg = v) } }
                            StyleSlider("Distance", spec.satinDistancePx, 0f..60f, "${spec.satinDistancePx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(satinDistancePx = v) } }
                            StyleSlider("Size", spec.satinBlurPx, 0f..60f, "${spec.satinBlurPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(satinBlurPx = v) } }
                            ContourPickerRow(spec.satinContour) { c -> onStyleChange(true) { it.copy(satinContour = c) } }
                            StyleSwitchRow("Invert", spec.satinInvert) { on -> onStyleChange(true) { it.copy(satinInvert = on) } }
                        }

                        // 7. Color Overlay
                        EffectSectionCard(
                            title = "Color Overlay",
                            enabled = spec.colorOverlayEnabled,
                            expanded = expandedSection == "sofi",
                            onToggleExpand = { expandedSection = if (expandedSection == "sofi") null else "sofi" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(colorOverlayEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(colorOverlayColor = 0xFFD99B26.toInt(), colorOverlayOpacity = 1.0f, colorOverlayBlend = BlendMode.NORMAL) } }
                        ) {
                            BlendModePickerRow("Blend", spec.colorOverlayBlend) { m -> onStyleChange(true) { it.copy(colorOverlayBlend = m) } }
                            StyleColorField("Warna", spec.colorOverlayColor) { openColorEdit("colorOverlay") }
                            StyleSlider("Opacity", spec.colorOverlayOpacity, 0f..1f, "${(spec.colorOverlayOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(colorOverlayOpacity = v) } }
                        }

                        // 8. Gradient Overlay (Multi-stop editor + Reverse + Style + Scale)
                        EffectSectionCard(
                            title = "Gradient Overlay",
                            enabled = spec.gradientOverlayEnabled,
                            expanded = expandedSection == "grfl",
                            onToggleExpand = { expandedSection = if (expandedSection == "grfl") null else "grfl" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(gradientOverlayEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(gradientOverlayOpacity = 0.45f, gradientOverlayAngleDeg = 90f, gradientOverlayScale = 1f, gradientOverlayReverse = false, gradientOverlayStyle = GradientOverlayStyle.LINEAR) } }
                        ) {
                            BlendModePickerRow("Blend", spec.gradientOverlayBlend) { m -> onStyleChange(true) { it.copy(gradientOverlayBlend = m) } }
                            StyleSlider("Opacity", spec.gradientOverlayOpacity, 0f..1f, "${(spec.gradientOverlayOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(gradientOverlayOpacity = v) } }
                            EnumPillRow("Style", GradientOverlayStyle.entries, spec.gradientOverlayStyle, { it.label }) { gs -> onStyleChange(true) { it.copy(gradientOverlayStyle = gs) } }
                            StyleSlider("Angle", spec.gradientOverlayAngleDeg, -180f..180f, "${spec.gradientOverlayAngleDeg.roundToInt()}°") { v -> onStyleChange(false) { it.copy(gradientOverlayAngleDeg = v) } }
                            StyleSlider("Scale", spec.gradientOverlayScale, 0.2f..2.5f, "${(spec.gradientOverlayScale * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(gradientOverlayScale = v) } }
                            StyleSwitchRow("Reverse", spec.gradientOverlayReverse) { on -> onStyleChange(true) { it.copy(gradientOverlayReverse = on) } }
                            StyleSwitchRow("Dither", spec.gradientOverlayDither) { on -> onStyleChange(true) { it.copy(gradientOverlayDither = on) } }
                            GradientStopsEditor(
                                stops = spec.gradientOverlayColorStops,
                                onStopsChange = { nextStops ->
                                    onStyleChange(true) {
                                        it.copy(
                                            gradientOverlayColorStops = nextStops,
                                            gradientOverlayColors = nextStops.map { st -> st.color }.toIntArray()
                                        )
                                    }
                                },
                                onOpenColorPicker = { idx -> openColorEdit("gradientStop", idx) }
                            )
                        }

                        // 9. Pattern Overlay
                        EffectSectionCard(
                            title = "Pattern Overlay",
                            enabled = spec.patternOverlayEnabled,
                            expanded = expandedSection == "pat",
                            onToggleExpand = { expandedSection = if (expandedSection == "pat") null else "pat" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(patternOverlayEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(patternOverlayOpacity = 0.45f, patternOverlayScale = 1f, patternOverlayBlend = BlendMode.NORMAL, patternOverlayKind = PatternStyleKind.HALFTONE) } }
                        ) {
                            BlendModePickerRow("Blend", spec.patternOverlayBlend) { m -> onStyleChange(true) { it.copy(patternOverlayBlend = m) } }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                state.stylePatterns.forEach { pat ->
                                    StudioPillButton(
                                        text = pat.name,
                                        selected = spec.patternOverlayId == pat.id,
                                        onClick = { onStyleChange(true) { it.copy(patternOverlayId = pat.id, patternOverlayKind = pat.kind) } },
                                        tag = "pat_pick_${pat.id}"
                                    )
                                }
                                StudioPillButton(text = "+ Impor Pola", selected = false, onClick = onImportPattern, tag = "style_import_pattern_btn")
                            }
                            StyleSlider("Opacity", spec.patternOverlayOpacity, 0f..1f, "${(spec.patternOverlayOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(patternOverlayOpacity = v) } }
                            StyleSlider("Scale", spec.patternOverlayScale, 0.2f..3f, "${(spec.patternOverlayScale * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(patternOverlayScale = v) } }
                            StyleSwitchRow("Link with Layer", spec.patternOverlayLinkWithLayer) { on -> onStyleChange(true) { it.copy(patternOverlayLinkWithLayer = on) } }
                        }

                        // 10. Stroke
                        EffectSectionCard(
                            title = "Stroke",
                            enabled = spec.strokeEnabled,
                            expanded = expandedSection == "frfx",
                            onToggleExpand = { expandedSection = if (expandedSection == "frfx") null else "frfx" },
                            onToggleEnable = { on -> onStyleChange(true) { it.copy(strokeEnabled = on) } },
                            onReset = { onStyleChange(true) { it.copy(strokeWidthPx = 3f, strokeOpacity = 0.85f, strokePosition = StrokePosition.OUTSIDE, strokeFillType = StrokeFillType.COLOR, strokeColor = 0xFFE8E8E6.toInt()) } }
                        ) {
                            StyleSlider("Size", spec.strokeWidthPx, 1f..40f, "${spec.strokeWidthPx.roundToInt()} px") { v -> onStyleChange(false) { it.copy(strokeWidthPx = v) } }
                            EnumPillRow("Position", StrokePosition.entries, spec.strokePosition, { it.label }) { p -> onStyleChange(true) { it.copy(strokePosition = p) } }
                            BlendModePickerRow("Blend", spec.strokeBlend) { m -> onStyleChange(true) { it.copy(strokeBlend = m) } }
                            StyleSlider("Opacity", spec.strokeOpacity, 0f..1f, "${(spec.strokeOpacity * 100).roundToInt()}%") { v -> onStyleChange(false) { it.copy(strokeOpacity = v) } }
                            EnumPillRow("Fill Type", StrokeFillType.entries, spec.strokeFillType, { it.label }) { ft -> onStyleChange(true) { it.copy(strokeFillType = ft) } }
                            when (spec.strokeFillType) {
                                StrokeFillType.COLOR -> StyleColorField("Warna", spec.strokeColor) { openColorEdit("strokeSolid") }
                                StrokeFillType.GRADIENT -> {
                                    StyleColorField("Warna Awal", spec.strokeGradientColors.firstOrNull() ?: 0xFFFFFFFF.toInt()) { openColorEdit("strokeGradientStart") }
                                    StyleColorField("Warna Akhir", spec.strokeGradientColors.lastOrNull() ?: 0xFFD99B26.toInt()) { openColorEdit("strokeGradientEnd") }
                                }
                                StrokeFillType.PATTERN -> EnumPillRow("Pola", PatternStyleKind.entries, spec.strokePatternKind, { it.label }) { pk ->
                                    onStyleChange(true) { it.copy(strokePatternKind = pk) }
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = state.styleSearchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        placeholder = { Text("Cari style (${state.importedStyles.size})...", fontSize = 12.sp, color = InkMuted) },
                        textStyle = MaterialTheme.typography.bodySmall.copy(color = InkPrimary),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentIvory,
                            unfocusedBorderColor = StudioDivider,
                            focusedContainerColor = StudioBackdrop,
                            unfocusedContainerColor = StudioBackdrop
                        ),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).testTag("style_search_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        LibraryFilterTab.entries.forEach { tab ->
                            StudioPillButton(
                                text = tab.label,
                                selected = state.styleFilterTab == tab,
                                onClick = { onFilterChange(tab) },
                                tag = "style_filter_${tab.name.lowercase()}"
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Urut:", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                        LibrarySortMode.entries.forEach { sm ->
                            StudioPillButton(
                                text = sm.label,
                                selected = state.styleSortMode == sm,
                                onClick = { onSortChange(sm) },
                                tag = "style_sort_${sm.name.lowercase()}"
                            )
                        }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(6),
                        modifier = Modifier.fillMaxWidth().weight(1f).testTag("style_preset_grid"),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(
                            items = filteredStyles,
                            key = { index, preset -> "${preset.id}:$index" },
                            contentType = { _, _ -> "style_preset" }
                        ) { _, preset ->
                            StylePresetTile(
                                preset = preset,
                                isActive = preset.id == layer?.appliedStyleId,
                                onApply = { onApplyImportedStyle(preset) },
                                onToggleFavorite = { onToggleFavorite(preset.id) },
                                onRename = { renameTarget = preset },
                                onDuplicate = { onDuplicatePreset(preset.id) },
                                onDelete = { onDeletePreset(preset.id) },
                                onExportSingle = { onExportAsl(preset.id) }
                            )
                        }
                    }
                    if (filteredStyles.isEmpty()) {
                        Text("Tidak ada style yang cocok.", style = MaterialTheme.typography.labelSmall, color = InkMuted)
                    }
                }
            }
        }

        colorEdit?.let { edit ->
            val liveColor = currentStyleColor(spec, edit.key, edit.stopIndex)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.52f))
                    .clickable(
                        indication = null,
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        onClick = { closeColorEdit() }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .widthIn(max = 420.dp)
                        .padding(horizontal = 6.dp)
                        .clickable(
                            indication = null,
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            onClick = {}
                        )
                ) {
                    ColorPickerPanel(
                        selectedColor = liveColor,
                        previousColor = edit.initial,
                        opacity = 1f,
                        savedPaletteColors = state.savedPaletteColors,
                        recentColors = state.recentBrushColors,
                        onColorChange = { c ->
                            colorEditChanged = true
                            onStyleChange(false) { applyStyleColor(it, edit.key, edit.stopIndex, c) }
                        },
                        onOpacityChange = {},
                        onSaveCurrentColor = onSavePaletteColor,
                        onDismiss = { closeColorEdit() },
                        showOpacity = false
                    )
                }
            }
        }
        }
    }

    if (saveDialogOpen) {
        var name by remember { mutableStateOf("Style Baru") }
        AlertDialog(
            onDismissRequest = { saveDialogOpen = false },
            containerColor = StudioSheet,
            title = { Text("Simpan Preset Style", color = InkPrimary) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Style", color = InkSecondary) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                )
            },
            confirmButton = {
                TextButton(onClick = { onSavePreset(name); saveDialogOpen = false }) { Text("Simpan", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { saveDialogOpen = false }) { Text("Batal", color = InkSecondary) }
            }
        )
    }

    renameTarget?.let { target ->
        var nextName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = StudioSheet,
            title = { Text("Ganti Nama Style", color = InkPrimary) },
            text = {
                OutlinedTextField(
                    value = nextName,
                    onValueChange = { nextName = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AccentIvory, unfocusedBorderColor = StudioDivider)
                )
            },
            confirmButton = {
                TextButton(onClick = { onRenamePreset(target.id, nextName); renameTarget = null }) { Text("Simpan", color = AccentIvory) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Batal", color = InkSecondary) }
            }
        )
    }
}

@Composable
private fun StyleActionButton(text: String, tag: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioCardElevated)
            .border(1.dp, StudioDivider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = InkPrimary)
    }
}

/** The selected layer with its current style, cropped to the visible pixels. */
@Composable
private fun StyleLivePreview(layer: LayerNode?, docWidth: Int, docHeight: Int, modifier: Modifier) {
    val image by produceState<ImageBitmap?>(
        initialValue = null,
        layer?.textState, layer?.bitmap, layer?.style, layer?.effectsVisible
    ) {
        value = withContext(Dispatchers.Default) {
            runCatching { renderLayerStylePreview(layer, docWidth, docHeight) }.getOrNull()?.asImageBitmap()
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF6B6F78))
            .padding(10.dp)
            .testTag("style_live_preview"),
        contentAlignment = Alignment.Center
    ) {
        val shown = image
        if (shown != null) {
            Image(bitmap = shown, contentDescription = "Pratinjau style", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        } else {
            Text("Pratinjau tidak tersedia", style = MaterialTheme.typography.labelSmall, color = InkPrimary)
        }
    }
}

private const val STYLE_LIVE_PREVIEW_PX = 960
private const val STYLE_LIVE_PREVIEW_MAX_PX = 2048
private const val STYLE_LIVE_PREVIEW_PAD_PX = 96

private fun renderLayerStylePreview(layer: LayerNode?, docWidth: Int, docHeight: Int): Bitmap? {
    if (layer == null || docWidth <= 0 || docHeight <= 0) return null
    val text = layer.textState
    val source = layer.bitmap?.takeIf { !it.isRecycled }
    val base: Bitmap
    val scale: Float
    if (text != null) {
        // Teks dirender ulang sebesar pratinjau, bukan diperkecil bersama seluruh halaman.
        val box = TextRenderer.measure(text, docWidth.toFloat(), fallbackPlaceholder = "")
        val extent = hypot(box.widthPx * abs(text.scaleX), box.heightPx * abs(text.scaleY)).coerceAtLeast(1f)
        scale = minOf(STYLE_LIVE_PREVIEW_PX / extent, STYLE_LIVE_PREVIEW_MAX_PX.toFloat() / docWidth)
        val width = (docWidth * scale).toInt().coerceAtLeast(1)
        val height = (extent * scale + STYLE_LIVE_PREVIEW_PAD_PX * 2)
            .toInt().coerceIn(1, STYLE_LIVE_PREVIEW_MAX_PX)
        base = TextRenderer.renderLayerBitmap(width, height, text.copy(centerNormX = 0.5f, centerNormY = 0.5f))
    } else {
        if (source == null) return null
        val bounds = FreeTransformRenderer.contentBounds(source) ?: return null
        val content = Bitmap.createBitmap(source, bounds.left, bounds.top, bounds.width(), bounds.height())
        scale = minOf(1f, STYLE_LIVE_PREVIEW_PX.toFloat() / maxOf(bounds.width(), bounds.height()))
        val width = (bounds.width() * scale).toInt().coerceAtLeast(1)
        val height = (bounds.height() * scale).toInt().coerceAtLeast(1)
        base = Bitmap.createBitmap(
            width + STYLE_LIVE_PREVIEW_PAD_PX * 2,
            height + STYLE_LIVE_PREVIEW_PAD_PX * 2,
            Bitmap.Config.ARGB_8888
        )
        Canvas(base).drawBitmap(
            Bitmap.createScaledBitmap(content, width, height, true),
            STYLE_LIVE_PREVIEW_PAD_PX.toFloat(), STYLE_LIVE_PREVIEW_PAD_PX.toFloat(), null
        )
    }
    val w = base.width
    val h = base.height
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val style = layer.style
    if (layer.effectsVisible && style.hasAnyActive()) {
        LayerStyleRenderer.renderUnderEffects(base, style, scale)?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        canvas.drawBitmap(LayerStyleRenderer.renderOverlayEffects(base, style, scale) ?: base, 0f, 0f, null)
    } else {
        canvas.drawBitmap(base, 0f, 0f, null)
    }

    val pixels = IntArray(w * h)
    out.getPixels(pixels, 0, w, 0, 0, w, h)
    var left = w
    var top = h
    var right = -1
    var bottom = -1
    for (y in 0 until h) {
        for (x in 0 until w) {
            if (pixels[y * w + x] ushr 24 > 8) {
                left = minOf(left, x)
                top = minOf(top, y)
                right = maxOf(right, x)
                bottom = maxOf(bottom, y)
            }
        }
    }
    if (right < left) return null
    return Bitmap.createBitmap(out, left, top, right - left + 1, bottom - top + 1)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StylePresetTile(
    preset: ImportedLayerStyle,
    isActive: Boolean,
    onApply: () -> Unit,
    onToggleFavorite: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
    onExportSingle: () -> Unit
) {
    val previewKey = remember(preset.id, preset.spec) { stylePreviewKey(preset) }
    val thumb by produceState<ImageBitmap?>(
        initialValue = stylePreviewCache.get(previewKey)?.asImageBitmap(),
        key1 = previewKey
    ) {
        if (value == null) {
            value = withContext(Dispatchers.Default) {
                runCatching { renderStylePreviewCached(preset) }.getOrNull()
            }
        }
    }
    var menuOpen by remember { mutableStateOf(false) }

    Box {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onApply, onLongClick = { menuOpen = true })
                .testTag("style_preset_row_${preset.id}"),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1F2229))
                    .border(
                        if (isActive) 2.dp else 1.dp,
                        if (isActive) AccentIvory else StudioDivider,
                        RoundedCornerShape(8.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                val bitmap = thumb
                if (bitmap != null) {
                    Image(bitmap = bitmap, contentDescription = preset.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text("fx", style = MaterialTheme.typography.titleMedium, color = InkPrimary)
                }
                if (preset.favorite) {
                    Icon(
                        Icons.Rounded.Star,
                        contentDescription = "Favorit",
                        tint = AccentCoral,
                        modifier = Modifier.align(Alignment.TopEnd).size(12.dp)
                    )
                }
            }
            Text(
                preset.name,
                style = NumericReadoutStyle.copy(fontSize = 8.5.sp),
                color = InkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text(if (preset.favorite) "Hapus dari favorit" else "Jadikan favorit") },
                onClick = { menuOpen = false; onToggleFavorite() }
            )
            DropdownMenuItem(text = { Text("Ganti nama") }, onClick = { menuOpen = false; onRename() })
            DropdownMenuItem(text = { Text("Duplikat") }, onClick = { menuOpen = false; onDuplicate() })
            DropdownMenuItem(text = { Text("Ekspor .asl") }, onClick = { menuOpen = false; onExportSingle() })
            DropdownMenuItem(text = { Text("Hapus") }, onClick = { menuOpen = false; onDelete() })
        }
    }
}

@Composable
private fun EffectSectionCard(
    title: String,
    enabled: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleEnable: (Boolean) -> Unit,
    onReset: () -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (enabled) StudioCardElevated else StudioCard)
            .border(1.dp, if (enabled) AccentIvory.copy(alpha = 0.4f) else StudioDivider, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onToggleExpand).padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ChevronRight,
                contentDescription = "Expand $title",
                tint = InkSecondary,
                modifier = Modifier.size(18.dp)
            )
            Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = if (enabled) InkPrimary else InkSecondary, modifier = Modifier.weight(1f))
            IconButton(onClick = onReset) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Reset $title", tint = InkMuted, modifier = Modifier.size(16.dp))
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggleEnable,
                colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
            )
        }
        if (expanded) {
            HorizontalDivider(color = StudioDivider, thickness = 1.dp)
            Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun StyleSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, readout: String, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(68.dp), maxLines = 1)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = AccentIvory, activeTrackColor = AccentIvory, inactiveTrackColor = StudioDivider),
            modifier = Modifier.weight(1f).height(26.dp)
        )
        Text(readout, style = NumericReadoutStyle.copy(fontSize = 10.sp), color = InkPrimary, modifier = Modifier.width(46.dp), maxLines = 1)
    }
}

@Composable
private fun StyleSwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = StudioBackdrop, checkedTrackColor = AccentIvory)
        )
    }
}

@Composable
private fun BlendModePickerRow(label: String, current: BlendMode, onSelect: (BlendMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.width(84.dp))
        Box {
            StudioPillButton(text = current.displayName, selected = false, onClick = { open = true }, tag = "blend_picker_${label.replace(' ', '_')}")
            DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(StudioCardElevated)) {
                QuickBlendModes.forEach { m ->
                    DropdownMenuItem(text = { Text(m.displayName, color = InkPrimary) }, onClick = { open = false; onSelect(m) })
                }
            }
        }
    }
}

@Composable
private fun ContourPickerRow(current: ContourCurve, onSelect: (ContourCurve) -> Unit) {
    EnumPillRow("Contour", ContourCurve.entries, current, { it.label }, onSelect)
}

@Composable
private fun <T> EnumPillRow(label: String, entries: List<T>, selected: T, nameOf: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = InkSecondary, modifier = Modifier.padding(end = 2.dp))
        entries.forEach { item ->
            StudioPillButton(text = nameOf(item), selected = item == selected, onClick = { onSelect(item) }, tag = "enum_${label}_${nameOf(item)}")
        }
    }
}

@Composable
private fun GradientStopsEditor(
    stops: List<GradientColorStop>,
    onStopsChange: (List<GradientColorStop>) -> Unit,
    onOpenColorPicker: (Int) -> Unit = {}
) {
    val safeStops = if (stops.size >= 2) stops.sortedBy { it.position } else listOf(GradientColorStop(0f, 0xFF000000.toInt()), GradientColorStop(1f, 0xFFD99B26.toInt()))
    var activeIdx by remember { mutableStateOf(0) }
    val clampedIdx = activeIdx.coerceIn(0, safeStops.lastIndex)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Brush.horizontalGradient(safeStops.map { Color(it.color) }))
                .border(1.dp, StudioDivider, RoundedCornerShape(6.dp))
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            safeStops.forEachIndexed { i, st ->
                StudioPillButton(text = "Stop ${i + 1} (${(st.position * 100).roundToInt()}%)", selected = i == clampedIdx, onClick = { activeIdx = i }, tag = "grad_stop_$i")
            }
            IconButton(onClick = {
                val added = safeStops + GradientColorStop(0.5f, 0xFFFFFFFF.toInt())
                onStopsChange(added.sortedBy { it.position })
            }) { Icon(Icons.Rounded.Add, contentDescription = "Tambah stop", tint = AccentIvory, modifier = Modifier.size(18.dp)) }
            if (safeStops.size > 2) {
                IconButton(onClick = {
                    val next = safeStops.filterIndexed { i, _ -> i != clampedIdx }
                    activeIdx = 0
                    onStopsChange(next)
                }) { Icon(Icons.Rounded.DeleteOutline, contentDescription = "Hapus stop", tint = AccentCoral, modifier = Modifier.size(18.dp)) }
            }
        }
        val activeStop = safeStops[clampedIdx]
        StyleSlider("Posisi", activeStop.position, 0f..1f, "${(activeStop.position * 100).roundToInt()}%") { p ->
            val next = safeStops.mapIndexed { i, s -> if (i == clampedIdx) s.copy(position = p) else s }.sortedBy { it.position }
            onStopsChange(next)
        }
        StyleColorField("Warna Stop", activeStop.color) { onOpenColorPicker(clampedIdx) }
    }
}

private data class StyleColorEdit(val key: String, val stopIndex: Int? = null, val initial: Int)

private fun currentStyleColor(spec: LayerStyleSpec, key: String, stopIndex: Int?): Int {
    return when (key) {
        "dropShadow" -> spec.dropShadowColor
        "innerShadow" -> spec.innerShadowColor
        "outerGlow" -> spec.outerGlowColor
        "innerGlow" -> spec.innerGlowColor
        "bevelHighlight" -> spec.bevelHighlightColor
        "bevelShadow" -> spec.bevelShadowColor
        "satin" -> spec.satinColor
        "colorOverlay" -> spec.colorOverlayColor
        "strokeSolid" -> spec.strokeColor
        "strokeGradientStart" -> spec.strokeGradientColors.firstOrNull() ?: 0xFFFFFFFF.toInt()
        "strokeGradientEnd" -> spec.strokeGradientColors.lastOrNull() ?: 0xFFD99B26.toInt()
        "gradientStop" -> {
            val idx = stopIndex ?: 0
            spec.gradientOverlayColorStops.getOrNull(idx)?.color
                ?: spec.gradientOverlayColors.getOrNull(idx)
                ?: 0xFFFFFFFF.toInt()
        }
        else -> 0xFFFFFFFF.toInt()
    }
}

private fun applyStyleColor(spec: LayerStyleSpec, key: String, stopIndex: Int?, color: Int): LayerStyleSpec {
    val preserved = (spec.let { currentStyleColor(it, key, stopIndex) } and 0xFF000000.toInt()) or (color and 0x00FFFFFF)
    return when (key) {
        "dropShadow" -> spec.copy(dropShadowColor = preserved)
        "innerShadow" -> spec.copy(innerShadowColor = preserved)
        "outerGlow" -> spec.copy(outerGlowColor = preserved)
        "innerGlow" -> spec.copy(innerGlowColor = preserved)
        "bevelHighlight" -> spec.copy(bevelHighlightColor = preserved)
        "bevelShadow" -> spec.copy(bevelShadowColor = preserved)
        "satin" -> spec.copy(satinColor = preserved)
        "colorOverlay" -> spec.copy(colorOverlayColor = preserved)
        "strokeSolid" -> spec.copy(strokeColor = preserved)
        "strokeGradientStart" -> {
            val end = spec.strokeGradientColors.lastOrNull() ?: 0xFFD99B26.toInt()
            spec.copy(strokeGradientColors = intArrayOf(preserved, end))
        }
        "strokeGradientEnd" -> {
            val start = spec.strokeGradientColors.firstOrNull() ?: 0xFFFFFFFF.toInt()
            spec.copy(strokeGradientColors = intArrayOf(start, preserved))
        }
        "gradientStop" -> {
            val idx = stopIndex ?: 0
            val stops = spec.gradientOverlayColorStops.toMutableList()
            if (idx in stops.indices) {
                stops[idx] = stops[idx].copy(color = preserved)
            }
            spec.copy(
                gradientOverlayColorStops = stops,
                gradientOverlayColors = stops.map { it.color }.toIntArray()
            )
        }
        else -> spec
    }
}

@Composable
private fun StyleColorField(label: String, selected: Int, onOpen: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = InkSecondary,
            modifier = Modifier.width(84.dp)
        )
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(selected))
                .border(1.dp, StudioDivider, CircleShape)
                .clickable(onClick = onOpen)
                .testTag("style_color_preview_${label.replace(" ", "_").lowercase()}")
        )
        Text(
            text = String.format("#%06X", selected and 0xFFFFFF),
            style = NumericReadoutStyle.copy(fontSize = 10.sp),
            color = InkMuted
        )
    }
}
