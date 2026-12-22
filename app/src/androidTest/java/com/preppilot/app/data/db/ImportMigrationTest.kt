package com.preppilot.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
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
 * P2 migration verification: build a real schema-v5 database (from the frozen
 * exported schema asset), insert representative rows, then open the app's
 * current Room database so `MIGRATION_5_6` runs.
 *
 * `androidx.room:room-testing` (MigrationTestHelper) is not resolvable offline
 * in this environment, so the v5 file is created with the exported `createSql`
 * statements and the recorded identity hash instead.
 */
@RunWith(AndroidJUnit4::class)
class ImportMigrationTest {

    private lateinit var context: Context
    private var db: PrepDatabase? = null
    private val dbName = "p2-migration-test.db"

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
    fun migration5To6PreservesRowsAndBackfillsOrigin() = runBlocking {
        createV5Database()

        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        // A v5 file is migrated through every later step, so this tracks the
        // current schema version rather than the 5 → 6 hop alone.
        assertEquals(7, database.version)

        val project = db!!.projectDao().getById(1)
        assertNotNull(project)
        assertEquals("Legacy project", project!!.name)
        assertEquals(null, project.examAuthority)

        val subjects = db!!.syllabusDao().getSubjects(1)
        assertEquals(1, subjects.size)
        assertEquals("IMPORTED", subjects.first().origin)
        assertEquals("", subjects.first().userEditedFields)

        val topics = db!!.syllabusDao().getTopics(1)
        assertEquals(1, topics.size)
        val topic = topics.first()
        assertEquals("IMPORTED", topic.origin)
        assertEquals("", topic.userEditedFields)
        assertEquals("Percentage", topic.name)
        assertEquals(6.0, topic.estimatedHours, 0.0)

        val resources = db!!.resourceDao().getResources(1)
        assertEquals(1, resources.size)
        assertEquals("VIDEO", resources.first().type)
        assertEquals("MANUAL", resources.first().origin)
        assertEquals(null, resources.first().importedKey)

        // New table is usable after the migration.
        val sessionId = db!!.importSessionDao().insert(
            ImportSessionEntity(
                projectId = 1,
                mode = "INITIAL",
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        val session = db!!.importSessionDao().getSession(sessionId)
        assertNotNull(session)
        assertEquals("DRAFT", session!!.status)
    }

    @Test
    fun migratedDatabaseSatisfiesRoomSchemaValidation() {
        createV5Database()
        db = PrepDatabase.build(context, dbName)
        val database = db!!.openHelper.writableDatabase
        // Reading every table forces Room to validate the migrated schema.
        val tables = listOf(
            "projects", "exam_phases", "subjects", "topics", "subtopics",
            "study_resources", "video_items", "syllabus_imports", "import_sessions",
        )
        tables.forEach { table ->
            database.query("SELECT * FROM $table LIMIT 0").use { cursor ->
                assertTrue("$table is readable", cursor.count == 0)
            }
        }
    }

    private fun createV5Database() {
        val asset = InstrumentationRegistry.getInstrumentation().context.assets.open("schema-5.json").bufferedReader().use { it.readText() }
        val root = JSONObject(asset)
        val databaseJson = root.getJSONObject("database")
        val identityHash = databaseJson.getString("identityHash")
        val entities = databaseJson.getJSONArray("entities")

        val file = context.getDatabasePath(dbName)
        file.parentFile?.mkdirs()
        val legacy = SQLiteDatabase.openOrCreateDatabase(file, null)
        try {
            entities.let { array ->
                for (i in 0 until array.length()) {
                    val entity = array.getJSONObject(i)
                    val tableName = entity.getString("tableName")
                    val createSql = entity.getString("createSql").replace("\${TABLE_NAME}", tableName)
                    legacy.execSQL(createSql)
                    val indices = entity.optJSONArray("indices")
                    if (indices != null) {
                        for (j in 0 until indices.length()) {
                            legacy.execSQL(
                                indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tableName),
                            )
                        }
                    }
                }
            }
            legacy.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            legacy.execSQL("INSERT OR REPLACE INTO room_master_table (id, identity_hash) VALUES(42, ?)", arrayOf(identityHash))
            legacy.execSQL("PRAGMA user_version = 5")

            legacy.execSQL(
                "INSERT INTO projects (id, name, examName, description, startDate, endDate, language, colorArgb, priority, isArchived, onboardingStep, createdAt, updatedAt) " +
                    "VALUES (1, 'Legacy project', 'Legacy exam', '', '2026-01-01', '2026-12-01', 'English', 1, 2, 0, 7, 1, 1)",
            )
            legacy.execSQL(
                "INSERT INTO subjects (id, projectId, importedKey, name, priority, orderIndex, isActive, notes) " +
                    "VALUES (10, 1, 'subject-1', 'Quant', 1, 0, 1, '')",
            )
            legacy.execSQL(
                "INSERT INTO topics (id, projectId, subjectId, name, priority, estimatedHours, notes, importedKey, orderIndex, isActive, createdAt) " +
                    "VALUES (20, 1, 10, 'Percentage', 1, 6.0, '', 'topic-1', 0, 1, 1)",
            )
            legacy.execSQL(
                "INSERT INTO study_resources (id, projectId, subjectId, topicId, type, title, notes, totalUnits, currentUnit, videoRatio, isCompleted, metadataJson, createdAt) " +
                    "VALUES (30, 1, 10, 20, 'VIDEO', 'Lecture', '', 60.0, 12.0, 1.0, 0, '{}', 1)",
            )
        } finally {
            legacy.close()
        }
        // Guard: the file must really exist before Room opens it.
        assertTrue(File(file.absolutePath).exists())
    }
}
