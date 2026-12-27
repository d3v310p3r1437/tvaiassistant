package com.example.family

import com.example.companion.KeyValueStore
import java.util.Calendar
import java.util.TimeZone

/**
 * Counts how long the child profile has been on today. The app calls [tick] about every 30 seconds
 * while it runs; time while the app is not running is not counted (a gap longer than [MAX_GAP_MS]
 * adds nothing), which README states plainly.
 */
class ScreenTimeLedger(
    private val store: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val timeZone: () -> TimeZone = TimeZone::getDefault
) {
    fun tick(childActive: Boolean) {
        val now = clock()
        rollDay(now)
        val last = store.get(KEY_LAST)?.toLongOrNull()
        store.put(KEY_LAST, now.toString())
        if (!childActive || last == null || last > now) return
        val gap = now - last
        if (gap > MAX_GAP_MS || dayKey(last) != dayKey(now)) return
        store.put(KEY_USED, (usedMs() + gap).toString())
    }

    /** Child stopped being active: the next tick starts a new stretch. */
    fun pause() = store.put(KEY_LAST, null)

    fun usedMinutes(): Int {
        rollDay(clock())
        return (usedMs() / 60_000L).toInt()
    }

    /** Minutes left today under [limitMinutes] (0 = no limit → null). */
    fun minutesLeft(limitMinutes: Int): Int? {
        if (limitMinutes <= 0) return null
        rollDay(clock())
        val allowed = (limitMinutes + bonusMinutes()) * 60_000L
        return ((allowed - usedMs()).coerceAtLeast(0) / 60_000L).toInt()
    }

    fun isTimeUp(limitMinutes: Int): Boolean {
        if (limitMinutes <= 0) return false
        rollDay(clock())
        return usedMs() >= (limitMinutes + bonusMinutes()) * 60_000L
    }

    /** A parent gave [minutes] more for today. */
    fun addBonus(minutes: Int) {
        rollDay(clock())
        store.put(KEY_BONUS, (bonusMinutes() + minutes).coerceAtMost(24 * 60).toString())
    }

    private fun usedMs() = store.get(KEY_USED)?.toLongOrNull() ?: 0L
    private fun bonusMinutes() = store.get(KEY_BONUS)?.toIntOrNull() ?: 0

    private fun rollDay(now: Long) {
        val today = dayKey(now)
        if (store.get(KEY_DAY) != today) {
            store.put(KEY_DAY, today)
            store.put(KEY_USED, "0")
            store.put(KEY_BONUS, "0")
        }
    }

    private fun dayKey(ms: Long): String {
        val c = Calendar.getInstance(timeZone()).apply { timeInMillis = ms }
        return "%04d-%02d-%02d".format(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
    }

    companion object {
        const val MAX_GAP_MS = 90_000L
        private const val KEY_DAY = "st.day"
        private const val KEY_USED = "st.usedMs"
        private const val KEY_BONUS = "st.bonusMin"
        private const val KEY_LAST = "st.lastTick"
    }
}
