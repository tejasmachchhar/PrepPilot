package com.preppilot.app.domain

import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyAvailabilityOverrideEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

/**
 * Transparent 24-hour capacity model.
 *
 * ADVANCED mode deducts work, commute, sleep and fixed routines from the day
 * before the user's requested study time is considered. BASIC mode trusts the
 * hours the user entered (they are already net availability) but still refuses
 * to claim more waking time than exists. Bonus opportunities (commute study,
 * work breaks) are kept separate and are never counted twice.
 */
object CapacityEngine {

    fun dayCapacity(
        profile: AvailabilityProfileEntity?,
        weeklyRows: List<WeeklyAvailabilityEntity>,
        shifts: List<ShiftPatternEntity>,
        override: DailyAvailabilityOverrideEntity?,
        date: LocalDate,
    ): DayCapacity {
        if (profile == null) {
            return DayCapacity(
                date = date,
                regularHours = 0.0,
                bonusHours = 0.0,
                freeHours = 0.0,
                warnings = listOf("Availability is not configured yet."),
            )
        }
        val advanced = profile.mode == AvailabilityMode.ADVANCED.name
        val dayRow = weeklyRows.firstOrNull { it.dayOfWeek == date.dayOfWeek.value }
        val isOff = override?.isOff ?: dayRow?.isOff ?: false
        val warnings = mutableListOf<String>()

        val requested = override?.regularHours
            ?: dayRow?.regularHours
            ?: (profile.weeklyTargetHours / 7.0)
        val bonusRequested = if (profile.bonusEnabled) {
            override?.bonusHours ?: dayRow?.bonusHours ?: 0.0
        } else 0.0

        val dayBit = 1 shl (date.dayOfWeek.value - 1)
        val shift = shifts.firstOrNull { it.isActive && it.daysMask and dayBit != 0 }
        val workMinutes = when {
            !advanced -> 0
            shift != null -> shiftDurationMinutes(shift.workStartMinute, shift.workEndMinute)
            profile.shiftDaysMask and dayBit != 0 && profile.workStartMinute != null && profile.workEndMinute != null ->
                shiftDurationMinutes(profile.workStartMinute!!, profile.workEndMinute!!)
            else -> 0
        }
        val commuteMinutes = if (!advanced || !profile.deductCommute) 0
        else shift?.commuteMinutes?.takeIf { it > 0 } ?: profile.commuteMinutes

        val sleepHours = if (profile.deductSleep) profile.sleepHours else 0.0
        val routineHours = if (profile.deductRoutine) {
            (profile.exerciseMinutes + profile.mealsChoresMinutes + profile.otherCommitmentsMinutes) / 60.0
        } else 0.0

        val workHours = workMinutes / 60.0
        val commuteHours = commuteMinutes / 60.0
        val free = max(0.0, 24.0 - workHours - commuteHours - sleepHours - routineHours)

        if (isOff) {
            return DayCapacity(
                date = date,
                regularHours = 0.0,
                bonusHours = 0.0,
                freeHours = free,
                workHours = workHours,
                commuteHours = commuteHours,
                sleepHours = sleepHours,
                routineHours = routineHours,
                requestedHours = requested,
                isOff = true,
                warnings = listOf("Marked as a day off."),
            )
        }

        var regular = max(0.0, requested)
        val capped = regular > free + 0.001
        if (capped) {
            regular = free
            warnings += "Only ${Dates.formatHours(free)} fit after fixed commitments; " +
                "${Dates.formatHours(requested)} was requested."
        }
        if (advanced && workHours > 0 && free < 1.0) {
            warnings += "A long shift leaves almost no realistic study time on this day. Consider a lighter target."
        }
        if (profile.bonusEnabled && bonusRequested > 0) {
            warnings += "Bonus time (commute/breaks) is counted separately from home-study capacity."
        }
        if (regular + bonusRequested > 24.0) {
            warnings += "Study time exceeds the hours in a day. Reduce the target."
        }

        return DayCapacity(
            date = date,
            regularHours = regular,
            bonusHours = max(0.0, bonusRequested),
            freeHours = free,
            workHours = workHours,
            commuteHours = commuteHours,
            sleepHours = sleepHours,
            routineHours = routineHours,
            requestedHours = requested,
            isOff = false,
            cappedByRealTime = capped,
            warnings = warnings,
        )
    }

    fun weekCapacity(
        profile: AvailabilityProfileEntity?,
        weeklyRows: List<WeeklyAvailabilityEntity>,
        shifts: List<ShiftPatternEntity>,
        overrides: List<DailyAvailabilityOverrideEntity>,
        weekStart: LocalDate,
        weekStartDay: Int = 1,
    ): WeekCapacity {
        val days = Dates.weekDays(weekStart).map { date ->
            dayCapacity(
                profile = profile,
                weeklyRows = weeklyRows,
                shifts = shifts,
                override = overrides.firstOrNull { it.date == Dates.format(date) },
                date = date,
            )
        }
        return WeekCapacity(weekStart, days)
    }

    fun capacitiesForWindow(
        profile: AvailabilityProfileEntity?,
        weeklyRows: List<WeeklyAvailabilityEntity>,
        shifts: List<ShiftPatternEntity>,
        overrides: List<DailyAvailabilityOverrideEntity>,
        window: DateWindow,
    ): Map<LocalDate, DayCapacity> {
        val overrideByDate = overrides.associateBy { it.date }
        return window.days.associateWith { date ->
            dayCapacity(profile, weeklyRows, shifts, overrideByDate[Dates.format(date)], date)
        }
    }

    /**
     * Checks a project's requested weekly target against the week's real
     * capacity, returning plain-language warnings for the capacity screen.
     */
    fun weeklyWarnings(
        week: WeekCapacity,
        weeklyTargetHours: Double,
    ): List<String> {
        val warnings = mutableListOf<String>()
        val total = week.regularHours
        if (weeklyTargetHours > total + 0.25) {
            warnings += "Weekly target ${Dates.formatHours(weeklyTargetHours)} exceeds the " +
                "${Dates.formatHours(total)} of regular capacity configured for this week."
        }
        val offDays = week.days.count { it.isOff }
        if (offDays > 0) {
            warnings += "$offDays day(s) off this week. Planned hours are spread over the remaining days."
        }
        val capped = week.days.count { it.cappedByRealTime }
        if (capped > 0) {
            warnings += "$capped day(s) were reduced to fit real free time after work, sleep and routines."
        }
        if (total > 0 && weeklyTargetHours / total > 0.9) {
            warnings += "This plan uses more than 90% of available regular time. Keep a buffer for delays and mocks."
        }
        return warnings
    }

    private fun shiftDurationMinutes(start: Int, end: Int): Int {
        val s = start.coerceIn(0, 24 * 60)
        val e = end.coerceIn(0, 24 * 60)
        return if (e >= s) e - s else (24 * 60 - s) + e
    }
}
