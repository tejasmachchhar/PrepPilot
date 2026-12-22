package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecoveryPolicyTest {

    @Test
    fun defaultPolicyIsEnabledWeekendAtTenPercent() {
        val policy = RecoveryPolicy.default
        assertTrue(policy.active)
        assertEquals(RecoveryWindowMode.WEEKEND, policy.mode)
        assertEquals(10.0, policy.reservePct, 0.0)
        assertEquals(0, policy.dayOfWeek)
    }

    @Test
    fun normaliseClampsPercentAndDisablesSentinelModes() {
        val tooBig = RecoveryPolicy(reservePct = 80.0).normalised()
        assertEquals(25.0, tooBig.reservePct, 0.0)
        assertTrue(tooBig.active)

        val negative = RecoveryPolicy(reservePct = -5.0).normalised()
        assertEquals(0.0, negative.reservePct, 0.0)
        assertFalse("a zero reserve is inactive", negative.active)

        val off = RecoveryPolicy(enabled = true, mode = RecoveryWindowMode.NONE).normalised()
        assertFalse(off.enabled)
        assertFalse(off.active)

        val badDay = RecoveryPolicy(mode = RecoveryWindowMode.OFF_DAY, dayOfWeek = 12).normalised()
        assertEquals(0, badDay.dayOfWeek)
    }

    @Test
    fun readsAndWritesTheAvailabilityProfile() {
        val profile = com.preppilot.app.data.db.AvailabilityProfileEntity(
            projectId = 1,
            recoveryEnabled = false,
            recoveryMode = "OFF_DAY",
            recoveryReservePct = 18.0,
            recoveryDayOfWeek = 6,
        )
        val policy = RecoveryPolicy.from(profile)
        assertEquals(RecoveryWindowMode.OFF_DAY, policy.mode)
        assertEquals(18.0, policy.reservePct, 0.0)
        assertEquals(6, policy.dayOfWeek)
        assertFalse(policy.enabled)

        val written = profile.withPolicy(policy.copy(enabled = true))
        assertTrue(written.recoveryEnabled)
        assertEquals("OFF_DAY", written.recoveryMode)
        assertEquals(18.0, written.recoveryReservePct, 0.0)
        assertEquals(6, written.recoveryDayOfWeek)
    }

    @Test
    fun nullProfileMeansDisabled() {
        assertFalse(RecoveryPolicy.from(null).active)
    }
}

class RecoveryWindowsTest {

    private val monday: LocalDate = LocalDate.of(2026, 1, 5)

    private fun week(usableByDay: Int, start: LocalDate = monday): Map<LocalDate, Int> =
        Dates.weekDays(start).associateWith { usableByDay }

    @Test
    fun defaultPolicyReservesTenPercentOnTheWeekend() {
        val weeks = RecoveryWindows.forWeeks(
            usableByDate = week(300),
            weekStartDay = 1,
            policy = RecoveryPolicy.default,
        )
        assertEquals(1, weeks.size)
        val week = weeks.single()
        // 2100 usable -> 210 reserved (10%), all inside the weekend slice.
        assertEquals(210, week.reservedMinutes)
        assertEquals(1890, week.contentMinutes)
        assertEquals(listOf(monday.plusDays(5), monday.plusDays(6)), week.windowDates)
        assertEquals(210, week.reservedMinutesByDate.values.sum())
        // 300 per day, so the weekend days are capped at 180 each.
        week.reservedMinutesByDate.forEach { (_, minutes) ->
            assertTrue("day cap respected", minutes <= 180)
        }
    }

    @Test
    fun reserveRoundsToFiveMinutesAndRespectsTheQuarterCap() {
        assertEquals(0, RecoveryWindows.reserveFor(0, RecoveryPolicy.default))
        assertEquals(0, RecoveryWindows.reserveFor(100, RecoveryPolicy.default))
        // 120 * 10% = 12 -> below one study block, so nothing is held.
        assertEquals(0, RecoveryWindows.reserveFor(120, RecoveryPolicy.default))
        // 500 * 10% = 50 -> rounds to 50.
        assertEquals(50, RecoveryWindows.reserveFor(500, RecoveryPolicy.default))
        // The hard cap is 25% even with a larger policy.
        val aggressive = RecoveryPolicy(reservePct = 25.0)
        assertEquals(50, RecoveryWindows.reserveFor(200, aggressive))
    }

    @Test
    fun offDayModePutsTheWholeWindowOnOneDay() {
        val policy = RecoveryPolicy(
            mode = RecoveryWindowMode.OFF_DAY,
            dayOfWeek = 7, // Sunday
            reservePct = 10.0,
        )
        val week = RecoveryWindows.forWeeks(week(240), 1, policy).single()
        assertEquals(listOf(monday.plusDays(6)), week.windowDates)
        // 1680 * 10% = 168, but a Sunday never takes more than 60% of 240 = 140.
        assertEquals(140, week.reservedMinutes)
    }

    @Test
    fun emptyOffDayFallsBackToBalancedWithAWarning() {
        val usable = week(240).toMutableMap()
        usable[monday.plusDays(6)] = 0
        val policy = RecoveryPolicy(mode = RecoveryWindowMode.OFF_DAY, dayOfWeek = 7)
        val week = RecoveryWindows.forWeeks(usable, 1, policy).single()
        assertTrue(week.windowDates.isNotEmpty())
        assertTrue(week.windowDates.none { it == monday.plusDays(6) })
        assertTrue(week.warnings.any { it.contains("spread") })
    }

    @Test
    fun tinyWeeksAndShortFirstWeeksKeepNoWindow() {
        val tiny = RecoveryWindows.forWeeks(week(50), 1, RecoveryPolicy.default).single()
        assertEquals(0, tiny.reservedMinutes)
        assertEquals(350, tiny.contentMinutes)

        // Below 120 usable minutes the UI is told the week is too small.
        val shortWeek = RecoveryWindows.forWeeks(week(15), 1, RecoveryPolicy.default).single()
        assertEquals(0, shortWeek.reservedMinutes)
        assertTrue(shortWeek.warnings.any { it.contains("too small") })

        val partialStart = monday.plusDays(5) // Saturday: only 2 days left
        val partial = RecoveryWindows.forWeeks(
            usableByDate = week(300),
            weekStartDay = 1,
            policy = RecoveryPolicy.default,
            projectStart = partialStart,
        ).single()
        assertEquals(0, partial.reservedMinutes)
        assertTrue(partial.warnings.any { it.contains("partial") })
    }

    @Test
    fun contentPlusReserveEqualsUsableForEveryWeek() {
        val weeks = RecoveryWindows.forWeeks(week(300), 1, RecoveryPolicy.default)
        weeks.forEach { week ->
            assertEquals(week.usableMinutes, week.contentMinutes + week.reservedMinutes)
            assertEquals(
                week.usableMinutes,
                week.contentMinutesByDate.values.sum() + week.reservedMinutesByDate.values.sum(),
            )
        }
    }

    @Test
    fun disabledPolicyReservesNothing() {
        val week = RecoveryWindows.forWeeks(week(300), 1, RecoveryPolicy.disabled).single()
        assertEquals(0, week.reservedMinutes)
        assertTrue(week.windowDates.isEmpty())
        assertEquals(2100, week.contentMinutes)
    }

    @Test
    fun distributeIsDeterministicAndCapped() {
        val days = listOf(monday, monday.plusDays(1))
        val usable = mapOf(days[0] to 600, days[1] to 60)
        val first = RecoveryWindows.distribute(120, days, usable, 0.6)
        val second = RecoveryWindows.distribute(120, days, usable, 0.6)
        assertEquals(first, second)
        assertEquals(120, first.values.sum())
        assertTrue(first.getValue(days[1]) <= 35) // 60 * 0.6 = 36 -> rounded down to 35
    }
}
