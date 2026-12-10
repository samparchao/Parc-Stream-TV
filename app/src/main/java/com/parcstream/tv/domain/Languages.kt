package com.parcstream.tv.domain

/** Languages the user can prefer, and how to spot them in a stream's description. */
object Languages {
    data class Lang(val iso3: String, val name: String, val flag: String, val words: List<String>)

    val all = listOf(
        Lang("eng", "English", "🇬🇧", listOf("english", "eng")),
        Lang("fra", "French", "🇫🇷", listOf("french", "français", "francais", "vff", "vfq", "vostfr", "truefrench", "fra", "fre")),
        Lang("spa", "Spanish", "🇪🇸", listOf("spanish", "español", "espanol", "castellano", "latino", "spa")),
        Lang("deu", "German", "🇩🇪", listOf("german", "deutsch", "ger", "deu")),
        Lang("ita", "Italian", "🇮🇹", listOf("italian", "italiano", "ita")),
        Lang("por", "Portuguese", "🇵🇹", listOf("portuguese", "português", "portugues", "dublado", "por")),
        Lang("rus", "Russian", "🇷🇺", listOf("russian", "rus")),
        Lang("hin", "Hindi", "🇮🇳", listOf("hindi", "hin")),
        Lang("jpn", "Japanese", "🇯🇵", listOf("japanese", "jpn")),
        Lang("kor", "Korean", "🇰🇷", listOf("korean", "kor")),
        Lang("nld", "Dutch", "🇳🇱", listOf("dutch", "nederlands", "nld")),
        Lang("pol", "Polish", "🇵🇱", listOf("polish", "polski", "pol")),
        Lang("tur", "Turkish", "🇹🇷", listOf("turkish", "tur")),
    )

    /** A track is in [iso3] if it says so, or says nothing but is labelled with the language's name ("English"). */
    fun trackIs(language: String?, label: String, iso3: String): Boolean =
        language == iso3 || (language == null && label.startsWith(name(iso3), ignoreCase = true))

    fun name(iso3: String?) = all.firstOrNull { it.iso3 == iso3 }?.name ?: "Off"

    /** The next language in the list, for the Settings row. */
    fun next(iso3: String?) = all[(all.indexOfFirst { it.iso3 == iso3 } + 1).mod(all.size)].iso3

    private val MULTI = Regex("""\bmulti(?:[ .\-_]?(?:audio|lang\w*))?\b|\bdual[ .\-_]?audio\b""", RegexOption.IGNORE_CASE)

    /** Languages a stream's text claims, by flag emoji or whole-word names. Empty = it says nothing. */
    fun detect(text: String): Set<String> {
        val found = mutableSetOf<String>()
        val lower = text.lowercase()
        all.forEach { lang ->
            if (lang.flag in text || lang.words.any { Regex("""(?<![a-z])${Regex.escape(it)}(?![a-z])""").containsMatchIn(lower) && it.length > 3 }) found += lang.iso3
        }
        if (MULTI.containsMatchIn(text)) found += "multi"
        return found
    }

    /** 0 = it is, or may be, in this language; 1 = it says it is only in others. */
    fun mismatch(text: String, preferred: String?): Int {
        if (preferred == null) return 0
        val langs = detect(text)
        return if (langs.isEmpty() || "multi" in langs || preferred in langs) 0 else 1
    }
}
