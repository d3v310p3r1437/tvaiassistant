package com.example.data.live

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.api.GeminiService
import com.example.data.assistant.ToolCall
import com.example.data.assistant.ToolCallMapper
import com.example.data.assistant.ToolMapping
import com.example.data.model.ActionOutcome
import com.example.data.model.AssistantAction
import com.example.service.audio.PcmPlayer
import com.example.service.audio.SilenceDetector
import com.google.firebase.Firebase
import com.google.firebase.ai.LiveGenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.ContextWindowCompressionConfig
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SessionResumptionConfig
import com.google.firebase.ai.type.SlidingWindow
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** One finished spoken exchange in a live conversation. */
data class LiveTurn(
    val userText: String,
    val assistantText: String,
    val outcomes: List<ActionOutcome>,
    val latencyMs: Long?
)

/**
 * A spoken conversation with Gemini Live (`gemini-3.8-live`) over one WebSocket: the microphone
 * streams in, Gemini's voice streams out, and TV actions run through the same function calls as
 * the text path.
 *
 * - **Barge-in:** the microphone keeps streaming while Gemini talks (with the device echo
 *   canceller on). When the server hears the user it sends `interrupted` and playback stops.
 * - **Resumption:** a connection lasts about 10 minutes. The server sends resumption handles and a
 *   "going away" notice; the conversation reconnects with the latest handle and carries on.
 * - **Privacy:** it only runs after the user presses the mic, and it ends itself after
 *   [IDLE_TIMEOUT_MS] without speech.
 */
@OptIn(PublicPreviewAPI::class)
class LiveConversation(
    private val context: Context,
    private val scope: CoroutineScope,
    private val runAction: suspend (AssistantAction) -> ActionOutcome,
    private val onTurn: (LiveTurn) -> Unit
) {
    private val TAG = "LiveConversation"

    private val _state = MutableStateFlow(LiveState.IDLE)
    val state: StateFlow<LiveState> = _state.asStateFlow()

    private val _userText = MutableStateFlow("")
    val userText: StateFlow<String> = _userText.asStateFlow()

    private val _assistantText = MutableStateFlow("")
    val assistantText: StateFlow<String> = _assistantText.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    val latency = LatencyStats()
    private val _lastLatencyMs = MutableStateFlow<Long?>(null)
    val lastLatencyMs: StateFlow<Long?> = _lastLatencyMs.asStateFlow()

    private var job: Job? = null
    private var player: PcmPlayer? = null
    private var resumptionHandle: String? = null
    private val turn = TurnTracker()
    private val turnOutcomes = mutableListOf<ActionOutcome>()
    @Volatile private var lastActivityAt = 0L
    @Volatile private var settings = VoiceSettings()

    val isActive: Boolean get() = job?.isActive == true

    fun start(voiceSettings: VoiceSettings) {
        if (isActive) return
        settings = voiceSettings
        _error.value = null
        if (!GeminiService.isConfigured(context)) {
            fail("Шууд яриа ажиллахад Firebase тохиргоо хэрэгтэй.")
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            fail("Микрофоны зөвшөөрөл шаардлагатай.")
            return
        }
        resumptionHandle = null
        turn.reset()
        turnOutcomes.clear()
        _userText.value = ""
        _assistantText.value = ""
        lastActivityAt = System.currentTimeMillis()
        val pcm = PcmPlayer(scope, OUTPUT_SAMPLE_RATE).also { it.start() }
        player = pcm
        job = scope.launch { runConnectionLoop(pcm) }
    }

    fun stop() {
        job?.cancel()
        job = null
        player?.stop()
        player = null
        _micLevel.value = 0f
        if (_state.value != LiveState.ERROR) _state.value = LiveState.IDLE
    }

    private fun fail(message: String) {
        _error.value = message
        _state.value = LiveState.ERROR
    }

    private fun model(): LiveGenerativeModel {
        val s = settings
        return Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
            modelName = MODEL_LIVE,
            generationConfig = liveGenerationConfig {
                responseModality = ResponseModality.AUDIO
                speechConfig = SpeechConfig(voice = Voice(s.voice))
                inputAudioTranscription = AudioTranscriptionConfig()
                outputAudioTranscription = AudioTranscriptionConfig()
                contextWindowCompression = ContextWindowCompressionConfig(
                    triggerTokens = 25_000,
                    slidingWindow = SlidingWindow(targetTokens = 12_000)
                )
            },
            tools = listOf(Tool.functionDeclarations(GeminiService.functionDeclarations())),
            systemInstruction = content { text(LivePrompt.build(s.pace)) }
        )
    }

    private suspend fun runConnectionLoop(pcm: PcmPlayer) {
        val policy = ReconnectPolicy()
        val liveModel = try {
            model()
        } catch (e: Exception) {
            Log.e(TAG, "Live model could not be created", e)
            fail("Шууд ярианы загварыг эхлүүлж чадсангүй.")
            return
        }
        var first = true
        while (coroutineContextActive()) {
            _state.value = if (first) LiveState.CONNECTING else LiveState.RECONNECTING
            val session = try {
                liveModel.connect(sessionResumption = resumptionHandle?.let { SessionResumptionConfig(it) } ?: SessionResumptionConfig())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Live connect failed", e)
                val wait = policy.nextDelayMs()
                if (wait == null) {
                    fail("Gemini Live-тэй холбогдож чадсангүй. Интернэт болон Firebase тохиргоогоо шалгана уу.")
                    pcm.stop()
                    return
                }
                delay(wait)
                continue
            }
            first = false
            policy.onConnected()
            _state.value = LiveState.LISTENING
            val outcome = try {
                runSession(session, pcm)
            } catch (signal: EndSignal) {
                signal.end
            } catch (e: CancellationException) {
                withContext(kotlinx.coroutines.NonCancellable) { closeQuietly(session) }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Live session dropped", e)
                SessionEnd.DROPPED
            }
            closeQuietly(session)
            when (outcome) {
                SessionEnd.IDLE -> {
                    pcm.stop()
                    if (_state.value != LiveState.ERROR) _state.value = LiveState.IDLE
                    return
                }
                SessionEnd.GOING_AWAY -> Unit // reconnect right away with the handle
                SessionEnd.DROPPED -> {
                    val wait = policy.nextDelayMs()
                    if (wait == null) {
                        fail("Шууд ярианы холболт тасарлаа.")
                        pcm.stop()
                        return
                    }
                    delay(wait)
                }
            }
        }
    }

    private enum class SessionEnd { IDLE, GOING_AWAY, DROPPED }

    private class EndSignal(val end: SessionEnd) : Exception()

    private suspend fun runSession(session: LiveSession, pcm: PcmPlayer): SessionEnd = coroutineScope {
        val mic = launch(Dispatchers.IO) { streamMicrophone(session, pcm) }
        try {
            session.receive().collect { message ->
                when (message) {
                    is LiveServerContent -> handleContent(message, pcm)
                    is LiveServerToolCall -> handleToolCalls(session, message.functionCalls)
                    is LiveSessionResumptionUpdate -> {
                        if (message.resumable == true && message.newHandle != null) {
                            resumptionHandle = message.newHandle
                        }
                    }
                    is LiveServerGoAway -> throw EndSignal(SessionEnd.GOING_AWAY)
                    else -> Unit
                }
            }
            SessionEnd.DROPPED
        } catch (signal: EndSignal) {
            signal.end
        } finally {
            mic.cancel()
            _micLevel.value = 0f
        }
    }

    private fun handleContent(message: LiveServerContent, pcm: PcmPlayer) {
        turn.onInputTranscript(message.inputTranscription?.text)
        turn.onOutputTranscript(message.outputTranscription?.text)
        _userText.value = turn.userTranscript
        _assistantText.value = turn.assistantTranscript

        if (message.interrupted) {
            // The user started talking: stop the assistant's voice at once.
            pcm.flush()
            _state.value = LiveState.LISTENING
        } else {
            val audio = message.content?.parts?.filterIsInstance<InlineDataPart>().orEmpty()
            for (part in audio) {
                turn.onAssistantAudio()
                pcm.enqueue(part.inlineData)
                lastActivityAt = System.currentTimeMillis()
                _state.value = LiveState.ASSISTANT_SPEAKING
            }
        }
        if (message.turnComplete || message.interrupted) finishTurn()
    }

    private fun finishTurn() {
        val latencyMs = turn.latencyMs
        if (latencyMs != null) {
            latency.add(latencyMs)
            _lastLatencyMs.value = latencyMs
        }
        if (turn.userTranscript.isNotBlank() || turn.assistantTranscript.isNotBlank() || turnOutcomes.isNotEmpty()) {
            onTurn(LiveTurn(turn.userTranscript, turn.assistantTranscript, turnOutcomes.toList(), latencyMs))
        }
        turn.reset()
        turnOutcomes.clear()
    }

    private suspend fun handleToolCalls(session: LiveSession, calls: List<FunctionCallPart>) {
        val responses = calls.map { call ->
            val mapped = ToolCallMapper.map(ToolCall(call.name, GeminiService.flattenArgs(call.args)))
            val (ok, message) = when (mapped) {
                is ToolMapping.Action -> {
                    val outcome = runAction(mapped.action)
                    turnOutcomes += outcome
                    outcome.succeeded to outcome.message
                }
                is ToolMapping.Invalid -> false to mapped.question
            }
            FunctionResponsePart(
                call.name,
                buildJsonObject {
                    put("ok", ok)
                    put("message", message)
                },
                call.id
            )
        }
        lastActivityAt = System.currentTimeMillis()
        session.sendFunctionResponse(responses)
    }

    @SuppressLint("MissingPermission") // checked in start()
    private suspend fun streamMicrophone(session: LiveSession, pcm: PcmPlayer) {
        val frameBytes = INPUT_SAMPLE_RATE / 10 * 2 // 100 ms of 16-bit mono
        val minBuffer = AudioRecord.getMinBufferSize(INPUT_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuffer, frameBytes * 4)
        )
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            fail("Микрофон нээгдсэнгүй.")
            throw EndSignal(SessionEnd.IDLE)
        }
        val echo = if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(recorder.audioSessionId) else null
        echo?.enabled = true
        val noise = if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(recorder.audioSessionId) else null
        noise?.enabled = true

        val buffer = ByteArray(frameBytes)
        val samples = ShortArray(frameBytes / 2)
        try {
            recorder.startRecording()
            while (coroutineContextActive()) {
                val read = recorder.read(buffer, 0, buffer.size)
                if (read <= 0) continue
                for (i in 0 until read / 2) {
                    samples[i] = ((buffer[i * 2 + 1].toInt() shl 8) or (buffer[i * 2].toInt() and 0xFF)).toShort()
                }
                val rms = SilenceDetector.rms(samples, read / 2)
                _micLevel.value = (rms / 4000.0).toFloat().coerceIn(0f, 1f)
                val now = System.currentTimeMillis()
                if (rms >= SPEECH_RMS) {
                    turn.onUserSpeechFrame()
                    lastActivityAt = now
                }
                if (pcm.isPlaying.value) lastActivityAt = now

                // Without barge-in, keep the microphone closed while the assistant is talking.
                val send = settings.allowInterruptions || !pcm.isPlaying.value
                if (send) session.sendAudioRealtime(InlineData(buffer.copyOf(read), "audio/pcm"))

                if (now - lastActivityAt > IDLE_TIMEOUT_MS) {
                    Log.i(TAG, "No speech for a while; ending the live conversation.")
                    throw EndSignal(SessionEnd.IDLE)
                }
            }
        } finally {
            try {
                recorder.stop()
            } catch (_: Exception) {
            }
            recorder.release()
            echo?.release()
            noise?.release()
        }
    }

    private suspend fun closeQuietly(session: LiveSession) {
        try {
            session.close()
        } catch (_: Exception) {
        }
    }

    private suspend fun coroutineContextActive(): Boolean = kotlin.coroutines.coroutineContext.isActive

    companion object {
        const val MODEL_LIVE = "gemini-3.8-live"
        private const val INPUT_SAMPLE_RATE = 16000
        private const val OUTPUT_SAMPLE_RATE = 24000
        private const val SPEECH_RMS = 700.0
        const val IDLE_TIMEOUT_MS = 30_000L
    }
}
