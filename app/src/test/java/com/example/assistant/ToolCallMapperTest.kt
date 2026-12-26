package com.example.assistant

import com.example.data.assistant.AssistantTools
import com.example.data.assistant.ToolCall
import com.example.data.assistant.ToolCallMapper
import com.example.data.assistant.ToolMapping
import com.example.data.model.AssistantActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCallMapperTest {

    private fun action(name: String, vararg args: Pair<String, String?>) =
        (ToolCallMapper.map(ToolCall(name, mapOf(*args))) as ToolMapping.Action).action

    private fun isQuestion(name: String, vararg args: Pair<String, String?>) =
        ToolCallMapper.map(ToolCall(name, mapOf(*args))) is ToolMapping.Invalid

    @Test
    fun setVolume_withLevel() {
        val a = action(AssistantTools.SET_VOLUME, "level" to "35")
        assertEquals(AssistantActionType.SET_VOLUME, a.type)
        assertEquals(35, a.numericValue)
    }

    @Test
    fun setVolume_levelAsDecimalFromJson() {
        assertEquals(40, action(AssistantTools.SET_VOLUME, "level" to "40.0").numericValue)
    }

    @Test
    fun setVolume_direction() {
        val up = action(AssistantTools.SET_VOLUME, "direction" to "up")
        assertEquals(AssistantActionType.STEP_VOLUME, up.type)
        assertEquals("up", up.parameter)
        assertEquals("down", action(AssistantTools.SET_VOLUME, "direction" to "down").parameter)
    }

    @Test
    fun setVolume_outOfRangeOrMissing_asksBack() {
        assertTrue(isQuestion(AssistantTools.SET_VOLUME, "level" to "150"))
        assertTrue(isQuestion(AssistantTools.SET_VOLUME))
        assertTrue(isQuestion(AssistantTools.SET_VOLUME, "direction" to "sideways"))
    }

    @Test
    fun mute_andUnmute() {
        assertEquals(AssistantActionType.MUTE_VOLUME, action(AssistantTools.MUTE, "muted" to "true").type)
        assertEquals(AssistantActionType.UNMUTE_VOLUME, action(AssistantTools.MUTE, "muted" to "false").type)
    }

    @Test
    fun textArguments_areTrimmedAndRequired() {
        assertEquals("Netflix", action(AssistantTools.OPEN_APP, "app_name" to "  Netflix ").parameter)
        assertEquals("ардын дуу", action(AssistantTools.PLAY_YOUTUBE, "query" to "ардын дуу").query)
        assertEquals("Дархан", action(AssistantTools.GET_WEATHER, "city" to "Дархан").query)
        assertEquals("MNB", action(AssistantTools.PLAY_CHANNEL, "channel" to "MNB").parameter)
        assertTrue(isQuestion(AssistantTools.OPEN_APP, "app_name" to " "))
        assertTrue(isQuestion(AssistantTools.PLAY_YOUTUBE, "query" to null))
        assertTrue(isQuestion(AssistantTools.GET_WEATHER, "city" to "null"))
    }

    @Test
    fun sleepTimer_bounds() {
        assertEquals(45, action(AssistantTools.SET_SLEEP_TIMER, "minutes" to "45").numericValue)
        assertEquals(0, action(AssistantTools.SET_SLEEP_TIMER, "minutes" to "0").numericValue)
        assertTrue(isQuestion(AssistantTools.SET_SLEEP_TIMER, "minutes" to "-5"))
        assertTrue(isQuestion(AssistantTools.SET_SLEEP_TIMER, "minutes" to "999"))
        assertTrue(isQuestion(AssistantTools.SET_SLEEP_TIMER))
    }

    @Test
    fun unknownTool_saysCannot() {
        val result = ToolCallMapper.map(ToolCall("turn_off_tv", emptyMap()))
        assertTrue(result is ToolMapping.Invalid)
        assertTrue((result as ToolMapping.Invalid).question.contains("чадахгүй"))
    }

    @Test
    fun everyDeclaredToolIsMapped() {
        for (name in AssistantTools.ALL) {
            val result = ToolCallMapper.map(ToolCall(name, emptyMap()))
            if (result is ToolMapping.Invalid) {
                assertTrue("$name should ask a question, not refuse", !result.question.contains("чадахгүй"))
            }
        }
    }
}
