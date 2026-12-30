package com.example.engine.retouch

import org.json.JSONArray
import org.json.JSONObject

/**
 * Transformasi bebas yang disimpan pada layer teks agar teks tetap bisa diedit.
 * Kotak isi (left/top/width/height) dihitung ulang tiap render; pergeseran dilipat ke posisi teks.
 */
fun FreeTransformGeometry.toTextJson(): JSONObject {
    fun points(list: List<TPoint>) = JSONArray().apply {
        list.forEach { put(it.x.toDouble()); put(it.y.toDouble()) }
    }
    return JSONObject()
        .put("scale", scale.toDouble())
        .put("angleDeg", angleDeg.toDouble())
        .put("flipH", flipH)
        .put("flipV", flipV)
        .put("quad", points(quad))
        .put("perspective", perspective)
        .put("divX", divX)
        .put("divY", divY)
        .put("mesh", points(mesh))
        .put("smooth", smooth)
}

fun textFreeformFromJson(o: JSONObject?): FreeTransformGeometry? {
    if (o == null) return null
    fun points(name: String): List<TPoint>? = o.optJSONArray(name)?.let { a ->
        List(a.length() / 2) { TPoint(a.optDouble(it * 2).toFloat(), a.optDouble(it * 2 + 1).toFloat()) }
    }
    val divX = o.optInt("divX", 3).coerceIn(1, 8)
    val divY = o.optInt("divY", 3).coerceIn(1, 8)
    return FreeTransformGeometry(
        left = 0f, top = 0f, width = 1f, height = 1f,
        scale = o.optDouble("scale", 1.0).toFloat(),
        angleDeg = o.optDouble("angleDeg", 0.0).toFloat(),
        flipH = o.optBoolean("flipH"),
        flipV = o.optBoolean("flipV"),
        quad = points("quad")?.takeIf { it.size == 4 } ?: FreeTransformGeometry.IdentityQuad,
        perspective = o.optBoolean("perspective", true),
        divX = divX,
        divY = divY,
        mesh = points("mesh")?.takeIf { it.size == (divX + 1) * (divY + 1) }
            ?: FreeTransformGeometry.gridPoints(divX, divY),
        smooth = o.optBoolean("smooth", true)
    )
}
