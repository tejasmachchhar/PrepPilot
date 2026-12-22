package com.preppilot.app.data.backup

import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.SyllabusImportEntity
import com.preppilot.app.data.db.TopicEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/** Backup schema v2: new import-tracking fields must survive export → restore. */
class BackupV2Test {

    @Test
    fun projectRoundTripPreservesExamIdentity() {
        val project = ProjectEntity(
            id = 1,
            name = "UPSC",
            examName = "Civil Services",
            startDate = "2026-01-01",
            endDate = "2026-12-01",
            createdAt = 1,
            updatedAt = 2,
            examAuthority = "UPSC",
            targetPost = "IAS",
            notificationUrl = "https://upsc.gov.in/notification.pdf",
        )
        assertEquals(project, BackupManager.decodeProject(BackupManager.encodeProject(project)))
    }

    @Test
    fun subjectAndTopicRoundTripPreserveImportTracking() {
        val subject = SubjectEntity(
            id = 2,
            projectId = 1,
            name = "Polity",
            importedNotes = "AI overview",
            userEditedFields = "name,priority",
            origin = "IMPORTED",
        )
        assertEquals(subject, BackupManager.decodeSubject(BackupManager.encodeSubject(subject)))

        val topic = TopicEntity(
            id = 3,
            projectId = 1,
            subjectId = 2,
            name = "Fundamental Rights",
            importedNotes = "Articles 12-35",
            userEditedFields = "notes",
            origin = "IMPORTED",
            createdAt = 5,
        )
        assertEquals(topic, BackupManager.decodeTopic(BackupManager.encodeTopic(topic)))
    }

    @Test
    fun subtopicRoundTripPreservesImportedNotes() {
        val subtopic = SubtopicEntity(
            id = 4,
            topicId = 3,
            name = "Article 21",
            importedNotes = "Right to life",
            userEditedFields = "name",
        )
        assertEquals(subtopic, BackupManager.decodeSubtopic(BackupManager.encodeSubtopic(subtopic)))
    }

    @Test
    fun resourceRoundTripPreservesImportProvenance() {
        val resource = StudyResourceEntity(
            id = 5,
            projectId = 1,
            subjectId = 2,
            topicId = 3,
            type = "PLAYLIST",
            title = "Polity playlist",
            totalUnits = 90.0,
            metadataJson = "{}",
            importedKey = "res-playlist",
            importedNotes = "From official channel",
            sourceIdsJson = "[\"S1\"]",
            provenance = "official",
            confidence = "high",
            userEditedFields = "name",
            origin = "IMPORTED",
            lastImportedAt = 99L,
        )
        assertEquals(resource, BackupManager.decodeResource(BackupManager.encodeResource(resource)))
    }

    @Test
    fun syllabusImportRoundTripPreservesCountsAndTemplate() {
        val record = SyllabusImportEntity(
            id = 6,
            projectId = 1,
            schemaVersion = 2,
            importedAt = 10L,
            sourceCount = 2,
            topicCount = 30,
            subtopicCount = 90,
            mode = "FULL_UPDATE",
            sessionId = 7,
            materialCount = 12,
            createdCount = 4,
            updatedCount = 5,
            unchangedCount = 6,
            skippedCount = 7,
            supersededCount = 8,
            promptTemplateId = "syllabus-research",
            promptTemplateVersion = 2,
        )
        assertEquals(record, BackupManager.decodeImport(BackupManager.encodeImport(record)))
    }

    @Test
    fun v1BackupJsonWithoutNewFieldsRestoresWithDefaults() {
        // Simulates a backup written by BackupManager VERSION 1.
        val v1Project = org.json.JSONObject(
            """
            {
              "id": 1, "name": "Old project", "examName": "Old exam", "description": "",
              "startDate": "2026-01-01", "endDate": "2026-06-01", "language": "English",
              "colorArgb": 1, "priority": 2, "isArchived": false, "onboardingStep": 7,
              "createdAt": 1, "updatedAt": 2
            }
            """.trimIndent(),
        )
        val restored = BackupManager.decodeProject(v1Project)
        assertEquals(null, restored.examAuthority)
        assertEquals(null, restored.targetPost)
        assertEquals(null, restored.notificationUrl)

        val v1Topic = org.json.JSONObject(
            """
            {
              "id": 3, "projectId": 1, "subjectId": 2, "name": "Topic",
              "priority": 2, "estimatedHours": 4.0, "notes": "", "orderIndex": 0,
              "isActive": true, "createdAt": 1
            }
            """.trimIndent(),
        )
        val topic = BackupManager.decodeTopic(v1Topic)
        assertEquals("", topic.userEditedFields)
        assertEquals("MANUAL", topic.origin)
    }
}
