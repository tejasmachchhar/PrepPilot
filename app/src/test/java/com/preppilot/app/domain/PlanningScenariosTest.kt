package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Scenario coverage for the study planner: many small topics, few large topics,
 * low and bonus-only capacity, deadline pressure, revision settings,
 * prerequisites, minimum block sizes, focus limits, infeasibility and history.
 */
class PlanningScenariosTest {

    private val start = TestFixtures.START

    private fun capacities(days: Int, minutes: Int): Map<LocalDate, Int> =
        (0 until days).associate { start.plusDays(it.toLong()) to minutes }

    private fun buildPlan(
        topics: List<com.preppilot.app.data.db.TopicEntity>,
        capacities: Map<LocalDate, Int>,
        settings: com.preppilot.app.data.db.AppSettingsEntity = TestFixtures.settings(),
        end: LocalDate = start.plusDays(40),
        actualMinutesByTopic: Map<Long, Int> = emptyMap(),
        lockedMinutesByTopic: Map<Long, Int> = emptyMap(),
        totalLockedMinutes: Int = 0,
    ): PlanResult = PlanningEngine.buildPlan(
        PlanningEngine.Input(
            project = TestFixtures.project(end = end),
            topics = topics,
            subjects = listOf(TestFixtures.subject()),
            phases = emptyList(),
            capacities = capacities,
            settings = settings,
            fromDate = start,
            actualMinutesByTopic = actualMinutesByTopic,
            lockedMinutesByTopic = lockedMinutesByTopic,
            totalLockedMinutes = totalLockedMinutes,
        ),
    )

    @Test
    fun manySmallTopicsAreScheduledWithoutDroppingWork() {
        val topics = (1L..18L).map { id -> id to 20 }
        val allocated = PlanningEngine.allocateFocusedDays(
            topics = topics,
            capacityByDate = capacities(6, 60),
            focusLimit = 3,
            minBlockMinutes = 15,
        )

        assertEquals(360, allocated.values.sumOf { it.values.sum() })
        assertTrue(allocated.values.all { perDay -> perDay.values.all { it >= 15 } })
        val topicsPerDay = capacities(6, 60).keys.associateWith { day ->
            allocated.count { (_, perDay) -> day in perDay }
        }
        assertTrue(topicsPerDay.values.all { it <= 3 })
    }

    @Test
    fun fewLargeTopicsAreSplitIntoMeaningfulBlocks() {
        val allocated = PlanningEngine.allocateFocusedDays(
            topics = listOf(1L to 600, 2L to 600),
            capacityByDate = capacities(5, 240),
            focusLimit = 2,
            minBlockMinutes = 45,
        )

        assertEquals(1_200, allocated.values.sumOf { it.values.sum() })
        assertTrue(allocated.values.all { perDay -> perDay.values.all { it >= 45 } })
        assertEquals(1_200, allocated[1L]!!.values.sum() + allocated[2L]!!.values.sum())
    }

    @Test
    fun lowDailyCapacityStillCompletesTheWork() {
        val allocated = PlanningEngine.allocateFocusedDays(
            topics = listOf(1L to 60),
            capacityByDate = capacities(3, 20),
            focusLimit = 1,
            minBlockMinutes = 15,
        )

        assertEquals(60, allocated[1L]!!.values.sum())
        assertTrue(allocated[1L]!!.values.all { it == 20 })
    }

    @Test
    fun bonusOnlyCapacityIsUsable() {
        val settings = TestFixtures.settings(utilization = 1.0, buffer = 0.0)
        val days = (0 until 3).map { offset ->
            DayCapacity(
                date = start.plusDays(offset.toLong()),
                regularHours = 0.0,
                bonusHours = 2.0,
                freeHours = 2.0,
            )
        }

        val capacity = PlanningEngine.usableCapacity(days, settings)

        assertEquals(3, capacity.size)
        assertTrue(capacity.values.all { it == 120 })
    }

    @Test
    fun deadlinePressureFavoursTheTopicDueSooner() {
        val near = TestFixtures.topic(
            id = 1L,
            name = "Near deadline",
            estimatedHours = 10.0,
            target = start.plusDays(3),
        )
        val far = TestFixtures.topic(
            id = 2L,
            name = "Far deadline",
            estimatedHours = 10.0,
            target = start.plusDays(35),
        )

        val result = buildPlan(
            topics = listOf(near, far),
            capacities = capacities(7, 120),
            settings = TestFixtures.settings(utilization = 1.0, buffer = 0.0),
            end = start.plusDays(40),
        )

        val firstWeek = result.weeks.first()
        val nearMinutes = firstWeek.blocks.filter { it.topicId == 1L }.sumOf { it.minutes }
        val farMinutes = firstWeek.blocks.filter { it.topicId == 2L }.sumOf { it.minutes }
        assertTrue("near=$nearMinutes far=$farMinutes", nearMinutes > farMinutes)
        assertEquals(firstWeek.plannedMinutes, nearMinutes + farMinutes)
    }

    @Test
    fun revisionShareCanBeDisabledOrTakeAllNonLearningTime() {
        val revisionOnly = buildPlan(
            topics = listOf(TestFixtures.topic(estimatedHours = 4.0)),
            capacities = capacities(4, 120),
            settings = TestFixtures.settings(learningRatio = 0.0, revisionSharePct = 100.0),
        ).weeks.first()
        assertTrue(revisionOnly.revisionMinutes > 0)
        assertEquals(0, revisionOnly.practiceMinutes)
        assertEquals(0, revisionOnly.learningMinutes)

        val noRevision = buildPlan(
            topics = listOf(TestFixtures.topic(estimatedHours = 4.0)),
            capacities = capacities(4, 120),
            settings = TestFixtures.settings(revisionSharePct = 0.0),
        ).weeks.first()
        assertEquals(0, noRevision.revisionMinutes)
        assertTrue(noRevision.practiceMinutes > 0)
    }

    @Test
    fun prerequisiteIsScheduledBeforeItsDependentTopic() {
        val prerequisite = TestFixtures.topic(id = 1L, name = "Prerequisite", estimatedHours = 4.0)
        val dependent = TestFixtures.topic(id = 2L, name = "Dependent", estimatedHours = 4.0)
            .copy(prerequisiteTopicId = 1L)

        val allocated = PlanningEngine.allocateFocusedDays(
            topics = listOf(2L to 240, 1L to 240),
            capacityByDate = capacities(4, 120),
            focusLimit = 1,
            minBlockMinutes = 30,
            prerequisiteByTopic = mapOf(2L to 1L),
        )

        val prerequisiteLast = allocated[1L]!!.keys.maxOrNull()
        val dependentFirst = allocated[2L]!!.keys.minOrNull()
        assertTrue("prereq=$prerequisiteLast dependent=$dependentFirst", dependentFirst!!.isAfter(prerequisiteLast))
        assertEquals(480, allocated.values.sumOf { it.values.sum() })
    }

    @Test
    fun minimumBlockSizeAvoidsScatteredFragments() {
        val allocated = PlanningEngine.allocateFocusedDays(
            topics = listOf(1L to 130),
            capacityByDate = capacities(3, 60),
            focusLimit = 1,
            minBlockMinutes = 45,
        )

        val blocks = allocated[1L]!!.values.sorted()
        assertEquals(130, blocks.sum())
        // At most one remainder is allowed to be smaller than the minimum block.
        assertTrue(blocks.count { it < 45 } <= 1)
        assertTrue(blocks.size <= 3)
    }

    @Test
    fun focusLimitIsSoftWhenTheAlternativeIsDroppingWork() {
        val allocated = PlanningEngine.allocateFocusedDays(
            topics = listOf(1L to 60, 2L to 60),
            capacityByDate = capacities(1, 120),
            focusLimit = 1,
            minBlockMinutes = 30,
        )

        assertEquals(120, allocated.values.sumOf { it.values.sum() })
        // Both topics share the only day: the limit yields to avoiding a shortage.
        assertEquals(2, allocated.count { (_, perDay) -> perDay.isNotEmpty() })
    }

    @Test
    fun infeasibleWorkloadReportsTheExactShortfall() {
        val result = buildPlan(
            topics = listOf(TestFixtures.topic(estimatedHours = 40.0)),
            capacities = capacities(7, 60),
            end = start.plusDays(6),
        )

        assertFalse(result.feasibility.isFeasible)
        assertEquals(7.0, result.feasibility.scheduledHours, 0.01)
        assertEquals(33.0, result.feasibility.shortageHours, 0.01)
        assertEquals(100.0, result.feasibility.utilisationPct, 0.01)
        assertTrue(result.feasibility.suggestions.isNotEmpty())
    }

    @Test
    fun loggedHistoryIsNotPlannedAgainAndExtraTimeIsNotTreatedAsDebt() {
        val topic = TestFixtures.topic(estimatedHours = 10.0)
        val partial = buildPlan(
            topics = listOf(topic),
            capacities = capacities(7, 120),
            actualMinutesByTopic = mapOf(topic.id to 240),
        )
        assertEquals(360, partial.weeks.flatMap { it.blocks }.sumOf { it.minutes })
        assertEquals(0.0, partial.feasibility.shortageHours, 0.01)

        val overLogged = buildPlan(
            topics = listOf(topic),
            capacities = capacities(7, 120),
            actualMinutesByTopic = mapOf(topic.id to 900),
        )
        assertTrue(overLogged.weeks.isEmpty())
        assertEquals(0.0, overLogged.feasibility.shortageHours, 0.01)
        assertEquals(0.0, overLogged.feasibility.scheduledHours, 0.01)
    }
}
