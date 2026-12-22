package com.preppilot.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.db.ResourceProgressEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.domain.syllabusimport.ConflictChoice
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportOptions
import com.preppilot.app.domain.syllabusimport.KnownImportReferences
import com.preppilot.app.domain.syllabusimport.ParseMode
import com.preppilot.app.domain.syllabusimport.SyllabusImportDocument
import com.preppilot.app.domain.syllabusimport.SyllabusImportParser
import com.preppilot.app.domain.syllabusimport.SyllabusImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * P3 repository integration: the real Room database plus the real commit
 * transaction. Runs as instrumentation because JVM Room is unavailable here
 * (no aarch64 conscrypt native for Robolectric).
 */
@RunWith(AndroidJUnit4::class)
class CommitImportTest {

    private lateinit var context: Context
    private lateinit var db: PrepDatabase
    private lateinit var repo: PrepRepository
    private val dbName = "p3-commit-test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
        db = Room.databaseBuilder(context, PrepDatabase::class.java, dbName).build()
        repo = PrepRepository(context, db, AppPreferences(context))
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
    }

    private fun parse(
        json: String,
        knownReferences: KnownImportReferences = KnownImportReferences(),
    ): SyllabusImportDocument {
        val result = SyllabusImportParser.parse(json, ParseMode.LENIENT, knownReferences)
        check(result is SyllabusImportResult.Success) {
            "fixture failed: " + (result as? SyllabusImportResult.Failure)?.errors?.joinToString()
        }
        return result.document
    }

    private fun options(mode: ImportMode, archiveMissing: Boolean = false) = ImportOptions(
        mode = mode,
        archiveMissing = archiveMissing,
        regeneratePlan = false,
    )

    private suspend fun knownReferences(projectId: Long): KnownImportReferences {
        val topics = db.syllabusDao().getAllTopicsForProject(projectId)
        val topicIds = topics.mapNotNull { it.importedKey }.toSet()
        val topicRowIds = topics.map { it.id }.toSet()
        return KnownImportReferences(
            sourceIds = db.syllabusSourceDao().getSources(projectId)
                .mapNotNull { it.importedKey }.toSet(),
            stageIds = db.projectDao().getPhases(projectId)
                .mapNotNull { it.importedKey }.toSet(),
            sectionIds = db.syllabusDao().getSubjects(projectId)
                .mapNotNull { it.importedKey }.toSet(),
            topicIds = topicIds,
            subtopicIds = db.syllabusDao().getAllSubtopics()
                .filter { it.topicId in topicRowIds }
                .mapNotNull { it.importedKey }.toSet(),
        )
    }

    private fun newProject(): Long = runBlocking {
        repo.createProject(
            NewProjectDraft(
                name = "Import test",
                examName = "Sample Exam",
                startDate = LocalDate.of(2026, 1, 1),
                endDate = LocalDate.of(2026, 12, 1),
            ),
        )
    }

    private fun importJson(
        includeTopic2: Boolean = true,
        topicFields: Boolean = true,
        extraResource: Boolean = false,
        includeStages: Boolean = true,
        sourceTitle: String = "Notification",
        sourceUrl: String = "https://example.com/n.pdf",
        sourceReliability: String? = null,
    ): String {
        val topic1Fields = if (topicFields) {
            ""","priority":1,"difficulty":"easy","estimatedHours":4.0"""
        } else {
            ""
        }
        val topic2 = if (includeTopic2) {
            ",{\"topicId\":\"topic-2\",\"topicName\":\"Ratio\"" +
                (if (topicFields) ",\"priority\":2,\"difficulty\":\"medium\",\"estimatedHours\":5.0" else "") +
                "}"
        } else {
            ""
        }
        val stages = if (includeStages) {
            """
            [{"stageId":"stage-1","stageName":"Prelims","examDate":"2026-08-01","totalQuestions":100,
              "sections":[{"sectionId":"subject-1","sectionName":"Quant","priority":1,
                "topics":[{"topicId":"topic-1","topicName":"Percentage"$topic1Fields,
                  "sourceIds":["S1"],"subtopics":[{"subtopicId":"sub-1","subtopicName":"Basics"}]}$topic2]}]}]
            """.trimIndent()
        } else {
            "[]"
        }
        val extra = if (extraResource) {
            ",{\"resourceId\":\"res-extra\",\"title\":\"Extra notes\",\"resourceType\":\"PDF\"," +
                "\"topicId\":\"topic-1\",\"pageCount\":20}"
        } else {
            ""
        }
        return """
            {
              "schemaVersion":2,
              "documentType":"preppilot-syllabus-import",
              "exam":{
                "examId":"exam-1","examName":"Sample Exam","conductingBody":"Sample Board",
                "examYear":"2026","targetPost":"Officer","language":"English",
                "notificationUrl":"https://example.com/n.pdf","officialSourceAvailable":true,
                "sources":[{"sourceId":"S1","title":"$sourceTitle","sourceType":"official_notification",
                  "url":"$sourceUrl"${sourceReliability?.let { ",\"reliability\":\"$it\"" } ?: ""}}]
              },
              "stages":$stages,
              "resources":[
                {"resourceId":"res-video","title":"Percentage lecture","resourceType":"VIDEO",
                 "url":"https://example.com/v","topicId":"topic-1","contentDurationMinutes":60.0},
                {"resourceId":"res-playlist","title":"Ratio playlist","resourceType":"PLAYLIST",
                 "topicId":"topic-2","playlistItems":[
                   {"itemId":"v1","title":"Intro","url":"https://example.com/1","durationMinutes":10.0}
                 ]}$extra
              ]
            }
        """.trimIndent()
    }

    @Test
    fun initialImportCreatesEverythingWithZeroProgress() = runBlocking {
        val projectId = newProject()
        val summary = repo.commitImport(
            projectId,
            parse(importJson()),
            options(ImportMode.INITIAL),
        )

        assertEquals(1, summary.phases.created)
        assertEquals(1, summary.subjects.created)
        assertEquals(2, summary.topics.created)
        assertEquals(1, summary.subtopics.created)
        assertEquals(2, summary.resources.created)
        assertEquals(1, summary.videos.created)
        assertEquals(1, summary.sources.created)
        assertFalse(summary.planRegenerated)

        val resources = db.resourceDao().getResources(projectId)
        assertEquals(2, resources.size)
        resources.forEach {
            assertEquals(0.0, it.currentUnit, 0.0)
            assertFalse(it.isCompleted)
            assertEquals("IMPORTED", it.origin)
        }
        val videos = db.resourceDao().getAllVideos()
        assertEquals(1, videos.size)
        assertEquals(0.0, videos.first().watchedMinutes, 0.0)
        assertFalse(videos.first().isCompleted)

        // Import must not create progress or history.
        assertTrue(db.sessionDao().getByProject(projectId).isEmpty())
        assertTrue(db.resourceDao().getAllProgress().isEmpty())
        assertTrue(db.syllabusDao().getAllProgress().isEmpty())

        val project = db.projectDao().getById(projectId)!!
        assertEquals("Sample Board", project.examAuthority)
        assertEquals("Officer", project.targetPost)
        assertEquals("https://example.com/n.pdf", project.notificationUrl)

        val importRecord = db.syllabusImportDao().getImports(projectId).first()
        assertEquals("INITIAL", importRecord.mode)
        assertEquals(2, importRecord.materialCount)
        assertTrue(importRecord.createdCount > 0)
    }

    @Test
    fun secondIdenticalImportIsUnchangedAndPreservesProgress() = runBlocking {
        val projectId = newProject()
        repo.commitImport(projectId, parse(importJson()), options(ImportMode.INITIAL))

        val topicBefore = db.syllabusDao().getTopics(projectId)
            .first { it.importedKey == "topic-1" }
        val importedNotesBefore = topicBefore.importedNotes
        db.syllabusDao().updateTopic(topicBefore.copy(notes = "my own note"))

        val resource = db.resourceDao().getResources(projectId)
            .first { it.importedKey == "res-video" }
        db.resourceDao().update(resource.copy(currentUnit = 12.0))
        val video = db.resourceDao().getAllVideos().first()
        db.resourceDao().updateVideo(video.copy(watchedMinutes = 7.0))

        db.sessionDao().insert(
            StudySessionEntity(
                projectId = projectId,
                subjectId = topicBefore.subjectId,
                topicId = topicBefore.id,
                date = "2026-03-01",
                actualMinutes = 45,
                clientId = "session-1",
                createdAt = 1,
            ),
        )
        val templateId = db.syllabusDao().insertTemplate(
            MasteryTemplateEntity(projectId = projectId, name = "Custom", createdAt = 1),
        )
        val stepId = db.syllabusDao().insertStep(
            MasteryStepEntity(templateId = templateId, name = "Learn", orderIndex = 0),
        )
        db.syllabusDao().upsertProgress(
            TopicMasteryProgressEntity(
                topicId = topicBefore.id,
                stepId = stepId,
                status = "DONE",
                updatedAt = 1,
            ),
        )
        db.resourceDao().insertProgress(
            ResourceProgressEntity(
                resourceId = resource.id,
                date = "2026-03-01",
                startUnit = 0.0,
                endUnit = 12.0,
                minutesSpent = 30,
                createdAt = 1,
            ),
        )

        val summary = repo.commitImport(
            projectId,
            parse(importJson()),
            options(ImportMode.FULL_UPDATE),
        )

        assertEquals(0, summary.phases.created)
        assertEquals(0, summary.subjects.created)
        assertEquals(0, summary.topics.created)
        assertEquals(0, summary.resources.created)
        assertEquals(0, summary.sources.created)
        assertEquals(0, summary.videos.created)
        assertEquals(0, summary.topics.updated)
        assertEquals(0, summary.resources.updated)
        assertEquals(0, summary.sources.updated)
        assertEquals(0, summary.videos.updated)

        assertEquals(2, db.syllabusDao().getTopics(projectId).size)
        assertEquals(2, db.resourceDao().getResources(projectId).size)
        assertEquals(1, db.syllabusSourceDao().getSources(projectId).size)
        assertEquals(1, db.resourceDao().getAllVideos().size)

        val topicAfter = db.syllabusDao().getTopics(projectId)
            .first { it.importedKey == "topic-1" }
        assertEquals("my own note", topicAfter.notes)
        assertEquals(importedNotesBefore, topicAfter.importedNotes)
        assertFalse(topicAfter.importedNotes.orEmpty().contains("\\n"))

        val resourceAfter = db.resourceDao().getResources(projectId)
            .first { it.importedKey == "res-video" }
        assertEquals(12.0, resourceAfter.currentUnit, 0.0)
        val videoAfter = db.resourceDao().getAllVideos().first()
        assertEquals(7.0, videoAfter.watchedMinutes, 0.0)

        assertEquals(45, db.sessionDao().getByProject(projectId).single().actualMinutes)
        assertEquals("DONE", db.syllabusDao().getAllProgress().single().status)
        assertEquals(1, db.resourceDao().getAllProgress().size)
    }

    @Test
    fun secondImportWithChangedSourceUpdatesInPlace() = runBlocking {
        val projectId = newProject()
        repo.commitImport(projectId, parse(importJson()), options(ImportMode.INITIAL))
        val before = db.syllabusSourceDao().getSources(projectId).single()
        assertEquals("Notification", before.title)

        // The AI rarely returns byte-identical sources; a changed title, URL and
        // reliability must update the same row instead of re-inserting its id.
        val summary = repo.commitImport(
            projectId,
            parse(
                importJson(
                    sourceTitle = "Official notification",
                    sourceUrl = "https://example.com/n2.pdf",
                    sourceReliability = "official",
                ),
            ),
            options(ImportMode.FULL_UPDATE),
        )

        assertEquals(0, summary.sources.created)
        assertEquals(1, summary.sources.updated)
        val sources = db.syllabusSourceDao().getSources(projectId)
        assertEquals(1, sources.size)
        val after = sources.single()
        assertEquals(before.id, after.id)
        assertEquals("Official notification", after.title)
        assertEquals("https://example.com/n2.pdf", after.url)
        assertEquals("official", after.reliability)
        // The rest of the import stays idempotent.
        assertEquals(2, db.syllabusDao().getTopics(projectId).size)
        assertEquals(2, db.resourceDao().getResources(projectId).size)
    }

    @Test
    fun thirdIdenticalImportKeepsCountsStable() = runBlocking {
        val projectId = newProject()
        repo.commitImport(projectId, parse(importJson()), options(ImportMode.INITIAL))

        val second = repo.commitImport(
            projectId,
            parse(importJson()),
            options(ImportMode.FULL_UPDATE),
        )
        val third = repo.commitImport(
            projectId,
            parse(importJson()),
            options(ImportMode.FULL_UPDATE),
        )

        listOf(second, third).forEach { summary ->
            assertEquals(0, summary.totalCreated)
            assertEquals(0, summary.totalUpdated)
            assertEquals(0, summary.totalSkipped)
            assertEquals(0, summary.totalSuperseded)
            assertTrue(summary.totalUnchanged > 0)
        }
        val history = db.syllabusImportDao().getImports(projectId)
        assertEquals(3, history.size)
        assertEquals(1, history.count { it.status == "committed" })
        assertEquals(2, history.count { it.status == "NO_CHANGES" })
        assertEquals(2, db.syllabusDao().getTopics(projectId).size)
        assertEquals(1, db.syllabusSourceDao().getSources(projectId).size)
    }

    @Test
    fun concurrentCommitCreatesOneImportRecord() = runBlocking {
        val projectId = newProject()
        val document = parse(importJson())

        val summaries = coroutineScope {
            (1..2).map {
                async(Dispatchers.Default) {
                    repo.commitImport(projectId, document, options(ImportMode.INITIAL))
                }
            }.awaitAll()
        }

        assertEquals(1, db.syllabusImportDao().getImports(projectId).size)
        assertEquals(2, db.syllabusDao().getTopics(projectId).size)
        assertEquals(1, db.syllabusSourceDao().getSources(projectId).size)
        assertEquals(summaries.first().importId, summaries.last().importId)
    }

    @Test
    fun removedTopicIsNeverDeletedAndOnlyArchivedOnExplicitFullUpdate() = runBlocking {
        val projectId = newProject()
        repo.commitImport(projectId, parse(importJson()), options(ImportMode.INITIAL))
        val subjectId = db.syllabusDao().getSubjects(projectId).first().id
        val manualId = db.syllabusDao().insertTopic(
            TopicEntity(
                projectId = projectId,
                subjectId = subjectId,
                name = "Manual topic",
                origin = "MANUAL",
                createdAt = 1,
            ),
        )

        // 1. FULL_UPDATE without the archive option keeps the removed topic active.
        repo.commitImport(
            projectId,
            parse(importJson(includeTopic2 = false)),
            options(ImportMode.FULL_UPDATE, archiveMissing = false),
        )
        assertTrue(topic(projectId, "topic-2").isActive)

        // 2. MATERIALS_ONLY with an empty stages array never archives anything,
        //    even if the caller passes archiveMissing.
        repo.commitImport(
            projectId,
            parse(
                importJson(includeStages = false, extraResource = true),
                knownReferences(projectId),
            ),
            options(ImportMode.MATERIALS_ONLY, archiveMissing = true),
        )
        assertTrue(topic(projectId, "topic-2").isActive)
        assertEquals(3, db.resourceDao().getResources(projectId).size)

        // 3. Explicit FULL_UPDATE + archive only deactivates IMPORTED records.
        val summary = repo.commitImport(
            projectId,
            parse(importJson(includeTopic2 = false)),
            options(ImportMode.FULL_UPDATE, archiveMissing = true),
        )
        assertFalse(topic(projectId, "topic-2").isActive)
        assertTrue(topic(projectId, "topic-1").isActive)
        assertTrue(db.syllabusDao().getTopic(manualId)!!.isActive)
        assertEquals(1, summary.topics.superseded)
        // Nothing is deleted: the archived imported topic and the manual topic stay.
        assertEquals(3, db.syllabusDao().getTopics(projectId).size)
    }

    @Test
    fun nullIncomingValuesAndUserEditsSurviveButDecisionsOverride() = runBlocking {
        val projectId = newProject()
        repo.commitImport(projectId, parse(importJson()), options(ImportMode.INITIAL))
        val before = topic(projectId, "topic-1")
        db.syllabusDao().updateTopic(
            before.copy(
                priority = 3,
                difficulty = "hard",
                notes = "user note",
                userEditedFields = "priority",
            ),
        )

        // Partial import omits priority/difficulty entirely.
        repo.commitImport(
            projectId,
            parse(importJson(topicFields = false)),
            options(ImportMode.FULL_UPDATE),
        )
        val afterPartial = topic(projectId, "topic-1")
        assertEquals(3, afterPartial.priority)
        assertEquals("hard", afterPartial.difficulty)
        assertEquals("user note", afterPartial.notes)

        // Explicit USE_INCOMING overrides the user edit; difficulty is imported
        // because it was not user-edited.
        repo.commitImport(
            projectId,
            parse(importJson()),
            ImportOptions(
                mode = ImportMode.FULL_UPDATE,
                regeneratePlan = false,
                decisions = mapOf(
                    "TOPIC:topic-1:priority" to ConflictChoice.USE_INCOMING,
                ),
            ),
        )
        val afterDecision = topic(projectId, "topic-1")
        assertEquals(1, afterDecision.priority)
        assertEquals("easy", afterDecision.difficulty)
        assertEquals("user note", afterDecision.notes)
    }

    @Test
    fun initialImportFromWelcomeShellReplacesPlaceholderAndCompletesSetup() = runBlocking {
        val projectId = repo.createProject(
            NewProjectDraft(
                name = "My exam",
                examName = "My exam",
                startDate = LocalDate.of(2026, 1, 1),
                endDate = LocalDate.of(2026, 4, 1),
                onboardingStep = 0,
            ),
        )
        assertEquals(0, db.projectDao().getById(projectId)!!.onboardingStep)

        val json = importJson().replace("\"examName\":\"Sample Exam\"", "\"examName\":\"Real Exam\"")
        repo.commitImport(projectId, parse(json), options(ImportMode.INITIAL))

        val project = db.projectDao().getById(projectId)!!
        assertEquals("Real Exam", project.name)
        assertEquals("Real Exam", project.examName)
        assertEquals("Sample Board", project.examAuthority)
        assertEquals("Officer", project.targetPost)
        assertEquals("https://example.com/n.pdf", project.notificationUrl)
        assertEquals(7, project.onboardingStep)
    }

    @Test
    fun abandoningAnUncommittedShellDeletesItButKeepsARealProject() = runBlocking {
        val shellId = repo.createProject(
            NewProjectDraft(
                name = "My exam",
                examName = "My exam",
                startDate = LocalDate.of(2026, 1, 1),
                endDate = LocalDate.of(2026, 4, 1),
                onboardingStep = 0,
            ),
        )
        assertTrue(repo.discardImportShell(shellId))
        assertNull(db.projectDao().getById(shellId))

        val realId = newProject()
        assertFalse(repo.discardImportShell(realId))
        assertNotNull(db.projectDao().getById(realId))
    }

    @Test
    fun materialsOnlyImportDoesNotRestructureExistingSyllabus() = runBlocking {
        val projectId = newProject()
        repo.commitImport(projectId, parse(importJson()), options(ImportMode.INITIAL))
        val topicsBefore = db.syllabusDao().getTopics(projectId)
        val subjectsBefore = db.syllabusDao().getSubjects(projectId)
        val phasesBefore = db.projectDao().getPhases(projectId)

        val document = parse(
            importJson(includeStages = false, extraResource = true),
            knownReferences(projectId),
        )
        val summary = repo.commitImport(
            projectId,
            document,
            options(ImportMode.MATERIALS_ONLY),
        )

        assertEquals(0, summary.topics.created)
        assertEquals(0, summary.subjects.created)
        assertEquals(0, summary.phases.created)
        assertEquals(
            "resources=${document.resources.map { it.resourceId to it.topicId }} " +
                "warnings=${summary.warnings} counts=${summary.resources}",
            1,
            summary.resources.created,
        )
        assertEquals(topicsBefore, db.syllabusDao().getTopics(projectId))
        assertEquals(subjectsBefore, db.syllabusDao().getSubjects(projectId))
        assertEquals(phasesBefore, db.projectDao().getPhases(projectId))
        assertNotNull(
            db.resourceDao().getResources(projectId).firstOrNull { it.importedKey == "res-extra" },
        )
    }

    private suspend fun topic(projectId: Long, key: String): TopicEntity =
        db.syllabusDao().getTopics(projectId).first { it.importedKey == key }
}
