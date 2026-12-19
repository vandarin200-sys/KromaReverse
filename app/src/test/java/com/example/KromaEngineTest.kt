package com.example

import com.example.engine.model.ActionOp
import com.example.engine.model.ActionSet
import com.example.engine.model.ActionStep
import com.example.engine.model.ActionStepStatus
import com.example.engine.model.BlendMode
import com.example.engine.model.CompatibilityTier
import com.example.engine.model.KromaDocument
import com.example.engine.model.LayerKind
import com.example.engine.model.LayerNode
import com.example.engine.parser.BinaryReader
import com.example.engine.parser.CubeLutParser
import com.example.engine.shader.ActionRunner
import com.example.engine.shader.CompositorEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KromaEngineTest {

    @Test
    fun blendModes_matchW3CFormulas() {
        val (mr, mg, mb) = CompositorEngine.applyBlend(0.5f, 0.4f, 0.2f, 0.5f, 0.5f, 0.5f, BlendMode.MULTIPLY)
        assertEquals(0.25f, mr, 1e-4f)
        assertEquals(0.20f, mg, 1e-4f)
        assertEquals(0.10f, mb, 1e-4f)

        val (sr, _, _) = CompositorEngine.applyBlend(0.5f, 0.5f, 0.5f, 0.5f, 0.5f, 0.5f, BlendMode.SCREEN)
        assertEquals(0.75f, sr, 1e-4f)

        val (dr, _, _) = CompositorEngine.applyBlend(0.8f, 0.8f, 0.8f, 0.3f, 0.3f, 0.3f, BlendMode.DIFFERENCE)
        assertEquals(0.5f, dr, 1e-4f)
    }

    @Test
    fun packBits_decodesLiteralAndRepeatRuns() {
        // 0xFE (-2) + 0xAA => 3x 0xAA; 0x01 + 0x11 0x22 => 0x11, 0x22
        val encoded = byteArrayOf((-2).toByte(), 0xAA.toByte(), 0x01, 0x11, 0x22)
        val decoded = BinaryReader(encoded).decodePackBits(encoded, 5)
        assertEquals(0xAA.toByte(), decoded[0])
        assertEquals(0xAA.toByte(), decoded[1])
        assertEquals(0xAA.toByte(), decoded[2])
        assertEquals(0x11.toByte(), decoded[3])
        assertEquals(0x22.toByte(), decoded[4])
    }

    @Test
    fun cubeLutParser_samplesIdentityAndCorners() {
        val cube = """
            TITLE "Identity2"
            LUT_3D_SIZE 2
            0 0 0
            1 0 0
            0 1 0
            1 1 0
            0 0 1
            1 0 1
            0 1 1
            1 1 1
        """.trimIndent().toByteArray()
        val lut = CubeLutParser.parse("id.cube", cube).getOrThrow()
        assertEquals(2, lut.size)
        val (r, g, b) = lut.sample(0.25f, 0.5f, 0.75f)
        assertEquals(0.25f, r, 1e-4f)
        assertEquals(0.50f, g, 1e-4f)
        assertEquals(0.75f, b, 1e-4f)
    }

    @Test
    fun actionRunner_marksUnsupportedStepHonestlyAsSkippedFallback() {
        val doc = KromaDocument(
            name = "test.psd",
            width = 16,
            height = 16,
            layers = listOf(LayerNode(name = "Base", kind = LayerKind.RASTER))
        )
        val set = ActionSet(
            name = "Mixed",
            steps = listOf(
                ActionStep(
                    name = "Contrast",
                    eventId = "Lvls",
                    tier = CompatibilityTier.NATIVE_GPU,
                    op = ActionOp.AddContrast(0.2f)
                ),
                ActionStep(
                    name = "Neural",
                    eventId = "NrFl",
                    tier = CompatibilityTier.FALLBACK,
                    op = ActionOp.UnsupportedAdobeStep("NrFl", "Cloud only")
                )
            )
        )
        val res = ActionRunner.executeSet(doc, set)
        assertEquals(ActionStepStatus.EXECUTED, res.updatedSet.steps[0].status)
        assertEquals(ActionStepStatus.SKIPPED_FALLBACK, res.updatedSet.steps[1].status)
        assertTrue(res.document.fallbackNotices.isNotEmpty())
    }
}
