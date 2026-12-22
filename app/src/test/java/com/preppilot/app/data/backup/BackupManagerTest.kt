package com.preppilot.app.data.backup

import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.VideoItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * P0 regression tests for confirmed backup data-loss bugs.
 *
 * [BackupManager.exportJson] cannot be called in a plain JVM test (it opens
 * Room), so the per-entity codecs are exposed internally and compared here.
 */
class BackupManagerTest {

    @Test
    fun phaseRoundTripPreservesImportedKey() {
        val phase = ExamPhaseEntity(
            id = 7,
            projectId = 3,
            name = "Prelims",
            examDate = "2026-08-01",
            prepDeadline = "2026-07-01",
            importedKey = "stage-prelims",
            totalQuestions = 100,
            maxMarks = 200.0,
            durationMinutes = 120,
            marksPerCorrect = 2.0,
            negativeMarking = 0.66,
            sectionsJson = """[{"name":"GS","maxMarks":200,"questions":100}]""",
            orderIndex = 1,
        )

        val restored = BackupManager.decodePhase(BackupManager.encodePhase(phase))
        assertEquals(phase, restored)
        assertEquals("stage-prelims", restored.importedKey)
    }

    @Test
    fun videoRoundTripPreservesTopicId() {
        val video = VideoItemEntity(
            id = 11,
            resourceId = 4,
            topicId = 99,
            title = "Percentage lecture",
            url = "https://example.com/v",
            durationMinutes = 62.5,
            watchedMinutes = 12.0,
            isCompleted = false,
            orderIndex = 2,
            lastWatchedAt = 1234L,
        )

        val restored = BackupManager.decodeVideo(BackupManager.encodeVideo(video))
        assertEquals(video, restored)
        assertEquals(99L, restored.topicId)
    }

    @Test
    fun videoRoundTripKeepsNullTopicId() {
        val video = VideoItemEntity(id = 1, resourceId = 2, title = "Loosely attached")
        val restored = BackupManager.decodeVideo(BackupManager.encodeVideo(video))
        assertNull(restored.topicId)
    }

    @Test
    fun resourceRoundTripPreservesManualProgress() {
        val resource = StudyResourceEntity(
            id = 5,
            projectId = 1,
            subjectId = 2,
            topicId = 3,
            subtopicId = null,
            type = "PDF",
            title = "Quant notes",
            url = "content://notes.pdf",
            author = null,
            notes = "Imported notes",
            totalUnits = 120.0,
            currentUnit = 45.0,
            contentDurationMinutes = null,
            estimatedStudyMinutes = 240.0,
            videoRatio = 1.0,
            isCompleted = false,
            lastAccessAt = 777L,
            metadataJson = """{"pageCount":120}""",
            createdAt = 123L,
        )

        val restored = BackupManager.decodeResource(BackupManager.encodeResource(resource))
        assertEquals(resource, restored)
        assertEquals(45.0, restored.currentUnit, 0.0)
    }
}
