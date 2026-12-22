package com.preppilot.app.domain

import com.preppilot.app.data.db.SubjectEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SnapshotIndexTest {

    @Test
    fun lookupsUseIndexedMapsAndActiveListsStayFiltered() {
        val snapshot = ProjectSnapshot(
            project = TestFixtures.project(),
            subjects = listOf(
                TestFixtures.subject(id = 10L, name = "Maths"),
                SubjectEntity(id = 11L, projectId = TestFixtures.PROJECT_ID, name = "Old", isActive = false),
            ),
            topics = listOf(
                TestFixtures.topic(id = 100L, name = "Percentage"),
                TestFixtures.topic(id = 101L, name = "Archived").copy(isActive = false),
            ),
        )

        assertEquals("Maths", snapshot.subject(10L)?.name)
        assertEquals("Percentage", snapshot.topic(100L)?.name)
        assertEquals("Archived", snapshot.topic(101L)?.name)
        assertNull(snapshot.subject(99L))
        assertNull(snapshot.topic(null))

        assertEquals(listOf(10L), snapshot.activeSubjects.map { it.id })
        assertEquals(listOf(100L), snapshot.activeTopics.map { it.id })
    }
}
