package com.safonov.yamatv14.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EqualizerTest {

    @Test
    fun customLevels_useSavedWhenCountMatchesElseZeros() {
        assertEquals(listOf(300, -200, 0), equalizerCustomLevels(listOf(300, -200, 0), 3))
        assertEquals(
            List(EQUALIZER_BAND_COUNT) { 0 },
            equalizerCustomLevels(listOf(300, -200, 0, 0, 0), EQUALIZER_BAND_COUNT)
        )
        assertEquals(List(EQUALIZER_BAND_COUNT) { 0 }, equalizerCustomLevels(emptyList(), EQUALIZER_BAND_COUNT))
    }

    @Test
    fun customLevels_clampOutOfRange() {
        assertEquals(listOf(1500, -1500), equalizerCustomLevels(listOf(5000, -9000), 2))
    }

    @Test
    fun shiftBandLevel_stepsByTenthOfDecibelAndClamps() {
        assertEquals(10, shiftBandLevel(0, 1))
        assertEquals(-10, shiftBandLevel(0, -1))
        assertEquals(1500, shiftBandLevel(1490, 1))
        assertEquals(1500, shiftBandLevel(1500, 1))
        assertEquals(-1500, shiftBandLevel(-1490, -1))
        assertEquals(-1500, shiftBandLevel(-1500, -1))
        assertEquals(0, shiftBandLevel(50, -5))
    }

    @Test
    fun presetShift_clampsAcrossPresetsAndCustom() {
        // 3 пресета (0,1,2) + «Свой» (-1)
        assertEquals(0, shiftEqualizerPreset(0, -1, 3))
        assertEquals(1, shiftEqualizerPreset(0, 1, 3))
        assertEquals(EqualizerSettings.PRESET_CUSTOM, shiftEqualizerPreset(2, 1, 3))
        assertEquals(2, shiftEqualizerPreset(EqualizerSettings.PRESET_CUSTOM, -1, 3))
        assertEquals(EqualizerSettings.PRESET_CUSTOM, shiftEqualizerPreset(EqualizerSettings.PRESET_CUSTOM, 1, 3))
    }

    @Test
    fun nextPreset_cyclesThroughPresetsAndCustom() {
        assertEquals(1, nextEqualizerPreset(0, 3))
        assertEquals(2, nextEqualizerPreset(1, 3))
        assertEquals(EqualizerSettings.PRESET_CUSTOM, nextEqualizerPreset(2, 3))
        assertEquals(0, nextEqualizerPreset(EqualizerSettings.PRESET_CUSTOM, 3))
        assertEquals(EqualizerSettings.PRESET_CUSTOM, nextEqualizerPreset(0, 0))
    }

    @Test
    fun frequencyLabels_useHzAndKHz() {
        assertEquals("60 Гц", bandFrequencyLabel(60_000))
        assertEquals("230 Гц", bandFrequencyLabel(230_000))
        assertEquals("910 Гц", bandFrequencyLabel(910_000))
        assertEquals("1 кГц", bandFrequencyLabel(1_000_000))
        assertEquals("3,6 кГц", bandFrequencyLabel(3_600_000))
        assertEquals("14 кГц", bandFrequencyLabel(14_000_000))
    }

    @Test
    fun tenBandFrequencies_haveIsoLabels() {
        assertEquals(EQUALIZER_BAND_COUNT, EQUALIZER_BAND_FREQUENCIES_MILLIHZ.size)
        assertEquals("31,5 Гц", bandFrequencyLabel(EQUALIZER_BAND_FREQUENCIES_MILLIHZ[0]))
        assertEquals("63 Гц", bandFrequencyLabel(EQUALIZER_BAND_FREQUENCIES_MILLIHZ[1]))
        assertEquals("125 Гц", bandFrequencyLabel(EQUALIZER_BAND_FREQUENCIES_MILLIHZ[2]))
        assertEquals("1 кГц", bandFrequencyLabel(EQUALIZER_BAND_FREQUENCIES_MILLIHZ[5]))
        assertEquals("16 кГц", bandFrequencyLabel(EQUALIZER_BAND_FREQUENCIES_MILLIHZ[9]))
    }

    @Test
    fun levelLabels_useSignedDecibels() {
        assertEquals("0 дБ", levelDbLabel(0))
        assertEquals("+0,1 дБ", levelDbLabel(10))
        assertEquals("−0,1 дБ", levelDbLabel(-10))
        assertEquals("+4 дБ", levelDbLabel(400))
        assertEquals("−2 дБ", levelDbLabel(-200))
        assertEquals("+0,5 дБ", levelDbLabel(50))
        assertEquals("−1,5 дБ", levelDbLabel(-150))
        assertEquals("+15 дБ", levelDbLabel(1500))
        assertEquals("+3,9 дБ", levelDbLabel(389))
    }

    @Test
    fun presets_tenNamedPresetsWithTenBands() {
        assertEquals(10, EqualizerPresets.names.size)
        assertEquals(10, EqualizerPresets.levelsMillibel.size)
        EqualizerPresets.levelsMillibel.forEach { levels ->
            assertEquals(EQUALIZER_BAND_COUNT, levels.size)
            levels.forEach { level ->
                assertTrue(level in -EQUALIZER_MAX_MILLIBEL..EQUALIZER_MAX_MILLIBEL)
            }
        }
        assertEquals("Хэви-метал", EqualizerPresets.names[5])
        assertNull(EqualizerPresets.levelsFor(EqualizerSettings.PRESET_CUSTOM))
        assertNull(EqualizerPresets.levelsFor(10))
    }

    @Test
    fun flatPreset_isZeroOnAllBands() {
        assertEquals(List(EQUALIZER_BAND_COUNT) { 0 }, EqualizerPresets.levelsFor(3))
    }

    @Test
    fun heavyMetalPreset_expandedFromFiveBandCurve() {
        assertEquals(
            listOf(400, 389, 236, 149, 552, 859, 556, 277, 124, 0),
            EqualizerPresets.levelsFor(5)
        )
    }
}
