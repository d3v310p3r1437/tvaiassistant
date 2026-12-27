package com.example.data.api

import android.content.Context
import android.util.Log
import com.example.data.assistant.AssistantTools
import com.example.data.assistant.ModelRouter
import com.example.data.assistant.ToolCall
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

/** One earlier turn of the conversation, kept as plain text. */
data class ChatTurn(val fromUser: Boolean, val text: String)

sealed interface BrainResult {
    /** Gemini answered. [toolCalls] are the TV actions it asked for; [text] is what it said. */
    data class Reply(
        val text: String,
        val thoughts: String,
        val toolCalls: List<ToolCall>,
        val model: String
    ) : BrainResult

    /** Firebase is not set up in this build (no google-services.json). */
    data object NotConfigured : BrainResult

    data class Failed(val userMessage: String) : BrainResult
}

/**
 * Talks to Gemini through Firebase AI Logic. The Gemini API key stays in the Firebase project and
 * App Check proves the request comes from this app, so no key is stored in the APK or in a URL.
 */
object GeminiService {
    private const val TAG = "GeminiService"
    private const val FAST_TIMEOUT_MS = 30_000L
    private const val DEEP_TIMEOUT_MS = 90_000L

    /** Model used to turn recorded speech into text when the TV has no Mongolian recognizer. */
    const val MODEL_TRANSCRIBE = ModelRouter.MODEL_FAST

    private const val SYSTEM_PROMPT = """
Чиний нэр Цуурай. Чи бол Android TV дээр ажилладаг дуут туслах. Хэрэглэгч монгол эсвэл англиар ярина, тэр хэлээр нь хариул.
Хариултаа ТВ-ээр чанга уншихад тохиромжтой, богино, энгийн өгүүлбэрээр бич. Markdown, жагсаалт бүү хэрэглэ.

ТВ дээр үйлдэл хийх хүсэлтэд ЗААВАЛ доорх функцийг дууд. Функц дуудалгүйгээр "хийлээ", "нээлээ" гэж хэзээ ч бүү хэл.
- Дууны түвшин: set_volume (тоо хэлсэн бол level, "чангал/намсга" бол direction).
- Дуу хаах, нээх: mute.
- Апп нээх: open_app.
- YouTube дээр хайх, тоглуулах: play_youtube.
- Цаг агаар: get_weather. Хот хэлээгүй бол city-д "Улаанбаатар" гэж өг.
- ТВ суваг үзэх: play_channel. Энэ нь Voo, Look TV, MOTV.mn аппыг нээдэг; сувгийг апп дотроос сонгоно.
- Хөтөлбөрийн хуваарь чамд байхгүй. "Өнөө орой юу гарах вэ" гэх мэт асуултад зохиож хариулахгүй, мэдэхгүй гэж шударга хэл.
- Нэвтрүүлгийн сануулга ("8 цагт MNB-ийн мэдээг сануул"): set_reminder, channel-д сувгийн нэрийг өг.
- Тодорхой хугацааны дараа дуу хаах (унтах цаг): set_sleep_timer. 0 минут бол цуцлах.
- Сануулга тавих: set_reminder. Цагийг 24 цагийн хэлбэрээр өг.
- "Өглөөний товч", "өнөөдрийн мэдээ товчоор" гэвэл: morning_brief.
- Түүх, дуртай зүйлсээ устгахыг тодорхой хүсвэл л: clear_history.

Тушаал тодорхойгүй, эсвэл нэг үгээр хоёр утгатай бол (жишээ нь "дуу" нь дууны түвшин ч, дуу хөгжим ч байж болно) функц дуудахгүйгээр нэг богино тодруулах асуулт асуу.
Чи ТВ унтраах, асаах, HDMI оролт солих, бусад аппын дотор удирдах боломжгүй. Ийм хүсэлтэд "чадахгүй" гэж шударга хэл.
Мэдэхгүй зүйлээ зохиож бүү хэл.
"""

    private val tools: List<Tool> by lazy { listOf(Tool.functionDeclarations(functionDeclarations())) }
    private val models = mutableMapOf<String, GenerativeModel>()

    fun isConfigured(context: Context): Boolean =
        try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (e: Exception) {
            false
        }

    fun functionDeclarations(): List<FunctionDeclaration> = listOf(
        FunctionDeclaration(
            AssistantTools.SET_VOLUME,
            "ТВ-ийн дууны түвшинг тохируулна. Тоо хэлсэн бол level, зөвхөн чангалах/намсгах бол direction өгнө.",
            mapOf(
                AssistantTools.P_LEVEL to Schema.integer("Дууны түвшин хувиар, 0-100"),
                AssistantTools.P_DIRECTION to Schema.enumeration(
                    listOf(AssistantTools.DIRECTION_UP, AssistantTools.DIRECTION_DOWN),
                    "up = чангалах, down = намсгах"
                )
            ),
            optionalParameters = listOf(AssistantTools.P_LEVEL, AssistantTools.P_DIRECTION)
        ),
        FunctionDeclaration(
            AssistantTools.MUTE,
            "ТВ-ийн дууг хаах эсвэл буцааж нээх.",
            mapOf(AssistantTools.P_MUTED to Schema.boolean("true = дууг хаах, false = дууг нээх"))
        ),
        FunctionDeclaration(
            AssistantTools.OPEN_APP,
            "ТВ дээр суусан аппыг нэрээр нь нээнэ.",
            mapOf(AssistantTools.P_APP_NAME to Schema.string("Аппын нэр, жишээ нь YouTube, Netflix, Voo"))
        ),
        FunctionDeclaration(
            AssistantTools.PLAY_YOUTUBE,
            "YouTube дээр хайлт хийж үр дүнг нээнэ.",
            mapOf(AssistantTools.P_QUERY to Schema.string("Хайх үг, хэрэглэгчийн хэлсэн хэлээр"))
        ),
        FunctionDeclaration(
            AssistantTools.GET_WEATHER,
            "Хотын одоогийн цаг агаарыг харуулж хэлнэ.",
            mapOf(AssistantTools.P_CITY to Schema.string("Хотын нэр"))
        ),
        FunctionDeclaration(
            AssistantTools.PLAY_CHANNEL,
            "Монгол ТВ сувгийг үзэхэд Voo, Look TV эсвэл MOTV.mn аппыг нээнэ; сувгаа апп дотроос сонгоно.",
            mapOf(
                AssistantTools.P_CHANNEL to Schema.string("Сувгийн нэр, жишээ нь MNB, TV5, Eagle"),
                AssistantTools.P_PROVIDER to Schema.string("Хэрэглэгч нэрлэсэн апп: Voo, Look TV эсвэл MOTV.mn")
            ),
            optionalParameters = listOf(AssistantTools.P_PROVIDER)
        ),
        FunctionDeclaration(
            AssistantTools.SET_SLEEP_TIMER,
            "Заасан минутын дараа ТВ-ийн дууг хааж дэлгэцийг амрах горимд оруулна. 0 бол цуцална.",
            mapOf(AssistantTools.P_MINUTES to Schema.integer("Минут, 0-${AssistantTools.MAX_SLEEP_MINUTES}"))
        ),
        FunctionDeclaration(
            AssistantTools.SET_REMINDER,
            "Заасан цагт ТВ дээр сануулга өгнө (жишээ нь \"маргааш 8 цагт эм уухыг сануул\").",
            mapOf(
                AssistantTools.P_TEXT to Schema.string("Юуг сануулах, богино өгүүлбэр"),
                AssistantTools.P_TIME to Schema.string("Цаг 24 цагийн хэлбэрээр, жишээ нь 08:30 эсвэл 20:00"),
                AssistantTools.P_DAY to Schema.enumeration(listOf("today", "tomorrow", "daily"), "Өнөөдөр, маргааш, эсвэл өдөр бүр"),
                AssistantTools.P_CHANNEL to Schema.string("Нэвтрүүлгийн суваг (хэрэглэгч хэлсэн бол), жишээ нь MNB")
            ),
            optionalParameters = listOf(AssistantTools.P_DAY, AssistantTools.P_CHANNEL)
        ),
        FunctionDeclaration(
            AssistantTools.MORNING_BRIEF,
            "Өнөөдрийн товч: огноо, цаг агаар, агаарын бохирдол, өнөөдрийн сануулга.",
            emptyMap()
        ),
        FunctionDeclaration(
            AssistantTools.CLEAR_HISTORY,
            "Хэрэглэгч түүх, дуртай зүйлсээ устгахыг тодорхой хүссэн үед л дуудна.",
            emptyMap()
        )
    )

    /** Added to the instructions while the child profile is on. */
    private const val CHILD_PROMPT = """
Одоо хүүхэд ярьж байна. Энгийн, эелдэг, богино хариул. Насанд хүрэгчдийн, айдас төрүүлэх, хүчирхийлэл,
аюултай зүйлийн талаар дэлгэрэнгүй бүү ярь; ийм асуултад "Энэ талаар эцэг эхээсээ асуугаарай" гэж хэл.
Хувийн мэдээлэл (хаяг, утас, сургууль) бүү асуу. Апп, видеог зөвхөн функцээр нээ.
"""

    private fun model(modelName: String, child: Boolean = false): GenerativeModel = synchronized(models) {
        models.getOrPut(if (child) "$modelName/child" else modelName) {
            val deep = modelName == ModelRouter.MODEL_DEEP
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig {
                        thinkingLevel = if (deep) ThinkingLevel.HIGH else ThinkingLevel.LOW
                        includeThoughts = true
                    }
                },
                tools = tools,
                systemInstruction = content {
                    text(if (child) SYSTEM_PROMPT.trimIndent() + "\n\n" + CHILD_PROMPT.trimIndent() else SYSTEM_PROMPT.trimIndent())
                }
            )
        }
    }

    suspend fun ask(
        context: Context,
        prompt: String,
        deep: Boolean,
        history: List<ChatTurn>,
        child: Boolean = false
    ): BrainResult {
        if (!isConfigured(context)) return BrainResult.NotConfigured
        val modelName = ModelRouter.modelFor(deep)
        return try {
            val contents: List<Content> = history.map { turn ->
                content(if (turn.fromUser) "user" else "model") { text(turn.text) }
            } + content("user") { text(prompt) }

            val response = kotlinx.coroutines.withTimeoutOrNull(if (deep) DEEP_TIMEOUT_MS else FAST_TIMEOUT_MS) {
                model(modelName, child).generateContent(contents)
            } ?: return BrainResult.Failed(GeminiErrors.TIMEOUT)
            val calls = response.functionCalls.map { ToolCall(it.name, flattenArgs(it.args)) }
            BrainResult.Reply(
                text = response.text?.trim().orEmpty(),
                thoughts = response.thoughtSummary?.trim().orEmpty(),
                toolCalls = calls,
                model = modelName
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Gemini request failed", e)
            BrainResult.Failed(GeminiErrors.describe(e))
        }
    }

    /**
     * Turns recorded speech (16-bit PCM WAV) into text. Returns null when it could not be done.
     */
    suspend fun transcribe(context: Context, wav: ByteArray, languageTag: String): String? {
        if (!isConfigured(context)) return null
        return try {
            val language = if (languageTag.startsWith("mn")) "Монгол (Халх)" else "English"
            val transcriber = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = MODEL_TRANSCRIBE,
                generationConfig = generationConfig {
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                }
            )
            val response = transcriber.generateContent(
                content {
                    inlineData(wav, "audio/wav")
                    text(
                        "Энэ бичлэгийн яриаг үг үсгээр нь бич. Хэл: $language. " +
                            "Зөвхөн хэлсэн үгийг буцаа, тайлбар бүү нэм. Яриа сонсогдохгүй бол хоосон буцаа."
                    )
                }
            )
            response.text?.trim()?.takeIf { it.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Transcription failed", e)
            null
        }
    }

    fun flattenArgs(args: Map<String, JsonElement>): Map<String, String?> =
        args.mapValues { (_, value) ->
            when (value) {
                is JsonNull -> null
                is JsonPrimitive -> value.content
                else -> value.toString()
            }
        }
}
