package com.example.family

/** Assistant actions that act on the family data rather than on the TV. Implemented by the view model. */
interface FamilyActions {
    /** Returns what to say back. */
    fun addReminder(text: String, hour: Int, minute: Int, day: ReminderDay, channelId: String? = null): String
    suspend fun morningBrief(): String
    fun clearHistory(): String
}
