package com.example.data.live

/** How fast the assistant should talk. */
enum class SpeechPace(val label: String, val androidRate: Float, val instruction: String) {
    SLOW("Удаан", 0.8f, "Удаан, тод, үг бүрийг ялгаж ярь."),
    NORMAL("Хэвийн", 0.95f, "Хэвийн хурдаар, тод ярь."),
    FAST("Хурдан", 1.15f, "Бага зэрэг хурдан, гэхдээ тод ярь.");

    fun next(): SpeechPace = entries[(ordinal + 1) % entries.size]
}

/**
 * The 30 prebuilt Gemini voices listed in the Firebase AI Logic Live API docs (2026-12). The same
 * names work for the 3.8 Flash TTS model. Gemini picks the spoken language from the conversation;
 * the system instruction asks it to answer in Mongolian.
 */
object VoiceCatalog {
    val voices = listOf(
        "Puck", "Kore", "Charon", "Aoede", "Fenrir", "Leda", "Orus", "Zephyr",
        "Achernar", "Achird", "Algenib", "Algieba", "Alnilam", "Autonoe", "Callirrhoe", "Despina",
        "Enceladus", "Erinome", "Gacrux", "Iapetus", "Laomedeia", "Pulcherrima", "Rasalgethi",
        "Sadachbia", "Sadaltager", "Schedar", "Sulafat", "Umbriel", "Vindemiatrix", "Zubenelgenubi"
    )

    /** Default voice of gemini-3.8-live. */
    const val DEFAULT = "Puck"

    fun isKnown(name: String) = name in voices

    fun next(current: String): String {
        val i = voices.indexOf(current)
        return voices[(if (i < 0) 0 else i + 1) % voices.size]
    }
}

data class VoiceSettings(
    val voice: String = VoiceCatalog.DEFAULT,
    val pace: SpeechPace = SpeechPace.NORMAL,
    /** Let the user cut in while the assistant is talking. */
    val allowInterruptions: Boolean = true
)
