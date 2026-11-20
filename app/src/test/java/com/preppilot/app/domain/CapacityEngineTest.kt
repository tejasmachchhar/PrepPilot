package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CapacityEngineTest {

    private fun profile(
        mode: String = AvailabilityMode.ADVANCED.name,
        sleep: Double = 8.0,
        workStart: Int? = 9 * 60,
        workEnd: Int? = 18 * 60,
        shiftDays: Int = 0b0000001,
        commute: Int = 60,
        routine: Int = 30,
        bonusEnabled: Boolean = true,
        deductCommute: Boolean = true,
    ) = com.preppilot.app.data.db.AvailabilityProfileEntity(
        id = 1,
        projectId = TestFixtures.PROJECT_ID,
        mode = mode,
        weeklyTargetHours = 21.0,
        sleepHours = sleep,
        exerciseMinutes = 0,
        commuteMinutes = commute,
        mealsChoresMinutes = routine,
        otherCommitmentsMinutes = 0,
        deductSleep = true,
        deductRoutine = true,
        deductCommute = deductCommute,
        bonusEnabled = bonusEnabled,
        workStartMinute = workStart,
        workEndMinute = workEnd,
        shiftDaysMask = shiftDays,
        updatedAt = 0,
    )

    private fun row(
        day: Int = 1,
        regular: Double = 8.0,
        bonus: Double = 0.0,
        off: Boolean = false,
    ) = com.preppilot.app.data.db.WeeklyAvailabilityEntity(
        id = 1,
        profileId = 1,
        dayOfWeek = day,
        regularHours = regular,
        bonusHours = bonus,
        isOff = off,
    )

    @Test
    fun advancedModeCapsRequestedStudyAtRealFreeTime() {
        val date = LocalDate.of(2026, 1, 5) // Monday
        val result = CapacityEngine.dayCapacity(
            profile = profile(),
            weeklyRows = listOf(row(regular = 8.0)),
            shifts = emptyList(),
            override = null,
            date = date,
        )

        // 24 - 9 work - 1 commute - 8 sleep - 0.5 routine = 5.5 hours.
        assertEquals(5.5, result.freeHours, 0.001)
        assertEquals(5.5, result.regularHours, 0.001)
        assertEquals(8.0, result.requestedHours, 0.001)
        assertTrue(result.cappedByRealTime)
        assertTrue(result.warnings.any { it.contains("Only") })
    }

    @Test
    fun offDayRemovesStudyTargetButKeepsFreeTime() {
        val result = CapacityEngine.dayCapacity(
            profile = profile(mode = AvailabilityMode.BASIC.name),
            weeklyRows = listOf(row(regular = 4.0, off = true)),
            shifts = emptyList(),
            override = null,
            date = LocalDate.of(2026, 1, 5),
        )

        assertTrue(result.isOff)
        assertEquals(0.0, result.regularHours, 0.001)
        assertTrue(result.freeHours > 0.0)
        assertTrue(result.warnings.any { it.contains("day off", ignoreCase = true) })
    }

    @Test
    fun basicModeTrustsConfiguredHoursInsteadOfDeductingWork() {
        val result = CapacityEngine.dayCapacity(
            profile = profile(mode = AvailabilityMode.BASIC.name),
            weeklyRows = listOf(row(regular = 6.0)),
            shifts = emptyList(),
            override = null,
            date = LocalDate.of(2026, 1, 5),
        )

        assertEquals(0.0, result.workHours, 0.001)
        assertEquals(0.0, result.commuteHours, 0.001)
        assertEquals(6.0, result.regularHours, 0.001)
        assertTrue(!result.cappedByRealTime)
    }

    @Test
    fun bonusTimeIsSuppressedWhenBonusIsDisabled() {
        val result = CapacityEngine.dayCapacity(
            profile = profile(mode = AvailabilityMode.BASIC.name, bonusEnabled = false),
            weeklyRows = listOf(row(regular = 3.0, bonus = 2.0)),
            shifts = emptyList(),
            override = null,
            date = LocalDate.of(2026, 1, 5),
        )

        assertEquals(3.0, result.regularHours, 0.001)
        assertEquals(0.0, result.bonusHours, 0.001)
    }

    @Test
    fun overrideWinsOverWeeklyRows() {
        val date = LocalDate.of(2026, 1, 7)
        val override = com.preppilot.app.data.db.DailyAvailabilityOverrideEntity(
            id = 1,
            profileId = 1,
            date = Dates.format(date),
            regularHours = 1.5,
            bonusHours = 0.5,
            isOff = false,
            note = "Travel day",
        )
        val result = CapacityEngine.dayCapacity(
            profile = profile(mode = AvailabilityMode.BASIC.name),
            weeklyRows = listOf(row(day = 3, regular = 6.0)),
            shifts = emptyList(),
            override = override,
            date = date,
        )

        assertEquals(1.5, result.regularHours, 0.001)
        assertEquals(0.5, result.bonusHours, 0.001)
    }

    @Test
    fun missingProfileProducesWarningInsteadOfInventingCapacity() {
        val result = CapacityEngine.dayCapacity(
            profile = null,
            weeklyRows = emptyList(),
            shifts = emptyList(),
            override = null,
            date = LocalDate.of(2026, 1, 5),
        )

        assertEquals(0.0, result.freeHours, 0.001)
        assertTrue(result.warnings.isNotEmpty())
    }

    @Test
    fun weekCapacityUsesSevenDaysAndAppliesShifts() {
        val shift = com.preppilot.app.data.db.ShiftPatternEntity(
            id = 1,
            profileId = 1,
            name = "Late shift",
            workStartMinute = 14 * 60,
            workEndMinute = 22 * 60,
            commuteMinutes = 30,
            daysMask = 0b0000100, // Wednesday
            isActive = true,
        )
        val week = CapacityEngine.weekCapacity(
            profile = profile(mode = AvailabilityMode.ADVANCED.name, workStart = null, workEnd = null),
            weeklyRows = (1..7).map { row(day = it, regular = 3.0) },
            shifts = listOf(shift),
            overrides = emptyList(),
            weekStart = LocalDate.of(2026, 1, 5),
        )

        assertEquals(7, week.days.size)
        val wednesday = week.days.first { it.date.dayOfWeek.value == 3 }
        assertEquals(8.0, wednesday.workHours, 0.001)
        assertEquals(0.5, wednesday.commuteHours, 0.001)
        val monday = week.days.first { it.date.dayOfWeek.value == 1 }
        assertEquals(0.0, monday.workHours, 0.001)
        assertNotNull(week.days.first())
    }
}
