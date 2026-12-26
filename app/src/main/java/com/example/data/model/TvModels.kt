package com.example.data.model

data class EpgProgram(
    val time: String,
    val title: String,
    val description: String,
    val isLiveNow: Boolean = false
)

data class TvChannel(
    val id: String,
    val channelNumber: Int,
    val name: String,
    val category: String,
    val description: String,
    val streamUrl: String,
    val logoText: String,
    val colorHex: Long = 0xFF1976D2,
    val schedule: List<EpgProgram> = emptyList()
)

data class WeatherInfo(
    val cityName: String,
    val temperature: Double,
    val windSpeed: Double,
    val humidity: Int,
    val weatherCode: Int,
    val conditionDescription: String,
    val isDay: Boolean = true
)

enum class AssistantActionType {
    PLAY_YOUTUBE,
    SHOW_WEATHER,
    SET_VOLUME,
    MUTE_VOLUME,
    UNMUTE_VOLUME,
    OPEN_APP,
    CHANGE_CHANNEL,
    SET_SLEEP_TIMER,
    TRIGGER_AMBIENT_MODE,
    ANSWER_QUESTION,
    UNKNOWN
}

data class AssistantAction(
    val type: AssistantActionType,
    val label: String,
    val query: String = "",
    val parameter: String = "",
    val numericValue: Int? = null,
    val statusMessage: String = ""
)

data class AiThinkingResponse(
    val rawPrompt: String,
    val thinkingProcess: String = "",
    val finalAnswer: String,
    val action: AssistantAction? = null,
    val isThinkingActive: Boolean = false,
    val modelUsed: String = "gemini-4-argon"
)

data class QuickVoiceCommand(
    val id: String,
    val title: String,
    val commandText: String,
    val category: String,
    val isHighThinking: Boolean = false,
    val iconName: String = "mic"
)
