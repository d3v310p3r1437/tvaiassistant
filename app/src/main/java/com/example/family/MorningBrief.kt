package com.example.family

import com.example.data.api.AirQuality
import com.example.data.api.AirQualityService
import com.example.data.api.WeatherService
import com.example.data.model.WeatherInfo
import java.util.Calendar
import java.util.TimeZone

data class BriefInput(
    val profile: ProfileType,
    val nowMs: Long,
    val weather: WeatherInfo?,
    val air: AirQuality?,
    val reminders: List<Reminder>,
    /** Minutes of TV left today for the child profile, or null when there is no limit. */
    val childMinutesLeft: Int?,
    val timeZone: TimeZone = TimeZone.getDefault()
)

/**
 * The spoken morning brief: date, weather, air quality, today's reminders. It is cut to fit in
 * [MAX_SECONDS] when read aloud; the least important parts go first. Mongolian news is not in it
 * yet: no source whose terms allow reading it out has been chosen (README).
 */
object MorningBrief {
    const val MAX_SECONDS = 60
    /** Target with some room, since the estimate is rough. */
    private const val TARGET_SECONDS = 50

    private val weekdays = listOf("Ням", "Даваа", "Мягмар", "Лхагва", "Пүрэв", "Баасан", "Бямба")

    /** Rough speaking speed of the TV voice in words per second at a given TTS rate. */
    fun wordsPerSecond(rate: Float): Double = 2.2 * rate / 0.95

    /** Spoken length estimate: each number counts twice, since "27" is read as two words. */
    fun estimateSeconds(text: String, wordsPerSecond: Double): Double {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        val numbers = Regex("\\d+").findAll(text).count()
        return (words.size + numbers) / wordsPerSecond
    }

    fun compose(input: BriefInput, wordsPerSecond: Double): String {
        val cal = Calendar.getInstance(input.timeZone).apply { timeInMillis = input.nowMs }
        val hour = cal.get(Calendar.HOUR_OF_DAY)
        val greeting = when (hour) {
            in 4..11 -> "Өглөөний мэнд!"
            in 12..17 -> "Өдрийн мэнд!"
            else -> "Оройн мэнд!"
        }
        val date = "Өнөөдөр ${cal.get(Calendar.MONTH) + 1} сарын ${cal.get(Calendar.DAY_OF_MONTH)}, " +
            "${weekdays[cal.get(Calendar.DAY_OF_WEEK) - 1]} гараг."

        // Most important first; parts are dropped from the end until it fits.
        val parts = mutableListOf("$greeting $date")
        parts += input.weather?.let { WeatherService.spokenSummary(it) } ?: "Цаг агаарын мэдээ одоо авч чадсангүй."
        input.air?.let { parts += AirQualityService.spokenSummary(it) }
        if (input.profile == ProfileType.CHILD && input.childMinutesLeft != null) {
            parts += "Өнөөдөр ТВ үзэх ${input.childMinutesLeft} минут үлдсэн."
        }
        val reminders = input.reminders.sortedBy { it.atMillis }
        if (reminders.isEmpty()) {
            parts += "Өнөөдөр сануулга алга."
        } else {
            reminders.take(3).forEach { parts += "${it.timeText}-д: ${it.text}." }
            if (reminders.size > 3) parts += "Бас ${reminders.size - 3} сануулга байна."
        }

        val maxSeconds = TARGET_SECONDS.toDouble()
        val kept = parts.toMutableList()
        while (kept.size > 1 && estimateSeconds(kept.joinToString(" "), wordsPerSecond) > maxSeconds) {
            kept.removeAt(kept.lastIndex)
        }
        var text = kept.joinToString(" ")
        // A single part that is still too long (a very long reminder) is cut by words.
        if (estimateSeconds(text, wordsPerSecond) > maxSeconds) {
            val words = text.split(" ")
            var n = words.size
            while (n > 1 && estimateSeconds(words.take(n).joinToString(" "), wordsPerSecond) > maxSeconds) n--
            text = words.take(n).joinToString(" ")
        }
        return text
    }
}
