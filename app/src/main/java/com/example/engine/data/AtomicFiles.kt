package com.example.engine.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream

/**
 * Writes [target] through a unique temp file and renames it into place, so a killed process, a failed
 * encode or a concurrent writer can never leave a half-written file behind.
 * [write] returns false when the content is incomplete; the previous file is then kept.
 */
internal fun writeFileAtomically(target: File, write: (OutputStream) -> Boolean) {
    val temp = File.createTempFile("${target.name}.", ".tmp", target.absoluteFile.parentFile)
    try {
        FileOutputStream(temp).use { stream ->
            val buffered = stream.buffered(16 * 1024)
            if (!write(buffered)) throw IOException("Incomplete write of ${target.name}")
            buffered.flush()
            stream.fd.sync()
        }
        // rename(2) replaces the destination in one step on Android.
        if (!temp.renameTo(target)) throw IOException("Cannot commit ${target.name}")
    } finally {
        temp.delete()
    }
}
