package com.example.engine.data

import android.content.Context
import com.example.engine.model.TextAlignMode
import com.example.engine.model.TextFontOption
import com.example.engine.model.TextOrientation
import com.example.engine.text.TextManagementState
import com.example.engine.text.TextScriptEngine
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextScriptSettings
import com.example.engine.text.TextShortcutBindings
import com.example.engine.text.TextStyleFolder
import com.example.engine.text.TextStylePreset
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local offline persistence & JSON/TXT import-export repository for the Text Management System.
 * Stores script text, processed queue flags, prefixes, hierarchical style folders, text style
 * presets, and user shortcuts via SharedPreferences.
 */
object TextManagementRepository {

    private const val PREFS_NAME = "kroma_text_mgmt_v1"
    private const val KEY_STATE_JSON = "state_json"

    fun builtInFolders(): List<TextStyleFolder> = listOf(
        TextStyleFolder(id = "fld_dialog", name = "Dialog", parentId = null, sortOrder = 0),
        TextStyleFolder(id = "fld_dialog_std", name = "Utama", parentId = "fld_dialog", sortOrder = 1),
        TextStyleFolder(id = "fld_fx", name = "Ekspresi & SFX", parentId = null, sortOrder = 2),
        TextStyleFolder(id = "fld_narration", name = "Narasi & Catatan", parentId = null, sortOrder = 3)
    )

    fun builtInStyles(): List<TextStylePreset> = listOf(
        TextStylePreset(
            id = "sty_reg",
            name = "Regular Dialog",
            folderId = "fld_dialog_std",
            sortOrder = 0,
            assignedPrefix = "REG:",
            fontOption = TextFontOption.COMIC,
            fontWeight = 600,
            fontSizePx = 52f,
            lineHeightMul = 1.14f,
            align = TextAlignMode.CENTER,
            textColor = 0xFF111214.toInt()
        ),
        TextStylePreset(
            id = "sty_thought",
            name = "Thought",
            folderId = "fld_dialog_std",
            sortOrder = 1,
            assignedPrefix = "THOUGHT:",
            fontOption = TextFontOption.COMIC,
            fontWeight = 500,
            fontSizePx = 48f,
            italic = true,
            lineHeightMul = 1.16f,
            align = TextAlignMode.CENTER,
            textColor = 0xFF22262E.toInt()
        ),
        TextStylePreset(
            id = "sty_quote",
            name = "Dialog Khusus",
            folderId = "fld_dialog",
            sortOrder = 2,
            assignedPrefix = "\"\":",
            fontOption = TextFontOption.SERIF,
            fontWeight = 600,
            fontSizePx = 50f,
            italic = true,
            align = TextAlignMode.CENTER,
            textColor = 0xFF1A1D24.toInt()
        ),
        TextStylePreset(
            id = "sty_shout",
            name = "Shout",
            folderId = "fld_fx",
            sortOrder = 3,
            assignedPrefix = "SHOUT:",
            fontOption = TextFontOption.SANS_BOLD,
            fontWeight = 900,
            fontSizePx = 68f,
            bold = true,
            lineHeightMul = 1.04f,
            align = TextAlignMode.CENTER,
            textColor = 0xFF111214.toInt(),
            strokeWidthPx = 4f,
            strokeColor = 0xFFFFFFFF.toInt()
        ),
        TextStylePreset(
            id = "sty_sfx",
            name = "SFX",
            folderId = "fld_fx",
            sortOrder = 4,
            assignedPrefix = "SFX:",
            fontOption = TextFontOption.SANS_BOLD,
            fontWeight = 900,
            fontSizePx = 82f,
            bold = true,
            italic = true,
            tracking = 0.04f,
            align = TextAlignMode.CENTER,
            textColor = 0xFFD45C48.toInt(),
            strokeWidthPx = 6f,
            strokeColor = 0xFFFFFFFF.toInt(),
            shadowEnabled = true,
            shadowColor = 0x99000000.toInt(),
            shadowBlurPx = 8f
        ),
        TextStylePreset(
            id = "sty_expr",
            name = "Ekspresi ()",
            folderId = "fld_fx",
            sortOrder = 5,
            assignedPrefix = "():",
            fontOption = TextFontOption.SANS,
            fontWeight = 500,
            fontSizePx = 42f,
            italic = true,
            align = TextAlignMode.CENTER,
            textColor = 0xFF4A4E58.toInt()
        ),
        TextStylePreset(
            id = "sty_narration",
            name = "Narration",
            folderId = "fld_narration",
            sortOrder = 6,
            assignedPrefix = "NARRATION:",
            fontOption = TextFontOption.SERIF,
            fontWeight = 600,
            fontSizePx = 48f,
            lineHeightMul = 1.2f,
            align = TextAlignMode.LEFT,
            textColor = 0xFF111214.toInt(),
            bgEnabled = true,
            bgColor = 0xFFF7F4EC.toInt(),
            bgAlpha = 0.96f,
            bgCornerRadiusPx = 6f,
            bgPaddingPx = 22f,
            bgBorderWidthPx = 3f,
            bgBorderColor = 0xFF111214.toInt()
        ),
        TextStylePreset(
            id = "sty_status",
            name = "Keterangan Situasi",
            folderId = "fld_narration",
            sortOrder = 7,
            assignedPrefix = "ST:",
            fontOption = TextFontOption.MONO,
            fontWeight = 600,
            fontSizePx = 44f,
            align = TextAlignMode.CENTER,
            textColor = 0xFFFFFFFF.toInt(),
            strokeWidthPx = 4f,
            strokeColor = 0xFF111214.toInt()
        )
    )

    fun builtInPrefixes(): List<TextScriptPrefix> = listOf(
        TextScriptPrefix(id = "pfx_reg", prefix = "REG:", styleId = "sty_reg", colorArgb = 0xFF5C9276.toInt(), description = "Dialog biasa"),
        TextScriptPrefix(id = "pfx_thought", prefix = "THOUGHT:", styleId = "sty_thought", colorArgb = 0xFF5888AC.toInt(), description = "Pikiran dalam hati"),
        TextScriptPrefix(id = "pfx_sfx", prefix = "SFX:", styleId = "sty_sfx", colorArgb = 0xFFD45C48.toInt(), description = "Efek suara"),
        TextScriptPrefix(id = "pfx_shout", prefix = "SHOUT:", styleId = "sty_shout", colorArgb = 0xFFD99B26.toInt(), description = "Teriakan"),
        TextScriptPrefix(id = "pfx_narration", prefix = "NARRATION:", styleId = "sty_narration", colorArgb = 0xFF9C7EC9.toInt(), description = "Narasi kotak"),
        TextScriptPrefix(id = "pfx_expr", prefix = "():", styleId = "sty_expr", colorArgb = 0xFF7A808A.toInt(), description = "Ekspresi karakter"),
        TextScriptPrefix(id = "pfx_st", prefix = "ST:", styleId = "sty_status", colorArgb = 0xFF3E9E9E.toInt(), description = "Keterangan situasi"),
        TextScriptPrefix(id = "pfx_quote", prefix = "\"\":", styleId = "sty_quote", colorArgb = 0xFFC27A48.toInt(), description = "Dialog khusus"),
        TextScriptPrefix(id = "pfx_comment", prefix = "//", styleId = null, colorArgb = 0xFF6B707A.toInt(), ignored = true, description = "Catatan (diabaikan)")
    )

    fun defaultState(): TextManagementState {
        val prefixes = builtInPrefixes()
        val folders = builtInFolders()
        val styles = builtInStyles()
        val settings = TextScriptSettings(defaultStyleId = "sty_reg")
        return TextManagementState(
            fullScriptText = "",
            prefixes = prefixes,
            styleFolders = folders,
            stylePresets = styles,
            settings = settings
        )
    }

    fun load(context: Context): TextManagementState {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_STATE_JSON, null)
            ?: return defaultState()
        return deserializeStateJson(raw).getOrElse { defaultState() }
    }

    fun save(context: Context, state: TextManagementState) {
        val encoded = serializeStateJson(state)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_STATE_JSON, encoded)
            .apply()
    }

    fun serializeStateJson(state: TextManagementState): String = JSONObject().apply {
        put("version", 1)
        put("fullScriptText", state.fullScriptText)
        put("activePageNumber", state.activePageNumber)
        put("activeLineIndex", state.activeLineIndex)
        put("selectedFolderId", state.selectedFolderId ?: "")
        put("processedIndices", JSONArray().apply {
            state.lines.filter { it.processed }.forEach { line ->
                put(JSONObject().apply {
                    put("idx", line.index)
                    put("raw", line.rawText)
                })
            }
        })
        put("prefixes", serializePrefixes(state.prefixes))
        put("folders", serializeFolders(state.styleFolders))
        put("styles", serializeStyles(state.stylePresets))
        put("settings", serializeSettings(state.settings))
    }.toString()

    fun deserializeStateJson(raw: String): Result<TextManagementState> = runCatching {
        val root = JSONObject(raw)
        val fullScript = root.optString("fullScriptText", "")
        val prefixes = root.optJSONArray("prefixes")?.let { parsePrefixes(it) }?.takeIf { it.isNotEmpty() } ?: builtInPrefixes()
        val folders = root.optJSONArray("folders")?.let { parseFolders(it) } ?: builtInFolders()
        val styles = root.optJSONArray("styles")?.let { parseStyles(it) }?.takeIf { it.isNotEmpty() } ?: builtInStyles()
        val settings = root.optJSONObject("settings")?.let { parseSettings(it) } ?: TextScriptSettings(defaultStyleId = styles.firstOrNull()?.id)
        val prevProcessed = mutableMapOf<Int, Pair<String, Boolean>>()
        root.optJSONArray("processedIndices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                prevProcessed[o.optInt("idx", -1)] = o.optString("raw", "") to true
            }
        }
        val preservePage = root.optInt("activePageNumber", 1)
        val preserveLine = root.optInt("activeLineIndex", -1)
        val (lines, pages, activePair) = TextScriptEngine.parseScript(
            rawScript = fullScript,
            prefixes = prefixes,
            styles = styles,
            settings = settings,
            previousProcessedRawByIdx = prevProcessed,
            preservePageNumber = preservePage,
            preserveLineIndex = preserveLine
        )
        TextManagementState(
            fullScriptText = fullScript,
            lines = lines,
            pages = pages,
            activePageNumber = activePair.first,
            activeLineIndex = activePair.second,
            prefixes = prefixes,
            styleFolders = folders,
            stylePresets = styles,
            selectedFolderId = root.optString("selectedFolderId", "").ifBlank { null },
            settings = settings
        )
    }

    /** Exports folders, style presets, and linked prefixes as portable JSON. */
    fun exportStylesJson(
        folders: List<TextStyleFolder>,
        styles: List<TextStylePreset>,
        prefixes: List<TextScriptPrefix>
    ): String = JSONObject().apply {
        put("format", "kroma_text_styles_v1")
        put("folders", serializeFolders(folders))
        put("styles", serializeStyles(styles))
        put("prefixes", serializePrefixes(prefixes))
    }.toString(2)

    /** Imports folders, style presets, and optional prefixes from JSON. */
    fun importStylesJson(raw: String): Result<Triple<List<TextStyleFolder>, List<TextStylePreset>, List<TextScriptPrefix>>> = runCatching {
        val root = JSONObject(raw)
        val folders = root.optJSONArray("folders")?.let { parseFolders(it) }.orEmpty()
        val styles = root.optJSONArray("styles")?.let { parseStyles(it) }.orEmpty()
        val prefixes = root.optJSONArray("prefixes")?.let { parsePrefixes(it) }.orEmpty()
        require(styles.isNotEmpty() || folders.isNotEmpty()) { "File JSON tidak berisi data Text Styles yang valid." }
        Triple(folders, styles, prefixes)
    }

    private fun serializePrefixes(list: List<TextScriptPrefix>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().apply {
                put("id", p.id)
                put("prefix", p.prefix)
                put("styleId", p.styleId ?: "")
                put("color", p.colorArgb)
                put("enabled", p.enabled)
                put("ignored", p.ignored)
                put("desc", p.description)
            })
        }
    }

    private fun parsePrefixes(arr: JSONArray): List<TextScriptPrefix> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val prefix = o.optString("prefix", "")
            if (prefix.isBlank()) continue
            add(
                TextScriptPrefix(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    prefix = prefix,
                    styleId = o.optString("styleId", "").ifBlank { null },
                    colorArgb = o.optInt("color", 0xFFD99B26.toInt()),
                    enabled = o.optBoolean("enabled", true),
                    ignored = o.optBoolean("ignored", false),
                    description = o.optString("desc", "")
                )
            )
        }
    }

    private fun serializeFolders(list: List<TextStyleFolder>): JSONArray = JSONArray().apply {
        list.forEach { f ->
            put(JSONObject().apply {
                put("id", f.id)
                put("name", f.name)
                put("parentId", f.parentId ?: "")
                put("order", f.sortOrder)
            })
        }
    }

    private fun parseFolders(arr: JSONArray): List<TextStyleFolder> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            if (name.isBlank()) continue
            add(
                TextStyleFolder(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = name,
                    parentId = o.optString("parentId", "").ifBlank { null },
                    sortOrder = o.optInt("order", i)
                )
            )
        }
    }

    private fun serializeStyles(list: List<TextStylePreset>): JSONArray = JSONArray().apply {
        list.forEach { s ->
            put(JSONObject().apply {
                put("id", s.id)
                put("name", s.name)
                put("folderId", s.folderId ?: "")
                put("order", s.sortOrder)
                put("pfx", s.assignedPrefix)
                put("fontOpt", s.fontOption.name)
                put("cFontId", s.customFontId ?: "")
                put("cFontName", s.customFontName ?: "")
                put("weight", s.fontWeight)
                put("size", s.fontSizePx.toDouble())
                put("lh", s.lineHeightMul.toDouble())
                put("kern", s.kerning.toDouble())
                put("track", s.tracking.toDouble())
                put("sx", s.horizontalScale.toDouble())
                put("sy", s.verticalScale.toDouble())
                put("align", s.align.name)
                put("base", s.baselineShiftPx.toDouble())
                put("color", s.textColor)
                put("stW", s.strokeWidthPx.toDouble())
                put("stC", s.strokeColor)
                put("b", s.bold)
                put("i", s.italic)
                put("u", s.underline)
                put("s", s.strikethrough)
                put("aa", s.antiAlias)
                put("dir", s.orientation.name)
                put("lig", s.ligatures)
                put("shEn", s.shadowEnabled)
                put("shC", s.shadowColor)
                put("shB", s.shadowBlurPx.toDouble())
                put("shX", s.shadowOffsetX.toDouble())
                put("shY", s.shadowOffsetY.toDouble())
                put("bgEn", s.bgEnabled)
                put("bgC", s.bgColor)
                put("bgA", s.bgAlpha.toDouble())
                put("bgR", s.bgCornerRadiusPx.toDouble())
                put("bgP", s.bgPaddingPx.toDouble())
                put("bgBW", s.bgBorderWidthPx.toDouble())
                put("bgBC", s.bgBorderColor)
            })
        }
    }

    private fun parseStyles(arr: JSONArray): List<TextStylePreset> = buildList {
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            if (name.isBlank()) continue
            add(
                TextStylePreset(
                    id = o.optString("id").ifBlank { java.util.UUID.randomUUID().toString() },
                    name = name,
                    folderId = o.optString("folderId", "").ifBlank { null },
                    sortOrder = o.optInt("order", i),
                    assignedPrefix = o.optString("pfx", ""),
                    fontOption = runCatching { TextFontOption.valueOf(o.optString("fontOpt", "COMIC")) }.getOrDefault(TextFontOption.COMIC),
                    customFontId = o.optString("cFontId", "").ifBlank { null },
                    customFontName = o.optString("cFontName", "").ifBlank { null },
                    fontWeight = o.optInt("weight", 700),
                    fontSizePx = o.optDouble("size", 56.0).toFloat(),
                    lineHeightMul = o.optDouble("lh", 1.12).toFloat(),
                    kerning = o.optDouble("kern", 0.0).toFloat(),
                    tracking = o.optDouble("track", 0.0).toFloat(),
                    horizontalScale = o.optDouble("sx", 1.0).toFloat(),
                    verticalScale = o.optDouble("sy", 1.0).toFloat(),
                    align = runCatching { TextAlignMode.valueOf(o.optString("align", "CENTER")) }.getOrDefault(TextAlignMode.CENTER),
                    baselineShiftPx = o.optDouble("base", 0.0).toFloat(),
                    textColor = o.optInt("color", 0xFF111214.toInt()),
                    strokeWidthPx = o.optDouble("stW", 0.0).toFloat(),
                    strokeColor = o.optInt("stC", 0xFFFFFFFF.toInt()),
                    bold = o.optBoolean("b", false),
                    italic = o.optBoolean("i", false),
                    underline = o.optBoolean("u", false),
                    strikethrough = o.optBoolean("s", false),
                    antiAlias = o.optBoolean("aa", true),
                    orientation = runCatching { TextOrientation.valueOf(o.optString("dir", "HORIZONTAL")) }.getOrDefault(TextOrientation.HORIZONTAL),
                    ligatures = o.optBoolean("lig", true),
                    shadowEnabled = o.optBoolean("shEn", false),
                    shadowColor = o.optInt("shC", 0x99000000.toInt()),
                    shadowBlurPx = o.optDouble("shB", 8.0).toFloat(),
                    shadowOffsetX = o.optDouble("shX", 3.0).toFloat(),
                    shadowOffsetY = o.optDouble("shY", 4.0).toFloat(),
                    bgEnabled = o.optBoolean("bgEn", false),
                    bgColor = o.optInt("bgC", 0xFFFFFFFF.toInt()),
                    bgAlpha = o.optDouble("bgA", 0.96).toFloat(),
                    bgCornerRadiusPx = o.optDouble("bgR", 24.0).toFloat(),
                    bgPaddingPx = o.optDouble("bgP", 20.0).toFloat(),
                    bgBorderWidthPx = o.optDouble("bgBW", 0.0).toFloat(),
                    bgBorderColor = o.optInt("bgBC", 0xFF111214.toInt())
                )
            )
        }
    }

    private fun serializeSettings(s: TextScriptSettings): JSONObject = JSONObject().apply {
        put("prefixMatching", s.prefixMatchingEnabled)
        put("ignorePrefix", s.ignorePrefixEnabled)
        put("autoStyle", s.autoStyleSelection)
        put("autoInsert", s.autoTextInsertion)
        put("autoAdvance", s.autoAdvance)
        put("autoResize", s.autoResize)
        put("minFontScale", s.minFontScale.toDouble())
        put("defaultAlign", s.defaultAlign.name)
        put("defaultStyleId", s.defaultStyleId ?: "")
        put("autoSave", s.autoSaveProgress)
        put("skipBlank", s.skipBlankLines)
        put("ignoreNotes", s.ignoreTranslatorNotes)
        put("shortcuts", JSONObject().apply {
            put("next", s.shortcuts.nextLine)
            put("prev", s.shortcuts.prevLine)
            put("insert", s.shortcuts.insertActiveLine)
            put("queue", s.shortcuts.toggleQueueTab)
            put("full", s.shortcuts.openFullTextTab)
        })
    }

    private fun parseSettings(o: JSONObject): TextScriptSettings {
        val sc = o.optJSONObject("shortcuts")
        return TextScriptSettings(
            prefixMatchingEnabled = o.optBoolean("prefixMatching", true),
            ignorePrefixEnabled = o.optBoolean("ignorePrefix", true),
            autoStyleSelection = o.optBoolean("autoStyle", true),
            autoTextInsertion = o.optBoolean("autoInsert", true),
            autoAdvance = o.optBoolean("autoAdvance", true),
            autoResize = o.optBoolean("autoResize", true),
            minFontScale = o.optDouble("minFontScale", 0.55).toFloat().coerceIn(0.25f, 1f),
            defaultAlign = runCatching { TextAlignMode.valueOf(o.optString("defaultAlign", "CENTER")) }.getOrDefault(TextAlignMode.CENTER),
            defaultStyleId = o.optString("defaultStyleId", "").ifBlank { null },
            autoSaveProgress = o.optBoolean("autoSave", true),
            skipBlankLines = o.optBoolean("skipBlank", true),
            ignoreTranslatorNotes = o.optBoolean("ignoreNotes", true),
            shortcuts = TextShortcutBindings(
                nextLine = sc?.optString("next", "Ctrl+Down") ?: "Ctrl+Down",
                prevLine = sc?.optString("prev", "Ctrl+Up") ?: "Ctrl+Up",
                insertActiveLine = sc?.optString("insert", "Ctrl+Enter") ?: "Ctrl+Enter",
                toggleQueueTab = sc?.optString("queue", "Ctrl+Q") ?: "Ctrl+Q",
                openFullTextTab = sc?.optString("full", "Ctrl+E") ?: "Ctrl+E"
            )
        )
    }
}
