package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The review draft is a copy of the parsed document, so a diff against the parse is
 * the record of what the user changed. The matcher uses these keys to honour a
 * deliberate rename instead of reporting an ambiguous key collision.
 */
class ImportDraftDiffTest {

    private fun document() = ImportFixtures.parseV2()

    @Test
    fun unchangedDraftHasNoEditedRecords() {
        val current = document()
        assertTrue(ImportDraftDiff.changedRecordKeys(current, current).isEmpty())
    }

    @Test
    fun nullOriginalIsTreatedAsNoEdits() {
        assertTrue(ImportDraftDiff.changedRecordKeys(document(), null).isEmpty())
    }

    @Test
    fun renamingATopicMarksOnlyThatTopic() {
        val original = document()
        val topic = original.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(
            original,
            topic.copy(topicName = "Percentages revised"),
        )

        assertEquals(
            setOf("TOPIC:topic-1"),
            ImportDraftDiff.changedRecordKeys(edited, original),
        )
    }

    @Test
    fun editingHoursFlagsTheTopicForReconstruction() {
        val original = document()
        val topic = original.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(
            original,
            topic.copy(estimatedHours = 9.0),
        )

        assertTrue(ImportDraftDiff.changedRecordKeys(edited, original).contains("TOPIC:topic-1"))
    }

    @Test
    fun sectionAndSubtopicAndResourceEditsAreReported() {
        val original = document()
        val stage = original.stages.single()
        val section = stage.sections.single()
        val topic = section.topics.single()
        val subtopic = topic.subtopics.single()
        val resource = original.resources.first { it.resourceId == "res-video" }

        val edited = SyllabusImportEditor.updateResource(
            SyllabusImportEditor.updateSubtopic(
                SyllabusImportEditor.updateTopic(
                    SyllabusImportEditor.updateSection(
                        original,
                        section.copy(sectionName = "Quant revised"),
                    ),
                    topic.copy(subtopics = listOf(subtopic.copy(subtopicName = "Basic revised"))),
                ),
                subtopic.copy(subtopicName = "Basic revised"),
            ),
            resource.copy(title = "Video revised"),
        )

        val changed = ImportDraftDiff.changedRecordKeys(edited, original)
        // The topic itself is untouched; only its own subtopic changed.
        assertTrue("changed=$changed", changed.contains("SUBJECT:subject-1"))
        assertTrue(changed.contains("SUBTOPIC:sub-1"))
        assertTrue(changed.contains("RESOURCE:res-video"))
        assertTrue("a field change on the topic is not inherited from its subtopic", "TOPIC:topic-1" !in changed)
    }

    @Test
    fun addedRecordsAreIgnoredByTheDiff() {
        val original = document()
        val section = original.stages.single().sections.single()
        val added = SyllabusImportEditor.addTopic(
            original,
            section.sectionId,
            section.topics.single().copy(topicId = "topic-new", topicName = "Ratio"),
        )

        val changed = ImportDraftDiff.changedRecordKeys(added, original)
        assertTrue("new records are not renames: $changed", "TOPIC:topic-new" !in changed)
    }
}
