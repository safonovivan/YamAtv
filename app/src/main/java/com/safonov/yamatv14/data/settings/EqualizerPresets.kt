package com.safonov.yamatv14.data.settings

import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Пресеты эквалайзера (P15-01): те же 10 названий, что были у системного NXP-эффекта, с
 * «мягкими» 5-полосными кривыми LVM (AOSP EffectBundle, EQNB_5BandSoftPresets: 60, 230, 910,
 * 3600, 14000 Гц), растянутыми линейно по логарифму частоты на 10 полос
 * [EQUALIZER_BAND_FREQUENCIES_MILLIHZ]. Уровни — в миллибеллах (100 мБ = 1 дБ).
 */
object EqualizerPresets {
    val names: List<String> = listOf(
        "Обычный", "Классика", "Танцы", "Плоский", "Фолк",
        "Хэви-метал", "Хип-хоп", "Джаз", "Поп", "Рок"
    )

    private val ANCHOR_FREQUENCIES_HZ = doubleArrayOf(60.0, 230.0, 910.0, 3600.0, 14000.0)

    /** Опорные 5-полосные уровни в дБ (Soft-пресеты LVM из AOSP EffectBundle). */
    private val ANCHOR_LEVELS_DB: List<IntArray> = listOf(
        intArrayOf(3, 0, 0, 0, 3),      // Обычный
        intArrayOf(5, 3, -2, 4, 4),     // Классика
        intArrayOf(6, 0, 2, 4, 1),      // Танцы
        intArrayOf(0, 0, 0, 0, 0),      // Плоский
        intArrayOf(3, 0, 0, 2, -1),     // Фолк
        intArrayOf(4, 1, 9, 3, 0),      // Хэви-метал
        intArrayOf(5, 3, 0, 1, 3),      // Хип-хоп
        intArrayOf(4, 2, -2, 2, 5),     // Джаз
        intArrayOf(-1, 2, 5, 1, -2),    // Поп
        intArrayOf(5, 3, -1, 3, 5)      // Рок
    )

    /** Уровни каждого пресета (миллибеллы) по числу полос [EQUALIZER_BAND_COUNT]. */
    val levelsMillibel: List<List<Int>> = ANCHOR_LEVELS_DB.map { anchors ->
        expandToTenBands(anchors).map { db -> (db * 100.0).roundToInt() }
    }

    /** Уровни пресета по индексу или null, если индекс вне списка (ручной режим). */
    fun levelsFor(preset: Int): List<Int>? = levelsMillibel.getOrNull(preset)

    /** Линейная интерполяция 5 опорных уровней (дБ) в логарифме частоты на 10 полос. */
    internal fun expandToTenBands(anchorLevelsDb: IntArray): DoubleArray {
        val anchorLog = DoubleArray(ANCHOR_FREQUENCIES_HZ.size) { log10(ANCHOR_FREQUENCIES_HZ[it]) }
        return DoubleArray(EQUALIZER_BAND_FREQUENCIES_MILLIHZ.size) { index ->
            val fLog = log10(EQUALIZER_BAND_FREQUENCIES_MILLIHZ[index] / 1000.0)
            when {
                fLog <= anchorLog.first() -> anchorLevelsDb.first().toDouble()
                fLog >= anchorLog.last() -> anchorLevelsDb.last().toDouble()
                else -> {
                    var segment = 0
                    while (segment < anchorLog.size - 2 && fLog > anchorLog[segment + 1]) segment++
                    val t = (fLog - anchorLog[segment]) / (anchorLog[segment + 1] - anchorLog[segment])
                    anchorLevelsDb[segment] + t * (anchorLevelsDb[segment + 1] - anchorLevelsDb[segment])
                }
            }
        }
    }
}
