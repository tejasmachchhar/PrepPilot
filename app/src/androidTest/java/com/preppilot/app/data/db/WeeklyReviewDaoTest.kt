package com.preppilot.app.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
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

/**
 * R1: the two new tables behave as the recovery transaction expects.
 *
 * Uses an isolated database file; production data is never opened.
 */
@RunWith(AndroidJUnit4::class)
class WeeklyReviewDaoTest {

    private lateinit var context: Context
    private lateinit var db: PrepDatabase
    private val dbName = "recovery-dao-test.db"

    @Before
    fun setUp() {
        runBlocking {
            context = ApplicationProvider.getApplicationContext()
            context.deleteDatabase(dbName)
            db = PrepDatabase.build(context, dbName)
            db.projectDao().insert(
                ProjectEntity(
                    name = "Recovery QA",
                    examName = "QA",
                    startDate = "2026-12-01",
                    endDate = "2027-06-01",
                    createdAt = 1,
                    updatedAt = 1,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun reviewIsUniquePerTargetWeek() = runBlocking {
        val plan = db.planDao()
        val first = plan.insertReview(review(target = "2026-12-15", status = "SETTLED"))
        assertTrue(first > 0)

        // The same target week is rejected by the unique index ...
        val duplicate = runCatching {
            plan.insertReview(review(target = "2026-12-15", status = "DISMISSED"))
        }
        assertTrue("duplicate target week must fail", duplicate.isFailure)

        // ... so callers load and update instead.
        val existing = plan.getReviewForTarget(1, "2026-12-15")
        assertNotNull(existing)
        plan.updateReview(existing!!.copy(status = "DISMISSED", notes = "user skipped"))
        assertEquals("DISMISSED", plan.getReviewForTarget(1, "2026-12-15")!!.status)
        assertEquals(1, plan.getReviews(1).size)
    }

    @Test
    fun reviewsAreScopedByProjectAndOrderedNewestFirst() = runBlocking {
        val secondProject = db.projectDao().insert(ProjectEntity(name = "Other", examName = "QA", startDate = "2026-12-01", endDate = "2027-06-01", createdAt = 1, updatedAt = 1))
        val plan = db.planDao()
        plan.insertReview(review(target = "2026-12-08"))
        plan.insertReview(review(target = "2026-12-15"))
        plan.insertReview(review(projectId = secondProject, target = "2026-12-15"))

        val mine = plan.getReviews(1)
        assertEquals(2, mine.size)
        assertEquals("2026-12-15", mine.first().targetWeekStartDate)
        assertEquals("2026-12-08", mine.last().targetWeekStartDate)
        assertEquals(1, plan.getReviews(secondProject).size)
        assertNull(plan.getReviewForTarget(1, "2026-12-01"))
    }

    @Test
    fun deletingAProjectCascadesToReviewsAndShields() = runBlocking {
        val plan = db.planDao()
        plan.insertReview(review(target = "2026-12-15"))
        plan.insertShieldEvent(shield(type = "EARNED", week = "2026-12-08"))

        db.projectDao().deleteById(1)

        assertEquals(0, plan.getReviews(1).size)
        assertEquals(0, plan.getShieldEvents(1).size)
    }

    @Test
    fun shieldEventsAreUniquePerTypeAndWeek() = runBlocking {
        val plan = db.planDao()
        assertTrue(plan.insertShieldEvent(shield(type = "EARNED", week = "2026-12-08")) > 0)
        // IGNORE conflict keeps the original row instead of throwing.
        assertEquals(-1L, plan.insertShieldEvent(shield(type = "EARNED", week = "2026-12-08")))
        assertEquals(1, plan.getShieldEvents(1).size)

        // A spend in the same week is a distinct event.
        assertTrue(plan.insertShieldEvent(shield(type = "SPENT", week = "2026-12-08")) > 0)
        assertEquals(2, plan.getShieldEvents(1).size)
    }

    @Test
    fun countPastPendingIgnoresLockedAndFutureBlocks() = runBlocking {
        val plan = db.planDao()
        plan.insertBlocks(
            listOf(
                block(date = "2026-12-10", status = "PENDING", locked = false),
                block(date = "2026-12-10", status = "PENDING", locked = true),
                block(date = "2026-12-10", status = "DONE", locked = false),
                block(date = "2026-12-20", status = "PENDING", locked = false),
            ),
        )
        assertEquals(1, plan.countPastPending(1, "2026-12-15"))
    }

    @Test
    fun recoveryBlocksKeepTheirFlagThroughStatusUpdates() = runBlocking {
        val plan = db.planDao()
        val id = plan.insertBlock(
            DailyPlanBlockEntity(
                projectId = 1,
                date = "2026-12-20",
                label = "Recovery",
                kind = "REVISION",
                plannedMinutes = 45,
                isLocked = true,
                isRecovery = true,
            ),
        )
        plan.setBlockStatus(id, "DONE")
        val saved = plan.getAllBlocks(1).single()
        assertTrue(saved.isRecovery)
        assertEquals("DONE", saved.status)
        assertTrue(saved.isLocked)
    }

    private fun review(
        projectId: Long = 1,
        target: String,
        status: String = "SETTLED",
    ) = WeeklyReviewEntity(
        projectId = projectId,
        sourceWeekStartDate = "2026-12-01",
        targetWeekStartDate = target,
        status = status,
        createdAt = 1,
        updatedAt = 1,
    )

    private fun shield(type: String, week: String) = RecoveryShieldEventEntity(
        projectId = 1,
        type = type,
        weekStartDate = week,
        createdAt = 1,
    )

    private fun block(date: String, status: String, locked: Boolean) = DailyPlanBlockEntity(
        projectId = 1,
        date = date,
        label = "Topic",
        kind = "LEARN",
        plannedMinutes = 60,
        status = status,
        isLocked = locked,
    )
}
