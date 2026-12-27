package com.example.data.api

/**
 * Plain Mongolian messages for why a Gemini request failed, so the user knows what to fix
 * (internet, Firebase setup, App Check, billing) instead of one general "it failed".
 * Works on the exception's class name so it can be tested without Firebase.
 */
object GeminiErrors {
    const val NO_INTERNET = "Интернэт холбогдоогүй байна. Одоогоор зөвхөн дууны түвшин, апп нээх, унтах цаг ажиллана."
    const val TIMEOUT = "Gemini хариу өгөхгүй удаж байна. Интернэтээ шалгаад дахин оролдоно уу."
    const val GENERAL = "Gemini-тэй холбогдож чадсангүй. Интернэт болон Firebase тохиргоогоо шалгана уу."

    fun describe(className: String, message: String?): String {
        val m = message.orEmpty().lowercase()
        return when {
            className == "QuotaExceededException" || "quota" in m || "429" in m ->
                "Gemini-ийн хязгаар дууссан байна. Хэсэг хүлээгээд дахин оролдоно уу, эсвэл Firebase-ийн төлбөрийн төлөвлөгөөгөө шалгана уу."
            className == "ServiceDisabledException" || className == "APINotConfiguredException" ->
                "Firebase-д Gemini (AI Logic) асаагүй байна. Firebase консол → AI Logic хэсгийг шалгана уу."
            className == "InvalidAPIKeyException" ->
                "Firebase тохиргооны түлхүүр буруу байна. google-services.json-оо шинэчилнэ үү."
            "app check" in m || "appcheck" in m || "app_check" in m ->
                "Firebase App Check энэ төхөөрөмжийг зөвшөөрөөгүй. Debug token-оо Firebase-д нэмсэн эсэхээ шалгана уу."
            className == "UnsupportedUserLocationException" || className == "InvalidLocationException" ->
                "Gemini энэ байршлаас ажиллахгүй байна."
            className == "PromptBlockedException" || className == "ContentBlockedException" ->
                "Энэ асуултад хариулж чадахгүй. Өөрөөр асууна уу."
            className == "RequestTimeoutException" -> TIMEOUT
            className == "UnknownHostException" || className == "ConnectException" ||
                className == "SocketTimeoutException" || "unable to resolve host" in m -> NO_INTERNET
            else -> GENERAL
        }
    }

    fun describe(e: Throwable): String {
        // The cause often holds the network error under Firebase's own exception.
        val cause = generateSequence(e) { it.cause }.firstOrNull {
            it::class.java.simpleName in setOf("UnknownHostException", "ConnectException", "SocketTimeoutException")
        }
        return if (cause != null) describe(cause::class.java.simpleName, cause.message)
        else describe(e::class.java.simpleName, e.message)
    }
}
