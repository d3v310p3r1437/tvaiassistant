package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class SpeechManager(private val context: Context) {
    private val TAG = "SpeechManager"

    private var speechRecognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _audioRms = MutableStateFlow(0f)
    val audioRms: StateFlow<Float> = _audioRms.asStateFlow()

    private val _transcribedText = MutableStateFlow("")
    val transcribedText: StateFlow<String> = _transcribedText.asStateFlow()

    private val _speechError = MutableStateFlow<String?>(null)
    val speechError: StateFlow<String?> = _speechError.asStateFlow()

    var onResultListener: ((String) -> Unit)? = null
    var isContinuousListening: Boolean = false
    private var consecutiveErrorCount = 0
    private var currentLanguage: String = "mn-MN"
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    init {
        try {
            if (SpeechRecognizer.isRecognitionAvailable(context)) {
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                    setRecognitionListener(createListener())
                }
            } else {
                Log.w(TAG, "Speech recognition is not natively available on this Android TV OS build.")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize SpeechRecognizer", e)
        }
    }

    private fun createListener(): RecognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
            _speechError.value = null
            consecutiveErrorCount = 0
        }

        override fun onBeginningOfSpeech() {
            _isListening.value = true
            consecutiveErrorCount = 0
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize RMS dB to a 0.0 - 1.0 range for UI animation
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.1f, 1.0f)
            _audioRms.value = normalized
        }

        override fun onBufferReceived(buffer: ByteArray?) {}

        override fun onEndOfSpeech() {
            _isListening.value = false
            _audioRms.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _audioRms.value = 0f
            consecutiveErrorCount++

            val message = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> "Яриа тодорхойгүй байна. Дахин оролдоно уу."
                SpeechRecognizer.ERROR_AUDIO -> "Микрофоны аудио алдаа."
                SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Сүлжээний алдаа."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Микрофон ачаалалтай байна."
                else -> "Дуу танихад алдаа гарлаа ($error)."
            }
            _speechError.value = message

            // Prevent infinite crash loops: stop continuous retrying after 3 consecutive errors
            if (isContinuousListening) {
                if (consecutiveErrorCount > 3) {
                    Log.w(TAG, "Continuous listening paused after 3 consecutive recognition errors.")
                    isContinuousListening = false
                    return
                }

                val backoffMs = (consecutiveErrorCount * 1200L).coerceAtLeast(1000L)
                mainHandler.postDelayed({
                    if (isContinuousListening && !_isListening.value) {
                        startListening(currentLanguage)
                    }
                }, backoffMs)
            }
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _audioRms.value = 0f
            consecutiveErrorCount = 0

            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val result = matches?.firstOrNull() ?: ""
            if (result.isNotBlank()) {
                _transcribedText.value = result
                onResultListener?.invoke(result)
            }
            if (isContinuousListening) {
                mainHandler.postDelayed({
                    if (isContinuousListening && !_isListening.value) {
                        startListening(currentLanguage)
                    }
                }, 1200)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val partial = matches?.firstOrNull() ?: ""
            if (partial.isNotBlank()) {
                _transcribedText.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    fun startListening(language: String = "mn-MN") {
        currentLanguage = language

        // Verify audio recording permission before invoking system recognizer
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            _isListening.value = false
            _speechError.value = "Микрофоны зөвшөөрөл шаардлагатай."
            Log.w(TAG, "startListening aborted: RECORD_AUDIO permission missing.")
            return
        }

        try {
            if (speechRecognizer == null) {
                if (SpeechRecognizer.isRecognitionAvailable(context)) {
                    speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                        setRecognitionListener(createListener())
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create SpeechRecognizer instance", e)
            _speechError.value = "Микрофон үүсгэхэд алдаа гарлаа."
            _isListening.value = false
            return
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, language)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        try {
            _transcribedText.value = ""
            _speechError.value = null
            _isListening.value = true
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error starting speech listening", e)
            _isListening.value = false
            _speechError.value = "Микрофон эхлүүлэхэд алдаа: ${e.message}"
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
            _isListening.value = false
            _audioRms.value = 0f
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping speech listening", e)
        }
    }

    fun simulateVoiceCommand(commandText: String) {
        _transcribedText.value = commandText
        _isListening.value = false
        _audioRms.value = 0.8f
        onResultListener?.invoke(commandText)
    }

    fun destroy() {
        try {
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (e: Exception) {
            Log.e(TAG, "Error destroying speech recognizer", e)
        }
    }
}
