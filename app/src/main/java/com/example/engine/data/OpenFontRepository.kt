package com.example.engine.data

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/** One downloadable font family from an open-font provider. */
data class OpenFontResult(
    val provider: String,
    val family: String,
    val slug: String,
    val category: String = "",
    val license: String = "",
    val variantCount: Int = 0,
    val subset: String = "latin"
) {
    val key: String get() = "$provider|$slug"
}

/** A scored match for a missing font name, with the provider that can install it. */
data class OpenFontMatch(val result: OpenFontResult, val score: Int) {
    val exact: Boolean get() = score >= FontFinderMatcher.EXACT_SCORE
    val displayName: String get() = result.family
}

/**
 * Open-license font providers that serve static TTF files directly (no browser, no API key):
 * - Fontsource: catalog list + TTF files on jsDelivr.
 * - Jinero: public search API (open licenses only) + direct TTF storage URLs.
 * - Google Fonts: existing catalog, downloaded through FontRepository (with GitHub fallback).
 */
object OpenFontRepository {
    const val PROVIDER_FONTSOURCE = "Fontsource"
    const val PROVIDER_JINERO = "Jinero"
    const val PROVIDER_GOOGLE = "Google Fonts"

    private const val FONTSOURCE_LIST_URL = "https://api.fontsource.org/v1/fonts"
    private const val FONTSOURCE_CDN = "https://cdn.jsdelivr.net/fontsource/fonts"
    private const val JINERO_API = "https://jinero.online/api/v1/fonts"
    private const val MAX_FONTS_BYTES = 30 * 1024 * 1024

    @Volatile
    private var fontsourceCatalog: List<OpenFontResult>? = null
    private val jineroCache = object : LinkedHashMap<String, List<OpenFontResult>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<OpenFontResult>>?) = size > 24
    }

    /** Searches every open provider and merges the results, best/prefix matches first. */
    fun search(query: String, perProvider: Int = 8): Result<List<OpenFontResult>> {
        val q = query.trim()
        if (q.isEmpty()) return Result.success(emptyList())
        var anySuccess = false
        var lastError: Throwable? = null
        val merged = mutableListOf<OpenFontResult>()
        val seen = HashSet<String>()

        fun addAll(list: List<OpenFontResult>) {
            for (item in list) {
                val key = FontFinderMatcher.compact(item.family)
                if (key.isEmpty() || !seen.add(key)) continue
                merged += item
                if (merged.size >= perProvider * 3) return
            }
        }

        runCatching { searchCatalog(fontsourceCatalogList(), q, perProvider) }
            .onSuccess { anySuccess = true; addAll(it) }
            .onFailure { lastError = it }
        runCatching { searchJinero(q, perProvider) }
            .onSuccess { anySuccess = true; addAll(it) }
            .onFailure { lastError = it }
        runCatching { searchCatalog(googleCatalogList(), q, perProvider) }
            .onSuccess { anySuccess = true; addAll(it) }
            .onFailure { lastError = it }

        if (!anySuccess) return Result.failure(lastError ?: IllegalStateException("Semua sumber fon gagal dihubungi"))
        return Result.success(merged)
    }

    /** Finds the best provider for a missing font name, using the same scoring as Font FindeR. */
    fun findMatch(name: String): OpenFontMatch? {
        val queries = FontFinderMatcher.buildSearchQueries(name)
        var best: OpenFontMatch? = null
        var bestQuery = -1
        var i = 0
        while (i < queries.size && (bestQuery < 0 || i <= bestQuery + 1)) {
            val results = search(queries[i], perProvider = 8).getOrNull().orEmpty()
            val pick = FontFinderMatcher.pickBestMatch(name, asFamilies(results))
            if (pick != null) {
                val res = results.getOrNull(pick.family.id.toInt())
                if (res != null) {
                    val candidate = OpenFontMatch(res, pick.score)
                    if (candidate.exact) return candidate
                    val current = best
                    if (current == null || candidate.score > current.score) {
                        if (current == null) bestQuery = i
                        best = candidate
                    }
                }
            }
            i++
        }
        return best
    }

    /** Downloads the family and registers it with TextRenderer. */
    fun install(context: Context, result: OpenFontResult): CustomFontRecord {
        val existing = FontRepository.loadAndRegister(context)
            .firstOrNull { FontFinderMatcher.compact(it.name) == FontFinderMatcher.compact(result.family) }
        if (existing != null) return existing
        return when (result.provider) {
            PROVIDER_FONTSOURCE -> installFontsource(context, result)
            PROVIDER_JINERO -> installJinero(context, result)
            PROVIDER_GOOGLE -> FontRepository.downloadAndInstallGoogleFont(context, result.family).getOrThrow()
            else -> error("Sumber fon tidak dikenal: ${result.provider}")
        }
    }

    private fun asFamilies(list: List<OpenFontResult>): List<FinderFamily> =
        list.mapIndexed { index, item ->
            FinderFamily(
                id = index.toLong(),
                family = item.family,
                defaultFontId = 0L,
                fonts = listOf(FinderFont(0L, item.family))
            )
        }

    private fun searchCatalog(catalog: List<OpenFontResult>, q: String, limit: Int): List<OpenFontResult> {
        if (catalog.isEmpty()) return emptyList()
        val ql = q.lowercase(Locale.ROOT)
        val starts = catalog.filter { it.family.lowercase(Locale.ROOT).startsWith(ql) }
        val contains = catalog.filter {
            val f = it.family.lowercase(Locale.ROOT)
            !f.startsWith(ql) && f.contains(ql)
        }
        return (starts + contains).take(limit)
    }

    // --- Fontsource ---

    private fun fontsourceCatalogList(): List<OpenFontResult> {
        fontsourceCatalog?.let { return it }
        val raw = httpGetString(FONTSOURCE_LIST_URL, timeoutMs = 9000)
        val list = parseFontsourceCatalog(raw)
        if (list.isNotEmpty()) fontsourceCatalog = list
        return list
    }

    fun parseFontsourceCatalog(raw: String): List<OpenFontResult> {
        val arr = org.json.JSONArray(raw)
        val out = ArrayList<OpenFontResult>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").trim()
            val family = o.optString("family", "").trim().ifEmpty { id }
            if (id.isEmpty() || family.isEmpty()) continue
            val weights = o.optJSONArray("weights")
            val styles = o.optJSONArray("styles")
            val subset = o.optString("defSubset", "latin").ifBlank { "latin" }
            out += OpenFontResult(
                provider = PROVIDER_FONTSOURCE,
                family = family,
                slug = id,
                category = o.optString("category", "").replaceFirstChar { it.uppercase() },
                license = o.optString("license", ""),
                variantCount = (weights?.length() ?: 1) * (styles?.length() ?: 1),
                subset = subset
            )
        }
        return out
    }

    private fun installFontsource(context: Context, result: OpenFontResult): CustomFontRecord {
        val meta = runCatching { httpGetString("https://api.fontsource.org/v1/fonts/${result.slug}", timeoutMs = 9000) }
            .getOrNull()?.let { runCatching { JSONObject(it) }.getOrNull() }
        val weights = meta?.optJSONArray("weights")?.let { arr ->
            (0 until arr.length()).mapNotNull { runCatching { arr.getInt(it) }.getOrNull() }
        }.orEmpty()
        val styles = meta?.optJSONArray("styles")?.let { arr ->
            (0 until arr.length()).mapNotNull { runCatching { arr.getString(it) }.getOrNull() }
        }.orEmpty()
        val subsets = meta?.optJSONArray("subsets")?.let { arr ->
            (0 until arr.length()).mapNotNull { runCatching { arr.getString(it) }.getOrNull() }
        }.orEmpty()

        val weight = when {
            weights.contains(400) -> 400
            weights.isNotEmpty() -> weights.minByOrNull { abs(it - 400) } ?: 400
            else -> 400
        }
        val style = if (styles.contains("normal") || styles.isEmpty()) "normal" else styles.first()
        val subset = when {
            subsets.contains("latin") -> "latin"
            subsets.isNotEmpty() -> subsets.first()
            result.subset.isNotBlank() -> result.subset
            else -> "latin"
        }
        val styleTag = if (style == "italic") "italic" else "normal"
        val candidates = listOf(
            "$FONTSOURCE_CDN/${result.slug}@latest/$subset-$weight-$styleTag.ttf",
            "$FONTSOURCE_CDN/${result.slug}@latest/latin-$weight-normal.ttf",
            "$FONTSOURCE_CDN/${result.slug}@latest/$subset-400-$styleTag.ttf"
        ).distinct()

        var bytes: ByteArray? = null
        var lastError: Throwable? = null
        for (url in candidates) {
            runCatching { httpGetBytes(url, timeoutMs = 16000) }
                .onSuccess { bytes = it }
                .onFailure { lastError = it }
            if (bytes != null) break
        }
        val data = bytes ?: throw IllegalStateException(lastError?.message ?: "File fon ${result.family} tidak ditemukan di Fontsource")
        return FontRepository.installFontBytes(context, result.family, data, PROVIDER_FONTSOURCE)
    }

    // --- Jinero ---

    @Synchronized
    private fun searchJinero(q: String, limit: Int): List<OpenFontResult> {
        val key = q.lowercase(Locale.ROOT)
        jineroCache[key]?.let { return it.take(limit) }
        val encoded = URLEncoder.encode(q, "UTF-8")
        val raw = httpGetString("$JINERO_API?name=$encoded&license=open", timeoutMs = 9000)
        val list = parseJineroSearch(raw)
        jineroCache[key] = list
        return list.take(limit)
    }

    fun parseJineroSearch(raw: String): List<OpenFontResult> {
        val root = JSONObject(raw)
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = ArrayList<OpenFontResult>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val slug = o.optString("slug", "").trim()
            val name = o.optString("name", "").trim().ifEmpty { slug }
            if (slug.isEmpty() || name.isEmpty()) continue
            out += OpenFontResult(
                provider = PROVIDER_JINERO,
                family = name,
                slug = slug,
                category = o.optString("category", "").replaceFirstChar { it.uppercase() },
                license = o.optString("license", "Open"),
                variantCount = if (o.optBoolean("variable", false)) 2 else 1
            )
        }
        return out
    }

    private fun installJinero(context: Context, result: OpenFontResult): CustomFontRecord {
        val raw = httpGetString("$JINERO_API/${result.slug}/files", timeoutMs = 10000)
        val url = resolveJineroTtf(raw) ?: error("File fon ${result.family} tidak tersedia di Jinero")
        val bytes = httpGetBytes(url, timeoutMs = 20000)
        return FontRepository.installFontBytes(context, result.family, bytes, PROVIDER_JINERO)
    }

    /** Picks the best plain TTF from the files response: weight 400 normal first. */
    fun resolveJineroTtf(raw: String): String? {
        val files = JSONObject(raw).optJSONArray("files") ?: return null
        data class Entry(val weight: Int, val italic: Boolean, val url: String)
        val entries = ArrayList<Entry>()
        for (i in 0 until files.length()) {
            val o = files.optJSONObject(i) ?: continue
            if (!o.optString("format", "").equals("ttf", ignoreCase = true)) continue
            val url = o.optString("url", "").trim()
            if (!url.startsWith("https://", ignoreCase = true)) continue
            entries += Entry(o.optInt("weight", 400), o.optBoolean("italic", false), url)
        }
        if (entries.isEmpty()) return null
        val normal = entries.filter { !it.italic }.ifEmpty { entries }
        return normal.minByOrNull { abs(it.weight - 400) + if (it.weight == 400) 0 else 100 }?.url
    }

    // --- Google Fonts (existing catalog, fetched through FontRepository) ---

    private fun googleCatalogList(): List<OpenFontResult> =
        FontRepository.googleFontCatalog().map { gf ->
            OpenFontResult(
                provider = PROVIDER_GOOGLE,
                family = gf.family,
                slug = gf.family,
                category = gf.category,
                license = "Open",
                variantCount = gf.variants.size
            )
        }

    // --- HTTP helpers ---

    private fun httpGetString(urlStr: String, timeoutMs: Int = 9000): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "KromaReverse/1.0")
            instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code saat menghubungi $urlStr" }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    check(out.size() <= 4 * 1024 * 1024) { "Respons terlalu besar" }
                }
            }
            out.toString("UTF-8")
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGetBytes(urlStr: String, timeoutMs: Int = 16000): ByteArray {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; U; Android 2.2) AppleWebKit/533.1")
            instanceFollowRedirects = true
        }
        return try {
            val code = conn.responseCode
            check(code in 200..299) { "HTTP $code saat mengunduh fon" }
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    out.write(buffer, 0, read)
                    check(out.size() <= MAX_FONTS_BYTES) { "File fon terlalu besar" }
                }
            }
            out.toByteArray()
        } finally {
            conn.disconnect()
        }
    }
}
