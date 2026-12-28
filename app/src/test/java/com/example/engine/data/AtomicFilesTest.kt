package com.example.engine.data

import java.io.File
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AtomicFilesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun target() = File(folder.root, "layer.png").apply { writeText("old") }

    @Test
    fun interruptedOrFailedWriteKeepsThePreviousFile() {
        val file = target()
        runCatching { writeFileAtomically(file) { it.write(1); error("killed") } }
        runCatching { writeFileAtomically(file) { it.write(1); false } }
        assertEquals("old", file.readText())
        assertEquals(listOf("layer.png"), folder.root.list()!!.toList())
    }

    @Test
    fun concurrentWritersNeverProduceAMixedFile() {
        val file = target()
        val versions = List(4) { n -> ByteArray(300_000) { n.toByte() } }
        versions.map { bytes ->
            thread {
                repeat(10) {
                    writeFileAtomically(file) { out ->
                        bytes.toList().chunked(10_000).forEach { out.write(it.toByteArray()) }
                        true
                    }
                }
            }
        }.forEach { it.join() }
        assertTrue(versions.any { it.contentEquals(file.readBytes()) })
    }
}
