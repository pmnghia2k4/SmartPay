package com.example.smartpay

import com.example.smartpay.reminders.ReviewSchedule
import com.example.smartpay.reminders.ReviewPeriod
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime

class ReviewScheduleTest {
    private val evening = ReviewSchedule(enabled = true)
    private val atEight = ZonedDateTime.parse("2026-12-31T20:00:00+07:00[Asia/Ho_Chi_Minh]")
    private val day = atEight.toLocalDate().toEpochDay()
    private val never = Long.MIN_VALUE

    @Test fun closingReviewCoversExactlyTheCalendarMonthAndCanOpenTheFollowingMorning() {
        for (end in listOf("2026-02-28", "2028-02-29", "2026-04-30", "2026-12-31").map(LocalDate::parse)) {
            val period = ReviewPeriod(end)
            assertEquals(end.withDayOfMonth(1), period.start)
            assertEquals(end, period.month?.atEndOfMonth())
            assertFalse(period.activeOn(end.minusDays(1)))
            assertTrue(period.activeOn(end))
            assertTrue(period.activeOn(end.plusDays(1)))
            assertFalse(period.activeOn(end.plusDays(2)))
            val daily = ReviewPeriod(end.minusDays(1))
            assertEquals(end.minusDays(1), daily.start)
            assertNull(daily.month)
            assertFalse(daily.activeOn(end))
        }
    }

    @Test fun startsOffAndDoesNotAcceptAnOldAlarm() {
        val initial = ReviewSchedule()
        assertEquals("20:00", initial.label)
        assertNull(initial.next(atEight.minusHours(1), never))
        assertFalse(initial.due(atEight, day, initial.minute, never))
    }

    @Test fun choosesNextLocalTimeAcrossMidnightAndYearChange() {
        assertEquals(atEight, evening.next(atEight.minusSeconds(1), never))
        assertEquals(atEight.plusDays(1), evening.next(atEight.plusMinutes(1), never))
        assertEquals(atEight.plusDays(1), evening.next(atEight.minusHours(2), day))
        val midnight = ReviewSchedule(true, 0)
        assertEquals("00:00", midnight.label)
        assertEquals(atEight.plusHours(4), midnight.next(atEight, day))
        assertEquals("23:59", ReviewSchedule(true, 1439).label)
    }

    @Test fun acceptsOnlyCurrentSettingOnSameDayAndAtMostOnce() {
        assertFalse(evening.due(atEight.minusSeconds(1), day, evening.minute, never))
        assertTrue(evening.due(atEight, day, evening.minute, never))
        assertTrue(evening.due(atEight.plusMinutes(32), day, evening.minute, day - 1))
        assertFalse(evening.due(atEight.plusMinutes(32), day, evening.minute, day))
        assertFalse(evening.due(atEight, day, evening.minute - 1, never))
        assertFalse(evening.due(atEight.plusDays(1), day, evening.minute, never))
        val later = ReviewSchedule(true, 21 * 60)
        assertFalse(later.due(atEight.plusHours(1), day, later.minute, day))
        assertTrue(later.due(atEight.plusDays(1).plusHours(1), day + 1, later.minute, day))
    }

    @Test fun changingUtcOffsetKeepsTheSelectedHour() {
        val before = ZonedDateTime.parse("2026-03-28T21:15:00+01:00[Europe/Berlin]")
        val next = ZonedDateTime.parse("2026-03-29T20:00:00+02:00[Europe/Berlin]")
        assertEquals(next, evening.next(before, never))
    }
}
