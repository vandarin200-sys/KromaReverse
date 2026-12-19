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

    @Test
    fun aslParser_parsesMultiStyle8BslLibraryAndAllEffects() {
        fun writeUnicode(out: java.io.DataOutputStream, s: String) {
            out.writeInt(s.length)
            for (ch in s) out.writeChar(ch.code)
        }
        fun writeId(out: java.io.DataOutputStream, fourCC: String) {
            out.writeInt(0)
            out.writeBytes(fourCC.padEnd(4, ' ').take(4))
        }
        fun buildStyleEntry(name: String, strokePos: String, strokeSize: Double): ByteArray {
            val eb = java.io.ByteArrayOutputStream()
            val d = java.io.DataOutputStream(eb)
            d.writeInt(16) // descriptor version
            writeUnicode(d, name)
            writeId(d, "null")
            d.writeInt(2) // Nm   + Lefx
            writeId(d, "Nm  "); d.writeBytes("TEXT"); writeUnicode(d, name)
            writeId(d, "Lefx"); d.writeBytes("Objc")
            writeUnicode(d, "LayerFX"); writeId(d, "Lefx")
            d.writeInt(4) // DrSh, IrSh, FrFX, ebbl
            // DrSh
            writeId(d, "DrSh"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "DrSh")
            d.writeInt(4)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "Opct"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble(72.0)
            writeId(d, "Dstn"); d.writeBytes("UntF"); d.writeBytes("#Pxl"); d.writeDouble(18.0)
            writeId(d, "blur"); d.writeBytes("UntF"); d.writeBytes("#Pxl"); d.writeDouble(24.0)
            // IrSh
            writeId(d, "IrSh"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "IrSh")
            d.writeInt(2)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "Opct"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble(40.0)
            // FrFX
            writeId(d, "FrFX"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "FrFX")
            d.writeInt(3)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "Sz  "); d.writeBytes("UntF"); d.writeBytes("#Pxl"); d.writeDouble(strokeSize)
            writeId(d, "Styl"); d.writeBytes("enum"); writeId(d, "FStl"); writeId(d, strokePos)
            // ebbl
            writeId(d, "ebbl"); d.writeBytes("Objc"); writeUnicode(d, ""); writeId(d, "ebbl")
            d.writeInt(2)
            writeId(d, "enab"); d.writeBytes("bool"); d.writeByte(1)
            writeId(d, "dpth"); d.writeBytes("UntF"); d.writeBytes("#Prc"); d.writeDouble(160.0)
            return eb.toByteArray()
        }

        val bos = java.io.ByteArrayOutputStream()
        val out = java.io.DataOutputStream(bos)
        out.writeShort(2) // ASL version
        out.writeBytes("8BSL")
        out.writeShort(3) // subVersion
        out.writeInt(0) // patternLen
        out.writeInt(2) // 2 styles inside one library
        val s1 = buildStyleEntry("Darkroom Shadow", "InsF", 5.0)
        val s2 = buildStyleEntry("Silver Border", "OutF", 9.0)
        out.writeInt(s1.size); out.write(s1)
        out.writeInt(s2.size); out.write(s2)

        val styles = com.example.engine.parser.AslParser.parseLibrary("atelier.asl", bos.toByteArray()).getOrThrow()
        assertEquals(2, styles.size)
        assertEquals("Darkroom Shadow", styles[0].name)
        assertTrue(styles[0].spec.dropShadowEnabled)
        assertEquals(0.72f, styles[0].spec.dropShadowOpacity, 1e-3f)
        assertEquals(18f, styles[0].spec.dropShadowDistancePx, 1e-3f)
        assertTrue(styles[0].spec.innerShadowEnabled)
        assertEquals(com.example.engine.model.StrokePosition.INSIDE, styles[0].spec.strokePosition)
        assertTrue(styles[0].spec.bevelEmbossDeclared)
        assertEquals("Silver Border", styles[1].name)
        assertEquals(9f, styles[1].spec.strokeWidthPx, 1e-3f)
        assertEquals(com.example.engine.model.StrokePosition.OUTSIDE, styles[1].spec.strokePosition)
    }

    @Test
    fun atnParser_parsesMultiActionPackAndExtractsDescriptorParams() {
        fun writeUnicode(out: java.io.DataOutputStream, s: String) {
            out.writeInt(s.length)
            for (ch in s) out.writeChar(ch.code)
        }
        fun writePascal(out: java.io.DataOutputStream, s: String) {
            out.writeByte(s.length)
            out.writeBytes(s)
        }
        fun writeId(out: java.io.DataOutputStream, fourCC: String) {
            out.writeInt(0)
            out.writeBytes(fourCC.padEnd(4, ' ').take(4))
        }

        val bos = java.io.ByteArrayOutputStream()
        val out = java.io.DataOutputStream(bos)
        out.writeInt(16) // ATN v16
        writeUnicode(out, "Film Pack")
        out.writeByte(1) // expanded
        out.writeInt(2) // 2 actions inside pack

        // Action 1: Exposure +0.45 EV + Flip Horizontal
        out.writeShort(0); out.writeByte(0); out.writeByte(0); out.writeShort(0)
        writeUnicode(out, "Brighten")
        out.writeByte(1)
        out.writeInt(2)
        // Step 1: ExpA with descriptor
        out.writeByte(0); out.writeByte(1); out.writeByte(0); out.writeByte(0)
        out.writeBytes("long"); out.writeBytes("ExpA")
        writePascal(out, "Exposure")
        out.writeInt(1) // has descriptor
        writeUnicode(out, ""); writeId(out, "ExpA"); out.writeInt(1)
        writeId(out, "Exps"); out.writeBytes("doub"); out.writeDouble(0.45)
        // Step 2: FlpH
        out.writeByte(0); out.writeByte(1); out.writeByte(0); out.writeByte(0)
        out.writeBytes("long"); out.writeBytes("FlpH")
        writePascal(out, "Flip H")
        out.writeInt(0)

        // Action 2: Invert
        out.writeShort(0); out.writeByte(0); out.writeByte(0); out.writeShort(0)
        writeUnicode(out, "Negative")
        out.writeByte(1)
        out.writeInt(1)
        out.writeByte(0); out.writeByte(1); out.writeByte(0); out.writeByte(0)
        out.writeBytes("long"); out.writeBytes("Invr")
        writePascal(out, "Invert")
        out.writeInt(0)

        val sets = com.example.engine.parser.AtnParser.parseAll("film.atn", bos.toByteArray()).getOrThrow()
        assertEquals(2, sets.size)
        assertEquals(2, sets[0].steps.size)
        val expOp = sets[0].steps[0].op as ActionOp.AddExposure
        assertEquals(0.45f, expOp.ev, 1e-3f)
        assertTrue(sets[0].steps[1].op is ActionOp.FlipLayer)
        assertTrue(sets[1].steps[0].op is ActionOp.SetInvert)
    }
}
