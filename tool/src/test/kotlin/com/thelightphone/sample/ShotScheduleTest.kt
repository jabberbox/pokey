package com.thelightphone.sample

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.Test
import kotlin.test.assertEquals

class ShotScheduleTest {
    private val zone = ZoneId.of("America/Los_Angeles")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.of(year, month, day, hour, minute), zone)

    // December 2026: the 6th is a Sunday, the 7th a Monday, the 10th a Thursday.
    private val weekly = ShotSchedule.Weekly(DayOfWeek.SUNDAY, LocalTime.of(8, 0))

    @Test
    fun weeklyIsDueTheNextSundayAfterAShotOnSunday() {
        assertEquals(at(2026, 12, 13, 8), weekly.nextDue(at(2026, 12, 6, 9)))
    }

    @Test
    fun weeklyShotTakenEarlyOrLateStillMeansNextWeeksSlot() {
        assertEquals(at(2026, 12, 13, 8), weekly.nextDue(at(2026, 12, 4, 20))) // Friday, two days early
        assertEquals(at(2026, 12, 13, 8), weekly.nextDue(at(2026, 12, 7, 10))) // Monday, a day late
    }

    @Test
    fun splitDoseAlternatesBetweenItsTwoSlots() {
        val split = ShotSchedule.SplitDose(DayOfWeek.MONDAY, LocalTime.of(8, 0), DayOfWeek.THURSDAY, LocalTime.of(20, 0))
        assertEquals(at(2026, 12, 10, 20), split.nextDue(at(2026, 12, 7, 9)))  // Monday shot, then Thursday evening
        assertEquals(at(2026, 12, 14, 8), split.nextDue(at(2026, 12, 10, 21))) // Thursday shot, then Monday morning
        assertEquals(at(2026, 12, 10, 20), split.nextDue(at(2026, 12, 8, 9)))  // a Tuesday shot counts as Monday's
    }

    @Test
    fun dailyIsDueTomorrowAtItsTime() {
        val daily = ShotSchedule.Daily(LocalTime.of(8, 0))
        assertEquals(at(2026, 12, 7, 8), daily.nextDue(at(2026, 12, 6, 8, 5)))
        assertEquals(at(2026, 12, 7, 8), daily.nextDue(at(2026, 12, 6, 7)))
    }

    @Test
    fun twiceMonthlyFollowsThe1stAndThe15th() {
        val monthly = ShotSchedule.TwiceMonthly(LocalTime.of(8, 0))
        assertEquals(at(2026, 12, 15, 8), monthly.nextDue(at(2026, 12, 1, 9)))
        assertEquals(at(2027, 1, 1, 8), monthly.nextDue(at(2026, 12, 15, 9)))
        assertEquals(at(2027, 1, 15, 8), monthly.nextDue(at(2026, 12, 31, 20))) // taken early for Jan 1
    }

    @Test
    fun rollingCountsFromTheLastShot() {
        assertEquals(at(2026, 12, 11, 9, 30), ShotSchedule.Rolling(5).nextDue(at(2026, 12, 6, 9, 30)))
        assertEquals(at(2026, 12, 13, 9, 30), ShotSchedule.Default.nextDue(at(2026, 12, 6, 9, 30)))
    }

    @Test
    fun aScheduleSurvivesBeingSavedAndRead() {
        val all = listOf(
            weekly,
            ShotSchedule.DefaultDaily,
            ShotSchedule.DefaultSplitDose,
            ShotSchedule.Rolling(10),
            ShotSchedule.DefaultTwiceMonthly,
        )
        all.forEach { assertEquals(it, ShotSchedule.parse(it.serialize())) }
    }

    @Test
    fun anythingUnreadableFallsBackToEverySevenDays() {
        assertEquals(ShotSchedule.Default, ShotSchedule.parse(null))
        assertEquals(ShotSchedule.Default, ShotSchedule.parse(""))
        assertEquals(ShotSchedule.Default, ShotSchedule.parse("weekly|FUNDAY|8"))
        assertEquals(ShotSchedule.Default, ShotSchedule.parse("nonsense"))
    }

    @Test
    fun rollingDaysAreKeptInRange() {
        assertEquals(ShotSchedule.Rolling(ShotSchedule.MAX_ROLLING_DAYS), ShotSchedule.parse("rolling|400"))
        assertEquals(ShotSchedule.Rolling(ShotSchedule.MIN_ROLLING_DAYS), ShotSchedule.parse("rolling|0"))
    }
}
