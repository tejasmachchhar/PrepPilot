package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.domain.ProjectSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportConflictsTest {

    private val project = ProjectEntity(
        id = 1,
        name = "UPSC",
        examName = "Civil Services",
        startDate = "2026-01-01",
        endDate = "2026-12-01",
        createdAt = 1,
        updatedAt = 1,
    )

    private fun snapshot(topic: TopicEntity) = ProjectSnapshot(
        project = project,
        phases = listOf(
            ExamPhaseEntity(id = 10, projectId = 1, name = "Prelims", examDate = "2026-08-01", importedKey = "stage-1"),
        ),
        subjects = listOf(
            SubjectEntity(id = 20, projectId = 1, phaseId = 10, importedKey = "subject-1", name = "Quantitative Aptitude", priority = 1),
        ),
        topics = listOf(topic),
    )

    private fun topic(
        name: String = "Percentage",
        priority: Int = 2,
        difficulty: String? = "medium",
        userEdited: String = "",
        origin: String = "IMPORTED",
    ) = TopicEntity(
        id = 30,
        projectId = 1,
        subjectId = 20,
        phaseId = 10,
        importedKey = "topic-1",
        name = name,
        priority = priority,
        difficulty = difficulty,
        userEditedFields = userEdited,
        origin = origin,
        createdAt = 1,
    )

    @Test
    fun unchangedRecordHasNoConflicts() {
        val document = ImportFixtures.parseV2()
        val stored = topic(priority = 1, difficulty = "easy")
        val plan = ImportMatcher.match(document, snapshot(stored))
        val conflicts = ImportConflicts.compute(document, plan, snapshot(stored))
        assertTrue(conflicts.toString(), conflicts.isEmpty())
    }

    @Test
    fun changedFieldsBecomeConflictsWithPolicyDefaults() {
        val document = ImportFixtures.parseV2()
        val stored = topic(priority = 3, difficulty = "medium", userEdited = "priority")
        val plan = ImportMatcher.match(document, snapshot(stored))
        val conflicts = ImportConflicts.compute(document, plan, snapshot(stored))

        val priority = conflicts.single {
            it.recordType == ImportRecordTypes.TOPIC &&
                it.fieldName == UserEditTracker.PRIORITY
        }
        assertEquals("3", priority.currentValue)
        assertEquals("1", priority.incomingValue)
        assertEquals(ConflictChoice.KEEP_CURRENT, priority.defaultChoice)
        assertTrue(priority.userEdited)

        val difficulty = conflicts.single {
            it.recordType == ImportRecordTypes.TOPIC &&
                it.fieldName == UserEditTracker.DIFFICULTY
        }
        assertEquals("medium", difficulty.currentValue)
        assertEquals("easy", difficulty.incomingValue)
        assertEquals(ConflictChoice.USE_INCOMING, difficulty.defaultChoice)
    }

    @Test
    fun manualRecordDefaultsToKeepCurrent() {
        val document = ImportFixtures.parseV2()
        val stored = topic(priority = 3, origin = "MANUAL")
        val plan = ImportMatcher.match(document, snapshot(stored))
        val conflicts = ImportConflicts.compute(document, plan, snapshot(stored))

        val priority = conflicts.single {
            it.recordType == ImportRecordTypes.TOPIC && it.fieldName == UserEditTracker.PRIORITY
        }
        assertEquals(ConflictChoice.KEEP_CURRENT, priority.defaultChoice)
    }

    @Test
    fun decisionKeyRoundTripsThroughTheSessionMap() {
        val document = ImportFixtures.parseV2()
        val stored = topic(priority = 3, userEdited = "priority")
        val plan = ImportMatcher.match(document, snapshot(stored))
        val conflicts = ImportConflicts.compute(document, plan, snapshot(stored))
        val key = conflicts.first {
            it.recordType == ImportRecordTypes.TOPIC && it.fieldName == UserEditTracker.PRIORITY
        }.decisionKey

        val decisions = mapOf(key to ConflictChoice.USE_INCOMING)
        assertTrue(
            FieldMergePolicy.useIncoming(
                recordType = ImportRecordTypes.TOPIC,
                importedKey = "topic-1",
                field = UserEditTracker.PRIORITY,
                current = 3,
                incoming = 1,
                userEditedFields = "priority",
                origin = "IMPORTED",
                decisions = decisions,
            ),
        )
    }
}
