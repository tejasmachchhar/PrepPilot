package com.preppilot.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import java.io.File

/** Guided tracker schema 8 → 9 migration test. */
@RunWith(AndroidJUnit4::class)
class GuidedTrackerMigrationTest {

    private lateinit var context: Context
    private var db: PrepDatabase? = null
    private val dbName = "guided-tracker-migration-test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        db?.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun migration8To9PreservesGuidedPlanAndCreatesTrackerTables() = runBlocking {
        createV8Database()

        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        assertEquals(9, database.version)

        val project = db!!.projectDao().getById(1)
        assertNotNull(project)
        assertEquals("Guided project", project!!.name)
        val plan = db!!.guidedPlanDao().getGuidedPlan(1)
        assertNotNull(plan)
        assertEquals("fingerprint-8", plan!!.fingerprint)

        // New tracker tables exist and are empty and usable.
        assertTrue(db!!.guidedTrackerDao().getDayProgress(1).isEmpty())
        assertTrue(db!!.guidedTrackerDao().getRevisionCompletions(1).isEmpty())
        assertTrue(db!!.guidedTrackerDao().getMockResults(1).isEmpty())

        val id = db!!.guidedTrackerDao().upsertDayProgress(
            GuidedDayProgressEntity(
                projectId = 1,
                dayNumber = 1,
                technicalDone = true,
                technicalDoneOn = "2026-01-01",
                checklistJson = "[true]",
                updatedAt = 1,
            ),
        )
        assertTrue(id > 0)
        val saved = db!!.guidedTrackerDao().getDayProgressFor(1, 1)
        assertNotNull(saved)
        assertTrue(saved!!.technicalDone)
        assertEquals("[true]", saved.checklistJson)

        db!!.guidedTrackerDao().upsertRevisionCompletion(
            GuidedRevisionCompletionEntity(
                projectId = 1,
                sourceDayNumber = 1,
                cycleIndex = 0,
                status = "DONE",
                completedOn = "2026-01-01",
                updatedAt = 1,
            ),
        )
        db!!.guidedTrackerDao().upsertMockResult(
            GuidedMockResultEntity(
                projectId = 1,
                mockNumber = 1,
                scoresJson = "[]",
                partAMarks = 10.0,
                partBMarks = 20.0,
                totalMarks = 30.0,
                takenOn = "2026-01-01",
            ),
        )
        assertEquals(1, db!!.guidedTrackerDao().getRevisionCompletions(1).size)
        assertEquals(1, db!!.guidedTrackerDao().getMockResults(1).size)
        assertNull(db!!.guidedTrackerDao().getMockResult(1, 2))
    }

    @Test
    fun migratedDatabaseSatisfiesRoomSchemaValidation() {
        createV8Database()
        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        val tables = listOf(
            "projects", "guided_plans", "guided_day_progress",
            "guided_revision_completions", "guided_mock_results",
        )
        tables.forEach { table ->
            database.query("SELECT * FROM $table LIMIT 0").use { cursor ->
                assertTrue("$table is readable", cursor.count == 0 || table == "projects" || table == "guided_plans")
            }
        }
        database.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(9, database.version)
        }
    }

    private fun createV8Database() {
        val asset = InstrumentationRegistry.getInstrumentation().context.assets
            .open("schema-8.json").bufferedReader().use { it.readText() }
        val databaseJson = JSONObject(asset).getJSONObject("database")
        val identityHash = databaseJson.getString("identityHash")
        val entities = databaseJson.getJSONArray("entities")

        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        val legacy = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val tableName = entity.getString("tableName")
                legacy.execSQL(
                    entity.getString("createSql").replace("\${TABLE_NAME}", tableName),
                )
                entity.optJSONArray("indices")?.let { indices ->
                    for (j in 0 until indices.length()) {
                        legacy.execSQL(
                            indices.getJSONObject(j).getString("createSql")
                                .replace("\${TABLE_NAME}", tableName),
                        )
                    }
                }
            }
            legacy.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            legacy.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, ?)", arrayOf(identityHash))
            legacy.execSQL("PRAGMA user_version = 8")

            legacy.execSQL(
                "INSERT INTO projects (id, name, examName, description, startDate, endDate, language, colorArgb, priority, isArchived, onboardingStep, createdAt, updatedAt) " +
                    "VALUES (1, 'Guided project', 'Guided exam', '', '2026-01-01', '2026-12-01', 'English', 1, 2, 0, 7, 1, 1)",
            )
            legacy.execSQL(
                "INSERT INTO guided_plans (id, projectId, schemaVersion, fingerprint, documentJson, warningsJson, sourceFormat, promptTemplateId, promptTemplateVersion, sourceReply, createdAt, updatedAt) " +
                    "VALUES (1, 1, 1, 'fingerprint-8', '{\"schemaVersion\":1}', '[]', 'APPENDIX', 'guided-plan-v1', 1, 'reply', 1, 1)",
            )
        } finally {
            legacy.close()
        }
        assertTrue(File(file.absolutePath).exists())
    }
}
