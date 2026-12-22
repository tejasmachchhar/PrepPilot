package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusPromptGeneratorTest {

    private fun request() = SyllabusResearchRequest(
        examName = "Sample Exam",
        conductingBody = "Sample Board",
        examYear = "2026",
        targetPost = "Officer",
        stageName = "Prelims",
        examDate = "2026-12-01",
        officialSourceAvailable = true,
        hasNotification = true,
        notificationText = "Sample notification text",
        language = "English",
        wellKnownExam = true,
        additionalContext = "Focus on official syllabus",
    )

    @Test
    fun includesExamContext() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("Exam: Sample Exam"))
        assertTrue(prompt.contains("Conducting body: Sample Board"))
        assertTrue(prompt.contains("Target post: Officer"))
        assertTrue(prompt.contains("Exam stage: Prelims"))
    }

    @Test
    fun includesResearchInstructions() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("Prioritise the official notification"))
        assertTrue(prompt.contains("Do not hallucinate numerical weightage"))
        assertTrue(prompt.contains("Identify discrepancies between sources"))
    }

    @Test
    fun includesJsonSchemaAndSkeleton() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("schemaVersion 2"))
        val skeleton = prompt.substringAfter("G. MINIMAL SKELETON")
            .substringBefore("Return one JSON object inside")
        assertTrue(!skeleton.contains("```"))
        assertTrue(prompt.contains("\"documentType\": \"preppilot-syllabus-import\""))
        assertTrue(prompt.contains("\"examName\": \"Sample Exam\""))
    }

    @Test
    fun includesNullAndEmptyArrayRules() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("null for unknown numerical values"))
        assertTrue(prompt.contains("empty arrays for unavailable lists"))
    }

    @Test
    fun includesUserProvidedNotificationText() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("Sample notification text"))
    }

    @Test
    fun escapesJsonSpecialCharactersInSkeletonValues() {
        val prompt = SyllabusPromptGenerator.build(
            SyllabusResearchRequest(
                examName = "Exam \"Alpha\" \\ Beta",
                conductingBody = "Board\nSecond line",
                language = "English",
            ),
        )
        assertTrue(prompt.contains("\"examName\": \"Exam \\\"Alpha\\\" \\\\ Beta\""))
        assertTrue(prompt.contains("\"conductingBody\": \"Board\\nSecond line\""))
    }

    @Test
    fun rejectsBlankExamName() {
        var thrown = false
        try {
            SyllabusPromptGenerator.build(SyllabusResearchRequest(examName = "   "))
        } catch (e: IllegalArgumentException) {
            thrown = true
        }
        assertTrue(thrown)
    }
}
