package com.preppilot.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.domain.MockEngine
import com.preppilot.app.domain.aiplan.GuidedMockCounts
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMcqTarget
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanPart
import com.preppilot.app.domain.aiplan.GuidedPlanPattern
import com.preppilot.app.domain.aiplan.GuidedPlanReplyFormat
import com.preppilot.app.domain.aiplan.GuidedPlanReview
import com.preppilot.app.domain.aiplan.GuidedPlanRevisionItem
import com.preppilot.app.domain.aiplan.GuidedPlanTopic
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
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

@RunWith(AndroidJUnit4::class)
class GuidedTrackerRepositoryTest {

    private lateinit var context: Context
    private lateinit var db: PrepDatabase
    private lateinit var repo: PrepRepository
    private val dbName = "guided-tracker-repo-test.db"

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

    private fun document(negativeMarking: Double? = 0.25, extraText: String = "") = GuidedPlanDocument(
        plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 2),
        exam = GuidedPlanExam(name = "Technical Assistant$extraText", post = "Class-3", conductingBody = "GSSSB"),
        pattern = GuidedPlanPattern(
            totalQuestions = 90,
            totalMarks = 210.0,
            durationMinutes = 120,
            negativeMarking = negativeMarking,
            parts = listOf(
                GuidedPlanPart(
                    id = "part-a",
                    name = "Part A",
                    questions = 30,
                    marks = 90.0,
                    qualifyingPercent = 40.0,
                    targetMinMarks = 50.0,
                ),
                GuidedPlanPart(
                    id = "part-b",
                    name = "Part B",
                    questions = 60,
                    marks = 120.0,
                    qualifyingMarks = 50.0,
                    targetMinMarks = 60.0,
                ),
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
        revisionCycle = listOf(
            GuidedPlanRevisionItem(0, "Same day", "Recall"),
            GuidedPlanRevisionItem(1, "Day 1", "Recall"),
        ),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = "2026-01-01",
                technicalTopic = "Percentage",
                technicalTopicIds = listOf("t1"),
                partATopic = "Grammar",
                mcqTarget = GuidedPlanMcqTarget(35, 15),
                kind = "study",
            ),
            GuidedPlanDay(
                day = 2,
                date = "2026-01-02",
                technicalTopic = "Lazy Technical Topic",
                partATopic = "Lazy Part A Topic",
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
        checklist = listOf("Revise formulas", "Solve 20 MCQs"),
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
        rawReply = "raw AI reply",
    )

    @Test
    fun technicalTickPreservesOriginalDateUntickClearsDateAndRevisionsAndPartAIsIndependent() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId

        repo.setGuidedTechnicalDone(projectId, 1, true, LocalDate.of(2026, 1, 1))
        var progress = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertTrue(progress.technicalDone)
        assertEquals("2026-01-01", progress.technicalDoneOn)
        assertFalse(progress.partADone)

        // Repeated true keeps the original completion date.
        repo.setGuidedTechnicalDone(projectId, 1, true, LocalDate.of(2026, 1, 5))
        progress = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertEquals("2026-01-01", progress.technicalDoneOn)

        repo.markGuidedRevision(projectId, 1, 0, GuidedRevisionStatus.DONE, LocalDate.of(2026, 1, 1))
        repo.markGuidedRevision(projectId, 1, 1, GuidedRevisionStatus.SKIPPED, LocalDate.of(2026, 1, 2))
        assertEquals(2, db.guidedTrackerDao().getRevisionCompletions(projectId).size)

        // Part A ticks do not touch technical or revisions.
        repo.setGuidedPartADone(projectId, 1, true, LocalDate.of(2026, 1, 2))
        repo.setGuidedPartADone(projectId, 1, true, LocalDate.of(2026, 1, 9))
        progress = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertEquals("2026-01-02", progress.partADoneOn)
        assertEquals("2026-01-01", progress.technicalDoneOn)
        assertEquals(2, db.guidedTrackerDao().getRevisionCompletions(projectId).size)

        // Unticking technical clears its date and all revision completions.
        repo.setGuidedTechnicalDone(projectId, 1, false, LocalDate.of(2026, 1, 3))
        progress = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertFalse(progress.technicalDone)
        assertNull(progress.technicalDoneOn)
        assertTrue(progress.partADone)
        assertTrue(db.guidedTrackerDao().getRevisionCompletions(projectId).isEmpty())

        // Part A untick leaves technical state untouched.
        repo.setGuidedPartADone(projectId, 1, false, LocalDate.of(2026, 1, 4))
        progress = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertFalse(progress.partADone)
        assertNull(progress.partADoneOn)
    }

    @Test
    fun markRevisionUppercasesAndReplacesAndClearRemoves() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId
        repo.markGuidedRevision(projectId, 1, 0, "done", LocalDate.of(2026, 1, 1))
        repo.markGuidedRevision(projectId, 1, 0, GuidedRevisionStatus.SKIPPED, LocalDate.of(2026, 1, 2))
        val rows = db.guidedTrackerDao().getRevisionCompletions(projectId)
        assertEquals(1, rows.size)
        assertEquals("SKIPPED", rows.single().status)
        assertEquals("2026-01-02", rows.single().completedOn)

        repo.clearGuidedRevision(projectId, 1, 0)
        assertTrue(db.guidedTrackerDao().getRevisionCompletions(projectId).isEmpty())
    }

    @Test
    fun checklistPadsJsonAndIgnoresOutOfRange() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId
        repo.setGuidedChecklistItem(projectId, 1, 1, true, checklistSize = 3)
        var row = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertEquals("[false,true,false]", row.checklistJson)

        // Out-of-range or zero size are ignored.
        repo.setGuidedChecklistItem(projectId, 1, 5, true, checklistSize = 3)
        repo.setGuidedChecklistItem(projectId, 1, -1, true, checklistSize = 3)
        repo.setGuidedChecklistItem(projectId, 1, 0, true, checklistSize = 0)
        row = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertEquals("[false,true,false]", row.checklistJson)

        // Index 2 is out of range for size 2 and is ignored.
        repo.setGuidedChecklistItem(projectId, 1, 2, true, checklistSize = 2)
        row = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertEquals("[false,true,false]", row.checklistJson)

        // Shrinking to 2 keeps the first two entries.
        repo.setGuidedChecklistItem(projectId, 1, 1, false, checklistSize = 2)
        row = db.guidedTrackerDao().getDayProgressFor(projectId, 1)!!
        assertEquals("[false,false]", row.checklistJson)
    }

    @Test
    fun resolvePracticeTargetUsesAppendixThenLazyTopicsDeduplicated() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId
        val topicsBefore = db.syllabusDao().getAllTopicsForProject(projectId)
        assertEquals(2, topicsBefore.size)

        // Appendix technical topic by id resolves without creating anything.
        val technical = repo.resolveGuidedPracticeTarget(projectId, 1, GuidedPracticePart.TECHNICAL)
        assertFalse(technical.created)
        assertEquals("Percentage", technical.topicName)
        assertEquals("gp:topic:t1", db.syllabusDao().getAllTopicsForProject(projectId).first { it.id == technical.topicId }.importedKey)

        // Appendix Part A topic by name resolves without creating anything.
        val partA = repo.resolveGuidedPracticeTarget(projectId, 1, GuidedPracticePart.PART_A)
        assertFalse(partA.created)
        assertEquals("Grammar", partA.topicName)

        // Lazy day 2 technical topic creates once and is reused on later calls.
        val lazyTech = repo.resolveGuidedPracticeTarget(projectId, 2, GuidedPracticePart.TECHNICAL)
        assertTrue(lazyTech.created)
        assertEquals("Lazy Technical Topic", lazyTech.topicName)
        val lazyTechTopic = db.syllabusDao().getAllTopicsForProject(projectId).first { it.id == lazyTech.topicId }
        assertEquals("gp:day:lazy-technical-topic", lazyTechTopic.importedKey)
        assertEquals(2, lazyTechTopic.priority)
        assertNull(lazyTechTopic.targetQuestionCount)
        assertEquals(0.0, lazyTechTopic.estimatedHours, 0.0)
        assertEquals("IMPORTED", lazyTechTopic.origin)
        val otherSubject = db.syllabusDao().getSubjects(projectId).first { it.id == lazyTech.subjectId }
        assertEquals("gp:subject:other-technical", otherSubject.importedKey)
        assertEquals("Other technical topics", otherSubject.name)
        assertEquals("IMPORTED", otherSubject.origin)
        val sameTech = repo.resolveGuidedPracticeTarget(projectId, 2, GuidedPracticePart.TECHNICAL)
        assertFalse(sameTech.created)
        assertEquals(lazyTech.topicId, sameTech.topicId)

        // Lazy Part A topic creates once under Part A daily practice.
        val lazyPartA = repo.resolveGuidedPracticeTarget(projectId, 2, GuidedPracticePart.PART_A)
        assertTrue(lazyPartA.created)
        assertEquals("Lazy Part A Topic", lazyPartA.topicName)
        val lazyPartATopic = db.syllabusDao().getAllTopicsForProject(projectId).first { it.id == lazyPartA.topicId }
        assertEquals("gp:parta:lazy-part-a-topic", lazyPartATopic.importedKey)
        assertEquals("IMPORTED", lazyPartATopic.origin)
        val dailySubject = db.syllabusDao().getSubjects(projectId).first { it.id == lazyPartA.subjectId }
        assertEquals("gp:subject:part-a-daily", dailySubject.importedKey)
        assertEquals("Part A – Daily Practice", dailySubject.name)
        val samePartA = repo.resolveGuidedPracticeTarget(projectId, 2, GuidedPracticePart.PART_A)
        assertFalse(samePartA.created)
        assertEquals(lazyPartA.topicId, samePartA.topicId)

        // No duplicate subject/topic rows were created.
        assertEquals(2, db.syllabusDao().getAllTopicsForProject(projectId).count { it.importedKey!!.startsWith("gp:day:") || it.importedKey!!.startsWith("gp:parta:") })
        assertEquals(1, db.syllabusDao().getSubjects(projectId).count { it.importedKey == "gp:subject:other-technical" })
        assertEquals(1, db.syllabusDao().getSubjects(projectId).count { it.importedKey == "gp:subject:part-a-daily" })
    }

    @Test
    fun logPracticeSessionIsManualAndClientIdDedupesAndCountsStayInSessions() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId
        val target = repo.resolveGuidedPracticeTarget(projectId, 1, GuidedPracticePart.TECHNICAL)
        val session = NewSession(
            projectId = projectId,
            subjectId = target.subjectId,
            topicId = target.topicId,
            date = LocalDate.of(2026, 1, 1),
            plannedMinutes = 0,
            actualMinutes = 30,
            notes = "Guided plan Day 1 – Technical",
            questionsAttempted = 10,
            questionsCorrect = 7,
            questionsIncorrect = 2,
            source = "MANUAL",
            clientId = "client-1",
        )
        val first = repo.logSession(session)
        assertFalse(first.duplicate)
        val second = repo.logSession(session.copy(actualMinutes = 99))
        assertTrue(second.duplicate)
        assertEquals(first.sessionId, second.sessionId)

        val sessions = db.sessionDao().getByProject(projectId)
        assertEquals(1, sessions.size)
        assertEquals("MANUAL", sessions.single().source)
        assertEquals(30, sessions.single().actualMinutes)
        assertEquals(10, sessions.single().questionsAttempted)
        assertEquals(7, sessions.single().questionsCorrect)
        assertEquals(2, sessions.single().questionsIncorrect)
        assertEquals("client-1", sessions.single().clientId)

        // Ticking done is never automatic from logging.
        assertNull(db.guidedTrackerDao().getDayProgressFor(projectId, 1))
    }

    @Test
    fun countsMockCreatesAndReusesLinkedMockAndSectionsThenDeleteOnlyRemovesLinked() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId
        // An unrelated manual mock must survive delete.
        val unrelatedId = db.mockDao().insertMock(
            com.preppilot.app.data.db.MockTestEntity(
                projectId = projectId,
                name = "My own mock",
                date = "2026-01-02",
                importedKey = "manual:mock",
            ),
        )

        val input = GuidedMockResultInput(
            partACounts = GuidedMockCounts(20, 4),
            partBCounts = GuidedMockCounts(40, 10),
            takenOn = LocalDate.of(2026, 1, 2),
            notes = "first try",
        )
        repo.saveGuidedMockResult(projectId, 1, input)

        val result = db.guidedTrackerDao().getMockResult(projectId, 1)!!
        assertNotNull(result.linkedMockId)
        assertEquals(59.0, result.partAMarks!!, 0.001)
        assertEquals(77.5, result.partBMarks!!, 0.001)
        assertEquals(136.5, result.totalMarks!!, 0.001)
        assertEquals("first try", result.notes)
        assertTrue(result.scoresJson.contains("\"correct\":20"))

        val mockId = result.linkedMockId!!
        val mock = db.mockDao().getMock(mockId)!!
        assertEquals("gp:mock:1", mock.importedKey)
        assertTrue(mock.name.contains("Guided Mock 1"))
        assertTrue(mock.name.contains("Full mock"))
        assertEquals("2026-01-02", mock.date)
        assertEquals("Full mock", mock.testType)
        assertEquals(90, mock.totalQuestions)
        assertEquals(60, mock.correct)
        assertEquals(14, mock.incorrect)
        assertEquals(16, mock.unattempted)
        assertEquals(210.0, mock.maxMarks, 0.001)
        assertEquals(0.25, mock.negativeMarking, 0.001)
        assertEquals(120, mock.durationMinutes)
        assertEquals("first try", mock.notes)
        val sections = db.mockDao().getSections(mockId)
        assertEquals(2, sections.size)
        assertEquals("Part A", sections[0].sectionName)
        assertEquals("Part B", sections[1].sectionName)
        assertEquals(listOf(0, 1), sections.map { it.orderIndex })
        assertEquals(30, sections[0].correct + sections[0].incorrect + sections[0].unattempted)
        assertTrue(MockEngine.validate(mock, sections).isEmpty())
        assertNotNull(mock.phaseId)
        val phase = db.projectDao().getPhases(projectId).single()
        assertEquals(phase.id, mock.phaseId)

        // Re-save edits the same linked mock and keeps one guided result row.
        val edited = GuidedMockResultInput(
            partACounts = GuidedMockCounts(25, 2),
            partBCounts = GuidedMockCounts(50, 5),
            takenOn = LocalDate.of(2026, 1, 3),
            notes = "better",
        )
        repo.saveGuidedMockResult(projectId, 1, edited)
        val resultAfter = db.guidedTrackerDao().getMockResults(projectId).single()
        assertEquals(result.id, resultAfter.id)
        assertEquals(mockId, resultAfter.linkedMockId)
        assertEquals("better", resultAfter.notes)
        assertEquals("2026-01-03", resultAfter.takenOn)
        val mockAfter = db.mockDao().getMock(mockId)!!
        assertEquals(mockId, mockAfter.id)
        assertEquals("better", mockAfter.notes)
        assertEquals(210.0, mockAfter.maxMarks, 0.001)
        assertEquals(75, mockAfter.correct)
        assertEquals(7, mockAfter.incorrect)
        assertEquals(8, mockAfter.unattempted)
        assertEquals(2, db.mockDao().getSections(mockId).size)
        assertEquals("Part A", db.mockDao().getSections(mockId)[0].sectionName)
        assertTrue(MockEngine.validate(mockAfter, db.mockDao().getSections(mockId)).isEmpty())
        assertEquals(2, db.mockDao().getMocks(projectId).size) // unrelated + linked

        // Invalid counts are rejected and leave stored data unchanged.
        val rejected = runCatching {
            repo.saveGuidedMockResult(
                projectId,
                1,
                GuidedMockResultInput(
                    partACounts = GuidedMockCounts(25, 11),
                    partBCounts = GuidedMockCounts(0, 0),
                    takenOn = LocalDate.of(2026, 1, 4),
                ),
            )
        }
        assertTrue(rejected.isFailure)
        assertEquals("better", db.guidedTrackerDao().getMockResult(projectId, 1)!!.notes)

        // Delete removes guided result + linked mock and sections, not unrelated mock.
        repo.deleteGuidedMockResult(projectId, 1)
        assertNull(db.guidedTrackerDao().getMockResult(projectId, 1))
        assertNull(db.mockDao().getMock(mockId))
        assertTrue(db.mockDao().getSections(mockId).isEmpty())
        assertNotNull(db.mockDao().getMock(unrelatedId))
    }

    @Test
    fun manualModeSavesOnlyGuidedResultAndValidatesMarksAndNeverDeletesUnrelated() = runBlocking {
        val projectId = repo.importGuidedPlan(review(document(negativeMarking = null, extraText = " Manual"))).projectId
        val unrelatedId = db.mockDao().insertMock(
            com.preppilot.app.data.db.MockTestEntity(
                projectId = projectId,
                name = "My own mock",
                date = "2026-01-02",
                importedKey = "manual:mock",
            ),
        )
        val invalid = runCatching {
            repo.saveGuidedMockResult(
                projectId,
                1,
                GuidedMockResultInput(partAMarks = 1.234, partBMarks = 10.0, takenOn = LocalDate.of(2026, 1, 2)),
            )
        }
        assertTrue(invalid.isFailure)
        assertNull(db.guidedTrackerDao().getMockResult(projectId, 1))

        repo.saveGuidedMockResult(
            projectId,
            1,
            GuidedMockResultInput(partAMarks = 45.25, partBMarks = 78.5, takenOn = LocalDate.of(2026, 1, 2), notes = "manual"),
        )
        val result = db.guidedTrackerDao().getMockResult(projectId, 1)!!
        assertNull(result.linkedMockId)
        assertEquals(45.25, result.partAMarks!!, 0.001)
        assertEquals(78.5, result.partBMarks!!, 0.001)
        assertEquals(123.75, result.totalMarks!!, 0.001)
        assertEquals("manual", result.notes)
        // Only the unrelated pre-existing mock exists; manual result created no Insights mock.
        assertEquals(1, db.mockDao().getMocks(projectId).size)
        assertNotNull(db.mockDao().getMock(unrelatedId))

        repo.deleteGuidedMockResult(projectId, 1)
        assertNull(db.guidedTrackerDao().getMockResult(projectId, 1))
        assertNotNull(db.mockDao().getMock(unrelatedId))
    }

    @Test
    fun projectDeletionCascadesTrackerRows() = runBlocking {
        val projectId = repo.importGuidedPlan(review()).projectId
        repo.setGuidedTechnicalDone(projectId, 1, true, LocalDate.of(2026, 1, 1))
        repo.setGuidedChecklistItem(projectId, 1, 0, true, 2)
        repo.markGuidedRevision(projectId, 1, 0, GuidedRevisionStatus.DONE, LocalDate.of(2026, 1, 1))
        repo.saveGuidedMockResult(
            projectId,
            1,
            GuidedMockResultInput(
                partACounts = GuidedMockCounts(20, 4),
                partBCounts = GuidedMockCounts(40, 10),
                takenOn = LocalDate.of(2026, 1, 2),
            ),
        )
        assertEquals(1, db.guidedTrackerDao().getDayProgress(projectId).size)
        assertEquals(1, db.guidedTrackerDao().getRevisionCompletions(projectId).size)
        assertEquals(1, db.guidedTrackerDao().getMockResults(projectId).size)

        repo.deleteProject(projectId)

        assertNull(db.projectDao().getById(projectId))
        assertTrue(db.guidedTrackerDao().getDayProgress(projectId).isEmpty())
        assertTrue(db.guidedTrackerDao().getRevisionCompletions(projectId).isEmpty())
        assertTrue(db.guidedTrackerDao().getMockResults(projectId).isEmpty())
        assertTrue(db.mockDao().getMocks(projectId).isEmpty())
    }
}
