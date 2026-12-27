package com.example.family

import com.example.companion.KeyValueStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

enum class ReminderDay(val word: String) {
    TODAY("today"),
    TOMORROW("tomorrow"),
    DAILY("daily");

    companion object {
        fun parse(value: String?): ReminderDay? = when (value?.trim()?.lowercase()) {
            null, "", "today", "өнөөдөр" -> TODAY
            "tomorrow", "маргааш" -> TOMORROW
            "daily", "every day", "өдөр бүр" -> DAILY
            else -> null
        }
    }
}

/** A reminder set by voice. [atMillis] is the next time it is due. */
data class Reminder(
    val id: String,
    val text: String,
    val hour: Int,
    val minute: Int,
    val daily: Boolean,
    val atMillis: Long,
    /** A TV channel to offer to open when it is due (see [com.example.tvguide.TvGuide]). */
    val channelId: String? = null
) {
    val timeText: String get() = "%02d:%02d".format(hour, minute)
}

/** "8", "08:30", "8.30", "20:05" → hour and minute, or null. */
fun parseClock(value: String?): Pair<Int, Int>? {
    val m = Regex("^(\\d{1,2})(?:[:.](\\d{2}))?$").matchEntire(value?.trim() ?: return null) ?: return null
    val h = m.groupValues[1].toInt()
    val min = m.groupValues[2].ifEmpty { "0" }.toInt()
    return if (h in 0..23 && min in 0..59) h to min else null
}

/**
 * Reminders kept on this TV: spoken when due while the assistant runs, shown as a notification
 * through [com.example.family.ReminderAlarms], and listed in the morning brief.
 */
class ReminderStore(
    private val store: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val timeZone: () -> TimeZone = TimeZone::getDefault,
    private val newId: () -> String = { UUID.randomUUID().toString() }
) {
    fun all(): List<Reminder> {
        val raw = store.get(KEY) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Reminder(
                    o.getString("id"), o.getString("text"), o.getInt("h"), o.getInt("m"), o.getBoolean("daily"), o.getLong("at"),
                    o.optString("ch").ifEmpty { null }
                )
            }.sortedBy { it.atMillis }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Adds a reminder. Null when the list is full or the time already passed today. */
    fun add(text: String, hour: Int, minute: Int, day: ReminderDay, channelId: String? = null): Reminder? {
        val items = all()
        if (items.size >= MAX_ITEMS) return null
        val now = clock()
        val at = when (day) {
            ReminderDay.TODAY -> at(now, hour, minute, 0).takeIf { it > now } ?: return null
            ReminderDay.TOMORROW -> at(now, hour, minute, 1)
            ReminderDay.DAILY -> nextDaily(now, hour, minute)
        }
        val r = Reminder(
            newId(), text.replace(Regex("\\s+"), " ").trim().take(MAX_TEXT), hour, minute, day == ReminderDay.DAILY, at,
            channelId?.takeIf { it.isNotBlank() }
        )
        save(items + r)
        return r
    }

    fun remove(id: String) = save(all().filterNot { it.id == id })

    fun clear() = store.put(KEY, null)

    /**
     * Reminders that came due by now. One-off ones are removed, daily ones move to tomorrow.
     * Ones more than [STALE_MS] late (the app was not running) are dropped without being spoken.
     */
    fun takeDue(): List<Reminder> {
        val now = clock()
        val items = all()
        val due = items.filter { it.atMillis <= now }
        if (due.isEmpty()) return emptyList()
        val kept = items.filter { it.atMillis > now } +
            due.filter { it.daily }.map { it.copy(atMillis = nextDaily(now, it.hour, it.minute)) }
        save(kept)
        return due.filter { now - it.atMillis <= STALE_MS }
    }

    /** Reminders still to come today. */
    fun laterToday(): List<Reminder> {
        val now = clock()
        val endOfDay = at(now, 0, 0, 1)
        return all().filter { it.atMillis in now until endOfDay }
    }

    private fun nextDaily(now: Long, hour: Int, minute: Int): Long =
        at(now, hour, minute, 0).takeIf { it > now } ?: at(now, hour, minute, 1)

    private fun at(now: Long, hour: Int, minute: Int, plusDays: Int): Long =
        Calendar.getInstance(timeZone()).apply {
            timeInMillis = now
            add(Calendar.DAY_OF_YEAR, plusDays)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun save(items: List<Reminder>) {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("text", it.text).put("h", it.hour).put("m", it.minute)
                    .put("daily", it.daily).put("at", it.atMillis).put("ch", it.channelId ?: "")
            )
        }
        store.put(KEY, arr.toString())
    }

    companion object {
        const val MAX_ITEMS = 20
        const val MAX_TEXT = 120
        const val STALE_MS = 30 * 60_000L
        private const val KEY = "reminders"
    }
}
