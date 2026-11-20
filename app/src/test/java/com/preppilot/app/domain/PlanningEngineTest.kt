package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs

class PlanningEngineTest {

    private fun capacities(from: LocalDate, days: Int, minutes: Int): Map<LocalDate, Int> =
        (0 until days).associate { from.plusDays(it.toLong()) to minutes }

    @Test
    fun buildsBlocksThatMatchCapacityAndTopicEstimate() {
        val topic = TestFixtures.topic(estimatedHours = 10.0)
        val input = PlanningEngine.Input(
            project = TestFixtures.project(),
            topics = listOf(topic),
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities(TestFixtures.START, 12, 120),
            settings = TestFixtures.settings(),
            fromDate = TestFixtures.START,
        )

        val result = PlanningEngine.buildPlan(input)

        assertTrue(result.weeks.isNotEmpty())
        val blocks = result.weeks.flatMap { it.blocks }
        assertTrue(blocks.isNotEmpty())
        // 10 hours fits inside the two weeks, so every estimated minute is planned once.
        assertEquals(600, blocks.sumOf { it.minutes })
        assertTrue(blocks.all { Dates.parse(it.date)!! in TestFixtures.START..TestFixtures.START.plusDays(13) })
        assertTrue(blocks.all { it.minutes > 0 })
        assertTrue(result.feasibility.isFeasible)
        assertEquals(0.0, result.feasibility.shortageHours, 0.01)
    }

    @Test
    fun splitsEverySliceIntoLearningPracticeAndRevision() {
        val input = PlanningEngine.Input(
            project = TestFixtures.project(),
            topics = listOf(TestFixtures.topic(estimatedHours = 5.0)),
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities(TestFixtures.START, 7, 90),
            settings = TestFixtures.settings(learningRatio = 0.6, revisionSharePct = 25.0),
            fromDate = TestFixtures.START,
        )

        val result = PlanningEngine.buildPlan(input)
        val week = result.weeks.first()
        assertEquals(week.plannedMinutes, week.learningMinutes + week.practiceMinutes + week.revisionMinutes)
        val learning = week.blocks.filter { it.kind == PlanKind.LEARNING }.sumOf { it.minutes }
        assertEquals(week.learningMinutes, learning)
        assertTrue(week.learningMinutes > week.practiceMinutes)
        assertTrue(week.revisionMinutes > 0)

        val expectedLearning = (week.plannedMinutes * 0.6).toInt()
        assertTrue(abs(week.learningMinutes - expectedLearning) <= 5)
    }

    @Test
    fun loggedAndLockedMinutesReduceTheReportedShortage() {
        val input = PlanningEngine.Input(
            project = TestFixtures.project(),
            topics = listOf(TestFixtures.topic(estimatedHours = 10.0)),
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities(TestFixtures.START, 7, 60),
            settings = TestFixtures.settings(),
            fromDate = TestFixtures.START,
            actualMinutesByTopic = mapOf(100L to 480),
            lockedMinutesByTopic = mapOf(100L to 60),
            totalLockedMinutes = 60,
        )

        val result = PlanningEngine.buildPlan(input)

        // 8h logged + 1h locked + the remaining 1h fit into the week.
        assertTrue(result.feasibility.isFeasible)
        assertEquals(0.0, result.feasibility.shortageHours, 0.01)
        assertEquals(2.0, result.feasibility.scheduledHours, 0.01)
    }

    @Test
    fun reportsShortageWhenWorkloadExceedsCapacity() {
        val input = PlanningEngine.Input(
            project = TestFixtures.project(end = LocalDate.of(2026, 1, 11)),
            topics = listOf(TestFixtures.topic(estimatedHours = 40.0)),
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities(TestFixtures.START, 7, 60),
            settings = TestFixtures.settings(),
            fromDate = TestFixtures.START,
        )

        val result = PlanningEngine.buildPlan(input)

        assertFalse(result.feasibility.isFeasible)
        assertTrue(result.feasibility.shortageHours > 0)
        assertTrue(result.feasibility.suggestions.isNotEmpty())
        assertTrue(result.warnings.any { it.contains("capacity", ignoreCase = true) })
    }

    @Test
    fun ignoresCapacityOutsideProjectDatesAndPastDates() {
        val beyondEnd = LocalDate.of(2026, 1, 19)
        val capacities = capacities(TestFixtures.START, 15, 120) + (beyondEnd to 600)
        val input = PlanningEngine.Input(
            project = TestFixtures.project(),
            topics = listOf(TestFixtures.topic(estimatedHours = 50.0)),
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities,
            settings = TestFixtures.settings(),
            fromDate = TestFixtures.TODAY,
        )

        val result = PlanningEngine.buildPlan(input)
        val blocks = result.weeks.flatMap { it.blocks }
        assertTrue(blocks.all { Dates.parse(it.date)!! >= TestFixtures.TODAY })
        assertTrue(blocks.all { Dates.parse(it.date)!! <= LocalDate.of(2026, 1, 18) })
        assertTrue(blocks.none { it.date == Dates.format(beyondEnd) })
    }

    @Test
    fun weightedAllocateNeverExceedsRemainingWork() {
        val remaining = mutableMapOf(1L to 100, 2L to 1_000)
        val weights = mapOf(1L to 1.0, 2L to 1.0)

        val allocated = PlanningEngine.weightedAllocate(500, remaining, weights)

        assertEquals(100, allocated[1L])
        assertEquals(400, allocated[2L])
        assertEquals(0, remaining[1L])
        assertEquals(600, remaining[2L])
        assertEquals(500, allocated.values.sum())
    }

    @Test
    fun distributeAcrossDaysRespectsDailyCapacity() {
        val dates = (0..4).map { TestFixtures.START.plusDays(it.toLong()) }
        val capacity = dates.associateWith { 60 }

        val distributed = PlanningEngine.distributeAcrossDays(240, capacity)

        assertEquals(240, distributed.values.sum())
        assertTrue(distributed.keys.all { it in dates })
        assertTrue(distributed.values.all { it in 1..60 })
    }

    @Test
    fun distributeAcrossDaysReturnsNothingForZeroCapacity() {
        val distributed = PlanningEngine.distributeAcrossDays(
            120,
            TestFixtures.START.let { mapOf(it to 0) },
        )
        assertTrue(distributed.isEmpty())
    }
}
