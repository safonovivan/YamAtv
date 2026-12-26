package com.safonov.yamatv14.data.model

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long = 0L,
    val coverUri: String? = null
)

data class Playlist(
    val ownerUid: Long,
    val kind: Int,
    val title: String,
    val trackCount: Int = 0,
    val coverUri: String? = null
)

data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val year: Int? = null,
    val trackCount: Int = 0,
    val coverUri: String? = null
)

data class Genre(val id: String, val title: String)

data class GenreGroup(val title: String, val genres: List<Genre>)

enum class WaveDiversity(val wire: String, val label: String) {
    FAVORITE("favorite", "Любимое"),
    DISCOVER("discover", "Незнакомое"),
    POPULAR("popular", "Популярное"),
    ANY("default", "Любое")
}

enum class WaveMood(val wire: String, val label: String) {
    ACTIVE("active", "Бодрое"),
    FUN("fun", "Весёлое"),
    CALM("calm", "Спокойное"),
    SAD("sad", "Грустное"),
    ANY("all", "Любое")
}

enum class WaveLanguage(val wire: String, val label: String) {
    RUSSIAN("russian", "Русский"),
    FOREIGN("not-russian", "Иностранный"),
    ANY("any", "Любой")
}

data class WaveTuning(
    val diversity: WaveDiversity = WaveDiversity.ANY,
    val mood: WaveMood = WaveMood.ANY,
    val language: WaveLanguage = WaveLanguage.ANY
) {
    val summary: String?
        get() {
            val parts = buildList {
                if (diversity != WaveDiversity.ANY) add(diversity.label)
                if (mood != WaveMood.ANY) add(mood.label)
                if (language != WaveLanguage.ANY) add(language.label)
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        }

    companion object {
        fun fromWire(diversity: String?, mood: String?, language: String?): WaveTuning =
            WaveTuning(
                diversity = WaveDiversity.entries.firstOrNull { it.wire == diversity } ?: WaveDiversity.ANY,
                mood = WaveMood.entries.firstOrNull { it.wire == mood } ?: WaveMood.ANY,
                language = WaveLanguage.entries.firstOrNull { it.wire == language } ?: WaveLanguage.ANY
            )
    }
}
