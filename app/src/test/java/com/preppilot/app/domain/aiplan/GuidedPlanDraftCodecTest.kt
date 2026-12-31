package com.preppilot.app.domain.aiplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class GuidedPlanDraftCodecTest {

    @Test
    fun roundTripsEveryFieldIncludingPromptAndToggles() {
        val intake = GuidedPlanIntake(
            examName = "GSSSB Technical Assistant, Class-3",
            conductingBody = "GSSSB",
            candidateBackground = "CSE graduate, MERN stack projects",
            examDateKnown = true,
            examDate = LocalDate.of(2026, 3, 15),
            planLengthDays = 45,
            startDate = LocalDate.of(2026, 1, 2),
            studyHours = StudyHours.FIVE_TO_SIX,
            preparationLevel = PreparationLevel.STRONG,
            preferredMethod = PreferredMethod.COMBINATION,
            sourceText = "Line 1\n<<<SOURCE_START>>>\nLine 3",
            sourceLink = "https://example.com/notification",
        )
        val draft = GuidedPlanDraft(
            intake = intake,
            showingPrompt = true,
            prompt = "Full prompt text\nwith lines",
            promptTemplateId = GuidedPlanPromptTemplate.ID,
            promptTemplateVersion = GuidedPlanPromptTemplate.VERSION,
        )
        val decoded = GuidedPlanDraftCodec.decode(GuidedPlanDraftCodec.encode(draft))
        assertEquals(draft, decoded)
    }

    @Test
    fun roundTripsDefaultsAndUnknownExamDate() {
        val draft = GuidedPlanDraft(
            intake = GuidedPlanIntake(
                examName = "Exam",
                startDate = LocalDate.of(2026, 1, 1),
            ),
        )
        val decoded = GuidedPlanDraftCodec.decode(GuidedPlanDraftCodec.encode(draft))
        assertEquals(draft, decoded)
        assertNull(decoded?.intake?.examDate)
        assertNull(decoded?.prompt)
        assertNull(decoded?.promptTemplateId)
        assertNull(decoded?.promptTemplateVersion)
    }

    @Test
    fun invalidOrBlankInputDecodesToNull() {
        assertNull(GuidedPlanDraftCodec.decode(null))
        assertNull(GuidedPlanDraftCodec.decode(""))
        assertNull(GuidedPlanDraftCodec.decode("not json"))
        assertNull(GuidedPlanDraftCodec.decode("{\"formatVersion\":99}"))
    }
}

class GuidedPlanDraftCodecPhase2Test {

    @Test
    fun roundTripsPastedReplyReviewAndParseState() {
        val document = GuidedPlanDocument(
            plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 1),
            exam = GuidedPlanExam(name = "Exam"),
            days = listOf(
                GuidedPlanDay(day = 1, technicalTopic = "Maths", partATopic = "English"),
            ),
        )
        val draft = GuidedPlanDraft(
            intake = GuidedPlanIntake(examName = "Exam", startDate = LocalDate.of(2026, 1, 1)),
            step = GuidedPlanStep.REVIEW,
            pastedReply = "full reply",
            reviewDocument = document,
            parseWarnings = listOf("warning"),
            parseErrors = listOf("error"),
            sourceFormat = "MARKDOWN_TABLE",
        )
        val decoded = GuidedPlanDraftCodec.decode(GuidedPlanDraftCodec.encode(draft))
        assertEquals(draft, decoded)
    }

    @Test
    fun phaseOneJsonWithoutNewFieldsDecodesWithDefaults() {
        val legacy = """
            {
              "formatVersion": 1,
              "intake": {
                "examName": "Exam",
                "conductingBody": "",
                "candidateBackground": "",
                "examDateKnown": false,
                "examDate": null,
                "planLengthDays": 60,
                "startDate": "2026-01-01",
                "studyHours": "3-4",
                "preparationLevel": "intermediate",
                "preferredMethod": "youtube_notes_mcqs",
                "sourceText": "",
                "sourceLink": ""
              },
              "showingPrompt": false,
              "prompt": null,
              "promptTemplateId": null,
              "promptTemplateVersion": null
            }
        """.trimIndent()
        val decoded = GuidedPlanDraftCodec.decode(legacy)
        assertEquals("Exam", decoded?.intake?.examName)
        assertEquals(GuidedPlanStep.FORM, decoded?.step)
        assertEquals("", decoded?.pastedReply)
        assertNull(decoded?.reviewDocument)
        assertEquals(emptyList<String>(), decoded?.parseWarnings)
        assertNull(decoded?.sourceFormat)
    }
}
