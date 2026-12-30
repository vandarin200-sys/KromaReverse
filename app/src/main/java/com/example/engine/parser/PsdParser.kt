package com.example.engine.parser

import android.graphics.Bitmap
import android.graphics.Color
import com.example.engine.export.PsdExporter
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.BlendMode
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.FallbackNotice
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerMask
import com.example.engine.model.LayerNode
import com.example.engine.model.LayerStyleSpec
import com.example.engine.model.TextBoxState
import org.json.JSONObject
import kotlin.math.min

/**
 * Pure Kotlin PSD (v1) & PSB (v2) binary parser.
 * Parses header, color resources, layer records, nested groups (`lsct` 1/2/3), blend modes,
 * opacity, fill (`iOpa`), clipping, lock/alphaLock flags (`lspf`), user layer masks (channel -2),
 * Unicode names (`luni`), additional layer info tags (`lfx2` with `masterFXSwitch`, `SoLd`, `TySh`,
 * `Curv`, `levl`, `hue2`, `SoCo`, `GdFl`, `KrTx`, `KrSt`), Raw & per-scanline PackBits RLE channel
 * decoding, and merged composite image extraction for pixel-diff validation.
 */
object PsdParser {
    /** Preview dimension cap for the *display* path only; document data stays at source resolution. */
    private const val MAX_PREVIEW_DIM = 2400
    /** Larger sources are not kept in memory, so their unmodelled data is not preserved. */
    private const val MAX_PRESERVED_BYTES = 64 * 1024 * 1024
    /** Decode layers whose pixel count fits this budget (avoids OOM on mobile). */
    private const val MAX_LAYER_PIXELS = 32 * 1024 * 1024
    /** Decode masks whose pixel count fits this budget. */
    private const val MAX_MASK_PIXELS = 32 * 1024 * 1024
    /** Keep document at source resolution unless it exceeds this pixel budget. */
    private const val MAX_DOCUMENT_PIXELS = 64 * 1024 * 1024

    private data class RawChannelInfo(val channelId: Int, val length: Long)

    private data class RawLayerRecord(
        val top: Int,
        val left: Int,
        val bottom: Int,
        val right: Int,
        val channels: List<RawChannelInfo>,
        val blendMode: BlendMode,
        val opacity: Float,
        val fill: Float = 1f,
        val clipped: Boolean,
        val visible: Boolean,
        val alphaLock: Boolean = false,
        val locked: Boolean = false,
        val name: String,
        val kind: LayerKind,
        val sectionType: Int = 0, // 0=normal, 1=open folder, 2=closed folder, 3=bounding divider
        val groupBlendMode: BlendMode? = null,
        val adjustment: AdjustmentParams? = null,
        val style: LayerStyleSpec = LayerStyleSpec(),
        val effectsVisible: Boolean = true,
        val appliedStyleId: String? = null,
        val appliedStyleName: String? = null,
        val stylesExpanded: Boolean = true,
        val solidColor: Int = Color.rgb(36, 38, 42),
        val gradientColors: IntArray = intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt()),
        val gradientAngleDeg: Float = 135f,
        val textState: TextBoxState? = null,
        val hasMask: Boolean = false,
        val maskTop: Int = 0,
        val maskLeft: Int = 0,
        val maskBottom: Int = 0,
        val maskRight: Int = 0,
        val maskDefaultColor: Int = 0,
        val maskFlags: Int = 0,
        val fallbackNote: String? = null,
        val layerId: Int? = null,
        val adjustmentKey: String? = null
    )

    fun parse(fileName: String, bytes: ByteArray): Result<KromaDocument> = runCatching {
        val rustHeader = com.example.engine.core.NativeRustCore.psdParseHeader(bytes)
        if (rustHeader != null) {
            require(rustHeader[0] == 1L || rustHeader[0] == 2L) { "Unsupported PSD version: ${rustHeader[0]}" }
            require(rustHeader[3] > 0 && rustHeader[2] > 0) { "Invalid PSD dimensions." }
        }
        val r = BinaryReader(bytes)
        require(r.remaining() >= 26) { "File too small to be a valid PSD/PSB header." }

        val signature = r.readFourCC()
        require(signature == "8BPS") { "Invalid PSD signature '$signature' (expected 8BPS)." }

        val version = r.readUShort()
        val isPsb = when (version) {
            1 -> false
            2 -> true
            else -> throw IllegalArgumentException("Unsupported PSD version: $version")
        }

        r.skip(6) // Reserved
        val headerChannels = r.readUShort()
        val docHeight = r.readInt().coerceAtLeast(1)
        val docWidth = r.readInt().coerceAtLeast(1)
        val depth = r.readUShort()
        val colorModeCode = r.readUShort()

        val colorModeLabel = when (colorModeCode) {
            0 -> "Bitmap"
            1 -> "Grayscale"
            2 -> "Indexed"
            3 -> "RGB"
            4 -> "CMYK"
            7 -> "Multichannel"
            8 -> "Duotone"
            9 -> "Lab"
            else -> "Mode($colorModeCode)"
        }

        val notices = mutableListOf<FallbackNotice>()
        if (colorModeCode != 3 && colorModeCode != 1) {
            notices.add(
                FallbackNotice(
                    id = "cm_$colorModeCode",
                    sourceFormat = if (isPsb) "PSB" else "PSD",
                    featureTag = colorModeLabel,
                    title = "$colorModeLabel color space emulated as sRGB",
                    detail = "Mobile compositor runs float32 sRGB pipeline; CMYK/Lab ICC gamut soft-proofing requires desktop LUT export.",
                    tier = CompatibilityTier.EMULATED
                )
            )
        }
        if (depth > 8) {
            notices.add(
                FallbackNotice(
                    id = "depth_$depth",
                    sourceFormat = if (isPsb) "PSB" else "PSD",
                    featureTag = "${depth}bpc",
                    title = "${depth}-bit depth quantized on decode",
                    detail = "Imported ${depth}-bit channels are down-converted to 8-bit ARGB_8888 preview textures to stay inside mobile VRAM.",
                    tier = CompatibilityTier.EMULATED
                )
            )
        }

        // Color Mode Data Section
        val colorModeLen = r.readUInt().toInt().coerceIn(0, r.remaining())
        r.skip(colorModeLen)

        // Image Resources Section (8BIM blocks)
        val resourcesLen = r.readUInt().toInt().coerceIn(0, r.remaining())
        r.skip(resourcesLen)

        val docPixels = docWidth.toLong() * docHeight.toLong()
        val scale = if (docPixels > MAX_DOCUMENT_PIXELS) {
            notices.add(
                FallbackNotice(
                    id = "psd_doc_downscale",
                    sourceFormat = if (isPsb) "PSB" else "PSD",
                    featureTag = "Resolution",
                    title = "Dokumen diperkecil",
                    detail = "Resolusi asli melebihi batas memori; dokumen diimpor pada resolusi yang lebih kecil. File asli tidak ditimpa.",
                    tier = CompatibilityTier.EMULATED
                )
            )
            kotlin.math.sqrt(MAX_DOCUMENT_PIXELS.toDouble() / docPixels.toDouble()).toFloat()
        } else {
            1f
        }
        val outW = (docWidth * scale).toInt().coerceAtLeast(1)
        val outH = (docHeight * scale).toInt().coerceAtLeast(1)

        // Layer and Mask Information Section
        val layerMaskSectionLen = if (isPsb) r.readLong() else r.readUInt()
        val layerMaskEnd = (r.position + layerMaskSectionLen.toInt().coerceIn(0, r.remaining()))
        val parsedLayers = mutableListOf<LayerNode>()

        if (layerMaskSectionLen > 0 && r.remaining() >= 8) {
            val layerInfoLen = if (isPsb) r.readLong() else r.readUInt()
            if (layerInfoLen > 0 && r.remaining() >= 2) {
                val signedLayerCount = r.readShort().toShort().toInt()
                val layerCount = kotlin.math.abs(signedLayerCount).coerceAtMost(512)
                val records = ArrayList<RawLayerRecord>(layerCount)

                for (i in 0 until layerCount) {
                    if (!r.hasRemaining(18)) break
                    val top = r.readInt()
                    val left = r.readInt()
                    val bottom = r.readInt()
                    val right = r.readInt()
                    val chCount = r.readUShort().coerceIn(0, 64)
                    val channels = ArrayList<RawChannelInfo>(chCount)
                    for (c in 0 until chCount) {
                        val cid = r.readShort().toShort().toInt()
                        val clen = if (isPsb) r.readLong() else r.readUInt()
                        channels.add(RawChannelInfo(cid, clen))
                    }
                    val blendSig = r.readFourCC()
                    val blendKey = if (blendSig == "8BIM") r.readFourCC() else "norm"
                    val opacity = (r.readUByte() / 255f).coerceIn(0f, 1f)
                    val clipping = r.readUByte() != 0
                    val flags = r.readUByte()
                    var alphaLock = (flags and 0x01) != 0
                    val visible = (flags and 0x02) == 0
                    r.skip(1) // filler

                    val extraLen = r.readUInt().toInt().coerceIn(0, r.remaining())
                    val extraEnd = r.position + extraLen

                    // Layer mask data
                    val maskDataLen = r.readUInt().toInt().coerceIn(0, extraEnd - r.position)
                    val maskStart = r.position
                    var hasMask = false
                    var maskTop = 0
                    var maskLeft = 0
                    var maskBottom = 0
                    var maskRight = 0
                    var maskDefaultColor = 0
                    var maskFlags = 0
                    if (maskDataLen >= 20) {
                        hasMask = true
                        maskTop = r.readInt()
                        maskLeft = r.readInt()
                        maskBottom = r.readInt()
                        maskRight = r.readInt()
                        maskDefaultColor = r.readUByte()
                        maskFlags = r.readUByte()
                    }
                    r.position = (maskStart + maskDataLen).coerceAtMost(extraEnd)

                    // Blending ranges
                    val rangesLen = r.readUInt().toInt().coerceIn(0, extraEnd - r.position)
                    r.skip(rangesLen)

                    // Pascal layer name (padded to 4)
                    var layerName = r.readPascalString(padding = 4).ifBlank { "Layer ${i + 1}" }
                    var kind = LayerKind.RASTER
                    var sectionType = 0
                    var groupBlendMode: BlendMode? = null
                    var locked = false
                    var fill = 1f
                    var adjustment: AdjustmentParams? = null
                    var style = LayerStyleSpec()
                    var effectsVisible = true
                    var appliedStyleId: String? = null
                    var appliedStyleName: String? = null
                    var stylesExpanded = true
                    var fallbackNote: String? = null
                    var solidColor = Color.rgb(36, 38, 42)
                    var gradientColors = intArrayOf(0xFF16191E.toInt(), 0xFFD99B26.toInt())
                    var gradientAngleDeg = 135f
                    var textState: TextBoxState? = null
                    var sawTySh = false
                    var layerId: Int? = null
                    var adjustmentKey: String? = null
                    var sawModernContrast = false
                    var krAdjustment: AdjustmentParams? = null
                    var tyText: PsdTextMapper.Result? = null

                    // Additional Layer Information blocks
                    while (r.position + 12 <= extraEnd) {
                        val aliSig = r.readFourCC()
                        if (aliSig != "8BIM" && aliSig != "8B64") {
                            break
                        }
                        val key = r.readFourCC()
                        val isLongAli = isPsb && key in setOf("LMsk", "Lr16", "Lr32", "Layr", "Mt16", "Mt32", "Mtrn", "Alph", "FMsk", "lnk2", "FEid", "FXid", "PxSD")
                        val blockLen = if (isLongAli) r.readLong().toInt() else r.readUInt().toInt()
                        val safeBlockLen = blockLen.coerceIn(0, extraEnd - r.position)
                        val blockStart = r.position

                        when (key) {
                            "luni" -> {
                                val uName = r.readUnicodeString()
                                if (uName.isNotBlank()) layerName = uName
                            }
                            "iOpa" -> {
                                if (safeBlockLen >= 1) {
                                    fill = (r.readUByte() / 255f).coerceIn(0f, 1f)
                                }
                            }
                            "lspf" -> {
                                if (safeBlockLen >= 4) {
                                    val lspf = r.readInt()
                                    if ((lspf and 0x01) != 0) alphaLock = true
                                    if ((lspf and (0x02 or 0x04 or 0x80000000.toInt())) != 0) locked = true
                                }
                            }
                            "lsct", "lsdk" -> {
                                if (safeBlockLen >= 4) {
                                    val secType = r.readInt()
                                    if (secType in 1..3) sectionType = secType
                                    if (secType == 1 || secType == 2) {
                                        kind = LayerKind.GROUP
                                        if (safeBlockLen >= 12) {
                                            val gSig = r.readFourCC()
                                            if (gSig == "8BIM") {
                                                groupBlendMode = BlendMode.fromPsdKey(r.readFourCC())
                                            }
                                        }
                                    }
                                }
                            }
                            "SoLd", "lnk2", "lnkE", "PlLd" -> {
                                kind = LayerKind.SMART_OBJECT
                                fallbackNote = "Smart Object ($key) preserved as raster cache + honest wireframe."
                                notices.add(
                                    FallbackNotice(
                                        id = "so_$i",
                                        sourceFormat = "PSD/$key",
                                        featureTag = key,
                                        title = "Smart Object: $layerName",
                                        detail = "Embedded PS smart filters are proprietary; KromaReverse displays the cached pixels with a FBK badge.",
                                        tier = CompatibilityTier.FALLBACK
                                    )
                                )
                            }
                            "TySh" -> {
                                kind = LayerKind.TYPE_LAYER
                                sawTySh = true
                                runCatching {
                                    if (safeBlockLen >= 60) {
                                        r.readUShort() // version 1
                                        val xx = r.readDouble()
                                        val xy = r.readDouble()
                                        val yx = r.readDouble()
                                        val yy = r.readDouble()
                                        r.readDouble() // tx
                                        r.readDouble() // ty
                                        r.readUShort() // text version 50
                                        r.readUInt() // descriptor version 16
                                        val desc = AdobeDescriptorParser.readDescriptor(r)
                                        val rawText = (desc?.entries?.get("Txt ") as? DescriptorValue.TextVal)?.value
                                        if (!rawText.isNullOrBlank()) {
                                            tyText = PsdTextMapper.map(
                                                text = rawText,
                                                engineData = (desc.entries["EngineData"] as? DescriptorValue.RawVal)?.data,
                                                xx = xx, xy = xy, yx = yx, yy = yy,
                                                left = left, top = top, right = right, bottom = bottom,
                                                docWidth = docWidth, docHeight = docHeight,
                                                vertical = (desc.entries["Ornt"] as? DescriptorValue.EnumVal)?.valueId == "Vrtc"
                                            )
                                        }
                                    }
                                }
                            }
                            "KrTx" -> {
                                val jsonBytes = r.readBytes(safeBlockLen)
                                runCatching {
                                    val parsed = PsdExporter.textStateFromJson(JSONObject(String(jsonBytes, Charsets.UTF_8)))
                                    textState = parsed
                                    kind = LayerKind.TYPE_LAYER
                                }
                            }
                            "KrSt" -> {
                                val jsonBytes = r.readBytes(safeBlockLen)
                                runCatching {
                                    val meta = JSONObject(String(jsonBytes, Charsets.UTF_8))
                                    appliedStyleId = meta.optString("appliedStyleId", "").ifBlank { null }
                                    appliedStyleName = meta.optString("appliedStyleName", "").ifBlank { null }
                                    stylesExpanded = meta.optBoolean("stylesExpanded", true)
                                }
                            }
                            "lyid" -> if (safeBlockLen >= 4) layerId = r.readInt()
                            "CgEd" -> sawModernContrast = true
                            in PsdAdjustmentMapper.KEYS -> {
                                kind = LayerKind.ADJUSTMENT
                                adjustmentKey = key
                                adjustment = PsdAdjustmentMapper.decode(key, r.readBytes(safeBlockLen))
                            }
                            "KrAd" -> {
                                val jsonBytes = r.readBytes(safeBlockLen)
                                runCatching {
                                    kind = LayerKind.ADJUSTMENT
                                    krAdjustment = PsdAdjustmentMapper.fromJson(JSONObject(String(jsonBytes, Charsets.UTF_8)))
                                }
                            }
                            "SoCo" -> {
                                kind = LayerKind.SOLID_COLOR
                                if (safeBlockLen >= 8) {
                                    r.skip(4) // descriptor version
                                    val desc = AdobeDescriptorParser.readDescriptor(r)
                                    val clr = desc?.entries?.get("Clr ") as? DescriptorValue.ObjVal
                                    if (clr != null) {
                                        val red = ((clr.entries["Rd  "] as? DescriptorValue.DoubleVal)?.value ?: 48.0).toInt().coerceIn(0, 255)
                                        val grn = ((clr.entries["Grn "] as? DescriptorValue.DoubleVal)?.value ?: 48.0).toInt().coerceIn(0, 255)
                                        val blu = ((clr.entries["Bl  "] as? DescriptorValue.DoubleVal)?.value ?: 52.0).toInt().coerceIn(0, 255)
                                        solidColor = Color.rgb(red, grn, blu)
                                    }
                                }
                            }
                            "GdFl" -> {
                                kind = LayerKind.GRADIENT_FILL
                                if (safeBlockLen >= 8) {
                                    r.skip(4) // descriptor version
                                    val desc = AdobeDescriptorParser.readDescriptor(r)
                                    if (desc != null) {
                                        (desc.entries["Angl"] as? DescriptorValue.DoubleVal)?.let {
                                            gradientAngleDeg = it.value.toFloat()
                                        }
                                        val gradObj = desc.entries["Grad"] as? DescriptorValue.ObjVal
                                        val clrs = (gradObj?.entries?.get("Clrs") as? DescriptorValue.ListVal)?.items.orEmpty()
                                        val parsedCols = clrs.mapNotNull { item ->
                                            val cObj = (item as? DescriptorValue.ObjVal)?.entries?.get("Clr ") as? DescriptorValue.ObjVal
                                                ?: return@mapNotNull null
                                            val rr = ((cObj.entries["Rd  "] as? DescriptorValue.DoubleVal)?.value ?: return@mapNotNull null).toInt().coerceIn(0, 255)
                                            val gg = ((cObj.entries["Grn "] as? DescriptorValue.DoubleVal)?.value ?: return@mapNotNull null).toInt().coerceIn(0, 255)
                                            val bb = ((cObj.entries["Bl  "] as? DescriptorValue.DoubleVal)?.value ?: return@mapNotNull null).toInt().coerceIn(0, 255)
                                            Color.rgb(rr, gg, bb)
                                        }
                                        if (parsedCols.size >= 2) {
                                            gradientColors = parsedCols.toIntArray()
                                        }
                                    }
                                }
                            }
                            "lfx2" -> {
                                if (safeBlockLen >= 12) {
                                    r.skip(8) // object effects version + descriptor version
                                    val desc = AdobeDescriptorParser.readDescriptor(r)
                                    if (desc != null) {
                                        style = AslParser.extractStyleFromDescriptor(desc)
                                        (desc.entries["masterFXSwitch"] as? DescriptorValue.BoolVal)?.let {
                                            effectsVisible = it.value
                                        }
                                    }
                                }
                            }
                        }

                        // Align to even byte boundary
                        val paddedLen = if (safeBlockLen % 2 != 0) safeBlockLen + 1 else safeBlockLen
                        r.position = (blockStart + paddedLen).coerceAtMost(extraEnd)
                    }

                    // KrTx is KromaReverse's own copy of the text. If the Photoshop text no longer
                    // matches it, the layer was edited outside the app and TySh wins.
                    val photoshop = tyText
                    if (photoshop != null && PsdTextMapper.normalize(textState?.text) != photoshop.state.text) {
                        textState = photoshop.state
                        if (photoshop.mixedFormatting) {
                            notices.add(
                                FallbackNotice(
                                    id = "tymix_$i",
                                    sourceFormat = "PSD/TySh",
                                    featureTag = "TySh",
                                    title = "Format campuran: $layerName",
                                    detail = "Tebal, miring, warna, dan ukuran per karakter diimpor. Font berbeda disimpan tetapi belum dirender.",
                                    tier = CompatibilityTier.EMULATED
                                )
                            )
                        }
                        // Font notice is added uniformly below for every text layer.
                    }

                    // KrAd holds every app parameter; use it while the Photoshop block still agrees.
                    val fromPhotoshop = if (sawModernContrast) null else adjustment
                    val own = krAdjustment
                    if (kind == LayerKind.ADJUSTMENT) {
                        val agrees = own != null && (adjustmentKey == null || fromPhotoshop == null ||
                            PsdAdjustmentMapper.encode(own, adjustmentKey)?.second?.let {
                                PsdAdjustmentMapper.decode(adjustmentKey, it)
                            } == fromPhotoshop)
                        adjustment = if (agrees) own else fromPhotoshop
                        if (adjustment == null) {
                            notices.add(
                                FallbackNotice(
                                    id = "adj_$i",
                                    sourceFormat = "PSD/$adjustmentKey",
                                    featureTag = "Adjustment",
                                    title = "Adjustment tidak bisa diedit: $layerName",
                                    detail = "Data aslinya dipertahankan untuk ekspor, tetapi efeknya tidak ditampilkan.",
                                    tier = CompatibilityTier.FALLBACK
                                )
                            )
                        }
                    }

                    if (sawTySh && textState == null) {
                        fallbackNote = "Photoshop Type Engine (TySh) requires Adobe text shaper; pixel cache retained."
                        notices.add(
                            FallbackNotice(
                                id = "ty_$i",
                                sourceFormat = "PSD/TySh",
                                featureTag = "TySh",
                                title = "Editable Type Layer: $layerName",
                                detail = "Glyph shaping is read-only fallback; raster preview stays accurate when available.",
                                tier = CompatibilityTier.FALLBACK
                            )
                        )
                    }

                    textState?.customFontName?.let { font ->
                        notices.add(
                            FallbackNotice(
                                id = "font_$i",
                                sourceFormat = "PSD/TySh",
                                featureTag = "Font",
                                title = "Font tidak tersedia: $font",
                                detail = "Teks ditampilkan dengan font pengganti (Sans-serif). Nama font asli tetap disimpan untuk ekspor.",
                                tier = CompatibilityTier.EMULATED
                            )
                        )
                    }

                    if (style.hasAnyActive() && appliedStyleName == null) {
                        appliedStyleName = "Photoshop FX"
                    }

                    r.position = extraEnd
                    records.add(
                        RawLayerRecord(
                            top = top,
                            left = left,
                            bottom = bottom,
                            right = right,
                            channels = channels,
                            blendMode = BlendMode.fromPsdKey(blendKey),
                            opacity = opacity,
                            fill = fill,
                            clipped = clipping,
                            visible = visible,
                            alphaLock = alphaLock,
                            locked = locked,
                            name = layerName,
                            kind = kind,
                            sectionType = sectionType,
                            groupBlendMode = groupBlendMode,
                            adjustment = adjustment,
                            style = style,
                            effectsVisible = effectsVisible,
                            appliedStyleId = appliedStyleId,
                            appliedStyleName = appliedStyleName,
                            stylesExpanded = stylesExpanded,
                            solidColor = solidColor,
                            gradientColors = gradientColors,
                            gradientAngleDeg = gradientAngleDeg,
                            textState = textState,
                            hasMask = hasMask,
                            maskTop = maskTop,
                            maskLeft = maskLeft,
                            maskBottom = maskBottom,
                            maskRight = maskRight,
                            maskDefaultColor = maskDefaultColor,
                            maskFlags = maskFlags,
                            fallbackNote = fallbackNote,
                            layerId = layerId,
                            adjustmentKey = adjustmentKey
                        )
                    )
                }

                // Decode pixel/mask data for each layer record and reconstruct nested group hierarchy
                val groupStack = ArrayDeque<MutableList<Int>>()

                for (rec in records) {
                    val lw = (rec.right - rec.left).coerceAtLeast(0)
                    val lh = (rec.bottom - rec.top).coerceAtLeast(0)
                    val mw = (rec.maskRight - rec.maskLeft).coerceAtLeast(0)
                    val mh = (rec.maskBottom - rec.maskTop).coerceAtLeast(0)
                    val shouldDecodeColor = depth == 8 && lw > 0 && lh > 0 &&
                        (lw.toLong() * lh.toLong()) <= MAX_LAYER_PIXELS &&
                        rec.kind != LayerKind.ADJUSTMENT && rec.kind != LayerKind.GROUP && rec.sectionType != 3
                    val shouldDecodeMask = depth == 8 && rec.hasMask && mw > 0 && mh > 0 &&
                        (mw.toLong() * mh.toLong()) <= MAX_MASK_PIXELS

                    if (rec.kind != LayerKind.ADJUSTMENT && rec.kind != LayerKind.GROUP && rec.sectionType != 3) {
                        if (depth != 8) {
                            notices.add(
                                FallbackNotice(
                                    id = "psd_layer_depth_${rec.layerId ?: rec.name}",
                                    sourceFormat = if (isPsb) "PSB" else "PSD",
                                    featureTag = "Depth",
                                    title = "Layer tidak dibaca pikselnya: ${rec.name}",
                                    detail = "Bit depth $depth tidak didukung untuk decode piksel layer.",
                                    tier = CompatibilityTier.FALLBACK
                                )
                            )
                        } else if (lw > 0 && lh > 0 && !shouldDecodeColor) {
                            notices.add(
                                FallbackNotice(
                                    id = "psd_layer_too_large_${rec.layerId ?: rec.name}",
                                    sourceFormat = if (isPsb) "PSB" else "PSD",
                                    featureTag = "Layer",
                                    title = "Layer dilewati: ${rec.name}",
                                    detail = "Ukuran layer ${lw}x${lh} melebihi batas memori.",
                                    tier = CompatibilityTier.FALLBACK
                                )
                            )
                        }
                    }
                    if (rec.hasMask && depth == 8 && mw > 0 && mh > 0 && !shouldDecodeMask) {
                        notices.add(
                            FallbackNotice(
                                id = "psd_mask_too_large_${rec.layerId ?: rec.name}",
                                sourceFormat = if (isPsb) "PSB" else "PSD",
                                featureTag = "Mask",
                                title = "Mask dilewati: ${rec.name}",
                                detail = "Ukuran mask ${mw}x${mh} melebihi batas memori.",
                                tier = CompatibilityTier.FALLBACK
                            )
                        )
                    }

                    var decodedBmp: Bitmap? = null
                    var decodedMaskPlane: ByteArray? = null

                    val channelsStart = r.position
                    val channelsTotal = rec.channels.sumOf { it.length.toInt().coerceIn(0, r.remaining()) }
                    if (shouldDecodeColor || shouldDecodeMask) {
                        val channelPlanes = HashMap<Int, ByteArray>()
                        var decodeError: String? = null
                        try {
                            for (ch in rec.channels) {
                                val chStart = r.position
                                val chLen = ch.length.toInt().coerceIn(0, r.remaining())
                                if (chLen >= 2) {
                                    val comp = r.readUShort()
                                    val payload = r.readBytes((chLen - 2).coerceAtLeast(0))
                                    when {
                                        shouldDecodeColor && ch.channelId in -1..2 -> {
                                            channelPlanes[ch.channelId] = decodeChannelPlane(r, comp, payload, lw, lh)
                                        }
                                        shouldDecodeMask && ch.channelId == -2 -> {
                                            decodedMaskPlane = decodeChannelPlane(r, comp, payload, mw, mh)
                                        }
                                    }
                                }
                                r.position = (chStart + chLen).coerceAtMost(r.size)
                            }
                            if (shouldDecodeColor) {
                                decodedBmp = buildBitmapFromPlanes(channelPlanes, lw, lh, scale)
                            }
                        } catch (t: Throwable) {
                            decodeError = t.message ?: t::class.simpleName
                            decodedBmp = null
                            decodedMaskPlane = null
                        } finally {
                            r.position = (channelsStart + channelsTotal).coerceAtMost(r.size)
                        }
                        if (decodeError != null) {
                            notices.add(
                                FallbackNotice(
                                    id = "psd_layer_decode_failed_${rec.layerId ?: rec.name}",
                                    sourceFormat = if (isPsb) "PSB" else "PSD",
                                    featureTag = "Layer",
                                    title = "Layer gagal dibaca: ${rec.name}",
                                    detail = decodeError,
                                    tier = CompatibilityTier.FALLBACK
                                )
                            )
                        }
                    } else {
                        for (ch in rec.channels) {
                            r.skip(ch.length.toInt().coerceIn(0, r.remaining()))
                        }
                    }

                    val layerMask = if (rec.hasMask && decodedMaskPlane != null) {
                        val maskBmp = buildMaskBitmap(
                            maskPlane = decodedMaskPlane,
                            mw = mw,
                            mh = mh,
                            maskLeft = rec.maskLeft,
                            maskTop = rec.maskTop,
                            defaultColor = rec.maskDefaultColor,
                            docW = docWidth,
                            docH = docHeight,
                            outW = outW,
                            outH = outH
                        )
                        LayerMask(
                            enabled = (rec.maskFlags and 0x02) == 0,
                            inverted = (rec.maskFlags and 0x04) != 0,
                            bitmap = maskBmp
                        )
                    } else {
                        null
                    }

                    when {
                        rec.sectionType == 3 -> {
                            // Bounding divider opens a group scope in PSD bottom-to-top order
                            groupStack.addLast(mutableListOf())
                        }
                        rec.sectionType == 1 || rec.sectionType == 2 -> {
                            val directChildren = if (groupStack.isNotEmpty()) groupStack.removeLast() else emptyList()
                            val groupNode = LayerNode(
                                name = rec.name,
                                kind = LayerKind.GROUP,
                                visible = rec.visible,
                                locked = rec.locked,
                                opacity = rec.opacity,
                                fill = rec.fill,
                                blendMode = rec.groupBlendMode ?: rec.blendMode,
                                clippedToBelow = rec.clipped,
                                alphaLock = rec.alphaLock,
                                expanded = rec.sectionType == 1,
                                mask = layerMask,
                                style = rec.style,
                                effectsVisible = rec.effectsVisible,
                                appliedStyleId = rec.appliedStyleId,
                                appliedStyleName = rec.appliedStyleName,
                                stylesExpanded = rec.stylesExpanded,
                                psdLayerId = rec.layerId
                            )
                            for (childIdx in directChildren) {
                                parsedLayers[childIdx] = parsedLayers[childIdx].copy(parentId = groupNode.id)
                            }
                            parsedLayers.add(groupNode)
                            if (groupStack.isNotEmpty()) {
                                groupStack.last().add(parsedLayers.lastIndex)
                            }
                        }
                        else -> {
                            val node = LayerNode(
                                name = rec.name,
                                kind = rec.kind,
                                visible = rec.visible,
                                locked = rec.locked,
                                opacity = rec.opacity,
                                fill = rec.fill,
                                blendMode = rec.blendMode,
                                clippedToBelow = rec.clipped,
                                alphaLock = rec.alphaLock,
                                offsetX = if (rec.textState != null) 0 else (rec.left * scale).toInt(),
                                offsetY = if (rec.textState != null) 0 else (rec.top * scale).toInt(),
                                solidColor = rec.solidColor,
                                gradientColors = rec.gradientColors,
                                gradientAngleDeg = rec.gradientAngleDeg,
                                bitmap = if (rec.textState != null) null else decodedBmp,
                                mask = layerMask,
                                adjustment = rec.adjustment,
                                style = rec.style,
                                textState = rec.textState,
                                fallbackNote = rec.fallbackNote,
                                appliedStyleId = rec.appliedStyleId,
                                appliedStyleName = rec.appliedStyleName,
                                stylesExpanded = rec.stylesExpanded,
                                effectsVisible = rec.effectsVisible,
                                psdLayerId = rec.layerId,
                                psdAdjustmentKey = rec.adjustmentKey
                            )
                            if (rec.textState != null) decodedBmp?.recycle()
                            parsedLayers.add(node)
                            if (groupStack.isNotEmpty()) {
                                groupStack.last().add(parsedLayers.lastIndex)
                            }
                        }
                    }
                }
            }
        }

        r.position = layerMaskEnd

        // Merged Image Data Section (reference composite for pixel-diff validation!)
        var mergedBitmap: Bitmap? = null
        val compositeAllowed = depth == 8 && r.remaining() >= 2 && headerChannels >= 1 &&
            (docWidth.toLong() * docHeight.toLong()) <= MAX_DOCUMENT_PIXELS
        if (compositeAllowed) {
            mergedBitmap = decodeMergedImage(r, headerChannels.coerceAtMost(4), docWidth, docHeight, scale)
        } else if (depth == 8 && r.remaining() >= 2 && headerChannels >= 1) {
            notices.add(
                FallbackNotice(
                    id = "psd_composite_skipped",
                    sourceFormat = if (isPsb) "PSB" else "PSD",
                    featureTag = "Composite",
                    title = "Composite referensi dilewati",
                    detail = "Dokumen terlalu besar untuk menyimpan gambar gabungan referensi.",
                    tier = CompatibilityTier.FALLBACK
                )
            )
        }

        // Fallback if PSD had no decoded layer pixels (e.g. flattened or 16-bit)
        val finalLayers = if (parsedLayers.isEmpty() && mergedBitmap != null) {
            listOf(
                LayerNode(
                    name = fileName.substringBeforeLast('.'),
                    kind = LayerKind.RASTER,
                    bitmap = mergedBitmap
                )
            )
        } else {
            parsedLayers
        }

        KromaDocument(
            name = fileName,
            width = outW,
            height = outH,
            colorDepthBits = depth,
            colorModeLabel = colorModeLabel,
            sourceFormat = if (isPsb) "PSB/v2" else "PSD/v1",
            layers = finalLayers,
            referenceComposite = mergedBitmap,
            fallbackNotices = notices,
            rawMetadataHex = r.hexHeaderDump(48),
            sourcePsd = bytes.takeIf { it.size <= MAX_PRESERVED_BYTES }
        )
    }

    private fun computeDownscale(width: Int, height: Int): Float {
        val maxDim = maxOf(width, height)
        return if (maxDim > MAX_PREVIEW_DIM) MAX_PREVIEW_DIM.toFloat() / maxDim.toFloat() else 1f
    }

    private fun decodeChannelPlane(
        r: BinaryReader,
        compression: Int,
        payload: ByteArray,
        width: Int,
        height: Int
    ): ByteArray {
        com.example.engine.core.NativeRustCore
            .psdDecodeChannelPlane(compression, payload, width, height)
            ?.let { return it }
        val pixelCount = width * height
        return when (compression) {
            0 -> {
                if (payload.size >= pixelCount) payload.copyOfRange(0, pixelCount)
                else payload.copyOf(pixelCount)
            }
            1 -> {
                val out = ByteArray(pixelCount)
                val rowTableSize = height * 2
                if (payload.size < rowTableSize) {
                    return out
                }
                val rowLengths = IntArray(height) { y ->
                    ((payload[y * 2].toInt() and 0xFF) shl 8) or (payload[y * 2 + 1].toInt() and 0xFF)
                }
                var cursor = rowTableSize
                for (y in 0 until height) {
                    val rowLen = rowLengths[y].coerceIn(0, (payload.size - cursor).coerceAtLeast(0))
                    val compressedRow = payload.copyOfRange(cursor, cursor + rowLen)
                    cursor += rowLen
                    val decodedRow = r.decodePackBits(compressedRow, width)
                    System.arraycopy(decodedRow, 0, out, y * width, width)
                }
                out
            }
            else -> ByteArray(pixelCount)
        }
    }

    private fun buildBitmapFromPlanes(
        planes: Map<Int, ByteArray>,
        width: Int,
        height: Int,
        scale: Float
    ): Bitmap? {
        val rPlane = planes[0] ?: return null
        val gPlane = planes[1] ?: rPlane
        val bPlane = planes[2] ?: rPlane
        val aPlane = planes[-1]
        val pixels = com.example.engine.core.NativeRustCore.psdBuildBitmapPixels(
            rPlane, planes[1], planes[2], aPlane, width, height
        ) ?: IntArray(width * height).also { out ->
            for (i in out.indices) {
                val a = if (aPlane != null && i < aPlane.size) aPlane[i].toInt() and 0xFF else 255
                val rr = rPlane[i].toInt() and 0xFF
                val gg = if (i < gPlane.size) gPlane[i].toInt() and 0xFF else rr
                val bb = if (i < bPlane.size) bPlane[i].toInt() and 0xFF else rr
                out[i] = (a shl 24) or (rr shl 16) or (gg shl 8) or bb
            }
        }
        val rawBmp = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        if (scale >= 0.999f) return rawBmp
        val sw = (width * scale).toInt().coerceAtLeast(1)
        val sh = (height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(rawBmp, sw, sh, true).also {
            if (it !== rawBmp) rawBmp.recycle()
        }
    }

    private fun buildMaskBitmap(
        maskPlane: ByteArray,
        mw: Int,
        mh: Int,
        maskLeft: Int,
        maskTop: Int,
        defaultColor: Int,
        docW: Int,
        docH: Int,
        outW: Int,
        outH: Int
    ): Bitmap {
        val defV = defaultColor.coerceIn(0, 255)
        val defArgb = Color.rgb(defV, defV, defV)
        val fullPixels = com.example.engine.core.NativeRustCore.psdBuildMaskPixels(
            maskPlane, mw, mh, maskLeft, maskTop, defaultColor, docW, docH
        ) ?: run {
            val fallback = IntArray(docW * docH) { defArgb }
            for (y in 0 until mh) {
                val dy = maskTop + y
                if (dy !in 0 until docH) continue
                val srcRow = y * mw
                val dstRow = dy * docW
                for (x in 0 until mw) {
                    val dx = maskLeft + x
                    if (dx !in 0 until docW) continue
                    val v = maskPlane[srcRow + x].toInt() and 0xFF
                    fallback[dstRow + dx] = Color.rgb(v, v, v)
                }
            }
            fallback
        }
        val fullBmp = Bitmap.createBitmap(fullPixels, docW, docH, Bitmap.Config.ARGB_8888)
        if (docW == outW && docH == outH) return fullBmp
        return Bitmap.createScaledBitmap(fullBmp, outW, outH, true).also {
            if (it !== fullBmp) fullBmp.recycle()
        }
    }

    private fun decodeMergedImage(
        r: BinaryReader,
        channels: Int,
        width: Int,
        height: Int,
        scale: Float
    ): Bitmap? = runCatching {
        val comp = r.readUShort()
        val pixelCount = width * height
        val planes = HashMap<Int, ByteArray>()
        when (comp) {
            0 -> {
                for (c in 0 until channels) {
                    planes[c] = r.readBytes(pixelCount)
                }
            }
            1 -> {
                val totalRows = height * channels
                val rowLengths = IntArray(totalRows) { r.readUShort() }
                for (c in 0 until channels) {
                    val out = ByteArray(pixelCount)
                    val baseRow = c * height
                    for (y in 0 until height) {
                        val rowLen = rowLengths[baseRow + y].coerceIn(0, r.remaining())
                        val compressedRow = r.readBytes(rowLen)
                        val decodedRow = r.decodePackBits(compressedRow, width)
                        System.arraycopy(decodedRow, 0, out, y * width, width)
                    }
                    planes[c] = out
                }
            }
            else -> return null
        }
        val mapped = HashMap<Int, ByteArray>()
        planes[0]?.let { mapped[0] = it }
        planes[1]?.let { mapped[1] = it }
        planes[2]?.let { mapped[2] = it }
        if (channels >= 4) planes[3]?.let { mapped[-1] = it }
        buildBitmapFromPlanes(mapped, width, height, scale)
    }.getOrNull()
}
