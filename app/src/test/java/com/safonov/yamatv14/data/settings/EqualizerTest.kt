package com.safonov.yamatv14.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerTest {

    @Test
    fun customLevels_useSavedWhenCountMatchesElseZeros() {
        assertEquals(listOf(300, -200, 0), equalizerCustomLevels(listOf(300, -200, 0), 3))
        assertEquals(listOf(0, 0, 0, 0, 0), equalizerCustomLevels(listOf(300), 5))
        assertEquals(listOf(0, 0), equalizerCustomLevels(emptyList(), 2))
    }

    @Test
    fun customLevels_clampOutOfRange() {
        assertEquals(listOf(1500, -1500), equalizerCustomLevels(listOf(5000, -9000), 2))
    }

    @Test
    fun shiftBandLevel_stepsByStepAndClamps() {
        assertEquals(100, shiftBandLevel(0, 1))
        assertEquals(-100, shiftBandLevel(0, -1))
        assertEquals(1500, shiftBandLevel(1400, 1))
        assertEquals(1500, shiftBandLevel(1500, 1))
        assertEquals(-1500, shiftBandLevel(-1400, -1))
        assertEquals(-1500, shiftBandLevel(-1500, -1))
        assertEquals(0, shiftBandLevel(500, -5))
    }

    @Test
    fun presetShift_clampsAcrossPresetsAndCustom() {
        // 3 пресета устройства (0,1,2) + «Свой» (-1)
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
    fun levelLabels_useSignedDecibels() {
        assertEquals("0 дБ", levelDbLabel(0))
        assertEquals("+3 дБ", levelDbLabel(3000))
        assertEquals("−2 дБ", levelDbLabel(-2000))
        assertEquals("+0,5 дБ", levelDbLabel(500))
        assertEquals("−1,5 дБ", levelDbLabel(-1500))
    }
}
