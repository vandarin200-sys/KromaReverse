package com.example.engine.data

import android.content.Context
import com.example.engine.model.ActionOp
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.BevelDirection
import com.example.engine.model.BevelStyle
import com.example.engine.model.BlendMode
import com.example.engine.model.BrushStyleKind
import com.example.engine.model.BrushTipPreset
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.ContourCurve
import com.example.engine.model.CurvePoint
import com.example.engine.model.GlowTechnique
import com.example.engine.model.GradientColorStop
import com.example.engine.model.GradientInterpolation
import com.example.engine.model.GradientOpacityStop
import com.example.engine.model.GradientOverlayStyle
import com.example.engine.model.ImportedLayerStyle
import com.example.engine.model.InnerGlowSource
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.LibrarySourceCategory
import com.example.engine.model.PatternStyleKind
import com.example.engine.model.SelectionShape
import com.example.engine.model.StrokeFillType
import com.example.engine.model.StrokePosition
import com.example.engine.model.StylePatternItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Local JSON persistence repository for KromaReverse's Action Library, Style Library,
 * and Custom Patterns. Preserves every parameter of LayerStyleSpec and ActionOp across restarts.
 */
object ActionStyleLibraryRepository {

    private const val DIR_NAME = "kroma_libraries"
    private const val ACTIONS_FILE = "actions.json"
    private const val STYLES_FILE = "styles.json"
    private const val PATTERNS_FILE = "patterns.json"
    private const val BRUSHES_FILE = "brushes.json"

    private val fileLock = Any()

    private fun libDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun writeAtomically(context: Context, fileName: String, content: String) {
        synchronized(fileLock) {
            val dir = libDir(context)
            val target = File(dir, fileName)
            val tmp = File(dir, "$fileName.tmp")
            tmp.writeText(content)
            if (target.exists() && !tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            } else if (!target.exists()) {
                tmp.renameTo(target)
            }
        }
    }

    // ------------------------------------------------------------------
    // Built-in Showcase Presets (examples alongside real import/create)
    // ------------------------------------------------------------------
    fun defaultStyles(): List<ImportedLayerStyle> = listOf(
        ImportedLayerStyle(
            id = "builtin_comic_ink",
            name = "Comic Ink Pop",
            sourceFile = "Built-in",
            category = LibrarySourceCategory.BUILT_IN,
            spec = LayerStyleSpec(
                strokeEnabled = true,
                strokeColor = 0xFF111214.toInt(),
                strokeWidthPx = 4f,
                strokePosition = StrokePosition.OUTSIDE,
                dropShadowEnabled = true,
                dropShadowColor = 0xFF000000.toInt(),
                dropShadowOpacity = 0.72f,
                dropShadowDistancePx = 8f,
                dropShadowBlurPx = 6f,
                dropShadowAngleDeg = 135f
            )
        ),
        ImportedLayerStyle(
            id = "builtin_neon_amber",
            name = "Amber Halation",
            sourceFile = "Built-in",
            category = LibrarySourceCategory.BUILT_IN,
            spec = LayerStyleSpec(
                outerGlowEnabled = true,
                outerGlowColor = 0xFFD99B26.toInt(),
                outerGlowOpacity = 0.75f,
                outerGlowBlurPx = 24f,
                outerGlowSpread = 0.25f,
                innerGlowEnabled = true,
                innerGlowColor = 0xFFFFF3C4.toInt(),
                innerGlowOpacity = 0.45f,
                innerGlowBlurPx = 10f
            )
        ),
        ImportedLayerStyle(
            id = "builtin_silver_bevel",
            name = "Silver Plate Bevel",
            sourceFile = "Built-in",
            category = LibrarySourceCategory.BUILT_IN,
            spec = LayerStyleSpec(
                bevelEmbossDeclared = true,
                bevelDepth = 0.75f,
                bevelSizePx = 8f,
                bevelHighlightOpacity = 0.8f,
                bevelShadowOpacity = 0.65f,
                gradientOverlayEnabled = true,
                gradientOverlayColorStops = listOf(
                    GradientColorStop(0f, 0xFF3A3F4B.toInt()),
                    GradientColorStop(0.5f, 0xFFD4D7DD.toInt()),
                    GradientColorStop(1f, 0xFF23262E.toInt())
                ),
                gradientOverlayColors = intArrayOf(0xFF3A3F4B.toInt(), 0xFFD4D7DD.toInt(), 0xFF23262E.toInt()),
                gradientOverlayOpacity = 0.55f,
                gradientOverlayAngleDeg = 115f,
                strokeEnabled = true,
                strokeColor = 0xFFE5E7EC.toInt(),
                strokeWidthPx = 2f
            )
        ),
        ImportedLayerStyle(
            id = "builtin_halftone_manga",
            name = "Manga Halftone",
            sourceFile = "Built-in",
            category = LibrarySourceCategory.BUILT_IN,
            spec = LayerStyleSpec(
                patternOverlayEnabled = true,
                patternOverlayKind = PatternStyleKind.HALFTONE,
                patternOverlayBlend = BlendMode.MULTIPLY,
                patternOverlayOpacity = 0.35f,
                patternOverlayScale = 1.0f,
                innerShadowEnabled = true,
                innerShadowOpacity = 0.3f,
                innerShadowBlurPx = 12f
            )
        )
    )

    fun defaultPatterns(): List<StylePatternItem> = listOf(
        StylePatternItem("pat_halftone", "Halftone", PatternStyleKind.HALFTONE),
        StylePatternItem("pat_canvas", "Kanvas", PatternStyleKind.CANVAS),
        StylePatternItem("pat_diagonal", "Garis Diagonal", PatternStyleKind.DIAGONAL),
        StylePatternItem("pat_checker", "Papan Catur", PatternStyleKind.CHECKER),
        StylePatternItem("pat_dots", "Dot Grid", PatternStyleKind.DOT_GRID),
        StylePatternItem("pat_grain", "Film Grain", PatternStyleKind.FILM_GRAIN)
    )

    // ------------------------------------------------------------------
    // Action Library Load / Save (JSON)
    // ------------------------------------------------------------------
    fun saveActions(context: Context, sets: List<ActionSet>) {
        runCatching {
            val arr = JSONArray()
            sets.forEach { arr.put(actionSetToJson(it)) }
            writeAtomically(context, ACTIONS_FILE, arr.toString())
        }
    }

    fun loadActions(context: Context): List<ActionSet>? {
        val file = File(libDir(context), ACTIONS_FILE)
        if (!file.exists()) return null
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    add(actionSetFromJson(arr.getJSONObject(i)))
                }
            }
        }.getOrNull()
    }

    fun serializeActionsJson(sets: List<ActionSet>): String =
        JSONArray().apply { sets.forEach { put(actionSetToJson(it)) } }.toString(2)

    fun deserializeActionsJson(raw: String): Result<List<ActionSet>> = runCatching {
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) add(actionSetFromJson(arr.getJSONObject(i)))
            }
        } else {
            listOf(actionSetFromJson(JSONObject(trimmed)))
        }
    }

    // ------------------------------------------------------------------
    // Style Library Load / Save (JSON)
    // ------------------------------------------------------------------
    fun saveStyles(context: Context, styles: List<ImportedLayerStyle>) {
        runCatching {
            val arr = JSONArray()
            styles.forEach { arr.put(stylePresetToJson(it)) }
            writeAtomically(context, STYLES_FILE, arr.toString())
        }
    }

    fun loadStyles(context: Context): List<ImportedLayerStyle> {
        synchronized(fileLock) {
            val file = File(libDir(context), STYLES_FILE)
            if (!file.exists()) return defaultStyles()
            val parsed = runCatching {
                val arr = JSONArray(file.readText())
                buildList {
                    for (i in 0 until arr.length()) add(stylePresetFromJson(arr.getJSONObject(i)))
                }
            }.getOrNull()
            return if (parsed.isNullOrEmpty()) defaultStyles() else parsed
        }
    }

    fun savePatterns(context: Context, patterns: List<StylePatternItem>) {
        runCatching {
            val arr = JSONArray()
            patterns.forEach { p ->
                arr.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("kind", p.kind.name)
                    put("c1", p.primaryColor)
                    put("c2", p.secondaryColor)
                    if (p.customImagePath != null) put("path", p.customImagePath)
                })
            }
            writeAtomically(context, PATTERNS_FILE, arr.toString())
        }
    }

    fun loadPatterns(context: Context): List<StylePatternItem> {
        val file = File(libDir(context), PATTERNS_FILE)
        if (!file.exists()) return defaultPatterns()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        StylePatternItem(
                            id = o.optString("id"),
                            name = o.optString("name", "Pattern"),
                            kind = runCatching { PatternStyleKind.valueOf(o.optString("kind")) }.getOrDefault(PatternStyleKind.HALFTONE),
                            primaryColor = o.optInt("c1", 0xFF1F2229.toInt()),
                            secondaryColor = o.optInt("c2", 0xFFE8E6DF.toInt()),
                            customImagePath = o.optString("path", "").takeIf { it.isNotBlank() && File(it).exists() }
                        )
                    )
                }
            }.ifEmpty { defaultPatterns() }
        }.getOrDefault(defaultPatterns())
    }

    // ------------------------------------------------------------------
    // LayerStyleSpec JSON Codec (full fidelity)
    // ------------------------------------------------------------------
    fun stylePresetToJson(item: ImportedLayerStyle): JSONObject = JSONObject().apply {
        put("id", item.id)
        put("name", item.name)
        put("sourceFile", item.sourceFile)
        put("category", item.category.name)
        put("favorite", item.favorite)
        put("createdAtMs", item.createdAtMs)
        put("lastUsedAtMs", item.lastUsedAtMs)
        put("warnings", JSONArray(item.warnings))
        put("spec", styleSpecToJson(item.spec))
    }

    fun stylePresetFromJson(o: JSONObject): ImportedLayerStyle = ImportedLayerStyle(
        id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
        name = o.optString("name", "Style"),
        sourceFile = o.optString("sourceFile", "User"),
        category = runCatching { LibrarySourceCategory.valueOf(o.optString("category")) }.getOrDefault(LibrarySourceCategory.USER),
        favorite = o.optBoolean("favorite", false),
        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
        lastUsedAtMs = o.optLong("lastUsedAtMs", 0L),
        warnings = o.optJSONArray("warnings")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty(),
        spec = o.optJSONObject("spec")?.let { styleSpecFromJson(it) } ?: LayerStyleSpec()
    )

    fun styleSpecToJson(s: LayerStyleSpec): JSONObject = JSONObject().apply {
        put("generalBlendMode", s.generalBlendMode.name)
        put("advancedBlendOpacity", s.advancedBlendOpacity)
        put("blendIfThisBlack", s.blendIfThisBlack)
        put("blendIfThisWhite", s.blendIfThisWhite)
        put("blendIfUnderBlack", s.blendIfUnderBlack)
        put("blendIfUnderWhite", s.blendIfUnderWhite)
        put("blendIfFeather", s.blendIfFeather)
        put("globalLightAngleDeg", s.globalLightAngleDeg)
        s.fillOpacity?.let { put("fillOp", it) }

        put("dsOn", s.dropShadowEnabled); put("dsClr", s.dropShadowColor); put("dsOp", s.dropShadowOpacity)
        put("dsBm", s.dropShadowBlend.name); put("dsAng", s.dropShadowAngleDeg); put("dsGL", s.dropShadowUseGlobalLight)
        put("dsDist", s.dropShadowDistancePx); put("dsSpr", s.dropShadowSpread); put("dsBlur", s.dropShadowBlurPx)
        put("dsCnt", s.dropShadowContour.name); put("dsNoise", s.dropShadowNoise); put("dsKO", s.dropShadowKnockOut)

        put("isOn", s.innerShadowEnabled); put("isClr", s.innerShadowColor); put("isOp", s.innerShadowOpacity)
        put("isBm", s.innerShadowBlend.name); put("isAng", s.innerShadowAngleDeg); put("isGL", s.innerShadowUseGlobalLight)
        put("isDist", s.innerShadowDistancePx); put("isChk", s.innerShadowChoke); put("isBlur", s.innerShadowBlurPx)
        put("isCnt", s.innerShadowContour.name); put("isNoise", s.innerShadowNoise)

        put("ogOn", s.outerGlowEnabled); put("ogClr", s.outerGlowColor); put("ogUseG", s.outerGlowUseGradient)
        put("ogGC", JSONArray(s.outerGlowGradientColors.toList())); put("ogOp", s.outerGlowOpacity)
        put("ogInterp", s.outerGlowGradientInterpolation.name)
        put("ogBm", s.outerGlowBlend.name); put("ogTech", s.outerGlowTechnique.name); put("ogSpr", s.outerGlowSpread)
        put("ogBlur", s.outerGlowBlurPx); put("ogCnt", s.outerGlowContour.name); put("ogRng", s.outerGlowRange)
        put("ogNoise", s.outerGlowNoise); put("ogJit", s.outerGlowJitter)

        put("igOn", s.innerGlowEnabled); put("igClr", s.innerGlowColor); put("igUseG", s.innerGlowUseGradient)
        put("igGC", JSONArray(s.innerGlowGradientColors.toList())); put("igOp", s.innerGlowOpacity)
        put("igBm", s.innerGlowBlend.name); put("igTech", s.innerGlowTechnique.name); put("igSrc", s.innerGlowSource.name)
        put("igChk", s.innerGlowChoke); put("igBlur", s.innerGlowBlurPx); put("igCnt", s.innerGlowContour.name)
        put("igRng", s.innerGlowRange); put("igNoise", s.innerGlowNoise); put("igJit", s.innerGlowJitter)

        put("coOn", s.colorOverlayEnabled); put("coClr", s.colorOverlayColor)
        put("coOp", s.colorOverlayOpacity); put("coBm", s.colorOverlayBlend.name)

        put("goOn", s.gradientOverlayEnabled); put("goGC", JSONArray(s.gradientOverlayColors.toList()))
        put("goStops", JSONArray().apply {
            s.gradientOverlayColorStops.forEach { put(JSONObject().apply { put("p", it.position); put("c", it.color) }) }
        })
        put("goOStops", JSONArray().apply {
            s.gradientOverlayOpacityStops.forEach { put(JSONObject().apply { put("p", it.position); put("o", it.opacity) }) }
        })
        put("goStyle", s.gradientOverlayStyle.name); put("goOp", s.gradientOverlayOpacity)
        put("goAng", s.gradientOverlayAngleDeg); put("goScale", s.gradientOverlayScale)
        put("goAlign", s.gradientOverlayAlignWithLayer); put("goRev", s.gradientOverlayReverse)
        put("goDither", s.gradientOverlayDither); put("goBm", s.gradientOverlayBlend.name)
        put("goInterp", s.gradientOverlayInterpolation.name)

        put("poOn", s.patternOverlayEnabled); put("poId", s.patternOverlayId); put("poKind", s.patternOverlayKind.name)
        put("poBm", s.patternOverlayBlend.name); put("poOp", s.patternOverlayOpacity)
        put("poScale", s.patternOverlayScale); put("poLink", s.patternOverlayLinkWithLayer)

        put("saOn", s.satinEnabled); put("saClr", s.satinColor); put("saBm", s.satinBlend.name)
        put("saOp", s.satinOpacity); put("saAng", s.satinAngleDeg); put("saDist", s.satinDistancePx)
        put("saBlur", s.satinBlurPx); put("saCnt", s.satinContour.name); put("saAA", s.satinAntiAliased)
        put("saInv", s.satinInvert)

        put("stOn", s.strokeEnabled); put("stClr", s.strokeColor); put("stW", s.strokeWidthPx)
        put("stOp", s.strokeOpacity); put("stPos", s.strokePosition.name); put("stBm", s.strokeBlend.name)
        put("stFill", s.strokeFillType.name); put("stGC", JSONArray(s.strokeGradientColors.toList()))
        put("stGStops", JSONArray().apply {
            s.strokeGradientStops.forEach { put(JSONObject().apply { put("p", it.position); put("c", it.color) }) }
        })
        put("stGOStops", JSONArray().apply {
            s.strokeGradientOpacityStops.forEach { put(JSONObject().apply { put("p", it.position); put("o", it.opacity) }) }
        })
        put("stGAng", s.strokeGradientAngleDeg); put("stGRev", s.strokeGradientReverse)
        put("stInterp", s.strokeGradientInterpolation.name)
        put("stPat", s.strokePatternKind.name)
        put("poName", s.patternOverlayName)

        put("bvOn", s.bevelEmbossDeclared); put("bvStyle", s.bevelStyle.name); put("bvTech", s.bevelTechnique.name)
        put("bvDir", s.bevelDirection.name); put("bvDepth", s.bevelDepth); put("bvSize", s.bevelSizePx)
        put("bvSoft", s.bevelSoftenPx); put("bvAng", s.bevelAngleDeg); put("bvAlt", s.bevelAltitudeDeg)
        put("bvGL", s.bevelUseGlobalLight); put("bvCnt", s.bevelGlossContour.name); put("bvAA", s.bevelAntiAliased)
        put("bvHMode", s.bevelHighlightMode.name); put("bvHClr", s.bevelHighlightColor); put("bvHOp", s.bevelHighlightOpacity)
        put("bvSMode", s.bevelShadowMode.name); put("bvSClr", s.bevelShadowColor); put("bvSOp", s.bevelShadowOpacity)
        put("bvCOn", s.bevelContourEnabled); put("bvTOn", s.bevelTextureEnabled)
        put("bvTKind", s.bevelTextureKind.name); put("bvTDepth", s.bevelTextureDepth)
        put("bvTPatId", s.bevelTexturePatternId)
        if (s.extraDropShadows.isNotEmpty()) {
            put("exDS", JSONArray().apply {
                s.extraDropShadows.forEach { d ->
                    put(JSONObject().apply {
                        put("c", d.color); put("op", d.opacity); put("bm", d.blend.name)
                        put("ang", d.angleDeg); put("dist", d.distancePx); put("spr", d.spread); put("blur", d.blurPx)
                    })
                }
            })
        }
        if (s.extraStrokes.isNotEmpty()) {
            put("exST", JSONArray().apply {
                s.extraStrokes.forEach { st ->
                    put(JSONObject().apply {
                        put("c", st.color); put("w", st.widthPx); put("op", st.opacity)
                        put("pos", st.position.name); put("bm", st.blend.name); put("fill", st.fillType.name)
                        put("gc", JSONArray(st.gradientColors.toList())); put("ang", st.gradientAngleDeg); put("rev", st.gradientReverse)
                        put("interp", st.gradientInterpolation.name)
                        put("gso", JSONArray().apply {
                            st.gradientStops.forEach { so -> put(JSONObject().apply { put("p", so.position); put("c", so.color) }) }
                        })
                        put("goo", JSONArray().apply {
                            st.gradientOpacityStops.forEach { so -> put(JSONObject().apply { put("p", so.position); put("o", so.opacity) }) }
                        })
                    })
                }
            })
        }
        if (s.extraGradientOverlays.isNotEmpty()) {
            put("exGR", JSONArray().apply {
                s.extraGradientOverlays.forEach { g ->
                    put(JSONObject().apply {
                        put("gc", JSONArray(g.colors.toList())); put("style", g.style.name)
                        put("op", g.opacity); put("ang", g.angleDeg); put("sc", g.scale)
                        put("rev", g.reverse); put("bm", g.blend.name)
                        put("align", g.alignWithLayer); put("interp", g.interpolation.name)
                        put("gso", JSONArray().apply {
                            g.colorStops.forEach { so -> put(JSONObject().apply { put("p", so.position); put("c", so.color) }) }
                        })
                        put("gsos", JSONArray().apply {
                            g.opacityStops.forEach { so -> put(JSONObject().apply { put("p", so.position); put("o", so.opacity) }) }
                        })
                    })
                }
            })
        }
    }

    fun styleSpecFromJson(o: JSONObject): LayerStyleSpec {
        fun bm(key: String, def: BlendMode) = runCatching { BlendMode.valueOf(o.optString(key)) }.getOrDefault(def)
        fun cnt(key: String) = runCatching { ContourCurve.valueOf(o.optString(key)) }.getOrDefault(ContourCurve.LINEAR)
        fun pat(key: String, def: PatternStyleKind) = runCatching { PatternStyleKind.valueOf(o.optString(key)) }.getOrDefault(def)
        fun intArr(key: String, def: IntArray): IntArray =
            o.optJSONArray(key)?.let { a -> IntArray(a.length()) { a.optInt(it) } }?.takeIf { it.size >= 2 } ?: def

        val cStops = o.optJSONArray("goStops")?.let { a ->
            List(a.length()) { idx ->
                val so = a.getJSONObject(idx)
                GradientColorStop(so.optDouble("p", 0.0).toFloat(), so.optInt("c", 0xFF000000.toInt()))
            }
        }?.takeIf { it.size >= 2 } ?: listOf(GradientColorStop(0f, 0xFF000000.toInt()), GradientColorStop(1f, 0xFFD99B26.toInt()))

        val oStops = o.optJSONArray("goOStops")?.let { a ->
            List(a.length()) { idx ->
                val so = a.getJSONObject(idx)
                GradientOpacityStop(so.optDouble("p", 0.0).toFloat(), so.optDouble("o", 1.0).toFloat())
            }
        }?.takeIf { it.size >= 2 } ?: listOf(GradientOpacityStop(0f, 1f), GradientOpacityStop(1f, 1f))

        val stStops = o.optJSONArray("stGStops")?.let { a ->
            List(a.length()) { idx ->
                val so = a.optJSONObject(idx) ?: JSONObject()
                GradientColorStop(so.optDouble("p", 0.0).toFloat(), so.optInt("c", 0xFFFFFFFF.toInt()))
            }
        }?.takeIf { it.size >= 2 }.orEmpty()

        val stOStops = o.optJSONArray("stGOStops")?.let { a ->
            List(a.length()) { idx ->
                val so = a.optJSONObject(idx) ?: JSONObject()
                GradientOpacityStop(so.optDouble("p", 0.0).toFloat(), so.optDouble("o", 1.0).toFloat())
            }
        }?.takeIf { it.size >= 2 }.orEmpty()

        return LayerStyleSpec(
            generalBlendMode = bm("generalBlendMode", BlendMode.NORMAL),
            advancedBlendOpacity = o.optDouble("advancedBlendOpacity", 1.0).toFloat(),
            blendIfThisBlack = o.optDouble("blendIfThisBlack", 0.0).toFloat(),
            blendIfThisWhite = o.optDouble("blendIfThisWhite", 1.0).toFloat(),
            blendIfUnderBlack = o.optDouble("blendIfUnderBlack", 0.0).toFloat(),
            blendIfUnderWhite = o.optDouble("blendIfUnderWhite", 1.0).toFloat(),
            blendIfFeather = o.optDouble("blendIfFeather", 0.08).toFloat(),
            globalLightAngleDeg = o.optDouble("globalLightAngleDeg", 120.0).toFloat(),

            dropShadowEnabled = o.optBoolean("dsOn", false),
            dropShadowColor = o.optInt("dsClr", 0xFF000000.toInt()),
            dropShadowOpacity = o.optDouble("dsOp", 0.55).toFloat(),
            dropShadowBlend = bm("dsBm", BlendMode.MULTIPLY),
            dropShadowAngleDeg = o.optDouble("dsAng", 135.0).toFloat(),
            dropShadowUseGlobalLight = o.optBoolean("dsGL", true),
            dropShadowDistancePx = o.optDouble("dsDist", 12.0).toFloat(),
            dropShadowSpread = o.optDouble("dsSpr", 0.0).toFloat(),
            dropShadowBlurPx = o.optDouble("dsBlur", 18.0).toFloat(),
            dropShadowContour = cnt("dsCnt"),
            dropShadowNoise = o.optDouble("dsNoise", 0.0).toFloat(),
            dropShadowKnockOut = o.optBoolean("dsKO", true),

            innerShadowEnabled = o.optBoolean("isOn", false),
            innerShadowColor = o.optInt("isClr", 0xFF000000.toInt()),
            innerShadowOpacity = o.optDouble("isOp", 0.35).toFloat(),
            innerShadowBlend = bm("isBm", BlendMode.MULTIPLY),
            innerShadowAngleDeg = o.optDouble("isAng", 135.0).toFloat(),
            innerShadowUseGlobalLight = o.optBoolean("isGL", true),
            innerShadowDistancePx = o.optDouble("isDist", 6.0).toFloat(),
            innerShadowChoke = o.optDouble("isChk", 0.0).toFloat(),
            innerShadowBlurPx = o.optDouble("isBlur", 10.0).toFloat(),
            innerShadowContour = cnt("isCnt"),
            innerShadowNoise = o.optDouble("isNoise", 0.0).toFloat(),

            outerGlowEnabled = o.optBoolean("ogOn", false),
            outerGlowColor = o.optInt("ogClr", 0xFFD99B26.toInt()),
            outerGlowUseGradient = o.optBoolean("ogUseG", false),
            outerGlowGradientColors = intArr("ogGC", intArrayOf(0xFFD99B26.toInt(), 0xFFFFF3C4.toInt())),
            outerGlowGradientInterpolation = runCatching { GradientInterpolation.valueOf(o.optString("ogInterp")) }
                .getOrDefault(GradientInterpolation.CLASSIC),
            outerGlowOpacity = o.optDouble("ogOp", 0.45).toFloat(),
            outerGlowBlend = bm("ogBm", BlendMode.SCREEN),
            outerGlowTechnique = runCatching { GlowTechnique.valueOf(o.optString("ogTech")) }.getOrDefault(GlowTechnique.SOFTER),
            outerGlowSpread = o.optDouble("ogSpr", 0.0).toFloat(),
            outerGlowBlurPx = o.optDouble("ogBlur", 20.0).toFloat(),
            outerGlowContour = cnt("ogCnt"),
            outerGlowRange = o.optDouble("ogRng", 0.5).toFloat(),
            outerGlowNoise = o.optDouble("ogNoise", 0.0).toFloat(),
            outerGlowJitter = o.optDouble("ogJit", 0.0).toFloat(),

            innerGlowEnabled = o.optBoolean("igOn", false),
            innerGlowColor = o.optInt("igClr", 0xFFFFFFFF.toInt()),
            innerGlowUseGradient = o.optBoolean("igUseG", false),
            innerGlowGradientColors = intArr("igGC", intArrayOf(0xFFFFFFFF.toInt(), 0xFFD99B26.toInt())),
            innerGlowOpacity = o.optDouble("igOp", 0.35).toFloat(),
            innerGlowBlend = bm("igBm", BlendMode.SCREEN),
            innerGlowTechnique = runCatching { GlowTechnique.valueOf(o.optString("igTech")) }.getOrDefault(GlowTechnique.SOFTER),
            innerGlowSource = runCatching { InnerGlowSource.valueOf(o.optString("igSrc")) }.getOrDefault(InnerGlowSource.EDGE),
            innerGlowChoke = o.optDouble("igChk", 0.0).toFloat(),
            innerGlowBlurPx = o.optDouble("igBlur", 12.0).toFloat(),
            innerGlowContour = cnt("igCnt"),
            innerGlowRange = o.optDouble("igRng", 0.5).toFloat(),
            innerGlowNoise = o.optDouble("igNoise", 0.0).toFloat(),
            innerGlowJitter = o.optDouble("igJit", 0.0).toFloat(),

            colorOverlayEnabled = o.optBoolean("coOn", false),
            colorOverlayColor = o.optInt("coClr", 0xFFD99B26.toInt()),
            colorOverlayOpacity = o.optDouble("coOp", 1.0).toFloat(),
            colorOverlayBlend = bm("coBm", BlendMode.NORMAL),

            gradientOverlayEnabled = o.optBoolean("goOn", false),
            gradientOverlayColors = intArr("goGC", intArrayOf(0xFF000000.toInt(), 0xFFD99B26.toInt())),
            gradientOverlayColorStops = cStops,
            gradientOverlayOpacityStops = oStops,
            gradientOverlayStyle = runCatching { GradientOverlayStyle.valueOf(o.optString("goStyle")) }.getOrDefault(GradientOverlayStyle.LINEAR),
            gradientOverlayOpacity = o.optDouble("goOp", 0.45).toFloat(),
            gradientOverlayAngleDeg = o.optDouble("goAng", 90.0).toFloat(),
            gradientOverlayScale = o.optDouble("goScale", 1.0).toFloat(),
            gradientOverlayAlignWithLayer = o.optBoolean("goAlign", true),
            gradientOverlayReverse = o.optBoolean("goRev", false),
            gradientOverlayDither = o.optBoolean("goDither", true),
            gradientOverlayBlend = bm("goBm", BlendMode.OVERLAY),
            gradientOverlayInterpolation = runCatching { GradientInterpolation.valueOf(o.optString("goInterp")) }
                .getOrDefault(GradientInterpolation.CLASSIC),
            fillOpacity = if (o.has("fillOp")) o.optDouble("fillOp", 1.0).toFloat().coerceIn(0f, 1f) else null,

            patternOverlayEnabled = o.optBoolean("poOn", false),
            patternOverlayId = o.optString("poId", "pat_halftone"),
            patternOverlayKind = pat("poKind", PatternStyleKind.HALFTONE),
            patternOverlayBlend = bm("poBm", BlendMode.NORMAL),
            patternOverlayOpacity = o.optDouble("poOp", 0.45).toFloat(),
            patternOverlayScale = o.optDouble("poScale", 1.0).toFloat(),
            patternOverlayLinkWithLayer = o.optBoolean("poLink", true),

            satinEnabled = o.optBoolean("saOn", false),
            satinColor = o.optInt("saClr", 0xFF000000.toInt()),
            satinBlend = bm("saBm", BlendMode.MULTIPLY),
            satinOpacity = o.optDouble("saOp", 0.35).toFloat(),
            satinAngleDeg = o.optDouble("saAng", 19.0).toFloat(),
            satinDistancePx = o.optDouble("saDist", 11.0).toFloat(),
            satinBlurPx = o.optDouble("saBlur", 14.0).toFloat(),
            satinContour = cnt("saCnt"),
            satinAntiAliased = o.optBoolean("saAA", true),
            satinInvert = o.optBoolean("saInv", true),

            strokeEnabled = o.optBoolean("stOn", false),
            strokeColor = o.optInt("stClr", 0xFFE8E8E6.toInt()),
            strokeWidthPx = o.optDouble("stW", 3.0).toFloat(),
            strokeOpacity = o.optDouble("stOp", 0.85).toFloat(),
            strokePosition = runCatching { StrokePosition.valueOf(o.optString("stPos")) }.getOrDefault(StrokePosition.OUTSIDE),
            strokeBlend = bm("stBm", BlendMode.NORMAL),
            strokeFillType = runCatching { StrokeFillType.valueOf(o.optString("stFill")) }.getOrDefault(StrokeFillType.COLOR),
            strokeGradientColors = intArr("stGC", intArrayOf(0xFFFFFFFF.toInt(), 0xFFD99B26.toInt())),
            strokeGradientStops = stStops,
            strokeGradientOpacityStops = stOStops,
            strokeGradientAngleDeg = o.optDouble("stGAng", 90.0).toFloat(),
            strokeGradientReverse = o.optBoolean("stGRev", false),
            strokeGradientInterpolation = runCatching { GradientInterpolation.valueOf(o.optString("stInterp")) }
                .getOrDefault(GradientInterpolation.CLASSIC),
            strokePatternKind = pat("stPat", PatternStyleKind.HALFTONE),
            patternOverlayName = o.optString("poName", ""),

            bevelEmbossDeclared = o.optBoolean("bvOn", false),
            bevelStyle = runCatching { BevelStyle.valueOf(o.optString("bvStyle")) }.getOrDefault(BevelStyle.INNER_BEVEL),
            bevelTechnique = runCatching { GlowTechnique.valueOf(o.optString("bvTech")) }.getOrDefault(GlowTechnique.SOFTER),
            bevelDirection = runCatching { BevelDirection.valueOf(o.optString("bvDir")) }.getOrDefault(BevelDirection.UP),
            bevelDepth = o.optDouble("bvDepth", 0.5).toFloat(),
            bevelSizePx = o.optDouble("bvSize", 6.0).toFloat(),
            bevelSoftenPx = o.optDouble("bvSoft", 1.0).toFloat(),
            bevelAngleDeg = o.optDouble("bvAng", 120.0).toFloat(),
            bevelAltitudeDeg = o.optDouble("bvAlt", 30.0).toFloat(),
            bevelUseGlobalLight = o.optBoolean("bvGL", true),
            bevelGlossContour = cnt("bvCnt"),
            bevelAntiAliased = o.optBoolean("bvAA", true),
            bevelHighlightMode = bm("bvHMode", BlendMode.SCREEN),
            bevelHighlightColor = o.optInt("bvHClr", 0xFFFFFFFF.toInt()),
            bevelHighlightOpacity = o.optDouble("bvHOp", 0.65).toFloat(),
            bevelShadowMode = bm("bvSMode", BlendMode.MULTIPLY),
            bevelShadowColor = o.optInt("bvSClr", 0xFF000000.toInt()),
            bevelShadowOpacity = o.optDouble("bvSOp", 0.55).toFloat(),
            bevelContourEnabled = o.optBoolean("bvCOn", false),
            bevelTextureEnabled = o.optBoolean("bvTOn", false),
            bevelTextureKind = pat("bvTKind", PatternStyleKind.FILM_GRAIN),
            bevelTextureDepth = o.optDouble("bvTDepth", 0.35).toFloat(),
            bevelTexturePatternId = o.optString("bvTPatId", ""),
            extraDropShadows = o.optJSONArray("exDS")?.let { a ->
                List(a.length()) { i ->
                    val d = a.optJSONObject(i) ?: JSONObject()
                    com.example.engine.model.ExtraDropShadow(
                        color = d.optInt("c", 0xFF000000.toInt()),
                        opacity = d.optDouble("op", 0.5).toFloat(),
                        blend = runCatching { BlendMode.valueOf(d.optString("bm")) }.getOrDefault(BlendMode.MULTIPLY),
                        angleDeg = d.optDouble("ang", 135.0).toFloat(),
                        distancePx = d.optDouble("dist", 8.0).toFloat(),
                        spread = d.optDouble("spr", 0.0).toFloat(),
                        blurPx = d.optDouble("blur", 12.0).toFloat()
                    )
                }
            }.orEmpty(),
            extraStrokes = o.optJSONArray("exST")?.let { a ->
                List(a.length()) { i ->
                    val st = a.optJSONObject(i) ?: JSONObject()
                    val gc = st.optJSONArray("gc")?.let { ga -> IntArray(ga.length()) { ga.optInt(it) } }?.takeIf { it.size >= 2 }
                        ?: intArrayOf(0xFFFFFFFF.toInt(), 0xFFD99B26.toInt())
                    val gStops = st.optJSONArray("gso")?.let { ga ->
                        List(ga.length()) { idx ->
                            val so = ga.optJSONObject(idx) ?: JSONObject()
                            GradientColorStop(so.optDouble("p", 0.0).toFloat(), so.optInt("c", 0xFFFFFFFF.toInt()))
                        }
                    }?.takeIf { it.size >= 2 }.orEmpty()
                    val gOStops = st.optJSONArray("goo")?.let { ga ->
                        List(ga.length()) { idx ->
                            val so = ga.optJSONObject(idx) ?: JSONObject()
                            GradientOpacityStop(so.optDouble("p", 0.0).toFloat(), so.optDouble("o", 1.0).toFloat())
                        }
                    }?.takeIf { it.size >= 2 }.orEmpty()
                    com.example.engine.model.ExtraStroke(
                        color = st.optInt("c", 0xFFFFFFFF.toInt()),
                        widthPx = st.optDouble("w", 2.0).toFloat(),
                        opacity = st.optDouble("op", 1.0).toFloat(),
                        position = runCatching { StrokePosition.valueOf(st.optString("pos")) }.getOrDefault(StrokePosition.OUTSIDE),
                        blend = runCatching { BlendMode.valueOf(st.optString("bm")) }.getOrDefault(BlendMode.NORMAL),
                        fillType = runCatching { StrokeFillType.valueOf(st.optString("fill")) }.getOrDefault(StrokeFillType.COLOR),
                        gradientColors = gc,
                        gradientStops = gStops,
                        gradientOpacityStops = gOStops,
                        gradientAngleDeg = st.optDouble("ang", 90.0).toFloat(),
                        gradientReverse = st.optBoolean("rev", false),
                        gradientInterpolation = runCatching { GradientInterpolation.valueOf(st.optString("interp")) }
                            .getOrDefault(GradientInterpolation.CLASSIC)
                    )
                }
            }.orEmpty(),
            extraGradientOverlays = o.optJSONArray("exGR")?.let { a ->
                List(a.length()) { i ->
                    val g = a.optJSONObject(i) ?: JSONObject()
                    val gc = g.optJSONArray("gc")?.let { ga -> IntArray(ga.length()) { ga.optInt(it) } }?.takeIf { it.size >= 2 }
                        ?: intArrayOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt())
                    val gColorStops = g.optJSONArray("gso")?.let { a ->
                        List(a.length()) { idx ->
                            val so = a.optJSONObject(idx) ?: JSONObject()
                            GradientColorStop(so.optDouble("p", 0.0).toFloat(), so.optInt("c", 0xFF000000.toInt()))
                        }
                    }.orEmpty()
                    val gOpacityStops = g.optJSONArray("gsos")?.let { a ->
                        List(a.length()) { idx ->
                            val so = a.optJSONObject(idx) ?: JSONObject()
                            GradientOpacityStop(so.optDouble("p", 0.0).toFloat(), so.optDouble("o", 1.0).toFloat())
                        }
                    }.orEmpty()
                    com.example.engine.model.ExtraGradientOverlay(
                        colors = gc,
                        colorStops = gColorStops,
                        opacityStops = gOpacityStops,
                        style = runCatching { GradientOverlayStyle.valueOf(g.optString("style")) }.getOrDefault(GradientOverlayStyle.LINEAR),
                        opacity = g.optDouble("op", 1.0).toFloat(),
                        angleDeg = g.optDouble("ang", 90.0).toFloat(),
                        scale = g.optDouble("sc", 1.0).toFloat(),
                        reverse = g.optBoolean("rev", false),
                        blend = runCatching { BlendMode.valueOf(g.optString("bm")) }.getOrDefault(BlendMode.NORMAL),
                        alignWithLayer = g.optBoolean("align", true),
                        interpolation = runCatching { GradientInterpolation.valueOf(g.optString("interp")) }
                            .getOrDefault(GradientInterpolation.CLASSIC)
                    )
                }
            }.orEmpty()
        )
    }

    // ------------------------------------------------------------------
    // ActionSet / ActionOp JSON Codec
    // ------------------------------------------------------------------
    private fun actionSetToJson(set: ActionSet): JSONObject = JSONObject().apply {
        put("id", set.id)
        put("name", set.name)
        put("source", set.source)
        put("category", set.category.name)
        put("expanded", set.expanded)
        put("favorite", set.favorite)
        put("folderName", set.folderName)
        put("createdAtMs", set.createdAtMs)
        put("steps", JSONArray().apply { set.steps.forEach { put(actionStepToJson(it)) } })
    }

    private fun actionSetFromJson(o: JSONObject): ActionSet = ActionSet(
        id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
        name = o.optString("name", "Action"),
        source = o.optString("source", "User"),
        category = runCatching { LibrarySourceCategory.valueOf(o.optString("category")) }.getOrDefault(LibrarySourceCategory.USER),
        expanded = o.optBoolean("expanded", true),
        favorite = o.optBoolean("favorite", false),
        folderName = o.optString("folderName", "Default Set"),
        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
        steps = o.optJSONArray("steps")?.let { a -> List(a.length()) { actionStepFromJson(a.getJSONObject(it)) } }.orEmpty()
    )

    private fun actionStepToJson(step: ActionStep): JSONObject = JSONObject().apply {
        put("id", step.id)
        put("name", step.name)
        put("eventId", step.eventId)
        put("tier", step.tier.name)
        put("enabled", step.enabled)
        put("withDialog", step.withDialog)
        put("paramsSummary", step.paramsSummary)
        if (step.targetLayerName != null) put("targetLayerName", step.targetLayerName)
        if (step.targetLayerId != null) put("targetLayerId", step.targetLayerId)
        put("op", actionOpToJson(step.op))
    }

    private fun actionStepFromJson(o: JSONObject): ActionStep = ActionStep(
        id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
        name = o.optString("name", "Step"),
        eventId = o.optString("eventId", "Evnt"),
        tier = runCatching { CompatibilityTier.valueOf(o.optString("tier")) }.getOrDefault(CompatibilityTier.NATIVE_GPU),
        enabled = o.optBoolean("enabled", true),
        withDialog = o.optBoolean("withDialog", false),
        paramsSummary = o.optString("paramsSummary", ""),
        targetLayerName = o.optString("targetLayerName", "").takeIf { it.isNotBlank() },
        targetLayerId = o.optString("targetLayerId", "").takeIf { it.isNotBlank() },
        op = actionOpFromJson(o.optJSONObject("op") ?: JSONObject())
    )

    private fun curvesToJson(pts: List<CurvePoint>?): JSONArray? = pts?.let {
        JSONArray().apply { it.forEach { p -> put(JSONObject().apply { put("x", p.x); put("y", p.y) }) } }
    }

    private fun curvesFromJson(arr: JSONArray?): List<CurvePoint>? = arr?.let {
        List(it.length()) { idx ->
            val p = it.getJSONObject(idx)
            CurvePoint(p.optDouble("x", 0.0).toFloat(), p.optDouble("y", 0.0).toFloat())
        }
    }

    private fun actionOpToJson(op: ActionOp): JSONObject = JSONObject().apply {
        when (op) {
            is ActionOp.AddExposure -> { put("t", "AddExposure"); put("ev", op.ev) }
            is ActionOp.AddContrast -> { put("t", "AddContrast"); put("d", op.delta) }
            is ActionOp.AddHighlightsShadows -> { put("t", "AddHS"); put("h", op.highlights); put("s", op.shadows) }
            is ActionOp.SetSaturation -> { put("t", "SetSat"); put("v", op.sat) }
            is ActionOp.SetVibrance -> { put("t", "SetVib"); put("v", op.vibrance) }
            is ActionOp.SetTemperature -> { put("t", "SetTemp"); put("tmp", op.temp); put("tnt", op.tint) }
            is ActionOp.ApplySCurve -> { put("t", "SCurve"); put("s", op.strength) }
            is ActionOp.ApplyCurves -> {
                put("t", "Curves")
                curvesToJson(op.rgb)?.let { put("rgb", it) }
                curvesToJson(op.red)?.let { put("r", it) }
                curvesToJson(op.green)?.let { put("g", it) }
                curvesToJson(op.blue)?.let { put("b", it) }
            }
            is ActionOp.AddGrain -> { put("t", "Grain"); put("v", op.amount) }
            is ActionOp.AddVignette -> { put("t", "Vig"); put("v", op.amount) }
            is ActionOp.ApplyLut -> { put("t", "Lut"); put("id", op.lutId); put("k", op.intensity) }
            is ActionOp.ApplyBlackAndWhite -> { put("t", "BW"); put("en", op.enabled) }
            is ActionOp.SetInvert -> { put("t", "Inv"); put("en", op.enabled) }
            is ActionOp.ApplyLayerStyle -> { put("t", "Style"); put("nm", op.styleName); put("spec", styleSpecToJson(op.spec)) }
            is ActionOp.ApplyAdjustmentLayer -> {
                put("t", "Adj")
                val p = op.params
                put("exp", p.exposure); put("ct", p.contrast); put("hl", p.highlights); put("sh", p.shadows)
                put("tmp", p.temperature); put("tnt", p.tint); put("sat", p.saturation); put("vib", p.vibrance)
                put("gr", p.grain); put("vg", p.vignette); put("bw", p.blackAndWhite); put("inv", p.invert)
                put("lut", p.lutId ?: ""); put("luti", p.lutIntensity)
                curvesToJson(p.rgbCurve)?.let { put("rgb", it) }
                curvesToJson(p.redCurve)?.let { put("r", it) }
                curvesToJson(p.greenCurve)?.let { put("g", it) }
                curvesToJson(p.blueCurve)?.let { put("b", it) }
            }
            is ActionOp.SetTopBlendMode -> { put("t", "Blend"); put("bm", op.mode.name); put("op", op.opacity) }
            is ActionOp.SetLayerOpacity -> { put("t", "Opct"); put("op", op.opacity) }
            is ActionOp.AddSolidColorLayer -> { put("t", "Solid"); put("c", op.color); put("op", op.opacity); put("bm", op.mode.name) }
            is ActionOp.AddBlankLayer -> { put("t", "Blank"); put("nm", op.name) }
            is ActionOp.DuplicateLayer -> { put("t", "Dup"); put("suf", op.suffix) }
            is ActionOp.FlipLayer -> { put("t", "Flip"); put("h", op.horizontal) }
            is ActionOp.MergeDown -> { put("t", "Merge") }
            is ActionOp.RenameLayer -> { put("t", "Rename"); put("nm", op.newName) }
            is ActionOp.DeleteLayer -> { put("t", "Del"); put("nm", op.layerName ?: "") }
            is ActionOp.MoveLayerOrder -> { put("t", "Move"); put("d", op.delta) }
            is ActionOp.SetLayerVisibility -> { put("t", "Vis"); put("v", op.visible) }
            is ActionOp.SetLayerLock -> { put("t", "Lock"); put("v", op.locked) }
            is ActionOp.TransformLayer -> {
                put("t", "Tr"); put("ox", op.offsetX); put("oy", op.offsetY)
                put("sx", op.scaleX); put("sy", op.scaleY); put("rot", op.rotationDeg)
            }
            is ActionOp.ResizeDocument -> { put("t", "Resize"); put("w", op.width); put("h", op.height); put("cv", op.isCanvasResize) }
            is ActionOp.CropNormalized -> { put("t", "Crop"); put("l", op.left); put("tp", op.top); put("r", op.right); put("b", op.bottom) }
            is ActionOp.RotateDocument -> { put("t", "RotDoc"); put("a", op.angleDeg) }
            is ActionOp.GaussianBlur -> { put("t", "Blur"); put("r", op.radiusPx) }
            is ActionOp.Sharpen -> { put("t", "Sharp"); put("a", op.amount) }
            is ActionOp.LevelsAdjust -> { put("t", "Levels"); put("g", op.gamma); put("bp", op.blackPoint); put("wp", op.whitePoint) }
            is ActionOp.ColorBalanceAdjust -> { put("t", "ColBal"); put("cr", op.cyanRed); put("mg", op.magentaGreen); put("yb", op.yellowBlue) }
            is ActionOp.HueSaturationAdjust -> { put("t", "HueSat"); put("h", op.hueDeg); put("s", op.saturation); put("l", op.lightness) }
            is ActionOp.FillColor -> { put("t", "Fill"); put("c", op.color); put("op", op.opacity) }
            is ActionOp.SelectOp -> {
                put("t", "Sel"); put("sh", op.shape.name); put("clr", op.clear)
                if (op.polygonNorm.isNotEmpty()) {
                    val arr = org.json.JSONArray()
                    op.polygonNorm.forEach { arr.put(it.first.toDouble()); arr.put(it.second.toDouble()) }
                    put("poly", arr)
                }
            }
            is ActionOp.AddTextOp -> { put("t", "Text"); put("tx", op.text); put("sz", op.fontSizePx); put("c", op.color) }
            is ActionOp.ColorRangeSelect -> { put("t", "ClrR"); put("tn", op.tone); put("lm", op.limit); put("fz", op.fuzziness) }
            is ActionOp.ModifySelection -> { put("t", "ModSel"); put("d", op.deltaPx) }
            is ActionOp.InvertSelection -> { put("t", "InvSel") }
            is ActionOp.MagicWandSelect -> { put("t", "Wand"); put("x", op.xPx); put("y", op.yPx); put("tl", op.tolerance) }
            is ActionOp.DeleteSelectionOrLayer -> { put("t", "DelSel") }
            is ActionOp.ContentAwareFill -> { put("t", "CAF"); put("all", op.sampleAllLayers) }
            is ActionOp.CanvasSizeAdjust -> { put("t", "CnvS"); put("dw", op.deltaWidthPx); put("dh", op.deltaHeightPx); put("rel", op.relative); put("c", op.extensionColor) }
            is ActionOp.SelectLayerByName -> { put("t", "SelLyr"); put("nm", op.layerName); put("add", op.addToSelection) }
            is ActionOp.LayerViaCopy -> { put("t", "CpLyr") }
            is ActionOp.AlignLayer -> { put("t", "Algn"); put("a", op.alignment) }
            is ActionOp.ImportImageLayer -> { put("t", "Img"); put("src", op.sourceUri); put("l", op.left); put("tp", op.top); put("w", op.width); put("h", op.height); put("sc", op.scale); put("rot", op.rotationDeg) }
            is ActionOp.RecordedBrushStroke -> { put("t", "Stk"); put("bn", op.brushName); put("pc", op.pointCount); put("er", op.isEraser); put("sm", op.isSmudge) }
            is ActionOp.RecordedRetouchStroke -> { put("t", "Rtc"); put("tn", op.toolName); put("pc", op.pointCount) }
            is ActionOp.UnsupportedAdobeStep -> { put("t", "Unsup"); put("ev", op.eventId); put("rs", op.reason) }
        }
    }

    private fun polygonNormFromJson(arr: org.json.JSONArray?): List<Pair<Float, Float>> {
        if (arr == null) return emptyList()
        val count = arr.length() / 2
        if (count <= 0) return emptyList()
        val out = ArrayList<Pair<Float, Float>>(count)
        for (i in 0 until count) {
            out.add(arr.optDouble(i * 2, 0.0).toFloat() to arr.optDouble(i * 2 + 1, 0.0).toFloat())
        }
        return out
    }

    private fun actionOpFromJson(o: JSONObject): ActionOp = when (o.optString("t")) {
        "AddExposure" -> ActionOp.AddExposure(o.optDouble("ev", 0.0).toFloat())
        "AddContrast" -> ActionOp.AddContrast(o.optDouble("d", 0.0).toFloat())
        "AddHS" -> ActionOp.AddHighlightsShadows(o.optDouble("h", 0.0).toFloat(), o.optDouble("s", 0.0).toFloat())
        "SetSat" -> ActionOp.SetSaturation(o.optDouble("v", 0.0).toFloat())
        "SetVib" -> ActionOp.SetVibrance(o.optDouble("v", 0.0).toFloat())
        "SetTemp" -> ActionOp.SetTemperature(o.optDouble("tmp", 0.0).toFloat(), o.optDouble("tnt", 0.0).toFloat())
        "SCurve" -> ActionOp.ApplySCurve(o.optDouble("s", 0.15).toFloat())
        "Curves" -> ActionOp.ApplyCurves(
            rgb = curvesFromJson(o.optJSONArray("rgb")),
            red = curvesFromJson(o.optJSONArray("r")),
            green = curvesFromJson(o.optJSONArray("g")),
            blue = curvesFromJson(o.optJSONArray("b"))
        )
        "Grain" -> ActionOp.AddGrain(o.optDouble("v", 0.1).toFloat())
        "Vig" -> ActionOp.AddVignette(o.optDouble("v", 0.2).toFloat())
        "Lut" -> ActionOp.ApplyLut(o.optString("id"), o.optDouble("k", 0.75).toFloat())
        "BW" -> ActionOp.ApplyBlackAndWhite(o.optBoolean("en", true))
        "Inv" -> ActionOp.SetInvert(o.optBoolean("en", true))
        "Style" -> ActionOp.ApplyLayerStyle(o.optString("nm", "Style"), o.optJSONObject("spec")?.let { styleSpecFromJson(it) } ?: LayerStyleSpec())
        "Blend" -> ActionOp.SetTopBlendMode(runCatching { BlendMode.valueOf(o.optString("bm")) }.getOrDefault(BlendMode.NORMAL), o.optDouble("op", 1.0).toFloat())
        "Opct" -> ActionOp.SetLayerOpacity(o.optDouble("op", 1.0).toFloat())
        "Solid" -> ActionOp.AddSolidColorLayer(o.optInt("c", 0xFF000000.toInt()), o.optDouble("op", 0.35).toFloat(), runCatching { BlendMode.valueOf(o.optString("bm")) }.getOrDefault(BlendMode.NORMAL))
        "Blank" -> ActionOp.AddBlankLayer(o.optString("nm", "Layer"))
        "Dup" -> ActionOp.DuplicateLayer(o.optString("suf", "Copy"))
        "Flip" -> ActionOp.FlipLayer(o.optBoolean("h", true))
        "Merge" -> ActionOp.MergeDown
        "Rename" -> ActionOp.RenameLayer(o.optString("nm", "Layer"))
        "Del" -> ActionOp.DeleteLayer(o.optString("nm", "").takeIf { it.isNotBlank() })
        "Move" -> ActionOp.MoveLayerOrder(o.optInt("d", 1))
        "Vis" -> ActionOp.SetLayerVisibility(o.optBoolean("v", true))
        "Lock" -> ActionOp.SetLayerLock(o.optBoolean("v", false))
        "Tr" -> ActionOp.TransformLayer(
            o.optInt("ox", 0), o.optInt("oy", 0),
            o.optDouble("sx", 1.0).toFloat(), o.optDouble("sy", 1.0).toFloat(),
            o.optDouble("rot", 0.0).toFloat()
        )
        "Resize" -> ActionOp.ResizeDocument(o.optInt("w", 1080), o.optInt("h", 1440), o.optBoolean("cv", false))
        "Crop" -> ActionOp.CropNormalized(
            o.optDouble("l", 0.0).toFloat(), o.optDouble("tp", 0.0).toFloat(),
            o.optDouble("r", 1.0).toFloat(), o.optDouble("b", 1.0).toFloat()
        )
        "RotDoc" -> ActionOp.RotateDocument(o.optDouble("a", 90.0).toFloat())
        "Blur" -> ActionOp.GaussianBlur(o.optDouble("r", 6.0).toFloat())
        "Sharp" -> ActionOp.Sharpen(o.optDouble("a", 0.2).toFloat())
        "Levels" -> ActionOp.LevelsAdjust(o.optDouble("g", 1.0).toFloat(), o.optDouble("bp", 0.0).toFloat(), o.optDouble("wp", 1.0).toFloat())
        "ColBal" -> ActionOp.ColorBalanceAdjust(o.optDouble("cr", 0.0).toFloat(), o.optDouble("mg", 0.0).toFloat(), o.optDouble("yb", 0.0).toFloat())
        "HueSat" -> ActionOp.HueSaturationAdjust(o.optDouble("h", 0.0).toFloat(), o.optDouble("s", 0.0).toFloat(), o.optDouble("l", 0.0).toFloat())
        "Fill" -> ActionOp.FillColor(o.optInt("c", 0xFF000000.toInt()), o.optDouble("op", 1.0).toFloat())
        "Sel" -> ActionOp.SelectOp(
            runCatching { SelectionShape.valueOf(o.optString("sh")) }.getOrDefault(SelectionShape.ALL),
            o.optBoolean("clr", false),
            polygonNormFromJson(o.optJSONArray("poly"))
        )
        "Text" -> ActionOp.AddTextOp(o.optString("tx", "Teks"), o.optDouble("sz", 64.0).toFloat(), o.optInt("c", 0xFF111214.toInt()))
        "ClrR" -> ActionOp.ColorRangeSelect(o.optString("tn", "Hghl"), o.optInt("lm", 200), o.optInt("fz", 20))
        "ModSel" -> ActionOp.ModifySelection(o.optDouble("d", 2.0).toFloat())
        "InvSel" -> ActionOp.InvertSelection
        "Wand" -> ActionOp.MagicWandSelect(o.optDouble("x", 0.0).toFloat(), o.optDouble("y", 0.0).toFloat(), o.optInt("tl", 16))
        "DelSel" -> ActionOp.DeleteSelectionOrLayer
        "CAF" -> ActionOp.ContentAwareFill(o.optBoolean("all", false))
        "CnvS" -> ActionOp.CanvasSizeAdjust(o.optInt("dw", 0), o.optInt("dh", 0), o.optBoolean("rel", true), o.optInt("c", 0))
        "SelLyr" -> ActionOp.SelectLayerByName(o.optString("nm", ""), o.optBoolean("add", false))
        "CpLyr" -> ActionOp.LayerViaCopy
        "Algn" -> ActionOp.AlignLayer(o.optString("a", "AdCH"))
        "Adj" -> ActionOp.ApplyAdjustmentLayer(
            AdjustmentParams(
                exposure = o.optDouble("exp", 0.0).toFloat(),
                contrast = o.optDouble("ct", 0.0).toFloat(),
                highlights = o.optDouble("hl", 0.0).toFloat(),
                shadows = o.optDouble("sh", 0.0).toFloat(),
                temperature = o.optDouble("tmp", 0.0).toFloat(),
                tint = o.optDouble("tnt", 0.0).toFloat(),
                saturation = o.optDouble("sat", 0.0).toFloat(),
                vibrance = o.optDouble("vib", 0.0).toFloat(),
                grain = o.optDouble("gr", 0.0).toFloat(),
                vignette = o.optDouble("vg", 0.0).toFloat(),
                blackAndWhite = o.optBoolean("bw", false),
                invert = o.optBoolean("inv", false),
                lutId = o.optString("lut", "").takeIf { it.isNotBlank() },
                lutIntensity = o.optDouble("luti", 0.75).toFloat(),
                rgbCurve = curvesFromJson(o.optJSONArray("rgb")) ?: AdjustmentParams.defaultCurve(),
                redCurve = curvesFromJson(o.optJSONArray("r")) ?: AdjustmentParams.defaultCurve(),
                greenCurve = curvesFromJson(o.optJSONArray("g")) ?: AdjustmentParams.defaultCurve(),
                blueCurve = curvesFromJson(o.optJSONArray("b")) ?: AdjustmentParams.defaultCurve()
            )
        )
        "Stk" -> ActionOp.RecordedBrushStroke(o.optString("bn", "Kuas"), o.optInt("pc", 0), o.optBoolean("er", false), o.optBoolean("sm", false))
        "Rtc" -> ActionOp.RecordedRetouchStroke(o.optString("tn", "Retouch"), o.optInt("pc", 0))
        "Img" -> ActionOp.ImportImageLayer(
            o.optString("src", ""),
            o.optDouble("l", 0.0).toFloat(),
            o.optDouble("tp", 0.0).toFloat(),
            o.optDouble("w", 0.0).toFloat(),
            o.optDouble("h", 0.0).toFloat(),
            o.optDouble("sc", 1.0).toFloat(),
            o.optDouble("rot", 0.0).toFloat()
        )
        else -> ActionOp.UnsupportedAdobeStep(o.optString("ev", "raw "), o.optString("rs", "Operasi tidak didukung"))
    }

    // ------------------------------------------------------------------
    // Brush Library Load / Save / Export (JSON)
    // ------------------------------------------------------------------
    fun saveBrushes(context: Context, brushes: List<BrushTipPreset>) {
        runCatching {
            val arr = JSONArray()
            brushes.forEach { arr.put(brushToJson(it)) }
            File(libDir(context), BRUSHES_FILE).writeText(arr.toString())
        }
    }

    fun loadBrushes(context: Context): List<BrushTipPreset>? {
        val file = File(libDir(context), BRUSHES_FILE)
        if (!file.exists()) return null
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) add(brushFromJson(arr.getJSONObject(i)))
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun serializeBrushesJson(brushes: List<BrushTipPreset>): String = JSONObject().apply {
        put("format", "kroma-brushes-v1")
        put("brushes", JSONArray().apply { brushes.forEach { put(brushToJson(it)) } })
    }.toString(2)

    fun looksLikeBrushJson(raw: String): Boolean {
        val t = raw.trim()
        return t.contains("\"kroma-brushes-v1\"") || t.contains("\"diameterPx\"")
    }

    fun deserializeBrushesJson(raw: String): Result<List<BrushTipPreset>> = runCatching {
        val t = raw.trim()
        val arr = when {
            t.startsWith("[") -> JSONArray(t)
            else -> {
                val root = JSONObject(t)
                when {
                    root.has("brushes") -> root.getJSONArray("brushes")
                    root.has("diameterPx") -> JSONArray().put(root)
                    else -> throw IllegalArgumentException("JSON tidak berisi data kuas yang valid.")
                }
            }
        }
        val list = buildList {
            for (i in 0 until arr.length()) {
                add(brushFromJson(arr.getJSONObject(i)))
            }
        }
        require(list.isNotEmpty()) { "Daftar kuas kosong." }
        list
    }

    private fun brushToJson(b: BrushTipPreset): JSONObject = JSONObject().apply {
        put("id", b.id)
        put("name", b.name)
        put("diameterPx", b.diameterPx.toDouble())
        put("hardness", b.hardness.toDouble())
        put("spacing", b.spacing.toDouble())
        put("opacity", b.opacity.toDouble())
        put("scatter", b.scatter.toDouble())
        put("tier", b.tier.name)
        put("source", b.source)
        put("category", b.category)
        put("styleKind", b.styleKind.name)
        put("aspectRatio", b.aspectRatio.toDouble())
        put("nibAngleDeg", b.nibAngleDeg.toDouble())
        put("taperAmount", b.taperAmount.toDouble())
        put("grainStrength", b.grainStrength.toDouble())
        put("bleedAmount", b.bleedAmount.toDouble())
        put("isBuiltIn", b.isBuiltIn)
        put("advanced", advancedToJson(b.advanced))
    }

    private fun brushFromJson(o: JSONObject): BrushTipPreset = BrushTipPreset(
        id = o.optString("id").ifBlank { "brush_${java.util.UUID.randomUUID().toString().take(8)}" },
        name = o.optString("name", "Kuas").ifBlank { "Kuas" },
        diameterPx = o.optDouble("diameterPx", 24.0).toFloat().coerceIn(1f, 200f),
        hardness = o.optDouble("hardness", 0.5).toFloat().coerceIn(0f, 1f),
        spacing = o.optDouble("spacing", 0.12).toFloat().coerceIn(0.02f, 1f),
        opacity = o.optDouble("opacity", 0.9).toFloat().coerceIn(0.05f, 1f),
        scatter = o.optDouble("scatter", 0.0).toFloat().coerceIn(0f, 1f),
        tier = runCatching { CompatibilityTier.valueOf(o.optString("tier")) }.getOrDefault(CompatibilityTier.NATIVE_GPU),
        source = o.optString("source", "JSON"),
        category = o.optString("category", "Kustom").ifBlank { "Kustom" },
        styleKind = runCatching { BrushStyleKind.valueOf(o.optString("styleKind", "SMOOTH_PEN")) }.getOrDefault(BrushStyleKind.SMOOTH_PEN),
        aspectRatio = o.optDouble("aspectRatio", 1.0).toFloat().coerceIn(0.15f, 1f),
        nibAngleDeg = o.optDouble("nibAngleDeg", 38.0).toFloat().coerceIn(-90f, 90f),
        taperAmount = o.optDouble("taperAmount", 0.0).toFloat().coerceIn(0f, 1f),
        grainStrength = o.optDouble("grainStrength", 0.0).toFloat().coerceIn(0f, 1f),
        bleedAmount = o.optDouble("bleedAmount", 0.0).toFloat().coerceIn(0f, 1f),
        isBuiltIn = o.optBoolean("isBuiltIn", false),
        advanced = o.optJSONObject("advanced")?.let(::advancedFromJson) ?: com.example.engine.model.BrushAdvancedSettings.DEFAULT
    )

    private fun advancedToJson(a: com.example.engine.model.BrushAdvancedSettings): JSONObject = JSONObject().apply {
        put("startThickness", a.startThickness.toDouble())
        put("endThickness", a.endThickness.toDouble())
        put("startOpacity", a.startOpacity.toDouble())
        put("endOpacity", a.endOpacity.toDouble())
        put("fadeInLength", a.fadeInLength.toDouble())
        put("fadeOutLength", a.fadeOutLength.toDouble())
        put("forceFadeEnd", a.forceFadeEnd)
        put("blurAmount", a.blurAmount.toDouble())
        put("blurStart", a.blurStart.toDouble())
        put("blurMid", a.blurMid.toDouble())
        put("blurEnd", a.blurEnd.toDouble())
        put("blurJitter", a.blurJitter.toDouble())
        put("customForceFade", a.customForceFade)
        put("forceFadeEnabled", a.forceFadeEnabled)
        put("customFadeInPct", a.customFadeInPct.toDouble())
        put("customFadeOutPct", a.customFadeOutPct.toDouble())
        put("patternOpacity", a.patternOpacity.toDouble())
        put("saturateOpacity", a.saturateOpacity)
        put("lowerOpacity", a.lowerOpacity)
        put("followRotation", a.followRotation)
        put("antialias", a.antialias)
        put("dotAmount", a.dotAmount.toDouble())
        put("addOpacity", a.addOpacity)
        put("constantOpacity", a.constantOpacity)
        put("spacingUnder3px", a.spacingUnder3px)
        put("maxSpacingPx", a.maxSpacingPx.toDouble())
        put("verticalJitterLock", a.verticalJitterLock)
        put("thicknessJitter", a.thicknessJitter.toDouble())
        put("opacityJitter", a.opacityJitter.toDouble())
        put("spacingJitter", a.spacingJitter.toDouble())
        put("angleJitter", a.angleJitter.toDouble())
        put("jitterColorEnabled", a.jitterColorEnabled)
        put("jitterColorArgb", a.jitterColorArgb)
        put("brightnessJitter", a.brightnessJitter.toDouble())
        put("scatterEnabled", a.scatterEnabled)
        put("particleSizePct", a.particleSizePct.toDouble())
        put("particleDensity", a.particleDensity)
        put("particleDeviation", a.particleDeviation.toDouble())
        put("angleFromCenter", a.angleFromCenter)
        put("strokeMode", a.strokeMode.name)
        put("separateStrokes", a.separateStrokes)
        put("texturePattern", a.texturePattern.name)
        put("textureOpacity", a.textureOpacity.toDouble())
        put("textureThreshold", a.textureThreshold.toDouble())
        put("textureAbsoluteSize", a.textureAbsoluteSize)
        put("textureScale", a.textureScale.toDouble())
        put("textureAngleDeg", a.textureAngleDeg.toDouble())
        put("textureMoving", a.textureMoving)
        put("textureAntialias", a.textureAntialias)
        put("textureInvert", a.textureInvert)
        put("speedThickness", a.speedThickness.toDouble())
        put("speedOpacity", a.speedOpacity.toDouble())
        put("speedBlur", a.speedBlur.toDouble())
        put("pressureThickness", a.pressureThickness.toDouble())
        put("pressureOpacity", a.pressureOpacity.toDouble())
        put("customThicknessCurve", a.customThicknessCurve)
        put("thicknessCurveMidX", a.thicknessCurveMidX.toDouble())
        put("thicknessCurveMidY", a.thicknessCurveMidY.toDouble())
        put("customOpacityCurve", a.customOpacityCurve)
        put("opacityCurveMidX", a.opacityCurveMidX.toDouble())
        put("opacityCurveMidY", a.opacityCurveMidY.toDouble())
        put("minSizePx", a.minSizePx.toDouble())
        put("maxSizePx", a.maxSizePx.toDouble())
        put("blendMode", a.blendMode.name)
        put("disableStrokePrediction", a.disableStrokePrediction)
        put("customStabilizer", a.customStabilizer)
    }

    private fun advancedFromJson(o: JSONObject): com.example.engine.model.BrushAdvancedSettings =
        com.example.engine.model.BrushAdvancedSettings(
            startThickness = o.optDouble("startThickness", 0.0).toFloat().coerceIn(0f, 1f),
            endThickness = o.optDouble("endThickness", 0.0).toFloat().coerceIn(0f, 1f),
            startOpacity = o.optDouble("startOpacity", 1.0).toFloat().coerceIn(0f, 1f),
            endOpacity = o.optDouble("endOpacity", 1.0).toFloat().coerceIn(0f, 1f),
            fadeInLength = o.optDouble("fadeInLength", 0.4).toFloat().coerceIn(0f, 1f),
            fadeOutLength = o.optDouble("fadeOutLength", 0.4).toFloat().coerceIn(0f, 1f),
            forceFadeEnd = o.optBoolean("forceFadeEnd", false),
            blurAmount = o.optDouble("blurAmount", 0.0).toFloat().coerceIn(0f, 1f),
            blurStart = o.optDouble("blurStart", 0.0).toFloat().coerceIn(0f, 1f),
            blurMid = o.optDouble("blurMid", 0.0).toFloat().coerceIn(0f, 1f),
            blurEnd = o.optDouble("blurEnd", 0.0).toFloat().coerceIn(0f, 1f),
            blurJitter = o.optDouble("blurJitter", 0.0).toFloat().coerceIn(0f, 1f),
            customForceFade = o.optBoolean("customForceFade", false),
            forceFadeEnabled = o.optBoolean("forceFadeEnabled", false),
            customFadeInPct = o.optDouble("customFadeInPct", 0.4).toFloat().coerceIn(0f, 1f),
            customFadeOutPct = o.optDouble("customFadeOutPct", 0.4).toFloat().coerceIn(0f, 1f),
            patternOpacity = o.optDouble("patternOpacity", 1.0).toFloat().coerceIn(0.05f, 1f),
            saturateOpacity = o.optBoolean("saturateOpacity", false),
            lowerOpacity = o.optBoolean("lowerOpacity", false),
            followRotation = o.optBoolean("followRotation", false),
            antialias = o.optBoolean("antialias", true),
            dotAmount = o.optDouble("dotAmount", 0.0).toFloat().coerceIn(0f, 1f),
            addOpacity = o.optBoolean("addOpacity", false),
            constantOpacity = o.optBoolean("constantOpacity", false),
            spacingUnder3px = o.optBoolean("spacingUnder3px", false),
            maxSpacingPx = o.optDouble("maxSpacingPx", 10.0).toFloat().coerceIn(1f, 60f),
            verticalJitterLock = o.optBoolean("verticalJitterLock", false),
            thicknessJitter = o.optDouble("thicknessJitter", 0.0).toFloat().coerceIn(0f, 1f),
            opacityJitter = o.optDouble("opacityJitter", 0.0).toFloat().coerceIn(0f, 1f),
            spacingJitter = o.optDouble("spacingJitter", 0.0).toFloat().coerceIn(0f, 1f),
            angleJitter = o.optDouble("angleJitter", 0.0).toFloat().coerceIn(0f, 1f),
            jitterColorEnabled = o.optBoolean("jitterColorEnabled", false),
            jitterColorArgb = o.optInt("jitterColorArgb", android.graphics.Color.BLACK),
            brightnessJitter = o.optDouble("brightnessJitter", 0.0).toFloat().coerceIn(0f, 1f),
            scatterEnabled = o.optBoolean("scatterEnabled", false),
            particleSizePct = o.optDouble("particleSizePct", 0.05).toFloat().coerceIn(0.01f, 1f),
            particleDensity = o.optInt("particleDensity", 5).coerceIn(1, 20),
            particleDeviation = o.optDouble("particleDeviation", 0.0).toFloat().coerceIn(0f, 1f),
            angleFromCenter = o.optBoolean("angleFromCenter", false),
            strokeMode = runCatching { com.example.engine.model.BrushStrokeMode.valueOf(o.optString("strokeMode")) }.getOrDefault(com.example.engine.model.BrushStrokeMode.MONO),
            separateStrokes = o.optBoolean("separateStrokes", true),
            texturePattern = runCatching { com.example.engine.model.BrushTexturePattern.valueOf(o.optString("texturePattern")) }.getOrDefault(com.example.engine.model.BrushTexturePattern.NONE),
            textureOpacity = o.optDouble("textureOpacity", 0.0).toFloat().coerceIn(0f, 1f),
            textureThreshold = o.optDouble("textureThreshold", 0.0).toFloat().coerceIn(0f, 1f),
            textureAbsoluteSize = o.optBoolean("textureAbsoluteSize", false),
            textureScale = o.optDouble("textureScale", 1.0).toFloat().coerceIn(0.25f, 3f),
            textureAngleDeg = o.optDouble("textureAngleDeg", 0.0).toFloat().coerceIn(-180f, 180f),
            textureMoving = o.optBoolean("textureMoving", false),
            textureAntialias = o.optBoolean("textureAntialias", true),
            textureInvert = o.optBoolean("textureInvert", false),
            speedThickness = o.optDouble("speedThickness", 0.0).toFloat().coerceIn(-1f, 1f),
            speedOpacity = o.optDouble("speedOpacity", 0.0).toFloat().coerceIn(-1f, 1f),
            speedBlur = o.optDouble("speedBlur", 0.0).toFloat().coerceIn(-1f, 1f),
            pressureThickness = o.optDouble("pressureThickness", 0.75).toFloat().coerceIn(-1f, 1f),
            pressureOpacity = o.optDouble("pressureOpacity", 0.0).toFloat().coerceIn(-1f, 1f),
            customThicknessCurve = o.optBoolean("customThicknessCurve", false),
            thicknessCurveMidX = o.optDouble("thicknessCurveMidX", 0.5).toFloat().coerceIn(0.05f, 0.95f),
            thicknessCurveMidY = o.optDouble("thicknessCurveMidY", 0.5).toFloat().coerceIn(0f, 1f),
            customOpacityCurve = o.optBoolean("customOpacityCurve", false),
            opacityCurveMidX = o.optDouble("opacityCurveMidX", 0.5).toFloat().coerceIn(0.05f, 0.95f),
            opacityCurveMidY = o.optDouble("opacityCurveMidY", 0.5).toFloat().coerceIn(0f, 1f),
            minSizePx = o.optDouble("minSizePx", 0.5).toFloat().coerceIn(0.3f, 20f),
            maxSizePx = o.optDouble("maxSizePx", 100.0).toFloat().coerceIn(10f, 200f),
            blendMode = runCatching { com.example.engine.model.BrushBlendModeOption.valueOf(o.optString("blendMode")) }.getOrDefault(com.example.engine.model.BrushBlendModeOption.NORMAL),
            disableStrokePrediction = o.optBoolean("disableStrokePrediction", false),
            customStabilizer = o.optBoolean("customStabilizer", false)
        )
}
