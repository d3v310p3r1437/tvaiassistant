package com.example.data.assistant

import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType

/**
 * A deliberately small on-device parser, used only when Gemini cannot be reached (no Firebase
 * setup, no internet). It handles volume, mute, "<app> нээ" and the sleep timer. It matches whole
 * words and returns null for anything it is not sure about, so an unclear command is never guessed
 * into the wrong action.
 */
object LocalCommandParser {

    private val volumeWords = setOf("дуу", "дууг", "дууны", "volume", "звук")
    private val muteWords = setOf("чимээгүй", "mute")
    private val unmuteWords = setOf("unmute")
    private val upStems = listOf("чангал", "нэм", "ихэсг", "өсг")
    private val downStems = listOf("намсга", "багас", "хас", "бууруул")

    /** Words that mean the user is talking about a song, not the TV's sound ("дуу" means both). */
    private val mediaWords = setOf("тавь", "тоглуул", "сонсго", "youtube", "юүтүб", "хай", "оны", "дуучин", "play")

    /** Longer sentences are left to Gemini; the offline path only handles short commands. */
    private const val MAX_WORDS = 6

    private val openWords = setOf("нээ", "нээгээрэй", "нээх", "асаа", "open", "launch", "start")
    private val sleepVerbs = listOf("унтраа", "хаа", "хаах", "унтр")

    private val briefPhrases = listOf("өглөөний товч", "өнөөдрийн товч", "товч мэдээ", "morning brief")

    fun parse(text: String): AssistantAction? {
        val words = tokenize(text)
        if (words.isEmpty() || words.size > MAX_WORDS) return null
        val joined = words.joinToString(" ")
        if (briefPhrases.any { joined.contains(it) }) return AssistantAction(AssistantActionType.SHOW_BRIEF, "Өглөөний товч")
        parseSleepTimer(words)?.let { return it }
        parseOpenApp(words)?.let { return it }
        if (words.any { it in mediaWords }) return null

        if (words.any { it in unmuteWords }) return unmute()
        if (words.any { it in muteWords } && words.none { it == "болгохгүй" }) return mute()

        val hasVolumeWord = words.any { it in volumeWords }
        val englishVolume = words.contains("volume")

        if (hasVolumeWord) {
            // "дууг хаа" / "дууг нээ" are only mute / unmute when they are the whole command.
            if (words.size <= 3 && words.any { it == "хаа" || it == "хаах" }) return mute()
            if (words.size <= 3 && words.any { it == "нээ" || it == "нээх" }) return unmute()

            val number = words.firstNotNullOfOrNull { it.removeSuffix("%").toIntOrNull() }
            if (number != null) {
                return if (number in 0..100) {
                    AssistantAction(AssistantActionType.SET_VOLUME, "Дуу $number%", numericValue = number)
                } else {
                    null
                }
            }
            val up = words.any { w -> upStems.any { w.startsWith(it) } } || (englishVolume && "up" in words)
            val down = words.any { w -> downStems.any { w.startsWith(it) } } || (englishVolume && "down" in words)
            if (up && !down) return step(AssistantTools.DIRECTION_UP)
            if (down && !up) return step(AssistantTools.DIRECTION_DOWN)
        }
        return null
    }

    /** "30 минутын дараа дууг хаа", "45 минутын дараа унтраа", "унтах цагийг цуцал". */
    private fun parseSleepTimer(words: List<String>): AssistantAction? {
        if (words.contains("унтах") && words.any { it.startsWith("цуцал") }) {
            return AssistantAction(AssistantActionType.SET_SLEEP_TIMER, "Унтах цаг", numericValue = 0)
        }
        val minuteIndex = words.indexOfFirst { it.startsWith("минут") }
        if (minuteIndex <= 0 || "дараа" !in words) return null
        if (words.none { w -> sleepVerbs.any { w.startsWith(it) } }) return null
        val minutes = words[minuteIndex - 1].toIntOrNull() ?: return null
        if (minutes !in 1..AssistantTools.MAX_SLEEP_MINUTES) return null
        return AssistantAction(AssistantActionType.SET_SLEEP_TIMER, "Унтах цаг", numericValue = minutes)
    }

    /** "YouTube нээ", "Netflix-ийг нээ", "open Spotify". The app name must come with the verb. */
    private fun parseOpenApp(words: List<String>): AssistantAction? {
        if (words.size > 4) return null
        val verbAt = words.indexOfFirst { it in openWords }
        if (verbAt < 0) return null
        val nameWords = if (words[verbAt] in setOf("open", "launch", "start")) words.drop(verbAt + 1) else words.take(verbAt)
        val name = nameWords
            .filterNot { it in setOf("апп", "аппыг", "програм", "програмыг", "ийг", "ыг", "г", "тв", "the", "app") }
            .joinToString(" ")
            .trim()
        if (name.isEmpty() || name in volumeWords || name == "дуу") return null
        return AssistantAction(AssistantActionType.OPEN_APP, "Апп нээх", parameter = name)
    }

    internal fun tokenize(text: String): List<String> =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}%]+"), " ")
            .trim()
            .split(' ')
            .filter { it.isNotBlank() }

    private fun mute() = AssistantAction(AssistantActionType.MUTE_VOLUME, "Чимээгүй болгох")
    private fun unmute() = AssistantAction(AssistantActionType.UNMUTE_VOLUME, "Дуу нээх")
    private fun step(direction: String) = AssistantAction(
        AssistantActionType.STEP_VOLUME,
        if (direction == AssistantTools.DIRECTION_UP) "Дуу чангалах" else "Дуу намсгах",
        parameter = direction
    )
}

/** Chooses between the fast and the deep model. The choice only affects which model answers. */
object ModelRouter {
    const val MODEL_FAST = "gemini-3.8-flash"
    const val MODEL_DEEP = "gemini-4-argon"

    private val deepMarkers = listOf(
        "тайлбарла", "яагаад", "харьцуул", "дэлгэрэнгүй", "зөвлөгөө", "санал болго", "дүгнэ",
        "explain", "why", "compare", "in detail", "recommend"
    )

    fun needsDeepThinking(prompt: String, forceDeep: Boolean): Boolean {
        if (forceDeep) return true
        val p = prompt.lowercase()
        return deepMarkers.any { p.contains(it) }
    }

    fun modelFor(deep: Boolean): String = if (deep) MODEL_DEEP else MODEL_FAST
}
