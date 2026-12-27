package com.safonov.yamatv14.data.settings

import com.safonov.yamatv14.data.api.StreamVariant
import com.safonov.yamatv14.data.stream.StreamResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AudioQualityTest {

    private val variants = listOf(
        StreamVariant("mp3", 320, "mp3-320", false),
        StreamVariant("aac", 192, "aac-192", false),
        StreamVariant("mp3", 128, "mp3-128", false),
        StreamVariant("mp3", 64, "mp3-64", false),
        StreamVariant("aac", 32, "aac-32", false)
    )

    @Test
    fun nextAudioQuality_cyclesThroughAll() {
        assertEquals(AudioQuality.HIGH, nextAudioQuality(AudioQuality.AUTO))
        assertEquals(AudioQuality.STANDARD, nextAudioQuality(AudioQuality.HIGH))
        assertEquals(AudioQuality.ECONOMY, nextAudioQuality(AudioQuality.STANDARD))
        assertEquals(AudioQuality.AUTO, nextAudioQuality(AudioQuality.ECONOMY))
    }

    @Test
    fun shiftAudioQuality_clampsAtEdges() {
        assertEquals(AudioQuality.AUTO, shiftAudioQuality(AudioQuality.AUTO, -1))
        assertEquals(AudioQuality.HIGH, shiftAudioQuality(AudioQuality.AUTO, 1))
        assertEquals(AudioQuality.AUTO, shiftAudioQuality(AudioQuality.HIGH, -1))
        assertEquals(AudioQuality.ECONOMY, shiftAudioQuality(AudioQuality.ECONOMY, 1))
    }

    @Test
    fun chooseStreamVariant_autoPicksMaxBitrate() {
        assertEquals("mp3-320", StreamResolver.chooseStreamVariant(variants, AudioQuality.AUTO)?.downloadInfoUrl)
    }

    @Test
    fun chooseStreamVariant_respectsCeilings() {
        assertEquals("mp3-320", StreamResolver.chooseStreamVariant(variants, AudioQuality.HIGH)?.downloadInfoUrl)
        assertEquals("aac-192", StreamResolver.chooseStreamVariant(variants, AudioQuality.STANDARD)?.downloadInfoUrl)
        assertEquals("mp3-64", StreamResolver.chooseStreamVariant(variants, AudioQuality.ECONOMY)?.downloadInfoUrl)
    }

    @Test
    fun chooseStreamVariant_economy_withoutLowVariantFallsBackToLightest() {
        val onlyHigh = listOf(
            StreamVariant("mp3", 320, "mp3-320", false),
            StreamVariant("aac", 192, "aac-192", false)
        )
        assertEquals("aac-192", StreamResolver.chooseStreamVariant(onlyHigh, AudioQuality.ECONOMY)?.downloadInfoUrl)
    }

    @Test
    fun chooseStreamVariant_ignoresPreviewAndUnknownCodecs() {
        val preview = listOf(
            StreamVariant("mp3", 128, "preview", true),
            StreamVariant("flac", 1000, "flac", false),
            StreamVariant("aac", 256, "aac-256", false)
        )
        assertEquals("aac-256", StreamResolver.chooseStreamVariant(preview, AudioQuality.HIGH)?.downloadInfoUrl)
        assertNull(StreamResolver.chooseStreamVariant(emptyList(), AudioQuality.AUTO))
    }

    @Test
    fun fromWire_defaultsToAuto() {
        assertEquals(AudioQuality.AUTO, AudioQuality.fromWire(null))
        assertEquals(AudioQuality.AUTO, AudioQuality.fromWire("unknown"))
        assertEquals(AudioQuality.STANDARD, AudioQuality.fromWire("standard"))
    }
}
