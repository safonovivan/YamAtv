package com.safonov.yamatv14.data.rotor

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.random.Random

/** Тема ротора: человекочитаемое название и seeds для rotor-сессии («Моя волна»). */
data class RotorTheme(val title: String, val seeds: String)

/**
 * Разбирает каталог комбо-волн (CSV из референса wavepicker: «Название;Station ID;Ссылка;Тип»).
 * Строка заголовка и строки без названия/seeds пропускаются; дубли по seeds отбрасываются.
 */
internal fun parseRotorCatalog(lines: Sequence<String>): List<RotorTheme> {
    val result = ArrayList<RotorTheme>()
    val seenSeeds = HashSet<String>()
    lines.forEachIndexed { index, raw ->
        val line = raw.trim()
        if (line.isEmpty()) return@forEachIndexed
        val parts = line.split(';')
        if (parts.size < 2) return@forEachIndexed
        val title = parts[0].trim().trim('"')
        val seeds = parts[1].trim().trim('"')
        if (index == 0 && (title.contains("Название", ignoreCase = true) || seeds.contains("Station", ignoreCase = true))) {
            return@forEachIndexed
        }
        if (title.isEmpty() || seeds.isEmpty()) return@forEachIndexed
        if (seenSeeds.add(seeds)) result += RotorTheme(title, seeds)
    }
    return result
}

/** Строка seeds из каталога («genre:animated,tempo:fast-run») → список seeds для API. */
internal fun parseRotorSeeds(seeds: String): List<String> =
    seeds.split(',').map { it.trim() }.filter { it.isNotEmpty() }

/**
 * Случайные темы для списка ротора: [count] различных тем, без исключённых seeds
 * (закреплённая тема) и без повторов среди выбранных.
 */
internal fun pickRandomRotorThemes(
    catalog: List<RotorTheme>,
    count: Int,
    excludeSeeds: Set<String> = emptySet(),
    random: Random = Random.Default
): List<RotorTheme> {
    if (count <= 0 || catalog.isEmpty()) return emptyList()
    val pool = catalog.filter { it.seeds !in excludeSeeds }
    if (pool.isEmpty()) return emptyList()
    val result = ArrayList<RotorTheme>(minOf(count, pool.size))
    val usedSeeds = HashSet<String>()
    // Перемешиваем копию индексов и берём первые подходящие без повторов.
    val indices = pool.indices.shuffled(random)
    for (index in indices) {
        if (result.size >= count) break
        val theme = pool[index]
        if (usedSeeds.add(theme.seeds)) result += theme
    }
    return result
}

/**
 * Каталог тем ротора из assets `rotor_combos.csv` (загружается один раз в IO-потоке).
 */
class RotorCatalog(
    context: Context,
    private val assetName: String = "rotor_combos.csv"
) {
    private val appContext = context.applicationContext
    private var cached: List<RotorTheme>? = null

    suspend fun themes(): List<RotorTheme> = withContext(Dispatchers.IO) {
        cached ?: runCatching {
            appContext.assets.open(assetName).bufferedReader(Charsets.UTF_8).useLines { lines ->
                parseRotorCatalog(lines)
            }
        }.getOrDefault(emptyList()).also { cached = it }
    }
}
