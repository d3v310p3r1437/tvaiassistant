package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AiThinkingResponse
import com.example.ui.AssistantUiState
import com.example.ui.TvAssistantViewModel
import com.example.ui.TvNavTab
import com.example.ui.components.AiThinkingCard
import com.example.ui.components.AmbientArtScreen
import com.example.ui.components.AudioWaveformVisualizer
import com.example.ui.components.PhoneCompanionScreen
import com.example.ui.components.QuickActionChips
import com.example.ui.components.QuickPromptCarousel
import com.example.ui.components.SettingsScreen
import com.example.ui.components.TvBottomNavigationBar
import com.example.ui.components.TvHeader
import com.example.ui.components.WeatherOverlay
import com.example.ui.components.tvFocusable
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.LiveGreen
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ThinkingGold
import com.example.ui.theme.TvBackground
import com.example.ui.theme.TvSurface
import com.example.ui.theme.TvSurfaceElevated

@Composable
fun TvMainScreen(viewModel: TvAssistantViewModel) {
    val currentTab by viewModel.currentTab.collectAsState()
    val assistantState by viewModel.assistantState.collectAsState()
    val weatherInfo by viewModel.weatherInfo.collectAsState()
    val volumeLevel by viewModel.volumeLevel.collectAsState()
    val weatherError by viewModel.weatherError.collectAsState()
    val speechLanguage by viewModel.speechLanguage.collectAsState()
    val history by viewModel.history.collectAsState()
    val forceHighThinking by viewModel.forceHighThinking.collectAsState()

    val sttListening by viewModel.speechManager.isListening.collectAsState()
    val sttRms by viewModel.speechManager.audioRms.collectAsState()
    val sttText by viewModel.speechManager.transcribedText.collectAsState()
    val speechError by viewModel.speechManager.speechError.collectAsState()
    val isTranscribing by viewModel.speechManager.isTranscribing.collectAsState()

    // Gemini Live conversation (when switched on and online).
    val liveState by viewModel.live.state.collectAsState()
    val liveMic by viewModel.live.micLevel.collectAsState()
    val liveUser by viewModel.live.userText.collectAsState()
    val liveAssistant by viewModel.live.assistantText.collectAsState()
    val liveLatency by viewModel.live.lastLatencyMs.collectAsState()
    val liveOn = liveState in setOf(
        com.example.data.live.LiveState.CONNECTING,
        com.example.data.live.LiveState.LISTENING,
        com.example.data.live.LiveState.ASSISTANT_SPEAKING,
        com.example.data.live.LiveState.RECONNECTING
    )
    val isListening = sttListening || liveOn
    val audioRms = if (liveOn) liveMic else sttRms
    val transcribedText = when {
        liveOn && liveAssistant.isNotBlank() -> "$liveUser\n→ $liveAssistant"
        liveOn -> liveUser
        else -> sttText
    }
    val liveStatus: String? = when (liveState) {
        com.example.data.live.LiveState.CONNECTING -> "Gemini Live-тэй холбогдож байна..."
        com.example.data.live.LiveState.LISTENING -> "Шууд яриа: ярина уу" + (liveLatency?.let { " (сүүлийн хариу $it мс)" } ?: "")
        com.example.data.live.LiveState.ASSISTANT_SPEAKING -> "Туслах ярьж байна, таслан ярьж болно"
        com.example.data.live.LiveState.RECONNECTING -> "Холболтыг сэргээж байна..."
        else -> null
    }

    val isBackgroundRunning by viewModel.isBackgroundServiceRunning.collectAsState()
    val isTtsEnabled by viewModel.isTtsEnabled.collectAsState()

    var manualQueryText by remember { mutableStateOf("") }

    // Handle Back button: return to main Assistant tab if in sub-screen
    BackHandler(enabled = currentTab != TvNavTab.ASSISTANT) {
        viewModel.setTab(TvNavTab.ASSISTANT)
    }

    val familyState by viewModel.familyUi.collectAsState()
    val pinPrompt by viewModel.pinPrompt.collectAsState()
    val banner by viewModel.banner.collectAsState()
    val fontScale by viewModel.fontScale.collectAsState()
    val baseDensity = androidx.compose.ui.platform.LocalDensity.current

    // The elder profile gets larger text everywhere.
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides
            androidx.compose.ui.unit.Density(baseDensity.density, baseDensity.fontScale * fontScale)
    ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompact = maxWidth < 700.dp

        Scaffold(
            containerColor = TvBackground,
            bottomBar = {
                if (isCompact) {
                    TvBottomNavigationBar(
                        currentTab = currentTab,
                        onTabSelected = { viewModel.setTab(it) },
                        modifier = Modifier.navigationBarsPadding()
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                // TV Header with live clock, weather summary, active model, and adaptive layout
                TvHeader(
                    currentTab = currentTab,
                    onTabSelected = { viewModel.setTab(it) },
                    weatherInfo = weatherInfo,
                    volumeLevel = volumeLevel,
                    isMicActive = isListening,
                    onMicClick = {
                        if (isListening) viewModel.stopListening() else viewModel.startListening()
                    },
                    isBackgroundActive = isBackgroundRunning,
                    isCompact = isCompact,
                    profileLabel = familyState.profile.label
                )

                banner?.let { b ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 4.dp)
                            .background(com.example.ui.theme.ThinkingGold.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(b.text, color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        b.channelId?.let { id ->
                            com.example.ui.components.Chip("Сувгийг нээх", selected = false, onClick = { viewModel.watchChannel(id) })
                            androidx.compose.foundation.layout.Spacer(modifier = Modifier.width(10.dp))
                        }
                        com.example.ui.components.Chip("Ойлголоо", selected = false, onClick = { viewModel.dismissBanner() })
                    }
                }

                // Dynamic Main Body. Clipped, so content scrolled up never draws over the tabs
                // (the mic button's glow used to cover the selected tab).
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .padding(
                            horizontal = if (isCompact) 16.dp else 32.dp,
                            vertical = if (isCompact) 8.dp else 12.dp
                        )
                ) {
                    when (currentTab) {
                        TvNavTab.ASSISTANT -> {
                            AssistantDashboard(
                                assistantState = assistantState,
                                isListening = isListening,
                                audioRms = audioRms,
                                transcribedText = transcribedText,
                                speechError = speechError,
                                isTranscribing = isTranscribing,
                                liveStatus = liveStatus,
                                speechLanguage = speechLanguage,
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                manualQueryText = manualQueryText,
                                onQueryChange = { manualQueryText = it },
                                onSubmitQuery = {
                                    viewModel.submitVoicePrompt(it)
                                    manualQueryText = ""
                                },
                                onMicToggle = {
                                    if (isListening) viewModel.stopListening() else viewModel.startListening()
                                },
                                history = history,
                                quickCommands = viewModel.quickCommands,
                                onQuickCommand = { viewModel.submitVoicePrompt(it) },
                                onOpenAmbient = { viewModel.setTab(TvNavTab.AMBIENT) },
                                onOpenAllActions = { viewModel.setTab(TvNavTab.QUICK_ACTIONS) },
                                isCompact = isCompact
                            )
                        }

                        TvNavTab.PHONE -> {
                            PhoneCompanionScreen(
                                state = viewModel.companionUi.collectAsState().value,
                                onNewCode = { viewModel.newPairingCode() },
                                onRemoveDevice = { viewModel.removePhone(it) },
                                relay = viewModel.relayUi.collectAsState().value,
                                onNewRelayCode = { viewModel.newRelayCode() },
                                onRemoveRelayPhone = { viewModel.removeRelayPhone(it) }
                            )
                        }

                        TvNavTab.WEATHER -> {
                            WeatherOverlay(
                                weatherInfo = weatherInfo,
                                errorMessage = weatherError,
                                onCitySelected = { viewModel.loadWeather(it) }
                            )
                        }

                        TvNavTab.QUICK_ACTIONS -> {
                            QuickActionChips(
                                commands = viewModel.quickCommands,
                                onCommandClicked = {
                                    viewModel.setTab(TvNavTab.ASSISTANT)
                                    viewModel.submitVoicePrompt(it)
                                }
                            )
                        }

                        TvNavTab.AMBIENT -> {
                            AmbientArtScreen(
                                weatherInfo = weatherInfo,
                                photo = viewModel.dailyPhoto.collectAsState().value,
                                airQuality = viewModel.airQuality.collectAsState().value,
                                sleepTimerMinutes = viewModel.sleepTimerMinutes.collectAsState().value,
                                onExitAmbient = { viewModel.setTab(TvNavTab.ASSISTANT) }
                            )
                        }

                        TvNavTab.CHANNELS -> {
                            val guideState by viewModel.tvGuide.collectAsState()
                            com.example.ui.components.TvGuideScreen(
                                state = guideState,
                                onWatch = { viewModel.watchChannel(it) },
                                onToggleFavorite = { viewModel.toggleFavoriteChannel(it) },
                                onSetProvider = { viewModel.setPreferredProvider(it) }
                            )
                        }

                        TvNavTab.FAMILY -> {
                            val apps = remember { viewModel.installedApps() }
                            com.example.ui.components.FamilyScreen(
                                state = familyState,
                                installedApps = apps,
                                onSelectProfile = { viewModel.selectProfile(it) },
                                onPlayBrief = {
                                    viewModel.setTab(TvNavTab.ASSISTANT)
                                    viewModel.playMorningBrief()
                                },
                                onSetAutoBrief = { viewModel.setAutoBrief(it) },
                                onSetAmbientPhotos = { viewModel.setAmbientPhotos(it) },
                                onSetLimit = { viewModel.setChildLimit(it) },
                                onSetAppAllowed = { pkg, allowed -> viewModel.setChildAppAllowed(pkg, allowed) },
                                onSetPin = { newPin, current -> viewModel.setParentPin(newPin, current) },
                                onClearPin = { viewModel.clearParentPin(it) },
                                onRunFavorite = {
                                    viewModel.setTab(TvNavTab.ASSISTANT)
                                    viewModel.runFavorite(it)
                                },
                                onRemoveFavorite = { viewModel.removeFavorite(it) },
                                onClearFavorites = { viewModel.clearFavorites() },
                                onRemoveReminder = { viewModel.removeReminder(it) }
                            )
                        }

                        TvNavTab.SETTINGS -> {
                            SettingsScreen(
                                speechLanguage = speechLanguage,
                                onToggleLanguage = { viewModel.toggleLanguage() },
                                forceHighThinking = forceHighThinking,
                                onToggleForceHighThinking = { viewModel.toggleForceHighThinking() },
                                isBackgroundServiceRunning = isBackgroundRunning,
                                onToggleBackgroundService = { viewModel.toggleBackgroundService() },
                                isAiConfigured = viewModel.isAiConfigured,
                                preferGeminiTranscription = viewModel.preferGeminiTranscription.collectAsState().value,
                                onTogglePreferGeminiTranscription = { viewModel.togglePreferGeminiTranscription() },
                                sleepTimerMinutes = viewModel.sleepTimerMinutes.collectAsState().value,
                                onCancelSleepTimer = { viewModel.cancelSleepTimer() },
                                isTtsEnabled = isTtsEnabled,
                                onToggleTts = { viewModel.toggleTts() },
                                liveMode = viewModel.liveMode.collectAsState().value,
                                onToggleLiveMode = { viewModel.toggleLiveMode() },
                                voiceSettings = viewModel.voiceSettings.collectAsState().value,
                                onNextVoice = { viewModel.nextVoice() },
                                onNextPace = { viewModel.nextPace() },
                                onToggleInterruptions = { viewModel.toggleInterruptions() },
                                useGeminiVoice = viewModel.useGeminiVoice.collectAsState().value,
                                onToggleGeminiVoice = { viewModel.toggleGeminiVoice() },
                                onPreviewVoice = { viewModel.previewVoice() },
                                onResetAssistant = { viewModel.resetAssistant() }
                            )
                        }
                    }
                }
            }
        }

        if (familyState.timeUp) {
            com.example.ui.components.TimeUpOverlay(
                onAddMinutes = { viewModel.addChildMinutes(it) },
                onSwitchToAdult = { viewModel.selectProfile(com.example.family.ProfileType.ADULT) }
            )
        }
        pinPrompt?.let { prompt ->
            com.example.ui.components.PinPromptOverlay(
                prompt = prompt,
                onSubmit = { viewModel.submitPin(it) },
                onCancel = { viewModel.cancelPin() }
            )
        }
    }
    }
}

@Composable
fun AssistantDashboard(
    assistantState: AssistantUiState,
    isListening: Boolean,
    audioRms: Float,
    transcribedText: String,
    speechError: String?,
    isTranscribing: Boolean,
    liveStatus: String?,
    speechLanguage: String,
    onToggleLanguage: () -> Unit,
    manualQueryText: String,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onMicToggle: () -> Unit,
    history: List<AiThinkingResponse>,
    quickCommands: List<com.example.data.model.QuickVoiceCommand>,
    onQuickCommand: (String) -> Unit,
    onOpenAmbient: () -> Unit,
    onOpenAllActions: () -> Unit,
    isCompact: Boolean
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("assistant_dashboard_column"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Voice Hero HUD Card
        item {
            VoiceInteractionHud(
                isListening = isListening,
                audioRms = audioRms,
                transcribedText = transcribedText,
                speechError = speechError,
                isTranscribing = isTranscribing,
                liveStatus = liveStatus,
                speechLanguage = speechLanguage,
                onToggleLanguage = onToggleLanguage,
                manualQueryText = manualQueryText,
                onQueryChange = onQueryChange,
                onSubmitQuery = onSubmitQuery,
                onMicToggle = onMicToggle,
                isCompact = isCompact
            )
        }

        // Feature Shortcut Quick Strip (Ambient & All Commands)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Ambient Mode Shortcut Chip
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvSurface)
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp))
                        .tvFocusable(onClick = onOpenAmbient)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(ElectricViolet.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bedtime,
                            contentDescription = null,
                            tint = ElectricViolet,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Амрах горим",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Цаг, цаг агаар, зураг",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // All Quick Actions Shortcut Chip
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(TvSurface)
                        .border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp))
                        .tvFocusable(onClick = onOpenAllActions)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(ThinkingGold.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = null,
                            tint = ThinkingGold,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Бүх тушаалууд",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Бүх бэлэн тушаал",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Active State Display: Thinking or Result
        when (assistantState) {
            is AssistantUiState.Thinking -> {
                item {
                    ThinkingStateCard(
                        prompt = assistantState.prompt,
                        model = assistantState.model,
                        isHighThinking = assistantState.isHighThinking
                    )
                }
            }
            is AssistantUiState.Success -> {
                item {
                    AiThinkingCard(response = assistantState.response)
                }
            }
            is AssistantUiState.Error -> {
                item {
                    ErrorStateCard(errorMessage = assistantState.message)
                }
            }
            is AssistantUiState.Idle,
            is AssistantUiState.Listening -> {
                if (history.isNotEmpty()) {
                    item {
                        AiThinkingCard(response = history.first())
                    }
                }
            }
        }

        // Quick Prompt Suggestions Carousel (Smooth Horizontal Flow)
        item {
            QuickPromptCarousel(
                commands = quickCommands,
                onCommandClicked = onQuickCommand
            )
        }

        // Previous Interaction History
        if (history.size > 1) {
            item {
                Text(
                    text = "Өмнөх харилцан ярианууд",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                )
            }

            items(history.drop(1)) { hist ->
                AiThinkingCard(response = hist)
            }
        }

        item {
            Spacer(modifier = Modifier.height(30.dp))
        }
    }
}

@Composable
fun VoiceInteractionHud(
    isListening: Boolean,
    audioRms: Float,
    transcribedText: String,
    speechError: String?,
    isTranscribing: Boolean,
    liveStatus: String?,
    speechLanguage: String,
    onToggleLanguage: () -> Unit,
    manualQueryText: String,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onMicToggle: () -> Unit,
    isCompact: Boolean
) {
    val infiniteTransition = rememberInfiniteTransition(label = "halo")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF131D31)
                    )
                )
            )
            .border(
                width = 1.5.dp,
                brush = Brush.horizontalGradient(
                    if (isListening) listOf(NeonCyan, ElectricViolet)
                    else listOf(Color(0xFF1E293B), Color(0xFF334155))
                ),
                shape = RoundedCornerShape(24.dp)
            )
            .padding(if (isCompact) 18.dp else 24.dp)
    ) {
        // Voice Status Bar + Language Switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Status Indicator Dot + Title
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (isListening) NeonCyan else LiveGreen)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        liveStatus != null -> liveStatus
                        isTranscribing -> "Gemini яриаг бичиж байна..."
                        isListening -> "Таныг сонсож байна... Ярина уу"
                        else -> "Дуут туслах бэлэн"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isListening) NeonCyan else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))

            // Language Pill Button
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF1E293B))
                    .border(1.dp, Color(0xFF334155), RoundedCornerShape(14.dp))
                    .tvFocusable(onClick = onToggleLanguage)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (speechLanguage.startsWith("mn")) "Хэл: Монгол" else "Хэл: English",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = NeonCyan
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Center Hero Microphone Area with Animated Halo
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(68.dp),
                contentAlignment = Alignment.Center
            ) {
                // Animated Pulsing Halo Ring
                if (isListening) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(NeonCyan.copy(alpha = 0.25f))
                    )
                }

                // Microphone Main Button
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            if (isListening) Brush.radialGradient(listOf(NeonCyan, Color(0xFF0091EA)))
                            else Brush.linearGradient(listOf(ElectricViolet, ElectricIndigo))
                        )
                        .border(
                            2.dp,
                            if (isListening) Color.White else NeonCyan.copy(alpha = 0.5f),
                            CircleShape
                        )
                        .tvFocusable(onClick = onMicToggle, shape = CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.Stop else Icons.Default.Mic,
                        contentDescription = "Mic Toggle",
                        tint = if (isListening) Color.Black else Color.White,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isListening) "Дуут тушаалаа өгнө үү" else "Микрофоны товчийг дараад ярина уу",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "YouTube дээр дуу хайх, цаг агаар шалгах, суваг солих тушаал дэмжинэ",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8),
                    lineHeight = 16.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Live Audio Waveform when listening
        AnimatedVisibility(
            visible = isListening,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.padding(top = 16.dp)) {
                AudioWaveformVisualizer(rmsLevel = audioRms)
                if (transcribedText.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF1E293B).copy(alpha = 0.8f))
                            .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Text(
                            text = "\"$transcribedText\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = NeonCyan,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (speechError != null && !isListening) {
            Text(
                text = speechError,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFF5252),
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Manual Query Input Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = manualQueryText,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = "Эсвэл бичиж асуух (OK дарж гар нээнэ)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF64748B)
                    )
                },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = Color(0xFF334155),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedContainerColor = Color(0xFF070B12),
                    unfocusedContainerColor = Color(0xFF070B12)
                ),
                singleLine = true,
                // On a TV the keyboard opens when OK is pressed, not when the remote passes over the field.
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    showKeyboardOnFocus = false,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Send
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                    onSend = { if (manualQueryText.isNotBlank()) onSubmitQuery(manualQueryText) }
                )
            )

            IconButton(
                onClick = {
                    if (manualQueryText.isNotBlank()) {
                        onSubmitQuery(manualQueryText)
                    }
                },
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        if (manualQueryText.isNotBlank()) NeonCyan
                        else Color(0xFF1E293B)
                    )
                    .tvFocusable(
                        onClick = {
                            if (manualQueryText.isNotBlank()) {
                                onSubmitQuery(manualQueryText)
                            }
                        },
                        shape = RoundedCornerShape(16.dp)
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (manualQueryText.isNotBlank()) Color.Black else Color(0xFF64748B),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun ThinkingStateCard(
    prompt: String,
    model: String,
    isHighThinking: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF0F172A))
            .border(
                width = 2.dp,
                brush = Brush.horizontalGradient(
                    if (isHighThinking) listOf(ThinkingGold, ElectricViolet)
                    else listOf(NeonCyan, ElectricIndigo)
                ),
                shape = RoundedCornerShape(22.dp)
            )
            .padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Psychology,
                contentDescription = "Thinking",
                tint = if (isHighThinking) ThinkingGold else NeonCyan,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (isHighThinking) "$model • Гүнзгий бодож байна..." else "$model • Боловсруулж байна...",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isHighThinking) ThinkingGold else NeonCyan
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = "\"$prompt\"",
            style = MaterialTheme.typography.bodyLarge,
            color = Color.White,
            fontWeight = FontWeight.SemiBold
        )

        Spacer(modifier = Modifier.height(16.dp))

        CircularProgressIndicator(
            color = if (isHighThinking) ThinkingGold else NeonCyan,
            strokeWidth = 3.dp,
            modifier = Modifier.size(36.dp)
        )

        Spacer(modifier = Modifier.height(12.dp))

        AudioWaveformVisualizer(rmsLevel = 0.5f, isThinking = true)
    }
}

@Composable
fun ErrorStateCard(errorMessage: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF3E1212),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFF5252)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = errorMessage,
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFFF8A80),
            modifier = Modifier.padding(16.dp)
        )
    }
}
