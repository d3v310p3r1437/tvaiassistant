package com.example.data.assistant

import android.content.Context
import com.example.data.api.BrainResult
import com.example.data.api.ChatTurn
import com.example.data.api.GeminiErrors
import com.example.data.api.GeminiService
import com.example.data.model.ActionOutcome
import com.example.data.model.AiThinkingResponse
import com.example.data.model.AssistantAction

/** Asks the model about one prompt. Replaced by a fake in tests. */
typealias Brain = suspend (prompt: String, deep: Boolean, history: List<ChatTurn>) -> BrainResult

/**
 * Turns one user command into actions and a spoken answer.
 *
 * Gemini decides which action to call. When Gemini cannot be reached, a small on-device parser
 * still handles volume commands; anything else gets an honest "I can't right now".
 */
class AssistantEngine(
    private val context: Context,
    /** True while the child profile is on: child-safe instructions, fast mode, no history kept. */
    private val isChild: () -> Boolean = { false },
    private val brain: Brain = { prompt, deep, history -> GeminiService.ask(context, prompt, deep, history, child = isChild()) },
    /** False when the TV has no working internet: answer on the device at once instead of waiting. */
    private val isOnline: () -> Boolean = { true },
    private val runAction: suspend (AssistantAction, Boolean) -> ActionOutcome
) {

    private val history = ArrayDeque<ChatTurn>()

    fun clearHistory() = synchronized(history) { history.clear() }

    suspend fun process(prompt: String, forceDeep: Boolean, canStartActivities: Boolean): AiThinkingResponse {
        val child = isChild()
        val deep = !child && ModelRouter.needsDeepThinking(prompt, forceDeep)
        if (child) clearHistory()
        val pastTurns = synchronized(history) { history.toList() }

        val result = if (isOnline()) brain(prompt, deep, pastTurns) else BrainResult.Failed(GeminiErrors.NO_INTERNET)
        val response = when (result) {
            is BrainResult.Reply -> handleReply(prompt, result, deep, canStartActivities)
            BrainResult.NotConfigured -> offline(
                prompt,
                "AI холбогдоогүй байна: Firebase тохиргоо хийгдээгүй. Одоогоор зөвхөн дууны тушаал ажиллана.",
                canStartActivities
            )
            is BrainResult.Failed -> offline(prompt, result.userMessage, canStartActivities)
        }

        if (child) return response
        synchronized(history) {
            history.addLast(ChatTurn(fromUser = true, text = prompt))
            history.addLast(ChatTurn(fromUser = false, text = response.finalAnswer))
            while (history.size > MAX_HISTORY_TURNS) history.removeFirst()
        }
        return response
    }

    private suspend fun handleReply(
        prompt: String,
        reply: BrainResult.Reply,
        deep: Boolean,
        canStartActivities: Boolean
    ): AiThinkingResponse {
        val actions = mutableListOf<AssistantAction>()
        val outcomes = mutableListOf<ActionOutcome>()
        val questions = mutableListOf<String>()

        for (call in reply.toolCalls) {
            when (val mapped = ToolCallMapper.map(call)) {
                is ToolMapping.Action -> {
                    actions += mapped.action
                    outcomes += runAction(mapped.action, canStartActivities)
                }
                is ToolMapping.Invalid -> questions += mapped.question
            }
        }

        val answer = composeAnswer(reply.text, outcomes, questions)
        return AiThinkingResponse(
            rawPrompt = prompt,
            thinkingProcess = reply.thoughts,
            finalAnswer = answer,
            actions = actions,
            outcomes = outcomes,
            isThinkingActive = deep,
            modelUsed = reply.model
        )
    }

    private suspend fun offline(prompt: String, reason: String, canStartActivities: Boolean): AiThinkingResponse {
        val local = LocalCommandParser.parse(prompt)
        if (local != null) {
            val outcome = runAction(local, canStartActivities)
            return AiThinkingResponse(
                rawPrompt = prompt,
                finalAnswer = outcome.message,
                actions = listOf(local),
                outcomes = listOf(outcome),
                modelUsed = OFFLINE_LABEL
            )
        }
        return AiThinkingResponse(rawPrompt = prompt, finalAnswer = reason, modelUsed = OFFLINE_LABEL)
    }

    companion object {
        const val OFFLINE_LABEL = "төхөөрөмж дээр"
        private const val MAX_HISTORY_TURNS = 8

        /**
         * What the assistant says back. Action results come first because they are what really
         * happened; the model's own text is used only when no action ran.
         */
        fun composeAnswer(modelText: String, outcomes: List<ActionOutcome>, questions: List<String>): String {
            val parts = mutableListOf<String>()
            parts += outcomes.map { it.message }
            parts += questions
            if (outcomes.isEmpty() && questions.isEmpty()) {
                parts += modelText.ifBlank { "Уучлаарай, хариулт ирсэнгүй. Дахин хэлнэ үү." }
            }
            return parts.joinToString(" ").trim()
        }
    }
}
