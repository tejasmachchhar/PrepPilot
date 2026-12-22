package com.preppilot.app.data.db

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** P2: an import draft survives a database close/reopen (process death). */
@RunWith(AndroidJUnit4::class)
class ImportSessionDaoTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val dbName = "import-session-test.db"

    private fun open(): PrepDatabase =
        Room.databaseBuilder(context, PrepDatabase::class.java, dbName).build()

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun draftSurvivesReopen() = runBlocking {
        var db = open()
        db.projectDao().insert(
            ProjectEntity(
                id = 1,
                name = "Session project",
                examName = "Sample Exam",
                startDate = "2026-01-01",
                endDate = "2026-12-01",
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        val id = db.importSessionDao().insert(
            ImportSessionEntity(
                projectId = 1,
                mode = "INITIAL",
                status = "DRAFT",
                step = "PASTE",
                examName = "Sample Exam",
                postApplied = "Officer",
                notificationUrl = "https://example.com/n.pdf",
                officialSourceAvailable = true,
                generatedPrompt = "prompt text",
                rawResponse = "{\"schemaVersion\":2}",
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        db.close()

        db = open()
        val restored = db.importSessionDao().getSession(id)
        assertNotNull(restored)
        assertEquals("PASTE", restored!!.step)
        assertEquals("Officer", restored.postApplied)
        assertEquals("https://example.com/n.pdf", restored.notificationUrl)
        assertEquals(true, restored.officialSourceAvailable)
        assertEquals("prompt text", restored.generatedPrompt)
        assertEquals("{\"schemaVersion\":2}", restored.rawResponse)
        db.close()
    }

    @Test
    fun openSessionQueryIgnoresDiscardedAndCommitted() = runBlocking {
        val db = open()
        db.projectDao().insert(
            ProjectEntity(
                id = 1,
                name = "Session project",
                examName = "Sample Exam",
                startDate = "2026-01-01",
                endDate = "2026-12-01",
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        val discarded = db.importSessionDao().insert(
            ImportSessionEntity(projectId = 1, mode = "INITIAL", status = "DISCARDED", createdAt = 1, updatedAt = 5),
        )
        val draft = db.importSessionDao().insert(
            ImportSessionEntity(projectId = 1, mode = "INITIAL", status = "DRAFT", createdAt = 2, updatedAt = 2),
        )
        assertNull(db.importSessionDao().getOpenSession(1, "MATERIALS_ONLY"))
        assertEquals(draft, db.importSessionDao().getOpenSession(1, "INITIAL")?.id)
        // "Latest" is by update time and deliberately includes finished runs,
        // so the most recently touched session is the discarded one here.
        assertEquals(discarded, db.importSessionDao().getLatestSession(1)?.id)

        db.importSessionDao().complete(draft, 10)
        assertNull(db.importSessionDao().getOpenSession(1, "INITIAL"))
        assertEquals("COMMITTED", db.importSessionDao().getSession(draft)?.status)
        assertEquals("DONE", db.importSessionDao().getSession(draft)?.step)

        // Discarded sessions stay as history but are never "open".
        assertEquals("DISCARDED", db.importSessionDao().getSession(discarded)?.status)
        db.close()
    }
}
