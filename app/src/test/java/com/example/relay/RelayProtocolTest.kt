package com.example.relay

import com.example.companion.CompanionCommand
import com.example.companion.RemoteKey
import com.example.companion.YouTubeTarget
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.random.Random

class RelayProtocolTest {
    private val now = 50_000_000L

    private fun wav(seconds: Double, rate: Int = 16_000, channels: Int = 1, bits: Int = 16): ByteArray {
        val dataSize = (seconds * rate * channels * bits / 8).toInt()
        val b = ByteBuffer.allocate(44 + dataSize).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + dataSize).put("WAVE".toByteArray()).put("fmt ".toByteArray())
        b.putInt(16).putShort(1).putShort(channels.toShort()).putInt(rate).putInt(rate * channels * bits / 8)
        b.putShort((channels * bits / 8).toShort()).putShort(bits.toShort()).put("data".toByteArray()).putInt(dataSize)
        return b.array()
    }

    private fun msg(type: String, vararg extra: Pair<String, Any?>) =
        mapOf("from" to "phone", "type" to type, "createdAt" to now - 1000) + extra

    @Test
    fun idsAreLongRandomAndUrlSafe() {
        val ids = (1..200).map { RelayProtocol.newId() }.toSet()
        assertEquals(200, ids.size)
        assertTrue(ids.all { RelayProtocol.isValidId(it) && it.length == 24 })
        assertFalse(RelayProtocol.isValidId("short"))
        assertFalse(RelayProtocol.isValidId("a".repeat(30) + "/"))
    }

    @Test
    fun pairingUrlPointsAtTheProjectsHostingSite() {
        val url = RelayProtocol.pairingUrl(
            "tv-helper-123", "T".repeat(24), "C".repeat(24), "https://tv-helper-123-default-rtdb.asia-southeast1.firebasedatabase.app/"
        )
        assertEquals(
            "https://tv-helper-123.web.app/#tv=${"T".repeat(24)}&c=${"C".repeat(24)}" +
                "&db=https%3A%2F%2Ftv-helper-123-default-rtdb.asia-southeast1.firebasedatabase.app",
            url
        )
    }

    @Test
    fun onlyRealtimeDatabaseUrlsAndProjectIdsPass() {
        assertTrue(RelayProtocol.isValidDbUrl("https://demo-default-rtdb.firebaseio.com"))
        assertTrue(RelayProtocol.isValidDbUrl("https://demo-default-rtdb.europe-west1.firebasedatabase.app/"))
        assertFalse(RelayProtocol.isValidDbUrl("http://demo-default-rtdb.firebaseio.com"))
        assertFalse(RelayProtocol.isValidDbUrl("https://demo.firebaseio.com.evil.example"))
        assertTrue(RelayProtocol.isValidProjectId("tv-helper-123"))
        assertFalse(RelayProtocol.isValidProjectId("Bad_Project"))
        assertFalse(RelayProtocol.isValidProjectId(null))
    }

    @Test
    fun parsesEachKindOfMessage() {
        val text = RelayProtocol.parse(msg("text", "value" to "  дууг 30 болго "), now) as ParseResult.Ok
        assertEquals(CompanionCommand.Text("дууг 30 болго"), text.message.command)
        assertEquals("phone", text.message.from)
        val key = RelayProtocol.parse(msg("key", "value" to "mute"), now) as ParseResult.Ok
        assertEquals(CompanionCommand.Key(RemoteKey.MUTE), key.message.command)
        val link = RelayProtocol.parse(msg("link", "value" to "https://youtu.be/dQw4w9WgXcQ"), now) as ParseResult.Ok
        assertEquals(CompanionCommand.OpenYouTube(YouTubeTarget.Video("dQw4w9WgXcQ")), link.message.command)
        val clip = wav(2.0)
        val audio = RelayProtocol.parse(msg("audio", "audio" to Base64.getEncoder().encodeToString(clip)), now) as ParseResult.Ok
        assertArrayEquals(clip, (audio.message.command as CompanionCommand.Audio).wav)
    }

    @Test
    fun refusesBadOrOldMessages() {
        assertTrue(RelayProtocol.parse(msg("text", "value" to "x") + ("createdAt" to now - RelayProtocol.STALE_MS - 1), now) is ParseResult.Stale)
        assertTrue(RelayProtocol.parse(msg("shell", "value" to "rm"), now) is ParseResult.Invalid)
        assertTrue(RelayProtocol.parse(msg("link", "value" to "https://evil.example/watch?v=dQw4w9WgXcQ"), now) is ParseResult.Invalid)
        assertTrue(RelayProtocol.parse(msg("key", "value" to "POWER_OFF"), now) is ParseResult.Invalid)
        assertTrue(RelayProtocol.parse(msg("text", "value" to "   "), now) is ParseResult.Invalid)
        assertTrue(RelayProtocol.parse(mapOf("type" to "text", "value" to "x", "createdAt" to now), now) is ParseResult.Invalid)
        assertTrue(RelayProtocol.parse(msg("audio", "audio" to "not base64!"), now) is ParseResult.Invalid)
        val mp3ish = Base64.getEncoder().encodeToString(ByteArray(200) { 1 })
        assertTrue(RelayProtocol.parse(msg("audio", "audio" to mp3ish), now) is ParseResult.Invalid)
    }

    @Test
    fun acceptsOnlyShortMono16BitWav() {
        assertTrue(RelayProtocol.isSpeechWav(wav(1.0)))
        assertTrue(RelayProtocol.isSpeechWav(wav(20.0)))
        assertFalse(RelayProtocol.isSpeechWav(wav(25.0)))
        assertFalse(RelayProtocol.isSpeechWav(wav(1.0, channels = 2)))
        assertFalse(RelayProtocol.isSpeechWav(wav(1.0, bits = 8)))
        assertFalse(RelayProtocol.isSpeechWav(wav(1.0, rate = 96_000)))
        assertFalse(RelayProtocol.isSpeechWav(wav(1.0).copyOf(100)))
        assertFalse(RelayProtocol.isSpeechWav(ByteArray(10)))
    }

    @Test
    fun base64DecoderMatchesTheJdk() {
        val random = Random(7)
        repeat(50) { size ->
            val bytes = random.nextBytes(size * 7)
            assertArrayEquals(bytes, RelayProtocol.decodeBase64(Base64.getEncoder().encodeToString(bytes)))
        }
        assertNull(RelayProtocol.decodeBase64("abc*"))
        assertNull(RelayProtocol.decodeBase64("a"))
    }
}
