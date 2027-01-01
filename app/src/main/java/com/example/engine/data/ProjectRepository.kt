package com.example.engine.data

import com.example.engine.retouch.textFreeformFromJson
import com.example.engine.retouch.toTextJson
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextBoxState
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.model.TextWarpStyle
import com.example.engine.parser.PsdTextMapper
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class ProjectGroup(
    val id: String,
    val name: String,
    val colorArgb: Int = 0xFFE86E50.toInt(),
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ProjectRecord(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val layerCount: Int,
    val updatedAtMs: Long,
    val thumbnailPath: String? = null,
    val samplePlate: String? = null,
    val groupId: String? = null
)

/**
 * Persists recent project metadata, thumbnails, flattened snapshots, AND non-destructive
 * layer manifests (preserving TYPE_LAYER TextBoxState, transform matrices, styles, and raster layers)
 * locally in app storage so reopening a project restores editable text layers without duplication.
 */
object ProjectRepository {

    private const val DIR_NAME = "kroma_projects"
    private const val INDEX_FILE = "index.json"
    private const val GROUPS_FILE = "groups.json"

    private fun projectDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context): File =
        File(projectDir(context), INDEX_FILE)

    /** Autosave, tab switching and backgrounding can all save at once; they must take turns. */
    private val saveLock = Any()

    /** Tracks (generationId, width, height) of already-persisted bitmaps so unchanged layers are not re-compressed on every stroke. */
    private val encodedBitmapCache = java.util.concurrent.ConcurrentHashMap<String, Triple<Int, Int, Int>>()

    /** Replace metadata files atomically so an interrupted write cannot truncate the last good save. */
    private fun writeAtomically(target: File, content: String) {
        writeFileAtomically(target) { it.write(content.toByteArray(Charsets.UTF_8)); true }
    }

    private fun groupsFile(context: Context): File =
        File(projectDir(context), GROUPS_FILE)

    private fun manifestFile(dir: File, docId: String): File =
        File(dir, "${docId}_manifest.json")

    private fun layerBitmapFile(dir: File, docId: String, layerId: String, bitmap: Bitmap?): File {
        val ext = when {
            bitmap == null || !bitmap.hasAlpha() -> "jpg"
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R -> "webp"
            else -> "png"
        }
        return File(dir, "${docId}_layer_${layerId}.$ext")
    }

    private fun sourcePsdFile(dir: File, docId: String) = File(dir, "${docId}_source.psd")

    private fun maskBitmapFile(dir: File, docId: String, layerId: String, bitmap: Bitmap?): File {
        val ext = when {
            bitmap == null -> "png"
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R -> "webp"
            else -> "png"
        }
        return File(dir, "${docId}_mask_${layerId}.$ext")
    }

    private fun encodeBitmapFile(file: File, bitmap: Bitmap?) {
        if (bitmap == null || bitmap.isRecycled) return
        val sig = Triple(bitmap.generationId, bitmap.width, bitmap.height)
        if (file.exists() && file.length() > 0L && encodedBitmapCache[file.absolutePath] == sig) {
            return
        }
        val ext = file.extension.lowercase()
        val format = when (ext) {
            "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
            "webp" -> if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                if (bitmap.hasAlpha()) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
            } else Bitmap.CompressFormat.WEBP
            else -> Bitmap.CompressFormat.PNG
        }
        val quality = when (format) {
            Bitmap.CompressFormat.JPEG -> 92
            Bitmap.CompressFormat.WEBP_LOSSY -> 90
            else -> 100
        }
        var compressed = false
        writeFileAtomically(file) {
            compressed = bitmap.compress(format, quality, it)
            compressed
        }
        if (compressed) {
            encodedBitmapCache[file.absolutePath] = sig
        }
    }

    private fun decodeBitmapFile(file: File): Bitmap? {
        if (!file.exists()) return null
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun curveToJson(points: List<com.example.engine.model.CurvePoint>): JSONArray =
        JSONArray().apply {
            points.forEach { pt ->
                put(JSONArray().apply { put(pt.x.toDouble()); put(pt.y.toDouble()) })
            }
        }

    private fun curveFromJson(arr: JSONArray?): List<com.example.engine.model.CurvePoint>? {
        if (arr == null) return null
        val pts = ArrayList<com.example.engine.model.CurvePoint>()
        for (i in 0 until arr.length()) {
            val pair = arr.optJSONArray(i) ?: continue
            pts.add(
                com.example.engine.model.CurvePoint(
                    pair.optDouble(0, 0.0).toFloat(),
                    pair.optDouble(1, 0.0).toFloat()
                )
            )
        }
        return pts.takeIf { it.isNotEmpty() }
    }

    fun adjustmentToJson(a: com.example.engine.model.AdjustmentParams): JSONObject = JSONObject().apply {
        put("exposure", a.exposure.toDouble())
        put("contrast", a.contrast.toDouble())
        put("highlights", a.highlights.toDouble())
        put("shadows", a.shadows.toDouble())
        put("temperature", a.temperature.toDouble())
        put("tint", a.tint.toDouble())
        put("saturation", a.saturation.toDouble())
        put("vibrance", a.vibrance.toDouble())
        put("grain", a.grain.toDouble())
        put("vignette", a.vignette.toDouble())
        put("blackAndWhite", a.blackAndWhite)
        put("invert", a.invert)
        if (a.lutId != null) put("lutId", a.lutId)
        put("lutIntensity", a.lutIntensity.toDouble())
        put("rgbCurve", curveToJson(a.rgbCurve))
        put("redCurve", curveToJson(a.redCurve))
        put("greenCurve", curveToJson(a.greenCurve))
        put("blueCurve", curveToJson(a.blueCurve))
    }

    fun adjustmentFromJson(o: JSONObject): com.example.engine.model.AdjustmentParams {
        val defaults = com.example.engine.model.AdjustmentParams()
        return com.example.engine.model.AdjustmentParams(
            exposure = o.optDouble("exposure", 0.0).toFloat(),
            contrast = o.optDouble("contrast", 0.0).toFloat(),
            highlights = o.optDouble("highlights", 0.0).toFloat(),
            shadows = o.optDouble("shadows", 0.0).toFloat(),
            temperature = o.optDouble("temperature", 0.0).toFloat(),
            tint = o.optDouble("tint", 0.0).toFloat(),
            saturation = o.optDouble("saturation", 0.0).toFloat(),
            vibrance = o.optDouble("vibrance", 0.0).toFloat(),
            grain = o.optDouble("grain", 0.0).toFloat(),
            vignette = o.optDouble("vignette", 0.0).toFloat(),
            blackAndWhite = o.optBoolean("blackAndWhite", false),
            invert = o.optBoolean("invert", false),
            lutId = o.optString("lutId", "").takeIf { it.isNotBlank() },
            lutIntensity = o.optDouble("lutIntensity", 0.75).toFloat(),
            rgbCurve = curveFromJson(o.optJSONArray("rgbCurve")) ?: defaults.rgbCurve,
            redCurve = curveFromJson(o.optJSONArray("redCurve")) ?: defaults.redCurve,
            greenCurve = curveFromJson(o.optJSONArray("greenCurve")) ?: defaults.greenCurve,
            blueCurve = curveFromJson(o.optJSONArray("blueCurve")) ?: defaults.blueCurve
        )
    }

    fun loadProjects(context: Context): List<ProjectRecord> {
        val file = indexFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val thumb = o.optString("thumb", "").takeIf { it.isNotBlank() && File(it).exists() }
                    add(
                        ProjectRecord(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            width = o.optInt("width", 1080),
                            height = o.optInt("height", 1440),
                            layerCount = o.optInt("layerCount", 1),
                            updatedAtMs = o.optLong("updatedAt", System.currentTimeMillis()),
                            thumbnailPath = thumb,
                            samplePlate = o.optString("samplePlate", "").takeIf { it.isNotBlank() },
                            groupId = o.optString("groupId", "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }.sortedByDescending { it.updatedAtMs }
        }.getOrDefault(emptyList())
    }

    private fun writeIndex(context: Context, list: List<ProjectRecord>) {
        val arr = JSONArray()
        list.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("width", rec.width)
                    put("height", rec.height)
                    put("layerCount", rec.layerCount)
                    put("updatedAt", rec.updatedAtMs)
                    if (rec.thumbnailPath != null) put("thumb", rec.thumbnailPath)
                    if (rec.samplePlate != null) put("samplePlate", rec.samplePlate)
                    if (rec.groupId != null) put("groupId", rec.groupId)
                }
            )
        }
        writeAtomically(indexFile(context), arr.toString())
    }

    fun loadGroups(context: Context): List<ProjectGroup> {
        val file = groupsFile(context)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val id = o.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    val name = o.optString("name", "").trim().takeIf { it.isNotBlank() } ?: continue
                    add(
                        ProjectGroup(
                            id = id,
                            name = name,
                            colorArgb = o.optInt("color", 0xFFE86E50.toInt()),
                            createdAtMs = o.optLong("createdAt", 0L)
                        )
                    )
                }
            }.sortedBy { it.createdAtMs }
        }.getOrDefault(emptyList())
    }

    private fun writeGroups(context: Context, groups: List<ProjectGroup>) {
        val arr = JSONArray()
        groups.forEach { g ->
            arr.put(
                JSONObject().apply {
                    put("id", g.id)
                    put("name", g.name)
                    put("color", g.colorArgb)
                    put("createdAt", g.createdAtMs)
                }
            )
        }
        writeAtomically(groupsFile(context), arr.toString())
    }

    fun createGroup(context: Context, name: String, colorArgb: Int): Pair<List<ProjectGroup>, ProjectGroup> {
        val trimmed = name.trim().ifBlank { "Grup Baru" }
        val created = ProjectGroup(
            id = java.util.UUID.randomUUID().toString(),
            name = trimmed,
            colorArgb = colorArgb,
            createdAtMs = System.currentTimeMillis()
        )
        val updated = loadGroups(context) + created
        writeGroups(context, updated)
        return updated to created
    }

    fun updateGroup(context: Context, groupId: String, newName: String, newColorArgb: Int): List<ProjectGroup> {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return loadGroups(context)
        val updated = loadGroups(context).map { g ->
            if (g.id == groupId) g.copy(name = trimmed, colorArgb = newColorArgb) else g
        }
        writeGroups(context, updated)
        return updated
    }

    fun deleteGroup(context: Context, groupId: String): Pair<List<ProjectGroup>, List<ProjectRecord>> {
        val dir = projectDir(context)
        val allProjects = loadProjects(context)
        val inGroup = allProjects.filter { it.groupId == groupId }
        inGroup.forEach { deleteProjectFiles(dir, it.id) }
        val updatedGroups = loadGroups(context).filterNot { it.id == groupId }
        writeGroups(context, updatedGroups)
        val updatedProjects = allProjects.filterNot { it.groupId == groupId }
        writeIndex(context, updatedProjects)
        return updatedGroups to updatedProjects
    }

    fun assignProjectToGroup(context: Context, projectId: String, groupId: String?): List<ProjectRecord> {
        val updated = loadProjects(context).map { p ->
            if (p.id == projectId) p.copy(groupId = groupId) else p
        }
        writeIndex(context, updated)
        return updated
    }

    fun renameProject(context: Context, projectId: String, newName: String): List<ProjectRecord> {
        val trimmed = newName.trim()
        if (trimmed.isBlank()) return loadProjects(context)
        val updated = loadProjects(context).map { p ->
            if (p.id == projectId) p.copy(name = trimmed) else p
        }
        writeIndex(context, updated)
        val manifest = manifestFile(projectDir(context), projectId)
        if (manifest.exists()) {
            runCatching {
                val root = JSONObject(manifest.readText())
                root.put("name", trimmed)
                writeAtomically(manifest, root.toString())
            }
        }
        return updated
    }

    fun seedIfNeeded(context: Context): List<ProjectRecord> {
        val dir = projectDir(context)
        val existing = loadProjects(context)
        val sampleIds = setOf("sample_portrait", "sample_arch")
        val cleaned = existing.filterNot { it.id in sampleIds || it.samplePlate != null }
        if (cleaned.size != existing.size) {
            existing.filter { it.id in sampleIds || it.samplePlate != null }.forEach { rec ->
                deleteProjectFiles(dir, rec.id)
            }
            writeIndex(context, cleaned)
        }
        return cleaned
    }

    fun textStateToJson(ts: TextBoxState): JSONObject = JSONObject().apply {
        put("id", ts.id)
        if (ts.editingLayerId != null) put("editingLayerId", ts.editingLayerId)
        put("text", ts.text)
        put("centerNormX", ts.centerNormX.toDouble())
        put("centerNormY", ts.centerNormY.toDouble())
        put("boxWidthNorm", ts.boxWidthNorm.toDouble())
        put("boxWidthManual", ts.boxWidthManual)
        put("boxHeightNorm", ts.boxHeightNorm.toDouble())
        put("rotationDeg", ts.rotationDeg.toDouble())
        put("scaleX", ts.scaleX.toDouble())
        put("scaleY", ts.scaleY.toDouble())
        put("skewX", ts.skewX.toDouble())
        put("skewY", ts.skewY.toDouble())
        ts.freeform?.let { put("freeform", it.toTextJson()) }
        put("lockAspectRatio", ts.lockAspectRatio)
        put("opacity", ts.opacity.toDouble())
        put("visible", ts.visible)
        put("fontOption", ts.fontOption.name)
        if (ts.customFontId != null) put("customFontId", ts.customFontId)
        if (ts.customFontName != null) put("customFontName", ts.customFontName)
        put("fontWeight", ts.fontWeight)
        put("bold", ts.bold)
        put("italic", ts.italic)
        put("underline", ts.underline)
        put("strikethrough", ts.strikethrough)
        put("allCaps", ts.allCaps)
        put("align", ts.align.name)
        put("orientation", ts.orientation.name)
        put("fontSizePx", ts.fontSizePx.toDouble())
        put("textColor", ts.textColor)
        put("strokeWidthPx", ts.strokeWidthPx.toDouble())
        put("strokeColor", ts.strokeColor)
        put("shadowEnabled", ts.shadowEnabled)
        put("shadowColor", ts.shadowColor)
        put("shadowBlurPx", ts.shadowBlurPx.toDouble())
        put("shadowOffsetX", ts.shadowOffsetX.toDouble())
        put("shadowOffsetY", ts.shadowOffsetY.toDouble())
        put("bgEnabled", ts.bgEnabled)
        put("bgColor", ts.bgColor)
        put("bgAlpha", ts.bgAlpha.toDouble())
        put("bgCornerRadiusPx", ts.bgCornerRadiusPx.toDouble())
        put("bgPaddingPx", ts.bgPaddingPx.toDouble())
        put("bgBorderWidthPx", ts.bgBorderWidthPx.toDouble())
        put("bgBorderColor", ts.bgBorderColor)
        put("letterSpacing", ts.letterSpacing.toDouble())
        put("lineHeightMul", ts.lineHeightMul.toDouble())
        put("paragraphSpacingPx", ts.paragraphSpacingPx.toDouble())
        put("warpStyle", ts.warpStyle.name)
        put("warpBend", ts.warpBend.toDouble())
        put("warpHorizontalDistort", ts.warpHorizontalDistort.toDouble())
        put("warpVerticalDistort", ts.warpVerticalDistort.toDouble())
        put("kerning", ts.kerning.toDouble())
        put("baselineShiftPx", ts.baselineShiftPx.toDouble())
        put("antiAlias", ts.antiAlias)
        put("ligatures", ts.ligatures)
        put("activeTab", ts.activeTab.name)
        if (ts.sourceQueueLineIndex != null) put("sourceQueueLineIndex", ts.sourceQueueLineIndex)
        if (ts.detectedPrefixLabel != null) put("detectedPrefixLabel", ts.detectedPrefixLabel)
        put("styledSpans", PsdTextMapper.spansToJson(ts.styledSpans))
    }

    fun textStateFromJson(o: JSONObject): TextBoxState = TextBoxState(
        id = o.optString("id", java.util.UUID.randomUUID().toString()),
        editingLayerId = o.optString("editingLayerId", "").takeIf { it.isNotBlank() },
        text = o.optString("text", ""),
        centerNormX = o.optDouble("centerNormX", 0.5).toFloat(),
        centerNormY = o.optDouble("centerNormY", 0.42).toFloat(),
        boxWidthNorm = o.optDouble("boxWidthNorm", 0.46).toFloat(),
        boxWidthManual = o.optBoolean("boxWidthManual", false),
        boxHeightNorm = o.optDouble("boxHeightNorm", 0.0).toFloat(),
        rotationDeg = o.optDouble("rotationDeg", 0.0).toFloat(),
        scaleX = o.optDouble("scaleX", 1.0).toFloat(),
        scaleY = o.optDouble("scaleY", 1.0).toFloat(),
        skewX = o.optDouble("skewX", 0.0).toFloat(),
        skewY = o.optDouble("skewY", 0.0).toFloat(),
        freeform = textFreeformFromJson(o.optJSONObject("freeform")),
        lockAspectRatio = o.optBoolean("lockAspectRatio", true),
        opacity = o.optDouble("opacity", 1.0).toFloat(),
        visible = o.optBoolean("visible", true),
        fontOption = runCatching { TextFontOption.valueOf(o.optString("fontOption", "SANS_BOLD")) }.getOrDefault(TextFontOption.SANS_BOLD),
        customFontId = o.optString("customFontId", "").takeIf { it.isNotBlank() },
        customFontName = o.optString("customFontName", "").takeIf { it.isNotBlank() },
        fontWeight = o.optInt("fontWeight", 700),
        bold = o.optBoolean("bold", false),
        italic = o.optBoolean("italic", false),
        underline = o.optBoolean("underline", false),
        strikethrough = o.optBoolean("strikethrough", false),
        allCaps = o.optBoolean("allCaps", false),
        align = runCatching { TextAlignMode.valueOf(o.optString("align", "CENTER")) }.getOrDefault(TextAlignMode.CENTER),
        orientation = runCatching { TextOrientation.valueOf(o.optString("orientation", "HORIZONTAL")) }.getOrDefault(TextOrientation.HORIZONTAL),
        fontSizePx = o.optDouble("fontSizePx", 64.0).toFloat(),
        textColor = o.optInt("textColor", 0xFF111214.toInt()),
        strokeWidthPx = o.optDouble("strokeWidthPx", 0.0).toFloat(),
        strokeColor = o.optInt("strokeColor", 0xFFFFFFFF.toInt()),
        shadowEnabled = o.optBoolean("shadowEnabled", false),
        shadowColor = o.optInt("shadowColor", 0x99000000.toInt()),
        shadowBlurPx = o.optDouble("shadowBlurPx", 8.0).toFloat(),
        shadowOffsetX = o.optDouble("shadowOffsetX", 4.0).toFloat(),
        shadowOffsetY = o.optDouble("shadowOffsetY", 5.0).toFloat(),
        bgEnabled = o.optBoolean("bgEnabled", false),
        bgColor = o.optInt("bgColor", 0xFFFFFFFF.toInt()),
        bgAlpha = o.optDouble("bgAlpha", 0.96).toFloat(),
        bgCornerRadiusPx = o.optDouble("bgCornerRadiusPx", 26.0).toFloat(),
        bgPaddingPx = o.optDouble("bgPaddingPx", 24.0).toFloat(),
        bgBorderWidthPx = o.optDouble("bgBorderWidthPx", 0.0).toFloat(),
        bgBorderColor = o.optInt("bgBorderColor", 0xFF111214.toInt()),
        letterSpacing = o.optDouble("letterSpacing", 0.0).toFloat(),
        lineHeightMul = o.optDouble("lineHeightMul", 1.15).toFloat(),
        paragraphSpacingPx = o.optDouble("paragraphSpacingPx", 0.0).toFloat(),
        warpStyle = runCatching { TextWarpStyle.valueOf(o.optString("warpStyle", "NONE")) }.getOrDefault(TextWarpStyle.NONE),
        warpBend = o.optDouble("warpBend", 0.45).toFloat(),
        warpHorizontalDistort = o.optDouble("warpHorizontalDistort", 0.0).toFloat(),
        warpVerticalDistort = o.optDouble("warpVerticalDistort", 0.0).toFloat(),
        kerning = o.optDouble("kerning", 0.0).toFloat(),
        baselineShiftPx = o.optDouble("baselineShiftPx", 0.0).toFloat(),
        antiAlias = o.optBoolean("antiAlias", true),
        ligatures = o.optBoolean("ligatures", true),
        activeTab = runCatching { com.example.engine.model.TextPanelTab.valueOf(o.optString("activeTab", "TEXT")) }.getOrDefault(com.example.engine.model.TextPanelTab.TEXT),
        sourceQueueLineIndex = if (o.has("sourceQueueLineIndex") && !o.isNull("sourceQueueLineIndex")) o.optInt("sourceQueueLineIndex") else null,
        detectedPrefixLabel = o.optString("detectedPrefixLabel", "").takeIf { it.isNotBlank() },
        styledSpans = PsdTextMapper.spansFromJson(o.optJSONArray("styledSpans"))
    )

    fun saveSnapshot(
        context: Context,
        doc: KromaDocument,
        renderedPreview: Bitmap?,
        samplePlate: String? = null
    ): List<ProjectRecord> = synchronized(saveLock) {
        val dir = projectDir(context)
        val thumbFile = File(dir, "${doc.id}_thumb.jpg")

        if (renderedPreview != null && !renderedPreview.isRecycled) {
            saveThumbnail(renderedPreview, thumbFile)
        }

        // Persist non-destructive layer manifest + raster layer PNGs
        runCatching {
            val activeBitmapNames = mutableSetOf<String>()
            val layersArr = JSONArray()
            doc.layers.forEach { layer ->
                val obj = JSONObject().apply {
                    put("id", layer.id)
                    put("name", layer.name)
                    put("kind", layer.kind.name)
                    put("visible", layer.visible)
                    put("locked", layer.locked)
                    put("opacity", layer.opacity.toDouble())
                    put("fill", layer.fill.toDouble())
                    put("blendMode", layer.blendMode.name)
                    put("clippedToBelow", layer.clippedToBelow)
                    put("alphaLock", layer.alphaLock)
                    put("offsetX", layer.offsetX)
                    put("offsetY", layer.offsetY)
                    put("scaleX", layer.scaleX.toDouble())
                    put("scaleY", layer.scaleY.toDouble())
                    put("rotationDeg", layer.rotationDeg.toDouble())
                    put("solidColor", layer.solidColor)
                    put("gradientColors", JSONArray(layer.gradientColors.toList()))
                    put("gradientAngleDeg", layer.gradientAngleDeg.toDouble())
                    put("expanded", layer.expanded)
                    put("effectsVisible", layer.effectsVisible)
                    put("stylesExpanded", layer.stylesExpanded)
                    if (layer.fallbackNote != null) put("fallbackNote", layer.fallbackNote)
                    if (layer.appliedStyleId != null) put("appliedStyleId", layer.appliedStyleId)
                    if (layer.appliedStyleName != null) put("appliedStyleName", layer.appliedStyleName)
                    if (layer.adjustment != null) put("adjustment", adjustmentToJson(layer.adjustment))
                    if (layer.parentId != null) put("parentId", layer.parentId)
                    if (layer.psdLayerId != null) put("psdLayerId", layer.psdLayerId)
                    if (layer.psdAdjustmentKey != null) put("psdAdjustmentKey", layer.psdAdjustmentKey)
                    if (layer.textState != null) {
                        put("textState", textStateToJson(layer.textState))
                    } else {
                        val bitmap = layer.bitmap?.takeIf { !it.isRecycled }
                        val f = layerBitmapFile(dir, doc.id, layer.id, bitmap)
                        if (bitmap != null) encodeBitmapFile(f, bitmap)
                        // A layer whose pixels are unavailable right now keeps its last saved file.
                        if (f.exists()) {
                            put("bitmapFile", f.name)
                            put("bitmapFormat", f.extension.uppercase())
                            put("compressionMode", if (bitmap != null && bitmap.hasAlpha()) "LOSSLESS" else "LOSSY")
                            activeBitmapNames.add(f.name)
                        }
                    }
                    val maskBitmap = layer.mask?.bitmap?.takeIf { !it.isRecycled }
                    val mf = maskBitmapFile(dir, doc.id, layer.id, maskBitmap)
                    if (maskBitmap != null) encodeBitmapFile(mf, maskBitmap)
                    if (layer.mask != null || mf.exists()) {
                        val mask = layer.mask
                        put("maskEnabled", mask?.enabled ?: true)
                        put("maskInverted", mask?.inverted ?: false)
                        put("maskFeatherPx", (mask?.featherPx ?: 0f).toDouble())
                        if (mf.exists()) {
                            put("maskBitmapFile", mf.name)
                            activeBitmapNames.add(mf.name)
                        }
                    }
                    put("style", ActionStyleLibraryRepository.styleSpecToJson(layer.style))
                }
                layersArr.put(obj)
            }

            // Clean up orphaned layer/mask PNG files for deleted layers
            val prefix = "${doc.id}_layer_"
            val maskPrefix = "${doc.id}_mask_"
            dir.listFiles()?.forEach { f ->
                if ((f.name.startsWith(prefix) || f.name.startsWith(maskPrefix)) && f.name !in activeBitmapNames) f.delete()
            }

            val root = JSONObject().apply {
                put("id", doc.id)
                put("name", doc.name)
                put("width", doc.width)
                put("height", doc.height)
                put("layers", layersArr)
            }
            val source = sourcePsdFile(dir, doc.id)
            if (doc.sourcePsd != null && source.length() != doc.sourcePsd.size.toLong()) {
                writeFileAtomically(source) { it.write(doc.sourcePsd); true }
            }
            writeAtomically(manifestFile(dir, doc.id), root.toString())
        }

        val current = loadProjects(context).toMutableList()
        val existingGroupId = current.firstOrNull { it.id == doc.id }?.groupId
        current.removeAll { it.id == doc.id }
        val cleanName = doc.name.substringBeforeLast('.').ifBlank { doc.name }
        current.add(
            0,
            ProjectRecord(
                id = doc.id,
                name = cleanName,
                width = doc.width,
                height = doc.height,
                layerCount = doc.layers.size,
                updatedAtMs = System.currentTimeMillis(),
                thumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
                samplePlate = samplePlate,
                groupId = existingGroupId
            )
        )
        val bounded = current.take(48)
        writeIndex(context, bounded)
        bounded
    }

    fun loadSavedDocument(context: Context, record: ProjectRecord): KromaDocument? {
        val dir = projectDir(context)

        // 1. Prefer non-destructive manifest so TYPE_LAYER TextBoxState & transforms survive reload
        val manifest = manifestFile(dir, record.id)
        if (manifest.exists()) {
            val restored = runCatching {
                val root = JSONObject(manifest.readText())
                val arr = root.getJSONArray("layers")
                val docW = root.optInt("width", record.width).coerceAtLeast(1)
                val docH = root.optInt("height", record.height).coerceAtLeast(1)
                val layers = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val id = o.optString("id", java.util.UUID.randomUUID().toString())
                        val kind = runCatching { LayerKind.valueOf(o.optString("kind", "RASTER")) }.getOrDefault(LayerKind.RASTER)
                        val rawOffsetX = o.optInt("offsetX", 0)
                        val rawOffsetY = o.optInt("offsetY", 0)
                        val ts = o.optJSONObject("textState")?.let { textStateFromJson(it).copy(editingLayerId = id) }
                        val migratedTextState = if (kind == LayerKind.TYPE_LAYER && ts != null && (rawOffsetX != 0 || rawOffsetY != 0)) {
                            ts.copy(
                                centerNormX = ((ts.centerNormX * docW) + rawOffsetX) / docW.toFloat(),
                                centerNormY = ((ts.centerNormY * docH) + rawOffsetY) / docH.toFloat()
                            )
                        } else ts
                        val bmp = o.optString("bitmapFile", "").takeIf { it.isNotBlank() }?.let { fname ->
                            val f = File(dir, fname)
                            if (f.exists()) {
                                val opts = BitmapFactory.Options().apply {
                                    inPreferredConfig = Bitmap.Config.ARGB_8888
                                    inScaled = false
                                }
                                BitmapFactory.decodeFile(f.absolutePath, opts)
                            } else null
                        }
                        val style = o.optJSONObject("style")?.let { ActionStyleLibraryRepository.styleSpecFromJson(it) }
                            ?: com.example.engine.model.LayerStyleSpec()
                        val gradientColors = o.optJSONArray("gradientColors")?.let { arr ->
                            IntArray(arr.length()) { idx -> arr.optInt(idx) }
                        }?.takeIf { it.size >= 2 }
                            ?: intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt())
                        val maskFile = o.optString("maskBitmapFile", "").takeIf { it.isNotBlank() }
                        val maskBitmap = maskFile?.let { decodeBitmapFile(File(dir, it)) }
                        val mask = if (o.has("maskEnabled") || o.has("maskInverted") || maskBitmap != null) {
                            com.example.engine.model.LayerMask(
                                enabled = o.optBoolean("maskEnabled", true),
                                inverted = o.optBoolean("maskInverted", false),
                                featherPx = o.optDouble("maskFeatherPx", 0.0).toFloat(),
                                bitmap = maskBitmap
                            )
                        } else null
                        add(
                            LayerNode(
                                id = id,
                                name = o.optString("name", "Layer ${i + 1}"),
                                kind = kind,
                                visible = o.optBoolean("visible", true),
                                locked = o.optBoolean("locked", false),
                                opacity = o.optDouble("opacity", 1.0).toFloat(),
                                fill = o.optDouble("fill", 1.0).toFloat(),
                                blendMode = runCatching { BlendMode.valueOf(o.optString("blendMode", "NORMAL")) }.getOrDefault(BlendMode.NORMAL),
                                clippedToBelow = o.optBoolean("clippedToBelow", false),
                                alphaLock = o.optBoolean("alphaLock", false),
                                offsetX = if (kind == LayerKind.TYPE_LAYER && ts != null && (rawOffsetX != 0 || rawOffsetY != 0)) 0 else rawOffsetX,
                                offsetY = if (kind == LayerKind.TYPE_LAYER && ts != null && (rawOffsetX != 0 || rawOffsetY != 0)) 0 else rawOffsetY,
                                scaleX = o.optDouble("scaleX", 1.0).toFloat(),
                                scaleY = o.optDouble("scaleY", 1.0).toFloat(),
                                rotationDeg = o.optDouble("rotationDeg", 0.0).toFloat(),
                                solidColor = o.optInt("solidColor", 0xFF1C1E22.toInt()),
                                gradientColors = gradientColors,
                                gradientAngleDeg = o.optDouble("gradientAngleDeg", 135.0).toFloat(),
                                expanded = o.optBoolean("expanded", true),
                                effectsVisible = o.optBoolean("effectsVisible", true),
                                stylesExpanded = o.optBoolean("stylesExpanded", true),
                                fallbackNote = o.optString("fallbackNote", "").takeIf { it.isNotBlank() },
                                appliedStyleId = o.optString("appliedStyleId", "").takeIf { it.isNotBlank() },
                                appliedStyleName = o.optString("appliedStyleName", "").takeIf { it.isNotBlank() },
                                adjustment = o.optJSONObject("adjustment")?.let { adjustmentFromJson(it) },
                                parentId = o.optString("parentId", "").takeIf { it.isNotBlank() },
                                bitmap = bmp,
                                mask = mask,
                                textState = migratedTextState,
                                style = style,
                                psdLayerId = if (o.has("psdLayerId")) o.getInt("psdLayerId") else null,
                                psdAdjustmentKey = o.optString("psdAdjustmentKey", "").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
                if (layers.isEmpty()) null
                else KromaDocument(
                    id = record.id,
                    name = root.optString("name", record.name),
                    width = root.optInt("width", record.width),
                    height = root.optInt("height", record.height),
                    layers = layers,
                    sourcePsd = sourcePsdFile(dir, record.id).takeIf { it.exists() }?.readBytes()
                )
            }.getOrNull()
            if (restored != null) return restored
        }

        record.samplePlate?.let { plateName ->
            runCatching { SamplePlate.valueOf(plateName) }.getOrNull()?.let { plate ->
                val sample = StudioPresets.loadSampleDocument(context, plate)
                val savedFile = File(dir, "${record.id}_image.png")
                if (!savedFile.exists()) {
                    return sample.copy(id = record.id, name = record.name)
                }
            }
        }
        val imageFile = File(dir, "${record.id}_image.png")
        if (!imageFile.exists()) return null
        val opts = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
        val bmp = BitmapFactory.decodeFile(imageFile.absolutePath, opts) ?: return null
        return KromaDocument(
            id = record.id,
            name = record.name,
            width = bmp.width,
            height = bmp.height,
            layers = listOf(
                LayerNode(
                    name = "Main Layer",
                    kind = LayerKind.RASTER,
                    bitmap = bmp,
                    blendMode = BlendMode.NORMAL,
                    opacity = 1f
                )
            ),
            referenceComposite = bmp.copy(Bitmap.Config.ARGB_8888, false)
        )
    }

    fun deleteProject(context: Context, id: String): List<ProjectRecord> {
        val dir = projectDir(context)
        deleteProjectFiles(dir, id)
        val updated = loadProjects(context).filterNot { it.id == id }
        writeIndex(context, updated)
        return updated
    }

    private fun deleteProjectFiles(dir: File, id: String) {
        File(dir, "${id}_thumb.jpg").delete()
        File(dir, "${id}_image.png").delete()
        manifestFile(dir, id).delete()
        val prefix = "${id}_layer_"
        val maskPrefix = "${id}_mask_"
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith(prefix) || f.name.startsWith(maskPrefix)) f.delete()
        }
    }

    private fun saveThumbnail(source: Bitmap, outFile: File) {
        runCatching {
            val maxSide = 640
            val scale = if (maxOf(source.width, source.height) > maxSide) {
                maxSide.toFloat() / maxOf(source.width, source.height).toFloat()
            } else 1f
            val tw = (source.width * scale).toInt().coerceAtLeast(1)
            val th = (source.height * scale).toInt().coerceAtLeast(1)
            val thumb = if (scale < 0.99f) Bitmap.createScaledBitmap(source, tw, th, true) else source
            writeFileAtomically(outFile) { thumb.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            if (thumb !== source) thumb.recycle()
        }
    }
}
