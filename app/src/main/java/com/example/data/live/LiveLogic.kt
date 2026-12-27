package com.example.data.live

/** What the live conversation is doing right now, for the screen. */
enum class LiveState { IDLE, CONNECTING, LISTENING, ASSISTANT_SPEAKING, RECONNECTING, ERROR }

/**
 * Decides whether to reconnect after the connection drops or the server says it will close
 * (Live API connections last about 10 minutes). With a resumption handle the conversation carries
 * on where it was; without one a fresh session starts.
 */
class ReconnectPolicy(private val maxAttempts: Int = 3, private val baseDelayMs: Long = 500) {
    private var attempts = 0

    fun onConnected() {
        attempts = 0
    }

    /** Delay before the next attempt, or null to give up. */
    fun nextDelayMs(): Long? {
        if (attempts >= maxAttempts) return null
        val delay = baseDelayMs * (1L shl attempts)
        attempts++
        return delay
    }
}

/**
 * Follows one spoken exchange: what the user said, what the assistant said, and how long the
 * assistant took to start answering after the user stopped talking. Feed it events in order.
 */
class TurnTracker(private val clock: () -> Long = System::currentTimeMillis) {
    private val userText = StringBuilder()
    private val assistantText = StringBuilder()
    private var lastUserSpeechAt: Long? = null
    private var firstAudioAt: Long? = null

    val userTranscript: String get() = userText.toString().trim()
    val assistantTranscript: String get() = assistantText.toString().trim()

    /** Milliseconds from the end of the user's speech to the first answer audio, if known. */
    val latencyMs: Long?
        get() {
            val end = lastUserSpeechAt ?: return null
            val start = firstAudioAt ?: return null
            return (start - end).takeIf { it >= 0 }
        }

    fun onUserSpeechFrame() {
        if (firstAudioAt == null) lastUserSpeechAt = clock()
    }

    fun onInputTranscript(text: String?) {
        if (!text.isNullOrEmpty()) userText.append(text)
    }

    fun onOutputTranscript(text: String?) {
        if (!text.isNullOrEmpty()) assistantText.append(text)
    }

    fun onAssistantAudio() {
        if (firstAudioAt == null && lastUserSpeechAt != null) firstAudioAt = clock()
    }

    fun reset() {
        userText.clear()
        assistantText.clear()
        lastUserSpeechAt = null
        firstAudioAt = null
    }
}

/** Running summary of answer delays, for the 1.5 second target in the plan. */
class LatencyStats {
    private val samples = mutableListOf<Long>()

    fun add(ms: Long) {
        samples += ms
        if (samples.size > 50) samples.removeAt(0)
    }

    val count: Int get() = samples.size
    val averageMs: Long? get() = if (samples.isEmpty()) null else samples.sum() / samples.size
    val lastMs: Long? get() = samples.lastOrNull()
}

/** Builds the Live system instruction. Kept separate so it can be checked in tests. */
object LivePrompt {
    fun build(pace: SpeechPace): String = """
Чиний нэр Цуурай. Чи бол Android TV дээр ажилладаг монгол дуут туслах. Хэрэглэгч монголоор ярьвал заавал монголоор (Халх аялгаар) хариул. Англиар ярьвал англиар хариул.
${pace.instruction}
Хариултаа богино, ойлгомжтой байлга. ТВ үзэж байгаа хүнтэй ярьж байна.
ТВ дээр үйлдэл хийх хүсэлтэд функцийг дуудаж, функцийн буцаасан үр дүнг л хэрэглэгчид хэл. Функц дуудалгүйгээр "хийлээ" гэж бүү хэл.
Функцийн хариуд ok=false байвал, яагаад болохгүй байгааг шударгаар хэл.
Тодорхойгүй эсвэл хоёр утгатай тушаалд нэг богино тодруулах асуулт асуу.
ТВ унтраах, HDMI солих, өөр аппын дотор удирдах боломжгүй гэдгээ шударга хэл. Мэдэхгүй зүйлээ бүү зохио.
""".trim()
}
