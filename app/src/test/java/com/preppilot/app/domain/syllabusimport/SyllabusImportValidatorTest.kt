package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusImportValidatorTest {

    private fun document() = ImportFixtures.parseV2()

    @Test
    fun validDocumentHasNoErrors() {
        val issues = SyllabusImportValidator.validate(document())
        assertFalse(SyllabusImportValidator.hasBlockingErrors(issues))
    }

    @Test
    fun blankExamNameIsAnError() {
        val document = document().copy(exam = document().exam.copy(examName = "  "))
        val issues = SyllabusImportValidator.validate(document)
        assertTrue(issues.any { it.isError && it.path == "exam.examName" })
    }

    @Test
    fun materialsOnlyReferencesToTheStoredOutlineAreValid() {
        val base = document()
        val materialsOnly = base.copy(stages = emptyList())
        val unresolved = SyllabusImportValidator.validate(materialsOnly)
        assertTrue(
            "without known ids the material parent is dangling",
            unresolved.any { it.isError && it.code == "invalid_reference" },
        )

        val known = KnownImportReferences(
            sourceIds = setOf("S1"),
            topicIds = setOf("topic-1"),
            subtopicIds = setOf("sub-1"),
        )
        val resolved = SyllabusImportValidator.validate(materialsOnly, known)
        assertTrue(
            "stored project ids are accepted in a materials-only response",
            resolved.none { it.isError && it.code == "invalid_reference" },
        )
        assertFalse(SyllabusImportValidator.hasBlockingErrors(resolved))
    }

    @Test
    fun unknownMaterialParentsStillBlockEvenWithKnownReferences() {
        val base = document()
        val materialsOnly = base.copy(stages = emptyList())
        val resource = materialsOnly.resources.first()
        val broken = materialsOnly.copy(
            resources = listOf(resource.copy(topicId = "topic-does-not-exist")),
            exam = materialsOnly.exam.copy(sources = emptyList()),
        )
        val issues = SyllabusImportValidator.validate(
            broken,
            KnownImportReferences(topicIds = setOf("topic-1")),
        )
        assertTrue(issues.any { it.isError && it.code == "invalid_reference" })
    }

    @Test
    fun blankTopicNameIsAnError() {
        val base = document()
        val topic = base.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(base, topic.copy(topicName = ""))
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.path.endsWith("topicName") })
    }

    @Test
    fun resourceWithoutParentIsAnError() {
        val base = document()
        val resource = base.resources.first { it.resourceId == "res-video" }
        val edited = SyllabusImportEditor.updateResource(
            base,
            resource.copy(stageId = null, sectionId = null, topicId = null, subtopicId = null),
        )
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.path.endsWith(".parent") })
    }

    @Test
    fun brokenResourceParentReferenceIsAnError() {
        val base = document()
        val resource = base.resources.first { it.resourceId == "res-video" }
        val edited = SyllabusImportEditor.updateResource(base, resource.copy(topicId = "topic-404"))
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.code == "invalid_reference" })
    }

    @Test
    fun duplicateIdsAreReported() {
        val base = document()
        val topic = base.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.addTopic(
            base,
            base.stages.single().sections.single().sectionId,
            topic.copy(topicId = "duplicate-id", topicName = "Duplicate"),
        ).let { doc ->
            SyllabusImportEditor.updateTopic(
                doc,
                doc.stages.single().sections.single().topics.first().copy(topicId = "duplicate-id"),
            )
        }
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.code == "duplicate_id" })
    }

    @Test
    fun percentagesOutsideZeroToHundredAreErrors() {
        val base = document()
        val topic = base.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(base, topic.copy(weightagePercent = 140.0))
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.path.contains("weightagePercent") })
    }

    @Test
    fun negativeDurationsAreErrors() {
        val base = document()
        val resource = base.resources.first { it.resourceId == "res-video" }
        val edited = SyllabusImportEditor.updateResource(base, resource.copy(contentDurationMinutes = -5.0))
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.path.contains("contentDurationMinutes") })
    }

    @Test
    fun nonUrlReferenceIsOnlyAWarning() {
        val base = document()
        val resource = base.resources.first { it.resourceId == "res-pdf" }
        val edited = SyllabusImportEditor.updateResource(
            base,
            resource.copy(url = "Quantitative Aptitude by R. S. Aggarwal, chapter 7"),
        )
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { !it.isError && it.code == "url_shape" })
        assertFalse(SyllabusImportValidator.hasBlockingErrors(issues))
    }

    @Test
    fun playlistTotalMismatchIsAWarning() {
        val base = document()
        val playlist = base.resources.first { it.resourceId == "res-playlist" }
        val edited = SyllabusImportEditor.updateResource(base, playlist.copy(totalUnits = 999.0))
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { !it.isError && it.code == "playlist_total_mismatch" })
    }

    @Test
    fun pageRangeEndingBeforeStartIsAnError() {
        val base = document()
        val pdf = base.resources.first { it.resourceId == "res-pdf" }
        val edited = SyllabusImportEditor.updateResource(base, pdf.copy(pageStart = 50, pageEnd = 10))
        val issues = SyllabusImportValidator.validate(edited)
        assertTrue(issues.any { it.isError && it.path.contains("pageEnd") })
    }

    @Test
    fun emptyDocumentIsAnError() {
        val document = ImportFixtures.parseV2().copy(stages = emptyList(), resources = emptyList())
        val issues = SyllabusImportValidator.validate(document)
        assertTrue(issues.any { it.isError && it.path == "document" })
    }

    @Test
    fun importWarningsAreSurfacedButNotBlocking() {
        val document = ImportFixtures.parseV2().copy(warnings = listOf("Repaired an ID"))
        val issues = SyllabusImportValidator.validate(document)
        assertTrue(issues.any { !it.isError && it.code == "import_warning" })
        assertFalse(SyllabusImportValidator.hasBlockingErrors(issues))
    }

    @Test
    fun isLikelyUrlAcceptsSupportedSchemes() {
        assertTrue(SyllabusImportValidator.isLikelyUrl("https://example.com/a"))
        assertTrue(SyllabusImportValidator.isLikelyUrl("content://media/1"))
        assertFalse(SyllabusImportValidator.isLikelyUrl("R. S. Aggarwal chapter 7"))
    }
}
