package com.example.relay

import com.example.companion.CompanionCommand
import com.example.companion.CompanionProtocol
import java.net.URLEncoder
import java.security.SecureRandom

/** One message a phone left for the TV in Realtime Database (relay/tvs/{tv}/inbox). */
data class InboxMessage(val from: String, val createdAt: Long, val command: CompanionCommand)

sealed interface ParseResult {
    data class Ok(val message: InboxMessage) : ParseResult
    /** Older than [RelayProtocol.STALE_MS]; the TV was off when it was sent. */
    data object Stale : ParseResult
    data class Invalid(val reason: String) : ParseResult
}

/**
 * The parts of the internet relay that do not touch Firebase, so they can be unit tested.
 * database.rules.json enforces the same shapes on the server; this is the TV's own check.
 */
object RelayProtocol {
    const val CODE_TTL_MS = 5 * 60_000L
    const val STALE_MS = 2 * 60_000L
    const val MAX_PHONES = 8
    const val MAX_OUTBOX = 30
    const val MAX_AUDIO_BASE64 = 900_000
    const val MAX_AUDIO_SECONDS = 21

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    private val ID = Regex("^[A-Za-z0-9_-]{22,64}$")
    private val DB_URL = Regex("^https://[a-z0-9-]+(\\.[a-z0-9-]+)?\\.(firebaseio\\.com|firebasedatabase\\.app)/?$")
    private val PROJECT_ID = Regex("^[a-z][a-z0-9-]{4,28}[a-z0-9]$")

    /** 24 random URL-safe characters (144 bits). Used for the TV id and one-time codes. */
    fun newId(random: SecureRandom = SecureRandom()): String =
        buildString { repeat(24) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }

    fun isValidId(value: String?): Boolean = value != null && ID.matches(value)

    fun isValidDbUrl(value: String?): Boolean = value != null && DB_URL.matches(value)

    fun isValidProjectId(value: String?): Boolean = value != null && PROJECT_ID.matches(value)

    /** The phone page lives on the project's default Firebase Hosting site. */
    fun hostingUrl(projectId: String): String = "https://$projectId.web.app"

    fun pairingUrl(projectId: String, tvId: String, code: String, databaseUrl: String): String =
        hostingUrl(projectId) + "/#tv=$tvId&c=$code&db=" + URLEncoder.encode(databaseUrl.trimEnd('/'), "UTF-8")

    fun parse(raw: Map<String, Any?>, serverNow: Long): ParseResult {
        val from = raw["from"] as? String ?: return ParseResult.Invalid("no sender")
        val createdAt = (raw["createdAt"] as? Number)?.toLong() ?: return ParseResult.Invalid("no time")
        if (serverNow - createdAt > STALE_MS) return ParseResult.Stale
        val value = raw["value"] as? String
        val command: CompanionCommand = when (raw["type"]) {
            "text" -> CompanionProtocol.cleanText(value)?.let { CompanionCommand.Text(it) }
            "key" -> CompanionProtocol.parseKey(value)?.let { CompanionCommand.Key(it) }
            "link" -> CompanionProtocol.parseYouTube(value)?.let { CompanionCommand.OpenYouTube(it) }
            "audio" -> (raw["audio"] as? String)
                ?.takeIf { it.length <= MAX_AUDIO_BASE64 }
                ?.let(::decodeBase64)
                ?.takeIf(::isSpeechWav)
                ?.let { CompanionCommand.Audio(it) }
            else -> return ParseResult.Invalid("unknown type")
        } ?: return ParseResult.Invalid("bad value")
        return ParseResult.Ok(InboxMessage(from, createdAt, command))
    }

    /**
     * True for a 16-bit mono PCM WAV of at most [MAX_AUDIO_SECONDS], the only audio the phone page
     * makes. Anything else is refused before it reaches Gemini.
     */
    fun isSpeechWav(bytes: ByteArray): Boolean {
        if (bytes.size < 44) return false
        fun ascii(at: Int, text: String) = text.indices.all { bytes[at + it].toInt().toChar() == text[it] }
        fun u16(at: Int) = (bytes[at].toInt() and 0xff) or ((bytes[at + 1].toInt() and 0xff) shl 8)
        fun u32(at: Int) = u16(at).toLong() or (u16(at + 2).toLong() shl 16)
        if (!ascii(0, "RIFF") || !ascii(8, "WAVE") || !ascii(12, "fmt ") || !ascii(36, "data")) return false
        if (u16(20) != 1 || u16(22) != 1 || u16(34) != 16) return false
        val rate = u32(24)
        if (rate !in 8_000L..48_000L) return false
        val dataSize = u32(40)
        if (dataSize <= 0 || dataSize > bytes.size - 44L) return false
        return dataSize <= rate * 2 * MAX_AUDIO_SECONDS
    }

    /** Standard base64 (java.util.Base64 needs API 26; this app supports API 24). Null when malformed. */
    fun decodeBase64(text: String): ByteArray? {
        val clean = text.trimEnd('=')
        if (clean.length % 4 == 1) return null
        val out = ByteArray(clean.length * 3 / 4)
        var buffer = 0
        var bits = 0
        var index = 0
        for (c in clean) {
            val v = when (c) {
                in 'A'..'Z' -> c - 'A'
                in 'a'..'z' -> c - 'a' + 26
                in '0'..'9' -> c - '0' + 52
                '+' -> 62
                '/' -> 63
                else -> return null
            }
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[index++] = (buffer shr bits).toByte()
            }
        }
        return if (index == out.size) out else out.copyOf(index)
    }
}
