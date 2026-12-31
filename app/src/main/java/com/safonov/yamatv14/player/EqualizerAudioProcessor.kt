package com.safonov.yamatv14.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import com.safonov.yamatv14.data.settings.EQUALIZER_BAND_COUNT
import com.safonov.yamatv14.data.settings.EQUALIZER_BAND_FREQUENCIES_MILLIHZ
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

/**
 * Свой 10-полосный эквалайзер (P15-01) в аудиотракте ExoPlayer ([BaseAudioProcessor]):
 * на каждую полосу — биквад-«колокол» (RBJ peaking EQ) с центральной частотой полосы
 * [EQUALIZER_BAND_FREQUENCIES_MILLIHZ] и добротностью [Q]. В отличие от системного
 * NXP-эффекта общая громкость не занижается (преампа нет), на пиках у потолка — мягкий
 * лимитер; обрабатывается только PCM 16 бит нашего плеера, при выключенном эквалайзере
 * или нулевых уровнях — побайтовый passthrough.
 */
class EqualizerAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var gainsDb: FloatArray = FloatArray(EQUALIZER_BAND_COUNT)

    @Volatile
    private var coefficients: Array<Biquad> = Array(EQUALIZER_BAND_COUNT) { Biquad.IDENTITY }

    @Volatile
    private var sampleRateHz: Int = 0

    @Volatile
    private var channelCount: Int = 0

    /** Состояния фильтров: [полоса][канал * 2 + (0/1)] — трогает только аудиопоток. */
    private var filterState: Array<FloatArray> = emptyArray()

    /** Включает/выключает обработку; при выключении звук идёт без изменений. */
    fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
    }

    /** Уровни полос в дБ (длина [EQUALIZER_BAND_COUNT]); пересчитывает коэффициенты фильтров. */
    fun setBandGainsDb(gains: FloatArray) {
        val copy = FloatArray(EQUALIZER_BAND_COUNT)
        for (index in 0 until minOf(copy.size, gains.size)) copy[index] = gains[index]
        gainsDb = copy
        rebuildCoefficients()
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT ||
            inputAudioFormat.channelCount <= 0 ||
            inputAudioFormat.sampleRate <= 0
        ) {
            // Не наш формат — процессор неактивен, DefaultAudioSink его пропускает.
            sampleRateHz = 0
            channelCount = 0
            filterState = emptyArray()
            return AudioFormat.NOT_SET
        }
        sampleRateHz = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        filterState = emptyArray()
        rebuildCoefficients()
        return inputAudioFormat
    }

    override fun onFlush() {
        clearFilterState()
    }

    override fun onReset() {
        clearFilterState()
    }

    private fun clearFilterState() {
        for (state in filterState) state.fill(0f)
    }

    private fun rebuildCoefficients() {
        val sampleRate = sampleRateHz
        if (sampleRate <= 0) return
        val gains = gainsDb
        coefficients = Array(EQUALIZER_BAND_COUNT) { index ->
            val gainDb = gains.getOrElse(index) { 0f }
            if (abs(gainDb) < MIN_GAIN_DB) {
                Biquad.IDENTITY
            } else {
                peakingBiquad(
                    centerHz = EQUALIZER_BAND_FREQUENCIES_MILLIHZ[index] / 1000.0,
                    q = Q,
                    gainDb = gainDb.toDouble(),
                    sampleRateHz = sampleRate
                )
            }
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val channels = channelCount
        val frameSize = channels * 2
        val cfg = coefficients
        val process = enabled && channels > 0 && frameSize > 0 && gainsDb.any { abs(it) >= MIN_GAIN_DB }
        val output = replaceOutputBuffer(inputBuffer.remaining())
        if (!process) {
            output.put(inputBuffer)
            output.flip()
            inputBuffer.position(inputBuffer.limit())
            return
        }
        if (filterState.size != EQUALIZER_BAND_COUNT) {
            filterState = Array(EQUALIZER_BAND_COUNT) { FloatArray(channels * 2) }
        }
        val states = filterState
        val start = inputBuffer.position()
        val limit = inputBuffer.limit()
        var pos = start
        while (pos + frameSize <= limit) {
            for (channel in 0 until channels) {
                var sample = inputBuffer.getShort(pos + channel * 2) / 32768f
                val stateOffset = channel * 2
                for (band in 0 until EQUALIZER_BAND_COUNT) {
                    val filter = cfg[band]
                    val state = states[band]
                    val filtered = filter.b0 * sample + state[stateOffset]
                    state[stateOffset] = filter.b1 * sample - filter.a1 * filtered + state[stateOffset + 1]
                    state[stateOffset + 1] = filter.b2 * sample - filter.a2 * filtered
                    sample = filtered
                }
                val limited = softLimit(sample)
                output.putShort((limited * 32768f).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            pos += frameSize
        }
        if (pos < limit) {
            val tail = inputBuffer.duplicate()
            tail.position(pos)
            output.put(tail)
        }
        inputBuffer.position(limit)
        output.flip()
    }

    /** Мягкий лимитер: до [LIMIT_THRESHOLD] полной шкалы — линейно, выше — плавно к 1,0. */
    private fun softLimit(sample: Float): Float {
        val magnitude = abs(sample)
        if (magnitude <= LIMIT_THRESHOLD) return sample
        val compressed = LIMIT_THRESHOLD +
            (1f - LIMIT_THRESHOLD) * tanh((magnitude - LIMIT_THRESHOLD) / (1f - LIMIT_THRESHOLD))
        return if (sample < 0f) -compressed else compressed
    }

    private fun peakingBiquad(centerHz: Double, q: Double, gainDb: Double, sampleRateHz: Int): Biquad {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * centerHz / sampleRateHz
        val alpha = sin(w0) / (2.0 * q)
        val cosW0 = cos(w0)
        val b0 = 1.0 + alpha * a
        val b1 = -2.0 * cosW0
        val b2 = 1.0 - alpha * a
        val a0 = 1.0 + alpha / a
        val a1 = -2.0 * cosW0
        val a2 = 1.0 - alpha / a
        return Biquad(
            b0 = (b0 / a0).toFloat(),
            b1 = (b1 / a0).toFloat(),
            b2 = (b2 / a0).toFloat(),
            a1 = (a1 / a0).toFloat(),
            a2 = (a2 / a0).toFloat()
        )
    }

    private class Biquad(
        val b0: Float,
        val b1: Float,
        val b2: Float,
        val a1: Float,
        val a2: Float
    ) {
        companion object {
            val IDENTITY = Biquad(1f, 0f, 0f, 0f, 0f)
        }
    }

    companion object {
        /** Добротность полос-«колоколов» (примерно октава на полосу для 10-полосного эквалайзера). */
        internal const val Q: Double = 1.41

        /** Порог мягкого лимитера: до 0,9 полной шкалы (−0,9 дБFS) — линейно. */
        internal const val LIMIT_THRESHOLD: Float = 0.9f

        private const val MIN_GAIN_DB: Float = 0.01f
    }
}
