package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkloadEstimatorTest {

    @Test
    fun usesQuestionCountWhenAvailable() {
        val hours = WorkloadEstimator.estimate(
            WorkloadEstimator.Input(targetQuestionCount = 60),
            WorkloadEstimator.Config(minutesPerQuestion = 2.0),
        )
        assertEquals(2.0, hours, 0.001)
    }

    @Test
    fun usesWeightageWhenQuestionCountMissing() {
        val hours = WorkloadEstimator.estimate(
            WorkloadEstimator.Input(weightagePercent = 20.0),
            WorkloadEstimator.Config(baseWorkloadHours = 10.0),
        )
        assertEquals(2.0, hours, 0.001)
    }

    @Test
    fun usesDifficultyDefaultWhenNoData() {
        assertEquals(4.0, WorkloadEstimator.estimate(WorkloadEstimator.Input(difficulty = "easy")), 0.001)
        assertEquals(6.0, WorkloadEstimator.estimate(WorkloadEstimator.Input(difficulty = "medium")), 0.001)
        assertEquals(8.0, WorkloadEstimator.estimate(WorkloadEstimator.Input(difficulty = "hard")), 0.001)
    }

    @Test
    fun appliesPrerequisiteAndPaceFactors() {
        val hours = WorkloadEstimator.estimate(
            WorkloadEstimator.Input(difficulty = "medium", prerequisiteCount = 2),
            WorkloadEstimator.Config(prerequisiteFactor = 0.1, paceMultiplier = 1.5),
        )
        assertEquals(10.75, hours, 0.001)
    }

    @Test
    fun clampsAndRoundsToQuarterHours() {
        val hours = WorkloadEstimator.estimate(
            WorkloadEstimator.Input(targetQuestionCount = 10000),
            WorkloadEstimator.Config(maxTopicHours = 12.0),
        )
        assertEquals(12.0, hours, 0.001)

        val small = WorkloadEstimator.estimate(
            WorkloadEstimator.Input(targetQuestionCount = 1),
            WorkloadEstimator.Config(minutesPerQuestion = 1.0, minTopicHours = 0.5),
        )
        assertEquals(0.5, small, 0.001)
    }

    @Test
    fun distributesSubtopics() {
        val parts = WorkloadEstimator.distributeSubtopics(6.0, 3)
        assertEquals(3, parts.size)
        assertTrue(parts.all { it == 2.0 })
    }
}
