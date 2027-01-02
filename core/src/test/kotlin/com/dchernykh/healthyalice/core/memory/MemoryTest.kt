package com.dchernykh.healthyalice.core.memory

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MemoryTest {
    private val newYear = LocalDateTime.parse("2027-01-01T21:40")

    private fun reminder(
        at: String,
        repeat: Repeat,
    ) = Reminder(1, "Lucy's birthday", LocalDateTime.parse(at), repeat)

    private fun Reminder.nextAfter(now: String) = after(LocalDateTime.parse(now))?.next?.toString()

    @Test
    fun aBirthdayComesBackEveryYear() {
        val birthday = reminder("2027-09-15T09:00", Repeat.YEARLY)

        assertEquals("2027-09-15T09:00", birthday.nextAfter("2027-01-01T21:40"))
        assertEquals("2028-09-15T09:00", birthday.nextAfter("2027-09-15T09:00"))
        assertEquals("2031-09-15T09:00", birthday.nextAfter("2030-12-31T23:59"))
    }

    @Test
    fun theYearSomebodyWasBornInIsAsGoodAFirstTimeAsAny() {
        assertEquals("2027-09-15T09:00", reminder("1990-09-15T09:00", Repeat.YEARLY).nextAfter("2027-01-01T21:40"))
    }

    @Test
    fun theLastDayOfALeapFebruaryIsNotLostInOrdinaryYears() {
        val leapDay = reminder("2024-02-29T09:00", Repeat.YEARLY)

        assertEquals("2027-02-28T09:00", leapDay.nextAfter("2027-01-01T00:00"))
        // Counted from the first time, not from the last one, or it would stay on the 28th for good.
        assertEquals("2028-02-29T09:00", leapDay.nextAfter("2027-03-01T00:00"))
    }

    @Test
    fun aMonthlyReminderForThe31stRingsInShortMonthsToo() {
        val rent = reminder("2027-01-31T10:00", Repeat.MONTHLY)

        assertEquals("2027-02-28T10:00", rent.nextAfter("2027-01-31T10:00"))
        assertEquals("2027-03-31T10:00", rent.nextAfter("2027-02-28T10:00"))
    }

    @Test
    fun aMomentThatHasPassedSetsNothingUnlessItComesAgain() {
        val yesterday = newYear.minusDays(1)

        assertNull(Memory().remind("Call mother", yesterday, Repeat.NEVER, newYear))
        val daily = assertNotNull(Memory().remind("Take the pills", yesterday, Repeat.DAILY, newYear))
        assertEquals(newYear.plusDays(1), daily.reminders.single().next)
    }

    @Test
    fun aReminderMissedWhileThePhoneWasOffIsStillDue() {
        val memory =
            assertNotNull(Memory().remind("Birthday", newYear.plusHours(1), Repeat.YEARLY, newYear))
                .let { assertNotNull(it.remind("Call mother", newYear.plusMinutes(5), Repeat.NEVER, newYear)) }
        val switchedOn = newYear.plusHours(10)

        val due = memory.due(switchedOn)
        assertEquals(listOf("Call mother", "Birthday"), due.map { it.text }, "the earlier one first")

        val left = memory.afterRinging(due, switchedOn)
        assertEquals(listOf("Birthday"), left.reminders.map { it.text }, "one that never repeats is done with")
        assertTrue(left.due(switchedOn).isEmpty(), "and the other must not ring again at once")
        assertEquals(left, left.afterRinging(due, switchedOn), "nor lose its turn when it is told so twice")
    }

    @Test
    fun aNumberIsNeverGivenTwice() {
        val memory = Memory().remember("Lucy is a friend").remember("Allergic to nuts").forget(2)

        assertEquals(
            3,
            memory
                .remember("Lives by the sea")
                .facts
                .last()
                .id,
        )
        assertEquals("Lucy is a friend", memory.textOf(1))
        assertNull(memory.textOf(2))
    }
}
