package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** The recovery window must reduce content without breaking the planner. */
class PlanningRecoveryTest {

    private fun capacities(from: LocalDate, days: Int, minutes: Int): Map<LocalDate, Int> =
        (0 until days).associate { from.plusDays(it.toLong()) to minutes }

    private fun plan(
        recovery: RecoveryPolicy,
        days: Int = 28,
        perDay: Int = 120,
        topicHours: Double = 40.0,
    ): PlanResult = PlanningEngine.buildPlan(
        PlanningEngine.Input(
            project = TestFixtures.project(end = TestFixtures.START.plusDays(days.toLong() - 1)),
            topics = listOf(TestFixtures.topic(estimatedHours = topicHours)),
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities(TestFixtures.START, days, perDay),
            settings = TestFixtures.settings(),
            fromDate = TestFixtures.START,
            recovery = recovery,
        ),
    )

    @Test
    fun disabledRecoveryKeepsTheOldBehaviour() {
        val result = plan(RecoveryPolicy.disabled)
        assertNull(result.recovery)
        assertTrue(result.warnings.none { it.contains("Recovery window") })
    }

    @Test
    fun enabledRecoveryReservesWeekendTimeAndReportsIt() {
        val result = plan(RecoveryPolicy.default)
        val recovery = result.recovery
        assertNotNull(recovery)
        assertTrue(recovery!!.enabled)
        assertEquals("WEEKEND", recovery.mode)
        assertEquals(10.0, recovery.reservePct, 0.0)
        assertTrue("weeks summarised", recovery.weeks.isNotEmpty())

        val week = recovery.weeks.first()
        assertTrue("a reserve is held", week.reservedMinutes > 0)
        val windowDay = week.windowDates.first()
        assertEquals(
            java.time.DayOfWeek.SATURDAY,
            windowDay.dayOfWeek,
        )
        assertTrue(result.warnings.any { it.contains("Recovery window reserves") })
    }

    @Test
    fun reserveReducesScheduledContentButNotBelowZero() {
        val without = plan(RecoveryPolicy.disabled)
        val with = plan(RecoveryPolicy.default)
        val withoutMinutes = without.weeks.flatMap { it.blocks }.sumOf { it.minutes }
        val withMinutes = with.weeks.flatMap { it.blocks }.sumOf { it.minutes }
        assertTrue("content shrinks", withMinutes <= withoutMinutes)
        assertTrue("content still planned", withMinutes > 0)
    }

    @Test
    fun contentAndReserveFitInsideTheWeek() {
        val result = plan(RecoveryPolicy.default, days = 14, perDay = 180, topicHours = 20.0)
        val recovery = result.recovery!!
        recovery.weeks.forEach { week ->
            val planned = result.weeks
                .firstOrNull { it.weekStart == week.weekStart }
                ?.plannedMinutes ?: 0
            assertTrue(
                "week ${week.weekStart} plans $planned but only has ${week.contentMinutes} content minutes",
                planned <= week.contentMinutes,
            )
        }
    }

    @Test
    fun offDayModeReservesTheChosenDay() {
        val policy = RecoveryPolicy.from(RecoveryWindowMode.OFF_DAY, 12.0, dayOfWeek = 7)
        val result = plan(policy)
        val week = result.recovery!!.weeks.first()
        assertTrue(week.windowDates.all { it.dayOfWeek == java.time.DayOfWeek.SUNDAY })
    }

    @Test
    fun reservePercentageIsCappedAtTwentyFive() {
        val greedy = RecoveryPolicy(reservePct = 90.0).normalised()
        assertEquals(25.0, greedy.reservePct, 0.0)
        val result = plan(greedy)
        val week = result.recovery!!.weeks.first()
        // 120 minutes x 7 = 840 usable; the cap is 25%, rounded to 5 minutes.
        assertTrue(week.reservedMinutes <= 210)
        assertTrue(week.reservedMinutes > 0)
    }

    @Test
    fun tinyDaysDoNotCreateAWindow() {
        // 20 minutes a day: below the 120-minute weekly floor.
        val result = plan(RecoveryPolicy.default, days = 7, perDay = 20, topicHours = 2.0)
        assertEquals(0, result.recovery!!.reservedMinutes)
        assertTrue(result.recovery!!.weeks.all { it.reservedMinutes == 0 })
    }
}
