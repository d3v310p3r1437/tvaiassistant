package com.example.service

import com.example.service.audio.SilenceDetector
import com.example.service.audio.WavEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AudioUtilsTest {

    @Test
    fun wavHeader_isValid() {
        val pcm = ByteArray(3200) { 1 }
        val wav = WavEncoder.encode(pcm, 16000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))
        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcm.size, buf.getInt(4))
        assertEquals(16000, buf.getInt(24))
        assertEquals(32000, buf.getInt(28))
        assertEquals(pcm.size, buf.getInt(40))
    }

    @Test
    fun silenceDetector_endsAfterSpeechThenSilence() {
        val d = SilenceDetector()
        repeat(3) { assertEquals(SilenceDetector.State.LISTENING, d.onFrame(100.0)) } // calibration
        repeat(10) { assertEquals(SilenceDetector.State.LISTENING, d.onFrame(3000.0)) } // speech
        assertTrue(d.heardSpeech)
        var state = SilenceDetector.State.LISTENING
        var frames = 0
        while (state == SilenceDetector.State.LISTENING && frames < 50) {
            state = d.onFrame(100.0)
            frames++
        }
        assertEquals(SilenceDetector.State.DONE_SPEECH, state)
        assertEquals(12, frames)
    }

    @Test
    fun silenceDetector_givesUpWhenNobodySpeaks() {
        val d = SilenceDetector()
        var state = SilenceDetector.State.LISTENING
        var frames = 0
        while (state == SilenceDetector.State.LISTENING) {
            state = d.onFrame(50.0)
            frames++
        }
        assertEquals(SilenceDetector.State.DONE_NO_SPEECH, state)
        assertFalse(d.heardSpeech)
        assertEquals(50, frames)
    }

    @Test
    fun rms() {
        assertEquals(0.0, SilenceDetector.rms(ShortArray(0)), 0.0)
        assertEquals(1000.0, SilenceDetector.rms(shortArrayOf(1000, -1000, 1000, -1000)), 0.001)
    }

    @Test
    fun speechText_isCleaned() {
        assertEquals("Сайн байна уу", TextToSpeechManager.cleanForSpeech("**Сайн**  байна `уу`"))
        assertEquals("холбоос энд", TextToSpeechManager.cleanForSpeech("[холбоос](https://x.y) энд"))
    }
}
