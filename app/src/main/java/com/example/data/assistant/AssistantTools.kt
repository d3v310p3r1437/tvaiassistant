package com.example.data.assistant

import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType

/**
 * The actions Gemini may ask the TV to perform. The names and parameters here are the single source
 * of truth: [com.example.data.api.GeminiService] builds its function declarations from them and
 * [ToolCallMapper] turns the model's calls back into [AssistantAction]s.
 */
object AssistantTools {
    const val SET_VOLUME = "set_volume"
    const val MUTE = "mute"
    const val OPEN_APP = "open_app"
    const val PLAY_YOUTUBE = "play_youtube"
    const val GET_WEATHER = "get_weather"
    const val PLAY_CHANNEL = "play_channel"
    const val SET_SLEEP_TIMER = "set_sleep_timer"
    const val SET_REMINDER = "set_reminder"
    const val MORNING_BRIEF = "morning_brief"
    const val CLEAR_HISTORY = "clear_history"

    // Parameter names
    const val P_LEVEL = "level"
    const val P_DIRECTION = "direction"
    const val P_MUTED = "muted"
    const val P_APP_NAME = "app_name"
    const val P_QUERY = "query"
    const val P_CITY = "city"
    const val P_CHANNEL = "channel"
    const val P_MINUTES = "minutes"
    const val P_TEXT = "text"
    const val P_TIME = "time"
    const val P_DAY = "day"
    const val P_PROVIDER = "provider"

    const val DIRECTION_UP = "up"
    const val DIRECTION_DOWN = "down"

    val ALL = listOf(
        SET_VOLUME, MUTE, OPEN_APP, PLAY_YOUTUBE, GET_WEATHER, PLAY_CHANNEL, SET_SLEEP_TIMER,
        SET_REMINDER, MORNING_BRIEF, CLEAR_HISTORY
    )

    /** Volume change used for "louder" / "quieter" when no level is given. */
    const val VOLUME_STEP_PERCENT = 10

    /** Longest sleep timer the app accepts, in minutes. */
    const val MAX_SLEEP_MINUTES = 240
}

/** A function call from the model with its arguments already flattened to strings. */
data class ToolCall(val name: String, val args: Map<String, String?>)

sealed interface ToolMapping {
    data class Action(val action: AssistantAction) : ToolMapping

    /** The call could not be used as is. [question] is what to say back to the user. */
    data class Invalid(val question: String) : ToolMapping
}

object ToolCallMapper {

    fun map(call: ToolCall): ToolMapping {
        val args = call.args.mapValues { it.value?.trim()?.takeIf { v -> v.isNotEmpty() && v != "null" } }
        return when (call.name) {
            AssistantTools.SET_VOLUME -> mapVolume(args)
            AssistantTools.MUTE -> {
                val muted = args[AssistantTools.P_MUTED]?.lowercase()
                if (muted == "false") {
                    action(AssistantActionType.UNMUTE_VOLUME, "Дуу нээх")
                } else {
                    action(AssistantActionType.MUTE_VOLUME, "Чимээгүй болгох")
                }
            }
            AssistantTools.OPEN_APP -> {
                val name = args[AssistantTools.P_APP_NAME]
                    ?: return ToolMapping.Invalid("Аль аппыг нээх вэ?")
                action(AssistantActionType.OPEN_APP, "Апп нээх", parameter = name)
            }
            AssistantTools.PLAY_YOUTUBE -> {
                val query = args[AssistantTools.P_QUERY]
                    ?: return ToolMapping.Invalid("YouTube дээр юу хайх вэ?")
                action(AssistantActionType.PLAY_YOUTUBE, "YouTube хайлт", query = query)
            }
            AssistantTools.GET_WEATHER -> {
                val city = args[AssistantTools.P_CITY]
                    ?: return ToolMapping.Invalid("Аль хотын цаг агаарыг харах вэ?")
                action(AssistantActionType.SHOW_WEATHER, "Цаг агаар", query = city)
            }
            AssistantTools.PLAY_CHANNEL -> {
                val channel = args[AssistantTools.P_CHANNEL]
                    ?: return ToolMapping.Invalid("Аль сувгийг үзэх вэ?")
                // query carries the app the user named (Voo, Look TV, MOTV.mn), if any.
                action(AssistantActionType.CHANGE_CHANNEL, "Суваг", parameter = channel, query = args[AssistantTools.P_PROVIDER].orEmpty())
            }
            AssistantTools.SET_SLEEP_TIMER -> {
                val minutes = args[AssistantTools.P_MINUTES]?.toDoubleOrNull()?.toInt()
                    ?: return ToolMapping.Invalid("Хэдэн минутын дараа дууг хаах вэ?")
                if (minutes < 0 || minutes > AssistantTools.MAX_SLEEP_MINUTES) {
                    return ToolMapping.Invalid(
                        "Унтах цагийг 1-ээс ${AssistantTools.MAX_SLEEP_MINUTES} минут хүртэл тохируулж болно. Хэдэн минут болгох вэ?"
                    )
                }
                action(AssistantActionType.SET_SLEEP_TIMER, "Унтах цаг", numericValue = minutes)
            }
            AssistantTools.SET_REMINDER -> {
                val text = args[AssistantTools.P_TEXT]?.take(120)
                    ?: return ToolMapping.Invalid("Юуг сануулах вэ?")
                val clock = com.example.family.parseClock(args[AssistantTools.P_TIME])
                    ?: return ToolMapping.Invalid("Хэдэн цагт сануулах вэ?")
                val day = com.example.family.ReminderDay.parse(args[AssistantTools.P_DAY])
                    ?: return ToolMapping.Invalid("Өнөөдөр, маргааш уу, эсвэл өдөр бүр үү?")
                // An optional channel lets the reminder offer to open it when the time comes.
                val channel = com.example.tvguide.TvGuide.findChannel(args[AssistantTools.P_CHANNEL])?.id.orEmpty()
                action(
                    AssistantActionType.SET_REMINDER, "Сануулга",
                    query = text,
                    parameter = "${day.word}|%02d:%02d".format(clock.first, clock.second) + if (channel.isEmpty()) "" else "|$channel"
                )
            }
            AssistantTools.MORNING_BRIEF -> action(AssistantActionType.SHOW_BRIEF, "Өглөөний товч")
            AssistantTools.CLEAR_HISTORY -> action(AssistantActionType.CLEAR_HISTORY, "Түүх устгах")
            else -> ToolMapping.Invalid("Уучлаарай, энэ үйлдлийг би хийж чадахгүй.")
        }
    }

    private fun mapVolume(args: Map<String, String?>): ToolMapping {
        val level = args[AssistantTools.P_LEVEL]?.toDoubleOrNull()?.toInt()
        if (level != null) {
            if (level !in 0..100) return ToolMapping.Invalid("Дууны түвшинг 0-ээс 100 хооронд хэлнэ үү.")
            return action(AssistantActionType.SET_VOLUME, "Дуу $level%", numericValue = level)
        }
        return when (args[AssistantTools.P_DIRECTION]?.lowercase()) {
            AssistantTools.DIRECTION_UP ->
                action(AssistantActionType.STEP_VOLUME, "Дуу чангалах", parameter = AssistantTools.DIRECTION_UP)
            AssistantTools.DIRECTION_DOWN ->
                action(AssistantActionType.STEP_VOLUME, "Дуу намсгах", parameter = AssistantTools.DIRECTION_DOWN)
            else -> ToolMapping.Invalid("Дууг хэд болгох вэ? Жишээ нь \"дууг 30 болго\".")
        }
    }

    private fun action(
        type: AssistantActionType,
        label: String,
        query: String = "",
        parameter: String = "",
        numericValue: Int? = null
    ) = ToolMapping.Action(AssistantAction(type, label, query, parameter, numericValue))
}
