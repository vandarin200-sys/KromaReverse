package com.example.engine.shader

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
 * Translates parsed ActionOp commands into non-destructive adjustment/style layer updates,
 * logs execution timing in ms, and skips proprietary Adobe steps honestly.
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
                val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                updatedDoc to step.copy(status = ActionStepStatus.SKIPPED_FALLBACK, lastDurationMs = dur)
            }

            is ActionOp.AddExposure -> mutateGrade(doc, step, startNs) { it.copy(exposure = (it.exposure + op.ev).coerceIn(-2f, 2f)) }
            is ActionOp.AddContrast -> mutateGrade(doc, step, startNs) { it.copy(contrast = (it.contrast + op.delta).coerceIn(-1f, 1f)) }
            is ActionOp.SetSaturation -> mutateGrade(doc, step, startNs) { it.copy(saturation = op.sat.coerceIn(-1f, 1f)) }
            is ActionOp.SetTemperature -> mutateGrade(doc, step, startNs) { it.copy(temperature = op.temp.coerceIn(-1f, 1f)) }
            is ActionOp.AddGrain -> mutateGrade(doc, step, startNs) { it.copy(grain = (it.grain + op.amount).coerceIn(0f, 1f)) }
            is ActionOp.AddVignette -> mutateGrade(doc, step, startNs) { it.copy(vignette = (it.vignette + op.amount).coerceIn(0f, 1f)) }
            is ActionOp.ApplyBlackAndWhite -> mutateGrade(doc, step, startNs) { it.copy(blackAndWhite = op.enabled) }
            is ActionOp.ApplyLut -> mutateGrade(doc, step, startNs) { it.copy(lutId = op.lutId, lutIntensity = op.intensity) }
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

            is ActionOp.ApplyLayerStyle -> {
                val idx = doc.layers.indexOfFirst { it.kind == LayerKind.RASTER }
                val layers = if (idx >= 0) {
                    doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(style = op.spec) else l }
                } else doc.layers
                val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
                doc.copy(layers = layers) to step.copy(status = status, lastDurationMs = dur)
            }

            is ActionOp.SetTopBlendMode -> {
                val idx = doc.layers.indexOfLast { it.kind != LayerKind.ADJUSTMENT }
                val layers = if (idx >= 0) {
                    doc.layers.mapIndexed { i, l -> if (i == idx) l.copy(blendMode = op.mode, opacity = op.opacity.coerceIn(0f, 1f)) else l }
                } else doc.layers
                val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                doc.copy(layers = layers) to step.copy(status = ActionStepStatus.EXECUTED, lastDurationMs = dur)
            }
        }
    }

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
        val dur = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val status = if (step.tier == CompatibilityTier.NATIVE_GPU) ActionStepStatus.EXECUTED else ActionStepStatus.EMULATED
        return doc.copy(layers = layers) to step.copy(status = status, lastDurationMs = dur)
    }
}
