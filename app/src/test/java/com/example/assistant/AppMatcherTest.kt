package com.example.assistant

import com.example.data.assistant.AppMatch
import com.example.data.assistant.AppMatcher
import com.example.data.assistant.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatcherTest {
    private val apps = listOf(
        InstalledApp("YouTube", "com.google.android.youtube.tv"),
        InstalledApp("YouTube Kids", "com.google.android.youtube.tvkids"),
        InstalledApp("Netflix", "com.netflix.ninja"),
        InstalledApp("Spotify", "com.spotify.tv.android"),
        InstalledApp("Voo", "mn.mobicom.voo"),
        InstalledApp("Settings", "com.android.tv.settings"),
        InstalledApp("Prime Video", "com.amazon.amazonvideo.livingroom")
    )

    private fun found(query: String) = (AppMatcher.match(query, apps) as AppMatch.Found).app.packageName

    @Test
    fun exactNameWinsOverLongerName() {
        assertEquals("com.google.android.youtube.tv", found("YouTube"))
        assertEquals("com.google.android.youtube.tvkids", found("youtube kids"))
    }

    @Test
    fun mongolianSpokenNames() {
        assertEquals("com.google.android.youtube.tv", found("юүтүб"))
        assertEquals("com.netflix.ninja", found("нетфликс аппыг"))
        assertEquals("com.android.tv.settings", found("тохиргоо"))
        assertEquals("mn.mobicom.voo", found("Воо"))
    }

    @Test
    fun partialName() {
        assertEquals("com.amazon.amazonvideo.livingroom", found("prime"))
    }

    @Test
    fun unknownApp_isNotFound_insteadOfGuessing() {
        assertEquals(AppMatch.NotFound, AppMatcher.match("Facebook", apps))
        assertEquals(AppMatch.NotFound, AppMatcher.match("нээ", apps))
        assertEquals(AppMatch.NotFound, AppMatcher.match("", apps))
    }

    @Test
    fun twoEqualMatches_areAmbiguous() {
        val twoApps = listOf(InstalledApp("Music", "a.music"), InstalledApp("Music", "b.music"))
        assertTrue(AppMatcher.match("music", twoApps) is AppMatch.Ambiguous)
    }
}
