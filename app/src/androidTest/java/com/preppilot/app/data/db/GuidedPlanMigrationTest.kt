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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Guided AI Plan schema 7 → 8. Builds a real v7 database from the frozen
 * schema asset, inserts a project, then opens the current Room database so
 * `MIGRATION_7_8` runs. Verifies the additive contract: existing data is
 * untouched and the new guided_plans table is usable.
 */
@RunWith(AndroidJUnit4::class)
class GuidedPlanMigrationTest {

    private lateinit var context: Context
    private var db: PrepDatabase? = null
    private val dbName = "guided-plan-migration-test.db"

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
    fun migration7To8PreservesProjectAndAddsGuidedPlans() = runBlocking {
        createV7Database()

        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        assertEquals(9, database.version)

        val project = db!!.projectDao().getById(1)
        assertNotNull(project)
        assertEquals("Legacy project", project!!.name)

        val subjects = db!!.syllabusDao().getSubjects(1)
        assertEquals(1, subjects.size)
        val topics = db!!.syllabusDao().getTopics(1)
        assertEquals(1, topics.size)
        assertEquals("Percentage", topics.first().name)

        // New table exists and is empty.
        assertEquals(null, db!!.guidedPlanDao().getGuidedPlan(1))
        assertTrue(db!!.guidedPlanDao().getAll().isEmpty())

        // New table is usable after migration.
        val planId = db!!.guidedPlanDao().insert(
            GuidedPlanEntity(
                projectId = 1,
                fingerprint = "f".repeat(64),
                documentJson = """{"schemaVersion":1}""",
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        val saved = db!!.guidedPlanDao().getGuidedPlan(1)
        assertNotNull(saved)
        assertEquals(planId, saved!!.id)
        assertEquals("f".repeat(64), saved.fingerprint)
    }

    @Test
    fun migratedDatabaseSatisfiesRoomSchemaValidation() {
        createV7Database()
        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        val tables = listOf(
            "projects", "exam_phases", "subjects", "topics",
            "weekly_reviews", "recovery_shield_events", "guided_plans",
        )
        tables.forEach { table ->
            database.query("SELECT * FROM $table LIMIT 0").use { cursor ->
                assertTrue("$table is readable", cursor.count == 0)
            }
        }
        database.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(9, database.version)
        }
    }

    private fun createV7Database() {
        val asset = InstrumentationRegistry.getInstrumentation().context.assets
            .open("schema-7.json").bufferedReader().use { it.readText() }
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
            legacy.execSQL("PRAGMA user_version = 7")

            legacy.execSQL(
                "INSERT INTO projects (id, name, examName, description, startDate, endDate, language, colorArgb, priority, isArchived, onboardingStep, createdAt, updatedAt) " +
                    "VALUES (1, 'Legacy project', 'Legacy exam', '', '2026-01-01', '2026-12-01', 'English', 1, 2, 0, 7, 1, 1)",
            )
            legacy.execSQL(
                "INSERT INTO subjects (id, projectId, importedKey, name, priority, orderIndex, isActive, notes, userEditedFields, origin) " +
                    "VALUES (10, 1, 'subject-1', 'Quant', 1, 0, 1, '', '', 'IMPORTED')",
            )
            legacy.execSQL(
                "INSERT INTO topics (id, projectId, subjectId, name, priority, estimatedHours, notes, importedKey, orderIndex, isActive, createdAt, userEditedFields, origin) " +
                    "VALUES (20, 1, 10, 'Percentage', 1, 6.0, '', 'topic-1', 0, 1, 1, '', 'IMPORTED')",
            )
        } finally {
            legacy.close()
        }
        assertTrue(File(file.absolutePath).exists())
    }
}
