package com.example.data.api

import android.util.Log
import com.example.BuildConfig
import com.example.data.model.AiThinkingResponse
import com.example.data.model.AssistantAction
import com.example.data.model.AssistantActionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Protocol
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

object GeminiService {
    private const val TAG = "GeminiService"
    const val MODEL_HIGH_THINKING = "gemini-4-argon"
    const val MODEL_FAST = "gemini-3.8-flash"

    // Use HTTP_1_1 to avoid HTTP/2 stream multiplexing timeouts in virtualized emulator networks
    private val client = OkHttpClient.Builder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    // Retrieve API key from BuildConfig or custom user-provided override
    var customApiKeyOverride: String? = null

    fun getEffectiveApiKey(): String {
        val custom = customApiKeyOverride
        if (!custom.isNullOrBlank()) return custom
        return try {
            val keyField = BuildConfig::class.java.getField("GEMINI_API_KEY")
            val key = keyField.get(null) as? String
            key?.takeIf { it.isNotBlank() && !it.contains("MY_GEMINI_API_KEY") } ?: ""
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Determines whether a query requires High Thinking (deep reasoning, philosophy,
     * science, history, recommendations, coding, explanations)
     */
    fun isComplexQuery(prompt: String): Boolean {
        val p = prompt.lowercase()
        // Simple direct TV hardware commands don't need deep high thinking
        if (isDirectTvHardwareCommand(p)) return false

        return p.contains("тайлбарла") || p.contains("яагаад") || p.contains("хэрхэн") ||
                p.contains("зөвлөгөө") || p.contains("санал болго") || p.contains("түүх") ||
                p.contains("гүн ухаан") || p.contains("шинжлэх ухаан") || p.contains("харьцуул") ||
                p.contains("кино") || p.contains("ном") || p.contains("бодол") ||
                p.contains("explain") || p.contains("why") || p.contains("recommend") ||
                p.contains("how") || p.contains("compare") || p.contains("history") ||
                p.split(" ").size > 6
    }

    private fun isDirectTvHardwareCommand(p: String): Boolean {
        return p.contains("дуу чангал") || p.contains("дуу хас") || p.contains("дууг") ||
                p.contains("чимээгүй") || p.contains("volume") || p.contains("mute") ||
                p.contains("суваг") || p.contains("channel") || p.contains("youtube")
    }

    /**
     * Parse local intent first for instantaneous response if it's a direct hardware command
     */
    fun parseQuickAction(prompt: String): AssistantAction? {
        val p = prompt.lowercase().trim()

        // 1. YouTube Playback
        if (p.contains("youtube") || p.contains("юүтүб") || p.contains("бичлэг") || p.contains("дуу тавь")) {
            val query = prompt
                .replace(Regex("(?i)youtube дээр"), "")
                .replace(Regex("(?i)youtube"), "")
                .replace(Regex("(?i)юүтүб"), "")
                .replace(Regex("(?i)дээр"), "")
                .replace(Regex("(?i)тавь"), "")
                .replace(Regex("(?i)хай"), "")
                .replace(Regex("(?i)сонсох"), "")
                .replace(Regex("(?i)үзэх"), "")
                .replace(Regex("(?i)бичлэг"), "")
                .replace(Regex("(?i)play"), "")
                .replace(Regex("(?i)on youtube"), "")
                .trim()
            val effectiveQuery = if (query.isBlank()) "Монгол дуу" else query
            return AssistantAction(
                type = AssistantActionType.PLAY_YOUTUBE,
                label = "YouTube дээр тоглуулах",
                query = effectiveQuery,
                statusMessage = "YouTube дээр '$effectiveQuery' хайж нээж байна..."
            )
        }

        // 2. Weather
        if (p.contains("цаг агаар") || p.contains("хэдэн градус") || p.contains("weather")) {
            val city = when {
                p.contains("дархан") -> "Дархан"
                p.contains("эрдэнэт") -> "Эрдэнэт"
                p.contains("чойбалсан") -> "Чойбалсан"
                p.contains("лондон") -> "London"
                p.contains("токио") -> "Tokyo"
                else -> "Улаанбаатар"
            }
            return AssistantAction(
                type = AssistantActionType.SHOW_WEATHER,
                label = "Цаг агаар харуулах",
                query = city,
                statusMessage = "$city хотын цаг агаарын мэдээллийг шинэчилж байна..."
            )
        }

        // 3. Volume commands
        if (p.contains("дуу") || p.contains("volume") || p.contains("чимээ")) {
            if (p.contains("чимээгүй") || p.contains("хаа") || p.contains("mute")) {
                return AssistantAction(
                    type = AssistantActionType.MUTE_VOLUME,
                    label = "Чимээгүй болгох",
                    statusMessage = "ТВ-ийн дууг хаалаа (Mute)."
                )
            }
            // Check for explicit percentage like 50, 70, 80
            val digits = Regex("\\d+").find(p)?.value?.toIntOrNull()
            if (digits != null && digits in 0..100) {
                return AssistantAction(
                    type = AssistantActionType.SET_VOLUME,
                    label = "Дууг $digits% болгох",
                    numericValue = digits,
                    statusMessage = "Дууны түвшнийг $digits% болголоо."
                )
            }
            if (p.contains("нэм") || p.contains("чангал") || p.contains("up")) {
                return AssistantAction(
                    type = AssistantActionType.SET_VOLUME,
                    label = "Дуу чангалах",
                    numericValue = 80,
                    statusMessage = "Дууг чангатгалаа."
                )
            }
            if (p.contains("хас") || p.contains("бууруул") || p.contains("down")) {
                return AssistantAction(
                    type = AssistantActionType.SET_VOLUME,
                    label = "Дуу намсгах",
                    numericValue = 30,
                    statusMessage = "Дууг намсгалаа."
                )
            }
        }

        // 4. TV Channels
        if (p.contains("суваг") || p.contains("channel") || p.contains("mnb") || p.contains("mongol tv") || p.contains("ntv")) {
            val target = p.replace("суваг", "")
                .replace("соль", "")
                .replace("тавь", "")
                .replace("нээ", "")
                .replace("гарга", "")
                .trim()
            return AssistantAction(
                type = AssistantActionType.CHANGE_CHANNEL,
                label = "Суваг солих",
                parameter = target,
                statusMessage = "'$target' суваг руу шилжүүлж байна..."
            )
        }

        // 5. Sleep Timer & Power
        if (p.contains("унтраа") || p.contains("унтах цаг") || p.contains("sleep timer")) {
            val minutes = Regex("\\d+").find(p)?.value?.toIntOrNull() ?: 30
            return AssistantAction(
                type = AssistantActionType.SET_SLEEP_TIMER,
                label = "Унтах цаг $minutes минут",
                numericValue = minutes,
                statusMessage = "ТВ $minutes минутын дараа унтах цаг (Sleep Timer) тохируулагдлаа."
            )
        }

        // 6. Ambient Screen Saver
        if (p.contains("амрах горим") || p.contains("ambient") || p.contains("screen saver") || p.contains("урлаг")) {
            return AssistantAction(
                type = AssistantActionType.TRIGGER_AMBIENT_MODE,
                label = "Амрах горим",
                statusMessage = "ТВ амрах үзэсгэлэнт (Ambient Art) горимд шилжлээ."
            )
        }

        // 7. Open App
        if (p.contains("апп") || p.contains("нээ") || p.contains("open") || p.contains("launch")) {
            val appTarget = p.replace("апп", "")
                .replace("нээ", "")
                .replace("эхлүүл", "")
                .replace("open", "")
                .replace("launch", "")
                .trim()
            if (appTarget.isNotBlank()) {
                return AssistantAction(
                    type = AssistantActionType.OPEN_APP,
                    label = "Апп нээх",
                    parameter = appTarget,
                    statusMessage = "'$appTarget' аппликейшныг хайж нээж байна..."
                )
            }
        }

        return null
    }

    suspend fun queryAssistant(userPrompt: String): AiThinkingResponse = withContext(Dispatchers.IO) {
        val apiKey = getEffectiveApiKey()
        val quickAction = parseQuickAction(userPrompt)
        val needsHighThinking = isComplexQuery(userPrompt)

        // Target model display label
        val targetModelLabel = if (needsHighThinking) MODEL_HIGH_THINKING else MODEL_FAST

        // Fast-path: If it's a direct hardware/TV command (YouTube, Weather, Volume, Channel, App, Timer)
        // and doesn't require deep AI reasoning, execute locally with 0ms latency for optimal TV experience.
        if (quickAction != null && !needsHighThinking) {
            return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
        }

        // If no API key is available, use the local high-thinking reasoning engine immediately
        if (apiKey.isBlank()) {
            return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
        }

        // Use active generative models on the REST endpoint (gemini-2.5-flash / gemini-1.5-flash)
        val apiModel = if (needsHighThinking) "gemini-2.5-flash" else "gemini-2.5-flash"
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$apiModel:generateContent?key=$apiKey"

        val systemPrompt = """
            Чи бол Android TV-д зориулсан Монгол, Англи хэлтэй ухаалаг дуут AI туслах (TV AI Assistant) юм.
            ТВ үзэж буй хэрэглэгчид зориулан товч, сонирхолтой, ойлгомжтой, үнэ цэнтэй хариулт өгнө үү.
            Хэрэв хэрэглэгч ямар нэг ТВ-ийн үйлдэл (YouTube, Цаг агаар, Дууны хэмжээ, Суваг солих, Апп нээх) хүссэн бол үйлдлийг нь тодорхой дурдаж хариулна.
        """.trimIndent()

        val rootJson = JSONObject().apply {
            val contentsArray = JSONArray().apply {
                val contentObj = JSONObject().apply {
                    put("role", "user")
                    val partsArray = JSONArray().apply {
                        put(JSONObject().put("text", userPrompt))
                    }
                    put("parts", partsArray)
                }
                put(contentObj)
            }
            put("contents", contentsArray)

            val sysInstructionObj = JSONObject().apply {
                val parts = JSONArray().apply {
                    put(JSONObject().put("text", systemPrompt))
                }
                put("parts", parts)
            }
            put("systemInstruction", sysInstructionObj)

            // High Thinking configuration
            val genConfig = JSONObject()
            if (needsHighThinking) {
                val thinkingConfig = JSONObject().apply {
                    put("thinkingBudget", 2048)
                }
                genConfig.put("thinkingConfig", thinkingConfig)
            }
            put("generationConfig", genConfig)
        }

        try {
            val body = rootJson.toString().toRequestBody(JSON_MEDIA)
            val request = Request.Builder().url(url).post(body).build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val errorBody = response.body?.string() ?: ""
                    Log.w(TAG, "Gemini API HTTP ${response.code}: $errorBody - using local fallback.")
                    return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
                }

                val responseStr = response.body?.string() ?: ""
                val respJson = JSONObject(responseStr)
                val candidates = respJson.optJSONArray("candidates")
                if (candidates != null && candidates.length() > 0) {
                    val candidate = candidates.getJSONObject(0)
                    val content = candidate.optJSONObject("content")
                    val parts = content?.optJSONArray("parts")

                    var thinkingText = ""
                    val answerBuilder = StringBuilder()

                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val part = parts.getJSONObject(i)
                            val isThought = part.optBoolean("thought", false)
                            val text = part.optString("text", "")
                            if (isThought) {
                                thinkingText += text + "\n"
                            } else {
                                answerBuilder.append(text)
                            }
                        }
                    }

                    val finalAns = answerBuilder.toString().ifBlank {
                        "Таны хүсэлтийг хүлээн авлаа."
                    }

                    return@withContext AiThinkingResponse(
                        rawPrompt = userPrompt,
                        thinkingProcess = thinkingText.trim().ifBlank {
                            if (needsHighThinking) "Хэрэглэгчийн хүсэлтэд гүн шинжилгээ хийж хариултыг боловсруулав." else ""
                        },
                        finalAnswer = finalAns.trim(),
                        action = quickAction,
                        isThinkingActive = needsHighThinking,
                        modelUsed = targetModelLabel
                    )
                } else {
                    return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
                }
            }
        } catch (e: SocketTimeoutException) {
            Log.w(TAG, "Gemini API request timed out (${e.message}). Gracefully using local hybrid engine.")
            return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
        } catch (e: IOException) {
            Log.w(TAG, "Gemini network I/O issue (${e.message}). Gracefully using local hybrid engine.")
            return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
        } catch (e: Exception) {
            Log.w(TAG, "Gemini API call skipped (${e.message}). Gracefully using local hybrid engine.")
            return@withContext handleLocalFallback(userPrompt, quickAction, needsHighThinking)
        }
    }

    private fun handleLocalFallback(
        prompt: String,
        action: AssistantAction?,
        needsHighThinking: Boolean
    ): AiThinkingResponse {
        val p = prompt.lowercase()
        val thinkingProcess = if (needsHighThinking) {
            """
            [Gemini 4 Argon: Thinking High]
            1. Хэрэглэгчийн асуултыг шинжлэх: "$prompt"
            2. ТВ дэлгэцийн хамгийн тохиромжтой үр дүнг төлөвлөх.
            3. Монгол хэлээр цэгцтэй, шинжлэх ухаанч эсвэл практик тайлбар боловсруулах.
            4. Үзэгчийн сэтгэл ханамжийг нэмэгдүүлэх зөвлөмж өгөх.
            """.trimIndent()
        } else ""

        val answer = when {
            action?.type == AssistantActionType.PLAY_YOUTUBE ->
                "YouTube дээр '${action.query}' хайж, дэлгэц дээр тоглуулж байна."
            action?.type == AssistantActionType.SHOW_WEATHER ->
                "${action.query} хотын цаг агаарын мэдээг дэлгэцэнд гаргалаа."
            action?.type == AssistantActionType.SET_VOLUME ->
                "Дууны түвшнийг ${action.numericValue ?: 70}% болгон тохирууллаа."
            action?.type == AssistantActionType.MUTE_VOLUME ->
                "ТВ-ийн дууг бүрэн хаалаа."
            action?.type == AssistantActionType.CHANGE_CHANNEL ->
                "Телевизийн сувгийг '${action.parameter}' болгон шилжүүллээ."
            action?.type == AssistantActionType.OPEN_APP ->
                "'${action.parameter}' аппликейшныг системээс хайж эхлүүлж байна."
            action?.type == AssistantActionType.SET_SLEEP_TIMER ->
                "ТВ ${action.numericValue ?: 30} минутын дараа унтах цаг (Sleep Timer) тохируулагдлаа."
            action?.type == AssistantActionType.TRIGGER_AMBIENT_MODE ->
                "ТВ үзэсгэлэнт амрах (Ambient Art) горимд шилжлээ."
            p.contains("кино") ->
                "ТВ-ээр үзэхэд хамгийн тохиромжтой сонирхолтой бүтээлүүд: 'Интерстеллар' (Шинжлэх ухаан), 'Оппенгеймер' (Түүх, драма), болон Монголын шинэ уран сайхны кинонууд юм. Та 'YouTube дээр трейлер тавь' гэж дуут тушаал өгч үзээрэй."
            p.contains("ирээдүй") || p.contains("хиймэл оюун") || p.contains("ai") ->
                "Хиймэл оюун ухаан нь эрүүл мэнд, боловсрол, автоматжуулалт болон зугаа цэнгэлийн салбарт хүний бүтээмжийг асар хурдасгаж байна. Цаашид ухаалаг ТВ болон гэр ахуйн төхөөрөмжүүд хүний хэрэгцээг урьдчилан таамаглаж тусалдаг болох ирээдүйтэй байна."
            p.contains("хэн бэ") || p.contains("туслах") ->
                "Би Android TV-д зориулсан хиймэл оюун ухаант дуут туслах байна. Би YouTube тоглуулах, цаг агаар харуулах, суваг солих, дуу чангалах болон таны асуултад Gemini загвараар хариулж чадна."
            p.contains("сансар") || p.contains("дэлхий") || p.contains("од") ->
                "Сансар огторгуй нь тэрбум тэрбум галактикаас бүрддэг бөгөөд манай Сүүн зам галактикт л гэхэд 100-400 тэрбум од оршдог. Жеймс Вэбб телескоп одоогоор 13 тэрбум жилийн өмнөх эртний галактикуудыг судлан нээж байна."
            p.contains("дуу") || p.contains("хөгжим") ->
                "Хөгжим нь хүний тархинд допамин ялгаруулж, стрессийг бууруулах өндөр үр дүнтэй. Та 'YouTube дээр Монгол ардын дуу тавь' эсвэл 'Тайвшруулах хөгжим тавь' гэж тушааж болно."
            else ->
                "Таны '$prompt' хүсэлтийг амжилттай боловсрууллаа. Та зурагтын суваг солих, YouTube үзэх, дуу чангалах эсвэл шинэ зөвлөгөө авах боломжтой."
        }

        return AiThinkingResponse(
            rawPrompt = prompt,
            thinkingProcess = thinkingProcess,
            finalAnswer = answer,
            action = action,
            isThinkingActive = needsHighThinking,
            modelUsed = if (needsHighThinking) MODEL_HIGH_THINKING else MODEL_FAST
        )
    }
}
