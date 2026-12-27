package com.example.family

import com.example.data.api.AirQuality
import com.example.data.api.AirQualityService
import com.example.data.api.PhotoOfTheDay
import com.example.data.assistant.ToolCall
import com.example.data.assistant.ToolCallMapper
import com.example.data.assistant.ToolMapping
import com.example.data.model.AssistantActionType
import com.example.data.model.WeatherInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FamilyDataTest {
    private val utc = TimeZone.getTimeZone("UTC")
    private val midnight = 1_800_000_000_000L - (1_800_000_000_000L % 86_400_000L)
    private var now = midnight + 7 * 3_600_000L // 07:00
    private val store = FamilyTestStore()
    private var ids = 0

    private fun reminders() = ReminderStore(store, clock = { now }, timeZone = { utc }, newId = { "r${ids++}" })

    @Test
    fun favoritesCountRepeatsAndCanBeDeleted() {
        val favs = FavoritesStore(store, clock = { now++ })
        favs.record(FavoriteKind.APP, "Voo")
        favs.record(FavoriteKind.YOUTUBE, "монгол ардын дуу")
        favs.record(FavoriteKind.APP, "voo ")
        assertEquals(listOf("Voo", "монгол ардын дуу"), favs.top(5).map { it.value })
        assertEquals(2, favs.top(1).single().count)
        assertEquals("Voo нээ", favs.top(1).single().command)
        favs.remove(FavoriteKind.APP, "VOO")
        assertEquals(listOf("монгол ардын дуу"), favs.all().map { it.value })
        favs.clear()
        assertTrue(favs.all().isEmpty())
    }

    @Test
    fun childProfileKeepsNoFavorites() {
        val family = FamilyManager(store, clock = { now }, timeZone = { utc })
        family.selectProfile(ProfileType.CHILD)
        family.recordFavorite(FavoriteKind.APP, "YouTube")
        assertTrue(family.ui.value.favorites.isEmpty())
        family.selectProfile(ProfileType.ADULT)
        family.recordFavorite(FavoriteKind.APP, "YouTube")
        assertEquals(1, family.ui.value.favorites.size)
    }

    @Test
    fun remindersAreDueOnceAndDailyOnesComeBack() {
        val r = reminders()
        assertNotNull(r.add("Эм уух", 8, 0, ReminderDay.TODAY))
        assertNull(r.add("Өнгөрсөн", 6, 0, ReminderDay.TODAY))
        assertNotNull(r.add("Хүүхдээ унтуул", 21, 0, ReminderDay.DAILY))
        assertNotNull(r.add("Төлбөр", 9, 30, ReminderDay.TOMORROW))
        assertEquals(listOf("Эм уух", "Хүүхдээ унтуул"), r.laterToday().map { it.text })

        now = midnight + 8 * 3_600_000L + 60_000L
        assertEquals(listOf("Эм уух"), r.takeDue().map { it.text })
        assertTrue(r.takeDue().isEmpty())

        now = midnight + 21 * 3_600_000L
        assertEquals(listOf("Хүүхдээ унтуул"), r.takeDue().map { it.text })
        val daily = r.all().single { it.daily }
        assertEquals(midnight + 86_400_000L + 21 * 3_600_000L, daily.atMillis)

        // The app was off for hours: a late reminder is dropped, not spoken.
        now = midnight + 86_400_000L + 12 * 3_600_000L
        assertTrue(r.takeDue().none { it.text == "Төлбөр" })
        assertFalse(r.all().any { it.text == "Төлбөр" })
    }

    @Test
    fun clockAndDayParsing() {
        assertEquals(8 to 0, parseClock("8"))
        assertEquals(20 to 5, parseClock("20:05"))
        assertEquals(7 to 30, parseClock("7.30"))
        assertNull(parseClock("25:00"))
        assertNull(parseClock("8:7"))
        assertEquals(ReminderDay.TODAY, ReminderDay.parse(null))
        assertEquals(ReminderDay.DAILY, ReminderDay.parse("daily"))
        assertNull(ReminderDay.parse("someday"))
    }

    @Test
    fun reminderToolCallMapsToAnAction() {
        val ok = ToolCallMapper.map(ToolCall("set_reminder", mapOf("text" to "Эм уух", "time" to "8:30", "day" to "tomorrow")))
        val action = (ok as ToolMapping.Action).action
        assertEquals(AssistantActionType.SET_REMINDER, action.type)
        assertEquals("tomorrow|08:30", action.parameter)
        assertEquals("Эм уух", action.query)
        assertTrue(ToolCallMapper.map(ToolCall("set_reminder", mapOf("text" to "x", "time" to "noon"))) is ToolMapping.Invalid)
        assertTrue(ToolCallMapper.map(ToolCall("set_reminder", mapOf("time" to "8"))) is ToolMapping.Invalid)
        assertEquals(
            AssistantActionType.SHOW_BRIEF,
            ((ToolCallMapper.map(ToolCall("morning_brief", emptyMap())) as ToolMapping.Action).action.type)
        )
    }

    @Test
    fun morningBriefFitsInAMinuteEvenWhenFull() {
        val weather = WeatherInfo("Улаанбаатар", -18.4, 3.2, 70, 3, "Үүлэрхэг")
        val many = (1..12).map { Reminder("$it", "Маш урт сануулга номер $it, гэрийн даалгавраа хийж дуусгаад унтах", 9, it, false, now + it) }
        for (profile in ProfileType.entries) {
            for (pace in listOf(0.8f, 0.95f, 1.15f)) {
                val wps = MorningBrief.wordsPerSecond(pace)
                val text = MorningBrief.compose(
                    BriefInput(profile, now, weather, AirQuality(165, 80.0), many, childMinutesLeft = 40, timeZone = utc), wps
                )
                assertTrue("$profile $pace: $text", MorningBrief.estimateSeconds(text, wps) <= MorningBrief.MAX_SECONDS)
                assertTrue(text.startsWith("Өглөөний мэнд!"))
            }
        }
    }

    @Test
    fun morningBriefSaysWhatMatters() {
        val wps = MorningBrief.wordsPerSecond(0.95f)
        val text = MorningBrief.compose(
            BriefInput(
                ProfileType.CHILD, now, null, AirQuality(42, 9.0),
                listOf(Reminder("1", "Сургууль", 7, 45, false, now + 1)), childMinutesLeft = 25, timeZone = utc
            ),
            wps
        )
        assertTrue(text, text.contains("Цаг агаарын мэдээ одоо авч чадсангүй"))
        assertTrue(text, text.contains("индекс 42, сайн"))
        assertTrue(text, text.contains("25 минут үлдсэн"))
        assertTrue(text, text.contains("07:45-д: Сургууль."))
        val noReminders = MorningBrief.compose(BriefInput(ProfileType.ADULT, now, null, null, emptyList(), null, utc), wps)
        assertTrue(noReminders.contains("сануулга алга"))
    }

    @Test
    fun airQualityParsingAndBands() {
        val aq = AirQualityService.parse("""{"current":{"time":"2026-12-27T08:00","us_aqi":157.0,"pm2_5":65.3}}""")!!
        assertEquals(157, aq.usAqi)
        assertEquals(65.3, aq.pm25!!, 0.01)
        assertNull(AirQualityService.parse("""{"current":{"us_aqi":null}}"""))
        assertNull(AirQualityService.parse("not json"))
        assertEquals("сайн", AirQualityService.category(50))
        assertEquals("эрүүл бус", AirQualityService.category(157))
        assertEquals("аюултай", AirQualityService.category(420))
        assertNull(AirQualityService.advice(30))
        assertNotNull(AirQualityService.advice(157))
    }

    @Test
    fun photoOfTheDayParsing() {
        val images = """{"query":{"pages":[{"title":"Template:POTD protected/2026-12-27","images":[
            {"title":"File:Commons-logo.svg"},{"title":"File:Gobi Desert Mongolia.jpg"}]}]}}"""
        assertEquals("File:Gobi Desert Mongolia.jpg", PhotoOfTheDay.parseFileTitle(images))
        val info = """{"query":{"pages":[{"title":"File:Gobi Desert Mongolia.jpg","imageinfo":[{
            "url":"https://upload.wikimedia.org/wikipedia/commons/a/ab/Gobi.jpg",
            "thumburl":"https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Gobi.jpg/1920px-Gobi.jpg",
            "extmetadata":{"Artist":{"value":"<a href=\"//commons.wikimedia.org/wiki/User:X\">Jane &amp; Doe</a>"},
            "LicenseShortName":{"value":"CC BY-SA 4.0"},"ObjectName":{"value":"Gobi Desert"}}}]}]}}"""
        val photo = PhotoOfTheDay.parseImageInfo(info)!!
        assertEquals("https://upload.wikimedia.org/wikipedia/commons/thumb/a/ab/Gobi.jpg/1920px-Gobi.jpg", photo.imageUrl)
        assertEquals("Jane & Doe", photo.artist)
        assertEquals("CC BY-SA 4.0", photo.license)
        assertEquals("Gobi Desert", photo.title)
        val elsewhere = info.replace("https://upload.wikimedia.org", "https://evil.example")
        assertNull(PhotoOfTheDay.parseImageInfo(elsewhere))
    }

    @Test
    fun leavingTheChildProfileNeedsThePinOnlyWhenOneIsSet() {
        val family = FamilyManager(store, clock = { now }, timeZone = { utc })
        family.selectProfile(ProfileType.CHILD)
        assertFalse(family.needsPinToSelect(ProfileType.ADULT))
        family.pin.set("2580", null)
        assertTrue(family.needsPinToSelect(ProfileType.ADULT))
        assertFalse(family.needsPinToSelect(ProfileType.CHILD))
        family.selectProfile(ProfileType.ADULT)
        assertFalse(family.needsPinToSelect(ProfileType.CHILD))
    }

    @Test
    fun childTimeRunsOutAndAParentCanAddMore() {
        val family = FamilyManager(store, clock = { now }, timeZone = { utc })
        family.setDailyLimit(30)
        family.selectProfile(ProfileType.CHILD)
        var ranOut = false
        repeat(61) {
            if (family.tick()) ranOut = true
            now += 30_000L
        }
        assertTrue(ranOut)
        assertTrue(family.ui.value.timeUp)
        assertTrue(family.policy().timeUp)
        family.addBonusMinutes(15)
        assertFalse(family.ui.value.timeUp)
        assertEquals(15, family.ui.value.childMinutesLeft)
    }

    @Test
    fun morningBriefComesOncePerDayPerProfileInTheMorning() {
        val family = FamilyManager(store, clock = { now }, timeZone = { utc })
        assertTrue(family.takeAutoBriefTurn())
        assertFalse(family.takeAutoBriefTurn())
        family.selectProfile(ProfileType.ELDER)
        assertTrue(family.takeAutoBriefTurn())
        now = midnight + 14 * 3_600_000L
        family.selectProfile(ProfileType.ADULT)
        assertFalse(family.takeAutoBriefTurn())
        family.setAutoBrief(false)
        now += 86_400_000L - 7 * 3_600_000L
        assertFalse(family.takeAutoBriefTurn())
    }
}
