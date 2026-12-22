package com.preppilot.app.domain.syllabusimport

import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.SyllabusSourceEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.domain.ProjectSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportMatcherTest {

    private val project = ProjectEntity(
        id = 1,
        name = "UPSC",
        examName = "Civil Services",
        startDate = "2026-01-01",
        endDate = "2026-12-01",
        createdAt = 1,
        updatedAt = 1,
    )

    private fun snapshot(
        phases: List<ExamPhaseEntity> = emptyList(),
        subjects: List<SubjectEntity> = emptyList(),
        topics: List<TopicEntity> = emptyList(),
        subtopics: List<SubtopicEntity> = emptyList(),
        resources: List<StudyResourceEntity> = emptyList(),
        videos: List<VideoItemEntity> = emptyList(),
        sources: List<SyllabusSourceEntity> = emptyList(),
    ) = ProjectSnapshot(
        project = project,
        phases = phases,
        subjects = subjects,
        topics = topics,
        subtopics = subtopics,
        resources = resources,
        videos = videos,
        syllabusSources = sources,
    )

    private fun phase(
        id: Long = 10,
        key: String? = "stage-1",
        name: String = "Prelims",
    ) = ExamPhaseEntity(
        id = id,
        projectId = 1,
        name = name,
        examDate = "2026-08-01",
        importedKey = key,
    )

    private fun subject(
        id: Long = 20,
        phaseId: Long? = 10,
        key: String? = "subject-1",
        name: String = "Quantitative Aptitude",
    ) = SubjectEntity(
        id = id,
        projectId = 1,
        phaseId = phaseId,
        importedKey = key,
        name = name,
    )

    private fun topic(
        id: Long = 30,
        subjectId: Long = 20,
        key: String? = "topic-1",
        name: String = "Percentage",
        origin: String = "IMPORTED",
        userEdited: String = "",
    ) = TopicEntity(
        id = id,
        projectId = 1,
        subjectId = subjectId,
        phaseId = 10,
        importedKey = key,
        name = name,
        origin = origin,
        userEditedFields = userEdited,
        createdAt = 1,
    )

    private fun subtopic(
        id: Long = 40,
        topicId: Long = 30,
        key: String? = "sub-1",
        name: String = "Basic percentage",
    ) = SubtopicEntity(id = id, topicId = topicId, importedKey = key, name = name)

    @Test
    fun fullV2DocumentMatchesEveryLevelByKey() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic()),
            subtopics = listOf(subtopic()),
            sources = listOf(
                SyllabusSourceEntity(
                    id = 50,
                    projectId = 1,
                    importedKey = "S1",
                    title = "Notification",
                    sourceType = "official_notification",
                    createdAt = 1,
                ),
            ),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertEquals(10L, plan.phaseIds["stage-1"])
        assertEquals(20L, plan.subjectIds["subject-1"])
        assertEquals(30L, plan.topicIds["topic-1"])
        assertEquals(40L, plan.subtopicIds["sub-1"])
        assertEquals(50L, plan.sourceIds["S1"])
        assertEquals(30L, plan.resourceParents["res-video"]?.topicId)
        assertEquals(20L, plan.resourceParents["res-video"]?.subjectId)
        assertTrue(plan.ambiguous.isEmpty())
    }

    @Test
    fun keyWithChangedNameIsAmbiguousInsteadOfMerging() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic(name = "Percentages")),
            subtopics = listOf(subtopic(name = "Old subtopic")),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertNull(plan.topicIds["topic-1"])
        assertNull(plan.subtopicIds["sub-1"])
        assertTrue(
            plan.ambiguous.any {
                it.recordType == ImportRecordTypes.TOPIC && it.importedKey == "topic-1"
            },
        )
    }

    @Test
    fun aDeliberateReviewRenameMergesInsteadOfConflicting() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic(name = "Percentages")),
            subtopics = listOf(subtopic(name = "Old subtopic")),
        )

        val plan = ImportMatcher.match(
            document,
            snapshot,
            reviewEditedKeys = setOf("TOPIC:topic-1"),
        )

        assertEquals(30L, plan.topicIds["topic-1"])
        assertTrue(
            "renaming a topic in the review is an edit, not a collision",
            plan.ambiguous.none { it.recordType == ImportRecordTypes.TOPIC },
        )
    }

    @Test
    fun withoutTheReviewEditTheSameRenameStillConflicts() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic(name = "Percentages")),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertNull(plan.topicIds["topic-1"])
        assertTrue(plan.ambiguous.any { it.recordType == ImportRecordTypes.TOPIC })
    }

    @Test
    fun neverMatchesTopicAcrossSubjects() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic(id = 31, subjectId = 99)),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertNull(plan.topicIds["topic-1"])
        assertTrue(
            plan.ambiguous.any {
                it.recordType == ImportRecordTypes.TOPIC &&
                    it.reason.contains("different subject")
            },
        )
    }

    @Test
    fun uniqueNameAdoptsManualRecordsWithoutKeys() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase(key = null)),
            subjects = listOf(subject(key = null)),
            topics = listOf(topic(key = null, origin = "MANUAL")),
            subtopics = listOf(subtopic(key = null)),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertEquals(10L, plan.phaseIds["stage-1"])
        assertEquals(20L, plan.subjectIds["subject-1"])
        assertEquals(30L, plan.topicIds["topic-1"])
        assertEquals(40L, plan.subtopicIds["sub-1"])
    }

    @Test
    fun duplicateNamesAreNotAdoptedAutomatically() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase(key = null)),
            subjects = listOf(subject(key = null)),
            topics = listOf(
                topic(id = 30, key = null, name = "Percentage"),
                topic(id = 31, key = null, name = "Percentage"),
            ),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertNull(plan.topicIds["topic-1"])
        assertTrue(plan.ambiguous.any { it.recordType == ImportRecordTypes.TOPIC })
    }

    @Test
    fun sourceMatchesByNormalizedUrlWhenKeyDiffers() {
        val base = ImportFixtures.parseV2()
        val document = base.copy(
            exam = base.exam.copy(
                sources = base.exam.sources.map {
                    it.copy(url = "https://example.com/notification.pdf")
                },
            ),
        )
        val snapshot = snapshot(
            sources = listOf(
                SyllabusSourceEntity(
                    id = 50,
                    projectId = 1,
                    importedKey = "old-key",
                    title = "Renamed notification",
                    sourceType = "official_notification",
                    url = "https://EXAMPLE.com/notification.pdf/",
                    createdAt = 1,
                ),
            ),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertEquals(50L, plan.sourceIds["S1"])
    }

    @Test
    fun resourceMatchesByParentAndUrlWhenKeyDiffers() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic()),
            resources = listOf(
                StudyResourceEntity(
                    id = 60,
                    projectId = 1,
                    subjectId = 20,
                    topicId = 30,
                    type = "VIDEO",
                    title = "Old title",
                    url = "https://example.com/video/",
                    createdAt = 1,
                ),
            ),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertEquals(60L, plan.resourceIds["res-video"])
    }

    @Test
    fun materialsOnlyDocumentResolvesParentsFromStoredKeys() {
        val resource = SyllabusResource(
            resourceId = "res-new",
            title = "New notes",
            resourceType = "PDF",
            topicId = "topic-1",
        )
        val document = SyllabusImportDocument(
            schemaVersion = 2,
            documentType = "preppilot-learning-materials",
            generatedAt = null,
            exam = SyllabusExam(
                examId = "exam-1",
                examName = "Civil Services",
                conductingBody = "UPSC",
                examYear = null,
                targetPost = null,
                language = null,
                examDate = null,
                officialSourceAvailable = false,
                researchMethodology = null,
                sources = emptyList(),
                confidence = null,
                notes = null,
            ),
            stages = emptyList(),
            resources = listOf(resource),
        )
        val snapshot = snapshot(topics = listOf(topic()))

        val plan = ImportMatcher.match(document, snapshot)

        assertEquals(30L, plan.resourceParents["res-new"]?.topicId)
        assertEquals(20L, plan.resourceParents["res-new"]?.subjectId)
        assertNull(plan.resourceIds["res-new"])
    }

    @Test
    fun playlistItemsMatchByUrl() {
        val document = ImportFixtures.parseV2()
        val snapshot = snapshot(
            phases = listOf(phase()),
            subjects = listOf(subject()),
            topics = listOf(topic()),
            resources = listOf(
                StudyResourceEntity(
                    id = 60,
                    projectId = 1,
                    subjectId = 20,
                    topicId = 30,
                    type = "PLAYLIST",
                    title = "Percentage playlist",
                    createdAt = 1,
                ),
            ),
            videos = listOf(
                VideoItemEntity(
                    id = 70,
                    resourceId = 60,
                    title = "Intro (old)",
                    url = "https://example.com/1",
                    watchedMinutes = 4.0,
                ),
            ),
        )

        val plan = ImportMatcher.match(document, snapshot)

        assertEquals(60L, plan.resourceIds["res-playlist"])
        assertEquals(70L, plan.playlistVideoIds["res-playlist"]?.get("v1"))
        assertNull(plan.playlistVideoIds["res-playlist"]?.get("v2"))
    }

    @Test
    fun normalizationIgnoresPunctuationCaseAndUrlNoise() {
        assertEquals("quantitative aptitude", ImportMatcher.normalizeName("  Quantitative   Aptitude! "))
        assertEquals("", ImportMatcher.normalizeName(null))
        assertEquals(
            "example.com/notes.pdf",
            ImportMatcher.normalizeUrl("HTTPS://www.Example.com/notes.pdf/"),
        )
    }
}
