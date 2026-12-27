package com.example.family

import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType

/** Who is using the TV. Picked with a button on the TV; the app never tries to tell people apart by voice. */
enum class ProfileType(val label: String) {
    ADULT("Том хүн"),
    CHILD("Хүүхэд"),
    ELDER("Ахмад")
}

/** What the action policy needs to know about the current profile. */
data class PolicyContext(
    val type: ProfileType,
    /** Apps (package names) a parent allowed in the child profile. */
    val allowedPackages: Set<String> = emptySet(),
    /** The child profile used up today's time. */
    val timeUp: Boolean = false
) {
    companion object {
        val ADULT = PolicyContext(ProfileType.ADULT)
    }
}

sealed interface PolicyDecision {
    data object Allow : PolicyDecision
    /** Open an app only if it is one of [packages]. */
    data class OnlyApps(val packages: Set<String>) : PolicyDecision
    /** Open YouTube Kids instead of YouTube. */
    data object KidsYouTube : PolicyDecision
    data class Deny(val message: String) : PolicyDecision
}

/**
 * Decides what the child profile may do. Every action from every path (Gemini, Gemini Live, the
 * offline parser, phones) goes through [com.example.service.TvActionExecutor], which asks this first.
 *
 * It limits what this app does. Android does not let an ordinary app block other apps, so a child
 * can still open apps with the TV's own remote and home screen; README says so.
 */
object ContentPolicy {
    /** YouTube Kids on Android TV / Google TV, and the phone/tablet build some TVs have. */
    val KIDS_YOUTUBE_PACKAGES = listOf("com.google.android.youtube.tvkids", "com.google.android.apps.youtube.kids")

    const val TIME_UP = "Өнөөдрийн ТВ үзэх цаг дууслаа. Эцэг эх PIN-ээр нэмж өгч болно."
    const val NOT_FOR_CHILD = "Хүүхдийн профайлд үүнийг хийхгүй. Эцэг эхээсээ асуугаарай."

    fun check(action: AssistantAction, ctx: PolicyContext): PolicyDecision {
        if (ctx.type != ProfileType.CHILD) return PolicyDecision.Allow
        if (action.type == AssistantActionType.CLEAR_HISTORY) return PolicyDecision.Deny(NOT_FOR_CHILD)
        if (ctx.timeUp) {
            return when (action.type) {
                AssistantActionType.OPEN_APP,
                AssistantActionType.PLAY_YOUTUBE,
                AssistantActionType.CHANGE_CHANNEL,
                AssistantActionType.UNMUTE_VOLUME,
                AssistantActionType.SET_VOLUME -> PolicyDecision.Deny(TIME_UP)
                AssistantActionType.STEP_VOLUME ->
                    if (action.parameter == "down") PolicyDecision.Allow else PolicyDecision.Deny(TIME_UP)
                else -> PolicyDecision.Allow
            }
        }
        return when (action.type) {
            AssistantActionType.OPEN_APP -> PolicyDecision.OnlyApps(ctx.allowedPackages + KIDS_YOUTUBE_PACKAGES)
            // TV apps (Voo, Look TV, MOTV.mn) open for a child only if a parent allowed that app.
            AssistantActionType.CHANGE_CHANNEL -> PolicyDecision.OnlyApps(ctx.allowedPackages)
            AssistantActionType.PLAY_YOUTUBE -> PolicyDecision.KidsYouTube
            else -> PolicyDecision.Allow
        }
    }

    /** A YouTube link sent from a phone: never opened in the child profile, it would bypass YouTube Kids. */
    fun allowsPhoneLinks(ctx: PolicyContext): Boolean = ctx.type != ProfileType.CHILD
}
