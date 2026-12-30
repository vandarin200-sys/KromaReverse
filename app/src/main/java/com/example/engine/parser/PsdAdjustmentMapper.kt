package com.example.engine.parser

import com.example.engine.core.NativeRustCore
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.CurvePoint
import org.json.JSONArray
import org.json.JSONObject

/** Converts between Photoshop adjustment blocks (coded in Rust, `psd_adjust.rs`) and the app. */
object PsdAdjustmentMapper {
    val KEYS = setOf(
        "curv", "expA", "nvrt", "brit", "hue2", "hue ", "levl", "blwh", "blnc", "mixr", "selc",
        "thrs", "post", "phfl", "grdm"
    )

    /** Null when the block cannot be represented exactly. */
    fun decode(key: String, data: ByteArray): AdjustmentParams? {
        val f = NativeRustCore.psdDecodeAdjustment(key, data) ?: return null
        var at = 4
        val curves = List(4) {
            val count = f[at++].toInt()
            val points = List(count) { CurvePoint(f[at++], f[at++]) }
            points.ifEmpty { AdjustmentParams().rgbCurve }
        }
        return AdjustmentParams(
            exposure = f[0], contrast = f[1], saturation = f[2], invert = f[3] != 0f,
            rgbCurve = curves[0], redCurve = curves[1], greenCurve = curves[2], blueCurve = curves[3]
        )
    }

    /** The one Photoshop block for this layer, preferring the kind it was imported as. */
    fun encode(p: AdjustmentParams, sourceKey: String?): Pair<String, ByteArray>? {
        val identity = AdjustmentParams().rgbCurve
        val curves = listOf(p.rgbCurve, p.redCurve, p.greenCurve, p.blueCurve)
        val present = listOfNotNull(
            "curv".takeIf { curves.any { it != identity } },
            "expA".takeIf { p.exposure != 0f },
            "brit".takeIf { p.contrast != 0f },
            "hue2".takeIf { p.saturation != 0f },
            "nvrt".takeIf { p.invert }
        )
        val editable = setOf("curv", "expA", "brit", "hue2", "nvrt")
        val key = sourceKey?.takeIf { it in editable } ?: present.firstOrNull() ?: return null
        val values = mutableListOf(p.exposure, p.contrast, p.saturation, if (p.invert) 1f else 0f)
        val allIdentity = curves.all { it == identity }
        curves.forEachIndexed { i, curve ->
            val points = when {
                curve != identity -> curve
                i == 0 && allIdentity && key == "curv" -> listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
                else -> emptyList()
            }
            values.add(points.size.toFloat())
            points.forEach { values.add(it.x); values.add(it.y) }
        }
        return NativeRustCore.psdEncodeAdjustment(key, values.toFloatArray())?.let { key to it }
    }

    fun toJson(p: AdjustmentParams): JSONObject = JSONObject().apply {
        put("exposure", p.exposure.toDouble()); put("contrast", p.contrast.toDouble())
        put("highlights", p.highlights.toDouble()); put("shadows", p.shadows.toDouble())
        put("temperature", p.temperature.toDouble()); put("tint", p.tint.toDouble())
        put("saturation", p.saturation.toDouble()); put("vibrance", p.vibrance.toDouble())
        put("grain", p.grain.toDouble()); put("vignette", p.vignette.toDouble())
        put("blackAndWhite", p.blackAndWhite); put("invert", p.invert)
        if (p.lutId != null) put("lutId", p.lutId)
        put("lutIntensity", p.lutIntensity.toDouble())
        fun curve(points: List<CurvePoint>) = JSONArray().apply {
            points.forEach { put(it.x.toDouble()); put(it.y.toDouble()) }
        }
        put("rgbCurve", curve(p.rgbCurve)); put("redCurve", curve(p.redCurve))
        put("greenCurve", curve(p.greenCurve)); put("blueCurve", curve(p.blueCurve))
    }

    fun fromJson(o: JSONObject): AdjustmentParams {
        fun num(name: String, default: Float = 0f) = o.optDouble(name, default.toDouble()).toFloat()
        fun curve(name: String): List<CurvePoint> {
            val a = o.optJSONArray(name) ?: return AdjustmentParams().rgbCurve
            return List(a.length() / 2) {
                CurvePoint(a.getDouble(it * 2).toFloat(), a.getDouble(it * 2 + 1).toFloat())
            }
        }
        return AdjustmentParams(
            exposure = num("exposure"), contrast = num("contrast"), highlights = num("highlights"),
            shadows = num("shadows"), temperature = num("temperature"), tint = num("tint"),
            saturation = num("saturation"), vibrance = num("vibrance"), grain = num("grain"),
            vignette = num("vignette"), blackAndWhite = o.optBoolean("blackAndWhite"),
            invert = o.optBoolean("invert"), lutId = o.optString("lutId", "").ifBlank { null },
            lutIntensity = num("lutIntensity", 0.75f), rgbCurve = curve("rgbCurve"),
            redCurve = curve("redCurve"), greenCurve = curve("greenCurve"), blueCurve = curve("blueCurve")
        )
    }
}
