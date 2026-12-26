package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
import com.example.engine.data.TextManagementRepository
import com.example.engine.model.TextBoxState
import com.example.engine.shader.TextRenderer
import com.example.engine.text.TextScriptEngine
import com.example.engine.text.TextScriptPrefix
import com.example.engine.text.TextScriptSettings
import com.example.engine.text.TextShortcutBindings
import com.example.engine.text.TextStyleFolder
import com.example.engine.text.TextStylePreset
import com.example.ui.KromaViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TextManagementTest {

    @Test
    fun `page detection supports all required formats`() {
        assertEquals(1, TextScriptEngine.detectPageHeader("Page 1")?.pageNumber)
        assertEquals(2, TextScriptEngine.detectPageHeader("Page 2:")?.pageNumber)
        val p3 = TextScriptEngine.detectPageHeader("Page 3 - Chapter Title")
        assertEquals(3, p3?.pageNumber)
        assertEquals("Page 3 - Chapter Title", p3?.label)
        assertEquals(4, TextScriptEngine.detectPageHeader("[Page 4]")?.pageNumber)
        assertEquals(5, TextScriptEngine.detectPageHeader("## Page 5")?.pageNumber)
        assertEquals(6, TextScriptEngine.detectPageHeader("Hal 6")?.pageNumber)
        assertNull(TextScriptEngine.detectPageHeader("REG: Ini bukan header halaman."))
    }

    @Test
    fun `prefix matching supports multi-word special ignored and longest match`() {
        val prefixes = TextManagementRepository.builtInPrefixes() + listOf(
            TextScriptPrefix(id = "pfx_multi", prefix = "DIALOG UTAMA:", styleId = "sty_reg"),
            TextScriptPrefix(id = "pfx_off", prefix = "OFF:", styleId = "sty_reg", enabled = false)
        )

        val mReg = TextScriptEngine.matchPrefix("REG: Halo dunia", prefixes)
        assertNotNull(mReg)
        assertEquals("REG:", mReg!!.rawMatched)
        assertEquals("Halo dunia", mReg.strippedText)

        val mMulti = TextScriptEngine.matchPrefix("DIALOG UTAMA: Ayo mulai!", prefixes)
        assertNotNull(mMulti)
        assertEquals("DIALOG UTAMA:", mMulti!!.rawMatched)
        assertEquals("Ayo mulai!", mMulti.strippedText)

        val mExpr = TextScriptEngine.matchPrefix("(): Senyum kecil", prefixes)
        assertNotNull(mExpr)
        assertEquals("():", mExpr!!.rawMatched)
        assertEquals("Senyum kecil", mExpr.strippedText)

        val mQuote = TextScriptEngine.matchPrefix("\"\": Dialog khusus", prefixes)
        assertNotNull(mQuote)
        assertEquals("Dialog khusus", mQuote!!.strippedText)

        val mComment = TextScriptEngine.matchPrefix("// catatan penerjemah", prefixes)
        assertNotNull(mComment)
        assertTrue(mComment!!.prefix.ignored)

        assertNull(TextScriptEngine.matchPrefix("OFF: tidak aktif", prefixes))
    }

    @Test
    fun `conditional formatting and markdown strip markers and produce spans`() {
        val prefixes = TextManagementRepository.builtInPrefixes()
        val styles = TextManagementRepository.builtInStyles()

        val result = TextScriptEngine.parseInlineFormatting(
            input = "Ini **tebal** dan *miring* lalu {{SHOUT: TEKS BESAR}} normal.",
            prefixes = prefixes,
            styles = styles
        )
        assertEquals("Ini tebal dan miring lalu TEKS BESAR normal.", result.cleanText)
        assertFalse(result.cleanText.contains("{{"))
        assertFalse(result.cleanText.contains("}}"))
        assertFalse(result.cleanText.contains("*"))

        val boldSpan = result.spans.firstOrNull { it.bold == true && it.styleTag == null }
        assertNotNull(boldSpan)
        assertEquals("tebal", result.cleanText.substring(boldSpan!!.start, boldSpan.end))

        val italicSpan = result.spans.firstOrNull { it.italic == true && it.styleTag == null }
        assertNotNull(italicSpan)
        assertEquals("miring", result.cleanText.substring(italicSpan!!.start, italicSpan.end))

        val shoutSpan = result.spans.firstOrNull { it.styleTag == "SHOUT" }
        assertNotNull(shoutSpan)
        assertEquals("TEKS BESAR", result.cleanText.substring(shoutSpan!!.start, shoutSpan.end))
    }

    @Test
    fun `parseScript separates pages skips blank lines and ignores notes`() {
        val script = """
            Page 1
            REG: Halo!

            // catatan ini harus diabaikan
            SHOUT: {{SHOUT: BERHENTI!}}
            Page 2 - Klimaks
            THOUGHT: *Harus hati-hati.*
            SFX: BOOM!
        """.trimIndent()

        val (lines, pages, active) = TextScriptEngine.parseScript(
            rawScript = script,
            prefixes = TextManagementRepository.builtInPrefixes(),
            styles = TextManagementRepository.builtInStyles(),
            settings = TextScriptSettings(defaultStyleId = "sty_reg")
        )

        assertEquals(2, pages.size)
        assertEquals(1, pages[0].pageNumber)
        assertEquals(2, pages[0].lineCount)
        assertEquals(2, pages[1].pageNumber)
        assertEquals("Page 2 - Klimaks", pages[1].label)
        assertEquals(2, pages[1].lineCount)
        assertEquals(1, active.first)
        assertTrue(lines.first { it.rawText.startsWith("REG:") }.cleanText == "Halo!")
        assertTrue(lines.first { it.rawText.startsWith("//") }.isIgnored)
        assertTrue(lines.first { it.rawText.startsWith("SHOUT:") }.cleanText == "BERHENTI!")
    }

    @Test
    fun `auto fit keeps base size when fits and shrinks down to min scale when overflowing`() {
        val shortText = TextBoxState(text = "Ya", fontSizePx = 56f, boxWidthNorm = 0.72f)
        val fittedShort = TextScriptEngine.computeAutoFitFontSize(
            state = shortText,
            refWidthPx = 960f,
            targetWidthNorm = 0.72f,
            targetHeightNorm = 0.36f,
            minFontScale = 0.5f
        )
        assertEquals(56f, fittedShort, 0.01f)

        val longText = TextBoxState(
            text = "Ini adalah kalimat dialog yang sangat panjang sekali sehingga tidak akan muat pada ukuran huruf asli dan harus diperkecil otomatis agar tetap terbaca rapi di dalam balon teks komik.",
            fontSizePx = 96f,
            boxWidthNorm = 0.4f
        )
        val fittedLong = TextScriptEngine.computeAutoFitFontSize(
            state = longText,
            refWidthPx = 960f,
            targetWidthNorm = 0.4f,
            targetHeightNorm = 0.14f,
            minFontScale = 0.5f
        )
        assertTrue("Expected shrunk size < 96f, got $fittedLong", fittedLong < 96f)
        assertTrue("Expected size >= min bound 48f, got $fittedLong", fittedLong >= 48f)
    }

    @Test
    fun `findAndReplace and scriptStats work accurately`() {
        val sample = "REG: Halo Budi.\nTHOUGHT: halo budi lagi."
        val (ciText, ciCount) = TextScriptEngine.findAndReplace(sample, "budi", "Andi", caseSensitive = false)
        assertEquals(2, ciCount)
        assertTrue(ciText.contains("Halo Andi."))
        assertTrue(ciText.contains("Andi lagi."))

        val (_, csCount) = TextScriptEngine.findAndReplace(sample, "Budi", "Andi", caseSensitive = true)
        assertEquals(1, csCount)

        val (lines, chars) = TextScriptEngine.scriptStats(sample)
        assertEquals(2, lines)
        assertEquals(sample.length, chars)
    }

    @Test
    fun `repository persists full state and exports imports styles json`() {
        val base = TextManagementRepository.defaultState()
        val rawScript = "Page 1\nREG: Tes simpan\nSFX: CRACK!"
        val (lines, pages, active) = TextScriptEngine.parseScript(
            rawScript = rawScript,
            prefixes = base.prefixes,
            styles = base.stylePresets,
            settings = base.settings
        )
        val marked = lines.map { if (it.cleanText == "Tes simpan") it.copy(processed = true) else it }
        val customFolder = TextStyleFolder(id = "fld_custom", name = "Custom", parentId = "fld_dialog")
        val customStyle = TextStylePreset(
            id = "sty_custom",
            name = "Custom Shout",
            folderId = "fld_custom",
            assignedPrefix = "CUSTOM:",
            kerning = 0.08f,
            baselineShiftPx = -6f,
            antiAlias = false,
            ligatures = false
        )
        val state = base.copy(
            fullScriptText = rawScript,
            lines = marked,
            pages = pages,
            activePageNumber = active.first,
            activeLineIndex = active.second,
            styleFolders = base.styleFolders + customFolder,
            stylePresets = base.stylePresets + customStyle,
            settings = base.settings.copy(
                minFontScale = 0.62f,
                shortcuts = TextShortcutBindings(nextLine = "Ctrl+J")
            )
        )

        val json = TextManagementRepository.serializeStateJson(state)
        val restored = TextManagementRepository.deserializeStateJson(json).getOrThrow()
        assertEquals(rawScript, restored.fullScriptText)
        assertEquals(1, restored.processedQueueCount)
        assertEquals(0.62f, restored.settings.minFontScale, 0.001f)
        assertEquals("Ctrl+J", restored.settings.shortcuts.nextLine)
        assertTrue(restored.styleFolders.any { it.id == "fld_custom" && it.parentId == "fld_dialog" })
        val restoredStyle = restored.stylePresets.first { it.id == "sty_custom" }
        assertEquals(0.08f, restoredStyle.kerning, 0.001f)
        assertEquals(-6f, restoredStyle.baselineShiftPx, 0.001f)
        assertFalse(restoredStyle.antiAlias)
        assertFalse(restoredStyle.ligatures)

        val exported = TextManagementRepository.exportStylesJson(
            folders = listOf(customFolder),
            styles = listOf(customStyle),
            prefixes = base.prefixes.take(2)
        )
        val (impFolders, impStyles, impPrefixes) = TextManagementRepository.importStylesJson(exported).getOrThrow()
        assertEquals(1, impFolders.size)
        assertEquals("Custom Shout", impStyles.first().name)
        assertEquals(2, impPrefixes.size)
    }

    @Test
    fun `text renderer renders conditional spans kerning ligatures and baseline shift safely`() {
        val formatted = TextScriptEngine.parseInlineFormatting(
            input = "Normal {{SHOUT: BESAR}} *miring*",
            prefixes = TextManagementRepository.builtInPrefixes(),
            styles = TextManagementRepository.builtInStyles()
        )
        val state = TextBoxState(
            text = formatted.cleanText,
            styledSpans = formatted.spans,
            fontSizePx = 48f,
            kerning = 0.05f,
            baselineShiftPx = -4f,
            antiAlias = true,
            ligatures = false,
            strokeWidthPx = 3f
        )
        val measured = TextRenderer.measure(state, refWidthPx = 800f, fallbackPlaceholder = "Teks")
        assertTrue(measured.widthPx > 0f && measured.heightPx > 0f)

        val bmp = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        TextRenderer.drawTextBox(canvas, state, centerX = 200f, centerY = 100f, refWidthPx = 400f)
        bmp.recycle()
    }

    @Test
    fun `viewModel smart insertion and undo restore queue progress`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = KromaViewModel(app)
        vm.createBlankProject(800, 1000, "QueueTest")
        vm.updateFullScript("Page 1\nREG: Baris pertama\nSHOUT: Baris kedua")

        // Wait for coroutine state sync on Main Looper
        var syncWait = 0
        while (vm.uiState.value.textManagement.totalQueueCount < 2 && syncWait < 100) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(25)
            syncWait++
        }
        shadowOf(Looper.getMainLooper()).idle()

        val before = vm.uiState.value.textManagement
        assertEquals(2, before.totalQueueCount)
        assertEquals(0, before.processedQueueCount)

        // Tap blank area triggers Smart Text Insertion for line 1 ("REG: Baris pertama")
        vm.openTextEditorAt(0.5f, 0.5f)
        val editor = vm.uiState.value.activeTextEditor
        assertNotNull(editor)
        assertEquals("Baris pertama", editor!!.text)
        assertEquals("REG:", editor.detectedPrefixLabel)
        assertNotNull(editor.sourceQueueLineIndex)

        // Commit text -> marks processed and advances active line to line 2
        vm.commitTextEditor()
        var wait = 0
        while (vm.uiState.value.activeTextEditor != null && wait < 200) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(40)
            wait++
        }
        shadowOf(Looper.getMainLooper()).idle()
        val afterCommit = vm.uiState.value.textManagement
        assertEquals(1, afterCommit.processedQueueCount)
        assertEquals("Baris kedua", afterCommit.activeLine?.cleanText)

        // Undo restores line 1 back to unprocessed & active queue pointer
        assertTrue(vm.undo())
        val afterUndo = vm.uiState.value.textManagement
        assertEquals(0, afterUndo.processedQueueCount)
        assertEquals("Baris pertama", afterUndo.activeLine?.cleanText)

        // Redo re-marks line 1 processed & advances again
        assertTrue(vm.redo())
        val afterRedo = vm.uiState.value.textManagement
        assertEquals(1, afterRedo.processedQueueCount)
        assertEquals("Baris kedua", afterRedo.activeLine?.cleanText)
    }
}
