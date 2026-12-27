package com.example.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.data.live.VoiceSettings
import com.example.service.audio.PcmPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Speaks answers aloud. [isSpeaking] lets the microphone code wait until the TV has finished
 * talking, so the assistant never hears its own voice as a new command.
 *
 * Most TVs have no Mongolian voice. Then, when [scope] is given, [useGeminiVoice] is on and
 * Firebase is set up, Mongolian text is read by Gemini 3.8 Flash TTS instead of the system engine.
 */
class TextToSpeechManager(
    context: Context,
    private val scope: CoroutineScope? = null
) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private var geminiJob: Job? = null
    private var geminiPlayer: PcmPlayer? = null
    private var geminiUtteranceId: String? = null

    /** Voice and pace used for Gemini speech and the system engine's rate. */
    @Volatile
    var voiceSettings: VoiceSettings = VoiceSettings()
        set(value) {
            field = value
            try {
                tts?.setSpeechRate(value.pace.androidRate)
            } catch (_: Exception) {
            }
        }

    /** Read Mongolian with Gemini when the TV has no Mongolian voice. */
    @Volatile
    var useGeminiVoice: Boolean = true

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
            engine.setSpeechRate(voiceSettings.pace.androidRate)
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
        val clean = cleanForSpeech(text)
        stopGemini()
        val speechScope = scope
        if (speechScope != null && useGeminiVoice && !hasMongolianVoice && GeminiSpeech.looksMongolian(clean)) {
            speakWithGemini(speechScope, clean, onDone)
            return
        }
        speakWithEngine(clean, onDone)
    }

    private fun speakWithGemini(speechScope: CoroutineScope, clean: String, onDone: (() -> Unit)?) {
        val id = "gemini_${System.nanoTime()}"
        geminiUtteranceId = id
        synchronized(doneCallbacks) { doneCallbacks[id] = onDone ?: {} }
        _isSpeaking.value = true
        geminiJob = speechScope.launch {
            val audio = GeminiSpeech.synthesize(appContext, clean, voiceSettings)
            if (audio == null) {
                // Gemini could not read it: fall back to the system voice.
                synchronized(doneCallbacks) { doneCallbacks.remove(id) }
                geminiUtteranceId = null
                speakWithEngine(clean, onDone)
                return@launch
            }
            val player = PcmPlayer(speechScope, audio.sampleRate)
            geminiPlayer = player
            player.onDrained = {
                player.stop()
                if (geminiPlayer === player) geminiPlayer = null
                if (geminiUtteranceId == id) geminiUtteranceId = null
                finished(id)
            }
            player.start()
            player.enqueue(audio.pcm)
        }
    }

    private fun stopGemini() {
        geminiJob?.cancel()
        geminiJob = null
        geminiPlayer?.let {
            it.onDrained = null
            it.stop()
        }
        geminiPlayer = null
        // Release whoever was waiting for the cancelled Gemini speech to end.
        geminiUtteranceId?.let { finished(it) }
        geminiUtteranceId = null
    }

    private fun speakWithEngine(clean: String, onDone: (() -> Unit)?) {
        val engine = tts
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
        stopGemini()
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
        stopGemini()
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
