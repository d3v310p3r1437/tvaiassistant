package com.example.data.api

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Current air quality: US AQI and PM2.5 in µg/m³. */
data class AirQuality(val usAqi: Int, val pm25: Double?)

/**
 * Air quality from the Open-Meteo Air Quality API (CAMS global model, about 45 km grid). It is a
 * model estimate, not a reading from a local station, and the screen says so.
 */
object AirQualityService {
    private const val TAG = "AirQualityService"
    const val ATTRIBUTION = "Агаарын чанар: CAMS загвар, Open-Meteo (~45 км нарийвчлал, орон нутгийн станцаас зөрж болно)"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    suspend fun fetch(latitude: Double, longitude: Double): AirQuality? = withContext(Dispatchers.IO) {
        try {
            val url = "https://air-quality-api.open-meteo.com/v1/air-quality".toHttpUrl().newBuilder()
                .addQueryParameter("latitude", latitude.toString())
                .addQueryParameter("longitude", longitude.toString())
                .addQueryParameter("current", "us_aqi,pm2_5")
                .build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                parse(response.body?.string() ?: return@withContext null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Air quality request failed", e)
            null
        }
    }

    fun parse(body: String): AirQuality? = try {
        val current = JSONObject(body).getJSONObject("current")
        if (current.isNull("us_aqi")) {
            null
        } else {
            AirQuality(
                usAqi = current.getDouble("us_aqi").toInt(),
                pm25 = if (current.isNull("pm2_5")) null else current.getDouble("pm2_5")
            )
        }
    } catch (e: Exception) {
        null
    }

    /** The US AQI band, in Mongolian. */
    fun category(aqi: Int): String = when {
        aqi <= 50 -> "сайн"
        aqi <= 100 -> "дунд зэрэг"
        aqi <= 150 -> "мэдрэмтгий хүмүүст эрүүл бус"
        aqi <= 200 -> "эрүүл бус"
        aqi <= 300 -> "маш эрүүл бус"
        else -> "аюултай"
    }

    /**
     * The general US EPA advice for the band, for children and older people. Not medical advice;
     * null when the air is good enough that there is nothing to add.
     */
    fun advice(aqi: Int): String? = when {
        aqi <= 50 -> null
        aqi <= 100 -> "Маш мэдрэмтгий хүмүүс гадаа удаан, хүчтэй хөдөлгөөн хийхийг багасгавал зүгээр."
        aqi <= 150 -> "Хүүхэд, ахмад настан гадаа удаан, хүчтэй хөдөлгөөн хийхийг багасгаарай."
        aqi <= 200 -> "Хүүхэд, ахмад настан гадаа удаан байхгүй байх нь зүйтэй; бусад нь ч багасгаарай."
        else -> "Хүүхэд, ахмад настан гадаа гарахгүй байх нь зүйтэй; бусад нь ч гадаа байхаа хязгаарлаарай."
    }

    fun spokenSummary(air: AirQuality): String =
        "Агаарын чанарын индекс ${air.usAqi}, ${category(air.usAqi)}." + (advice(air.usAqi)?.let { " $it" } ?: "")
}
