package com.safonov.yamatv14.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import com.safonov.yamatv14.data.settings.EQUALIZER_BAND_COUNT
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class EqualizerAudioProcessorTest {

    private val format = AudioProcessor.AudioFormat(44100, 2, C.ENCODING_PCM_16BIT)

    private fun newProcessor(gainsDb: FloatArray, enabled: Boolean = true): EqualizerAudioProcessor {
        val processor = EqualizerAudioProcessor()
        assertEquals(format, processor.configure(format))
        processor.flush()
        processor.setBandGainsDb(gainsDb)
        processor.setEnabled(enabled)
        return processor
    }

    private fun process(processor: EqualizerAudioProcessor, input: ShortArray): ShortArray {
        val buffer = ByteBuffer.allocateDirect(input.size * 2).order(ByteOrder.nativeOrder())
        for (sample in input) buffer.putShort(sample)
        buffer.flip()
        processor.queueInput(buffer)
        val output = processor.output
        val result = ShortArray(input.size)
        var index = 0
        while (output.hasRemaining() && index < result.size) result[index++] = output.short
        assertEquals(input.size, index)
        return result
    }

    private fun sine(frequencyHz: Double, amplitude: Double, frames: Int, sampleRate: Int = 44100): ShortArray {
        val out = ShortArray(frames * 2)
        for (frame in 0 until frames) {
            val value = (sin(2.0 * PI * frequencyHz * frame / sampleRate) * amplitude).roundToInt().toShort()
            out[frame * 2] = value
            out[frame * 2 + 1] = value
        }
        return out
    }

    private fun rms(samples: ShortArray, fromFrame: Int, toFrame: Int): Double {
        var sum = 0.0
        var count = 0
        for (frame in fromFrame until toFrame) {
            for (channel in 0 until 2) {
                val value = samples[frame * 2 + channel].toDouble()
                sum += value * value
                count++
            }
        }
        return sqrt(sum / count)
    }

    @Test
    fun disabled_isBitExactPassthrough() {
        val gains = FloatArray(EQUALIZER_BAND_COUNT) { 9f }
        val processor = newProcessor(gains, enabled = false)
        val input = sine(1000.0, 9000.0, 4096)
        assertArrayEquals(input, process(processor, input))
    }

    @Test
    fun enabledWithZeroGains_isBitExactPassthrough() {
        val processor = newProcessor(FloatArray(EQUALIZER_BAND_COUNT), enabled = true)
        val input = sine(440.0, 9000.0, 4096)
        assertArrayEquals(input, process(processor, input))
    }

    @Test
    fun boostAtOneKilohertz_liftsThatBand() {
        val gains = FloatArray(EQUALIZER_BAND_COUNT)
        gains[5] = 6f // 1 кГц
        val processor = newProcessor(gains)
        val frames = 44100
        val input = sine(1000.0, 3000.0, frames)
        val output = process(processor, input)
        val ratio = rms(output, frames - 8820, frames) / rms(input, frames - 8820, frames)
        assertEquals(1.995, ratio, 0.08) // +6 дБ = ×1,995
    }

    @Test
    fun boostAtOneKilohertz_doesNotLowerOtherBands() {
        val gains = FloatArray(EQUALIZER_BAND_COUNT)
        gains[5] = 9f // 1 кГц +9 дБ
        val processor = newProcessor(gains)
        val frames = 44100
        val input = sine(100.0, 3000.0, frames)
        val output = process(processor, input)
        val ratio = rms(output, frames - 8820, frames) / rms(input, frames - 8820, frames)
        assertEquals(1.0, ratio, 0.03) // 100 Гц не затронуты, преампа-просадки нет
    }

    @Test
    fun cutAtOneKilohertz_lowersThatBand() {
        val gains = FloatArray(EQUALIZER_BAND_COUNT)
        gains[5] = -6f
        val processor = newProcessor(gains)
        val frames = 44100
        val input = sine(1000.0, 6000.0, frames)
        val output = process(processor, input)
        val ratio = rms(output, frames - 8820, frames) / rms(input, frames - 8820, frames)
        assertEquals(0.501, ratio, 0.04) // −6 дБ ≈ ×0,501
    }

    @Test
    fun softLimiter_keepsBoostedPeaksInsidePcmRange() {
        val gains = FloatArray(EQUALIZER_BAND_COUNT)
        gains[5] = 15f // 1 кГц +15 дБ — без лимитера было бы ≈ ×5,6
        val processor = newProcessor(gains)
        val frames = 44100
        val input = sine(1000.0, 20000.0, frames)
        val output = process(processor, input)
        val maxSample = output.maxOf { it.toInt() }
        val minSample = output.minOf { it.toInt() }
        assertTrue("max=$maxSample min=$minSample", maxSample in 32000..32767)
        assertTrue("max=$maxSample min=$minSample", minSample in -32768..-32000)
        val ratio = rms(output, frames - 8820, frames) / rms(input, frames - 8820, frames)
        assertTrue("ratio=$ratio", ratio > 1.5) // громкость не просажена, пики ограничены
    }
}
