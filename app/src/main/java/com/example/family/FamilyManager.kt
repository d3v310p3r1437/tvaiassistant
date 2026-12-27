package com.example.family

import android.content.Context
import com.example.companion.KeyValueStore
import com.example.companion.PrefsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Calendar
import java.util.TimeZone

data class ChildSettings(val dailyLimitMinutes: Int = 60, val allowedPackages: Set<String> = emptySet())

data class FamilyUiState(
    val profile: ProfileType = ProfileType.ADULT,
    val pinSet: Boolean = false,
    val child: ChildSettings = ChildSettings(),
    val childMinutesUsed: Int = 0,
    val childMinutesLeft: Int? = null,
    val timeUp: Boolean = false,
    val favorites: List<Favorite> = emptyList(),
    val reminders: List<Reminder> = emptyList(),
    val autoBrief: Boolean = true,
    val ambientPhotos: Boolean = true
)

/** Profiles, child limits, the parent PIN, favourites and reminders, all kept on this TV only. */
class FamilyManager(
    private val store: KeyValueStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val timeZone: () -> TimeZone = TimeZone::getDefault
) {
    constructor(context: Context) : this(PrefsStore(context, "tv_family"))

    val pin = ParentPin(store, clock)
    private val ledger = ScreenTimeLedger(store, clock, timeZone)
    private val favoritesStore = FavoritesStore(store, clock)
    val reminderStore = ReminderStore(store, clock, timeZone)

    private val _ui = MutableStateFlow(FamilyUiState())
    val ui: StateFlow<FamilyUiState> = _ui.asStateFlow()

    init {
        refresh()
    }

    val profile: ProfileType get() = _ui.value.profile

    fun policy(): PolicyContext {
        val s = _ui.value
        return PolicyContext(s.profile, s.child.allowedPackages, s.timeUp)
    }

    /** Leaving the child profile needs the PIN when one is set; entering it never does. */
    fun needsPinToSelect(target: ProfileType): Boolean =
        pin.isSet() && profile == ProfileType.CHILD && target != ProfileType.CHILD

    /** The caller checks the PIN first (see [needsPinToSelect]). */
    fun selectProfile(type: ProfileType) {
        if (profile == ProfileType.CHILD && type != ProfileType.CHILD) ledger.pause()
        store.put(KEY_PROFILE, type.name)
        refresh()
    }

    fun setDailyLimit(minutes: Int) {
        store.put(KEY_LIMIT, minutes.coerceIn(0, 24 * 60).toString())
        refresh()
    }

    fun setAppAllowed(packageName: String, allowed: Boolean) {
        val current = _ui.value.child.allowedPackages
        val next = if (allowed) current + packageName else current - packageName
        store.put(KEY_ALLOWED, next.sorted().joinToString(","))
        refresh()
    }

    fun addBonusMinutes(minutes: Int) {
        ledger.addBonus(minutes)
        refresh()
    }

    /** Called about every 30 seconds. Returns true when the child's time just ran out. */
    fun tick(): Boolean {
        val wasUp = _ui.value.timeUp
        ledger.tick(childActive = profile == ProfileType.CHILD)
        refresh()
        return !wasUp && _ui.value.timeUp
    }

    fun recordFavorite(kind: FavoriteKind, value: String) {
        // The child profile keeps no history.
        if (profile == ProfileType.CHILD) return
        favoritesStore.record(kind, value)
        refresh()
    }

    fun removeFavorite(item: Favorite) {
        favoritesStore.remove(item.kind, item.value)
        refresh()
    }

    fun clearFavorites() {
        favoritesStore.clear()
        refresh()
    }

    fun addReminder(text: String, hour: Int, minute: Int, day: ReminderDay, channelId: String? = null): Reminder? =
        reminderStore.add(text, hour, minute, day, channelId).also { refresh() }

    fun removeReminder(id: String) {
        reminderStore.remove(id)
        refresh()
    }

    fun takeDueReminders(): List<Reminder> = reminderStore.takeDue().also { if (it.isNotEmpty()) refresh() }

    fun setAutoBrief(on: Boolean) {
        store.put(KEY_AUTO_BRIEF, on.toString())
        refresh()
    }

    fun setAmbientPhotos(on: Boolean) {
        store.put(KEY_AMBIENT_PHOTOS, on.toString())
        refresh()
    }

    /** True once per day per profile, between 5 and 11 in the morning, when the brief is on. */
    fun takeAutoBriefTurn(): Boolean {
        if (!_ui.value.autoBrief) return false
        val cal = Calendar.getInstance(timeZone()).apply { timeInMillis = clock() }
        if (cal.get(Calendar.HOUR_OF_DAY) !in 5..10) return false
        val key = "%04d-%02d-%02d/%s".format(
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH), profile.name
        )
        if (store.get(KEY_LAST_BRIEF) == key) return false
        store.put(KEY_LAST_BRIEF, key)
        return true
    }

    fun refresh() {
        val type = store.get(KEY_PROFILE)?.let { runCatching { ProfileType.valueOf(it) }.getOrNull() } ?: ProfileType.ADULT
        val limit = store.get(KEY_LIMIT)?.toIntOrNull() ?: DEFAULT_LIMIT
        val allowed = store.get(KEY_ALLOWED)?.split(",")?.filter { it.isNotBlank() }?.toSet() ?: emptySet()
        _ui.value = FamilyUiState(
            profile = type,
            pinSet = pin.isSet(),
            child = ChildSettings(limit, allowed),
            childMinutesUsed = ledger.usedMinutes(),
            childMinutesLeft = ledger.minutesLeft(limit),
            timeUp = type == ProfileType.CHILD && ledger.isTimeUp(limit),
            favorites = favoritesStore.top(8),
            reminders = reminderStore.all(),
            autoBrief = store.get(KEY_AUTO_BRIEF)?.toBoolean() ?: true,
            ambientPhotos = store.get(KEY_AMBIENT_PHOTOS)?.toBoolean() ?: true
        )
    }

    companion object {
        const val DEFAULT_LIMIT = 60
        val LIMIT_CHOICES = listOf(0, 30, 60, 90, 120, 180)
        private const val KEY_PROFILE = "profile"
        private const val KEY_LIMIT = "child.limit"
        private const val KEY_ALLOWED = "child.allowed"
        private const val KEY_AUTO_BRIEF = "brief.auto"
        private const val KEY_LAST_BRIEF = "brief.last"
        private const val KEY_AMBIENT_PHOTOS = "ambient.photos"
    }
}
