package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.api.GeminiService
import com.example.data.api.WeatherResult
import com.example.data.api.WeatherService
import com.example.data.assistant.AssistantEngine
import com.example.data.assistant.ModelRouter
import com.example.data.model.AiThinkingResponse
import com.example.data.model.AssistantActionType
import com.example.data.model.QuickVoiceCommand
import com.example.data.model.WeatherInfo
import com.example.service.SleepTimer
import com.example.service.SpeechManager
import com.example.service.TextToSpeechManager
import com.example.service.TvActionExecutor
import com.example.service.TvVoiceAssistantService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class TvNavTab(val title: String, val iconName: String) {
    ASSISTANT("AI Туслах", "mic"),
    WEATHER("Цаг агаар", "cloud"),
    QUICK_ACTIONS("Тушаалууд", "bolt"),
    AMBIENT("Амрах горим", "palette"),
    SETTINGS("Тохиргоо", "settings")
}

sealed interface AssistantUiState {
    data object Idle : AssistantUiState
    data class Listening(val language: String) : AssistantUiState
    data class Thinking(val prompt: String, val model: String, val isHighThinking: Boolean) : AssistantUiState
    data class Success(val response: AiThinkingResponse) : AssistantUiState
    data class Error(val message: String) : AssistantUiState
}

class TvAssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val actionExecutor = TvActionExecutor(application)
    val ttsManager = TextToSpeechManager(application)
    val speechManager = SpeechManager(application, viewModelScope) { ttsManager.isSpeaking.value }

    private val engine = AssistantEngine(application) { action, canStart ->
        actionExecutor.execute(action, canStart)
    }

    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Set by the activity: true while the assistant screen is visible. */
    @Volatile
    var isScreenVisible: Boolean = false

    private val _currentTab = MutableStateFlow(TvNavTab.ASSISTANT)
    val currentTab: StateFlow<TvNavTab> = _currentTab.asStateFlow()

    private val _assistantState = MutableStateFlow<AssistantUiState>(AssistantUiState.Idle)
    val assistantState: StateFlow<AssistantUiState> = _assistantState.asStateFlow()

    private val _weatherInfo = MutableStateFlow<WeatherInfo?>(null)
    val weatherInfo: StateFlow<WeatherInfo?> = _weatherInfo.asStateFlow()

    private val _weatherError = MutableStateFlow<String?>(null)
    val weatherError: StateFlow<String?> = _weatherError.asStateFlow()

    private val _volumeLevel = MutableStateFlow(actionExecutor.getCurrentVolumePercent())
    val volumeLevel: StateFlow<Int> = _volumeLevel.asStateFlow()

    private val _speechLanguage = MutableStateFlow(prefs.getString(KEY_LANGUAGE, "mn-MN") ?: "mn-MN")
    val speechLanguage: StateFlow<String> = _speechLanguage.asStateFlow()

    private val _history = MutableStateFlow<List<AiThinkingResponse>>(emptyList())
    val history: StateFlow<List<AiThinkingResponse>> = _history.asStateFlow()

    private val _forceHighThinking = MutableStateFlow(prefs.getBoolean(KEY_DEEP, false))
    val forceHighThinking: StateFlow<Boolean> = _forceHighThinking.asStateFlow()

    private val _isTtsEnabled = MutableStateFlow(prefs.getBoolean(KEY_TTS, true))
    val isTtsEnabled: StateFlow<Boolean> = _isTtsEnabled.asStateFlow()

    private val _preferGeminiTranscription = MutableStateFlow(prefs.getBoolean(KEY_GEMINI_STT, false))
    val preferGeminiTranscription: StateFlow<Boolean> = _preferGeminiTranscription.asStateFlow()

    val sleepTimerMinutes: StateFlow<Int?> = SleepTimer.minutesLeft

    val isBackgroundServiceRunning: StateFlow<Boolean> = TvVoiceAssistantService.isRunning

    /** Whether Firebase (and so Gemini) is set up in this build. */
    val isAiConfigured: Boolean = GeminiService.isConfigured(application)

    val quickCommands = listOf(
        QuickVoiceCommand("1", "Монгол ардын дуу", "YouTube дээр Монгол ардын дуу хай", "YouTube", false, "music"),
        QuickVoiceCommand("2", "Улаанбаатарын цаг агаар", "Улаанбаатарын цаг агаар ямар байна?", "Weather", false, "cloud"),
        QuickVoiceCommand("3", "Дууг 30% болго", "Дууг 30 болго", "Volume", false, "volume_up"),
        QuickVoiceCommand("4", "Чимээгүй болгох", "Дууг хаа", "Volume", false, "volume_off"),
        QuickVoiceCommand("5", "30 минутын унтах цаг", "30 минутын дараа дууг хаа", "Timer", false, "bedtime"),
        QuickVoiceCommand("6", "YouTube нээх", "YouTube нээ", "App", false, "tv"),
        QuickVoiceCommand("7", "AI-ийн ирээдүй", "Хиймэл оюун ухаан хүн төрөлхтний ирээдүйд хэрхэн нөлөөлөх вэ? Дэлгэрэнгүй тайлбарла.", "Reasoning", true, "psychology"),
        QuickVoiceCommand("8", "Кино зөвлөгөө", "Гэр бүлээрээ үзэх шинжлэх ухааны уран зөгнөлт 3 кино санал болгооч.", "Reasoning", true, "movie")
    )

    init {
        speechManager.preferGeminiTranscription = _preferGeminiTranscription.value
        speechManager.onResultListener = { recognizedText -> submitVoicePrompt(recognizedText) }
        speechManager.onNoResultListener = {
            if (_assistantState.value is AssistantUiState.Listening) {
                _assistantState.value = AssistantUiState.Idle
            }
        }
        viewModelScope.launch {
            SleepTimer.finished.collect {
                _volumeLevel.value = actionExecutor.getCurrentVolumePercent()
                _currentTab.value = TvNavTab.AMBIENT
            }
        }
        loadWeather("Улаанбаатар")
    }

    fun setTab(tab: TvNavTab) {
        _currentTab.value = tab
    }

    fun toggleLanguage() {
        _speechLanguage.value = if (_speechLanguage.value == "mn-MN") "en-US" else "mn-MN"
        prefs.edit().putString(KEY_LANGUAGE, _speechLanguage.value).apply()
    }

    fun toggleForceHighThinking() {
        _forceHighThinking.value = !_forceHighThinking.value
        prefs.edit().putBoolean(KEY_DEEP, _forceHighThinking.value).apply()
    }

    fun toggleTts() {
        _isTtsEnabled.value = !_isTtsEnabled.value
        prefs.edit().putBoolean(KEY_TTS, _isTtsEnabled.value).apply()
        if (!_isTtsEnabled.value) ttsManager.stop()
    }

    fun togglePreferGeminiTranscription() {
        _preferGeminiTranscription.value = !_preferGeminiTranscription.value
        speechManager.preferGeminiTranscription = _preferGeminiTranscription.value
        prefs.edit().putBoolean(KEY_GEMINI_STT, _preferGeminiTranscription.value).apply()
    }

    /**
     * Starts or stops hands-free listening. Android only lets an app start using the microphone
     * in the background while its screen is open, so this is only offered from the app.
     */
    fun toggleBackgroundService() {
        val app = getApplication<Application>()
        try {
            if (isBackgroundServiceRunning.value) {
                app.startService(
                    Intent(app, TvVoiceAssistantService::class.java)
                        .setAction(TvVoiceAssistantService.ACTION_STOP_BACKGROUND_LISTENING)
                )
            } else {
                val hasMic = ContextCompat.checkSelfPermission(app, android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
                if (!hasMic) {
                    _assistantState.value = AssistantUiState.Error("Арын горимд микрофоны зөвшөөрөл хэрэгтэй.")
                    return
                }
                speechManager.stopListening()
                ContextCompat.startForegroundService(
                    app,
                    Intent(app, TvVoiceAssistantService::class.java)
                        .setAction(TvVoiceAssistantService.ACTION_START_BACKGROUND_LISTENING)
                )
            }
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Failed to toggle background service", e)
            _assistantState.value = AssistantUiState.Error("Арын горимыг асааж чадсангүй.")
        }
    }

    fun loadWeather(city: String = "Улаанбаатар") {
        viewModelScope.launch {
            when (val result = WeatherService.fetchWeather(city)) {
                is WeatherResult.Success -> {
                    _weatherInfo.value = result.info
                    _weatherError.value = null
                }
                is WeatherResult.CityNotFound -> _weatherError.value = "\"${result.city}\" нэртэй хот олдсонгүй."
                is WeatherResult.Failed -> _weatherError.value = "Цаг агаарыг авч чадсангүй. Интернэтээ шалгана уу."
            }
        }
    }

    fun startListening() {
        // Stop talking first so the microphone does not pick up the TV's own voice.
        ttsManager.stop()
        if (isBackgroundServiceRunning.value) {
            _assistantState.value = AssistantUiState.Error("Арын горим сонсож байна. Шууд хэлээрэй, эсвэл тохиргооноос унтраана уу.")
            return
        }
        _assistantState.value = AssistantUiState.Listening(_speechLanguage.value)
        speechManager.startListening(_speechLanguage.value)
    }

    fun stopListening() {
        speechManager.stopListening()
        if (_assistantState.value is AssistantUiState.Listening) {
            _assistantState.value = AssistantUiState.Idle
        }
    }

    fun submitVoicePrompt(prompt: String) {
        if (prompt.isBlank()) return
        val deep = ModelRouter.needsDeepThinking(prompt, _forceHighThinking.value)
        _assistantState.value = AssistantUiState.Thinking(
            prompt = prompt,
            model = if (isAiConfigured) ModelRouter.modelFor(deep) else AssistantEngine.OFFLINE_LABEL,
            isHighThinking = deep
        )

        viewModelScope.launch {
            try {
                val response = engine.process(prompt, _forceHighThinking.value, canStartActivities = isScreenVisible)
                applySideEffects(response)
                _assistantState.value = AssistantUiState.Success(response)
                if (_isTtsEnabled.value) ttsManager.speak(response.finalAnswer)
                _history.value = (listOf(response) + _history.value).take(16)
            } catch (e: Exception) {
                android.util.Log.e(TAG, "Assistant request failed", e)
                _assistantState.value = AssistantUiState.Error("Алдаа гарлаа. Дахин оролдоно уу.")
            }
        }
    }

    private fun applySideEffects(response: AiThinkingResponse) {
        for (outcome in response.outcomes) {
            if (!outcome.succeeded) continue
            when (outcome.action.type) {
                AssistantActionType.SET_VOLUME,
                AssistantActionType.STEP_VOLUME,
                AssistantActionType.UNMUTE_VOLUME -> _volumeLevel.value = actionExecutor.getCurrentVolumePercent()
                AssistantActionType.MUTE_VOLUME -> _volumeLevel.value = 0
                AssistantActionType.SHOW_WEATHER -> actionExecutor.lastWeather?.let {
                    _weatherInfo.value = it
                    _weatherError.value = null
                }
                else -> Unit
            }
        }
    }

    fun adjustVolume(deltaPercent: Int) {
        val newVol = (actionExecutor.getCurrentVolumePercent() + deltaPercent).coerceIn(0, 100)
        actionExecutor.setVolume(newVol)
        _volumeLevel.value = actionExecutor.getCurrentVolumePercent()
    }

    fun toggleMute() {
        val mute = !actionExecutor.isMuted() && _volumeLevel.value > 0
        actionExecutor.setMuted(mute)
        _volumeLevel.value = if (mute) 0 else actionExecutor.getCurrentVolumePercent()
    }

    fun cancelSleepTimer() = SleepTimer.cancel()

    fun resetAssistant() {
        ttsManager.stop()
        speechManager.stopListening()
        engine.clearHistory()
        _assistantState.value = AssistantUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        speechManager.destroy()
        ttsManager.shutdown()
    }

    companion object {
        private const val TAG = "TvViewModel"
        const val PREFS = "tv_assistant_prefs"
        private const val KEY_LANGUAGE = "speech_language"
        private const val KEY_DEEP = "force_deep_thinking"
        private const val KEY_TTS = "tts_enabled"
        private const val KEY_GEMINI_STT = "prefer_gemini_transcription"
    }
}
