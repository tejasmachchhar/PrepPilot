package com.preppilot.app.domain.syllabusimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyllabusImportEditorTest {

    private fun document() = ImportFixtures.parseV2()

    @Test
    fun updateTopicReplacesOnlyThatTopic() {
        val original = document()
        val topic = original.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(original, topic.copy(topicName = "Percentages", priority = 2))

        assertNotSame(original, edited)
        assertEquals("Percentage", original.stages.single().sections.single().topics.single().topicName)
        val after = edited.stages.single().sections.single().topics.single()
        assertEquals("Percentages", after.topicName)
        assertEquals(2, after.priority)
    }

    @Test
    fun addTopicAssignsUniqueId() {
        val original = document()
        val section = original.stages.single().sections.single()
        val added = SyllabusImportEditor.addTopic(
            original,
            section.sectionId,
            SyllabusTopic(
                topicId = "topic-1",
                topicName = "Ratio",
                priority = null, difficulty = null, mandatory = null, included = null,
                description = null, prerequisites = emptyList(), questionCount = null, marks = null,
                weightagePercent = null, weightageBasis = null, weightageConfidence = null,
                subtopics = emptyList(), learningObjectives = emptyList(), sourceIds = emptyList(),
                notes = null,
            ),
        )
        val topics = added.stages.single().sections.single().topics
        assertEquals(2, topics.size)
        assertTrue(topics[1].topicId != "topic-1")
        assertEquals(1, original.stages.single().sections.single().topics.size)
    }

    @Test
    fun movingTopicsReordersDeterministically() {
        val base = document()
        val withSecond = SyllabusImportEditor.addTopic(
            base,
            base.stages.single().sections.single().sectionId,
            base.stages.single().sections.single().topics.single().copy(topicId = "topic-2", topicName = "Ratio"),
        )
        val sectionId = withSecond.stages.single().sections.single().sectionId
        val moved = SyllabusImportEditor.moveTopic(withSecond, sectionId, "topic-2", -1)
        assertEquals(listOf("topic-2", "topic-1"), moved.stages.single().sections.single().topics.map { it.topicId })

        val unchanged = SyllabusImportEditor.moveTopic(moved, sectionId, "topic-2", -5)
        assertEquals(listOf("topic-2", "topic-1"), unchanged.stages.single().sections.single().topics.map { it.topicId })
    }

    @Test
    fun removeTopicDropsItsAttachedResourcesAndLeavesNothingDangling() {
        val removed = SyllabusImportEditor.removeTopic(document(), "topic-1")
        assertTrue(removed.stages.single().sections.single().topics.isEmpty())
        // Materials attached to the deleted topic go with it, in the draft only.
        assertTrue(removed.resources.isEmpty())
        val issues = SyllabusImportValidator.validate(removed)
        assertTrue(
            issues.filter { it.isError }.map { it.message }.toString(),
            issues.none { it.isError },
        )
    }

    @Test
    fun removeSectionDropsItsTopicsAndAttachedResources() {
        val removed = SyllabusImportEditor.removeSection(document(), "subject-1")
        assertTrue(removed.stages.single().sections.isEmpty())
        assertTrue(removed.resources.isEmpty())
        assertTrue(SyllabusImportValidator.validate(removed).none { it.isError })
    }

    @Test
    fun removeStageDropsEverythingBelowItWithoutDanglingReferences() {
        val base = document()
        val withSecond = SyllabusImportEditor.addStage(
            base,
            base.stages.single().copy(
                stageId = "stage-2",
                stageName = "Mains",
                sections = emptyList(),
            ),
        )
        val removed = SyllabusImportEditor.removeStage(withSecond, "stage-1")
        assertEquals(listOf("stage-2"), removed.stages.map { it.stageId })
        assertTrue(removed.resources.isEmpty())
        assertTrue(SyllabusImportValidator.validate(removed).none { it.isError })
    }

    @Test
    fun removeSubtopicDropsOnlyItsOwnMaterial() {
        val base = document()
        val withSubtopicResource = SyllabusImportEditor.addResource(
            base,
            SyllabusResource(
                resourceId = "res-sub",
                title = "Subtopic notes",
                resourceType = "NOTES",
                subtopicId = "sub-1",
            ),
        )
        val removed = SyllabusImportEditor.removeSubtopic(withSubtopicResource, "sub-1")
        assertTrue(
            "a material attached to the deleted subtopic must go with it",
            removed.resources.none { it.resourceId == "res-sub" },
        )
        assertTrue(removed.resources.any { it.resourceId == "res-video" })
    }

    @Test
    fun deletingAPrerequisiteTopicClearsTheReferenceElsewhere() {
        val base = document()
        val section = base.stages.single().sections.single()
        val first = section.topics.single()
        val second = first.copy(
            topicId = "topic-2",
            topicName = "Ratio",
            subtopics = emptyList(),
            prerequisites = listOf("topic-1"),
        )
        val withSecond = SyllabusImportEditor.addTopic(base, section.sectionId, second)
        val removed = SyllabusImportEditor.removeTopic(withSecond, "topic-1")
        val remaining = removed.stages.single().sections.single().topics.single()
        assertEquals("topic-2", remaining.topicId)
        assertTrue(remaining.prerequisites.isEmpty())
        assertTrue(SyllabusImportValidator.validate(removed).none { it.isError })
    }

    @Test
    fun movingWorksAtEveryLevel() {
        val base = document()
        val secondStage = base.stages.single().copy(stageId = "stage-2", stageName = "Mains")
        val twoStages = SyllabusImportEditor.addStage(base, secondStage)
        assertEquals(
            listOf("stage-2", "stage-1"),
            SyllabusImportEditor.moveStage(twoStages, "stage-2", -1).stages.map { it.stageId },
        )

        val stage = base.stages.single()
        val section = stage.sections.single()
        val secondSection = section.copy(
            sectionId = "subject-2",
            sectionName = "Reasoning",
            topics = emptyList(),
        )
        val twoSections = SyllabusImportEditor.addSection(base, stage.stageId, secondSection)
        assertEquals(
            listOf("subject-2", "subject-1"),
            SyllabusImportEditor
                .moveSection(twoSections, stage.stageId, "subject-2", -1)
                .stages.single().sections.map { it.sectionId },
        )

        val topic = section.topics.single()
        val secondSubtopic = topic.subtopics.single().copy(subtopicId = "sub-2", subtopicName = "Advanced")
        val twoSubtopics = SyllabusImportEditor.addSubtopic(base, topic.topicId, secondSubtopic)
        assertEquals(
            listOf("sub-2", "sub-1"),
            SyllabusImportEditor
                .moveSubtopic(twoSubtopics, topic.topicId, "sub-2", -1)
                .stages.single().sections.single().topics.single().subtopics.map { it.subtopicId },
        )

        val secondSource = base.exam.sources.single().copy(sourceId = "S2", title = "Syllabus")
        val twoSources = SyllabusImportEditor.addSource(base, secondSource)
        assertEquals(
            listOf("S2", "S1"),
            SyllabusImportEditor.moveSource(twoSources, "S2", -1).exam.sources.map { it.sourceId },
        )

        assertEquals(
            listOf("res-playlist", "res-video", "res-pdf"),
            SyllabusImportEditor
                .moveResource(base, "res-playlist", -2)
                .resources.map { it.resourceId },
        )
    }

    @Test
    fun resetSectionRestoresItsTopicsToo() {
        val original = document()
        val topic = original.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(
            original,
            topic.copy(topicName = "Changed", subtopics = emptyList()),
        )
        val reset = SyllabusImportEditor.resetToOriginal(
            edited,
            original,
            "section:${original.stages.single().sections.single().sectionId}",
        )
        val restored = reset.stages.single().sections.single()
        assertEquals("Percentage", restored.topics.single().topicName)
        assertEquals(1, restored.topics.single().subtopics.size)
    }

    @Test
    fun addAndRemovePlaylistItems() {
        val base = document()
        val added = SyllabusImportEditor.addPlaylistItem(
            base,
            "res-playlist",
            SyllabusPlaylistItem(itemId = "v1", title = "Extra", durationMinutes = 5.0),
        )
        val playlist = added.resources.first { it.resourceId == "res-playlist" }
        assertEquals(3, playlist.playlistItems.size)
        assertTrue(playlist.playlistItems[2].itemId != "v1")

        val removed = SyllabusImportEditor.removePlaylistItem(added, "res-playlist", playlist.playlistItems[2].itemId)
        assertEquals(2, removed.resources.first { it.resourceId == "res-playlist" }.playlistItems.size)
    }

    @Test
    fun resetToOriginalRestoresOneRecordOnly() {
        val original = document()
        val topic = original.stages.single().sections.single().topics.single()
        val edited = SyllabusImportEditor.updateTopic(original, topic.copy(topicName = "Changed"))
        val reset = SyllabusImportEditor.resetToOriginal(edited, original, "topic:${topic.topicId}")
        assertEquals("Percentage", reset.stages.single().sections.single().topics.single().topicName)
    }

    @Test
    fun resetWithoutOriginalIsANoOp() {
        val edited = document()
        val reset = SyllabusImportEditor.resetToOriginal(edited, null, "topic:topic-1")
        assertEquals(edited, reset)
    }

    @Test
    fun updateExamKeepsStagesAndResources() {
        val original = document()
        val edited = SyllabusImportEditor.updateExam(original, original.exam.copy(targetPost = "Assistant"))
        assertEquals("Assistant", edited.exam.targetPost)
        assertEquals(original.stages, edited.stages)
        assertEquals(original.resources, edited.resources)
    }

    @Test
    fun sourceOperationsCopyTheList() {
        val base = document()
        val withNew = SyllabusImportEditor.addSource(
            base,
            SyllabusSource(
                sourceId = "S1",
                title = "Second source",
                sourceType = "official_website",
                publisher = null, url = null, publicationDate = null, relevantSection = null, reliability = "high",
            ),
        )
        assertEquals(2, withNew.exam.sources.size)
        assertEquals(1, base.exam.sources.size)

        val removed = SyllabusImportEditor.removeSource(withNew, "S1")
        assertEquals(1, removed.exam.sources.size)
        assertEquals("Second source", removed.exam.sources.single().title)
    }
}
