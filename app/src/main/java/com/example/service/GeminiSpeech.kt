package com.example.service

import android.content.Context
import android.util.Log
import com.example.data.api.GeminiService
import com.example.data.live.SpeechPace
import com.example.data.live.VoiceSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException

/** Spoken audio from Gemini: 16-bit mono PCM at [sampleRate]. */
class SpokenAudio(val pcm: ByteArray, val sampleRate: Int)

/**
 * Reads text aloud with Gemini 3.8 Flash TTS, which lists Halh Mongolian. Used for text answers
 * when the TV has no Mongolian voice of its own (most don't). Every call is billed by Google.
 */
@OptIn(PublicPreviewAPI::class)
object GeminiSpeech {
    private const val TAG = "GeminiSpeech"
    const val MODEL_TTS = "gemini-3.8-flash-tts"
    private const val MAX_CHARS = 600

    suspend fun synthesize(context: Context, text: String, settings: VoiceSettings): SpokenAudio? {
        if (!GeminiService.isConfigured(context) || text.isBlank()) return null
        return try {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = MODEL_TTS,
                generationConfig = generationConfig {
                    responseModalities = listOf(ResponseModality.AUDIO)
                    speechConfig = SpeechConfig(voice = Voice(settings.voice))
                }
            )
            val response = model.generateContent(prompt(text.take(MAX_CHARS), settings.pace))
            val part = response.inlineDataParts.firstOrNull() ?: return null
            SpokenAudio(part.inlineData, sampleRateOf(part.mimeType))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini TTS failed", e)
            null
        }
    }

    fun prompt(text: String, pace: SpeechPace): String =
        "${pace.instruction} Дараах текстийг яг байгаагаар нь, Халх монгол дуудлагаар чанга унш:\n$text"

    /** Reads the rate from a mime type such as "audio/L16;codec=pcm;rate=24000". */
    fun sampleRateOf(mimeType: String): Int =
        Regex("rate=(\\d+)").find(mimeType)?.groupValues?.get(1)?.toIntOrNull() ?: 24000

    /** True when the text is mostly Cyrillic, i.e. Mongolian rather than English. */
    fun looksMongolian(text: String): Boolean {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return false
        val cyrillic = letters.count { Character.UnicodeBlock.of(it) == Character.UnicodeBlock.CYRILLIC }
        return cyrillic * 2 >= letters.length
    }
}
