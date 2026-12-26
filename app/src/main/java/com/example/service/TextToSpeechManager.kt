package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

class TextToSpeechManager(context: Context) : TextToSpeech.OnInitListener {
    private val TAG = "TextToSpeechManager"
    private var tts: TextToSpeech? = null
    private var isInitialized = false

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            isInitialized = true
            tts?.let { engine ->
                // Try Mongolian locale, fallback to English or Default
                val mnLocale = Locale.forLanguageTag("mn-MN")
                val result = engine.setLanguage(mnLocale)
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    engine.language = Locale.getDefault()
                }
                engine.setPitch(1.0f)
                engine.setSpeechRate(0.95f)
            }
        } else {
            Log.e(TAG, "TextToSpeech initialization error status: $status")
        }
    }

    fun speak(text: String, queueMode: Int = TextToSpeech.QUEUE_FLUSH) {
        if (!isInitialized || tts == null) {
            Log.w(TAG, "TTS is not yet initialized")
            return
        }

        try {
            // Clean markdown or asterisks before speaking
            val cleanText = text
                .replace("*", "")
                .replace("#", "")
                .replace("`", "")
                .replace(Regex("\\[.*?\\]"), "")
                .trim()

            tts?.speak(cleanText, queueMode, null, "TV_AI_SPEECH_${System.currentTimeMillis()}")
        } catch (e: Exception) {
            Log.e(TAG, "Error during TTS speak", e)
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {}
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
            tts = null
            isInitialized = false
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS", e)
        }
    }
}
