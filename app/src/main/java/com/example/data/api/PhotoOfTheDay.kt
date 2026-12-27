package com.example.data.api

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A real, freely licensed photo with the credit its licence asks for. */
data class DailyPhoto(val imageUrl: String, val title: String, val artist: String, val license: String)

/**
 * Wikipedia's picture of the day (a featured image from Wikimedia Commons) for the ambient screen.
 * Each one carries its own author and licence, shown on screen.
 */
object PhotoOfTheDay {
    private const val TAG = "PhotoOfTheDay"
    private const val API = "https://en.wikipedia.org/w/api.php"
    // Wikimedia asks API clients to identify themselves.
    private const val USER_AGENT = "TvAssistant/1.0 (Android TV voice assistant)"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    /** [isoDate] is yyyy-MM-dd. */
    suspend fun fetch(isoDate: String, widthPx: Int = 1920): DailyPhoto? = withContext(Dispatchers.IO) {
        try {
            val fileTitle = get(
                API.toHttpUrl().newBuilder()
                    .addQueryParameter("action", "query").addQueryParameter("format", "json")
                    .addQueryParameter("formatversion", "2").addQueryParameter("prop", "images")
                    .addQueryParameter("titles", "Template:POTD_protected/$isoDate")
                    .build().toString()
            )?.let(::parseFileTitle) ?: return@withContext null
            get(
                API.toHttpUrl().newBuilder()
                    .addQueryParameter("action", "query").addQueryParameter("format", "json")
                    .addQueryParameter("formatversion", "2").addQueryParameter("prop", "imageinfo")
                    .addQueryParameter("iiprop", "url|extmetadata").addQueryParameter("iiurlwidth", widthPx.toString())
                    .addQueryParameter("titles", fileTitle)
                    .build().toString()
            )?.let(::parseImageInfo)
        } catch (e: Exception) {
            Log.w(TAG, "Photo of the day failed", e)
            null
        }
    }

    private fun get(url: String): String? =
        client.newCall(Request.Builder().url(url).header("User-Agent", USER_AGENT).build()).execute().use {
            if (it.isSuccessful) it.body?.string() else null
        }

    fun parseFileTitle(body: String): String? = try {
        val images = JSONObject(body).getJSONObject("query").getJSONArray("pages").getJSONObject(0).getJSONArray("images")
        (0 until images.length()).map { images.getJSONObject(it).getString("title") }
            .firstOrNull { it.startsWith("File:") && Regex("(?i)\\.(jpe?g|png|webp)$").containsMatchIn(it) }
    } catch (e: Exception) {
        null
    }

    fun parseImageInfo(body: String): DailyPhoto? = try {
        val page = JSONObject(body).getJSONObject("query").getJSONArray("pages").getJSONObject(0)
        val info = page.getJSONArray("imageinfo").getJSONObject(0)
        val meta = info.optJSONObject("extmetadata")
        fun field(name: String) = meta?.optJSONObject(name)?.optString("value").orEmpty()
        val url = info.optString("thumburl").ifEmpty { info.getString("url") }
        if (!url.startsWith("https://upload.wikimedia.org/")) {
            null
        } else {
            DailyPhoto(
                imageUrl = url,
                title = plain(field("ObjectName")).ifEmpty { page.getString("title").removePrefix("File:").substringBeforeLast('.') },
                artist = plain(field("Artist")).ifEmpty { "Wikimedia Commons" },
                license = plain(field("LicenseShortName")).ifEmpty { "Wikimedia Commons" }
            )
        }
    } catch (e: Exception) {
        null
    }

    /** Wikimedia metadata is HTML; keep only its text. */
    fun plain(html: String): String =
        html.replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&nbsp;", " ")
            .replace("&lt;", "<").replace("&gt;", ">")
            .replace(Regex("\\s+"), " ").trim().take(120)
}
