package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusPromptTemplatesTest {

    private fun request() = SyllabusResearchRequest(
        examName = "Sample Exam",
        conductingBody = "Sample Board",
        examAuthority = "Sample Commission",
        examYear = "2026",
        targetPost = "Officer",
        stageName = "Prelims",
        examDate = "2026-12-01",
        officialSourceAvailable = true,
        hasNotification = true,
        notificationText = "Sample notification text",
        notificationUrl = "https://example.com/notification.pdf",
        language = "English",
        studyMaterialLinks = listOf(MaterialLink(url = "https://example.com/book", label = "Standard book", type = "TEXTBOOK")),
    )

    @Test
    fun syllabusTemplateHasStableIdentity() {
        val template = SyllabusPromptTemplates.SYLLABUS_RESEARCH
        assertEquals("syllabus-research", template.id)
        assertEquals(2, template.version)
        assertEquals(2, template.schemaVersion)
        assertEquals(SyllabusImportParser.DOCUMENT_TYPE, template.documentType)
    }

    @Test
    fun materialsTemplateHasStableIdentity() {
        val template = SyllabusPromptTemplates.LEARNING_MATERIALS
        assertEquals("learning-materials", template.id)
        assertEquals(1, template.version)
    }

    @Test
    fun forModeSelectsCorrectTemplate() {
        assertEquals(SyllabusPromptTemplates.LEARNING_MATERIALS, SyllabusPromptTemplates.forMode(ImportMode.MATERIALS_ONLY))
        assertEquals(SyllabusPromptTemplates.SYLLABUS_RESEARCH, SyllabusPromptTemplates.forMode(ImportMode.INITIAL))
        assertEquals(SyllabusPromptTemplates.SYLLABUS_RESEARCH, SyllabusPromptTemplates.forMode(ImportMode.FULL_UPDATE))
    }

    @Test
    fun promptHeaderRecordsTemplateVersion() {
        val prompt = SyllabusPromptGenerator.buildFor(ImportMode.INITIAL, request())
        assertTrue(prompt.contains("Template: syllabus-research v2"))
    }

    @Test
    fun builderFacadeDelegatesToSyllabusTemplate() {
        assertEquals(
            SyllabusPromptTemplates.SYLLABUS_RESEARCH.build(request()),
            SyllabusPromptGenerator.build(request()),
        )
    }

    @Test
    fun promptContainsEveryFormField() {
        val prompt = SyllabusPromptGenerator.build(request())
        listOf(
            "Exam: Sample Exam",
            "Conducting body: Sample Board",
            "Exam authority: Sample Commission",
            "Target post: Officer",
            "Exam stage: Prelims",
            "Target exam date: 2026-12-01",
            "Official source available: true",
            "Official notification available: true",
            "https://example.com/notification.pdf",
            "Standard book",
            "Sample notification text",
        ).forEach { expected ->
            assertTrue("missing: $expected", prompt.contains(expected))
        }
    }

    @Test
    fun promptRequestsOneFencedJsonBlock() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("Return exactly one fenced code block labelled json."))
        assertTrue(prompt.contains("```json"))
        assertFalse(prompt.contains("Do not wrap it in Markdown fences"))
    }

    @Test
    fun promptDescribesSchemaV2Resources() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("schemaVersion 2"))
        assertTrue(prompt.contains("resourceId, title, resourceType"))
        assertTrue(prompt.contains("Playlist item fields"))
        assertTrue(prompt.contains("unresolvedReferences"))
    }

    @Test
    fun materialsPromptForbidsNewTopicsAndRequiresEmptyStages() {
        val prompt = SyllabusPromptGenerator.buildFor(ImportMode.MATERIALS_ONLY, request())
        assertTrue(prompt.contains("Template: learning-materials v1"))
        assertTrue(prompt.contains("\"stages\": []"))
        assertTrue(prompt.contains("Do NOT re-invent or change the syllabus"))
        assertTrue(prompt.contains("Do not create new topics"))
        assertTrue(prompt.contains("```json"))
    }

    @Test
    fun materialsPromptIncludesExistingOutlineKeys() {
        val outline = ExistingSyllabusOutline(
            stages = listOf(
                ExistingStageOutline(
                    stageKey = "stage-1",
                    stageName = "Prelims",
                    sections = listOf(
                        ExistingSectionOutline(
                            sectionKey = "subject-1",
                            sectionName = "Maths",
                            topics = listOf(
                                ExistingTopicOutline(
                                    topicKey = "topic-1",
                                    topicName = "Percentage",
                                    subtopics = listOf(ExistingSubtopicOutline("sub-1", "Basics")),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val prompt = SyllabusPromptGenerator.buildFor(
            ImportMode.MATERIALS_ONLY,
            request().copy(existingSyllabus = outline),
        )
        assertTrue(prompt.contains("Stage key=stage-1"))
        assertTrue(prompt.contains("Section key=subject-1"))
        assertTrue(prompt.contains("Topic key=topic-1 name=Percentage"))
        assertTrue(prompt.contains("Subtopic key=sub-1 name=Basics"))
    }

    @Test
    fun materialsPromptCapsOutlineAndNotesRemainder() {
        val topics = (1..350).map { ExistingTopicOutline("topic-$it", "Topic $it") }
        val outline = ExistingSyllabusOutline(
            stages = listOf(
                ExistingStageOutline(
                    "stage-1",
                    "Prelims",
                    listOf(ExistingSectionOutline("subject-1", "Maths", topics)),
                ),
            ),
        )
        val prompt = SyllabusPromptGenerator.buildFor(
            ImportMode.MATERIALS_ONLY,
            request().copy(existingSyllabus = outline),
        )
        assertTrue(prompt.contains("Topic key=topic-300"))
        assertFalse(prompt.contains("Topic key=topic-301"))
        assertTrue(prompt.contains("+50 more topics omitted"))
    }

    @Test
    fun materialsPromptHandlesMissingOutline() {
        val prompt = SyllabusPromptGenerator.buildFor(ImportMode.MATERIALS_ONLY, request())
        assertTrue(prompt.contains("No existing outline was supplied"))
    }

    @Test
    fun skeletonOmitsFencesAndUsesSchemaTwo() {
        val prompt = SyllabusPromptGenerator.build(request())
        assertTrue(prompt.contains("\"schemaVersion\": 2,"))
        assertTrue(prompt.contains("\"resources\": [],"))
        val skeleton = prompt.substringAfter("G. MINIMAL SKELETON")
            .substringBefore("Return one JSON object inside")
        assertFalse(skeleton.contains("```"))
    }

    @Test
    fun rejectsBlankExamName() {
        var thrown = false
        try {
            SyllabusPromptGenerator.buildFor(ImportMode.INITIAL, SyllabusResearchRequest(examName = "   "))
        } catch (e: IllegalArgumentException) {
            thrown = true
        }
        assertTrue(thrown)
    }
}
