package com.example.engine.data

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.example.engine.shader.TextRenderer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class CustomFontRecord(
    val id: String,
    val name: String,
    val filePath: String
)

/**
 * Persists user-installed .ttf / .otf fonts inside app-internal storage via SAF
 * (zero broad storage permissions) and registers their real Typefaces with TextRenderer.
 */
object FontRepository {

    private const val DIR_NAME = "kroma_fonts"
    private const val INDEX_FILE = "fonts.json"

    private fun fontDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context): File =
        File(fontDir(context), INDEX_FILE)

    fun loadAndRegister(context: Context): List<CustomFontRecord> {
        val file = indexFile(context)
        if (!file.exists()) return emptyList()
        val list = runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("path", "")
                    val fontFile = File(path)
                    if (path.isNotBlank() && fontFile.exists()) {
                        val rec = CustomFontRecord(
                            id = o.getString("id"),
                            name = o.getString("name"),
                            filePath = path
                        )
                        runCatching { Typeface.createFromFile(fontFile) }.getOrNull()?.let { tf ->
                            TextRenderer.registerCustomTypeface(rec.id, tf)
                            add(rec)
                        }
                    }
                }
            }
        }.getOrDefault(emptyList())
        return list
    }

    private fun writeIndex(context: Context, list: List<CustomFontRecord>) {
        val arr = JSONArray()
        list.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("path", rec.filePath)
                }
            )
        }
        indexFile(context).writeText(arr.toString())
    }

    fun importFontFromUri(context: Context, uri: Uri): Result<CustomFontRecord> = runCatching {
        val displayName = queryDisplayName(context, uri) ?: "Font_${System.currentTimeMillis()}.ttf"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        require(ext == "ttf" || ext == "otf" || ext == "ttc") {
            "Pilih file fon .ttf atau .otf"
        }
        val cleanLabel = displayName.substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .ifBlank { "Fon Kustom" }
        val id = "font_${UUID.randomUUID().toString().take(8)}"
        val safeFile = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dest = File(fontDir(context), "${id}_$safeFile")

        val copied = context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(dest).use { out ->
                input.copyTo(out)
            }
            true
        } ?: false
        check(copied && dest.length() > 128L) {
            dest.delete()
            "File fon tidak bisa dibaca"
        }

        val typeface = runCatching { Typeface.createFromFile(dest) }.getOrNull()
        if (typeface == null) {
            dest.delete()
            error("File bukan fon yang valid")
        }

        TextRenderer.registerCustomTypeface(id, typeface)
        val record = CustomFontRecord(id = id, name = cleanLabel, filePath = dest.absolutePath)
        val updated = listOf(record) + loadAndRegister(context).filterNot { it.id == id }
        writeIndex(context, updated)
        record
    }

    fun deleteFont(context: Context, id: String): List<CustomFontRecord> {
        val current = loadAndRegister(context)
        current.firstOrNull { it.id == id }?.let { rec ->
            File(rec.filePath).delete()
        }
        TextRenderer.unregisterCustomTypeface(id)
        val updated = current.filterNot { it.id == id }
        writeIndex(context, updated)
        return updated
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
