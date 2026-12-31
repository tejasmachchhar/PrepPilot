package com.preppilot.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMcqTarget
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanPart
import com.preppilot.app.domain.aiplan.GuidedPlanPattern
import com.preppilot.app.domain.aiplan.GuidedPlanReplyFormat
import com.preppilot.app.domain.aiplan.GuidedPlanReview
import com.preppilot.app.domain.aiplan.GuidedPlanTopic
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
 * Guided AI Plan repository integration: single-transaction commit, idempotency
 * by fingerprint, rollback on validation failure and cascade on project delete.
 */
@RunWith(AndroidJUnit4::class)
class GuidedPlanImportTest {

    private lateinit var context: Context
    private lateinit var db: PrepDatabase
    private lateinit var repo: PrepRepository
    private val dbName = "guided-plan-import-test.db"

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

    private fun document() = GuidedPlanDocument(
        plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 2),
        exam = GuidedPlanExam(
            name = "Technical Assistant",
            post = "Class-3",
            conductingBody = "GSSSB",
        ),
        pattern = GuidedPlanPattern(
            totalQuestions = 100,
            totalMarks = 100.0,
            durationMinutes = 120,
            negativeMarking = 0.25,
            parts = listOf(
                GuidedPlanPart(
                    id = "part-a",
                    name = "Part A",
                    questions = 50,
                    marks = 50.0,
                    qualifyingPercent = 40.0,
                ),
                GuidedPlanPart(id = "part-b", name = "Part B", questions = 50, marks = 50.0),
            ),
        ),
        topics = listOf(
            GuidedPlanTopic(
                id = "t1",
                part = "B",
                section = "Maths",
                name = "Percentage",
                priority = 1,
                mcqTarget = 35,
                estimatedHours = 6.0,
            ),
            GuidedPlanTopic(
                id = "t2",
                part = "A",
                section = "General",
                name = "Grammar",
                priority = 2,
            ),
        ),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = "2026-01-01",
                technicalTopic = "Percentage",
                partATopic = "Grammar",
                mcqTarget = GuidedPlanMcqTarget(35, 15),
                technicalTopicIds = listOf("t1"),
            ),
            GuidedPlanDay(
                day = 2,
                date = "2026-01-02",
                technicalTopic = "Revision",
                partATopic = "Current Affairs",
                kind = "mock",
                mockNumber = 1,
            ),
        ),
        mocks = listOf(
            GuidedPlanMock(
                number = 1,
                day = 2,
                date = "2026-01-02",
                purpose = "Full mock",
                partAMarks = 20.0,
                partBMarks = 40.0,
            ),
        ),
        checklist = listOf("Revise formulas"),
    )

    private fun review(doc: GuidedPlanDocument = document()) = GuidedPlanReview(
        intake = GuidedPlanIntake(
            examName = "Technical Assistant",
            conductingBody = "GSSSB",
            startDate = LocalDate.of(2026, 1, 1),
            sourceLink = "https://example.com/notification",
        ),
        document = doc,
        sourceFormat = GuidedPlanReplyFormat.APPENDIX,
        warnings = listOf("Test warning"),
        promptTemplateId = "guided-plan-v1",
        promptTemplateVersion = 1,
        rawReply = "raw AI reply",
    )

    @Test
    fun commitCreatesProjectPhaseSyllabusAndPlanAtomically() = runBlocking {
        val result = repo.importGuidedPlan(review())

        assertTrue(result.created)
        assertEquals(64, result.fingerprint.length)
        val projectId = result.projectId
        val project = db.projectDao().getById(projectId)
        assertNotNull(project)
        assertEquals(7, project!!.onboardingStep)
        assertEquals("GSSSB", project.examAuthority)
        assertEquals("Class-3", project.targetPost)
        assertEquals("https://example.com/notification", project.notificationUrl)
        assertEquals("2026-01-01", project.startDate)
        assertEquals("2026-01-02", project.endDate)

        val phases = db.projectDao().getPhases(projectId)
        assertEquals(1, phases.size)
        val phase = phases.single()
        assertEquals("gp:phase:1", phase.importedKey)
        assertEquals(100, phase.totalQuestions)
        assertEquals(100.0, phase.maxMarks, 0.0)
        assertEquals(120, phase.durationMinutes)
        assertEquals(0.25, phase.negativeMarking, 0.0)
        assertTrue(phase.sectionsJson.contains("qualifyingPercent"))

        val subjects = db.syllabusDao().getSubjects(projectId)
        assertEquals(2, subjects.size)
        assertTrue(subjects.all { it.importedKey!!.startsWith("gp:subject:") })
        val topics = db.syllabusDao().getAllTopicsForProject(projectId)
        assertEquals(2, topics.size)
        assertTrue(topics.all { it.importedKey!!.startsWith("gp:topic:") })
        val percentage = topics.first { it.name == "Percentage" }
        assertEquals(35, percentage.targetQuestionCount)
        assertEquals(1, percentage.priority)

        val saved = repo.guidedPlan(projectId)
        assertNotNull(saved)
        assertEquals(result.guidedPlanId, saved!!.id)
        assertEquals(result.fingerprint, saved.fingerprint)
        assertEquals("APPENDIX", saved.sourceFormat)
        assertEquals("guided-plan-v1", saved.promptTemplateId)
        assertEquals(1, saved.promptTemplateVersion)
        assertEquals("raw AI reply", saved.sourceReply)
        assertTrue(saved.warningsJson.contains("Test warning"))
        val decoded = GuidedPlanDocumentCodec.decode(saved.documentJson)
        assertEquals(document(), decoded)

        // No availability profile, plan blocks, sessions, mocks or mastery rows.
        assertNull(db.availabilityDao().getProfile(projectId))
        assertTrue(db.planDao().getBlocksInRange(projectId, "2026-01-01", "2026-12-31").isEmpty())
        assertTrue(db.sessionDao().getByProject(projectId).isEmpty())
        assertTrue(db.mockDao().getMocks(projectId).isEmpty())
        assertTrue(db.syllabusDao().getAllProgress().isEmpty())
    }

    @Test
    fun repeatedImportWithSameFingerprintIsIdempotent() = runBlocking {
        val first = repo.importGuidedPlan(review())
        val second = repo.importGuidedPlan(review())

        assertTrue(first.created)
        assertFalse(second.created)
        assertEquals(first.projectId, second.projectId)
        assertEquals(first.guidedPlanId, second.guidedPlanId)
        assertEquals(1, db.projectDao().getAll().size)
        assertEquals(1, db.guidedPlanDao().getAll().size)
    }

    @Test
    fun concurrentImportsCreateOnlyOneProject() = runBlocking {
        val results = coroutineScope {
            List(4) { async { repo.importGuidedPlan(review()) } }.awaitAll()
        }
        assertEquals(1, results.count { it.created })
        assertEquals(1, results.map { it.projectId }.distinct().size)
        assertEquals(1, db.projectDao().getAll().size)
        assertEquals(1, db.guidedPlanDao().getAll().size)
    }

    @Test
    fun invalidDocumentRollsBackAndCreatesNothing() = runBlocking {
        val invalid = document().copy(
            plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 5),
        )
        val failed = runCatching { repo.importGuidedPlan(review(invalid)) }
        assertTrue(failed.isFailure)
        assertTrue(db.projectDao().getAll().isEmpty())
        assertTrue(db.guidedPlanDao().getAll().isEmpty())
        assertTrue(db.syllabusDao().getAllTopicsForProject(1).isEmpty())
    }

    @Test
    fun deletingProjectCascadesGuidedPlanPhaseAndSyllabus() = runBlocking {
        val result = repo.importGuidedPlan(review())
        repo.deleteProject(result.projectId)

        assertNull(db.projectDao().getById(result.projectId))
        assertNull(db.guidedPlanDao().getGuidedPlan(result.projectId))
        assertTrue(db.guidedPlanDao().getAll().isEmpty())
        assertTrue(db.projectDao().getPhases(result.projectId).isEmpty())
        assertTrue(db.syllabusDao().getSubjects(result.projectId).isEmpty())
        assertTrue(db.syllabusDao().getAllTopicsForProject(result.projectId).isEmpty())
    }
}
