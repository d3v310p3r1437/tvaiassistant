package com.example.tvguide

import com.example.companion.KeyValueStore
import com.example.data.assistant.InstalledApp

/**
 * A licensed Mongolian TV app the assistant can open. The assistant never plays a stream itself:
 * it opens the provider's own app, where the user picks the channel. None of these apps publish a
 * deep link to a channel that could be confirmed, so the app opens on its own start screen.
 */
data class TvProvider(
    val id: String,
    val name: String,
    /** Spoken names (lowercase). */
    val aliases: List<String>,
    /** App labels as they look on the TV, with spaces and dots removed. */
    val labels: List<String>,
    /** Package names confirmed from the store listing; others are found by label. */
    val packages: List<String>
)

/** A Mongolian TV channel by name only; whether a provider carries it is up to the provider. */
data class TvChannel(val id: String, val name: String, val aliases: List<String>)

sealed interface ChannelRoute {
    data class Open(val provider: TvProvider, val packageName: String, val channelName: String) : ChannelRoute
    data class ChooseProvider(val channelName: String, val options: List<TvProvider>) : ChannelRoute
    data class ProviderMissing(val provider: TvProvider, val channelName: String) : ChannelRoute
    data class NoProvider(val channelName: String) : ChannelRoute
}

object TvGuide {
    val PROVIDERS = listOf(
        // com.mobicom.smarttv: "VOO TV" by Mobicom Corporation on Google Play (TV support listed).
        TvProvider("voo", "Voo", listOf("voo", "вүү", "воо", "вү"), listOf("voo", "vootv"), listOf("com.mobicom.smarttv")),
        TvProvider("looktv", "Look TV", listOf("look tv", "looktv", "лүк тв", "лук тв", "лүүк тв", "лүк", "лук", "лүүк"), listOf("looktv"), emptyList()),
        TvProvider("motv", "MOTV.mn", listOf("motv", "motv mn", "мотв", "мо тв"), listOf("motv", "motvmn"), emptyList())
    )

    val CHANNELS = listOf(
        TvChannel("mnb", "MNB", listOf("mnb", "мнб", "эм эн би", "үндэсний телевиз", "үндэсний олон нийтийн телевиз")),
        TvChannel("mnb2", "MNB 2", listOf("mnb 2", "mnb2", "мнб 2", "мнб2")),
        TvChannel("eagle", "Eagle TV", listOf("eagle", "eagle tv", "ийгл", "ийгл тв")),
        TvChannel("tv5", "TV5", listOf("tv5", "tv 5", "тв5", "тв 5")),
        TvChannel("ntv", "NTV", listOf("ntv", "нтв", "эн ти ви")),
        TvChannel("ubs", "UBS", listOf("ubs", "юбиэс", "улаанбаатар бродкастинг")),
        TvChannel("tv9", "TV9", listOf("tv9", "tv 9", "тв9", "тв 9")),
        TvChannel("edu", "Edu TV", listOf("edu", "edu tv", "эду", "эду тв")),
        TvChannel("c1", "C1", listOf("c1", "си1", "си 1", "c 1")),
        TvChannel("mongoltv", "Mongol TV", listOf("mongol tv", "монгол тв", "монгол телевиз")),
        TvChannel("bloomberg", "Bloomberg TV Mongolia", listOf("bloomberg", "блүүмберг", "блумберг")),
        TvChannel("etv", "ETV", listOf("etv", "итв", "и тв"))
    )

    private fun normalize(text: String): String =
        text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim().replace(Regex("\\s+"), " ")

    /** Words with a case ending stuck on ("voo-оор", "mnb-г") are tokens of their own after normalizing. */
    private fun containsPhrase(text: String, phrase: String): Boolean =
        " ${normalize(text)} ".contains(" ${normalize(phrase)} ")

    fun findProvider(text: String?): TvProvider? {
        if (text.isNullOrBlank()) return null
        val t = normalize(text)
        PROVIDERS.firstOrNull { p -> p.id == t || normalize(p.name) == t }?.let { return it }
        // Longest alias first, so "look tv" wins over "лук".
        return PROVIDERS.flatMap { p -> p.aliases.map { it to p } }
            .sortedByDescending { it.first.length }
            .firstOrNull { (alias, _) -> containsPhrase(text, alias) }?.second
    }

    fun findChannel(text: String?): TvChannel? {
        if (text.isNullOrBlank()) return null
        CHANNELS.firstOrNull { it.id == text }?.let { return it }
        return CHANNELS.flatMap { c -> c.aliases.map { it to c } }
            .sortedByDescending { it.first.length }
            .firstOrNull { (alias, _) -> containsPhrase(text, alias) }?.second
    }

    fun channelById(id: String): TvChannel? = CHANNELS.firstOrNull { it.id == id }

    /** The provider apps installed on this TV, by confirmed package or by their label. */
    fun installedProviders(apps: List<InstalledApp>): Map<TvProvider, String> {
        val result = linkedMapOf<TvProvider, String>()
        for (provider in PROVIDERS) {
            val app = apps.firstOrNull { it.packageName in provider.packages }
                ?: apps.firstOrNull { app ->
                    val label = app.label.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "")
                    provider.labels.any { label == it }
                }
            if (app != null) result[provider] = app.packageName
        }
        return result
    }

    fun route(
        channelText: String,
        providerText: String?,
        installed: Map<TvProvider, String>,
        preferredProviderId: String?
    ): ChannelRoute {
        val channelName = findChannel(channelText)?.name ?: channelText.trim()
        val asked = findProvider(providerText)
        if (asked != null) {
            val pkg = installed[asked] ?: return ChannelRoute.ProviderMissing(asked, channelName)
            return ChannelRoute.Open(asked, pkg, channelName)
        }
        installed.entries.firstOrNull { it.key.id == preferredProviderId }?.let {
            return ChannelRoute.Open(it.key, it.value, channelName)
        }
        return when (installed.size) {
            0 -> ChannelRoute.NoProvider(channelName)
            1 -> installed.entries.first().let { ChannelRoute.Open(it.key, it.value, channelName) }
            else -> ChannelRoute.ChooseProvider(channelName, installed.keys.toList())
        }
    }

    fun message(route: ChannelRoute): String = when (route) {
        is ChannelRoute.Open ->
            "${route.provider.name}-г нээлээ. ${route.channelName} сувгийг апп дотроос сонгоно уу."
        is ChannelRoute.ChooseProvider ->
            "${route.channelName}-г ${route.options.joinToString(" эсвэл ") { it.name }} аль апп-аар үзэх вэ? " +
                "Үндсэн аппаа \"ТВ суваг\" цэснээс сонгож болно."
        is ChannelRoute.ProviderMissing ->
            "${route.provider.name} апп энэ ТВ дээр суугаагүй байна."
        is ChannelRoute.NoProvider ->
            "Энэ ТВ дээр Voo, Look TV, MOTV.mn апп алга. Зөвшөөрөлгүй урсгал тоглуулдаггүй тул эдгээрийн аль нэгийг суулгана уу."
    }

    /** No schedule data is used: say so instead of guessing what is on. */
    const val NO_SCHEDULE =
        "Хөтөлбөрийн хуваарь надад байхгүй тул юу гарахыг хэлж чадахгүй. Сувгийг Voo, Look TV эсвэл MOTV.mn апп-аар нээж өгч болно."
}

/** Default provider, favourite channels and how often each channel was opened; on this TV only. */
class TvGuideStore(private val store: KeyValueStore) {
    var preferredProviderId: String?
        get() = store.get(KEY_PROVIDER)?.takeIf { id -> TvGuide.PROVIDERS.any { it.id == id } }
        set(value) = store.put(KEY_PROVIDER, value)

    fun favorites(): List<TvChannel> =
        store.get(KEY_FAVORITES)?.split(",")?.mapNotNull { TvGuide.channelById(it) }.orEmpty()

    fun setFavorite(channelId: String, favorite: Boolean) {
        if (TvGuide.channelById(channelId) == null) return
        val ids = favorites().map { it.id }.toMutableList()
        ids.remove(channelId)
        if (favorite) ids += channelId
        store.put(KEY_FAVORITES, ids.take(MAX_FAVORITES).joinToString(",").ifEmpty { null })
    }

    fun recordWatched(channelId: String) {
        if (TvGuide.channelById(channelId) == null) return
        val counts = watchCounts().toMutableMap()
        counts[channelId] = (counts[channelId] ?: 0) + 1
        store.put(KEY_COUNTS, counts.entries.joinToString(",") { "${it.key}:${it.value}" })
    }

    fun watchCounts(): Map<String, Int> =
        store.get(KEY_COUNTS)?.split(",")?.mapNotNull { part ->
            val id = part.substringBefore(':')
            part.substringAfter(':', "").toIntOrNull()?.let { id to it }
        }?.toMap().orEmpty()

    /** What the home-screen row shows: favourites, else the most watched. */
    fun homeRow(): List<TvChannel> = favorites().ifEmpty {
        watchCounts().entries.sortedByDescending { it.value }.mapNotNull { TvGuide.channelById(it.key) }.take(4)
    }

    fun clearHistory() = store.put(KEY_COUNTS, null)

    companion object {
        const val MAX_FAVORITES = 8
        private const val KEY_PROVIDER = "guide.provider"
        private const val KEY_FAVORITES = "guide.favorites"
        private const val KEY_COUNTS = "guide.counts"
    }
}
