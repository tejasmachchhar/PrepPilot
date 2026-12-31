package com.preppilot.app.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.data.repo.GuidedMockResultInput
import com.preppilot.app.data.repo.GuidedPracticePart
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.aiplan.GuidedMockCounts
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanPart
import com.preppilot.app.domain.aiplan.GuidedPlanPattern
import com.preppilot.app.domain.aiplan.GuidedPlanReplyFormat
import com.preppilot.app.domain.aiplan.GuidedPlanReview
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** Backup v5 tracker rows export/restore, v4 warning, and dangling linkedMockId cleanup. */
@RunWith(AndroidJUnit4::class)
class GuidedTrackerBackupInstrumentationTest {

    private lateinit var context: Context
    private var db1: PrepDatabase? = null
    private var db2: PrepDatabase? = null
    private val dbName1 = "gt-backup-source-test.db"
    private val dbName2 = "gt-backup-target-test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName1)
        context.deleteDatabase(dbName2)
    }

    @After
    fun tearDown() {
        db1?.close()
        db2?.close()
        context.deleteDatabase(dbName1)
        context.deleteDatabase(dbName2)
    }

    private fun open(name: String): PrepDatabase =
        Room.databaseBuilder(context, PrepDatabase::class.java, name).build()

    private fun document() = GuidedPlanDocument(
        plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 2),
        exam = GuidedPlanExam(name = "Technical Assistant"),
        pattern = GuidedPlanPattern(
            totalQuestions = 90,
            totalMarks = 210.0,
            durationMinutes = 120,
            negativeMarking = 0.25,
            parts = listOf(
                GuidedPlanPart(id = "a", name = "Part A", questions = 30, marks = 90.0),
                GuidedPlanPart(id = "b", name = "Part B", questions = 60, marks = 120.0),
            ),
        ),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = "2026-01-01",
                technicalTopic = "Maths",
                partATopic = "English",
            ),
            GuidedPlanDay(
                day = 2,
                date = "2026-01-02",
                technicalTopic = "Reasoning",
                partATopic = "Current Affairs",
                kind = "mock",
                mockNumber = 1,
            ),
        ),
        mocks = listOf(
            GuidedPlanMock(number = 1, day = 2, date = "2026-01-02", purpose = "Full mock"),
        ),
        checklist = listOf("Revise"),
    )

    private suspend fun seedSource(): Pair<PrepDatabase, Long> {
        val source = open(dbName1)
        db1 = source
        val repo = PrepRepository(context, source, AppPreferences(context))
        val result = repo.importGuidedPlan(
            GuidedPlanReview(
                intake = GuidedPlanIntake(
                    examName = "Technical Assistant",
                    startDate = LocalDate.of(2026, 1, 1),
                ),
                document = document(),
                sourceFormat = GuidedPlanReplyFormat.APPENDIX,
                rawReply = "reply",
            ),
        )
        val projectId = result.projectId
        repo.setGuidedTechnicalDone(projectId, 1, true, LocalDate.of(2026, 1, 1))
        repo.setGuidedChecklistItem(projectId, 1, 0, true, 1)
        repo.resolveGuidedPracticeTarget(projectId, 1, GuidedPracticePart.TECHNICAL)
        repo.markGuidedRevision(projectId, 1, 0, GuidedRevisionStatus.DONE, LocalDate.of(2026, 1, 1))
        repo.saveGuidedMockResult(
            projectId,
            1,
            GuidedMockResultInput(
                partACounts = GuidedMockCounts(20, 4),
                partBCounts = GuidedMockCounts(40, 10),
                takenOn = LocalDate.of(2026, 1, 2),
                notes = "backup mock",
            ),
        )
        return source to projectId
    }

    @Test
    fun v5ExportIncludesTrackerRowsAndRoundTripRestoresThem() = runBlocking {
        val (source, projectId) = seedSource()
        val originalProgress = source.guidedTrackerDao().getDayProgress(projectId)
        val originalRevisions = source.guidedTrackerDao().getRevisionCompletions(projectId)
        val originalResults = source.guidedTrackerDao().getMockResults(projectId)
        val originalMocks = source.mockDao().getMocks(projectId)
        val originalSections = source.mockDao().getSections(originalMocks.single().id)
        assertEquals(1, originalProgress.size)
        assertEquals(1, originalRevisions.size)
        assertEquals(1, originalResults.size)

        val json = BackupManager.exportJson(source)
        val root = JSONObject(json)
        assertEquals(5, root.getInt("version"))
        val data = root.getJSONObject("data")
        assertEquals(1, data.getJSONArray("guidedDayProgress").length())
        assertEquals(1, data.getJSONArray("guidedRevisionCompletions").length())
        assertEquals(1, data.getJSONArray("guidedMockResults").length())

        val target = open(dbName2)
        db2 = target
        val result = BackupManager.restoreJson(target, json)
        assertEquals(1, result.projects)
        assertTrue(result.warnings.none { it.contains("predates guided plan tracking") })

        val restoredProgress = target.guidedTrackerDao().getDayProgress(projectId)
        assertEquals(originalProgress, restoredProgress)
        val restoredRevisions = target.guidedTrackerDao().getRevisionCompletions(projectId)
        assertEquals(originalRevisions, restoredRevisions)
        val restoredResults = target.guidedTrackerDao().getMockResults(projectId)
        assertEquals(originalResults, restoredResults)
        assertNotNull(restoredResults.single().linkedMockId)
        assertEquals(originalMocks, target.mockDao().getMocks(projectId))
        assertEquals(originalSections, target.mockDao().getSections(originalMocks.single().id))
        assertTrue(target.syllabusDao().getAllTopicsForProject(projectId).any { it.importedKey == "gp:day:maths" })
    }

    @Test
    fun v4BackupWithoutTrackerDataRestoresEmptyTrackerWithWarning() = runBlocking {
        val (source, _) = seedSource()
        val root = JSONObject(BackupManager.exportJson(source))
        root.put("version", 4)
        val data = root.getJSONObject("data")
        data.remove("guidedDayProgress")
        data.remove("guidedRevisionCompletions")
        data.remove("guidedMockResults")

        val target = open(dbName2)
        db2 = target
        val result = BackupManager.restoreJson(target, root.toString())
        assertEquals(1, result.projects)
        assertTrue(result.warnings.any { it.contains("predates guided plan tracking") && it.contains("tracker progress is empty") })
        assertTrue(target.guidedTrackerDao().getDayProgress(1).isEmpty())
        assertTrue(target.guidedTrackerDao().getRevisionCompletions(1).isEmpty())
        assertTrue(target.guidedTrackerDao().getMockResults(1).isEmpty())
        assertNotNull(target.guidedPlanDao().getGuidedPlan(1))
    }

    @Test
    fun restoreDropsTrackerRowsWithMissingProjectsAndUnlinksDanglingMockId() = runBlocking {
        val (source, _) = seedSource()
        val root = JSONObject(BackupManager.exportJson(source))
        val data = root.getJSONObject("data")

        // Missing project row.
        val progress = data.getJSONArray("guidedDayProgress")
        val orphan = JSONObject(progress.getJSONObject(0).toString()).apply { put("projectId", 999) }
        progress.put(orphan)

        // Dangling linkedMockId on the real result.
        val resultJson = data.getJSONArray("guidedMockResults").getJSONObject(0)
        resultJson.put("linkedMockId", 424242L)

        val target = open(dbName2)
        db2 = target
        val result = BackupManager.restoreJson(target, root.toString())
        assertTrue(result.warnings.any { it.contains("guided day progress row(s) referenced missing projects") })
        assertTrue(result.warnings.any { it.contains("guided mock result(s) referenced a missing mock and were unlinked") })
        assertEquals(1, target.guidedTrackerDao().getDayProgress(1).size)
        val restoredResult = target.guidedTrackerDao().getMockResult(1, 1)!!
        assertNull(restoredResult.linkedMockId)
        assertEquals(1, target.guidedTrackerDao().getMockResults(1).size)
    }
}
