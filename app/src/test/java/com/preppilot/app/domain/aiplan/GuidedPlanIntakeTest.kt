package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.Dates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GuidedPlanIntakeTest {

    private val today = LocalDate.of(2026, 1, 1)

    @Test
    fun blankExamNameIsRejected() {
        val intake = GuidedPlanIntake(examName = "   ", startDate = today)
        assertTrue(
            intake.validationErrors(today)
                .contains(GuidedPlanIntake.ERROR_EXAM_NAME_REQUIRED),
        )
        assertFalse(intake.isValid(today))
    }

    @Test
    fun whitespaceIsTrimmedInNormalizedIntake() {
        val intake = GuidedPlanIntake(
            examName = "  GSSSB Technical Assistant, Class-3  ",
            conductingBody = "  GSSSB  ",
            candidateBackground = "  CSE graduate  ",
            sourceLink = "  https://example.com/notification  ",
            startDate = today,
        ).normalized()
        assertEquals("GSSSB Technical Assistant, Class-3", intake.examName)
        assertEquals("GSSSB", intake.conductingBody)
        assertEquals("CSE graduate", intake.candidateBackground)
        assertEquals("https://example.com/notification", intake.sourceLink)
    }

    @Test
    fun validIntakeWithDefaultsIsAccepted() {
        val intake = GuidedPlanIntake(examName = "GSSSB Technical Assistant", startDate = today)
        assertTrue(intake.validationErrors(today).isEmpty())
        assertTrue(intake.isValid(today))
        assertEquals(60, intake.planLengthDays)
        assertEquals(StudyHours.THREE_TO_FOUR, intake.studyHours)
        assertEquals(PreparationLevel.INTERMEDIATE, intake.preparationLevel)
        assertEquals(PreferredMethod.YOUTUBE_NOTES_MCQS, intake.preferredMethod)
        assertEquals(today, intake.resolvedStartDate(today))
        assertEquals(60, intake.totalDays(today))
    }

    @Test
    fun startDateDefaultsToInjectedToday() {
        val intake = GuidedPlanIntake(examName = "Exam")
        assertEquals(today, intake.resolvedStartDate(today))
        assertEquals(60, intake.totalDays(today))
    }

    @Test
    fun knownExamDateCountsBothStartAndExamDateInclusive() {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            examDateKnown = true,
            examDate = LocalDate.of(2026, 1, 10),
            startDate = today,
        )
        assertTrue(intake.isValid(today))
        assertEquals(10, intake.totalDays(today))
    }

    @Test
    fun examDateOnStartDateGivesOneDay() {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            examDateKnown = true,
            examDate = today,
            startDate = today,
        )
        assertTrue(intake.isValid(today))
        assertEquals(1, intake.totalDays(today))
    }

    @Test
    fun examDateBeforeStartDateIsRejected() {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            examDateKnown = true,
            examDate = LocalDate.of(2025, 12, 31),
            startDate = today,
        )
        assertTrue(
            intake.validationErrors(today)
                .contains(GuidedPlanIntake.ERROR_EXAM_DATE_BEFORE_START),
        )
        assertFalse(intake.isValid(today))
    }

    @Test
    fun startDateBeforeTodayIsRejected() {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            startDate = today.minusDays(1),
        )
        assertTrue(
            intake.validationErrors(today)
                .contains(GuidedPlanIntake.ERROR_START_DATE_IN_PAST),
        )
    }

    @Test
    fun unknownExamDateUsesSelectedPlanLengthOption() {
        GuidedPlanIntake.PLAN_LENGTH_OPTIONS.forEach { days ->
            val intake = GuidedPlanIntake(
                examName = "Exam",
                examDateKnown = false,
                planLengthDays = days,
                startDate = today,
            )
            assertTrue(intake.isValid(today))
            assertEquals(days, intake.totalDays(today))
        }
    }

    @Test
    fun knownExamDateIsClampedTo365Days() {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            examDateKnown = true,
            examDate = today.plusDays(500),
            startDate = today,
        )
        assertTrue(intake.isValid(today))
        assertEquals(365, intake.totalDays(today))
        assertTrue(intake.isLongPlan(today))
    }

    @Test
    fun unknownExamDateIgnoresStoredExamDate() {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            examDateKnown = false,
            examDate = today.plusDays(10),
            planLengthDays = 45,
            startDate = today,
        )
        assertEquals(45, intake.totalDays(today))
    }

    @Test
    fun enumKeysRoundTripAndFallBackToDefaults() {
        StudyHours.entries.forEach { assertEquals(it, StudyHours.fromKey(it.key)) }
        PreparationLevel.entries.forEach { assertEquals(it, PreparationLevel.fromKey(it.key)) }
        PreferredMethod.entries.forEach { assertEquals(it, PreferredMethod.fromKey(it.key)) }
        assertEquals(StudyHours.THREE_TO_FOUR, StudyHours.fromKey("unknown"))
        assertEquals(PreparationLevel.INTERMEDIATE, PreparationLevel.fromKey(null))
        assertEquals(PreferredMethod.YOUTUBE_NOTES_MCQS, PreferredMethod.fromKey(""))
    }

    @Test
    fun datesHelperStillReturnsTodayForDefaultClock() {
        assertEquals(Dates.today(), GuidedPlanIntake(examName = "Exam").resolvedStartDate())
    }
}
