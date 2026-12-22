package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.ProjectSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportFormDraftTest {

    @Test
    fun examNameIsRequired() {
        assertFalse(ImportFormDraft().isValid())
        assertTrue(ImportFormDraft(examName = "UPSC CSE").isValid())
    }

    @Test
    fun nonHttpNotificationReferenceIsAWarningNotAnError() {
        val draft = ImportFormDraft(examName = "Exam", notificationUrl = "notification.pdf")
        assertTrue(draft.isValid())
        assertTrue(draft.warnings().any { it.contains("notification reference") })
    }

    @Test
    fun materialLimitsAreEnforced() {
        val tooMany = ImportFormDraft(
            examName = "Exam",
            materialLinks = (1..51).map { MaterialLink("https://example.com/$it") },
        )
        assertTrue(tooMany.errors().any { it.contains("At most") })

        val tooLong = ImportFormDraft(
            examName = "Exam",
            materialLinks = listOf(MaterialLink("https://example.com/" + "a".repeat(600))),
        )
        assertTrue(tooLong.errors().any { it.contains("longer than") })

        val tooManyInstructions = ImportFormDraft(
            examName = "Exam",
            additionalInstructions = "a".repeat(ImportFormDraft.MAX_INSTRUCTIONS + 1),
        )
        assertTrue(tooManyInstructions.errors().any { it.contains("Additional instructions") })
    }

    @Test
    fun pastedLinksBecomeChipsWithLabelsAndKinds() {
        val links = ImportFormDraft.parsePastedLinks(
            """
            https://youtu.be/abc | Percentage playlist
            - R. S. Aggarwal, chapter 7
            * https://example.com/notes.pdf
            """.trimIndent(),
        )
        assertEquals(3, links.size)
        assertEquals("https://youtu.be/abc", links[0].url)
        assertEquals("Percentage playlist", links[0].label)
        assertEquals(ImportFormDraft.TYPE_URL, links[0].type)
        assertEquals("R. S. Aggarwal, chapter 7", links[1].url)
        assertEquals(ImportFormDraft.TYPE_REFERENCE, links[1].type)
        assertEquals(ImportFormDraft.TYPE_URL, links[2].type)
    }

    @Test
    fun pastedLinksIgnoreBlankLinesAndRespectTheLimit() {
        assertEquals(0, ImportFormDraft.parsePastedLinks("\n\n  \n").size)
        val limited = ImportFormDraft.parsePastedLinks(
            (1..10).joinToString("\n") { "https://example.com/$it" },
            limit = 3,
        )
        assertEquals(3, limited.size)
    }

    @Test
    fun nonUrlMaterialIsAWarningNotAnError() {
        val draft = ImportFormDraft(
            examName = "Exam",
            materialLinks = listOf(MaterialLink("Laxmikanth, chapter 3")),
        )
        assertTrue(draft.isValid())
        assertTrue(draft.warnings().any { it.contains("not a web link") })
    }

    @Test
    fun requestCarriesEveryFormValueAndTheMode() {
        val draft = ImportFormDraft(
            examName = "  UPSC CSE  ",
            examAuthority = "UPSC",
            postApplied = "IAS",
            examYear = "2026",
            stageName = "Prelims",
            examDate = "2026-05-24",
            language = "Hindi",
            notificationUrl = "https://upsc.gov.in/notification",
            officialSourceAvailable = true,
            hasNotificationText = true,
            notificationText = "General Studies Paper I",
            materialLinks = listOf(MaterialLink("https://example.com", "Notes")),
            additionalInstructions = "Focus on polity",
        )
        val request = draft.toRequest(ImportMode.MATERIALS_ONLY)
        assertEquals("UPSC CSE", request.examName)
        assertEquals("UPSC", request.examAuthority)
        assertEquals("IAS", request.targetPost)
        assertEquals("Prelims", request.stageName)
        assertEquals("2026-05-24", request.examDate)
        assertEquals(ImportMode.MATERIALS_ONLY, request.mode)
        assertTrue(request.hasNotification)
        assertEquals(1, request.studyMaterialLinks.size)
        assertEquals("Focus on polity", request.additionalInstructions)
    }

    @Test
    fun linksJsonRoundTripsThroughTheSessionColumn() {
        val links = listOf(
            MaterialLink("https://example.com/a", "Notes", ImportFormDraft.TYPE_URL),
            MaterialLink("Book chapter 4", null, ImportFormDraft.TYPE_REFERENCE),
        )
        val json = ImportFormDraft.encodeLinksJson(links)
        val decoded = ImportFormDraft.decodeLinksJson(json)
        assertEquals(links, decoded)
        assertEquals(emptyList<MaterialLink>(), ImportFormDraft.decodeLinksJson(null))
        assertEquals(emptyList<MaterialLink>(), ImportFormDraft.decodeLinksJson("not json"))
    }

    @Test
    fun existingOutlineUsesStoredImportKeysAndCoversUnassignedSections() {
        val project = ProjectEntity(
            id = 1,
            name = "UPSC",
            examName = "CSE",
            startDate = "2026-01-01",
            endDate = "2026-12-01",
            createdAt = 1,
            updatedAt = 1,
        )
        val snapshot = ProjectSnapshot(
            project = project,
            phases = listOf(
                ExamPhaseEntity(
                    id = 10,
                    projectId = 1,
                    name = "Prelims",
                    examDate = "2026-08-01",
                    importedKey = "stage-1",
                ),
            ),
            subjects = listOf(
                SubjectEntity(
                    id = 20,
                    projectId = 1,
                    phaseId = 10,
                    name = "Polity",
                    importedKey = "subject-1",
                ),
                SubjectEntity(id = 21, projectId = 1, phaseId = null, name = "Current Affairs"),
            ),
            topics = listOf(
                TopicEntity(
                    id = 30,
                    projectId = 1,
                    subjectId = 20,
                    name = "Constitution",
                    importedKey = "topic-1",
                    createdAt = 1,
                ),
                TopicEntity(
                    id = 31,
                    projectId = 1,
                    subjectId = 21,
                    name = "Editorial",
                    createdAt = 1,
                ),
            ),
            subtopics = listOf(
                SubtopicEntity(id = 40, topicId = 30, name = "Preamble", importedKey = "sub-1"),
            ),
        )

        val outline = snapshot.toExistingSyllabusOutline()

        assertEquals(2, outline.stages.size)
        assertEquals("stage-1", outline.stages[0].stageKey)
        assertEquals("subject-1", outline.stages[0].sections.single().sectionKey)
        assertEquals("topic-1", outline.stages[0].sections.single().topics.single().topicKey)
        assertEquals(
            "sub-1",
            outline.stages[0].sections.single().topics.single().subtopics.single().subtopicKey,
        )
        assertEquals("unassigned", outline.stages[1].stageKey)
        assertEquals("topic-31", outline.stages[1].sections.single().topics.single().topicKey)
        assertEquals(2, outline.topicCount)
    }

    @Test
    fun materialsPromptIncludesTheOutlineKeys() {
        val draft = ImportFormDraft(examName = "UPSC CSE")
        val outline = ExistingSyllabusOutline(
            stages = listOf(
                ExistingStageOutline(
                    stageKey = "stage-1",
                    stageName = "Prelims",
                    sections = listOf(
                        ExistingSectionOutline(
                            sectionKey = "subject-1",
                            sectionName = "Polity",
                            topics = listOf(
                                ExistingTopicOutline("topic-1", "Constitution"),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val prompt = SyllabusPromptGenerator.buildFor(
            ImportMode.MATERIALS_ONLY,
            draft.toRequest(ImportMode.MATERIALS_ONLY, outline),
        )
        assertTrue(prompt.contains("topic-1"))
        assertTrue(prompt.contains("Do NOT re-invent"))
    }
}
