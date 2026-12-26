package com.example.api

import com.example.data.api.GeminiService
import com.example.data.api.WeatherService
import com.example.data.assistant.AssistantTools
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ParsingTest {

    @Test
    fun weather_parsesOpenMeteoCurrentBlock() {
        val body = """{"current":{"temperature_2m":-21.4,"relative_humidity_2m":71,"weather_code":3,"wind_speed_10m":2.5,"is_day":0}}"""
        val info = WeatherService.parseCurrent("Улаанбаатар", body)!!
        assertEquals(-21.4, info.temperature, 0.001)
        assertEquals(71, info.humidity)
        assertEquals("Үүлэрхэг", info.conditionDescription)
        assertEquals(false, info.isDay)
    }

    @Test
    fun weather_missingHumidity_isNullNotInvented() {
        val body = """{"current":{"temperature_2m":5.0,"weather_code":0,"wind_speed_10m":1.0}}"""
        assertNull(WeatherService.parseCurrent("X", body)!!.humidity)
    }

    @Test
    fun weather_badBody_returnsNull() {
        assertNull(WeatherService.parseCurrent("X", """{"error":true}"""))
        assertNull(WeatherService.parseGeocoding("""{"generationtime_ms":0.1}"""))
    }

    @Test
    fun weather_geocodingAndKnownCities() {
        val place = WeatherService.parseGeocoding("""{"results":[{"name":"Tokyo","latitude":35.68,"longitude":139.69}]}""")!!
        assertEquals("Tokyo", place.name)
        assertEquals("Дархан", WeatherService.findKnownPlace("Дархан хот")!!.name)
        assertEquals("Улаанбаатар", WeatherService.findKnownPlace("ulaanbaatar")!!.name)
        assertNull(WeatherService.findKnownPlace("Парис"))
    }

    @Test
    fun gemini_argsAreFlattened() {
        val flat = GeminiService.flattenArgs(
            mapOf("level" to JsonPrimitive(30), "city" to JsonPrimitive("Дархан"), "x" to JsonNull)
        )
        assertEquals("30", flat["level"])
        assertEquals("Дархан", flat["city"])
        assertNull(flat["x"])
    }

    @Test
    fun gemini_declaresExactlyTheSevenTools() {
        val names = GeminiService.functionDeclarations().map { it.javaClass.getDeclaredField("name").let { f -> f.isAccessible = true; f.get(it) as String } }
        assertEquals(AssistantTools.ALL.sorted(), names.sorted())
    }
}
