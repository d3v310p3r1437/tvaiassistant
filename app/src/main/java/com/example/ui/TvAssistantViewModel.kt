package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.api.AirQuality
import com.example.data.api.AirQualityService
import com.example.data.api.DailyPhoto
import com.example.data.api.GeminiService
import com.example.data.api.PhotoOfTheDay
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
import com.example.family.BriefInput
import com.example.family.ContentPolicy
import com.example.family.FamilyActions
import com.example.family.FamilyManager
import com.example.family.FamilyUiState
import com.example.family.Favorite
import com.example.family.FavoriteKind
import com.example.family.MorningBrief
import com.example.family.ParentPin
import com.example.family.ProfileType
import com.example.family.ReminderAlarms
import com.example.family.ReminderDay
import com.example.relay.FirebaseRelayBackend
import com.example.tvguide.TvGuide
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
    CHANNELS("ТВ суваг", "tv"),
    FAMILY("Гэр бүл", "family"),
    SETTINGS("Тохиргоо", "settings")
}

/** A reminder shown on screen; [channelId] offers to open that channel. */
data class Banner(val text: String, val channelId: String? = null)

data class TvGuideUiState(
    val installedProviders: List<com.example.tvguide.TvProvider> = emptyList(),
    val preferredProviderId: String? = null,
    val favorites: Set<String> = emptySet()
)

/** Asking a parent for the PIN before [title]. */
data class PinPrompt(val title: String, val error: String? = null)

sealed interface AssistantUiState {
    data object Idle : AssistantUiState
    data class Listening(val language: String) : AssistantUiState
    data class Thinking(val prompt: String, val model: String, val isHighThinking: Boolean) : AssistantUiState
    data class Success(val response: AiThinkingResponse) : AssistantUiState
    data class Error(val message: String) : AssistantUiState
}

class TvAssistantViewModel(application: Application) : AndroidViewModel(application) {
    /** Profiles, child limits, PIN, favourites and reminders (on this TV only). */
    val family = FamilyManager(application)
    val familyUi: StateFlow<FamilyUiState> = family.ui

    private val familyActions = object : FamilyActions {
        override fun addReminder(text: String, hour: Int, minute: Int, day: ReminderDay, channelId: String?): String =
            this@TvAssistantViewModel.addReminder(text, hour, minute, day, channelId)

        override suspend fun morningBrief(): String = buildMorningBrief()

        override fun clearHistory(): String = this@TvAssistantViewModel.clearHistory()
    }

    private val actionExecutor = TvActionExecutor(application, policy = { family.policy() }, family = familyActions)
    val ttsManager = TextToSpeechManager(application, viewModelScope)
    val speechManager = SpeechManager(application, viewModelScope) { ttsManager.isSpeaking.value }

    private val engine = AssistantEngine(
        application,
        isChild = { family.profile == ProfileType.CHILD },
        isOnline = { hasInternet() }
    ) { action, canStart ->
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
        applyProfileEffects()
        ReminderAlarms.scheduleNext(application, family.reminderStore.all())
        syncHomeRow()
        viewModelScope.launch {
            // Starts after construction: viewModelScope runs this at once, before later properties exist.
            kotlinx.coroutines.delay(1_000L)
            while (true) {
                familyTick()
                kotlinx.coroutines.delay(30_000L)
            }
        }
    }

    fun setTab(tab: TvNavTab) {
        if (family.profile == ProfileType.CHILD && tab in PARENT_TABS) {
            withParent("${tab.title} нээх") { _currentTab.value = tab }
            return
        }
        _currentTab.value = tab
        if (tab == TvNavTab.AMBIENT) loadAmbientExtras()
        if (tab == TvNavTab.CHANNELS) refreshTvGuide()
    }

    // ---------------------------------------------------------------- family

    private val _pinPrompt = MutableStateFlow<PinPrompt?>(null)
    val pinPrompt: StateFlow<PinPrompt?> = _pinPrompt.asStateFlow()
    private var pinAction: (() -> Unit)? = null
    private var parentUnlockedUntil = 0L

    private val _banner = MutableStateFlow<Banner?>(null)
    /** A reminder that came due while the screen is open. */
    val banner: StateFlow<Banner?> = _banner.asStateFlow()

    private val _airQuality = MutableStateFlow<AirQuality?>(null)
    val airQuality: StateFlow<AirQuality?> = _airQuality.asStateFlow()

    private val _dailyPhoto = MutableStateFlow<DailyPhoto?>(null)
    val dailyPhoto: StateFlow<DailyPhoto?> = _dailyPhoto.asStateFlow()
    private var dailyPhotoDate: String? = null

    private val _notificationPermissionWanted = MutableStateFlow(false)
    /** Set when the first reminder is added, so the activity can ask for the notification permission. */
    val notificationPermissionWanted: StateFlow<Boolean> = _notificationPermissionWanted.asStateFlow()

    /** Larger text for the elder profile. */
    val fontScale: StateFlow<Float> = MutableStateFlow(1f).also { scale ->
        viewModelScope.launch { family.ui.collect { scale.value = if (it.profile == ProfileType.ELDER) 1.2f else 1f } }
    }

    /** Runs [action] now if no PIN is set or a parent unlocked in the last 5 minutes; otherwise asks for the PIN. */
    fun withParent(title: String, action: () -> Unit) {
        if (!family.pin.isSet() || System.currentTimeMillis() < parentUnlockedUntil) {
            action()
            return
        }
        pinAction = action
        _pinPrompt.value = PinPrompt(title)
    }

    fun submitPin(pin: String) {
        val prompt = _pinPrompt.value ?: return
        when (val result = family.pin.verify(pin)) {
            ParentPin.Check.Ok, ParentPin.Check.NotSet -> {
                parentUnlockedUntil = System.currentTimeMillis() + PARENT_UNLOCK_MS
                _pinPrompt.value = null
                pinAction?.invoke()
                pinAction = null
            }
            is ParentPin.Check.Wrong -> _pinPrompt.value = prompt.copy(error = "PIN буруу. ${result.triesLeft} оролдлого үлдлээ.")
            is ParentPin.Check.Locked -> {
                val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(result.untilMs))
                _pinPrompt.value = prompt.copy(error = "Хэт олон буруу оролдлого. $time хүртэл түр хаагдлаа.")
            }
        }
    }

    fun cancelPin() {
        _pinPrompt.value = null
        pinAction = null
    }

    /** Sets or changes the PIN; returns a message to show. */
    fun setParentPin(newPin: String, currentPin: String?): String =
        when {
            !ParentPin.isValidFormat(newPin) -> "PIN 4–6 оронтой тоо байна."
            family.pin.set(newPin, currentPin) -> {
                family.refresh()
                "PIN хадгалагдлаа."
            }
            else -> "Одоогийн PIN буруу байна."
        }

    fun clearParentPin(currentPin: String): String =
        if (family.pin.clear(currentPin)) {
            family.refresh()
            "PIN устгалаа. Хүүхдийн профайлаас PIN-гүйгээр гарч болно."
        } else {
            "PIN буруу байна."
        }

    fun selectProfile(type: ProfileType) {
        if (family.needsPinToSelect(type)) {
            withParent("${ProfileType.CHILD.label} профайлаас гарах") { switchProfile(type) }
        } else {
            switchProfile(type)
        }
    }

    private fun switchProfile(type: ProfileType) {
        family.selectProfile(type)
        if (type == ProfileType.CHILD) {
            // The child profile keeps no conversation history and does not use the live mode.
            live.stop()
            engine.clearHistory()
            _history.value = emptyList()
            if (_currentTab.value in PARENT_TABS) _currentTab.value = TvNavTab.ASSISTANT
            parentUnlockedUntil = 0L
        }
        applyProfileEffects()
    }

    /** Voice and speech settings that go with the profile: the elder profile speaks slower and always aloud. */
    private fun applyProfileEffects() {
        ttsManager.voiceSettings = effectiveVoice()
    }

    private fun effectiveVoice(): VoiceSettings =
        if (family.profile == ProfileType.ELDER) _voiceSettings.value.copy(pace = SpeechPace.SLOW) else _voiceSettings.value

    private fun speaksAloud(): Boolean = _isTtsEnabled.value || family.profile == ProfileType.ELDER

    fun setChildLimit(minutes: Int) = withParent("Хүүхдийн цагийн хязгаар") { family.setDailyLimit(minutes) }

    fun setChildAppAllowed(packageName: String, allowed: Boolean) =
        withParent("Хүүхдэд апп зөвшөөрөх") { family.setAppAllowed(packageName, allowed) }

    fun addChildMinutes(minutes: Int) = withParent("Хүүхдэд $minutes минут нэмэх") {
        family.addBonusMinutes(minutes)
    }

    /** Apps on this TV, for the child allow list. */
    fun installedApps() = actionExecutor.installedApps()

    fun removeFavorite(item: Favorite) = family.removeFavorite(item)

    fun clearFavorites() = withParent("Түүх устгах") { clearHistory() }

    fun runFavorite(item: Favorite) = submitVoicePrompt(item.command)

    fun removeReminder(id: String) {
        family.removeReminder(id)
        ReminderAlarms.scheduleNext(getApplication(), family.reminderStore.all())
    }

    fun setAutoBrief(on: Boolean) = family.setAutoBrief(on)

    fun setAmbientPhotos(on: Boolean) {
        family.setAmbientPhotos(on)
        if (!on) _dailyPhoto.value = null else loadAmbientExtras()
    }

    fun dismissBanner() {
        _banner.value = null
    }

    // ---------------------------------------------------------------- TV guide

    private val _tvGuide = MutableStateFlow(TvGuideUiState())
    val tvGuide: StateFlow<TvGuideUiState> = _tvGuide.asStateFlow()

    fun refreshTvGuide() {
        val guide = actionExecutor.guide
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val installed = TvGuide.installedProviders(actionExecutor.installedApps()).keys.toList()
            _tvGuide.value = TvGuideUiState(
                installedProviders = installed,
                preferredProviderId = guide.preferredProviderId,
                favorites = guide.favorites().map { it.id }.toSet()
            )
        }
    }

    fun setPreferredProvider(id: String?) {
        actionExecutor.guide.preferredProviderId = id
        refreshTvGuide()
    }

    fun toggleFavoriteChannel(channelId: String) {
        val guide = actionExecutor.guide
        guide.setFavorite(channelId, guide.favorites().none { it.id == channelId })
        refreshTvGuide()
        syncHomeRow()
    }

    /** Opens the TV app for a channel (from the TV guide tab, a reminder or the home-screen row). */
    fun watchChannel(channelId: String) {
        val channel = TvGuide.channelById(channelId) ?: return
        _banner.value = null
        viewModelScope.launch {
            val outcome = actionExecutor.execute(
                com.example.data.model.AssistantAction(AssistantActionType.CHANGE_CHANNEL, "Суваг", parameter = channel.name),
                canStartActivities = isScreenVisible
            )
            val response = AiThinkingResponse(
                rawPrompt = "${channel.name} үзэх",
                finalAnswer = outcome.message,
                actions = listOf(outcome.action),
                outcomes = listOf(outcome),
                modelUsed = AssistantEngine.OFFLINE_LABEL
            )
            _assistantState.value = AssistantUiState.Success(response)
            syncHomeRow()
        }
    }

    /** Keeps the home-screen row's channel cards in step with favourites (or the most watched). */
    fun syncHomeRow() {
        val app = getApplication<Application>()
        val channels = actionExecutor.guide.homeRow()
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.example.service.HomeScreenChannel.syncChannels(app, channels)
        }
    }

    /** Debug builds only (see MainActivity): puts the app in a given state for CI screenshots. */
    fun openForScreenshot(tab: String?, profile: String?, prompt: String?) {
        profile?.let { name -> ProfileType.entries.firstOrNull { it.name == name }?.let { switchProfile(it) } }
        tab?.let { name -> TvNavTab.entries.firstOrNull { it.name == name }?.let { setTab(it) } }
        if (!prompt.isNullOrBlank()) submitVoicePrompt(prompt)
    }

    fun notificationPermissionAsked() {
        _notificationPermissionWanted.value = false
    }

    /** Called when the assistant screen comes up: the morning brief, once a day per profile. */
    fun onScreenShown() {
        family.refresh()
        if (family.takeAutoBriefTurn()) playMorningBrief()
    }

    fun playMorningBrief() {
        viewModelScope.launch {
            _assistantState.value = AssistantUiState.Thinking("Өглөөний товч", AssistantEngine.OFFLINE_LABEL, false)
            val text = buildMorningBrief()
            val response = AiThinkingResponse(rawPrompt = "Өглөөний товч", finalAnswer = text, modelUsed = AssistantEngine.OFFLINE_LABEL)
            _assistantState.value = AssistantUiState.Success(response)
            if (speaksAloud()) ttsManager.speak(text)
        }
    }

    private suspend fun buildMorningBrief(): String {
        val weather = (WeatherService.fetchWeather(_weatherInfo.value?.cityName ?: "Улаанбаатар") as? WeatherResult.Success)
            ?.info?.also { _weatherInfo.value = it } ?: _weatherInfo.value
        val place = WeatherService.locate(weather?.cityName ?: "Улаанбаатар")
        val air = place?.let { AirQualityService.fetch(it.latitude, it.longitude) }?.also { _airQuality.value = it }
        val state = family.ui.value
        return MorningBrief.compose(
            BriefInput(
                profile = state.profile,
                nowMs = System.currentTimeMillis(),
                weather = weather,
                air = air,
                reminders = family.reminderStore.laterToday(),
                childMinutesLeft = if (state.profile == ProfileType.CHILD) state.childMinutesLeft else null
            ),
            MorningBrief.wordsPerSecond(effectiveVoice().pace.androidRate)
        )
    }

    private fun addReminder(text: String, hour: Int, minute: Int, day: ReminderDay, channelId: String? = null): String {
        val reminder = family.addReminder(text, hour, minute, day, channelId)
            ?: return if (day == ReminderDay.TODAY) "Өнөөдрийн %02d:%02d өнгөрсөн байна. Маргааш уу?".format(hour, minute)
            else "Сануулга нэмж чадсангүй: ${com.example.family.ReminderStore.MAX_ITEMS} сануулга дүүрсэн байна."
        ReminderAlarms.scheduleNext(getApplication(), family.reminderStore.all())
        _notificationPermissionWanted.value = true
        val dayWord = when (day) {
            ReminderDay.TODAY -> "Өнөөдөр"
            ReminderDay.TOMORROW -> "Маргааш"
            ReminderDay.DAILY -> "Өдөр бүр"
        }
        return "$dayWord ${reminder.timeText}-д \"${reminder.text}\" гэж сануулна."
    }

    private fun clearHistory(): String {
        actionExecutor.guide.clearHistory()
        syncHomeRow()
        engine.clearHistory()
        _history.value = emptyList()
        family.clearFavorites()
        return "Ярианы түүх, дуртай жагсаалт, сувгийн үзсэн тоог устгалаа."
    }

    private fun familyTick() {
        if (family.tick()) {
            // Time is up: mute the TV and lock the assistant until a parent adds time.
            actionExecutor.setMuted(true)
            _volumeLevel.value = 0
            live.stop()
        }
        val due = family.takeDueReminders()
        if (due.isNotEmpty()) {
            for (reminder in due) {
                if (isScreenVisible) {
                    _banner.value = Banner("Сануулга ${reminder.timeText}: ${reminder.text}", reminder.channelId)
                    if (speaksAloud() && !family.policy().timeUp) ttsManager.speak("Сануулга: ${reminder.text}")
                } else {
                    ReminderAlarms.notify(getApplication(), reminder)
                }
            }
            ReminderAlarms.scheduleNext(getApplication(), family.reminderStore.all())
        }
    }

    private fun loadAmbientExtras() {
        viewModelScope.launch {
            if (_airQuality.value == null) {
                WeatherService.locate(_weatherInfo.value?.cityName ?: "Улаанбаатар")?.let { place ->
                    _airQuality.value = AirQualityService.fetch(place.latitude, place.longitude)
                }
            }
            if (!family.ui.value.ambientPhotos) return@launch
            val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            if (dailyPhotoDate == today && _dailyPhoto.value != null) return@launch
            PhotoOfTheDay.fetch(today)?.let {
                _dailyPhoto.value = it
                dailyPhotoDate = today
            }
        }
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
                if (!hasMicPermission()) {
                    _assistantState.value = AssistantUiState.Error("Арын горимд микрофоны зөвшөөрөл хэрэгтэй. $MIC_SETTINGS_HINT")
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
    fun willUseLive(): Boolean =
        _liveMode.value && isAiConfigured && family.profile != ProfileType.CHILD && hasInternet()

    private val _micPermissionRequest = MutableStateFlow(false)
    /** True when the microphone button was pressed without the permission; the activity asks for it. */
    val micPermissionRequest: StateFlow<Boolean> = _micPermissionRequest.asStateFlow()

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(getApplication(), android.Manifest.permission.RECORD_AUDIO) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /** The activity's answer to [micPermissionRequest]. */
    fun onMicPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        _micPermissionRequest.value = false
        if (granted) {
            startListening()
            return
        }
        _assistantState.value = AssistantUiState.Error(
            if (canAskAgain) "Микрофоны зөвшөөрөлгүй бол сонсож чадахгүй. Микрофоны товчийг дахин дараад \"Зөвшөөрөх\"-ийг сонгоно уу."
            else MIC_SETTINGS_HINT
        )
    }

    fun startListening() {
        // Stop talking first so the microphone does not pick up the TV's own voice.
        ttsManager.stop()
        if (!hasMicPermission()) {
            _micPermissionRequest.value = true
            return
        }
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
                live.start(effectiveVoice())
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
        if (family.profile != ProfileType.CHILD) _history.value = (listOf(response) + _history.value).take(16)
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
        ttsManager.voiceSettings = effectiveVoice()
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
            if (speaksAloud()) ttsManager.speak(response.finalAnswer)
            if (family.profile != ProfileType.CHILD) _history.value = (listOf(response) + _history.value).take(16)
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
                is CompanionCommand.Key -> if (family.policy().timeUp && command.key != RemoteKey.VOLUME_DOWN) {
                    CommandResult(false, ContentPolicy.TIME_UP)
                } else when (command.key) {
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
                is CompanionCommand.OpenYouTube ->
                    if (ContentPolicy.allowsPhoneLinks(family.policy())) openYouTube(command.target, device)
                    else CommandResult(false, ContentPolicy.NOT_FOR_CHILD)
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
                AssistantActionType.OPEN_APP -> family.recordFavorite(FavoriteKind.APP, outcome.action.parameter)
                AssistantActionType.PLAY_YOUTUBE -> family.recordFavorite(FavoriteKind.YOUTUBE, outcome.action.query)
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
        // When the child's time is up the sound stays off until a parent adds time.
        if (deltaPercent > 0 && family.policy().timeUp) return
        val newVol = (actionExecutor.getCurrentVolumePercent() + deltaPercent).coerceIn(0, 100)
        actionExecutor.setVolume(newVol)
        _volumeLevel.value = actionExecutor.getCurrentVolumePercent()
    }

    fun toggleMute() {
        val mute = !actionExecutor.isMuted() && _volumeLevel.value > 0
        if (!mute && family.policy().timeUp) return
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
        const val MIC_SETTINGS_HINT =
            "Микрофоны зөвшөөрөл хаалттай байна. ТВ-ийн Тохиргоо → Апп → Цуурай → Зөвшөөрөл хэсгээс микрофоныг асаана уу."
        /** Tabs the child profile opens only with the parent PIN. */
        val PARENT_TABS = setOf(TvNavTab.SETTINGS, TvNavTab.PHONE, TvNavTab.FAMILY)
        private const val PARENT_UNLOCK_MS = 5 * 60_000L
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
