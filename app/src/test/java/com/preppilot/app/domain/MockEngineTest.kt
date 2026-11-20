package com.preppilot.app.domain

import com.preppilot.app.data.db.ErrorLogEntity
import com.preppilot.app.data.db.MockSectionScoreEntity
import com.preppilot.app.data.db.MockTestEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.abs

class MockEngineTest {

    private fun mock(
        correct: Int = 80,
        incorrect: Int = 20,
        unattempted: Int = 0,
        total: Int = 100,
        marksPerCorrect: Double = 2.0,
        negative: Double = 0.5,
        maxMarks: Double = 200.0,
        date: LocalDate = LocalDate.of(2026, 1, 5),
    ) = MockTestEntity(
        id = 1,
        projectId = TestFixtures.PROJECT_ID,
        name = "Full mock",
        date = Dates.format(date),
        totalQuestions = total,
        correct = correct,
        incorrect = incorrect,
        unattempted = unattempted,
        maxMarks = maxMarks,
        marksPerCorrect = marksPerCorrect,
        negativeMarking = negative,
    )

    @Test
    fun scoresWithNegativeMarking() {
        val score = MockEngine.score(mock())

        assertEquals(150.0, score.netScore, 0.001)
        assertEquals(75.0, score.scorePct, 0.001)
        assertEquals(80.0, score.accuracyPct, 0.001)
        assertEquals(100, score.attempted)
    }

    @Test
    fun validationAcceptsConsistentMock() {
        assertTrue(MockEngine.validate(mock()).isEmpty())
    }

    @Test
    fun validationRejectsInconsistentQuestionCounts() {
        val issues = MockEngine.validate(mock(correct = 70, incorrect = 20, unattempted = 5, total = 100))
        assertTrue(issues.any { it.contains("must equal total") })
    }

    @Test
    fun validationRejectsImpossibleNetScore() {
        val issues = MockEngine.validate(mock(correct = 120, incorrect = 0, total = 120, maxMarks = 100.0))
        assertTrue(issues.any { it.contains("exceeds maximum") })
    }

    @Test
    fun validationChecksSectionTotalsAndMaximums() {
        val sections = listOf(
            MockSectionScoreEntity(id = 1, mockId = 1, sectionName = "A", correct = 40, incorrect = 10, maxMarks = 100.0),
            MockSectionScoreEntity(id = 2, mockId = 1, sectionName = "B", correct = 30, incorrect = 10, maxMarks = 90.0),
        )
        val issues = MockEngine.validate(mock(), sections)
        assertTrue(issues.any { it.contains("Section totals") })
        assertTrue(issues.any { it.contains("Section maximum") })
    }

    @Test
    fun trendsAreSortedByDate() {
        val mocks = listOf(
            mock(correct = 60, incorrect = 40, date = LocalDate.of(2026, 2, 1)),
            mock(correct = 80, incorrect = 20, date = LocalDate.of(2026, 1, 1)),
        )

        val trend = MockEngine.trend(mocks)
        assertEquals(LocalDate.of(2026, 1, 1), trend.first().first)
        assertTrue(trend.first().second > trend.last().second)
    }

    @Test
    fun repeatedErrorsRespectThresholdAndSkipUntaggedEntries() {
        val errors = listOf(
            ErrorLogEntity(id = 1, projectId = 1, topicId = 100, date = "2026-01-01"),
            ErrorLogEntity(id = 2, projectId = 1, topicId = 100, date = "2026-01-02"),
            ErrorLogEntity(id = 3, projectId = 1, topicId = 200, date = "2026-01-03"),
            ErrorLogEntity(id = 4, projectId = 1, topicId = null, date = "2026-01-04"),
        )

        val repeated = MockEngine.repeatedErrorTopics(errors, threshold = 2)
        assertEquals(mapOf(100L to 2), repeated)
        assertEquals(2, MockEngine.unresolvedErrorsByTopic(errors).size)
    }

    @Test
    fun averageAccuracyUsesAttemptedQuestionsOnly() {
        val mocks = listOf(
            mock(correct = 8, incorrect = 2, total = 10),
            mock(correct = 5, incorrect = 5, total = 10),
        )
        assertEquals(65.0, MockEngine.averageAccuracy(mocks)!!, 0.001)
        assertNull(MockEngine.averageAccuracy(emptyList()))
        assertTrue(abs(MockEngine.averageAccuracy(mocks)!! - 65.0) < 0.001)
    }
}
