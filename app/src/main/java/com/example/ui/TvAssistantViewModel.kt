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
import com.example.companion.CommandResult
import com.example.companion.CompanionCommand
import com.example.companion.CompanionManager
import com.example.companion.CompanionProtocol
import com.example.companion.CompanionUiState
import com.example.companion.PairedDevice
import com.example.companion.PrefsStore
import com.example.companion.RemoteKey
import com.example.companion.YouTubeTarget
import com.example.relay.FirebaseRelayBackend
import com.example.relay.RelayManager
import com.example.relay.RelayUiState
import com.example.data.live.LiveConversation
import com.example.data.live.LiveState
import com.example.data.live.LiveTurn
import com.example.data.live.SpeechPace
import com.example.data.live.VoiceCatalog
import com.example.data.live.VoiceSettings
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
import kotlinx.coroutines.withContext

enum class TvNavTab(val title: String, val iconName: String) {
    ASSISTANT("AI Туслах", "mic"),
    WEATHER("Цаг агаар", "cloud"),
    PHONE("Утас холбох", "phone"),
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
    val ttsManager = TextToSpeechManager(application, viewModelScope)
    val speechManager = SpeechManager(application, viewModelScope) { ttsManager.isSpeaking.value }

    private val engine = AssistantEngine(application) { action, canStart ->
        actionExecutor.execute(action, canStart)
    }

    private val prefs = application.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Spoken conversation over Gemini Live; used when it is switched on and Firebase is set up. */
    val live = LiveConversation(
        application,
        viewModelScope,
        runAction = { action -> actionExecutor.execute(action, canStartActivities = isScreenVisible) },
        onTurn = { turn -> onLiveTurn(turn) }
    )

    private val _liveMode = MutableStateFlow(prefs.getBoolean(KEY_LIVE, true))
    val liveMode: StateFlow<Boolean> = _liveMode.asStateFlow()

    private val _voiceSettings = MutableStateFlow(loadVoiceSettings())
    val voiceSettings: StateFlow<VoiceSettings> = _voiceSettings.asStateFlow()

    private val _useGeminiVoice = MutableStateFlow(prefs.getBoolean(KEY_GEMINI_VOICE, true))
    val useGeminiVoice: StateFlow<Boolean> = _useGeminiVoice.asStateFlow()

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
        ttsManager.voiceSettings = _voiceSettings.value
        ttsManager.useGeminiVoice = _useGeminiVoice.value
        speechManager.preferGeminiTranscription = _preferGeminiTranscription.value
        speechManager.onResultListener = { recognizedText -> submitVoicePrompt(recognizedText) }
        speechManager.onNoResultListener = {
            if (_assistantState.value is AssistantUiState.Listening) {
                _assistantState.value = AssistantUiState.Idle
            }
        }
        viewModelScope.launch {
            live.state.collect { state ->
                when (state) {
                    LiveState.IDLE -> if (_assistantState.value is AssistantUiState.Listening) {
                        _assistantState.value = AssistantUiState.Idle
                    }
                    LiveState.ERROR -> _assistantState.value =
                        AssistantUiState.Error(live.error.value ?: "Шууд яриа зогслоо.")
                    else -> Unit
                }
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

    /** Whether a mic press will open a Gemini Live conversation rather than one-shot listening. */
    fun willUseLive(): Boolean = _liveMode.value && isAiConfigured && hasInternet()

    fun startListening() {
        // Stop talking first so the microphone does not pick up the TV's own voice.
        ttsManager.stop()
        if (isBackgroundServiceRunning.value) {
            _assistantState.value = AssistantUiState.Error("Арын горим сонсож байна. Шууд хэлээрэй, эсвэл тохиргооноос унтраана уу.")
            return
        }
        if (willUseLive()) {
            if (live.isActive) {
                live.stop()
                _assistantState.value = AssistantUiState.Idle
            } else {
                _assistantState.value = AssistantUiState.Listening(_speechLanguage.value)
                live.start(_voiceSettings.value)
            }
            return
        }
        // No internet or Live switched off: one command at a time, with the offline parser as backup.
        _assistantState.value = AssistantUiState.Listening(_speechLanguage.value)
        speechManager.startListening(_speechLanguage.value)
    }

    private fun onLiveTurn(turn: LiveTurn) {
        val response = AiThinkingResponse(
            rawPrompt = turn.userText.ifBlank { "(яриа)" },
            finalAnswer = turn.assistantText.ifBlank { turn.outcomes.joinToString(" ") { it.message } },
            actions = turn.outcomes.map { it.action },
            outcomes = turn.outcomes,
            modelUsed = LiveConversation.MODEL_LIVE + (turn.latencyMs?.let { " • ${it} мс" } ?: "")
        )
        applySideEffects(response)
        _assistantState.value = AssistantUiState.Success(response)
        _history.value = (listOf(response) + _history.value).take(16)
        if (turn.userText.isNotBlank()) publishToPhones(true, turn.userText)
        publishToPhones(false, response.finalAnswer)
    }

    private fun hasInternet(): Boolean {
        val cm = getApplication<Application>().getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun toggleLiveMode() {
        _liveMode.value = !_liveMode.value
        prefs.edit().putBoolean(KEY_LIVE, _liveMode.value).apply()
        if (!_liveMode.value) live.stop()
    }

    fun nextVoice() = updateVoice(_voiceSettings.value.copy(voice = VoiceCatalog.next(_voiceSettings.value.voice)))

    fun nextPace() = updateVoice(_voiceSettings.value.copy(pace = _voiceSettings.value.pace.next()))

    fun toggleInterruptions() =
        updateVoice(_voiceSettings.value.copy(allowInterruptions = !_voiceSettings.value.allowInterruptions))

    fun toggleGeminiVoice() {
        _useGeminiVoice.value = !_useGeminiVoice.value
        ttsManager.useGeminiVoice = _useGeminiVoice.value
        prefs.edit().putBoolean(KEY_GEMINI_VOICE, _useGeminiVoice.value).apply()
    }

    /** Plays a short Mongolian sample so the user can hear the chosen voice and pace. */
    fun previewVoice() {
        ttsManager.stop()
        ttsManager.speak("Сайн байна уу. Би таны ТВ-ийн туслах. Энэ миний хоолой.")
    }

    private fun updateVoice(settings: VoiceSettings) {
        _voiceSettings.value = settings
        ttsManager.voiceSettings = settings
        prefs.edit()
            .putString(KEY_VOICE, settings.voice)
            .putString(KEY_PACE, settings.pace.name)
            .putBoolean(KEY_INTERRUPT, settings.allowInterruptions)
            .apply()
        // A running live conversation keeps its voice; the next one uses the new settings.
    }

    private fun loadVoiceSettings(): VoiceSettings {
        val voice = prefs.getString(KEY_VOICE, VoiceCatalog.DEFAULT)?.takeIf { VoiceCatalog.isKnown(it) } ?: VoiceCatalog.DEFAULT
        val pace = runCatching { SpeechPace.valueOf(prefs.getString(KEY_PACE, SpeechPace.NORMAL.name)!!) }
            .getOrDefault(SpeechPace.NORMAL)
        return VoiceSettings(voice, pace, prefs.getBoolean(KEY_INTERRUPT, true))
    }

    fun stopListening() {
        live.stop()
        speechManager.stopListening()
        if (_assistantState.value is AssistantUiState.Listening) {
            _assistantState.value = AssistantUiState.Idle
        }
    }

    fun submitVoicePrompt(prompt: String) {
        if (prompt.isBlank()) return
        viewModelScope.launch { processPrompt(prompt) }
    }

    /** Runs one command end to end and returns the answer (null when it failed). */
    private suspend fun processPrompt(prompt: String): AiThinkingResponse? {
        val deep = ModelRouter.needsDeepThinking(prompt, _forceHighThinking.value)
        _assistantState.value = AssistantUiState.Thinking(
            prompt = prompt,
            model = if (isAiConfigured) ModelRouter.modelFor(deep) else AssistantEngine.OFFLINE_LABEL,
            isHighThinking = deep
        )
        publishToPhones(fromUser = true, text = prompt)
        return try {
            val response = engine.process(prompt, _forceHighThinking.value, canStartActivities = isScreenVisible)
            applySideEffects(response)
            _assistantState.value = AssistantUiState.Success(response)
            if (_isTtsEnabled.value) ttsManager.speak(response.finalAnswer)
            _history.value = (listOf(response) + _history.value).take(16)
            publishToPhones(fromUser = false, text = response.finalAnswer)
            response
        } catch (e: Exception) {
            android.util.Log.e(TAG, "Assistant request failed", e)
            _assistantState.value = AssistantUiState.Error("Алдаа гарлаа. Дахин оролдоно уу.")
            null
        }
    }

    // ---------------------------------------------------------------- phone companion

    /** Phones paired over the local network; see [CompanionManager]. */
    val companion = CompanionManager(application) { device, command -> handlePhoneCommand(device, command) }
    val companionUi: StateFlow<CompanionUiState> = companion.ui

    /** Phones paired through Firebase, from any network; see [RelayManager]. */
    val relay: RelayManager = run {
        val config = FirebaseRelayBackend.configFor(application)
        val backend = config?.let { runCatching { FirebaseRelayBackend(it.databaseUrl) }.getOrNull() }
        RelayManager(
            config, backend, PrefsStore(application), viewModelScope,
            onCommand = { device, command -> handlePhoneCommand(device, command) }
        )
    }
    val relayUi: StateFlow<RelayUiState> = relay.ui

    fun startCompanion() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) { companion.start() }
        relay.start()
    }

    fun stopCompanion() {
        companion.stop()
        relay.stop()
    }

    fun newRelayCode() = relay.newCode()

    fun removeRelayPhone(id: String) = relay.removePhone(id)

    /** Adds a line to the conversation on every paired phone, local or over the internet. */
    private fun publishToPhones(fromUser: Boolean, text: String) {
        companion.publish(fromUser, text)
        relay.publish(fromUser, text)
    }

    fun newPairingCode() = companion.newCode()

    fun removePhone(id: String) = companion.removeDevice(id)

    private suspend fun handlePhoneCommand(device: PairedDevice, command: CompanionCommand): CommandResult =
        withContext(kotlinx.coroutines.Dispatchers.Main) {
            when (command) {
                is CompanionCommand.Text -> runPhonePrompt(command.text)
                is CompanionCommand.Audio -> {
                    val text = GeminiService.transcribe(getApplication(), command.wav, _speechLanguage.value)
                    if (text == null) CommandResult(false, "Яриаг таньж чадсангүй. Дахин оролдоно уу.")
                    else runPhonePrompt(text)
                }
                is CompanionCommand.Key -> when (command.key) {
                    RemoteKey.VOLUME_UP -> {
                        adjustVolume(10)
                        CommandResult(true, "Дуу ${_volumeLevel.value}%")
                    }
                    RemoteKey.VOLUME_DOWN -> {
                        adjustVolume(-10)
                        CommandResult(true, "Дуу ${_volumeLevel.value}%")
                    }
                    RemoteKey.MUTE -> {
                        toggleMute()
                        CommandResult(true, if (_volumeLevel.value == 0) "Дууг хаалаа." else "Дууг нээлээ.")
                    }
                    RemoteKey.LISTEN -> {
                        startListening()
                        CommandResult(true, "ТВ сонсож байна.")
                    }
                }
                is CompanionCommand.OpenYouTube -> openYouTube(command.target, device)
            }
        }

    private suspend fun runPhonePrompt(text: String): CommandResult {
        val response = processPrompt(text) ?: return CommandResult(false, "Алдаа гарлаа.")
        // processPrompt already put the question and the answer in the phones' conversation.
        return CommandResult(response.outcomes.all { it.succeeded }, response.finalAnswer, alreadyPublished = true)
    }

    private fun openYouTube(target: YouTubeTarget, device: PairedDevice): CommandResult {
        val app = getApplication<Application>()
        val uris = listOf(
            CompanionProtocol.youTubeAppUri(target),
            when (target) {
                is YouTubeTarget.Video -> "https://www.youtube.com/watch?v=${target.id}"
                is YouTubeTarget.Playlist -> "https://www.youtube.com/playlist?list=${target.id}"
            }
        )
        for (uri in uris) {
            val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(app.packageManager) == null) continue
            return try {
                app.startActivity(intent)
                publishToPhones(false, "${device.name}: YouTube холбоосыг нээлээ.")
                CommandResult(true, "YouTube дээр нээлээ.", alreadyPublished = true)
            } catch (e: Exception) {
                CommandResult(false, "YouTube-ийг нээж чадсангүй.")
            }
        }
        return CommandResult(false, "Энэ ТВ дээр YouTube апп эсвэл хөтөч олдсонгүй.")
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
        live.stop()
        ttsManager.stop()
        speechManager.stopListening()
        engine.clearHistory()
        _assistantState.value = AssistantUiState.Idle
    }

    override fun onCleared() {
        super.onCleared()
        companion.stop()
        relay.stop()
        live.stop()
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
        private const val KEY_LIVE = "live_mode"
        private const val KEY_VOICE = "voice_name"
        private const val KEY_PACE = "speech_pace"
        private const val KEY_INTERRUPT = "allow_interruptions"
        private const val KEY_GEMINI_VOICE = "gemini_voice_for_mongolian"
    }
}
