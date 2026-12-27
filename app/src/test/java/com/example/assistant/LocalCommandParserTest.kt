package com.example.assistant

import com.example.data.assistant.LocalCommandParser
import com.example.data.assistant.ModelRouter
import com.example.data.model.AssistantActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalCommandParserTest {

    @Test
    fun explicitVolume() {
        val a = LocalCommandParser.parse("Дууг 30 болго")!!
        assertEquals(AssistantActionType.SET_VOLUME, a.type)
        assertEquals(30, a.numericValue)
        assertEquals(85, LocalCommandParser.parse("ТВ-ийн дууг 85 хувь болго")!!.numericValue)
        assertEquals(20, LocalCommandParser.parse("volume 20%")!!.numericValue)
    }

    @Test
    fun stepVolume() {
        assertEquals("up", LocalCommandParser.parse("дуу чангал")!!.parameter)
        assertEquals("down", LocalCommandParser.parse("дууг намсга")!!.parameter)
        assertEquals("up", LocalCommandParser.parse("volume up")!!.parameter)
    }

    @Test
    fun muteAndUnmute() {
        assertEquals(AssistantActionType.MUTE_VOLUME, LocalCommandParser.parse("Чимээгүй болго")!!.type)
        assertEquals(AssistantActionType.MUTE_VOLUME, LocalCommandParser.parse("дууг хаа")!!.type)
        assertEquals(AssistantActionType.UNMUTE_VOLUME, LocalCommandParser.parse("дууг нээ")!!.type)
        assertEquals(AssistantActionType.UNMUTE_VOLUME, LocalCommandParser.parse("unmute")!!.type)
    }

    @Test
    fun songRequests_areNotVolumeCommands() {
        // "дуу" also means "song"; these must not change the volume.
        assertNull(LocalCommandParser.parse("Монгол дуу тавь"))
        assertNull(LocalCommandParser.parse("YouTube дээр 90-ээд оны дуу"))
        assertNull(LocalCommandParser.parse("Сарантуяагийн дуу 2 тоглуул"))
    }

    @Test
    fun otherCommands_areLeftToGemini() {
        assertNull(LocalCommandParser.parse("Цаг агаар ямар байна"))
        assertNull(LocalCommandParser.parse("дууны түвшин хэд байгаа бол, бас кино санал болгооч"))
        assertNull(LocalCommandParser.parse("дууг 150 болго"))
        assertNull(LocalCommandParser.parse(""))
    }

    @Test
    fun openApp_offline() {
        val a = LocalCommandParser.parse("YouTube нээ")!!
        assertEquals(AssistantActionType.OPEN_APP, a.type)
        assertEquals("youtube", a.parameter)
        assertEquals("netflix", LocalCommandParser.parse("Netflix-ийг нээ")!!.parameter)
        assertEquals("spotify", LocalCommandParser.parse("open Spotify")!!.parameter)
        // "дууг нээ" is unmute, not an app called "дууг".
        assertEquals(AssistantActionType.UNMUTE_VOLUME, LocalCommandParser.parse("дууг нээ")!!.type)
        assertNull(LocalCommandParser.parse("нээ"))
    }

    @Test
    fun sleepTimer_offline() {
        val a = LocalCommandParser.parse("30 минутын дараа дууг хаа")!!
        assertEquals(AssistantActionType.SET_SLEEP_TIMER, a.type)
        assertEquals(30, a.numericValue)
        assertEquals(45, LocalCommandParser.parse("45 минутын дараа унтраа")!!.numericValue)
        assertEquals(0, LocalCommandParser.parse("унтах цагийг цуцал")!!.numericValue)
        assertNull(LocalCommandParser.parse("500 минутын дараа унтраа"))
        assertNull(LocalCommandParser.parse("30 минутын дараа"))
    }

    @Test
    fun modelRouter() {
        assertTrue(ModelRouter.needsDeepThinking("Хар нүх яагаад үүсдэг вэ?", false))
        assertTrue(ModelRouter.needsDeepThinking("Дууг 30 болго", true))
        assertFalse(ModelRouter.needsDeepThinking("Дууг 30 болго", false))
        assertEquals("gemini-4-argon", ModelRouter.modelFor(true))
        assertEquals("gemini-3.8-flash", ModelRouter.modelFor(false))
    }
}
