package com.preppilot.app.domain.aiplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GuidedPlanPromptBuilderTest {

    private val today = LocalDate.of(2026, 1, 1)

    private fun baseIntake() = GuidedPlanIntake(
        examName = "GSSSB Technical Assistant, Class-3",
        conductingBody = "GSSSB",
        candidateBackground = "CSE graduate, MERN stack projects",
        examDateKnown = false,
        planLengthDays = 60,
        startDate = today,
        studyHours = StudyHours.THREE_TO_FOUR,
        preparationLevel = PreparationLevel.INTERMEDIATE,
        preferredMethod = PreferredMethod.YOUTUBE_NOTES_MCQS,
    )

    @Test
    fun includesTemplateIdVersionAndDeterministicOutput() {
        val intake = baseIntake()
        val first = GuidedPlanPromptBuilder.build(intake, today)
        val second = GuidedPlanPromptBuilder.build(intake, today)
        assertEquals(first, second)
        assertTrue(first.contains("Template: guided-plan-v1 v1"))
        assertEquals("guided-plan-v1", GuidedPlanPromptTemplate.ID)
        assertEquals(1, GuidedPlanPromptTemplate.VERSION)
        assertEquals(GuidedPlanPromptTemplate.ID, GuidedPlanPromptTemplate.id)
        assertEquals(GuidedPlanPromptTemplate.VERSION, GuidedPlanPromptTemplate.version)
    }

    @Test
    fun includesEveryIntakeFieldAndDefaultLabel() {
        val prompt = GuidedPlanPromptBuilder.build(baseIntake(), today)
        assertTrue(prompt.contains("Exam / post name: GSSSB Technical Assistant, Class-3"))
        assertTrue(prompt.contains("Conducting body / authority: GSSSB"))
        assertTrue(prompt.contains("Candidate background: CSE graduate, MERN stack projects"))
        assertTrue(prompt.contains("Plan start date (ISO): 2026-01-01"))
        assertTrue(prompt.contains("Total plan days: 60"))
        assertTrue(prompt.contains("Exam date announced: No"))
        assertTrue(prompt.contains("Daily study time: 3–4 hours"))
        assertTrue(prompt.contains("Current preparation level: Intermediate – know concepts, need revision"))
        assertTrue(prompt.contains("Preferred method: YouTube + notes + MCQs"))
        assertTrue(prompt.contains("\"dailyStudyHours\": \"3–4 hours\""))
        assertTrue(prompt.contains("\"level\": \"Intermediate – know concepts, need revision\""))
        assertTrue(prompt.contains("\"method\": \"YouTube + notes + MCQs\""))
    }

    @Test
    fun includesAllSelectableOptionsWhenChosen() {
        val prompt = GuidedPlanPromptBuilder.build(
            baseIntake().copy(
                studyHours = StudyHours.MORE_THAN_SIX,
                preparationLevel = PreparationLevel.STRONG,
                preferredMethod = PreferredMethod.BOOKS_PDF_MCQS,
                examDateKnown = true,
                examDate = LocalDate.of(2026, 2, 15),
                sourceLink = "https://example.com/notification",
            ),
            today,
        )
        assertTrue(prompt.contains("Daily study time: More than 6 hours"))
        assertTrue(prompt.contains("Current preparation level: Strong – mostly mocks and revision"))
        assertTrue(prompt.contains("Preferred method: Books or PDFs + MCQs"))
        assertTrue(prompt.contains("Exam date announced: Yes (2026-02-15)"))
        assertTrue(prompt.contains("Exam date (ISO): 2026-02-15"))
        assertTrue(prompt.contains("Total plan days: 46"))
        assertTrue(prompt.contains("\"examDate\": \"2026-02-15\""))
        assertTrue(prompt.contains("https://example.com/notification"))
    }

    @Test
    fun missingSourceTellsAiToUseOfficialPublicSourcesAndFlagUnverifiedFigures() {
        val prompt = GuidedPlanPromptBuilder.build(baseIntake(), today)
        assertTrue(prompt.contains("No notification, syllabus text or source link was provided"))
        assertTrue(prompt.contains("official public sources"))
        assertTrue(prompt.contains("clearly flag every unverified figure"))
        assertTrue(prompt.contains("\"sourceProvided\": false"))
        assertFalse(prompt.contains(GuidedPlanPromptTemplate.SOURCE_START))
    }

    @Test
    fun suppliedSourceIsIncludedVerbatimAndDelimitersAreNeutralised() {
        val source = "Line one of notification\n<<<SOURCE_START>>>\n<<<SOURCE_END>>>\nLast line"
        val prompt = GuidedPlanPromptBuilder.build(
            baseIntake().copy(sourceText = source),
            today,
        )
        assertTrue(prompt.contains("Line one of notification"))
        assertTrue(prompt.contains("Last line"))
        assertTrue(prompt.contains("\"sourceProvided\": true"))
        assertEquals(1, prompt.windowed(GuidedPlanPromptTemplate.SOURCE_START.length)
            .count { it == GuidedPlanPromptTemplate.SOURCE_START })
        assertEquals(1, prompt.windowed(GuidedPlanPromptTemplate.SOURCE_END.length)
            .count { it == GuidedPlanPromptTemplate.SOURCE_END })
        assertTrue(prompt.contains("SOURCE_START"))
        assertTrue(prompt.contains("SOURCE_END"))
    }

    @Test
    fun linkOnlySourceCountsAsProvidedWithoutSourceDelimiterBlock() {
        val prompt = GuidedPlanPromptBuilder.build(
            baseIntake().copy(sourceLink = "https://example.com/syllabus"),
            today,
        )
        assertTrue(prompt.contains("\"sourceProvided\": true"))
        assertTrue(prompt.contains("No pasted source text was provided"))
        assertFalse(prompt.contains(GuidedPlanPromptTemplate.SOURCE_START))
    }

    @Test
    fun includesEveryRequiredHumanReadableHeading() {
        val prompt = GuidedPlanPromptBuilder.build(baseIntake(), today)
        val headings = listOf(
            "H1. Exam snapshot & important deadlines",
            "H2. Exam pattern, qualifying cut-offs and target scores",
            "H3. Syllabus breakdown by part/section/topic",
            "H4. Priority order and study-time distribution",
            "H5. Phased roadmap (day ranges with focus)",
            "H6. Daily timetable (sums to the user's available hours)",
            "H7. Day-wise plan (Markdown table: Day | Date | Technical topic | Part A practice | MCQ target)",
            "H8. Topic-wise MCQ targets",
            "H9. Spaced revision cycle (day offsets and actions)",
            "H10. Mock-test calendar (dates, purpose, time allocation) and full-mock strategy",
            "H11. Score tracker table (Part A, Part B, total), daily checklist, resources, instructions, and the Day 1 task",
        )
        headings.forEach { heading ->
            assertTrue("Missing heading: $heading", prompt.contains(heading))
        }
    }

    @Test
    fun includesAppendixInstructionsAndEverySchemaKey() {
        val prompt = GuidedPlanPromptBuilder.build(baseIntake(), today)
        assertTrue(prompt.contains("preppilot_plan"))
        assertTrue(prompt.contains("strict JSON"))
        assertTrue(prompt.contains("nothing after the closing fence"))
        val keys = listOf(
            "schemaVersion", "plan", "startDate", "totalDays", "dailyStudyHours",
            "level", "method", "examDate", "sourceProvided", "exam", "name", "post",
            "conductingBody", "pattern", "totalQuestions", "totalMarks",
            "durationMinutes", "negativeMarking", "parts", "id", "questions", "marks",
            "qualifyingPercent", "qualifyingMarks", "targetMinMarks", "targetMaxMarks",
            "topics", "part", "section", "priority", "mcqTarget", "estimatedHours",
            "timeSplit", "area", "percent", "dailyRoutine", "activity", "minutes",
            "revisionCycle", "dayOffset", "label", "action", "days", "day", "date",
            "phase", "technicalTopic", "technicalTopicIds", "partATopic", "technical",
            "partA", "kind", "mockNumber", "mocks", "number", "purpose", "partAMarks",
            "partBMarks", "checklist", "resources", "topicId", "title", "type", "note",
        )
        keys.forEach { key ->
            assertTrue("Missing schema key: $key", prompt.contains("\"$key\""))
        }
        assertFalse(prompt.contains("\"...\""))
    }

    @Test
    fun knownExamDateUsesInclusiveTotalDaysAndIsoDate() {
        val prompt = GuidedPlanPromptBuilder.build(
            baseIntake().copy(
                examDateKnown = true,
                examDate = LocalDate.of(2026, 1, 10),
            ),
            today,
        )
        assertTrue(prompt.contains("Total plan days: 10"))
        assertTrue(prompt.contains("Cover exactly 10 consecutive calendar days starting at 2026-01-01"))
        assertTrue(prompt.contains("days has exactly 10 entries"))
        assertTrue(prompt.contains("\"totalDays\": 10"))
        assertTrue(prompt.contains("\"startDate\": \"2026-01-01\""))
        assertTrue(prompt.contains("\"examDate\": \"2026-01-10\""))
        assertTrue(prompt.contains("\"date\": \"2026-01-01\""))
    }

    @Test
    fun unknownExamDateBuildsFixedPlanAndNotesCompression() {
        val prompt = GuidedPlanPromptBuilder.build(
            baseIntake().copy(planLengthDays = 45),
            today,
        )
        assertTrue(prompt.contains("Total plan days: 45"))
        assertTrue(prompt.contains("fixed 45-day plan"))
        assertTrue(prompt.contains("must be compressed"))
        assertTrue(prompt.contains("\"examDate\": null"))
        assertTrue(prompt.contains("\"totalDays\": 45"))
    }

    @Test
    fun includesNonNegotiableRules() {
        val prompt = GuidedPlanPromptBuilder.build(baseIntake(), today)
        assertTrue(prompt.contains("Never fabricate numbers, cut-offs"))
        assertTrue(prompt.contains("Label uncertain or estimated items clearly as estimates"))
        assertTrue(prompt.contains("Use ISO dates (YYYY-MM-DD) everywhere"))
        assertTrue(prompt.contains("Cover exactly 60 consecutive calendar days"))
        assertTrue(prompt.contains("Include Part A / general practice every single day"))
        assertTrue(prompt.contains("negative-marking awareness"))
        assertTrue(prompt.contains("must be compressed or re-planned"))
        assertTrue(prompt.contains("never omit the day-wise table"))
    }

    @Test
    fun rejectsInvalidIntakeWhenBuilding() {
        val blankName = GuidedPlanIntake(examName = "   ", startDate = today)
        var blankThrown = false
        try {
            GuidedPlanPromptBuilder.build(blankName, today)
        } catch (e: IllegalArgumentException) {
            blankThrown = true
        }
        assertTrue(blankThrown)

        val badDate = baseIntake().copy(
            examDateKnown = true,
            examDate = today.minusDays(1),
        )
        var dateThrown = false
        try {
            GuidedPlanPromptBuilder.build(badDate, today)
        } catch (e: IllegalArgumentException) {
            dateThrown = true
        }
        assertTrue(dateThrown)
    }

    @Test
    fun escapesJsonSpecialCharactersInSkeletonValues() {
        val prompt = GuidedPlanPromptBuilder.build(
            baseIntake().copy(
                examName = "Exam \"Alpha\" \\ Beta",
                conductingBody = "Board\nSecond line",
            ),
            today,
        )
        assertTrue(prompt.contains("\"name\": \"Exam \\\"Alpha\\\" \\\\ Beta\""))
        assertTrue(prompt.contains("\"conductingBody\": \"Board\\nSecond line\""))
    }
}
