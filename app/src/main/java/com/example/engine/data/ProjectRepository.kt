package com.example.engine.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.example.engine.model.BlendMode
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class ProjectRecord(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val layerCount: Int,
    val updatedAtMs: Long,
    val thumbnailPath: String? = null,
    val samplePlate: String? = null
)

/**
 * Persists recent project metadata, thumbnails, and flattened snapshots locally in app storage
 * so projects remain available across sessions with zero permissions or sign-in gates.
 */
object ProjectRepository {

    private const val DIR_NAME = "kroma_projects"
    private const val INDEX_FILE = "index.json"

    private fun projectDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { if (!exists()) mkdirs() }

    private fun indexFile(context: Context): File =
        File(projectDir(context), INDEX_FILE)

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
                            samplePlate = o.optString("samplePlate", "").takeIf { it.isNotBlank() }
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
                }
            )
        }
        indexFile(context).writeText(arr.toString())
    }

    fun seedIfNeeded(context: Context): List<ProjectRecord> {
        val existing = loadProjects(context)
        if (existing.isNotEmpty()) return existing

        val dir = projectDir(context)
        val now = System.currentTimeMillis()
        val seeded = listOf(
            seedSample(context, dir, "sample_portrait", "Atelier Portrait", SamplePlate.PORTRAIT, now - 120_000L),
            seedSample(context, dir, "sample_arch", "Twilight Architecture", SamplePlate.ARCHITECTURE, now - 3_600_000L)
        )
        writeIndex(context, seeded)
        return seeded
    }

    private fun seedSample(
        context: Context,
        dir: File,
        id: String,
        name: String,
        plate: SamplePlate,
        timestamp: Long
    ): ProjectRecord {
        val doc = StudioPresets.loadSampleDocument(context, plate)
        val thumbFile = File(dir, "${id}_thumb.jpg")
        doc.referenceComposite?.let { saveThumbnail(it, thumbFile) }
        return ProjectRecord(
            id = id,
            name = name,
            width = doc.width,
            height = doc.height,
            layerCount = doc.layers.size,
            updatedAtMs = timestamp,
            thumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
            samplePlate = plate.name
        )
    }

    fun saveSnapshot(
        context: Context,
        doc: KromaDocument,
        renderedPreview: Bitmap?,
        samplePlate: String? = null
    ): List<ProjectRecord> {
        val dir = projectDir(context)
        val thumbFile = File(dir, "${doc.id}_thumb.jpg")
        val imageFile = File(dir, "${doc.id}_image.png")

        if (renderedPreview != null && !renderedPreview.isRecycled) {
            saveThumbnail(renderedPreview, thumbFile)
            runCatching {
                FileOutputStream(imageFile).use { out ->
                    renderedPreview.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
            }
        }

        val current = loadProjects(context).toMutableList()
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
                samplePlate = samplePlate
            )
        )
        val bounded = current.take(24)
        writeIndex(context, bounded)
        return bounded
    }

    fun loadSavedDocument(context: Context, record: ProjectRecord): KromaDocument? {
        record.samplePlate?.let { plateName ->
            runCatching { SamplePlate.valueOf(plateName) }.getOrNull()?.let { plate ->
                val sample = StudioPresets.loadSampleDocument(context, plate)
                val savedFile = File(projectDir(context), "${record.id}_image.png")
                if (!savedFile.exists()) {
                    return sample.copy(id = record.id, name = record.name)
                }
            }
        }
        val imageFile = File(projectDir(context), "${record.id}_image.png")
        if (!imageFile.exists()) return null
        val bmp = BitmapFactory.decodeFile(imageFile.absolutePath) ?: return null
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
        File(dir, "${id}_thumb.jpg").delete()
        File(dir, "${id}_image.png").delete()
        val updated = loadProjects(context).filterNot { it.id == id }
        writeIndex(context, updated)
        return updated
    }

    private fun saveThumbnail(source: Bitmap, outFile: File) {
        runCatching {
            val maxSide = 440
            val scale = if (maxOf(source.width, source.height) > maxSide) {
                maxSide.toFloat() / maxOf(source.width, source.height).toFloat()
            } else 1f
            val tw = (source.width * scale).toInt().coerceAtLeast(1)
            val th = (source.height * scale).toInt().coerceAtLeast(1)
            val thumb = if (scale < 0.99f) Bitmap.createScaledBitmap(source, tw, th, true) else source
            FileOutputStream(outFile).use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            if (thumb !== source) thumb.recycle()
        }
    }
}
