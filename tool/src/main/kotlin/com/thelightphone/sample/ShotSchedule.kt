package com.thelightphone.sample

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.util.Locale

/**
 * When the next shot is due. Rolling schedules count from the last shot; the others follow the calendar, so the due
 * time is the next scheduled slot after the last shot (see [nextDue]).
 */
sealed interface ShotSchedule {
    /** One fixed day of the week, at a time. */
    data class Weekly(val day: DayOfWeek, val time: LocalTime) : ShotSchedule

    /** Every day at a time, for daily medicines. */
    data class Daily(val time: LocalTime) : ShotSchedule

    /** Two fixed days a week, each with its own time (split dosing, about every 3.5 days). */
    data class SplitDose(
        val firstDay: DayOfWeek,
        val firstTime: LocalTime,
        val secondDay: DayOfWeek,
        val secondTime: LocalTime,
    ) : ShotSchedule

    /** A set number of days after the last shot, at the same time of day. */
    data class Rolling(val days: Int) : ShotSchedule

    /** The 1st and the 15th of every month, at a time. */
    data class TwiceMonthly(val time: LocalTime) : ShotSchedule

    companion object {
        /** Every 7 days from the last shot: what Pokey did before schedules could be chosen. */
        val Default: ShotSchedule = Rolling(7)

        const val MIN_ROLLING_DAYS = 2
        const val MAX_ROLLING_DAYS = 30
        const val DEFAULT_ROLLING_DAYS = 5

        val DefaultWeekly = Weekly(DayOfWeek.SUNDAY, LocalTime.of(8, 0))
        val DefaultDaily = Daily(LocalTime.of(8, 0))
        val DefaultSplitDose = SplitDose(DayOfWeek.MONDAY, LocalTime.of(8, 0), DayOfWeek.THURSDAY, LocalTime.of(20, 0))
        val DefaultRolling = Rolling(DEFAULT_ROLLING_DAYS)
        val DefaultTwiceMonthly = TwiceMonthly(LocalTime.of(8, 0))

        /** Reads what [serialize] wrote; anything unreadable falls back to [Default]. */
        fun parse(text: String?): ShotSchedule {
            if (text.isNullOrBlank()) return Default
            return runCatching {
                val parts = text.split("|")
                when (parts[0]) {
                    "weekly" -> Weekly(DayOfWeek.valueOf(parts[1]), LocalTime.parse(parts[2]))
                    "daily" -> Daily(LocalTime.parse(parts[1]))
                    "split" -> SplitDose(DayOfWeek.valueOf(parts[1]), LocalTime.parse(parts[2]), DayOfWeek.valueOf(parts[3]), LocalTime.parse(parts[4]))
                    "rolling" -> Rolling(parts[1].toInt().coerceIn(MIN_ROLLING_DAYS, MAX_ROLLING_DAYS))
                    "monthly" -> TwiceMonthly(LocalTime.parse(parts[1]))
                    else -> Default
                }
            }.getOrDefault(Default)
        }
    }
}

fun ShotSchedule.serialize(): String = when (this) {
    is ShotSchedule.Weekly -> "weekly|$day|$time"
    is ShotSchedule.Daily -> "daily|$time"
    is ShotSchedule.SplitDose -> "split|$firstDay|$firstTime|$secondDay|$secondTime"
    is ShotSchedule.Rolling -> "rolling|$days"
    is ShotSchedule.TwiceMonthly -> "monthly|$time"
}

/**
 * When the shot after one taken at [lastShot] is due.
 *
 * A rolling schedule is simply [lastShot] plus its days. A calendar schedule has a list of slots (every Sunday at 8,
 * Monday and Thursday, the 1st and 15th, ...). The next due slot is the first one that comes after half of the shortest
 * gap between slots has passed since the shot: that way a shot taken a day early or late still counts as this slot's
 * shot and the next one is due at the following slot, instead of the same slot being due again at once.
 */
fun ShotSchedule.nextDue(lastShot: ZonedDateTime): ZonedDateTime {
    if (this is ShotSchedule.Rolling) return lastShot.plusDays(days.toLong())
    val slots = slotsAround(lastShot)
    val shortestGap = slots.zipWithNext { a, b -> Duration.between(a, b) }.minOrNull() ?: Duration.ofDays(1)
    val threshold = lastShot.plus(shortestGap.dividedBy(2))
    return slots.first { it.isAfter(threshold) }
}

/** The scheduled slots from a week before [around] to about two months after it, in order. */
private fun ShotSchedule.slotsAround(around: ZonedDateTime): List<ZonedDateTime> {
    val zone = around.zone
    val firstDate = around.toLocalDate().minusDays(8)
    val dates = generateSequence(firstDate) { it.plusDays(1) }.take(75)
    fun at(date: java.time.LocalDate, time: LocalTime) = ZonedDateTime.of(date, time, zone)
    return when (this) {
        is ShotSchedule.Weekly -> dates.filter { it.dayOfWeek == day }.map { at(it, time) }.toList()
        is ShotSchedule.Daily -> dates.map { at(it, time) }.toList()
        is ShotSchedule.SplitDose -> dates.flatMap { date ->
            listOfNotNull(
                if (date.dayOfWeek == firstDay) at(date, firstTime) else null,
                if (date.dayOfWeek == secondDay) at(date, secondTime) else null,
            ).asSequence()
        }.sorted().toList()
        is ShotSchedule.TwiceMonthly -> dates.filter { it.dayOfMonth == 1 || it.dayOfMonth == 15 }.map { at(it, time) }.toList()
        is ShotSchedule.Rolling -> emptyList()
    }
}

/** The name shown for a schedule choice, without its details. */
enum class SchedulePreset(val label: String) {
    WEEKLY("Weekly"),
    DAILY("Daily"),
    SPLIT_DOSE("Split dose"),
    ROLLING("Every X days"),
    TWICE_MONTHLY("Twice a month"),
}

val ShotSchedule.preset: SchedulePreset
    get() = when (this) {
        is ShotSchedule.Weekly -> SchedulePreset.WEEKLY
        is ShotSchedule.Daily -> SchedulePreset.DAILY
        is ShotSchedule.SplitDose -> SchedulePreset.SPLIT_DOSE
        is ShotSchedule.Rolling -> SchedulePreset.ROLLING
        is ShotSchedule.TwiceMonthly -> SchedulePreset.TWICE_MONTHLY
    }

/** The schedule a preset starts from when it is chosen, keeping what the current schedule already says where it can. */
fun SchedulePreset.starting(current: ShotSchedule): ShotSchedule = when (this) {
    SchedulePreset.WEEKLY -> if (current is ShotSchedule.Weekly) current else ShotSchedule.DefaultWeekly
    SchedulePreset.DAILY -> if (current is ShotSchedule.Daily) current else ShotSchedule.DefaultDaily
    SchedulePreset.SPLIT_DOSE -> if (current is ShotSchedule.SplitDose) current else ShotSchedule.DefaultSplitDose
    SchedulePreset.ROLLING -> if (current is ShotSchedule.Rolling) current else ShotSchedule.DefaultRolling
    SchedulePreset.TWICE_MONTHLY -> if (current is ShotSchedule.TwiceMonthly) current else ShotSchedule.DefaultTwiceMonthly
}

fun DayOfWeek.shortName(): String = getDisplayName(TextStyle.SHORT, Locale.getDefault())

fun DayOfWeek.fullName(): String = getDisplayName(TextStyle.FULL, Locale.getDefault())

/** A one-line description for the Profile row, such as "Weekly, Sun 8:00 AM" or "Every 5 days". */
fun ShotSchedule.summary(timeFormat: TimeFormat): String {
    fun t(time: LocalTime) = time.atDate(java.time.LocalDate.now()).format(timeFormat.timeFormatter())
    return when (this) {
        is ShotSchedule.Weekly -> "Weekly, ${day.shortName()} ${t(time)}"
        is ShotSchedule.Daily -> "Daily, ${t(time)}"
        is ShotSchedule.SplitDose -> "${firstDay.shortName()} ${t(firstTime)}, ${secondDay.shortName()} ${t(secondTime)}"
        is ShotSchedule.Rolling -> "Every $days days"
        is ShotSchedule.TwiceMonthly -> "1st and 15th, ${t(time)}"
    }
}

/** Which time of a schedule is being edited: its only one, or the first or second dose of a split dose. */
enum class ScheduleSlot { FIRST, SECOND }

/** The time of [slot], or null when the schedule has no such time (a rolling schedule has none). */
fun ShotSchedule.timeOf(slot: ScheduleSlot): LocalTime? = when (this) {
    is ShotSchedule.Weekly -> time
    is ShotSchedule.Daily -> time
    is ShotSchedule.TwiceMonthly -> time
    is ShotSchedule.SplitDose -> if (slot == ScheduleSlot.FIRST) firstTime else secondTime
    is ShotSchedule.Rolling -> null
}

fun ShotSchedule.withTime(slot: ScheduleSlot, newTime: LocalTime): ShotSchedule = when (this) {
    is ShotSchedule.Weekly -> copy(time = newTime)
    is ShotSchedule.Daily -> copy(time = newTime)
    is ShotSchedule.TwiceMonthly -> copy(time = newTime)
    is ShotSchedule.SplitDose -> if (slot == ScheduleSlot.FIRST) copy(firstTime = newTime) else copy(secondTime = newTime)
    is ShotSchedule.Rolling -> this
}

/** The next day of the week after the one set for [slot], wrapping round; schedules without a weekday are unchanged. */
fun ShotSchedule.withNextDay(slot: ScheduleSlot): ShotSchedule = when (this) {
    is ShotSchedule.Weekly -> copy(day = day.plus(1))
    is ShotSchedule.SplitDose -> if (slot == ScheduleSlot.FIRST) copy(firstDay = firstDay.plus(1)) else copy(secondDay = secondDay.plus(1))
    else -> this
}

/** The short value shown beside "Schedule" on the Profile screen, such as "Sun 8:00 AM" or "Every 5 days". */
fun ShotSchedule.profileValue(timeFormat: TimeFormat): String {
    fun t(time: LocalTime) = time.atDate(java.time.LocalDate.now()).format(timeFormat.timeFormatter())
    return when (this) {
        is ShotSchedule.Weekly -> "${day.shortName()} ${t(time)}"
        is ShotSchedule.Daily -> "Daily ${t(time)}"
        is ShotSchedule.SplitDose -> "${firstDay.shortName()} & ${secondDay.shortName()}"
        is ShotSchedule.Rolling -> "Every $days days"
        is ShotSchedule.TwiceMonthly -> "1st & 15th"
    }
}
