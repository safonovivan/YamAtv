package com.safonov.yamatv14.player

import android.content.Context
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

/** Аудио-кэш: параметры, каталог и подсчёт занятого места (SimpleCache в cacheDir/audio). */
object AudioCache {
    const val MAX_BYTES = 512L * 1024L * 1024L
    private const val DIR_NAME = "audio"

    /** Лимит кэша в байтах по значению настройки в мегабайтах (512 → 0,5 ГБ … 2048 → 2 ГБ). */
    fun limitBytes(limitMb: Int): Long = limitMb.toLong() * 1024L * 1024L

    fun directory(context: Context): File =
        File(context.applicationContext.cacheDir, DIR_NAME)

    fun sizeBytes(context: Context): Long = directorySize(directory(context))

    /** Суммарный размер файлов каталога кэша (включая индекс); 0, если каталога нет. */
    internal fun directorySize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /** Человекочитаемый размер: «0 МБ», «1,5 МБ», «512 МБ». */
    internal fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 МБ"
        val mb = bytes / (1024.0 * 1024.0)
        if (mb < 0.1) return "0 МБ"
        return if (mb < 10.0) {
            String.format(Locale.ROOT, "%.1f МБ", mb).replace('.', ',')
        } else {
            "${mb.roundToInt()} МБ"
        }
    }
}
