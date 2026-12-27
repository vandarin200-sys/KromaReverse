package com.example.engine.data

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Client for the Carbon Scans "Font FindeR" API, using the same endpoints as TypeR.
 * All calls block; run them on an IO dispatcher.
 */
object FontFinderRepository {
    private const val API_BASE = "https://tools.carbonscans.com/fonts/api"
    private const val MAX_BYTES = 30 * 1024 * 1024

    fun search(query: String, perPage: Int = 20): List<FinderFamily> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        return parseFamilies(String(get("$API_BASE/fonts?page=1&per_page=$perPage&q=$q"), Charsets.UTF_8))
    }

    fun parseFamilies(raw: String): List<FinderFamily> {
        val root = JSONObject(raw)
        check(root.optBoolean("success", true)) { "Font FindeR menolak permintaan" }
        val families = root.optJSONArray("families") ?: return emptyList()
        return (0 until families.length()).mapNotNull { i ->
            val family = families.optJSONObject(i) ?: return@mapNotNull null
            val array = family.optJSONArray("fonts") ?: return@mapNotNull null
            val fonts = (0 until array.length()).mapNotNull { j ->
                val font = array.optJSONObject(j) ?: return@mapNotNull null
                val id = font.optLong("id", -1L)
                val name = font.optString("name", "").trim()
                if (id >= 0L && name.isNotEmpty()) FinderFont(id, name) else null
            }
            if (fonts.isEmpty()) return@mapNotNull null
            FinderFamily(
                id = family.optLong("id"),
                family = family.optString("family", "").trim().ifEmpty { fonts.first().name },
                defaultFontId = family.optLong("default_font_id", -1L).takeIf { it >= 0L },
                fonts = fonts
            )
        }
    }

    /** Downloads one font and registers it; an already installed name is reused. */
    fun install(context: Context, font: FinderFont): CustomFontRecord {
        val key = FontFinderMatcher.compact(font.name)
        FontRepository.loadAndRegister(context)
            .firstOrNull { FontFinderMatcher.compact(it.name) == key }
            ?.let { return it }
        val bytes = get("$API_BASE/fonts/${font.id}/file?original=1")
        return FontRepository.installFontBytes(context, font.name, bytes, "Font FindeR")
    }

    private fun get(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 30000
            setRequestProperty("User-Agent", "KromaReverse/1.0")
        }
        return try {
            val code = conn.responseCode
            check(code in 200..299) { "Font FindeR: HTTP $code" }
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    check(out.size() <= MAX_BYTES) { "Respons Font FindeR terlalu besar" }
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
