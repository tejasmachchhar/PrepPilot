package com.preppilot.app.ui.screens

import android.content.Context
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.data.repo.NewProjectDraft
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.syllabusimport.ConflictChoice
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportStep
import com.preppilot.app.domain.syllabusimport.MaterialLink
import com.preppilot.app.domain.syllabusimport.SyllabusImportEditor
import com.preppilot.app.domain.syllabusimport.SyllabusImportResult
import com.preppilot.app.ui.viewModelFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
 * P4 wizard state tests on the real database.
 *
 * They drive the ViewModel directly: form → prompt → paste → commit, plus the
 * resume-after-restart path and the "parse failure keeps the text" rule.
 */
@RunWith(AndroidJUnit4::class)
class ImportWizardViewModelTest {

    private lateinit var context: Context
    private lateinit var db: PrepDatabase
    private lateinit var repo: PrepRepository
    private val dbName = "p4-wizard-test.db"
    private val store = ViewModelStore()
    private var vmCount = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
        db = Room.databaseBuilder(context, PrepDatabase::class.java, dbName).build()
        repo = PrepRepository(context, db, AppPreferences(context))
    }

    @After
    fun tearDown() {
        // Cancel the ViewModel scopes so no debounced write lands after close().
        store.clear()
        runBlocking { delay(300) }
        db.close()
        context.deleteDatabase(dbName)
    }

    private fun wizard(
        projectId: Long,
        mode: ImportMode = ImportMode.INITIAL,
        sessionId: Long = -1L,
    ): SyllabusImportViewModel {
        val factory = viewModelFactory {
            SyllabusImportViewModel(repo, projectId, mode, sessionId)
        }
        return ViewModelProvider(store, factory)
            .get("wizard-${vmCount++}", SyllabusImportViewModel::class.java)
    }

    private suspend fun awaitFreshWizard(vm: SyllabusImportViewModel) {
        awaitState(vm) { it.ready }
        if (vm.state.value.pendingResume != null) {
            vm.discardPendingAndStartNew()
        }
        awaitState(vm) { it.ready && it.sessionId != null && it.pendingResume == null }
    }

    private fun newProject(): Long = runBlocking {
        repo.createProject(
            NewProjectDraft(
                name = "Wizard test",
                examName = "Sample Exam",
                startDate = LocalDate.of(2026, 1, 1),
                endDate = LocalDate.of(2026, 12, 1),
            ),
        )
    }

    private suspend fun awaitState(
        vm: SyllabusImportViewModel,
        predicate: (ImportWizardUiState) -> Boolean,
    ): ImportWizardUiState = withTimeoutOrNull(15_000) { vm.state.first(predicate) }
        ?: error(
            "Timed out. step=${vm.state.value.step} doc=${vm.state.value.document != null} " +
                "ready=${vm.state.value.ready} sessionId=${vm.state.value.sessionId} " +
                "conflicts=${vm.state.value.conflicts.size} decisions=${vm.state.value.decisions} " +
                "summary=${vm.state.value.summary != null} message=${vm.state.value.message} " +
                "issues=${vm.state.value.issues.size} pending=${vm.state.value.pendingResume != null} " +
                "pendingProject=${vm.state.value.pendingResume?.projectId} " +
                "pendingMode=${vm.state.value.pendingResume?.mode} " +
                "pendingStatus=${vm.state.value.pendingResume?.status}",
        )

    private fun materialsJson(topic: String = "topic-1", includeStages: Boolean = false): String {
        val stages = if (includeStages) {
            """
            [
              {
                "stageId": "stage-1",
                "stageName": "Prelims",
                "sections": [
                  {
                    "sectionId": "subject-1",
                    "sectionName": "Quant",
                    "topics": [
                      {"topicId": "$topic", "topicName": "New topic", "estimatedHours": 3.0}
                    ]
                  }
                ]
              }
            ]
            """.trimIndent()
        } else {
            "[]"
        }
        return """
            {
              "schemaVersion": 2,
              "documentType": "preppilot-syllabus-import",
              "exam": {
                "examId": "exam-1",
                "examName": "Sample Exam",
                "sources": []
              },
              "stages": $stages,
              "resources": [
                {
                  "resourceId": "res-new",
                  "title": "New video",
                  "resourceType": "VIDEO",
                  "url": "https://example.com/new-video",
                  "topicId": "$topic",
                  "contentDurationMinutes": 30
                }
              ]
            }
        """.trimIndent()
    }

    private fun json(): String = """
        {
          "schemaVersion": 2,
          "documentType": "preppilot-syllabus-import",
          "exam": {
            "examId": "exam-1",
            "examName": "Sample Exam",
            "conductingBody": "Sample Board",
            "examYear": "2026",
            "targetPost": "Officer",
            "language": "English",
            "officialSourceAvailable": true,
            "sources": [
              {"sourceId": "S1", "title": "Notification", "sourceType": "official_notification"}
            ]
          },
          "stages": [
            {
              "stageId": "stage-1",
              "stageName": "Prelims",
              "examDate": "2026-08-01",
              "sections": [
                {
                  "sectionId": "subject-1",
                  "sectionName": "Quant",
                  "priority": 1,
                  "topics": [
                    {"topicId": "topic-1", "topicName": "Percentage", "priority": 1,
                     "estimatedHours": 4.0,
                     "subtopics": [{"subtopicId": "sub-1", "subtopicName": "Basics"}]},
                    {"topicId": "topic-2", "topicName": "Ratio", "priority": 2,
                     "estimatedHours": 5.0}
                  ]
                }
              ]
            }
          ],
          "resources": [
            {"resourceId": "res-video", "title": "Percentage lecture", "resourceType": "VIDEO",
             "url": "https://example.com/v", "topicId": "topic-1", "contentDurationMinutes": 60}
          ]
        }
    """.trimIndent()

    @Test
    fun formPromptAndPasteSurviveARestartAndCommitWritesEverything() = runBlocking {
        val projectId = newProject()

        val vm = wizard(projectId)
        awaitState(vm) { it.ready && it.sessionId != null }
        assertNull(vm.state.value.pendingResume)

        vm.updateDraft {
            it.copy(
                examName = "Sample Exam",
                examAuthority = "Sample Board",
                postApplied = "Officer",
                examYear = "2026",
                stageName = "Prelims",
            )
        }
        awaitState(vm) { it.draft.examAuthority == "Sample Board" }
        vm.generatePrompt()
        val prompted = awaitState(vm) { it.prompt.isNotBlank() && it.step == ImportStep.PROMPT }
        assertTrue(prompted.prompt.contains("PREPPILOT SYLLABUS RESEARCH PROMPT"))
        assertEquals("syllabus-research", prompted.promptTemplateId)
        assertEquals(2, prompted.promptTemplateVersion)

        // Let the debounced form write land, then simulate a fresh process.
        delay(900)
        val restored = wizard(projectId)
        val found = awaitState(restored) { it.ready }
        assertNotNull("an unfinished draft must be offered for resume", found.pendingResume)
        restored.resumePending()
        val resumed = awaitState(restored) { it.sessionId != null && it.prompt.isNotBlank() }
        assertEquals("Sample Board", resumed.draft.examAuthority)
        assertEquals("Officer", resumed.draft.postApplied)
        assertEquals(ImportStep.PROMPT, resumed.step)
        assertEquals(prompted.sessionId, resumed.sessionId)

        restored.setRaw(json())
        restored.parse()
        val parsed = awaitState(restored) {
            it.parseResult is SyllabusImportResult.Success || it.parseResult is SyllabusImportResult.Failure
        }
        assertTrue(
            (parsed.parseResult as? SyllabusImportResult.Failure)?.errors.toString(),
            parsed.parseResult is SyllabusImportResult.Success,
        )
        restored.goTo(ImportStep.REVIEW)
        awaitState(restored) { it.step == ImportStep.REVIEW }

        restored.commit()
        val committed = awaitState(restored) { it.summary != null }
        val summary = committed.summary!!
        assertEquals(ImportMode.INITIAL, summary.mode)
        assertEquals(1, summary.phases.created)
        assertEquals(1, summary.subjects.created)
        assertEquals(2, summary.topics.created)
        assertEquals(1, summary.subtopics.created)
        assertEquals(1, summary.resources.created)
        assertEquals(1, summary.sources.created)
        assertEquals(ImportStep.DONE, committed.step)

        val topics = db.syllabusDao().getTopics(projectId)
        assertEquals(2, topics.size)
        val resources = db.resourceDao().getResources(projectId)
        assertEquals(1, resources.size)
        assertEquals(0.0, resources.single().currentUnit, 0.0)
        assertFalse(resources.single().isCompleted)
        assertTrue(db.sessionDao().getByProject(projectId).isEmpty())
        assertTrue(db.syllabusDao().getAllProgress().isEmpty())

        // The committed session is no longer offered for resume.
        val after = wizard(projectId)
        val fresh = awaitState(after) { it.ready }
        assertNull(fresh.pendingResume)
    }

    @Test
    fun parseFailureKeepsThePastedTextAndWritesNothing() = runBlocking {
        val projectId = newProject()
        val vm = wizard(projectId)
        awaitState(vm) { it.ready && it.sessionId != null }
        vm.updateDraft { it.copy(examName = "Sample Exam") }
        vm.setRaw("This is not JSON at all.")
        vm.parse()
        val failed = awaitState(vm) {
            it.parseResult is SyllabusImportResult.Failure || it.parseResult is SyllabusImportResult.Success
        }
        assertTrue(failed.parseResult is SyllabusImportResult.Failure)
        assertEquals("This is not JSON at all.", failed.raw)
        assertNull(failed.document)
        assertTrue(db.syllabusDao().getTopics(projectId).isEmpty())
        assertTrue(db.syllabusDao().getSubjects(projectId).isEmpty())
        assertTrue(db.resourceDao().getResources(projectId).isEmpty())
    }


    @Test
    fun reviewEditsAndDecisionsSurviveRestartAndReachTheDatabase() = runBlocking {
        val projectId = newProject()

        // First import establishes existing records to conflict with.
        val seed = wizard(projectId)
        awaitState(seed) { it.ready && it.sessionId != null }
        seed.updateDraft { it.copy(examName = "Sample Exam") }
        seed.setRaw(json())
        seed.parse()
        awaitState(seed) { it.parseResult is SyllabusImportResult.Success }
        seed.commit()
        awaitState(seed) { it.summary != null }

        val changed = json().replace(
            "\"topicName\": \"Percentage\", \"priority\": 1",
            "\"topicName\": \"Percentage\", \"priority\": 2",
        )
        val vm = wizard(projectId, ImportMode.FULL_UPDATE)
        val loaded = awaitState(vm) { it.ready && it.sessionId != null }
        vm.updateDraft { it.copy(examName = "Sample Exam") }
        vm.setRaw(changed)
        vm.parse()
        awaitState(vm) { it.parseResult is SyllabusImportResult.Success }
        vm.goTo(ImportStep.REVIEW)
        val review = awaitState(vm) { it.step == ImportStep.REVIEW && it.conflicts.isNotEmpty() }
        assertTrue(
            "the incoming topic priority must conflict",
            review.conflicts.any { it.recordType == "TOPIC" && it.fieldName == "priority" },
        )

        // Edit the draft and choose "keep current" for the name; change hours.
        val topic = review.document!!.stages.single().sections.single().topics
            .first { it.topicId == "topic-1" }
        vm.editDocument(estimatedHours = "topic-1" to 9.0) { doc ->
            SyllabusImportEditor.updateTopic(
                doc,
                topic.copy(topicName = "Renamed in review", estimatedHours = 9.0),
            )
        }
        vm.setDecision("TOPIC:topic-1:name", ConflictChoice.KEEP_CURRENT)
        delay(900)

        // Process death and resume.
        val restored = wizard(projectId, ImportMode.FULL_UPDATE)
        val found = awaitState(restored) { it.ready }
        assertNotNull("the reviewed draft must be offered for resume", found.pendingResume)
        restored.resumePending()
        val resumed = awaitState(restored) { it.step == ImportStep.REVIEW && it.document != null }
        assertEquals(
            "Renamed in review",
            resumed.document!!.stages.single().sections.single().topics
                .first { it.topicId == "topic-1" }.topicName,
        )
        assertEquals(9.0, resumed.document!!.stages.single().sections.single().topics
            .first { it.topicId == "topic-1" }.estimatedHours!!, 0.0)
        assertEquals(
            ConflictChoice.KEEP_CURRENT,
            resumed.decisions["TOPIC:topic-1:name"],
        )
        assertEquals(
            "the parsed original must stay untouched",
            "Percentage",
            resumed.original!!.stages.single().sections.single().topics
                .first { it.topicId == "topic-1" }.topicName,
        )
        assertTrue(
            "a renamed matched topic must be recorded as a review edit",
            com.preppilot.app.domain.syllabusimport.ImportDraftDiff.changedRecordKeys(
                resumed.document!!,
                resumed.original,
            ).contains("TOPIC:topic-1"),
        )

        restored.commit()
        val committed = awaitState(restored) { it.summary != null }
        assertTrue(committed.summary!!.conflictsResolved >= 1)

        val stored = db.syllabusDao().getTopics(projectId).first { it.importedKey == "topic-1" }
        assertEquals("the explicit decision keeps the saved name", "Percentage", stored.name)
        assertEquals(
            "summary=${committed.summary} hours=${stored.estimatedHours} " +
                "topics=${db.syllabusDao().getTopics(projectId).map { it.name to it.priority }}",
            2,
            stored.priority,
        )
        assertEquals(9.0, stored.estimatedHours, 0.0)
    }

    @Test
    fun materialsOnlyPromptUsesTheExistingOutline() = runBlocking {
        val projectId = newProject()
        // Seed a syllabus through the commit engine first.
        val seed = wizard(projectId)
        awaitState(seed) { it.ready && it.sessionId != null }
        seed.updateDraft { it.copy(examName = "Sample Exam") }
        seed.setRaw(json())
        seed.parse()
        awaitState(seed) { it.parseResult is SyllabusImportResult.Success }
        seed.commit()
        awaitState(seed) { it.summary != null }

        val materials = wizard(projectId, ImportMode.MATERIALS_ONLY)
        awaitState(materials) { it.ready && it.sessionId != null }
        materials.updateDraft { it.copy(examName = "Sample Exam") }
        materials.generatePrompt()
        val prompted = awaitState(materials) { it.prompt.isNotBlank() }
        assertEquals("learning-materials", prompted.promptTemplateId)
        assertTrue(prompted.prompt.contains("Do NOT re-invent"))
        assertTrue(prompted.prompt.contains("topic-1"))
        assertTrue(prompted.prompt.contains("stage-1"))
    }
    @Test
    fun materialsOnlyAddsUncoveredLinksWithoutTouchingTopics() = runBlocking {
        val projectId = newProject()
        val seed = wizard(projectId)
        awaitState(seed) { it.ready && it.sessionId != null }
        seed.updateDraft { it.copy(examName = "Sample Exam") }
        seed.setRaw(json())
        seed.parse()
        awaitState(seed) { it.parseResult is SyllabusImportResult.Success }
        seed.commit()
        awaitState(seed) { it.summary != null }
        val topicsBefore = db.syllabusDao().getTopics(projectId).size
        val resourcesBefore = db.resourceDao().getResources(projectId).size

        val vm = wizard(projectId, ImportMode.MATERIALS_ONLY)
        awaitState(vm) { it.ready && it.sessionId != null }
        vm.updateDraft {
            it.copy(
                examName = "Sample Exam",
                materialLinks = listOf(
                    MaterialLink(url = "https://example.com/new-video", label = "New video"),
                    MaterialLink(url = "https://youtu.be/user-lecture", label = "My lecture"),
                ),
            )
        }
        vm.setRaw(materialsJson())
        vm.parse()
        val parsed = awaitState(vm) { it.parseResult is SyllabusImportResult.Success }
        assertEquals(1, parsed.coverage.missing.size)
        assertTrue("materials-only references must not block", parsed.blockingIssues.isEmpty())

        vm.addCoverageMaterials()
        val fixed = awaitState(vm) { it.coverage.missing.isEmpty() }
        assertTrue("materials-only review can commit", fixed.canCommit)
        assertEquals(2, fixed.document!!.resources.size)

        vm.commit()
        val committed = awaitState(vm) { it.summary != null }
        assertEquals(
            "stages: [] never changes the syllabus",
            topicsBefore,
            db.syllabusDao().getTopics(projectId).size,
        )
        assertTrue(committed.summary!!.topics.created == 0)
        assertEquals(
            "both the AI material and the user link are saved",
            resourcesBefore + 2,
            db.resourceDao().getResources(projectId).size,
        )
        val stored = db.resourceDao().getResources(projectId)
        assertTrue(stored.any { it.importedKey == "res-new" })
        assertTrue(stored.any { it.title == "My lecture" && it.origin == "IMPORTED" })
    }

    @Test
    fun materialsOnlyNewTopicsNeedAnExplicitOptIn() = runBlocking {
        val projectId = newProject()
        val seed = wizard(projectId)
        awaitState(seed) { it.ready && it.sessionId != null }
        seed.updateDraft { it.copy(examName = "Sample Exam") }
        seed.setRaw(json())
        seed.parse()
        awaitState(seed) { it.parseResult is SyllabusImportResult.Success }
        seed.commit()
        awaitState(seed) { it.summary != null }
        val topicsBefore = db.syllabusDao().getTopics(projectId).size

        // Off (default): the response's new topic is ignored.
        val off = wizard(projectId, ImportMode.MATERIALS_ONLY)
        awaitState(off) { it.ready && it.sessionId != null }
        off.updateDraft { it.copy(examName = "Sample Exam") }
        off.setRaw(materialsJson(topic = "topic-new", includeStages = true))
        off.parse()
        val parsed = awaitState(off) { it.parseResult is SyllabusImportResult.Success }
        assertFalse(parsed.includeNewTopics)
        // The unknown topic makes the material parent dangling, so it is skipped.
        assertEquals(topicsBefore, db.syllabusDao().getTopics(projectId).size)
        off.commit()
        awaitState(off) { it.summary != null }
        assertEquals(topicsBefore, db.syllabusDao().getTopics(projectId).size)
        assertTrue(db.syllabusDao().getTopics(projectId).none { it.importedKey == "topic-new" })

        // On: the new topic is created.
        val on = wizard(projectId, ImportMode.MATERIALS_ONLY)
        awaitState(on) { it.ready && it.sessionId != null }
        on.updateDraft { it.copy(examName = "Sample Exam") }
        on.setRaw(materialsJson(topic = "topic-new", includeStages = true))
        on.parse()
        awaitState(on) { it.parseResult is SyllabusImportResult.Success }
        on.setIncludeNewTopics(true)
        val optedIn = awaitState(on) { it.includeNewTopics }
        assertTrue(optedIn.canCommit)
        on.commit()
        awaitState(on) { it.summary != null }
        assertEquals(topicsBefore + 1, db.syllabusDao().getTopics(projectId).size)
        assertTrue(db.syllabusDao().getTopics(projectId).any { it.importedKey == "topic-new" })
    }
    @Test
    fun twoMaterialsImportsDoNotDuplicateAnything() = runBlocking {
        val projectId = newProject()
        val seed = wizard(projectId)
        awaitState(seed) { it.ready && it.sessionId != null }
        seed.updateDraft { it.copy(examName = "Sample Exam") }
        seed.setRaw(json())
        seed.parse()
        awaitState(seed) { it.parseResult is SyllabusImportResult.Success }
        seed.commit()
        awaitState(seed) { it.summary != null }

        suspend fun importMaterials(): Unit {
            val vm = wizard(projectId, ImportMode.MATERIALS_ONLY)
            awaitState(vm) { it.ready && it.sessionId != null }
            vm.updateDraft { it.copy(examName = "Sample Exam") }
            vm.setRaw(materialsJson())
            vm.parse()
            awaitState(vm) { it.parseResult is SyllabusImportResult.Success }
            vm.commit()
            awaitState(vm) { it.summary != null }
        }

        importMaterials()
        val topics = db.syllabusDao().getTopics(projectId).size
        val resources = db.resourceDao().getResources(projectId).size
        val sources = db.syllabusSourceDao().getSources(projectId).size

        importMaterials()
        assertEquals(topics, db.syllabusDao().getTopics(projectId).size)
        assertEquals(resources, db.resourceDao().getResources(projectId).size)
        assertEquals(sources, db.syllabusSourceDao().getSources(projectId).size)
        assertEquals(
            "the same material key is stored once",
            1,
            db.resourceDao().getResources(projectId).count { it.importedKey == "res-new" },
        )
    }
    @Test
    fun doubleCommitCreatesOneImportRecord() = runBlocking {
        val projectId = newProject()
        val vm = wizard(projectId)
        awaitState(vm) { it.ready && it.sessionId != null }
        vm.updateDraft { it.copy(examName = "Sample Exam") }
        vm.setRaw(json())
        vm.parse()
        awaitState(vm) { it.parseResult is SyllabusImportResult.Success }
        vm.goTo(ImportStep.REVIEW)
        awaitState(vm) { it.step == ImportStep.REVIEW }

        // Two taps in the same frame: the second must be a no-op.
        vm.commit()
        vm.commit()
        val done = awaitState(vm) { it.summary != null }
        assertEquals(CommitState.AlreadyCommitted, done.commitState)
        delay(700)

        assertEquals(1, db.syllabusImportDao().getImports(projectId).size)
        assertEquals(2, db.syllabusDao().getTopics(projectId).size)
        assertTrue(db.sessionDao().getByProject(projectId).isEmpty())
    }

    @Test
    fun commitReasonNamesBlockingIssues() = runBlocking {
        val projectId = newProject()
        val vm = wizard(projectId)
        awaitState(vm) { it.ready && it.sessionId != null }
        vm.updateDraft { it.copy(examName = "Sample Exam") }
        vm.setRaw(json())
        vm.parse()
        awaitState(vm) { it.parseResult is SyllabusImportResult.Success }
        // The parser rejects a blank exam name, so blank it in review the same
        // way the user would; validation must then block the commit.
        vm.editDocument { doc ->
            SyllabusImportEditor.updateExam(doc, doc.exam.copy(examName = ""))
        }
        val parsed = awaitState(vm) { it.blockingIssues.isNotEmpty() }
        assertTrue("the missing exam name must block", parsed.blockingIssues.isNotEmpty())
        assertEquals(CommitState.BlockingIssues, parsed.commitState)
        assertFalse(parsed.canCommit)

        // A programmatic commit still refuses to write.
        vm.commit()
        delay(300)
        assertNull(vm.state.value.summary)
        assertTrue(db.syllabusImportDao().getImports(projectId).isEmpty())
    }
    @Test
    fun repeatImportPreviewSaysAlreadyUpToDate() = runBlocking {
        val projectId = newProject()
        val seed = wizard(projectId)
        awaitFreshWizard(seed)
        seed.updateDraft { it.copy(examName = "Sample Exam") }
        seed.setRaw(json())
        seed.parse()
        awaitState(seed) { it.parseResult is SyllabusImportResult.Success }
        seed.commit()
        awaitState(seed) { it.summary != null }

        val repeat = wizard(projectId, ImportMode.FULL_UPDATE)
        awaitFreshWizard(repeat)
        repeat.updateDraft { it.copy(examName = "Sample Exam") }
        repeat.setRaw(json())
        repeat.parse()
        awaitState(repeat) { it.parseResult is SyllabusImportResult.Success }
        repeat.goTo(ImportStep.REVIEW)
        val review = awaitState(repeat) { it.step == ImportStep.REVIEW && it.preview != null }
        val preview = review.preview!!
        assertEquals(0, preview.created)
        assertEquals(0, preview.updated)
        assertFalse("a byte-identical repeat has nothing to do", preview.hasChanges)
        assertTrue(preview.unchanged > 0)

        // A reworded source must preview as an update, not a new record.
        val changed = wizard(projectId, ImportMode.FULL_UPDATE)
        awaitFreshWizard(changed)
        changed.updateDraft { it.copy(examName = "Sample Exam") }
        changed.setRaw(json().replace("\"title\": \"Notification\"", "\"title\": \"Official notification\""))
        changed.parse()
        awaitState(changed) { it.parseResult is SyllabusImportResult.Success }
        changed.goTo(ImportStep.REVIEW)
        val changedReview = awaitState(changed) { it.preview != null }
        assertEquals(0, changedReview.preview!!.created)
        assertEquals(1, changedReview.preview!!.updated)
        assertTrue(changedReview.preview!!.hasChanges)
    }
}
