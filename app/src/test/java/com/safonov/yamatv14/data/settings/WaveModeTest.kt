package com.safonov.yamatv14.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class WaveModeTest {

    @Test
    fun fromWire_parsesAndDefaultsToClassic() {
        assertEquals(WaveMode.CLASSIC, WaveMode.fromWire("classic"))
        assertEquals(WaveMode.ROTOR, WaveMode.fromWire("rotor"))
        assertEquals(WaveMode.CLASSIC, WaveMode.fromWire(null))
        assertEquals(WaveMode.CLASSIC, WaveMode.fromWire("unknown"))
    }

    @Test
    fun nextWaveMode_cyclesClassicToRotorAndBack() {
        assertEquals(WaveMode.ROTOR, nextWaveMode(WaveMode.CLASSIC))
        assertEquals(WaveMode.CLASSIC, nextWaveMode(WaveMode.ROTOR))
    }

    @Test
    fun shiftWaveMode_stepsWithinRange() {
        assertEquals(WaveMode.CLASSIC, shiftWaveMode(WaveMode.CLASSIC, -1))
        assertEquals(WaveMode.ROTOR, shiftWaveMode(WaveMode.CLASSIC, 1))
        assertEquals(WaveMode.CLASSIC, shiftWaveMode(WaveMode.ROTOR, -1))
        assertEquals(WaveMode.ROTOR, shiftWaveMode(WaveMode.ROTOR, 1))
    }
}
