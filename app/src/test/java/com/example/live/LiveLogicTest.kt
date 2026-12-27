package com.example.live

import com.example.data.live.LatencyStats
import com.example.data.live.LivePrompt
import com.example.data.live.ReconnectPolicy
import com.example.data.live.SpeechPace
import com.example.data.live.TurnTracker
import com.example.data.live.VoiceCatalog
import com.example.service.GeminiSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveLogicTest {

    @Test
    fun voiceCatalog_hasThirtyVoicesAndCycles() {
        assertEquals(30, VoiceCatalog.voices.size)
        assertEquals(30, VoiceCatalog.voices.toSet().size)
        assertTrue(VoiceCatalog.isKnown(VoiceCatalog.DEFAULT))
        assertEquals("Kore", VoiceCatalog.next("Puck"))
        assertEquals("Puck", VoiceCatalog.next("Zubenelgenubi"))
        assertEquals("Puck", VoiceCatalog.next("Unknown"))
    }

    @Test
    fun pace_cycles() {
        assertEquals(SpeechPace.NORMAL, SpeechPace.SLOW.next())
        assertEquals(SpeechPace.SLOW, SpeechPace.FAST.next())
        assertTrue(SpeechPace.SLOW.androidRate < SpeechPace.FAST.androidRate)
    }

    @Test
    fun reconnectPolicy_backsOffThenGivesUp_andResetsOnSuccess() {
        val p = ReconnectPolicy(maxAttempts = 3, baseDelayMs = 100)
        assertEquals(100L, p.nextDelayMs())
        assertEquals(200L, p.nextDelayMs())
        assertEquals(400L, p.nextDelayMs())
        assertNull(p.nextDelayMs())
        p.onConnected()
        assertEquals(100L, p.nextDelayMs())
    }

    @Test
    fun turnTracker_measuresFromEndOfSpeechToFirstAudio() {
        var now = 0L
        val t = TurnTracker { now }
        now = 1000; t.onUserSpeechFrame()
        now = 1500; t.onUserSpeechFrame()
        t.onInputTranscript("дууг ")
        t.onInputTranscript("30 болго")
        now = 2300; t.onAssistantAudio()
        now = 2600; t.onAssistantAudio()
        now = 2700; t.onUserSpeechFrame() // echo while the assistant talks does not move the end
        t.onOutputTranscript("Дууг 30 хувь болголоо.")
        assertEquals(800L, t.latencyMs)
        assertEquals("дууг 30 болго", t.userTranscript)
        assertEquals("Дууг 30 хувь болголоо.", t.assistantTranscript)
        t.reset()
        assertNull(t.latencyMs)
        assertEquals("", t.userTranscript)
    }

    @Test
    fun turnTracker_noLatencyWithoutUserSpeech() {
        val t = TurnTracker { 5L }
        t.onAssistantAudio()
        assertNull(t.latencyMs)
    }

    @Test
    fun latencyStats() {
        val s = LatencyStats()
        assertNull(s.averageMs)
        s.add(1000); s.add(2000)
        assertEquals(1500L, s.averageMs)
        assertEquals(2000L, s.lastMs)
        repeat(60) { s.add(10) }
        assertEquals(50, s.count)
    }

    @Test
    fun livePrompt_asksForMongolianAndHonesty() {
        val p = LivePrompt.build(SpeechPace.SLOW)
        assertTrue(p.contains("монголоор"))
        assertTrue(p.contains(SpeechPace.SLOW.instruction))
        assertTrue(p.contains("ok=false"))
    }

    @Test
    fun geminiSpeech_helpers() {
        assertEquals(24000, GeminiSpeech.sampleRateOf("audio/L16;codec=pcm;rate=24000"))
        assertEquals(16000, GeminiSpeech.sampleRateOf("audio/L16;rate=16000"))
        assertEquals(24000, GeminiSpeech.sampleRateOf("audio/pcm"))
        assertTrue(GeminiSpeech.looksMongolian("Дууг 30 хувь болголоо."))
        assertFalse(GeminiSpeech.looksMongolian("Volume set to 30 percent."))
        assertFalse(GeminiSpeech.looksMongolian("123"))
        assertTrue(GeminiSpeech.prompt("Сайн уу", SpeechPace.FAST).endsWith("Сайн уу"))
    }
}
