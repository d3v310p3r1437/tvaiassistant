package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.api.GeminiService
import com.example.data.api.WeatherService
import com.example.data.model.AiThinkingResponse
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import com.example.data.model.QuickVoiceCommand
import com.example.data.model.TvChannel
import com.example.data.model.TvChannelRepository
import com.example.data.model.WeatherInfo
import com.example.service.SpeechManager
import com.example.service.TextToSpeechManager
import com.example.service.TvActionExecutor
import com.example.service.TvVoiceAssistantService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TvNavTab(val title: String, val iconName: String) {
    ASSISTANT("AI Туслах", "mic"),
    CHANNELS("ТВ Сувгууд", "tv"),
    WEATHER("Цаг агаар", "cloud"),
    PHONE_PAIRING("Утастай холбох", "qr_code"),
    QUICK_ACTIONS("Шуурхай", "bolt"),
    AMBIENT("Амрах горим", "palette"),
    SETTINGS("Тохиргоо", "settings")
}

sealed interface AssistantUiState {
    data object Idle : AssistantUiState
    data class Listening(val language: String) : AssistantUiState
    data class Thinking(val prompt: String, val model: String, val isHighThinking: Boolean) : AssistantUiState
    data class Success(val response: AiThinkingResponse, val actionResult: String = "") : AssistantUiState
    data class Error(val message: String) : AssistantUiState
}

class TvAssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val actionExecutor = TvActionExecutor(application)
    val speechManager = SpeechManager(application)
    val ttsManager = TextToSpeechManager(application)

    private val _currentTab = MutableStateFlow(TvNavTab.ASSISTANT)
    val currentTab: StateFlow<TvNavTab> = _currentTab.asStateFlow()

    private val _assistantState = MutableStateFlow<AssistantUiState>(AssistantUiState.Idle)
    val assistantState: StateFlow<AssistantUiState> = _assistantState.asStateFlow()

    private val _weatherInfo = MutableStateFlow<WeatherInfo?>(null)
    val weatherInfo: StateFlow<WeatherInfo?> = _weatherInfo.asStateFlow()

    private val _currentChannel = MutableStateFlow<TvChannel>(TvChannelRepository.channels.first())
    val currentChannel: StateFlow<TvChannel> = _currentChannel.asStateFlow()

    private val _volumeLevel = MutableStateFlow(actionExecutor.getCurrentVolumePercent())
    val volumeLevel: StateFlow<Int> = _volumeLevel.asStateFlow()

    private val _pairingPin = MutableStateFlow("839 214")
    val pairingPin: StateFlow<String> = _pairingPin.asStateFlow()

    private val _isPhoneConnected = MutableStateFlow(false)
    val isPhoneConnected: StateFlow<Boolean> = _isPhoneConnected.asStateFlow()

    private val _speechLanguage = MutableStateFlow("mn-MN")
    val speechLanguage: StateFlow<String> = _speechLanguage.asStateFlow()

    private val _history = MutableStateFlow<List<AiThinkingResponse>>(emptyList())
    val history: StateFlow<List<AiThinkingResponse>> = _history.asStateFlow()

    private val _forceHighThinking = MutableStateFlow(false)
    val forceHighThinking: StateFlow<Boolean> = _forceHighThinking.asStateFlow()

    private val _sleepTimerMinutes = MutableStateFlow<Int?>(null)
    val sleepTimerMinutes: StateFlow<Int?> = _sleepTimerMinutes.asStateFlow()
    private var sleepTimerJob: kotlinx.coroutines.Job? = null

    fun setSleepTimer(minutes: Int) {
        _sleepTimerMinutes.value = minutes
        sleepTimerJob?.cancel()
        sleepTimerJob = viewModelScope.launch {
            var remaining = minutes
            while (remaining > 0) {
                kotlinx.coroutines.delay(60_000L)
                remaining--
                _sleepTimerMinutes.value = if (remaining > 0) remaining else null
            }
            _sleepTimerMinutes.value = null
            actionExecutor.muteVolume()
            if (_isTtsEnabled.value) {
                ttsManager.speak("Унтах цаг дууслаа. ТВ-ийн дууг хаалаа.")
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerMinutes.value = null
    }

    private val _isTtsEnabled = MutableStateFlow(true)
    val isTtsEnabled: StateFlow<Boolean> = _isTtsEnabled.asStateFlow()

    private val prefs = application.getSharedPreferences("tv_assistant_prefs", android.content.Context.MODE_PRIVATE)
    private val _isAutoStartOnBoot = MutableStateFlow(prefs.getBoolean("auto_start_on_boot", true))
    val isAutoStartOnBoot: StateFlow<Boolean> = _isAutoStartOnBoot.asStateFlow()

    fun toggleAutoStartOnBoot() {
        val newVal = !_isAutoStartOnBoot.value
        _isAutoStartOnBoot.value = newVal
        prefs.edit().putBoolean("auto_start_on_boot", newVal).apply()
    }

    val isBackgroundServiceRunning: StateFlow<Boolean> = TvVoiceAssistantService.isRunning

    val quickCommands = listOf(
        QuickVoiceCommand("1", "Монгол ардын дуу", "YouTube дээр Монгол ардын дуу тавь", "YouTube", false, "music"),
        QuickVoiceCommand("2", "Улаанбаатарын цаг агаар", "Улаанбаатар хотын цаг агаар ямар байна?", "Weather", false, "cloud"),
        QuickVoiceCommand("3", "МҮОНТ суваг тавь", "MNB суваг тавь", "Channel", false, "tv"),
        QuickVoiceCommand("4", "Mongol TV суваг тавь", "Mongol TV тавь", "Channel", false, "tv"),
        QuickVoiceCommand("5", "Дууг 75% болго", "ТВ-ийн дууг 75 хувь болго", "Volume", false, "volume_up"),
        QuickVoiceCommand("6", "Чимээгүй болгох", "ТВ-ийн дууг хааж чимээгүй болго", "Volume", false, "volume_off"),
        QuickVoiceCommand("7", "AI Гүн эргэцүүлэл (Gemini 4 Argon)", "Хиймэл оюун ухаан хүн төрөлхтний ирээдүйд хэрхэн нөлөөлөх вэ? Гүнзгий тайлбарла.", "Reasoning", true, "psychology"),
        QuickVoiceCommand("8", "Кино зөвлөгөө", "ТВ-ээр үзэх шилдэг 3 шинжлэх ухааны уран зөгнөлт киног дэлгэрэнгүй санал болгооч.", "Reasoning", true, "movie")
    )

    init {
        // Wire SpeechManager result callback
        speechManager.onResultListener = { recognizedText ->
            submitVoicePrompt(recognizedText)
        }

        // Fetch initial weather telemetry
        loadWeather("Улаанбаатар")
    }

    fun setTab(tab: TvNavTab) {
        _currentTab.value = tab
    }

    fun toggleLanguage() {
        _speechLanguage.value = if (_speechLanguage.value == "mn-MN") "en-US" else "mn-MN"
    }

    fun toggleForceHighThinking() {
        _forceHighThinking.value = !_forceHighThinking.value
    }

    fun toggleTts() {
        _isTtsEnabled.value = !_isTtsEnabled.value
        if (!_isTtsEnabled.value) {
            ttsManager.stop()
        }
    }

    fun toggleBackgroundService() {
        val app = getApplication<Application>()
        try {
            if (isBackgroundServiceRunning.value) {
                val stopIntent = Intent(app, TvVoiceAssistantService::class.java).apply {
                    action = TvVoiceAssistantService.ACTION_STOP_BACKGROUND_LISTENING
                }
                app.startService(stopIntent)
            } else {
                val hasMic = ContextCompat.checkSelfPermission(
                    app,
                    android.Manifest.permission.RECORD_AUDIO
                ) == android.content.pm.PackageManager.PERMISSION_GRANTED

                if (!hasMic) {
                    _assistantState.value = AssistantUiState.Error("Арын горимыг ажиллуулахад микрофоны зөвшөөрөл шаардлагатай.")
                    return
                }

                val startIntent = Intent(app, TvVoiceAssistantService::class.java).apply {
                    action = TvVoiceAssistantService.ACTION_START_BACKGROUND_LISTENING
                }
                ContextCompat.startForegroundService(app, startIntent)
            }
        } catch (e: Exception) {
            android.util.Log.e("TvViewModel", "Failed to toggle background service safely", e)
        }
    }

    fun executeBackgroundCommand(commandText: String) {
        val app = getApplication<Application>()
        try {
            if (isBackgroundServiceRunning.value) {
                val cmdIntent = Intent(app, TvVoiceAssistantService::class.java).apply {
                    action = TvVoiceAssistantService.ACTION_EXECUTE_VOICE_COMMAND
                    putExtra(TvVoiceAssistantService.EXTRA_VOICE_QUERY, commandText)
                }
                app.startService(cmdIntent)
            } else {
                // If background service is not active, submit directly in app safely
                submitVoicePrompt(commandText)
            }
        } catch (e: Exception) {
            android.util.Log.e("TvViewModel", "Fallback to local voice prompt execution", e)
            submitVoicePrompt(commandText)
        }
    }

    fun loadWeather(city: String = "Улаанбаатар") {
        viewModelScope.launch {
            val weather = WeatherService.fetchWeather(city)
            _weatherInfo.value = weather
        }
    }

    fun startListening() {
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

        val isComplex = _forceHighThinking.value || GeminiService.isComplexQuery(prompt)
        val targetModel = if (isComplex) "gemini-4-argon" else "gemini-3.8-flash"

        _assistantState.value = AssistantUiState.Thinking(
            prompt = prompt,
            model = targetModel,
            isHighThinking = isComplex
        )

        viewModelScope.launch {
            try {
                val response = GeminiService.queryAssistant(prompt)
                var actionExecutionResult = ""

                // Execute action if detected
                response.action?.let { action ->
                    actionExecutionResult = actionExecutor.executeAction(action) { newChannel ->
                        _currentChannel.value = newChannel
                    }

                    if (action.type == AssistantActionType.SET_VOLUME) {
                        _volumeLevel.value = action.numericValue ?: actionExecutor.getCurrentVolumePercent()
                    } else if (action.type == AssistantActionType.MUTE_VOLUME) {
                        _volumeLevel.value = 0
                    } else if (action.type == AssistantActionType.SHOW_WEATHER) {
                        loadWeather(action.query.ifBlank { "Улаанбаатар" })
                    } else if (action.type == AssistantActionType.SET_SLEEP_TIMER) {
                        setSleepTimer(action.numericValue ?: 30)
                    } else if (action.type == AssistantActionType.TRIGGER_AMBIENT_MODE) {
                        _currentTab.value = TvNavTab.AMBIENT
                    }
                }

                _assistantState.value = AssistantUiState.Success(
                    response = response,
                    actionResult = actionExecutionResult
                )

                // Speak verbal response if TTS is enabled
                if (_isTtsEnabled.value) {
                    val toSpeak = if (actionExecutionResult.isNotBlank()) actionExecutionResult else response.finalAnswer
                    ttsManager.speak(toSpeak)
                }

                // Add to session history
                _history.value = listOf(response) + _history.value.take(15)

            } catch (e: Exception) {
                _assistantState.value = AssistantUiState.Error("Алдаа гарлаа: ${e.localizedMessage}")
            }
        }
    }

    fun selectChannel(channel: TvChannel) {
        _currentChannel.value = channel
        val text = "${channel.name} (${channel.channelNumber}-р суваг) тоглуулж байна."
        _assistantState.value = AssistantUiState.Success(
            response = AiThinkingResponse(
                rawPrompt = "Суваг солих: ${channel.name}",
                thinkingProcess = "",
                finalAnswer = text,
                action = AssistantAction(AssistantActionType.CHANGE_CHANNEL, "Суваг солих", parameter = channel.name),
                isThinkingActive = false,
                modelUsed = "Direct Tuner"
            ),
            actionResult = "${channel.name} суваг амжилттай солигдлоо."
        )
        if (_isTtsEnabled.value) {
            ttsManager.speak(text)
        }
    }

    fun adjustVolume(deltaPercent: Int) {
        val newVol = (_volumeLevel.value + deltaPercent).coerceIn(0, 100)
        _volumeLevel.value = newVol
        actionExecutor.setVolume(newVol)
    }

    fun toggleMute() {
        if (_volumeLevel.value > 0) {
            actionExecutor.muteVolume()
            _volumeLevel.value = 0
        } else {
            actionExecutor.setVolume(50)
            _volumeLevel.value = 50
        }
    }

    fun regeneratePairingPin() {
        val part1 = (100..999).random()
        val part2 = (100..999).random()
        _pairingPin.value = "$part1 $part2"
        _isPhoneConnected.value = false
    }

    fun simulatePhoneConnected() {
        _isPhoneConnected.value = true
    }

    fun resetAssistant() {
        ttsManager.stop()
        _assistantState.value = AssistantUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        speechManager.destroy()
        ttsManager.shutdown()
    }
}
