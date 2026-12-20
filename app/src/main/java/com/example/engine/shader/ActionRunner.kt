package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionPlaybackReport
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.CanvasSelection
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurvePoint
import com.example.engine.model.FallbackNotice
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.model.TextBoxState
import java.util.UUID
import kotlin.math.abs

/**
 * Deterministic Photoshop Action (.atn) execution engine.
 * Supports Play Step, Play From Selected Step, Play Action, Play Entire Set,
 * Stop/Cancel signaling, safe target layer resolution, non-silent error reporting,
 * and complete execution diagnostics via ActionPlaybackReport.
 */
object ActionRunner {

    @Volatile
    var cancelRequested: Boolean = false

    data class RunResult(
        val document: KromaDocument,
        val updatedSet: ActionSet,
        val report: ActionPlaybackReport,
        val updatedSelection: CanvasSelection? = null,
        val selectionChanged: Boolean = false
    )

    fun executeSingleStep(doc: KromaDocument, set: ActionSet, stepId: String, activeLayerId: String? = null): RunResult {
        cancelRequested = false
        val targetStep = set.steps.firstOrNull { it.id == stepId }
            ?: return RunResult(
                doc, set,
                ActionPlaybackReport(
                    actionName = set.name,
                    totalSteps = set.steps.size,
                    executedSteps = emptyList(),
                    skippedSteps = emptyList(),
                    pendingSteps = emptyList(),
                    failedStepName = "Langkah tidak ditemukan",
                    failureReason = "ID langkah tidak tersedia pada action '${set.name}'."
                )
            )
        var currentDoc = doc
        var sel: CanvasSelection? = null
        var selChanged = false
        val executed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        var failName: String? = null
        var failReason: String? = null
        var totalMs = 0L

        val updatedSteps = set.steps.map { step ->
            if (step.id != stepId) step else {
                val res = runStepSafe(currentDoc, step, activeLayerId)
                currentDoc = res.doc
                totalMs += res.step.lastDurationMs
                if (res.selectionChanged) {
                    sel = res.selection
                    selChanged = true
                }
                when (res.step.status) {
                    ActionStepStatus.EXECUTED, ActionStepStatus.EMULATED -> executed.add(res.step.name)
                    ActionStepStatus.SKIPPED_FALLBACK -> skipped.add(res.step.name)
                    ActionStepStatus.ERROR -> {
                        failName = res.step.name
                        failReason = res.step.lastError ?: "Gagal menjalankan langkah."
                    }
                    else -> Unit
                }
                res.step
            }
        }
        return RunResult(
            document = currentDoc,
            updatedSet = set.copy(steps = updatedSteps),
            report = ActionPlaybackReport(
                actionName = set.name,
                totalSteps = 1,
                executedSteps = executed,
                skippedSteps = skipped,
                pendingSteps = emptyList(),
                failedStepName = failName,
                failureReason = failReason,
                totalDurationMs = totalMs
            ),
            updatedSelection = sel,
            selectionChanged = selChanged
        )
    }

    fun executeSet(
        doc: KromaDocument,
        set: ActionSet,
        fromStepId: String? = null,
        activeLayerId: String? = null,
        onProgress: ((currentIdx: Int, total: Int, stepName: String) -> Unit)? = null
    ): RunResult {
        cancelRequested = false
        val startIndex = if (fromStepId != null) set.steps.indexOfFirst { it.id == fromStepId }.coerceAtLeast(0) else 0
        var currentDoc = doc
        var sel: CanvasSelection? = null
        var selChanged = false
        val executed = mutableListOf<String>()
        val skipped = mutableListOf<String>()
        val pending = mutableListOf<String>()
        var failName: String? = null
        var failReason: String? = null
        var stoppedEarly = false
        var totalMs = 0L

        val updatedSteps = set.steps.mapIndexed { idx, step ->
            when {
                idx < startIndex -> step
                !step.enabled -> step.copy(status = ActionStepStatus.IDLE, lastDurationMs = 0L, lastError = null)
                stoppedEarly || failName != null -> {
                    pending.add(step.name)
                    step.copy(status = ActionStepStatus.IDLE)
                }
                cancelRequested -> {
                    stoppedEarly = true
                    pending.add(step.name)
                    step.copy(status = ActionStepStatus.IDLE)
                }
                else -> {
                    onProgress?.invoke(idx + 1, set.steps.size, step.name)
                    val res = runStepSafe(currentDoc, step, activeLayerId)
                    currentDoc = res.doc
                    totalMs += res.step.lastDurationMs
                    if (res.selectionChanged) {
                        sel = res.selection
                        selChanged = true
                    }
                    when (res.step.status) {
                        ActionStepStatus.EXECUTED, ActionStepStatus.EMULATED -> executed.add(res.step.name)
                        ActionStepStatus.SKIPPED_FALLBACK -> skipped.add(res.step.name)
                        ActionStepStatus.ERROR -> {
                            failName = res.step.name
                            failReason = res.step.lastError ?: "Operasi gagal."
                        }
                        else -> Unit
                    }
                    res.step
                }
            }
        }

        return RunResult(
            document = currentDoc,
            updatedSet = set.copy(steps = updatedSteps),
            report = ActionPlaybackReport(
                actionName = set.name,
                totalSteps = (set.steps.size - startIndex).coerceAtLeast(0),
                executedSteps = executed,
                skippedSteps = skipped,
                pendingSteps = pending,
                failedStepName = failName,
                failureReason = failReason,
                totalDurationMs = totalMs,
                stoppedEarly = stoppedEarly
            ),
            updatedSelection = sel,
            selectionChanged = selChanged
        )
    }

    private data class StepExecutionResult(
        val doc: KromaDocument,
        val step: ActionStep,
        val selection: CanvasSelection? = null,
        val selectionChanged: Boolean = false
    )

    private fun runStepSafe(doc: KromaDocument, step: ActionStep, activeLayerId: String?): StepExecutionResult {
        val startNs = System.nanoTime()
        return try {
            runStepInternal(doc, step, activeLayerId, startNs)
        } catch (t: Throwable) {
            StepExecutionResult(
                doc = doc,
                step = step.copy(
                    status = ActionStepStatus.ERROR,
                    lastDurationMs = elapsedMs(startNs),
                    lastError = t.message ?: t.javaClass.simpleName
                )
            )
        }
    }

    private fun resolveTargetIndex(doc: KromaDocument, step: ActionStep, activeLayerId: String?, preferRaster: Boolean = false): Int {
        if (!step.targetLayerName.isNullOrBlank()) {
            val byName = doc.layers.indexOfLast { it.name.equals(step.targetLayerName, ignoreCase = true) }
            if (byName >= 0) return byName
        }
        if (activeLayerId != null) {
            val byId = doc.layers.indexOfFirst { it.id == activeLayerId && (!preferRaster || it.kind == LayerKind.RASTER) }
            if (byId >= 0) return byId
        }
        return if (preferRaster) doc.layers.indexOfLast { it.kind == LayerKind.RASTER }
        else doc.layers.indexOfLast { it.kind != LayerKind.ADJUSTMENT && it.kind != LayerKind.GROUP }.takeIf { it >= 0 }
            ?: doc.layers.lastIndex
    }

    private fun runStepInternal(doc: KromaDocument, step: ActionStep, activeLayerId: String?, startNs: Long): StepExecutionResult {
        return when (val op = step.op) {
            is ActionOp.UnsupportedAdobeStep -> {
                val notice = FallbackNotice(
                    id = "atn_${step.eventId}_${step.id.take(4)}",
                    sourceFormat = "ATN/${step.eventId}",
                    featureTag = step.eventId,
                    title = "Skipped: ${step.name}",
                    detail = op.reason,
                    tier = CompatibilityTier.FALLBACK
                )
                val updatedDoc = doc.copy(fallbackNotices = (doc.fallbackNotices + notice).distinctBy { it.id })
                StepExecutionResult(updatedDoc, step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AddExposure -> mutateGrade(doc, step, startNs) { it.copy(exposure = (it.exposure + op.ev).coerceIn(-2f, 2f)) }
            is ActionOp.AddContrast -> mutateGrade(doc, step, startNs) { it.copy(contrast = (it.contrast + op.delta).coerceIn(-1f, 1f)) }
            is ActionOp.AddHighlightsShadows -> mutateGrade(doc, step, startNs) {
                it.copy(
                    highlights = (it.highlights + op.highlights).coerceIn(-1f, 1f),
                    shadows = (it.shadows + op.shadows).coerceIn(-1f, 1f)
                )
            }
            is ActionOp.SetSaturation -> mutateGrade(doc, step, startNs) { it.copy(saturation = op.sat.coerceIn(-1f, 1f)) }
            is ActionOp.SetVibrance -> mutateGrade(doc, step, startNs) { it.copy(vibrance = op.vibrance.coerceIn(-1f, 1f)) }
            is ActionOp.SetTemperature -> mutateGrade(doc, step, startNs) { it.copy(temperature = op.temp.coerceIn(-1f, 1f), tint = op.tint.coerceIn(-1f, 1f)) }
            is ActionOp.AddGrain -> mutateGrade(doc, step, startNs) { it.copy(grain = (it.grain + op.amount).coerceIn(0f, 1f)) }
            is ActionOp.AddVignette -> mutateGrade(doc, step, startNs) { it.copy(vignette = (it.vignette + op.amount).coerceIn(0f, 1f)) }
            is ActionOp.ApplyBlackAndWhite -> mutateGrade(doc, step, startNs) { it.copy(blackAndWhite = op.enabled) }
            is ActionOp.SetInvert -> mutateGrade(doc, step, startNs) { it.copy(invert = op.enabled) }
            is ActionOp.ApplyLut -> mutateGrade(doc, step, startNs) { it.copy(lutId = op.lutId, lutIntensity = op.intensity) }
            is ActionOp.LevelsAdjust -> mutateGrade(doc, step, startNs) {
                val ev = ((op.gamma - 1f) * 0.65f).coerceIn(-1.5f, 1.5f)
                val ct = ((op.whitePoint - op.blackPoint).let { span -> if (span < 0.99f) (1f - span) * 0.6f else 0f }).coerceIn(-0.5f, 0.8f)
                it.copy(exposure = (it.exposure + ev).coerceIn(-2f, 2f), contrast = (it.contrast + ct).coerceIn(-1f, 1f))
            }
            is ActionOp.ColorBalanceAdjust -> mutateGrade(doc, step, startNs) {
                val temp = ((op.cyanRed - op.yellowBlue) * 0.6f).coerceIn(-1f, 1f)
                val tint = (-op.magentaGreen * 0.5f).coerceIn(-1f, 1f)
                it.copy(temperature = temp, tint = tint)
            }
            is ActionOp.HueSaturationAdjust -> mutateGrade(doc, step, startNs) {
                it.copy(
                    saturation = op.saturation.coerceIn(-1f, 1f),
                    exposure = (it.exposure + op.lightness * 0.8f).coerceIn(-2f, 2f),
                    temperature = (it.temperature + op.hueDeg / 360f).coerceIn(-1f, 1f)
                )
            }
            is ActionOp.ApplySCurve -> mutateGrade(doc, step, startNs) {
                val s = op.strength.coerceIn(-0.25f, 0.25f)
                it.copy(
                    rgbCurve = listOf(
                        CurvePoint(0f, 0f),
                        CurvePoint(0.25f, (0.25f - s * 0.45f).coerceIn(0f, 1f)),
                        CurvePoint(0.5f, 0.5f),
                        CurvePoint(0.75f, (0.75f + s * 0.45f).coerceIn(0f, 1f)),
                        CurvePoint(1f, 1f)
                    )
                )
            }
            is ActionOp.ApplyCurves -> mutateGrade(doc, step, startNs) {
                it.copy(
                    rgbCurve = op.rgb ?: it.rgbCurve,
                    redCurve = op.red ?: it.redCurve,
                    greenCurve = op.green ?: it.greenCurve,
                    blueCurve = op.blue ?: it.blueCurve
                )
            }

            is ActionOp.ApplyLayerStyle -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                    .takeIf { it >= 0 } ?: doc.layers.indexOfLast { it.kind == LayerKind.TYPE_LAYER }
                if (idx < 0) {
                    return errorResult(doc, step, startNs, "Tidak ada layer raster/teks untuk menerapkan Layer Style.")
                }
                val layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(style = op.spec) else l }
                val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = status, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SetTopBlendMode -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Dokumen tidak memiliki layer target.")
                val layers = doc.layers.mapIndexed { i, l ->
                    if (i == idx) l.copy(blendMode = op.mode, opacity = op.opacity.coerceIn(0f, 1f)) else l
                }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SetLayerOpacity -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Dokumen tidak memiliki layer target.")
                val layers = doc.layers.mapIndexed { i, l ->
                    if (i == idx) l.copy(opacity = op.opacity.coerceIn(0f, 1f)) else l
                }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AddSolidColorLayer -> {
                val added = LayerNode(
                    name = step.name.ifBlank { "Solid Fill" },
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = op.color,
                    opacity = op.opacity.coerceIn(0f, 1f),
                    blendMode = op.mode
                )
                StepExecutionResult(doc.copy(layers = doc.layers + added), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.AddBlankLayer -> {
                val bmp = runCatching { Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888) }.getOrNull()
                val added = LayerNode(name = op.name, kind = LayerKind.RASTER, bitmap = bmp)
                StepExecutionResult(doc.copy(layers = doc.layers + added), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.DuplicateLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                val target = doc.layers.getOrNull(idx) ?: return errorResult(doc, step, startNs, "Tidak ada layer untuk diduplikat.")
                val dupBmp = target.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
                val nextDoc = doc.copy(
                    layers = doc.layers + target.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${target.name} ${op.suffix}",
                        bitmap = dupBmp
                    )
                )
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.RenameLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(name = op.newName) else l }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.DeleteLayer -> {
                if (doc.layers.size <= 1) return errorResult(doc, step, startNs, "Tidak bisa menghapus layer terakhir.")
                val idx = if (!op.layerName.isNullOrBlank()) {
                    doc.layers.indexOfLast { it.name.equals(op.layerName, ignoreCase = true) }
                } else resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer '${op.layerName ?: "target"}' tidak ditemukan.")
                val layers = doc.layers.filterIndexed { i, _ -> i != idx }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.MoveLayerOrder -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val targetIdx = (idx + op.delta).coerceIn(0, doc.layers.lastIndex)
                val list = doc.layers.toMutableList()
                val item = list.removeAt(idx)
                list.add(targetIdx, item)
                StepExecutionResult(doc.copy(layers = list), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.TransformLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId)
                if (idx < 0) return errorResult(doc, step, startNs, "Layer target tidak ditemukan.")
                val layers = doc.layers.mapIndexed { i, l ->
                    if (i != idx) l else l.copy(
                        offsetX = op.offsetX,
                        offsetY = op.offsetY,
                        scaleX = op.scaleX.coerceIn(0.05f, 8f),
                        scaleY = op.scaleY.coerceIn(0.05f, 8f),
                        rotationDeg = op.rotationDeg
                    )
                }
                StepExecutionResult(doc.copy(layers = layers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.FlipLayer -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                if (layer == null || src == null) return errorResult(doc, step, startNs, "Layer target tidak memiliki bitmap untuk di-flip.")
                val m = Matrix().apply { if (op.horizontal) preScale(-1f, 1f) else preScale(1f, -1f) }
                val flipped = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = flipped) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.MergeDown -> {
                if (doc.layers.size < 2) return errorResult(doc, step, startNs, "Butuh minimal 2 layer untuk Merge Down.")
                val top = doc.layers.last()
                val bottom = doc.layers[doc.layers.lastIndex - 1]
                val tb = top.bitmap?.takeIf { !it.isRecycled }
                val bb = bottom.bitmap?.takeIf { !it.isRecycled }
                if (tb == null || bb == null) return errorResult(doc, step, startNs, "Salah satu layer bukan bitmap raster.")
                val merged = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(merged)
                val rect = Rect(0, 0, doc.width, doc.height)
                c.drawBitmap(bb, null, rect, null)
                val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                    alpha = ((top.opacity * top.fill).coerceIn(0f, 1f) * 255f).toInt()
                }
                c.drawBitmap(tb, null, rect, p)
                val list = doc.layers.dropLast(2) + bottom.copy(bitmap = merged)
                StepExecutionResult(doc.copy(layers = list), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.ResizeDocument -> {
                val nw = op.width.coerceIn(32, 8192)
                val nh = op.height.coerceIn(32, 8192)
                val nextLayers = doc.layers.map { l ->
                    val src = l.bitmap ?: return@map l
                    if (src.isRecycled) return@map l
                    if (op.isCanvasResize) {
                        val canvasBmp = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
                        val c = Canvas(canvasBmp)
                        c.drawBitmap(src, (nw - src.width) * 0.5f, (nh - src.height) * 0.5f, null)
                        l.copy(bitmap = canvasBmp)
                    } else {
                        l.copy(bitmap = Bitmap.createScaledBitmap(src, nw, nh, true))
                    }
                }
                StepExecutionResult(doc.copy(width = nw, height = nh, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.CropNormalized -> {
                val l = minOf(op.left, op.right).coerceIn(0f, 0.9f)
                val r = maxOf(op.left, op.right).coerceIn(l + 0.08f, 1f)
                val t = minOf(op.top, op.bottom).coerceIn(0f, 0.9f)
                val b = maxOf(op.top, op.bottom).coerceIn(t + 0.08f, 1f)
                val newW = ((r - l) * doc.width).toInt().coerceAtLeast(32)
                val newH = ((b - t) * doc.height).toInt().coerceAtLeast(32)
                val x0 = (l * doc.width).toInt()
                val y0 = (t * doc.height).toInt()
                val nextLayers = doc.layers.map { layer ->
                    val src = layer.bitmap?.takeIf { !it.isRecycled } ?: return@map layer
                    val sx = (x0 * src.width / doc.width.coerceAtLeast(1)).coerceIn(0, src.width - 1)
                    val sy = (y0 * src.height / doc.height.coerceAtLeast(1)).coerceIn(0, src.height - 1)
                    val sw = ((r - l) * src.width).toInt().coerceIn(1, src.width - sx)
                    val sh = ((b - t) * src.height).toInt().coerceIn(1, src.height - sy)
                    layer.copy(bitmap = Bitmap.createBitmap(src, sx, sy, sw, sh))
                }
                StepExecutionResult(doc.copy(width = newW, height = newH, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.RotateDocument -> {
                val isQuarter = abs(op.angleDeg % 180f) in 89f..91f
                val nextW = if (isQuarter) doc.height else doc.width
                val nextH = if (isQuarter) doc.width else doc.height
                val nextLayers = doc.layers.map { layer ->
                    val src = layer.bitmap?.takeIf { !it.isRecycled } ?: return@map layer
                    val m = Matrix().apply { postRotate(op.angleDeg) }
                    layer.copy(bitmap = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true))
                }
                StepExecutionResult(doc.copy(width = nextW, height = nextH, layers = nextLayers), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.GaussianBlur -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                if (layer == null || src == null) return errorResult(doc, step, startNs, "Layer target tidak memiliki bitmap untuk di-blur.")
                val blurred = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
                val c = Canvas(blurred)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    maskFilter = BlurMaskFilter(op.radiusPx.coerceIn(1f, 60f), BlurMaskFilter.Blur.NORMAL)
                }
                c.drawBitmap(src, 0f, 0f, p)
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = blurred) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EMULATED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.Sharpen -> mutateGrade(doc, step, startNs) {
                it.copy(contrast = (it.contrast + op.amount.coerceIn(0f, 0.6f)).coerceIn(-1f, 1f))
            }

            is ActionOp.FillColor -> {
                val idx = resolveTargetIndex(doc, step, activeLayerId, preferRaster = true)
                val layer = doc.layers.getOrNull(idx)
                val src = layer?.bitmap?.takeIf { !it.isRecycled }
                if (layer == null || src == null) {
                    val solid = LayerNode(name = "Fill Layer", kind = LayerKind.SOLID_COLOR, solidColor = op.color, opacity = op.opacity.coerceIn(0f, 1f))
                    return StepExecutionResult(doc.copy(layers = doc.layers + solid), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
                }
                val copy = src.copy(Bitmap.Config.ARGB_8888, true)
                val c = Canvas(copy)
                val p = Paint().apply {
                    color = Color.argb((op.opacity.coerceIn(0f, 1f) * 255).toInt(), Color.red(op.color), Color.green(op.color), Color.blue(op.color))
                }
                c.drawRect(0f, 0f, copy.width.toFloat(), copy.height.toFloat(), p)
                val nextDoc = doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = copy) else l })
                StepExecutionResult(nextDoc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }

            is ActionOp.SelectOp -> {
                val nextSel = if (op.clear) null else CanvasSelection(shape = op.shape)
                StepExecutionResult(doc, step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null), selection = nextSel, selectionChanged = true)
            }

            is ActionOp.AddTextOp -> {
                val ts = TextBoxState(text = op.text, fontSizePx = op.fontSizePx, textColor = op.color)
                val layerId = java.util.UUID.randomUUID().toString()
                val textLayer = LayerNode(
                    id = layerId,
                    name = ts.layerDisplayName("Teks"),
                    kind = LayerKind.TYPE_LAYER,
                    bitmap = null,
                    textState = ts.copy(editingLayerId = layerId)
                )
                StepExecutionResult(doc.copy(layers = doc.layers + textLayer), step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs), lastError = null))
            }
        }
    }

    private fun errorResult(doc: KromaDocument, step: ActionStep, startNs: Long, reason: String): StepExecutionResult =
        StepExecutionResult(
            doc = doc,
            step = step.copy(status = ActionStepStatus.ERROR, lastDurationMs = elapsedMs(startNs), lastError = reason)
        )

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

    private fun mutateGrade(
        doc: KromaDocument,
        step: ActionStep,
        startNs: Long,
        transform: (AdjustmentParams) -> AdjustmentParams
    ): StepExecutionResult {
        val adjIdx = doc.layers.indexOfLast { it.kind == LayerKind.ADJUSTMENT }
        val layers = if (adjIdx >= 0) {
            doc.layers.mapIndexed { i, l ->
                if (i == adjIdx) l.copy(adjustment = transform(l.adjustment ?: AdjustmentParams()), visible = true)
                else l
            }
        } else {
            doc.layers + LayerNode(
                name = "ATN Grade Stack",
                kind = LayerKind.ADJUSTMENT,
                adjustment = transform(AdjustmentParams())
            )
        }
        val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
        return StepExecutionResult(doc.copy(layers = layers), step.copy(status = status, lastDurationMs = elapsedMs(startNs), lastError = null))
    }
}
