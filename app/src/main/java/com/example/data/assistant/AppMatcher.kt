package com.example.data.assistant

/** An installed app that can be launched. */
data class InstalledApp(val label: String, val packageName: String)

sealed interface AppMatch {
    data class Found(val app: InstalledApp) : AppMatch
    data class Ambiguous(val candidates: List<InstalledApp>) : AppMatch
    data object NotFound : AppMatch
}

/**
 * Finds the installed app the user named. Exact names win over partial ones, and when two apps fit
 * equally well the caller gets [AppMatch.Ambiguous] so it can ask which one was meant.
 */
object AppMatcher {

    /** Spoken Mongolian forms of common app names. */
    private val aliases = mapOf(
        "юүтүб" to "youtube", "ютуб" to "youtube", "ютүб" to "youtube",
        "нетфликс" to "netflix", "нэтфликс" to "netflix",
        "спотифай" to "spotify",
        "хром" to "chrome", "хөтөч" to "chrome",
        "тохиргоо" to "settings",
        "фэйсбүүк" to "facebook", "фейсбүүк" to "facebook",
        "дисней" to "disney",
        "прайм" to "prime video",
        "воо" to "voo", "вү" to "voo",
        "лүүк" to "look tv", "лук" to "look tv"
    )

    private val fillerWords = setOf("апп", "аппыг", "аппликейшн", "аппликейшныг", "програм", "програмыг", "app", "the")

    fun normalize(name: String): String {
        val words = name.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}+]+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotBlank() && it !in fillerWords }
        val joined = words.joinToString(" ")
        return aliases[joined] ?: words.joinToString(" ") { aliases[it] ?: it }
    }

    fun match(query: String, apps: List<InstalledApp>): AppMatch {
        val q = normalize(query)
        if (q.isBlank()) return AppMatch.NotFound

        val scored = apps.mapNotNull { app ->
            val label = normalize(app.label)
            val score = when {
                label.isBlank() -> 0
                label == q -> 100
                label.startsWith("$q ") || q.startsWith("$label ") -> 80
                q.length >= 3 && label.split(' ').contains(q) -> 70
                q.length >= 4 && label.contains(q) -> 50
                label.length >= 4 && q.contains(label) -> 40
                else -> 0
            }
            if (score > 0) app to score else null
        }
        if (scored.isEmpty()) return AppMatch.NotFound

        val best = scored.maxOf { it.second }
        val top = scored.filter { it.second == best }.map { it.first }.distinctBy { it.packageName }
        return if (top.size == 1) AppMatch.Found(top.first()) else AppMatch.Ambiguous(top.take(3))
    }
}
