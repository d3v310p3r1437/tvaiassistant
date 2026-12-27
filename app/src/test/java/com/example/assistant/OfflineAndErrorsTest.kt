package com.example.assistant

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.BrainResult
import com.example.data.api.GeminiErrors
import com.example.data.assistant.AssistantEngine
import com.example.data.model.ActionOutcome
import com.example.data.model.AssistantActionType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OfflineAndErrorsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun withoutInternetGeminiIsNotCalledAndVolumeStillWorks() = runTest {
        var asked = false
        val engine = AssistantEngine(
            context,
            brain = { _, _, _ -> asked = true; BrainResult.NotConfigured },
            isOnline = { false },
            runAction = { action, _ -> ActionOutcome(action, "ok", true) }
        )
        val volume = engine.process("дууг 30 болго", forceDeep = false, canStartActivities = true)
        assertFalse(asked)
        assertEquals(AssistantActionType.SET_VOLUME, volume.actions.single().type)
        val question = engine.process("Монголын нийслэл аль вэ?", forceDeep = false, canStartActivities = true)
        assertEquals(GeminiErrors.NO_INTERNET, question.finalAnswer)
    }

    @Test
    fun errorsSayWhatToFix() {
        assertTrue(GeminiErrors.describe("QuotaExceededException", null).contains("хязгаар"))
        assertTrue(GeminiErrors.describe("ServerException", "Firebase App Check token is invalid").contains("App Check"))
        assertTrue(GeminiErrors.describe("ServiceDisabledException", null).contains("AI Logic"))
        assertEquals(GeminiErrors.TIMEOUT, GeminiErrors.describe("RequestTimeoutException", null))
        assertEquals(GeminiErrors.GENERAL, GeminiErrors.describe("ServerException", "500"))
        // A network error under Firebase's own exception still reads as "no internet".
        val wrapped = RuntimeException("request failed", UnknownHostException("Unable to resolve host"))
        assertEquals(GeminiErrors.NO_INTERNET, GeminiErrors.describe(wrapped))
    }
}
