package com.example.engine.shader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.AdjustmentParams
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.CurvePoint
import com.example.engine.model.FallbackNotice
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode

/**
 * Deterministic Photoshop Action (.atn) node-graph step runner.
 * Translates parsed ActionOp commands into non-destructive adjustment, layer,
 * transform, blend, and ASL style updates, logs execution timing in ms,
 * and skips unsupported Adobe-only steps honestly.
 */
object ActionRunner {

    data class RunResult(
        val document: KromaDocument,
        val updatedSet: ActionSet
    )

    fun executeSingleStep(doc: KromaDocument, set: ActionSet, stepId: String): RunResult {
        var currentDoc = doc
        val updatedSteps = set.steps.map { step ->
            if (step.id != stepId) step else runStep(currentDoc, step).let { (nextDoc, nextStep) ->
                currentDoc = nextDoc
                nextStep
            }
        }
        return RunResult(currentDoc, set.copy(steps = updatedSteps))
    }

    fun executeSet(doc: KromaDocument, set: ActionSet): RunResult {
        var currentDoc = doc
        val updatedSteps = set.steps.map { step ->
            if (!step.enabled) {
                step.copy(status = ActionStepStatus.IDLE, lastDurationMs = 0L)
            } else {
                val (nextDoc, nextStep) = runStep(currentDoc, step)
                currentDoc = nextDoc
                nextStep
            }
        }
        return RunResult(currentDoc, set.copy(steps = updatedSteps))
    }

    private fun runStep(doc: KromaDocument, step: ActionStep): Pair<KromaDocument, ActionStep> {
        val startNs = System.nanoTime()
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
                val updatedDoc = doc.copy(
                    fallbackNotices = (doc.fallbackNotices + notice).distinctBy { it.id }
                )
                val dur = elapsedMs(startNs)
                updatedDoc to step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = dur)
            }

            is ActionOp.AddExposure -> mutateGrade(doc, step, startNs) {
                it.copy(exposure = (it.exposure + op.ev).coerceIn(-2f, 2f))
            }
            is ActionOp.AddContrast -> mutateGrade(doc, step, startNs) {
                it.copy(contrast = (it.contrast + op.delta).coerceIn(-1f, 1f))
            }
            is ActionOp.AddHighlightsShadows -> mutateGrade(doc, step, startNs) {
                it.copy(
                    highlights = (it.highlights + op.highlights).coerceIn(-1f, 1f),
                    shadows = (it.shadows + op.shadows).coerceIn(-1f, 1f)
                )
            }
            is ActionOp.SetSaturation -> mutateGrade(doc, step, startNs) {
                it.copy(saturation = op.sat.coerceIn(-1f, 1f))
            }
            is ActionOp.SetVibrance -> mutateGrade(doc, step, startNs) {
                it.copy(vibrance = op.vibrance.coerceIn(-1f, 1f))
            }
            is ActionOp.SetTemperature -> mutateGrade(doc, step, startNs) {
                it.copy(
                    temperature = op.temp.coerceIn(-1f, 1f),
                    tint = op.tint.coerceIn(-1f, 1f)
                )
            }
            is ActionOp.AddGrain -> mutateGrade(doc, step, startNs) {
                it.copy(grain = (it.grain + op.amount).coerceIn(0f, 1f))
            }
            is ActionOp.AddVignette -> mutateGrade(doc, step, startNs) {
                it.copy(vignette = (it.vignette + op.amount).coerceIn(0f, 1f))
            }
            is ActionOp.ApplyBlackAndWhite -> mutateGrade(doc, step, startNs) {
                it.copy(blackAndWhite = op.enabled)
            }
            is ActionOp.SetInvert -> mutateGrade(doc, step, startNs) {
                it.copy(invert = op.enabled)
            }
            is ActionOp.ApplyLut -> mutateGrade(doc, step, startNs) {
                it.copy(lutId = op.lutId, lutIntensity = op.intensity)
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
                val idx = doc.layers.indexOfLast { it.kind == LayerKind.RASTER }
                val layers = if (idx >= 0) {
                    doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(style = op.spec) else l }
                } else doc.layers
                val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
                doc.copy(layers = layers) to step.copy(status = status, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.SetTopBlendMode -> {
                val idx = doc.layers.indexOfLast { it.kind != LayerKind.ADJUSTMENT }
                val layers = if (idx >= 0) {
                    doc.layers.mapIndexed { i, l ->
                        if (i == idx) l.copy(blendMode = op.mode, opacity = op.opacity.coerceIn(0f, 1f)) else l
                    }
                } else doc.layers
                doc.copy(layers = layers) to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.SetLayerOpacity -> {
                val idx = doc.layers.indexOfLast { it.kind != LayerKind.ADJUSTMENT }
                val layers = if (idx >= 0) {
                    doc.layers.mapIndexed { i, l ->
                        if (i == idx) l.copy(opacity = op.opacity.coerceIn(0f, 1f)) else l
                    }
                } else doc.layers
                doc.copy(layers = layers) to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.AddSolidColorLayer -> {
                val added = LayerNode(
                    name = step.name.ifBlank { "Solid Fill" },
                    kind = LayerKind.SOLID_COLOR,
                    solidColor = op.color,
                    opacity = op.opacity.coerceIn(0f, 1f),
                    blendMode = op.mode
                )
                doc.copy(layers = doc.layers + added) to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.AddBlankLayer -> {
                val bmp = runCatching { Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888) }.getOrNull()
                val added = LayerNode(name = op.name, kind = LayerKind.RASTER, bitmap = bmp)
                doc.copy(layers = doc.layers + added) to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.DuplicateLayer -> {
                val target = doc.layers.lastOrNull()
                val nextDoc = if (target != null) {
                    val dupBmp = target.bitmap?.takeIf { !it.isRecycled }?.copy(Bitmap.Config.ARGB_8888, true)
                    doc.copy(
                        layers = doc.layers + target.copy(
                            id = java.util.UUID.randomUUID().toString(),
                            name = "${target.name} ${op.suffix}",
                            bitmap = dupBmp
                        )
                    )
                } else doc
                nextDoc to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.FlipLayer -> {
                val idx = doc.layers.indexOfLast { it.kind == LayerKind.RASTER && it.bitmap != null && !it.bitmap.isRecycled }
                val nextDoc = if (idx >= 0) {
                    val layer = doc.layers[idx]
                    val src = layer.bitmap!!
                    val m = Matrix().apply { if (op.horizontal) preScale(-1f, 1f) else preScale(1f, -1f) }
                    val flipped = Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
                    doc.copy(layers = doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(bitmap = flipped) else l })
                } else doc
                nextDoc to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }

            is ActionOp.MergeDown -> {
                val nextDoc = if (doc.layers.size >= 2) {
                    val top = doc.layers.last()
                    val bottom = doc.layers[doc.layers.lastIndex - 1]
                    val tb = top.bitmap?.takeIf { !it.isRecycled }
                    val bb = bottom.bitmap?.takeIf { !it.isRecycled }
                    if (tb != null && bb != null) {
                        val merged = Bitmap.createBitmap(doc.width, doc.height, Bitmap.Config.ARGB_8888)
                        val c = Canvas(merged)
                        val rect = android.graphics.Rect(0, 0, doc.width, doc.height)
                        c.drawBitmap(bb, null, rect, null)
                        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                            alpha = ((top.opacity * top.fill).coerceIn(0f, 1f) * 255f).toInt()
                        }
                        c.drawBitmap(tb, null, rect, p)
                        val list = doc.layers.dropLast(2) + bottom.copy(bitmap = merged)
                        doc.copy(layers = list)
                    } else doc
                } else doc
                nextDoc to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = elapsedMs(startNs))
            }
        }
    }

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)

    private fun mutateGrade(
        doc: KromaDocument,
        step: ActionStep,
        startNs: Long,
        transform: (AdjustmentParams) -> AdjustmentParams
    ): Pair<KromaDocument, ActionStep> {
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
        return doc.copy(layers = layers) to step.copy(status = status, lastDurationMs = elapsedMs(startNs))
    }
}
