package com.preppilot.app.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import com.preppilot.app.domain.aiplan.GuidedPlanReplyFormat
import com.preppilot.app.domain.aiplan.GuidedPlanReview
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

/** Backup v4 guided plans export/restore plus v3 backward compatibility. */
@RunWith(AndroidJUnit4::class)
class GuidedPlanBackupInstrumentationTest {

    private lateinit var context: Context
    private var db1: PrepDatabase? = null
    private var db2: PrepDatabase? = null
    private val dbName1 = "gp-backup-source-test.db"
    private val dbName2 = "gp-backup-target-test.db"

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
        plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 1),
        exam = GuidedPlanExam(name = "Technical Assistant"),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = "2026-01-01",
                technicalTopic = "Maths",
                partATopic = "English",
            ),
        ),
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
        return source to result.guidedPlanId
    }

    @Test
    fun v4ExportIncludesGuidedPlansAndRestorePreservesThem() = runBlocking {
        val (source, planId) = seedSource()
        val original = source.guidedPlanDao().getGuidedPlan(1)!!
        val json = BackupManager.exportJson(source)
        val root = JSONObject(json)
        assertEquals(5, root.getInt("version"))
        val exported = root.getJSONObject("data").getJSONArray("guidedPlans")
        assertEquals(1, exported.length())

        val target = open(dbName2)
        db2 = target
        val result = BackupManager.restoreJson(target, json)
        assertEquals(1, result.projects)
        assertTrue(result.warnings.none { it.contains("guided AI plans") })
        val restored = target.guidedPlanDao().getGuidedPlan(1)
        assertNotNull(restored)
        assertEquals(original, restored)
        assertEquals(planId, restored!!.id)
    }

    @Test
    fun v3BackupWithoutGuidedPlansRestoresWithWarning() = runBlocking {
        val (source, _) = seedSource()
        val json = BackupManager.exportJson(source)
        val root = JSONObject(json)
        root.put("version", 3)
        root.getJSONObject("data").remove("guidedPlans")

        val target = open(dbName2)
        db2 = target
        val result = BackupManager.restoreJson(target, root.toString())
        assertEquals(1, result.projects)
        assertTrue(result.warnings.any { it.contains("guided AI plans") })
        assertEquals(1, target.projectDao().getAll().size)
        assertNull(target.guidedPlanDao().getGuidedPlan(1))
    }

    @Test
    fun newerBackupVersionIsRejected() = runBlocking {
        val (source, _) = seedSource()
        val root = JSONObject(BackupManager.exportJson(source))
        root.put("version", 6)
        val target = open(dbName2)
        db2 = target
        val failed = runCatching { BackupManager.restoreJson(target, root.toString()) }
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()!!.message!!.contains("newer"))
        assertTrue(target.projectDao().getAll().isEmpty())
    }
}
