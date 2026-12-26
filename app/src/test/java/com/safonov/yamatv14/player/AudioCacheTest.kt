package com.safonov.yamatv14.player

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AudioCacheTest {

    @Test
    fun formatSize_handlesZeroAndRanges() {
        assertEquals("0 МБ", AudioCache.formatSize(0L))
        assertEquals("0 МБ", AudioCache.formatSize(-10L))
        assertEquals("0 МБ", AudioCache.formatSize(10L * 1024L))
        assertEquals("1,5 МБ", AudioCache.formatSize(1536L * 1024L))
        assertEquals("15 МБ", AudioCache.formatSize(15L * 1024L * 1024L))
        assertEquals("512 МБ", AudioCache.formatSize(AudioCache.MAX_BYTES))
    }

    @Test
    fun directorySize_missingDirectoryIsZero() {
        val dir = File(System.getProperty("java.io.tmpdir"), "no-audio-cache-${System.nanoTime()}")
        assertEquals(0L, AudioCache.directorySize(dir))
    }

    @Test
    fun directorySize_sumsNestedFiles() {
        val dir = Files.createTempDirectory("audio-cache-test").toFile()
        try {
            File(dir, "a.bin").writeBytes(ByteArray(1000))
            val nested = File(dir, "nested").apply { mkdirs() }
            File(nested, "b.bin").writeBytes(ByteArray(2000))
            assertEquals(3000L, AudioCache.directorySize(dir))
        } finally {
            dir.deleteRecursively()
        }
    }
}
