package com.example.data.api

import android.util.Log
import com.example.data.model.WeatherInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface WeatherResult {
    data class Success(val info: WeatherInfo) : WeatherResult
    data class CityNotFound(val city: String) : WeatherResult
    data class Failed(val city: String) : WeatherResult
}

/**
 * Current weather from Open-Meteo (free, no key). When the request fails the app says so; it never
 * shows made-up numbers.
 */
object WeatherService {
    private const val TAG = "WeatherService"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    data class Place(val name: String, val latitude: Double, val longitude: Double)

    /** Mongolian cities the geocoder may not find by their Cyrillic names. */
    private val knownPlaces = listOf(
        Place("Улаанбаатар", 47.9077, 106.8832) to listOf("улаанбаатар", "ulaanbaatar", "ub", "улаанбаатарын"),
        Place("Дархан", 49.4867, 105.9228) to listOf("дархан", "darkhan"),
        Place("Эрдэнэт", 49.0333, 104.0833) to listOf("эрдэнэт", "erdenet"),
        Place("Чойбалсан", 48.0772, 114.5347) to listOf("чойбалсан", "choibalsan"),
        Place("Мөрөн", 49.6342, 100.1625) to listOf("мөрөн", "murun", "moron"),
        Place("Ховд", 48.0056, 91.6419) to listOf("ховд", "khovd"),
        Place("Өлгий", 48.9683, 89.9625) to listOf("өлгий", "ulgii", "olgii"),
        Place("Даланзадгад", 43.5708, 104.4250) to listOf("даланзадгад", "dalanzadgad"),
        Place("Сайншанд", 44.8917, 110.1400) to listOf("сайншанд", "sainshand"),
        Place("Зуунмод", 47.7069, 106.9528) to listOf("зуунмод", "zuunmod")
    )

    fun findKnownPlace(city: String): Place? {
        val q = city.lowercase().trim().removeSuffix(" хот").removeSuffix(" хотын").trim()
        return knownPlaces.firstOrNull { (_, names) -> names.any { q == it || q.startsWith("$it ") } }?.first
    }

    /** Coordinates of a city (known Mongolian cities first, then the geocoder). Null when not found. */
    suspend fun locate(city: String): Place? = withContext(Dispatchers.IO) {
        val clean = city.trim().ifBlank { "Улаанбаатар" }
        try {
            findKnownPlace(clean) ?: geocode(clean)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun fetchWeather(city: String): WeatherResult = withContext(Dispatchers.IO) {
        val cleanCity = city.trim().ifBlank { "Улаанбаатар" }
        try {
            val place = findKnownPlace(cleanCity) ?: geocode(cleanCity)
                ?: return@withContext WeatherResult.CityNotFound(cleanCity)

            val url = "https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
                .addQueryParameter("latitude", place.latitude.toString())
                .addQueryParameter("longitude", place.longitude.toString())
                .addQueryParameter(
                    "current",
                    "temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m,is_day"
                )
                .addQueryParameter("wind_speed_unit", "ms")
                .addQueryParameter("timezone", "auto")
                .build()

            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext WeatherResult.Failed(cleanCity)
                val body = response.body?.string() ?: return@withContext WeatherResult.Failed(cleanCity)
                val info = parseCurrent(place.name, body) ?: return@withContext WeatherResult.Failed(cleanCity)
                WeatherResult.Success(info)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Weather request failed for $cleanCity", e)
            WeatherResult.Failed(cleanCity)
        }
    }

    private fun geocode(city: String): Place? {
        val url = "https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", city)
            .addQueryParameter("count", "1")
            .addQueryParameter("language", "en")
            .addQueryParameter("format", "json")
            .build()
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Geocoding HTTP ${response.code}")
            return parseGeocoding(response.body?.string().orEmpty())
        }
    }

    fun parseGeocoding(body: String): Place? {
        val results = JSONObject(body).optJSONArray("results") ?: return null
        if (results.length() == 0) return null
        val first = results.getJSONObject(0)
        return Place(first.getString("name"), first.getDouble("latitude"), first.getDouble("longitude"))
    }

    fun parseCurrent(cityName: String, body: String): WeatherInfo? {
        val current = JSONObject(body).optJSONObject("current") ?: return null
        if (!current.has("temperature_2m")) return null
        val code = current.optInt("weather_code", -1)
        return WeatherInfo(
            cityName = cityName,
            temperature = current.getDouble("temperature_2m"),
            windSpeed = current.optDouble("wind_speed_10m", 0.0),
            humidity = if (current.has("relative_humidity_2m")) current.getInt("relative_humidity_2m") else null,
            weatherCode = code,
            conditionDescription = describe(code),
            isDay = current.optInt("is_day", 1) == 1
        )
    }

    fun describe(code: Int): String = when (code) {
        0 -> "Цэлмэг"
        1 -> "Ихэвчлэн цэлмэг"
        2 -> "Багавтар үүлтэй"
        3 -> "Үүлэрхэг"
        45, 48 -> "Манантай"
        51, 53, 55, 56, 57 -> "Шиврээ бороотой"
        61, 63, 65, 66, 67 -> "Бороотой"
        71, 73, 75, 77 -> "Цастай"
        80, 81, 82 -> "Аадар бороотой"
        85, 86 -> "Цасан шуургатай"
        95, 96, 99 -> "Аянга цахилгаантай"
        else -> "Тодорхойгүй"
    }

    /** One sentence to speak aloud. */
    fun spokenSummary(info: WeatherInfo): String {
        val temp = Math.round(info.temperature)
        val humidity = info.humidity?.let { ", чийгшил $it хувь" } ?: ""
        return "${info.cityName}: ${info.conditionDescription.lowercase()}, $temp градус, " +
            "салхи секундэд ${"%.1f".format(info.windSpeed)} метр$humidity."
    }
}
