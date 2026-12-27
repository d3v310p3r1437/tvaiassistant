package com.example.family

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ParentPinAndTimeTest {
    private var now = 1_800_000_000_000L
    private val store = FamilyTestStore()
    private val pin = ParentPin(store, clock = { now })

    @Test
    fun pinIsStoredOnlyAsASaltedHash() {
        assertEquals(ParentPin.Check.NotSet, pin.verify("1234"))
        assertFalse(pin.set("12a4", null))
        assertFalse(pin.set("123", null))
        assertTrue(pin.set("258036", null))
        assertFalse(store.map.values.any { it?.contains("258036") == true })
        assertEquals(ParentPin.Check.Ok, pin.verify("258036"))
        assertTrue(pin.verify("0000") is ParentPin.Check.Wrong)
    }

    @Test
    fun changingOrRemovingNeedsTheCurrentPin() {
        pin.set("2580", null)
        assertFalse(pin.set("1111", null))
        assertFalse(pin.set("1111", "9999"))
        assertTrue(pin.set("1111", "2580"))
        assertEquals(ParentPin.Check.Ok, pin.verify("1111"))
        assertFalse(pin.clear("2580"))
        assertTrue(pin.clear("1111"))
        assertFalse(pin.isSet())
    }

    @Test
    fun fiveWrongTriesLockItAndLockoutsGrow() {
        pin.set("2580", null)
        repeat(4) { assertTrue(pin.verify("0000") is ParentPin.Check.Wrong) }
        val locked = pin.verify("0000") as ParentPin.Check.Locked
        assertEquals(now + 60_000L, locked.untilMs)
        assertTrue(pin.verify("2580") is ParentPin.Check.Locked) // even the right PIN waits
        now += 61_000L
        repeat(5) { pin.verify("0000") }
        assertEquals(now + 120_000L, (pin.verify("2580") as ParentPin.Check.Locked).untilMs)
        now += 121_000L
        assertEquals(ParentPin.Check.Ok, pin.verify("2580"))
        assertEquals(15 * 60_000L, ParentPin.lockoutMs(10))
    }

    @Test
    fun screenTimeCountsOnlyWhileTheChildIsActiveAndResetsDaily() {
        val utc = TimeZone.getTimeZone("UTC")
        now = 1_800_000_000_000L - (1_800_000_000_000L % 86_400_000L) + 8 * 3_600_000L // 08:00 UTC
        val ledger = ScreenTimeLedger(store, clock = { now }, timeZone = { utc })
        ledger.tick(true)
        repeat(20) {
            now += 30_000L
            ledger.tick(true)
        }
        assertEquals(10, ledger.usedMinutes())
        now += 10 * 60_000L // app not running: a long gap counts nothing
        ledger.tick(true)
        assertEquals(10, ledger.usedMinutes())
        now += 30_000L
        ledger.tick(false)
        assertEquals(10, ledger.usedMinutes())
        assertEquals(5, ledger.minutesLeft(15))
        assertNull(ledger.minutesLeft(0))
        assertFalse(ledger.isTimeUp(15))
        assertTrue(ledger.isTimeUp(10))
        ledger.addBonus(15)
        assertFalse(ledger.isTimeUp(10))
        now += 24 * 3_600_000L
        assertEquals(0, ledger.usedMinutes())
        assertTrue(!ledger.isTimeUp(10))
    }
}
