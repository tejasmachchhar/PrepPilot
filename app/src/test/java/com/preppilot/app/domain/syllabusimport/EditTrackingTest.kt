package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditTrackingTest {

    private fun topic(
        name: String = "Percentage",
        priority: Int = 2,
        hours: Double = 4.0,
        notes: String = "",
        difficulty: String? = "medium",
    ) = TopicEntity(
        id = 1,
        projectId = 10,
        subjectId = 20,
        name = name,
        priority = priority,
        estimatedHours = hours,
        notes = notes,
        difficulty = difficulty,
        createdAt = 1,
    )

    @Test
    fun changedFieldsReportsOnlyRealDifferences() {
        val before = topic()
        assertEquals(
            setOf("name"),
            UserEditTracker.topicChanges(before, before.copy(name = "Percentages")),
        )
        assertTrue(UserEditTracker.topicChanges(before, before).isEmpty())
    }

    @Test
    fun changedFieldsDetectsEveryTrackedTopicField() {
        val before = topic()
        val after = before.copy(
            name = "Ratio",
            priority = 1,
            estimatedHours = 6.0,
            notes = "my note",
            difficulty = "hard",
            targetQuestionCount = 25,
            targetMarks = 50.0,
            weightagePercent = 12.5,
            weightageBasis = "official",
            targetCompletionDate = "2026-05-01",
        )
        assertEquals(
            setOf(
                "name", "priority", "estimatedHours", "notes", "difficulty",
                "targetQuestionCount", "targetMarks", "weightagePercent",
                "weightageBasis", "targetCompletionDate",
            ),
            UserEditTracker.topicChanges(before, after),
        )
    }

    @Test
    fun statusFlagsAreNotUserContentEdits() {
        val before = topic()
        val after = before.copy(isActive = false)
        assertTrue(UserEditTracker.topicChanges(before, after).isEmpty())
    }

    @Test
    fun mergeKeepsPreviousEditsAndSorts() {
        val merged = UserEditTracker.merge("notes,priority", setOf("name"))
        assertEquals("name,notes,priority", merged)
    }

    @Test
    fun mergeWithNoChangesKeepsExistingString() {
        assertEquals("notes", UserEditTracker.merge("notes", emptySet()))
        assertEquals("", UserEditTracker.merge(null, emptySet()))
    }

    @Test
    fun withoutRemovesFields() {
        assertEquals("priority", UserEditTracker.without("name,priority", listOf("name")))
    }

    @Test
    fun subjectChangesUsesSameCanonicalNames() {
        val before = SubjectEntity(id = 1, projectId = 2, name = "Maths", priority = 2, notes = "")
        val after = before.copy(name = "Quant", priority = 1, notes = "focus")
        assertEquals(setOf("name", "priority", "notes"), UserEditTracker.subjectChanges(before, after))
    }

    @Test
    fun resourceChangesTracksProgressAndMetadataFields() {
        val before = StudyResourceEntity(
            id = 1,
            projectId = 2,
            subjectId = 3,
            type = "VIDEO",
            title = "Percentage",
            totalUnits = 60.0,
            currentUnit = 0.0,
        )
        val after = before.copy(
            title = "Percentage basics",
            url = "https://example.com/v",
            totalUnits = 75.0,
            contentDurationMinutes = 75.0,
        )
        val changed = UserEditTracker.resourceChanges(before, after)
        assertEquals(setOf("name", "url", "totalUnits", "contentDurationMinutes"), changed)
        assertFalse("progress" in changed)
    }

    @Test
    fun parseIgnoresBlanksAndDuplicates() {
        assertEquals(setOf("name", "notes"), UserEditTracker.parse(" name , ,notes,name"))
        assertTrue(UserEditTracker.parse(null).isEmpty())
    }
}
