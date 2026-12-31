package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.MockEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedMockScoringTest {

    private fun pattern(
        neg: Double? = 0.25,
        parts: List<GuidedPlanPart> = listOf(
            GuidedPlanPart(id = "a", name = "Part A", questions = 30, marks = 90.0),
            GuidedPlanPart(id = "b", name = "Part B", questions = 60, marks = 120.0),
        ),
        totalQuestions: Int? = 90,
        totalMarks: Double? = 210.0,
    ) = GuidedPlanPattern(
        totalQuestions = totalQuestions,
        totalMarks = totalMarks,
        durationMinutes = 120,
        negativeMarking = neg,
        parts = parts,
    )

    @Test
    fun countsModeScoresTwoPartsWithNegativeMarking() {
        val result = GuidedMockScoring.evaluateCounts(
            pattern(),
            partACorrect = 20,
            partAIncorrect = 4,
            partBCorrect = 40,
            partBIncorrect = 10,
        )
        assertEquals(GuidedMockScoringMode.COUNTS, result.mode)
        assertTrue(result.usableCounts)
        assertTrue(result.errors.isEmpty())
        assertEquals(90, result.totalQuestions)
        assertEquals(30, result.partA!!.questions)
        // Part A: 20 * 3 - 4 * 0.25 = 59
        assertEquals(59.0, result.partAMarks!!, 0.0001)
        assertEquals(6, result.partA!!.unattempted)
        // Part B: 40 * 2 - 10 * 0.25 = 77.5
        assertEquals(77.5, result.partBMarks!!, 0.0001)
        assertEquals(10, result.partB!!.unattempted)
        assertEquals(136.5, result.totalMarks!!, 0.0001)
        assertEquals(210.0, result.maxMarks!!, 0.0001)
        assertEquals(60, result.correct)
        assertEquals(14, result.incorrect)
        assertEquals(16, result.unattempted)
        assertEquals(210.0 / 90.0, result.marksPerCorrect, 0.000001)
        assertEquals(0.25, result.negativeMarking, 0.000001)
    }

    @Test
    fun fractionalMarksPerQuestionRoundToTwoDecimalsForStorage() {
        val p = pattern(
            neg = 0.33,
            parts = listOf(
                GuidedPlanPart(id = "a", name = "Part A", questions = 3, marks = 10.0),
                GuidedPlanPart(id = "b", name = "Part B", questions = 7, marks = 20.0),
            ),
            totalQuestions = 10,
            totalMarks = 30.0,
        )
        val result = GuidedMockScoring.evaluateCounts(p, 1, 1, 2, 1)
        assertTrue(result.errors.isEmpty())
        // 10/3 - 0.33 = 3.00333... => 3.00
        assertEquals(3.0, result.partAMarks!!, 0.0001)
        // 2*(20/7) - 0.33 = 5.3842857 => 5.38
        assertEquals(5.38, result.partBMarks!!, 0.0001)
        assertEquals(8.38, result.totalMarks!!, 0.0001)
    }

    @Test
    fun negativeMarkingMagnitudeUsesAbsoluteValue() {
        val result = GuidedMockScoring.evaluateCounts(pattern(neg = -0.25), 20, 4, 40, 10)
        assertTrue(result.errors.isEmpty())
        assertEquals(59.0, result.partAMarks!!, 0.0001)
    }

    @Test
    fun invalidCountsAreRejected() {
        val negative = GuidedMockScoring.evaluateCounts(pattern(), -1, 0, 0, 0)
        assertFalse(negative.isValid)
        assertTrue(negative.errors.any { it.field == "partA.correct" })

        val tooMany = GuidedMockScoring.evaluateCounts(pattern(), 20, 11, 0, 0)
        assertFalse(tooMany.isValid)
        assertTrue(tooMany.errors.any { it.field == "partA.total" })
        assertNull(tooMany.partAMarks)
    }

    @Test
    fun boundariesAllUnattemptedAndAllCorrect() {
        val blank = GuidedMockScoring.evaluateCounts(pattern(), 0, 0, 0, 0)
        assertTrue(blank.isValid)
        assertEquals(0.0, blank.partAMarks!!, 0.0001)
        assertEquals(90, blank.unattempted)

        val allCorrect = GuidedMockScoring.evaluateCounts(pattern(), 30, 0, 60, 0)
        assertTrue(allCorrect.isValid)
        assertEquals(90.0, allCorrect.partAMarks!!, 0.0001)
        assertEquals(120.0, allCorrect.partBMarks!!, 0.0001)
        assertEquals(210.0, allCorrect.totalMarks!!, 0.0001)
        assertEquals(0, allCorrect.unattempted)
    }

    @Test
    fun resultPassesSharedMockEngineValidation() {
        val result = GuidedMockScoring.evaluateCounts(pattern(), 20, 4, 40, 10)
        val mock = GuidedMockScoring.toMockEntity(
            result = result,
            projectId = 1,
            phaseId = 2,
            importedKey = "gp:mock:1",
            name = "Guided Mock 1",
            date = "2026-01-10",
            durationMinutes = 120,
            notes = "note",
            createdAt = 10,
        )
        val sections = GuidedMockScoring.toSectionEntities(result, mockId = 1)
        assertTrue(MockEngine.validate(mock, sections).isEmpty())
        assertEquals(90, mock.totalQuestions)
        assertEquals(60, mock.correct)
        assertEquals(14, mock.incorrect)
        assertEquals(16, mock.unattempted)
        assertEquals(210.0, mock.maxMarks, 0.0001)
        assertEquals(0.25, mock.negativeMarking, 0.0001)
        assertEquals("Full mock", mock.testType)
        assertEquals(2, sections.size)
        assertEquals("Part A", sections[0].sectionName)
        assertEquals("Part B", sections[1].sectionName)
        assertEquals(30, sections[0].correct + sections[0].incorrect + sections[0].unattempted)
    }

    @Test
    fun missingNegativeMarkingFallsBackToManual() {
        val availability = GuidedMockScoring.availability(pattern(neg = null))
        assertFalse(availability.usable)
        assertTrue(availability.reason!!.contains("Negative marking"))

        val result = GuidedMockScoring.evaluateCounts(pattern(neg = null), 1, 0, 0, 0)
        assertEquals(GuidedMockScoringMode.MANUAL, result.mode)
        assertFalse(result.usableCounts)
    }

    @Test
    fun missingPartsOrQuestionCountsFallsBackToManual() {
        assertFalse(GuidedMockScoring.availability(pattern(parts = listOf(
            GuidedPlanPart(id = "a", name = "Part A", questions = 10, marks = 20.0),
        ))).usable)
        assertFalse(GuidedMockScoring.availability(pattern(parts = listOf(
            GuidedPlanPart(id = "a", name = "Part A", questions = 0, marks = 20.0),
            GuidedPlanPart(id = "b", name = "Part B", questions = 10, marks = 20.0),
        ))).usable)
        assertFalse(GuidedMockScoring.availability(pattern(parts = listOf(
            GuidedPlanPart(id = "a", name = "Part A", questions = 10, marks = 0.0),
            GuidedPlanPart(id = "b", name = "Part B", questions = 10, marks = 20.0),
        ))).usable)
    }

    @Test
    fun partsAreIdentifiedByNameOrPosition() {
        val byName = GuidedMockScoring.identifyParts(listOf(
            GuidedPlanPart(id = "x", name = "Part B"),
            GuidedPlanPart(id = "y", name = "Part A"),
        ))
        assertNotNull(byName)
        assertEquals("y", byName!!.first.id)
        assertEquals("x", byName.second.id)

        val byPosition = GuidedMockScoring.identifyParts(listOf(
            GuidedPlanPart(id = "first", name = "General"),
            GuidedPlanPart(id = "second", name = "Technical"),
        ))
        assertEquals("first", byPosition!!.first.id)
        assertEquals("second", byPosition.second.id)
    }

    @Test
    fun manualValidationAcceptsTwoDecimalsAndComputesTotal() {
        val ok = GuidedMockScoring.evaluateManual(pattern(neg = null), 45.25, 78.5)
        assertTrue(ok.isValid)
        assertEquals(45.25, ok.partAMarks!!, 0.0001)
        assertEquals(78.5, ok.partBMarks!!, 0.0001)
        assertEquals(123.75, ok.totalMarks!!, 0.0001)
        assertEquals(210.0, ok.totalMaxMarks!!, 0.0001)
    }

    @Test
    fun manualValidationRejectsNegativeMissingAndTooManyDecimals() {
        val missing = GuidedMockScoring.evaluateManual(pattern(neg = null), null, 10.0)
        assertFalse(missing.isValid)
        assertTrue(missing.errors.any { it.field == "partAMarks" })

        val negative = GuidedMockScoring.evaluateManual(pattern(neg = null), -1.0, 10.0)
        assertFalse(negative.isValid)
        assertTrue(negative.errors.any { it.message.contains("negative") })

        val decimals = GuidedMockScoring.evaluateManual(pattern(neg = null), 1.234, 10.0)
        assertFalse(decimals.isValid)
        assertTrue(decimals.errors.any { it.message.contains("2 decimal") })
    }
}
