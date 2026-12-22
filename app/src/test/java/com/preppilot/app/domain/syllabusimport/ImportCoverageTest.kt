package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportCoverageTest {

    private fun document() = ImportFixtures.parseV2()

    private fun link(url: String, label: String? = null) = MaterialLink(url = url, label = label)

    @Test
    fun noFormLinksMeansNothingToReport() {
        val report = ImportCoverage.check(emptyList(), document())
        assertTrue(report.items.isEmpty())
        assertTrue(report.isComplete)
    }

    @Test
    fun linksCoveredBySourceResourceOrPlaylistAreFound() {
        val base = document()
        val withPlaylist = SyllabusImportEditor.addResource(
            base,
            SyllabusResource(
                resourceId = "res-playlist",
                title = "Percentage playlist",
                resourceType = "PLAYLIST",
                url = "https://youtube.com/playlist?list=abc",
                topicId = "topic-1",
                playlistItems = listOf(
                    SyllabusPlaylistItem(
                        itemId = "item-1",
                        title = "Video one",
                        url = "https://youtu.be/xyz",
                    ),
                ),
            ),
        )
        val report = ImportCoverage.check(
            listOf(
                link("https://example.com/video", "Lecture"), // resource URL
                link("https://youtube.com/playlist?list=abc", "Playlist"),
                link("https://youtu.be/xyz", "Video one"), // playlist item URL
                link("https://missing.example.com/x", "Missing"),
            ),
            withPlaylist,
        )

        assertEquals(4, report.items.size)
        assertEquals(listOf("RESOURCE", "RESOURCE", "PLAYLIST"), report.items.take(3).map { it.matchKind })
        assertEquals(3, report.coveredCount)
        assertEquals(listOf("https://missing.example.com/x"), report.missing.map { it.link.url })
        assertFalse(report.isComplete)
    }

    @Test
    fun nonUrlReferencesMatchByTitle() {
        val base = document()
        val report = ImportCoverage.check(
            listOf(
                link("R. S. Aggarwal, chapter 7", "Percentage lecture"),
                link("Some book", "Unknown chapter"),
            ),
            base,
        )
        assertTrue(report.items[0].covered)
        assertEquals("RESOURCE", report.items[0].matchKind)
        assertFalse(report.items[1].covered)
    }

    @Test
    fun typeInferenceFollowsTheUrlAndLabel() {
        assertEquals("PLAYLIST", ImportCoverage.inferType("https://youtube.com/playlist?list=x", null))
        assertEquals("VIDEO", ImportCoverage.inferType("https://youtu.be/x", null))
        assertEquals("PDF", ImportCoverage.inferType("https://x.test/notes.pdf", null))
        assertEquals("MOCK_TEST", ImportCoverage.inferType(null, "Mock test series"))
        assertEquals("NOTES", ImportCoverage.inferType(null, "Handwritten notes"))
        assertEquals("WEBSITE", ImportCoverage.inferType("https://example.com/article", null))
    }

    @Test
    fun missingLinksBecomeUserProvidedMaterialsUnderTheGivenParent() {
        val report = ImportCoverage.check(
            listOf(link("https://youtu.be/abc", "Missing lecture")),
            document(),
        )
        val resources = ImportCoverage.missingAsResources(
            report,
            existingIds = setOf("user-material-1"),
            parent = ImportCoverage.ResourceParentKey(topicId = "topic-1"),
        )

        assertEquals(1, resources.size)
        val resource = resources.single()
        assertTrue(resource.resourceId !in setOf("user-material-1"))
        assertEquals("Missing lecture", resource.title)
        assertEquals("VIDEO", resource.resourceType)
        assertEquals("user_provided", resource.provenance)
        assertEquals("user", resource.confidence)
        assertEquals("topic-1", resource.topicId)
        assertEquals("https://youtu.be/abc", resource.url)
    }

    @Test
    fun noParentMeansNoMaterialIsInvented() {
        val report = ImportCoverage.check(
            listOf(link("https://youtu.be/abc")),
            document(),
        )
        assertTrue(
            ImportCoverage.missingAsResources(
                report,
                existingIds = emptySet(),
                parent = null,
            ).isEmpty(),
        )
    }

    @Test
    fun defaultParentPrefersTheDraftOutline() {
        val base = document()
        assertEquals(
            "topic-1",
            ImportCoverage.defaultParent(base, null)?.topicId,
        )
    }

    @Test
    fun defaultParentFallsBackToTheStoredProjectKeys() {
        val empty = base().copy(stages = emptyList())
        val snapshot = com.preppilot.app.domain.ProjectSnapshot(
            project = com.preppilot.app.data.db.ProjectEntity(
                id = 1,
                name = "P",
                examName = "Exam",
                startDate = "2026-01-01",
                endDate = "2026-12-01",
                createdAt = 1,
                updatedAt = 1,
            ),
            subjects = listOf(
                com.preppilot.app.data.db.SubjectEntity(
                    id = 5,
                    projectId = 1,
                    name = "Quant",
                    orderIndex = 0,
                ),
            ),
            topics = listOf(
                com.preppilot.app.data.db.TopicEntity(
                    id = 9,
                    projectId = 1,
                    subjectId = 5,
                    importedKey = "topic-9",
                    name = "Percentage",
                    createdAt = 1,
                ),
            ),
        )
        assertEquals("topic-9", ImportCoverage.defaultParent(empty, snapshot)?.topicId)
        assertNull(ImportCoverage.defaultParent(empty, null)?.topicId)
    }

    private fun base() = document()
}
