package com.example

import com.example.data.api.GeminiService
import com.example.data.model.AssistantActionType
import com.example.data.model.TvChannelRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun parseQuickAction_youtube() {
        val action = GeminiService.parseQuickAction("YouTube дээр Монгол ардын дуу тавь")
        assertNotNull(action)
        assertEquals(AssistantActionType.PLAY_YOUTUBE, action?.type)
        assertTrue(action?.query?.contains("Монгол", ignoreCase = true) == true)
    }

    @Test
    fun parseQuickAction_weather() {
        val action = GeminiService.parseQuickAction("Улаанбаатар хотын цаг агаар ямар байна?")
        assertNotNull(action)
        assertEquals(AssistantActionType.SHOW_WEATHER, action?.type)
        assertEquals("Улаанбаатар", action?.query)
    }

    @Test
    fun parseQuickAction_volumeExplicit() {
        val action = GeminiService.parseQuickAction("ТВ-ийн дууг 85 хувь болго")
        assertNotNull(action)
        assertEquals(AssistantActionType.SET_VOLUME, action?.type)
        assertEquals(85, action?.numericValue)
    }

    @Test
    fun parseQuickAction_mute() {
        val action = GeminiService.parseQuickAction("ТВ-ийг чимээгүй болго")
        assertNotNull(action)
        assertEquals(AssistantActionType.MUTE_VOLUME, action?.type)
    }

    @Test
    fun parseQuickAction_channel() {
        val action = GeminiService.parseQuickAction("MNB суваг тавь")
        assertNotNull(action)
        assertEquals(AssistantActionType.CHANGE_CHANNEL, action?.type)
        assertTrue(action?.parameter?.contains("mnb", ignoreCase = true) == true)
    }

    @Test
    fun parseQuickAction_sleepTimer() {
        val action = GeminiService.parseQuickAction("45 минутын дараа зурагт унтраа")
        assertNotNull(action)
        assertEquals(AssistantActionType.SET_SLEEP_TIMER, action?.type)
        assertEquals(45, action?.numericValue)
    }

    @Test
    fun parseQuickAction_ambientMode() {
        val action = GeminiService.parseQuickAction("Зурагтын амрах горим асаа")
        assertNotNull(action)
        assertEquals(AssistantActionType.TRIGGER_AMBIENT_MODE, action?.type)
    }

    @Test
    fun isComplexQuery_classifiesProperly() {
        // Deep philosophical/reasoning questions require Gemini 4 Argon High Thinking
        assertTrue(GeminiService.isComplexQuery("Хиймэл оюун ухаан хүн төрөлхтний ирээдүйд хэрхэн нөлөөлөх вэ? Гүнзгий тайлбарла."))
        assertTrue(GeminiService.isComplexQuery("Шилдэг 3 шинжлэх ухааны уран зөгнөлт киног зөвлөгөө болгон санал болгооч."))

        // Direct hardware commands do not trigger high thinking
        assertFalse(GeminiService.isComplexQuery("Дууг 70 хувь болго"))
        assertFalse(GeminiService.isComplexQuery("Чимээгүй"))
    }

    @Test
    fun channelsRepository_hasEpgPrograms() {
        val channels = TvChannelRepository.channels
        assertTrue(channels.isNotEmpty())
        val mnb = channels.find { it.name.contains("МҮОНТ") || it.name.contains("MNB") }
        assertNotNull(mnb)
        assertTrue(mnb?.schedule?.isNotEmpty() == true)
    }
}
