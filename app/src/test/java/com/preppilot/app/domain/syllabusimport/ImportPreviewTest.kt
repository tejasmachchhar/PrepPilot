package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.SyllabusSourceEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.ProjectSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportPreviewTest {

    private val json = """
        {
          "schemaVersion": 2,
          "documentType": "preppilot-syllabus-import",
          "exam": {
            "examId": "exam-1",
            "examName": "Sample Exam",
            "sources": [
              {"sourceId": "S1", "title": "Notification", "sourceType": "official_notification",
               "url": "https://example.com/n.pdf"}
            ]
          },
          "stages": [
            {
              "stageId": "stage-1",
              "stageName": "Prelims",
              "examDate": "2026-08-01",
              "sections": [
                {
                  "sectionId": "subject-1",
                  "sectionName": "Quant",
                  "priority": 1,
                  "topics": [
                    {"topicId": "topic-1", "topicName": "Percentage", "priority": 1,
                     "estimatedHours": 4.0,
                     "subtopics": [{"subtopicId": "sub-1", "subtopicName": "Basics",
                                    "estimatedHours": 1.0}]}
                  ]
                }
              ]
            }
          ],
          "resources": [
            {"resourceId": "res-video", "title": "Percentage lecture", "resourceType": "VIDEO",
             "url": "https://example.com/v", "topicId": "topic-1", "contentDurationMinutes": 60}
          ]
        }
    """.trimIndent()

    private fun parse(text: String = json): SyllabusImportDocument {
        val result = SyllabusImportParser.parse(text, ParseMode.LENIENT)
        check(result is SyllabusImportResult.Success) { "fixture failed: $result" }
        return result.document
    }

    private fun snapshot(): ProjectSnapshot = ProjectSnapshot(
        project = ProjectEntity(
            id = 1,
            name = "P",
            examName = "Sample Exam",
            startDate = "2026-01-01",
            endDate = "2026-12-01",
            createdAt = 1,
            updatedAt = 1,
        ),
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
                importedKey = "subject-1",
                name = "Quant",
                priority = 1,
                origin = FieldMergePolicy.IMPORTED,
            ),
        ),
        topics = listOf(
            TopicEntity(
                id = 30,
                projectId = 1,
                subjectId = 20,
                phaseId = 10,
                importedKey = "topic-1",
                name = "Percentage",
                priority = 1,
                estimatedHours = 4.0,
                origin = FieldMergePolicy.IMPORTED,
            ),
        ),
        subtopics = listOf(
            SubtopicEntity(
                id = 40,
                topicId = 30,
                importedKey = "sub-1",
                name = "Basics",
                estimatedHours = 1.0,
            ),
        ),
        syllabusSources = listOf(
            SyllabusSourceEntity(
                id = 50,
                projectId = 1,
                importedKey = "S1",
                title = "Notification",
                sourceType = "official_notification",
                url = "https://example.com/n.pdf",
            ),
        ),
        resources = listOf(
            StudyResourceEntity(
                id = 60,
                projectId = 1,
                subjectId = 20,
                topicId = 30,
                type = "VIDEO",
                title = "Percentage lecture",
                url = "https://example.com/v",
                totalUnits = 60.0,
                contentDurationMinutes = 60.0,
                importedKey = "res-video",
                origin = FieldMergePolicy.IMPORTED,
            ),
        ),
    )

    private fun preview(
        document: SyllabusImportDocument = parse(),
        snapshot: ProjectSnapshot = snapshot(),
        mode: ImportMode = ImportMode.FULL_UPDATE,
        includeNewTopics: Boolean = false,
        archiveMissing: Boolean = false,
    ): ImportPreview {
        val plan = ImportMatcher.match(document, snapshot)
        val conflicts = ImportConflicts.compute(document, plan, snapshot)
        return ImportPreviewEngine.compute(
            document = document,
            snapshot = snapshot,
            plan = plan,
            conflicts = conflicts,
            mode = mode,
            includeNewTopics = includeNewTopics,
            archiveMissing = archiveMissing,
        )
    }

    @Test
    fun identicalRepeatReportsNoChanges() {
        val result = preview()
        assertEquals(0, result.created)
        assertEquals(0, result.updated)
        assertEquals(0, result.archived)
        assertEquals(0, result.skipped)
        assertEquals(6, result.unchanged)
        assertFalse(result.hasChanges)
    }

    @Test
    fun emptyProjectPreviewCountsEveryRecordAsNew() {
        val result = preview(snapshot = ProjectSnapshot(project = snapshot().project))
        assertEquals(6, result.created)
        assertEquals(0, result.unchanged)
        assertTrue(result.hasChanges)
    }

    @Test
    fun changedSourceIsPreviewedAsUpdated() {
        val changed = parse(json.replace("\"title\": \"Notification\"", "\"title\": \"Updated notification\""))
        val result = preview(document = changed)
        assertEquals(0, result.created)
        assertEquals(1, result.updated)
        assertEquals(5, result.unchanged)
        assertTrue(result.hasChanges)
    }

    @Test
    fun explicitArchiveCountsOnlyImportedMissingRecords() {
        val parsed = parse()
        val document = parsed.copy(
            stages = parsed.stages.map { stage ->
                stage.copy(
                    sections = stage.sections.map { section ->
                        section.copy(topics = emptyList())
                    },
                )
            },
        )
        val result = preview(document = document, archiveMissing = true)
        assertEquals(1, result.archived)
    }

    @Test
    fun materialsOnlyCountsMaterialsAndIgnoresStructure() {
        val document = parse(
            json.replace("\"stages\": [", "\"stages\": ["),
        )
        val result = preview(document = document, mode = ImportMode.MATERIALS_ONLY)
        assertEquals(0, result.created)
        assertEquals(0, result.updated)
        // Matched topic, source and material are counted unchanged; stages and
        // subjects are not restructured in this mode.
        assertEquals(3, result.unchanged)
        assertFalse(result.hasChanges)
    }
}
