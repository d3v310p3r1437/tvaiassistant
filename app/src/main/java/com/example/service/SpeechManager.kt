package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.api.GeminiService
import com.example.service.audio.SilenceDetector
import com.example.service.audio.WavEncoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Listens for one spoken command at a time.
 *
 * It uses the TV's own speech recognizer when that supports the chosen language. When the TV has
 * no recognizer, or the recognizer reports that Mongolian is not supported, it records the command
 * itself and asks Gemini to write it down instead.
 *
 * It never starts listening on its own and never listens while [isTtsSpeaking] is true.
 */
class SpeechManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val isTtsSpeaking: () -> Boolean = { false }
) {
    private val TAG = "SpeechManager"

    enum class Engine { SYSTEM, GEMINI_TRANSCRIPTION }

    private var speechRecognizer: SpeechRecognizer? = null
    private var recordingJob: Job? = null

    /** Languages the system recognizer refused; those go straight to Gemini next time. */
    private val unsupportedBySystem = mutableSetOf<String>()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isTranscribing = MutableStateFlow(false)
    val isTranscribing: StateFlow<Boolean> = _isTranscribing.asStateFlow()

    private val _audioRms = MutableStateFlow(0f)
    val audioRms: StateFlow<Float> = _audioRms.asStateFlow()

    private val _transcribedText = MutableStateFlow("")
    val transcribedText: StateFlow<String> = _transcribedText.asStateFlow()

    private val _speechError = MutableStateFlow<String?>(null)
    val speechError: StateFlow<String?> = _speechError.asStateFlow()

    private val _activeEngine = MutableStateFlow<Engine?>(null)
    val activeEngine: StateFlow<Engine?> = _activeEngine.asStateFlow()

    /** When true, always record and let Gemini transcribe, even if the TV has a recognizer. */
    var preferGeminiTranscription: Boolean = false

    /** Called with the recognized text. */
    var onResultListener: ((String) -> Unit)? = null

    /** Called when a listening attempt ended without text. */
    var onNoResultListener: (() -> Unit)? = null

    private var currentLanguage: String = "mn-MN"

    private fun systemRecognizerAvailable(): Boolean =
        try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (e: Exception) {
            false
        }

    fun engineFor(language: String): Engine =
        if (!preferGeminiTranscription && systemRecognizerAvailable() && language !in unsupportedBySystem) Engine.SYSTEM
        else Engine.GEMINI_TRANSCRIPTION

    fun startListening(language: String = "mn-MN") {
        currentLanguage = language
        if (isTtsSpeaking()) {
            Log.d(TAG, "Not listening while the TV is speaking.")
            return
        }
        if (_isListening.value || _isTranscribing.value) return

        val hasPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) {
            _speechError.value = "Микрофоны зөвшөөрөл шаардлагатай."
            onNoResultListener?.invoke()
            return
        }

        _transcribedText.value = ""
        _speechError.value = null
        when (engineFor(language)) {
            Engine.SYSTEM -> startSystemRecognizer(language)
            Engine.GEMINI_TRANSCRIPTION -> startGeminiRecording(language)
        }
    }

    private fun startSystemRecognizer(language: String) {
        try {
            if (speechRecognizer == null) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createListener())
                }
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
                putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, language)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _activeEngine.value = Engine.SYSTEM
            _isListening.value = true
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "System recognizer failed to start; using Gemini transcription", e)
            unsupportedBySystem += language
            _isListening.value = false
            startGeminiRecording(language)
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() {}

        override fun onRmsChanged(rmsdB: Float) {
            _audioRms.value = ((rmsdB + 2f) / 12f).coerceIn(0.1f, 1.0f)
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _audioRms.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _audioRms.value = 0f
            _activeEngine.value = null
            if (error == ERROR_LANGUAGE_NOT_SUPPORTED || error == ERROR_LANGUAGE_UNAVAILABLE) {
                // This TV cannot recognize the language: record ourselves and let Gemini transcribe.
                Log.i(TAG, "System recognizer does not support $currentLanguage; switching to Gemini.")
                unsupportedBySystem += currentLanguage
                startGeminiRecording(currentLanguage)
                return
            }
            _speechError.value = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "Яриа сонсогдсонгүй. Дахин оролдоно уу."
                SpeechRecognizer.ERROR_AUDIO -> "Микрофоны алдаа гарлаа."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Сүлжээний алдаа гарлаа."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Микрофон завгүй байна."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Микрофоны зөвшөөрөл шаардлагатай."
                else -> "Дуу танихад алдаа гарлаа ($error)."
            }
            onNoResultListener?.invoke()
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _audioRms.value = 0f
            _activeEngine.value = null
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            deliver(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            if (!partial.isNullOrBlank()) _transcribedText.value = partial
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    @SuppressLint("MissingPermission") // checked in startListening
    private fun startGeminiRecording(language: String) {
        if (!GeminiService.isConfigured(context)) {
            _speechError.value =
                "Энэ ТВ-д $language дуу таних систем алга, Gemini-ээр бичүүлэхэд Firebase тохиргоо хэрэгтэй."
            onNoResultListener?.invoke()
            return
        }
        recordingJob?.cancel()
        recordingJob = scope.launch {
            _activeEngine.value = Engine.GEMINI_TRANSCRIPTION
            _isListening.value = true
            val wav = withContext(Dispatchers.IO) { recordCommand() }
            _isListening.value = false
            _audioRms.value = 0f
            if (wav == null) {
                _activeEngine.value = null
                if (_speechError.value == null) _speechError.value = "Яриа сонсогдсонгүй. Дахин оролдоно уу."
                onNoResultListener?.invoke()
                return@launch
            }
            _isTranscribing.value = true
            val text = GeminiService.transcribe(context, wav, language)
            _isTranscribing.value = false
            _activeEngine.value = null
            if (text == null) {
                _speechError.value = "Яриаг бичиж чадсангүй. Дахин оролдоно уу."
                onNoResultListener?.invoke()
            } else {
                deliver(text)
            }
        }
    }

    /** Records until the speaker stops. Returns a WAV file, or null when no speech was heard. */
    @SuppressLint("MissingPermission")
    private suspend fun recordCommand(): ByteArray? = withContext(Dispatchers.IO) {
        val minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) {
            _speechError.value = "Микрофон нээгдсэнгүй."
            return@withContext null
        }
        val frameSamples = SAMPLE_RATE / 10 // 100 ms
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, frameSamples * 2 * 4)
            )
        } catch (e: Exception) {
            Log.e(TAG, "AudioRecord failed", e)
            null
        }
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder?.release()
            _speechError.value = "Микрофон нээгдсэнгүй."
            return@withContext null
        }

        val detector = SilenceDetector()
        val pcm = ByteArrayOutputStream()
        val frame = ShortArray(frameSamples)
        val bytes = ByteArray(frameSamples * 2)
        try {
            recorder.startRecording()
            while (isActive) {
                var read = 0
                while (read < frameSamples && isActive) {
                    val n = recorder.read(frame, read, frameSamples - read)
                    if (n <= 0) break
                    read += n
                }
                if (read <= 0) break
                for (i in 0 until read) {
                    bytes[i * 2] = (frame[i].toInt() and 0xFF).toByte()
                    bytes[i * 2 + 1] = ((frame[i].toInt() shr 8) and 0xFF).toByte()
                }
                pcm.write(bytes, 0, read * 2)
                val rms = SilenceDetector.rms(frame, read)
                _audioRms.value = (rms / 4000.0).toFloat().coerceIn(0.1f, 1f)
                when (detector.onFrame(rms)) {
                    SilenceDetector.State.LISTENING -> Unit
                    SilenceDetector.State.DONE_SPEECH -> break
                    SilenceDetector.State.DONE_NO_SPEECH -> return@withContext null
                }
            }
        } finally {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
        }
        if (!detector.heardSpeech) null else WavEncoder.encode(pcm.toByteArray(), SAMPLE_RATE)
    }

    private fun deliver(text: String) {
        val clean = text.trim()
        if (clean.isBlank()) {
            _speechError.value = "Яриа сонсогдсонгүй. Дахин оролдоно уу."
            onNoResultListener?.invoke()
            return
        }
        _transcribedText.value = clean
        onResultListener?.invoke(clean)
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping speech listening", e)
        }
        recordingJob?.cancel()
        recordingJob = null
        _isListening.value = false
        _isTranscribing.value = false
        _activeEngine.value = null
        _audioRms.value = 0f
    }

    fun destroy() {
        stopListening()
        try {
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.e(TAG, "Error destroying speech recognizer", e)
        }
        speechRecognizer = null
    }

    companion object {
        private const val SAMPLE_RATE = 16000

        // SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE (API 31).
        const val ERROR_LANGUAGE_NOT_SUPPORTED = 12
        const val ERROR_LANGUAGE_UNAVAILABLE = 13
    }
}
