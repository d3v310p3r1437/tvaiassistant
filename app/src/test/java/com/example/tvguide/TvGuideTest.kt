package com.example.tvguide

import com.example.data.assistant.AssistantTools
import com.example.data.assistant.InstalledApp
import com.example.data.assistant.ToolCall
import com.example.data.assistant.ToolCallMapper
import com.example.data.assistant.ToolMapping
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import com.example.family.ContentPolicy
import com.example.family.FamilyTestStore
import com.example.family.PolicyContext
import com.example.family.PolicyDecision
import com.example.family.ProfileType
import com.example.family.ReminderDay
import com.example.family.ReminderStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TvGuideTest {

    private val voo = TvGuide.PROVIDERS.first { it.id == "voo" }
    private val look = TvGuide.PROVIDERS.first { it.id == "looktv" }
    private val motv = TvGuide.PROVIDERS.first { it.id == "motv" }

    private val vooApp = InstalledApp("VOO TV", "com.mobicom.smarttv")
    private val lookApp = InstalledApp("Look TV", "mn.example.looktv")
    private val motvApp = InstalledApp("MOTV.mn", "mn.example.motv")

    @Test
    fun channelsAreFoundInMongolianAndLatinSpellingsWithCaseEndings() {
        assertEquals("mnb", TvGuide.findChannel("MNB")?.id)
        assertEquals("mnb", TvGuide.findChannel("мнб-ийн мэдээ")?.id)
        assertEquals("mnb2", TvGuide.findChannel("MNB 2 тавь")?.id)
        assertEquals("tv5", TvGuide.findChannel("ТВ 5")?.id)
        assertEquals("eagle", TvGuide.findChannel("Eagle-ийг")?.id)
        assertNull(TvGuide.findChannel("Discovery"))
        assertNull(TvGuide.findChannel(""))
    }

    @Test
    fun providersAreFoundByNameOrAlias() {
        assertEquals(voo, TvGuide.findProvider("Voo-оор"))
        assertEquals(voo, TvGuide.findProvider("вүү"))
        assertEquals(look, TvGuide.findProvider("Look TV"))
        assertEquals(look, TvGuide.findProvider("лүк тв-ээр"))
        assertEquals(motv, TvGuide.findProvider("MOTV.mn"))
        assertNull(TvGuide.findProvider("Netflix"))
        assertNull(TvGuide.findProvider(null))
    }

    @Test
    fun installedProvidersComeFromTheConfirmedPackageOrTheLabel() {
        val apps = listOf(vooApp, lookApp, motvApp, InstalledApp("YouTube", "com.google.android.youtube.tv"))
        val found = TvGuide.installedProviders(apps)
        assertEquals("com.mobicom.smarttv", found[voo])
        assertEquals("mn.example.looktv", found[look])
        assertEquals("mn.example.motv", found[motv])
        // A label that only contains the word is not enough.
        assertTrue(TvGuide.installedProviders(listOf(InstalledApp("Look TV Remote helper", "x.y"))).isEmpty())
    }

    @Test
    fun routingOpensTheNamedAppOrAsksWhichOne() {
        val all = TvGuide.installedProviders(listOf(vooApp, lookApp))
        val named = TvGuide.route("MNB", "Look TV", all, null) as ChannelRoute.Open
        assertEquals(look, named.provider)
        assertEquals("MNB", named.channelName)

        assertTrue(TvGuide.route("MNB", "MOTV", all, null) is ChannelRoute.ProviderMissing)
        val choose = TvGuide.route("мнб", null, all, null) as ChannelRoute.ChooseProvider
        assertEquals(listOf(voo, look), choose.options)
        assertEquals("MNB", choose.channelName)

        assertEquals(voo, (TvGuide.route("MNB", null, all, "voo") as ChannelRoute.Open).provider)
        // A default that is not installed is ignored.
        assertTrue(TvGuide.route("MNB", null, all, "motv") is ChannelRoute.ChooseProvider)

        val only = TvGuide.installedProviders(listOf(motvApp))
        assertEquals(motv, (TvGuide.route("TV5", null, only, null) as ChannelRoute.Open).provider)
        assertTrue(TvGuide.route("TV5", null, emptyMap(), null) is ChannelRoute.NoProvider)
    }

    @Test
    fun messagesNeverClaimTheChannelIsPlaying() {
        val open = TvGuide.message(ChannelRoute.Open(voo, "com.mobicom.smarttv", "MNB"))
        assertTrue(open.contains("Voo"))
        assertTrue(open.contains("апп дотроос"))
        assertTrue(TvGuide.message(ChannelRoute.NoProvider("MNB")).contains("Зөвшөөрөлгүй урсгал"))
    }

    @Test
    fun storeKeepsDefaultFavouritesAndWatchCounts() {
        val store = TvGuideStore(FamilyTestStore())
        assertNull(store.preferredProviderId)
        store.preferredProviderId = "voo"
        assertEquals("voo", store.preferredProviderId)
        store.preferredProviderId = "bogus"
        assertNull(store.preferredProviderId)

        assertTrue(store.homeRow().isEmpty())
        store.recordWatched("tv5"); store.recordWatched("mnb"); store.recordWatched("mnb")
        store.recordWatched("not-a-channel")
        assertEquals(listOf("mnb", "tv5"), store.homeRow().map { it.id })

        store.setFavorite("eagle", true)
        store.setFavorite("ntv", true)
        store.setFavorite("unknown", true)
        assertEquals(listOf("eagle", "ntv"), store.homeRow().map { it.id })
        store.setFavorite("eagle", false)
        assertEquals(listOf("ntv"), store.favorites().map { it.id })

        TvGuide.CHANNELS.forEach { store.setFavorite(it.id, true) }
        assertEquals(TvGuideStore.MAX_FAVORITES, store.favorites().size)

        store.clearHistory()
        assertTrue(store.watchCounts().isEmpty())
    }

    @Test
    fun playChannelCarriesTheNamedProvider() {
        val action = (ToolCallMapper.map(ToolCall(AssistantTools.PLAY_CHANNEL, mapOf("channel" to "MNB", "provider" to "Voo"))) as ToolMapping.Action).action
        assertEquals(AssistantActionType.CHANGE_CHANNEL, action.type)
        assertEquals("MNB", action.parameter)
        assertEquals("Voo", action.query)
        val bare = (ToolCallMapper.map(ToolCall(AssistantTools.PLAY_CHANNEL, mapOf("channel" to "TV5"))) as ToolMapping.Action).action
        assertEquals("", bare.query)
    }

    @Test
    fun showRemindersKeepTheirChannel() {
        val mapped = (ToolCallMapper.map(
            ToolCall("set_reminder", mapOf("text" to "Мэдээ", "time" to "20:00", "channel" to "мнб"))
        ) as ToolMapping.Action).action
        assertEquals("today|20:00|mnb", mapped.parameter)
        val unknown = (ToolCallMapper.map(
            ToolCall("set_reminder", mapOf("text" to "Кино", "time" to "21:00", "channel" to "HBO"))
        ) as ToolMapping.Action).action
        assertEquals("today|21:00", unknown.parameter)

        val kv = FamilyTestStore()
        val store = ReminderStore(kv, clock = { 0L }, timeZone = { TimeZone.getTimeZone("UTC") }, newId = { "r1" })
        store.add("Мэдээ", 20, 0, ReminderDay.TODAY, "mnb")
        val reread = ReminderStore(kv, clock = { 0L }, timeZone = { TimeZone.getTimeZone("UTC") })
        assertEquals("mnb", reread.all().single().channelId)
    }

    @Test
    fun childCanOpenATvAppOnlyIfAParentAllowedIt() {
        val child = PolicyContext(type = ProfileType.CHILD, allowedPackages = setOf("com.mobicom.smarttv"), timeUp = false)
        val decision = ContentPolicy.check(AssistantAction(AssistantActionType.CHANGE_CHANNEL, "Суваг", parameter = "MNB"), child)
        assertEquals(PolicyDecision.OnlyApps(setOf("com.mobicom.smarttv")), decision)
        assertFalse(decision == PolicyDecision.Allow)
    }
}
