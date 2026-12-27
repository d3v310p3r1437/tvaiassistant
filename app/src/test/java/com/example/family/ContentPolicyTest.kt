package com.example.family

import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentPolicyTest {
    private fun action(type: AssistantActionType, parameter: String = "") = AssistantAction(type, "x", parameter = parameter)
    private val child = PolicyContext(ProfileType.CHILD, allowedPackages = setOf("org.cartoons"))

    @Test
    fun adultsAndEldersAreNotLimited() {
        for (type in listOf(ProfileType.ADULT, ProfileType.ELDER)) {
            val ctx = PolicyContext(type, timeUp = true)
            AssistantActionType.entries.forEach { assertEquals(PolicyDecision.Allow, ContentPolicy.check(action(it), ctx)) }
            assertTrue(ContentPolicy.allowsPhoneLinks(ctx))
        }
    }

    @Test
    fun childOpensOnlyAllowedAppsAndYouTubeKids() {
        val apps = ContentPolicy.check(action(AssistantActionType.OPEN_APP), child) as PolicyDecision.OnlyApps
        assertTrue("org.cartoons" in apps.packages)
        assertTrue(ContentPolicy.KIDS_YOUTUBE_PACKAGES.all { it in apps.packages })
        assertFalse("com.google.android.youtube.tv" in apps.packages)
        assertEquals(PolicyDecision.KidsYouTube, ContentPolicy.check(action(AssistantActionType.PLAY_YOUTUBE), child))
        assertFalse(ContentPolicy.allowsPhoneLinks(child))
        assertTrue(ContentPolicy.check(action(AssistantActionType.CLEAR_HISTORY), child) is PolicyDecision.Deny)
        assertEquals(PolicyDecision.Allow, ContentPolicy.check(action(AssistantActionType.SHOW_WEATHER), child))
    }

    @Test
    fun whenTimeIsUpTheChildCannotOpenOrTurnUpAnything() {
        val up = child.copy(timeUp = true)
        listOf(
            AssistantActionType.OPEN_APP, AssistantActionType.PLAY_YOUTUBE, AssistantActionType.CHANGE_CHANNEL,
            AssistantActionType.UNMUTE_VOLUME, AssistantActionType.SET_VOLUME
        ).forEach { assertEquals(PolicyDecision.Deny(ContentPolicy.TIME_UP), ContentPolicy.check(action(it), up)) }
        assertTrue(ContentPolicy.check(action(AssistantActionType.STEP_VOLUME, "up"), up) is PolicyDecision.Deny)
        assertEquals(PolicyDecision.Allow, ContentPolicy.check(action(AssistantActionType.STEP_VOLUME, "down"), up))
        assertEquals(PolicyDecision.Allow, ContentPolicy.check(action(AssistantActionType.MUTE_VOLUME), up))
        assertEquals(PolicyDecision.Allow, ContentPolicy.check(action(AssistantActionType.SHOW_BRIEF), up))
    }
}
