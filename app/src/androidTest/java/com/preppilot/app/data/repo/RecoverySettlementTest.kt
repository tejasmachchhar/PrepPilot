package com.preppilot.app.data.repo

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.domain.RecoveryWindowMode
import com.preppilot.app.domain.ShieldEngine
import com.preppilot.app.domain.ShieldRequiredException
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
 * R3: the recovery settlement transaction against a real Room database.
 *
 * Every case uses an isolated database file; `preppilot.db` is never opened.
 */
@RunWith(AndroidJUnit4::class)
class RecoverySettlementTest {

    private lateinit var context: Context
    private lateinit var db: PrepDatabase
    private lateinit var repo: PrepRepository
    private val dbName = "recovery-settlement-test.db"

    private val today: LocalDate = LocalDate.of(2026, 1, 7) // Wednesday
    private val monday: LocalDate = LocalDate.of(2026, 1, 5)
    private var projectId: Long = 0
    private var topicId: Long = 0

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

    private suspend fun seedProject(recoveryEnabled: Boolean = true) {
        projectId = db.projectDao().insert(
            ProjectEntity(
                name = "Recovery QA",
                examName = "QA",
                startDate = "2025-12-01",
                endDate = "2026-03-29",
                createdAt = 1,
                updatedAt = 1,
            ),
        )
        db.availabilityDao().insertProfile(
            AvailabilityProfileEntity(
                projectId = projectId,
                weeklyTargetHours = 40.0,
                recoveryEnabled = recoveryEnabled,
                updatedAt = 1,
            ),
        )
        val subjectId = db.syllabusDao().insertSubject(
            SubjectEntity(projectId = projectId, name = "Quant"),
        )
        topicId = db.syllabusDao().insertTopic(
            TopicEntity(
                projectId = projectId,
                subjectId = subjectId,
                name = "Percentage",
                estimatedHours = 50.0,
                createdAt = 1,
            ),
        )
    }

    private suspend fun insertBlock(
        date: LocalDate,
        minutes: Int,
        status: String = "PENDING",
        locked: Boolean = false,
    ): Long = db.planDao().insertBlock(
        DailyPlanBlockEntity(
            projectId = projectId,
            date = Dates.format(date),
            topicId = topicId,
            label = "Percentage",
            kind = "LEARNING",
            plannedMinutes = minutes,
            status = status,
            isLocked = locked,
            createdAt = 1,
        ),
    )

    private suspend fun earnShield(week: LocalDate = monday.minusWeeks(2)) {
        db.planDao().insertShieldEvent(
            RecoveryShieldEventEntity(
                projectId = projectId,
                type = ShieldEngine.TYPE_EARNED,
                weekStartDate = Dates.format(week),
                createdAt = 1,
            ),
        )
    }

    @Test
    fun previewIsAvailableWithTheDefaultWindow() = runBlocking {
        seedProject()
        insertBlock(monday, 120)
        insertBlock(monday.plusDays(1), 60)

        val preview = repo.recoveryPreview(projectId, today)
        assertNotNull(preview)
        assertEquals(180, preview!!.carryMinutes)
        assertTrue(preview.slots.isNotEmpty())
        assertEquals(180, preview.placedMinutes)
        assertEquals(0, preview.overflowMinutes)
        assertTrue("window is the weekend", preview.windowDates.all { it.dayOfWeek.value in 6..7 })
    }

    @Test
    fun settleCreatesLockedRecoveryBlocksAndMovesSources() = runBlocking {
        seedProject()
        earnShield()
        val first = insertBlock(monday, 120)
        val second = insertBlock(monday.plusDays(1), 60)

        val settlement = repo.settleRecovery(projectId, today)

        assertTrue(settlement.placedMinutes > 0)
        assertTrue(settlement.shieldSpent)
        assertEquals("SETTLED", settlement.review.status)
        assertEquals(settlement.placedMinutes, settlement.review.placedMinutes)
        assertEquals(0, settlement.review.overflowMinutes)

        val blocks = db.planDao().getAllBlocks(projectId)
        val recovery = blocks.filter { it.isRecovery }
        assertTrue(recovery.isNotEmpty())
        assertTrue(recovery.all { it.isLocked && it.status == "PENDING" })
        assertTrue(recovery.all { block ->
            val date = Dates.parse(block.date)!!
            !date.isBefore(today) && date.dayOfWeek.value in 6..7
        })
        assertEquals(settlement.placedMinutes, recovery.sumOf { it.plannedMinutes })

        assertEquals("MOVED", blocks.first { it.id == first }.status)
        assertEquals("MOVED", blocks.first { it.id == second }.status)

        val events = db.planDao().getShieldEvents(projectId)
        assertEquals(1, events.count { it.type == ShieldEngine.TYPE_SPENT })
        // The shield was spent, so the usable balance is back to zero.
        assertEquals(0, ShieldEngine.balance(events))

        // Preview after settlement has nothing left to recover.
        val after = repo.recoveryPreview(projectId, today)!!
        assertFalse(after.hasWork)
    }

    @Test
    fun settleWithoutAShieldNeedsConfirmation() = runBlocking {
        seedProject()
        insertBlock(monday, 120)

        val blocked = runCatching { repo.settleRecovery(projectId, today) }
        assertTrue(blocked.exceptionOrNull() is ShieldRequiredException)
        // Nothing was written by the refused attempt.
        assertTrue(db.planDao().getAllBlocks(projectId).none { it.isRecovery })
        assertNull(db.planDao().getReviewForTarget(projectId, Dates.format(monday)))
        assertEquals("PENDING", db.planDao().getAllBlocks(projectId).single().status)

        val settlement = repo.settleRecovery(projectId, today, allowWithoutShield = true)
        assertFalse(settlement.shieldSpent)
        assertEquals(0, settlement.streakAfter)
        assertTrue(db.planDao().getShieldEvents(projectId).isEmpty())
        assertTrue(settlement.placedMinutes > 0)
    }

    @Test
    fun secondBatchInTheSameWeekDoesNotSpendTwice() = runBlocking {
        seedProject()
        earnShield()
        insertBlock(monday, 60)

        val first = repo.settleRecovery(projectId, today)
        assertTrue(first.shieldSpent)

        // New unfinished work appears for the same target week.
        insertBlock(monday.plusDays(1), 60)
        val second = repo.settleRecovery(projectId, today)

        // `shieldSpent` describes the week, so it stays true; the important part
        // is that no second SPENT event was written.
        assertEquals(2, second.review.batches)
        // Placed minutes accumulate across batches.
        assertEquals(120, second.review.placedMinutes)
        assertEquals(60, first.review.placedMinutes)
        assertEquals(1, db.planDao().getShieldEvents(projectId).count { it.type == ShieldEngine.TYPE_SPENT })
        assertEquals(1, db.planDao().getReviews(projectId).size)
    }

    @Test
    fun skipClosesBlocksButKeepsTheTopicAndPlan() = runBlocking {
        seedProject()
        val blockId = insertBlock(monday, 90)
        val before = repo.recoveryPreview(projectId, today)!!

        val settlement = repo.skipRecovery(projectId, today)
        assertEquals(0, settlement.placedMinutes)
        assertEquals("DISMISSED", settlement.review.status)

        val block = db.planDao().getAllBlocks(projectId).first { it.id == blockId }
        assertEquals("SKIPPED", block.status)
        // Topic and its remaining work are untouched.
        val topic = db.syllabusDao().getTopic(topicId)
        assertNotNull(topic)
        assertEquals(50.0, topic!!.estimatedHours, 0.0)
        assertTrue(before.hasWork)
        assertFalse(repo.recoveryPreview(projectId, today)!!.hasWork)

        // Nothing was spent or earned.
        assertTrue(db.planDao().getShieldEvents(projectId).isEmpty())
    }

    @Test
    fun dismissOnlyWritesAReviewRow() = runBlocking {
        seedProject()
        val blockId = insertBlock(monday, 90)

        repo.dismissRecovery(projectId, today)

        val review = db.planDao().getReviewForTarget(projectId, Dates.format(monday))
        assertNotNull(review)
        assertEquals("DISMISSED", review!!.status)
        assertEquals("PENDING", db.planDao().getAllBlocks(projectId).first { it.id == blockId }.status)
    }

    @Test
    fun cleanWeekRecordsAStreakAndRollsAShield() = runBlocking {
        seedProject()
        val source = monday.minusWeeks(1)
        // A fully completed source week (no carry).
        insertBlock(source, 60, status = "DONE")
        insertBlock(source.plusDays(1), 60, status = "DONE")

        val before = repo.recoveryPreview(projectId, today)!!
        assertTrue(before.cleanWeekEligible)
        assertFalse(before.reviewCompleted)
        assertNull(before.existingReview)

        val settlement = repo.settleCleanWeek(projectId, today)

        assertEquals("SETTLED", settlement.review.status)
        assertTrue(settlement.review.clean)
        assertEquals(1, settlement.streakAfter)
        val expected = ShieldEngine.roll(projectId, source, balance = 0, streak = 0)
        assertEquals(expected, settlement.shieldEarned)

        val after = repo.recoveryPreview(projectId, today)!!
        assertTrue(after.reviewCompleted)
        assertFalse(after.cleanWeekEligible)
        assertEquals("SETTLED", after.existingReview?.status)

        // A repeated call is idempotent: no new batch, row, streak step or roll.
        val again = repo.settleCleanWeek(projectId, today)
        assertEquals(1, db.planDao().getReviews(projectId).size)
        assertEquals(1, again.review.batches)
        assertEquals(expected, again.shieldEarned)
        assertEquals(1, again.streakAfter)
        val events = db.planDao().getShieldEvents(projectId)
        assertEquals(if (expected) 1 else 0, events.count { it.type == ShieldEngine.TYPE_EARNED })
    }

    @Test
    fun cleanWeekSettlementRejectsPendingCarryAndRecordsNothing() = runBlocking {
        seedProject()
        val blockId = insertBlock(monday, 60)

        val error = runCatching { repo.settleCleanWeek(projectId, today) }.exceptionOrNull()
        assertTrue(error is IllegalStateException)

        assertTrue(db.planDao().getReviews(projectId).isEmpty())
        assertEquals("PENDING", db.planDao().getAllBlocks(projectId).first { it.id == blockId }.status)
        assertTrue(db.planDao().getShieldEvents(projectId).isEmpty())
    }

    @Test
    fun cleanWeekDoesNotDuplicateAnExistingEarnedShieldEvent() = runBlocking {
        seedProject()
        val source = monday.minusWeeks(1)
        insertBlock(source, 60, status = "DONE")
        insertBlock(source.plusDays(1), 60, status = "DONE")
        // A prior EARNED event for the same source week must not be duplicated
        // (and must not abort the settlement on the unique index).
        earnShield(source)

        val settlement = repo.settleCleanWeek(projectId, today)

        assertEquals("SETTLED", settlement.review.status)
        assertTrue(settlement.review.clean)
        assertTrue(settlement.review.shieldEarned)
        assertEquals(1, settlement.streakAfter)
        assertEquals(
            1,
            db.planDao().getShieldEvents(projectId)
                .count { it.type == ShieldEngine.TYPE_EARNED && it.weekStartDate == Dates.format(source) },
        )
        assertEquals(1, db.planDao().getReviews(projectId).size)
    }

    @Test
    fun skipAfterSettlementPreservesTheSettlementRecord() = runBlocking {
        seedProject()
        earnShield()
        val first = insertBlock(monday, 60)
        val before = repo.settleRecovery(projectId, today)
        assertEquals("SETTLED", before.review.status)
        assertEquals(1, before.review.batches)
        assertTrue(before.review.shieldSpent)

        // More unfinished work appears for the same target week, then the person
        // closes it instead of fitting a top-up batch.
        val extra = insertBlock(monday.plusDays(1), 45)
        val closed = repo.skipRecovery(projectId, today)

        val review = db.planDao().getReviewForTarget(projectId, Dates.format(monday))!!
        assertEquals("SETTLED", review.status)
        assertEquals(before.review.placedMinutes, review.placedMinutes)
        assertEquals(before.review.streakAfter, review.streakAfter)
        assertEquals(before.review.shieldSpent, review.shieldSpent)
        assertEquals(1, review.batches)
        assertEquals(closed.review.status, review.status)
        assertEquals("SKIPPED", db.planDao().getAllBlocks(projectId).first { it.id == extra }.status)
        assertEquals("MOVED", db.planDao().getAllBlocks(projectId).first { it.id == first }.status)
        assertEquals(1, db.planDao().getShieldEvents(projectId).count { it.type == ShieldEngine.TYPE_SPENT })
    }

    @Test
    fun recoveryPolicyRoundTripsAndNormalises() = runBlocking {
        seedProject()
        assertEquals(RecoveryWindowMode.WEEKEND, repo.recoveryPolicy(projectId).mode)

        repo.saveRecoveryPolicy(
            projectId,
            RecoveryPolicy(mode = RecoveryWindowMode.OFF_DAY, reservePct = 40.0, dayOfWeek = 7),
        )
        val saved = repo.recoveryPolicy(projectId)
        assertEquals(RecoveryWindowMode.OFF_DAY, saved.mode)
        assertEquals(25.0, saved.reservePct, 0.0)
        assertEquals(7, saved.dayOfWeek)
        assertTrue(saved.active)

        repo.saveRecoveryPolicy(projectId, RecoveryPolicy.disabled)
        assertFalse(repo.recoveryPolicy(projectId).active)
        assertNull(repo.recoveryPreview(projectId, today))
    }

    @Test
    fun generatePlanKeepsTheReserveOutOfContent() = runBlocking {
        seedProject()
        val result = repo.generatePlan(projectId, today)
        val recovery = result.recovery
        assertNotNull(recovery)
        assertTrue(recovery!!.enabled)
        assertTrue(recovery.reservedMinutes > 0)
        val planned = result.weeks.sumOf { it.plannedMinutes }
        assertTrue("content stays inside the reduced capacity", planned <= recovery.contentMinutes)

        // A regeneration keeps the reserve and still schedules content.
        val again = repo.generatePlan(projectId, today)
        assertTrue(again.weeks.isNotEmpty())
        assertNotNull(again.recovery)
    }
}
