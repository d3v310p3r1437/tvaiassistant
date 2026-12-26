package com.example.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.BrainResult
import com.example.data.api.ChatTurn
import com.example.data.assistant.AssistantEngine
import com.example.data.assistant.ToolCall
import com.example.data.model.ActionOutcome
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AssistantEngineTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val executed = mutableListOf<AssistantAction>()
    private val seenHistory = mutableListOf<List<ChatTurn>>()

    private fun engine(reply: (String) -> BrainResult, succeed: Boolean = true) = AssistantEngine(
        context,
        brain = { prompt, _, history ->
            seenHistory += history
            reply(prompt)
        },
        runAction = { action, _ ->
            executed += action
            ActionOutcome(action, "done ${action.type}", succeed)
        }
    )

    @Test
    fun toolCall_runsActionAndSpeaksItsRealResult() = runTest {
        val e = engine({ BrainResult.Reply("Би дууг 30 болголоо!", "", listOf(ToolCall("set_volume", mapOf("level" to "30"))), "gemini-3.8-flash") })
        val r = e.process("дууг 30 болго", forceDeep = false, canStartActivities = true)
        assertEquals(1, executed.size)
        assertEquals(30, executed.first().numericValue)
        assertEquals("done SET_VOLUME", r.finalAnswer)
        assertEquals("gemini-3.8-flash", r.modelUsed)
    }

    @Test
    fun failedAction_isReportedAsFailed() = runTest {
        val e = engine({ BrainResult.Reply("", "", listOf(ToolCall("play_channel", mapOf("channel" to "MNB"))), "m") }, succeed = false)
        val r = e.process("MNB тавь", false, true)
        assertFalse(r.outcomes.single().succeeded)
    }

    @Test
    fun invalidCall_asksInsteadOfActing() = runTest {
        val e = engine({ BrainResult.Reply("", "", listOf(ToolCall("open_app", emptyMap())), "m") })
        val r = e.process("нээ", false, true)
        assertTrue(executed.isEmpty())
        assertEquals("Аль аппыг нээх вэ?", r.finalAnswer)
    }

    @Test
    fun plainAnswer_andThoughtsArePassedThrough() = runTest {
        val e = engine({ BrainResult.Reply("Сайн байна уу", "thinking...", emptyList(), "gemini-4-argon") })
        val r = e.process("Яагаад тэнгэр цэнхэр вэ?", false, true)
        assertEquals("Сайн байна уу", r.finalAnswer)
        assertEquals("thinking...", r.thinkingProcess)
        assertTrue(r.isThinkingActive)
    }

    @Test
    fun notConfigured_stillHandlesVolumeOffline_andSaysSoOtherwise() = runTest {
        val e = engine({ BrainResult.NotConfigured })
        val volume = e.process("дууг 40 болго", false, true)
        assertEquals(AssistantActionType.SET_VOLUME, executed.single().type)
        assertEquals(AssistantEngine.OFFLINE_LABEL, volume.modelUsed)

        val other = e.process("YouTube дээр ардын дуу хай", false, true)
        assertEquals(1, executed.size)
        assertTrue(other.finalAnswer.contains("Firebase"))
    }

    @Test
    fun networkFailure_isSaidHonestly() = runTest {
        val e = engine({ BrainResult.Failed("Gemini-тэй холбогдож чадсангүй.") })
        val r = e.process("Кино санал болго", false, true)
        assertEquals("Gemini-тэй холбогдож чадсангүй.", r.finalAnswer)
        assertTrue(r.outcomes.isEmpty())
    }

    @Test
    fun history_isSentWithLaterQuestions() = runTest {
        val e = engine({ BrainResult.Reply("Аль хотын?", "", emptyList(), "m") })
        e.process("цаг агаар", false, true)
        e.process("Дархан", false, true)
        assertEquals(0, seenHistory[0].size)
        assertEquals(listOf(ChatTurn(true, "цаг агаар"), ChatTurn(false, "Аль хотын?")), seenHistory[1])
        e.clearHistory()
        e.process("сайн уу", false, true)
        assertEquals(0, seenHistory[2].size)
    }

    @Test
    fun composeAnswer_neverClaimsWithoutAnAction() {
        assertEquals("Уучлаарай, хариулт ирсэнгүй. Дахин хэлнэ үү.", AssistantEngine.composeAnswer("", emptyList(), emptyList()))
        val outcome = ActionOutcome(AssistantAction(AssistantActionType.MUTE_VOLUME, "m"), "Дууг хаалаа.", true)
        assertEquals("Дууг хаалаа.", AssistantEngine.composeAnswer("Хийлээ!", listOf(outcome), emptyList()))
    }
}
