package com.example.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Wraps the system text-to-speech engine. [isSpeaking] lets the microphone code wait until the TV
 * has finished talking, so the assistant never hears its own voice as a new command.
 */
class TextToSpeechManager(context: Context) : TextToSpeech.OnInitListener {
    private val TAG = "TextToSpeechManager"
    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private val doneCallbacks = mutableMapOf<String, () -> Unit>()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    /** True when the engine has a Mongolian voice installed. */
    var hasMongolianVoice: Boolean = false
        private set

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            Log.e(TAG, "TextToSpeech initialization error status: $status")
            return
        }
        isInitialized = true
        tts?.let { engine ->
            val result = engine.setLanguage(Locale.forLanguageTag("mn-MN"))
            hasMongolianVoice = result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED
            if (!hasMongolianVoice) {
                Log.w(TAG, "No Mongolian TTS voice on this device; using the default voice.")
                engine.language = Locale.getDefault()
            }
            engine.setSpeechRate(0.95f)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) = finished(utteranceId)

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) = finished(utteranceId)

                override fun onError(utteranceId: String?, errorCode: Int) = finished(utteranceId)

                override fun onStop(utteranceId: String?, interrupted: Boolean) = finished(utteranceId)
            })
        }
    }

    private fun finished(utteranceId: String?) {
        val callback = synchronized(doneCallbacks) { utteranceId?.let { doneCallbacks.remove(it) } }
        val stillQueued = synchronized(doneCallbacks) { doneCallbacks.isNotEmpty() }
        if (!stillQueued) _isSpeaking.value = false
        callback?.let { mainHandler.post(it) }
    }

    /**
     * Speaks [text]. [onDone] runs on the main thread when speaking ends, fails, or when TTS is not
     * available at all, so callers can always rely on it to continue.
     */
    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val engine = tts
        val clean = cleanForSpeech(text)
        if (!isInitialized || engine == null || clean.isBlank()) {
            onDone?.let { mainHandler.post(it) }
            return
        }
        val id = "tv_ai_${System.nanoTime()}"
        // QUEUE_FLUSH stops earlier speech; its callbacks still fire through onStop.
        synchronized(doneCallbacks) { doneCallbacks[id] = onDone ?: {} }
        _isSpeaking.value = true
        val status = try {
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, id)
        } catch (e: Exception) {
            Log.e(TAG, "Error during TTS speak", e)
            TextToSpeech.ERROR
        }
        if (status != TextToSpeech.SUCCESS) finished(id)
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        val pending = synchronized(doneCallbacks) {
            val all = doneCallbacks.values.toList()
            doneCallbacks.clear()
            all
        }
        _isSpeaking.value = false
        pending.forEach { mainHandler.post(it) }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down TTS", e)
        }
        tts = null
        isInitialized = false
        synchronized(doneCallbacks) { doneCallbacks.clear() }
        _isSpeaking.value = false
    }

    companion object {
        fun cleanForSpeech(text: String): String = text
            .replace(Regex("[*#`_>]"), "")
            .replace(Regex("\\[(.*?)]\\(.*?\\)"), "$1")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
