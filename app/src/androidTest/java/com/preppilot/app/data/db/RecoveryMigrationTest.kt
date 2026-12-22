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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * R1: schema 6 → 7 (weekly recovery).
 *
 * Builds a real schema-v6 database from the frozen exported schema, inserts a
 * project, availability profile and a plan block, then opens the current Room
 * database so `MIGRATION_6_7` runs. Verifies the additive contract:
 *
 * - existing projects keep the recovery window OFF (opt-in),
 * - existing plan blocks are not flagged as recovery,
 * - both new tables exist, are readable and empty,
 * - the resulting file still satisfies Room's identity check.
 *
 * The database is always an isolated test file; `preppilot.db` is never
 * touched.
 */
@RunWith(AndroidJUnit4::class)
class RecoveryMigrationTest {

    private lateinit var context: Context
    private var db: PrepDatabase? = null
    private val dbName = "recovery-migration-test.db"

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
    fun migration6To7KeepsExistingProjectsOnOptInDefaults() = runBlocking {
        createV6Database()

        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        assertEquals(7, database.version)

        // Existing project and its data survive untouched.
        val project = db!!.projectDao().getById(1)
        assertNotNull(project)
        assertEquals("Legacy project", project!!.name)

        val topics = db!!.syllabusDao().getTopics(1)
        assertEquals(1, topics.size)
        assertEquals("Percentage", topics.first().name)

        // Availability profile: recovery is present but OFF for existing data.
        val profile = db!!.availabilityDao().getProfile(1)
        assertNotNull(profile)
        assertFalse("existing projects must opt in", profile!!.recoveryEnabled)
        assertEquals("WEEKEND", profile.recoveryMode)
        assertEquals(10.0, profile.recoveryReservePct, 0.0)
        assertEquals(0, profile.recoveryDayOfWeek)
        // Untouched legacy columns keep their previous values.
        assertEquals(20.0, profile.weeklyTargetHours, 0.0)
        assertEquals(7.0, profile.sleepHours, 0.0)

        // Existing plan block is not a recovery block.
        val blocks = db!!.planDao().getAllBlocks(1)
        assertEquals(1, blocks.size)
        assertFalse(blocks.first().isRecovery)
        assertEquals("PENDING", blocks.first().status)
        assertTrue(blocks.first().isLocked)

        // New tables exist, are readable and start empty.
        assertEquals(0, db!!.planDao().getReviews(1).size)
        assertEquals(0, db!!.planDao().getShieldEvents(1).size)
        assertEquals(0, db!!.planDao().countPastPending(1, "2026-01-02"))
    }

    @Test
    fun migratedDatabaseSatisfiesRoomSchemaValidation() {
        createV6Database()
        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        val tables = listOf(
            "projects", "subjects", "topics", "availability_profiles",
            "daily_plan_blocks", "weekly_reviews", "recovery_shield_events",
        )
        tables.forEach { table ->
            database.query("SELECT * FROM $table LIMIT 0").use { cursor ->
                assertTrue("$table is readable", cursor.count == 0)
            }
        }
        // Room stores the v7 identity hash, so a mismatch would have thrown above.
        database.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(7, database.version)
        }
    }

    @Test
    fun newProfileDefaultsToRecoveryEnabled() = runBlocking {
        createV6Database()
        db = PrepDatabase.build(context, dbName)

        // Clear the migrated legacy profile so this is a genuinely new insert.
        db!!.openHelper.writableDatabase.execSQL("DELETE FROM availability_profiles")
        // Room writes every column for new inserts, so the entity default wins.
        db!!.availabilityDao().insertProfile(
            AvailabilityProfileEntity(projectId = 1, mode = "BASIC"),
        )
        val saved = db!!.availabilityDao().getProfile(1)
        assertNotNull(saved)
        assertTrue(saved!!.recoveryEnabled)
        assertEquals("WEEKEND", saved.recoveryMode)
        assertEquals(10.0, saved.recoveryReservePct, 0.0)
    }

    private fun createV6Database() {
        val asset = InstrumentationRegistry.getInstrumentation().context.assets
            .open("schema-6.json").bufferedReader().use { it.readText() }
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
            legacy.execSQL("PRAGMA user_version = 6")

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
            legacy.execSQL(
                "INSERT INTO availability_profiles (id, projectId, mode, weeklyTargetHours, sleepHours, " +
                    "exerciseMinutes, commuteMinutes, mealsChoresMinutes, otherCommitmentsMinutes, " +
                    "deductSleep, deductRoutine, deductCommute, bonusEnabled, workStartMinute, " +
                    "workEndMinute, shiftDaysMask, updatedAt) " +
                    "VALUES (40, 1, 'BASIC', 20.0, 7.0, 30, 0, 90, 0, 1, 1, 1, 1, NULL, NULL, 0, 1)",
            )
            legacy.execSQL(
                "INSERT INTO daily_plan_blocks (id, projectId, date, topicId, label, kind, " +
                    "plannedMinutes, status, isLocked, note, createdAt) " +
                    "VALUES (50, 1, '2026-01-02', 20, 'Percentage', 'LEARN', 60, 'PENDING', 1, '', 1)",
            )
        } finally {
            legacy.close()
        }
        assertTrue(File(file.absolutePath).exists())
    }
}
