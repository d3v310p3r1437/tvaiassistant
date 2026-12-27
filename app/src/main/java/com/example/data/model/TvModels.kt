package com.example.data.model

data class WeatherInfo(
    val cityName: String,
    val temperature: Double,
    val windSpeed: Double,
    /** Relative humidity in percent, or null when the weather service did not return it. */
    val humidity: Int?,
    val weatherCode: Int,
    val conditionDescription: String,
    val isDay: Boolean = true
)

enum class AssistantActionType {
    PLAY_YOUTUBE,
    SHOW_WEATHER,
    SET_VOLUME,
    STEP_VOLUME,
    MUTE_VOLUME,
    UNMUTE_VOLUME,
    OPEN_APP,
    CHANGE_CHANNEL,
    SET_SLEEP_TIMER,
    SET_REMINDER,
    SHOW_BRIEF,
    CLEAR_HISTORY
}

data class AssistantAction(
    val type: AssistantActionType,
    val label: String,
    val query: String = "",
    val parameter: String = "",
    val numericValue: Int? = null
)

/** Result of carrying out one action on the TV. [succeeded] is false when the app could not do it. */
data class ActionOutcome(
    val action: AssistantAction,
    val message: String,
    val succeeded: Boolean
)

data class AiThinkingResponse(
    val rawPrompt: String,
    /** The model's own thought summary. Empty when the model returned none. */
    val thinkingProcess: String = "",
    val finalAnswer: String,
    val actions: List<AssistantAction> = emptyList(),
    val outcomes: List<ActionOutcome> = emptyList(),
    val isThinkingActive: Boolean = false,
    /** Model id that produced the answer, or a short label such as "offline" for on-device handling. */
    val modelUsed: String
)

data class QuickVoiceCommand(
    val id: String,
    val title: String,
    val commandText: String,
    val category: String,
    val isHighThinking: Boolean = false,
    val iconName: String = "mic"
)
