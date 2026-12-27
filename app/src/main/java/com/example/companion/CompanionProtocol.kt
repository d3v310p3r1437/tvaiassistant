package com.example.companion

import java.net.URI

/** Remote-control keys the phone can send. */
enum class RemoteKey { VOLUME_UP, VOLUME_DOWN, MUTE, LISTEN }

/** What a phone asked the TV to do. */
sealed interface CompanionCommand {
    data class Text(val text: String) : CompanionCommand
    data class Key(val key: RemoteKey) : CompanionCommand
    data class OpenYouTube(val target: YouTubeTarget) : CompanionCommand
    /** A spoken command recorded on the phone (16-bit mono WAV); only the internet relay sends it. */
    class Audio(val wav: ByteArray) : CompanionCommand
}

/** A YouTube link the TV can open in the YouTube app. */
sealed interface YouTubeTarget {
    data class Video(val id: String, val startSeconds: Int? = null) : YouTubeTarget
    data class Playlist(val id: String) : YouTubeTarget
}

object CompanionProtocol {
    const val MAX_TEXT = 500

    fun parseKey(value: String?): RemoteKey? =
        RemoteKey.entries.firstOrNull { it.name.equals(value?.trim(), ignoreCase = true) }

    fun cleanText(text: String?): String? =
        text?.replace(Regex("\\p{Cntrl}"), " ")?.trim()?.take(MAX_TEXT)?.takeIf { it.isNotEmpty() }

    private val videoId = Regex("^[A-Za-z0-9_-]{11}$")
    private val listId = Regex("^[A-Za-z0-9_-]{10,64}$")

    /**
     * Accepts only YouTube links (youtube.com, m.youtube.com, music.youtube.com, youtu.be).
     * Any other link is refused, so a phone cannot make the TV open arbitrary web pages.
     */
    fun parseYouTube(link: String?): YouTubeTarget? {
        val raw = link?.trim() ?: return null
        val uri = try {
            URI(if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw")
        } catch (e: Exception) {
            return null
        }
        val host = uri.host?.lowercase()?.removePrefix("www.") ?: return null
        val path = uri.rawPath.orEmpty()
        val query = parseQuery(uri.rawQuery)
        val start = (query["t"] ?: query["start"])?.let(::parseSeconds)

        val target: YouTubeTarget? = when (host) {
            "youtu.be" -> path.trim('/').substringBefore('/').takeIf { videoId.matches(it) }?.let { YouTubeTarget.Video(it, start) }
            "youtube.com", "m.youtube.com", "music.youtube.com" -> when {
                path == "/watch" -> query["v"]?.takeIf { videoId.matches(it) }?.let { YouTubeTarget.Video(it, start) }
                    ?: query["list"]?.takeIf { listId.matches(it) }?.let { YouTubeTarget.Playlist(it) }
                path.startsWith("/shorts/") || path.startsWith("/live/") || path.startsWith("/embed/") ->
                    path.split('/').getOrNull(2)?.takeIf { videoId.matches(it) }?.let { YouTubeTarget.Video(it, start) }
                path == "/playlist" -> query["list"]?.takeIf { listId.matches(it) }?.let { YouTubeTarget.Playlist(it) }
                else -> null
            }
            else -> null
        }
        return target
    }

    private fun parseQuery(raw: String?): Map<String, String> =
        raw?.split('&')?.mapNotNull { part ->
            val k = part.substringBefore('=')
            val v = part.substringAfter('=', "")
            if (k.isEmpty()) null else k to java.net.URLDecoder.decode(v, "UTF-8")
        }?.toMap().orEmpty()

    /** "90", "90s", "1m30s", "1h2m3s" → seconds. */
    fun parseSeconds(value: String): Int? {
        value.toIntOrNull()?.let { return it.takeIf { s -> s >= 0 } }
        val m = Regex("^(?:(\\d+)h)?(?:(\\d+)m)?(?:(\\d+)s)?$").matchEntire(value) ?: return null
        val (h, min, s) = m.destructured
        if (h.isEmpty() && min.isEmpty() && s.isEmpty()) return null
        return (h.toIntOrNull() ?: 0) * 3600 + (min.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0)
    }

    /** The URI the YouTube app opens for a target. */
    fun youTubeAppUri(target: YouTubeTarget): String = when (target) {
        is YouTubeTarget.Video -> "vnd.youtube:${target.id}" + (target.startSeconds?.let { "?t=$it" } ?: "")
        is YouTubeTarget.Playlist -> "https://www.youtube.com/playlist?list=${target.id}"
    }
}

/** Limits how often pairing can be tried, so the one-time token cannot be guessed by brute force. */
class AttemptLimiter(
    private val maxAttempts: Int = 10,
    private val windowMs: Long = 60_000,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val attempts = ArrayDeque<Long>()

    @Synchronized
    fun tryAcquire(): Boolean {
        val now = clock()
        while (attempts.isNotEmpty() && now - attempts.first() > windowMs) attempts.removeFirst()
        if (attempts.size >= maxAttempts) return false
        attempts.addLast(now)
        return true
    }
}
