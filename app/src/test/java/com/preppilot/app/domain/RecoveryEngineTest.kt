package com.preppilot.app.domain

import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.WeeklyReviewEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RecoveryEngineTest {

    private val monday: LocalDate = LocalDate.of(2026, 1, 5)
    private val today: LocalDate = LocalDate.of(2026, 1, 10) // Saturday

    private fun profile(
        enabled: Boolean = true,
        mode: String = "WEEKEND",
        pct: Double = 10.0,
    ) = AvailabilityProfileEntity(
        id = 1,
        projectId = TestFixtures.PROJECT_ID,
        weeklyTargetHours = 40.0,
        recoveryEnabled = enabled,
        recoveryMode = mode,
        recoveryReservePct = pct,
    )

    private fun block(
        id: Long,
        date: LocalDate,
        minutes: Int = 60,
        topicId: Long? = 100L,
        status: String = "PENDING",
        locked: Boolean = false,
        recovery: Boolean = false,
        kind: String = "LEARNING",
    ) = DailyPlanBlockEntity(
        id = id,
        projectId = TestFixtures.PROJECT_ID,
        date = Dates.format(date),
        topicId = topicId,
        label = "Topic",
        kind = kind,
        plannedMinutes = minutes,
        status = status,
        isLocked = locked,
        isRecovery = recovery,
    )

    private fun session(
        id: Long,
        date: LocalDate,
        minutes: Int,
        topicId: Long = 100L,
        status: String = "COMPLETED",
    ) = StudySessionEntity(
        id = id,
        projectId = TestFixtures.PROJECT_ID,
        subjectId = 10L,
        topicId = topicId,
        date = Dates.format(date),
        actualMinutes = minutes,
        status = status,
        clientId = "session-$id",
    )

    private fun snapshot(
        blocks: List<DailyPlanBlockEntity> = emptyList(),
        sessions: List<StudySessionEntity> = emptyList(),
        reviews: List<WeeklyReviewEntity> = emptyList(),
        shieldEvents: List<RecoveryShieldEventEntity> = emptyList(),
        profile: AvailabilityProfileEntity? = profile(),
        topics: List<com.preppilot.app.data.db.TopicEntity> = listOf(
            TestFixtures.topic(id = 100L, estimatedHours = 50.0),
        ),
    ) = ProjectSnapshot(
        project = TestFixtures.project(end = LocalDate.of(2026, 3, 29)),
        subjects = listOf(TestFixtures.subject()),
        topics = topics,
        blocks = blocks,
        sessions = sessions,
        reviews = reviews,
        shieldEvents = shieldEvents,
        profile = profile,
        weeklyAvailability = emptyList(),
        settings = TestFixtures.settings(),
    )

    @Test
    fun carryItemsOnlyIncludeUnfinishedPastWork() {
        val snapshot = snapshot(
            blocks = listOf(
                block(1, today.minusDays(3)),
                block(2, today.minusDays(2), status = "DONE"),
                block(3, today.minusDays(5), locked = true),
                block(4, today), // today is not past
                block(5, today.minusDays(1), minutes = 60, status = "PENDING"),
            ),
            sessions = listOf(
                // 50 of block 5's 60 minutes is covered, so only 10 remains
                // and that is below the 15-minute floor.
                session(1, today.minusDays(1), minutes = 50),
            ),
        )

        val carry = RecoveryEngine.carryItems(snapshot, today)
        assertEquals(listOf(1L), carry.map { it.sourceBlockId })
        assertEquals(60, carry.single().minutes)
    }

    @Test
    fun coverageIsAllocatedPerTopicAndDateInIdOrder() {
        val day = today.minusDays(2)
        val blocks = listOf(
            block(10, day, minutes = 60),
            block(11, day, minutes = 60),
        )
        val sessions = listOf(session(1, day, minutes = 70))
        val coverage = RecoveryEngine.coverageByBlock(blocks, sessions)
        assertEquals(60, coverage[10])
        assertEquals(10, coverage[11])
    }

    @Test
    fun skippedSessionsDoNotCoverBlocks() {
        val day = today.minusDays(2)
        val blocks = listOf(block(10, day, minutes = 60))
        val sessions = listOf(session(1, day, minutes = 60, status = "SKIPPED"))
        assertTrue(RecoveryEngine.coverageByBlock(blocks, sessions).isEmpty())
        assertEquals(1, RecoveryEngine.carryItems(snapshot(blocks, sessions), today).size)
    }

    @Test
    fun carryIsCappedAtWhatTheTopicStillNeeds() {
        val topic = TestFixtures.topic(id = 100L, estimatedHours = 2.0) // 120 minutes
        val snapshot = snapshot(
            blocks = listOf(
                block(1, today.minusDays(5), minutes = 90),
                block(2, today.minusDays(4), minutes = 90),
            ),
            topics = listOf(topic),
            sessions = listOf(session(1, today.minusDays(6), minutes = 60)),
        )
        val carry = RecoveryEngine.carryItems(snapshot, today)
        // 120 estimated - 60 logged = 60 remaining; the oldest block is kept
        // whole and the newest one is trimmed away.
        assertEquals(60, carry.sumOf { it.minutes })
        assertEquals(listOf(1L), carry.map { it.sourceBlockId })
    }

    @Test
    fun inactiveTopicBlocksAreReportedNotRecovered() {
        val topic = TestFixtures.topic(id = 100L).copy(isActive = false)
        val snapshot = snapshot(
            blocks = listOf(block(1, today.minusDays(2))),
            topics = listOf(topic),
        )
        assertTrue(RecoveryEngine.carryItems(snapshot, today).isEmpty())
        val ignored = RecoveryEngine.ignoredBlocks(snapshot, today)
        assertEquals(1L, ignored.single().first)
        assertTrue(ignored.single().second.contains("no longer active"))
    }

    @Test
    fun placeFillsTheEarliestWindowDayFirst() {
        val items = listOf(
            CarryItem(1, 100, 10, "LEARNING", "A", today.minusDays(3), 60, 1),
            CarryItem(2, 100, 10, "PRACTICE", "A", today.minusDays(2), 90, 1),
        )
        val slots = mapOf(today to 120, today.plusDays(1) to 120)
        val (placements, overflow) = RecoveryEngine.place(items, slots, 45)
        assertEquals(0, overflow)
        assertEquals(60, placements.first { it.sourceBlockId == 1L }.minutes)
        assertEquals(today, placements.first { it.sourceBlockId == 1L }.date)
        // 60 + 90 both fit the first day's 120 minutes, so the next day stays free.
        assertEquals(today, placements.first { it.sourceBlockId == 2L }.date)
        assertEquals(150, placements.sumOf { it.minutes })
    }

    @Test
    fun placeNeverStrandsATinyTail() {
        val items = listOf(CarryItem(1, 100, 10, "LEARNING", "A", today.minusDays(3), 100, 1))
        val slots = mapOf(today to 60, today.plusDays(1) to 60)
        val (placements, overflow) = RecoveryEngine.place(items, slots, 45)
        // 60 + 40 is acceptable (the tail is above the hard 20-minute floor),
        // so the block is split across the two days with no loss.
        assertEquals(0, overflow)
        assertEquals(2, placements.size)
        assertEquals(100, placements.sumOf { it.minutes })
        assertTrue(placements.all { it.minutes >= 20 })
    }

    @Test
    fun placeReportsOverflowWhenTheWindowIsTooSmall() {
        val items = listOf(CarryItem(1, 100, 10, "LEARNING", "A", today.minusDays(3), 120, 1))
        val (placements, overflow) = RecoveryEngine.place(items, mapOf(today to 60), 45)
        assertEquals(60, placements.sumOf { it.minutes })
        assertEquals(60, overflow)
        assertEquals(120, placements.sumOf { it.minutes } + overflow)
    }

    @Test
    fun placeKeepsRecoveryDaysNarrow() {
        val items = (1L..4L).map {
            CarryItem(it, it, 10, "LEARNING", "T$it", today.minusDays(4), 30, 1)
        }
        val slots = mapOf(today to 600)
        val (placements, overflow) = RecoveryEngine.place(items, slots, 45)
        assertEquals(3, placements.map { it.topicId }.distinct().size)
        assertEquals(30, overflow)
    }

    @Test
    fun previewIsNullWhenRecoveryIsOff() {
        val snapshot = snapshot(profile = profile(enabled = false))
        assertNull(RecoveryEngine.preview(snapshot, today))
    }

    @Test
    fun previewPlacesCarryInTheWeekendWindow() {
        val snapshot = snapshot(
            blocks = listOf(
                block(1, today.minusDays(4), minutes = 90),
                block(2, today.minusDays(3), minutes = 60),
            ),
        )
        val preview = RecoveryEngine.preview(snapshot, today)!!
        // The window is this weekend, so the target week starts on Monday.
        assertEquals(monday, preview.targetWeekStart)
        assertEquals(monday.minusWeeks(1), preview.sourceWeekStart)
        assertTrue(preview.hasWork)
        assertEquals(150, preview.carryMinutes)
        assertEquals(150, preview.placedMinutes)
        assertEquals(0, preview.overflowMinutes)
        assertTrue(preview.placements.all { !it.date.isBefore(today) })
        assertTrue(preview.reservedMinutes >= 150)
        assertTrue(preview.slots.keys.all { it in preview.windowDates })
    }

    @Test
    fun weekendTargetStaysInTheCurrentWeek() {
        // The weekend is always ahead of or on today, so it stays this week.
        assertEquals(
            monday,
            RecoveryEngine.targetWeekStart(monday.plusDays(6), 1, RecoveryPolicy.default),
        )
        assertEquals(
            monday,
            RecoveryEngine.targetWeekStart(monday.plusDays(2), 1, RecoveryPolicy.default),
        )
    }

    @Test
    fun offDayAfterTheWindowTargetsNextWeek() {
        val policy = RecoveryPolicy(mode = RecoveryWindowMode.OFF_DAY, dayOfWeek = 3) // Wednesday
        assertEquals(
            monday.plusWeeks(1),
            RecoveryEngine.targetWeekStart(monday.plusDays(3), 1, policy),
        )
    }

    @Test
    fun cleanWeekRequiresNinetyPercentCompletion() {
        val week = monday.minusWeeks(1)
        val done = listOf(
            block(1, week, minutes = 50, status = "DONE"),
            block(2, week.plusDays(1), minutes = 40, status = "DONE"),
        )

        // 90 / 100 = 90%: clean.
        assertTrue(ShieldEngine.isCleanWeek(done, emptyList(), week, 1))

        // 50 / 100: not clean.
        assertFalse(
            ShieldEngine.isCleanWeek(
                listOf(block(1, week, minutes = 50, status = "DONE"), block(2, week.plusDays(1), minutes = 50)),
                emptyList(), week, 1,
            ),
        )

        // Logs can cover the rest.
        assertTrue(
            ShieldEngine.isCleanWeek(
                listOf(block(1, week, minutes = 50, status = "DONE"), block(2, week.plusDays(1), minutes = 50)),
                listOf(session(1, week.plusDays(1), minutes = 45)),
                week, 1,
            ),
        )

        // Moved work does not count, and an empty week is never clean.
        assertFalse(ShieldEngine.isCleanWeek(emptyList(), emptyList(), week, 1))
        assertFalse(
            ShieldEngine.isCleanWeek(
                listOf(block(1, week, minutes = 60, status = "MOVED")),
                emptyList(), week, 1,
            ),
        )
    }

    @Test
    fun aDismissedReviewHidesTheBannerForTheRestOfTheDay() {
        fun review(at: LocalDate) = WeeklyReviewEntity(
            projectId = TestFixtures.PROJECT_ID,
            sourceWeekStartDate = Dates.format(monday.minusWeeks(1)),
            targetWeekStartDate = Dates.format(monday),
            status = "DISMISSED",
            updatedAt = at.atTime(12, 0)
                .atZone(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli(),
            createdAt = 1,
        )
        val work = listOf(block(1, today.minusDays(2)))

        val dismissedToday = RecoveryEngine.preview(
            snapshot(blocks = work, reviews = listOf(review(today))),
            today,
        )!!
        assertTrue(dismissedToday.dismissedToday)
        assertTrue("the work is still visible, only the banner is quiet", dismissedToday.hasWork)

        val dismissedYesterday = RecoveryEngine.preview(
            snapshot(blocks = work, reviews = listOf(review(today.minusDays(1)))),
            today,
        )!!
        assertFalse(dismissedYesterday.dismissedToday)
    }

    @Test
    fun previewReadsStreakAndShieldBalance() {
        val lastWeekTarget = monday.minusWeeks(1)
        // Previous streak = the review row for the source week (last week).
        val snapshot = snapshot(
            blocks = listOf(block(1, today.minusDays(4), minutes = 90)),
            reviews = listOf(
                WeeklyReviewEntity(
                    projectId = TestFixtures.PROJECT_ID,
                    sourceWeekStartDate = Dates.format(lastWeekTarget.minusWeeks(1)),
                    targetWeekStartDate = Dates.format(lastWeekTarget),
                    streakAfter = 4,
                    createdAt = 1,
                    updatedAt = 1,
                ),
            ),
            shieldEvents = listOf(
                RecoveryShieldEventEntity(
                    projectId = 1, type = "EARNED", weekStartDate = "2026-01-01", createdAt = 1,
                ),
            ),
        )
        val preview = RecoveryEngine.preview(snapshot, today)!!
        assertEquals(4, preview.streakWeeks)
        assertEquals(1, preview.shieldBalance)
        assertFalse(preview.needsShield)
    }

    @Test
    fun previewDistinguishesShieldSpentFromNoShieldRecovery() {
        val work = listOf(block(1, today.minusDays(4), minutes = 90))
        val targetWeek = monday // preview target week for a Saturday today
        val spentThisWeek = snapshot(
            blocks = work,
            shieldEvents = listOf(
                RecoveryShieldEventEntity(
                    projectId = 1,
                    type = "SPENT",
                    weekStartDate = Dates.format(targetWeek),
                    createdAt = 1,
                ),
            ),
        )
        val spentOldWeek = snapshot(
            blocks = work,
            shieldEvents = listOf(
                RecoveryShieldEventEntity(
                    projectId = 1,
                    type = "SPENT",
                    weekStartDate = Dates.format(targetWeek.minusWeeks(1)),
                    createdAt = 1,
                ),
            ),
        )

        assertTrue(RecoveryEngine.preview(spentThisWeek, today)!!.shieldSpentThisWeek)
        assertFalse(RecoveryEngine.preview(spentOldWeek, today)!!.shieldSpentThisWeek)
    }

    @Test
    fun previewExposesCleanWeekEligibilityAndExistingReviewState() {
        val source = monday.minusWeeks(1)
        val cleanBlocks = listOf(
            block(1, source, minutes = 60, status = "DONE"),
            block(2, source.plusDays(1), minutes = 60, status = "DONE"),
        )

        val eligible = RecoveryEngine.preview(snapshot(blocks = cleanBlocks), today)!!
        assertTrue(eligible.cleanWeekEligible)
        assertTrue(eligible.weekReviewEligible)
        assertFalse(eligible.reviewCompleted)
        assertNull(eligible.existingReview)
        assertFalse(eligible.hasWork)

        val settledRow = WeeklyReviewEntity(
            projectId = TestFixtures.PROJECT_ID,
            sourceWeekStartDate = Dates.format(source),
            targetWeekStartDate = Dates.format(monday),
            status = "SETTLED",
            clean = true,
            streakAfter = 1,
            batches = 1,
            createdAt = 1,
            updatedAt = 1,
        )
        val settled = RecoveryEngine.preview(
            snapshot(blocks = cleanBlocks, reviews = listOf(settledRow)),
            today,
        )!!
        assertTrue(settled.reviewCompleted)
        assertFalse(settled.weekReviewEligible)
        assertFalse(settled.cleanWeekEligible)
        assertEquals(settledRow, settled.existingReview)

        // A "Later" dismissal (no batches yet) postpones but does not count as recorded.
        val dismissed = settledRow.copy(status = "DISMISSED", batches = 0)
        val postponed = RecoveryEngine.preview(
            snapshot(blocks = cleanBlocks, reviews = listOf(dismissed)),
            today,
        )!!
        assertFalse(postponed.reviewCompleted)
        assertTrue(postponed.cleanWeekEligible)

        // Pending carry keeps the clean-week path unavailable.
        val withCarry = RecoveryEngine.preview(
            snapshot(blocks = cleanBlocks + block(3, today.minusDays(2), minutes = 60)),
            today,
        )!!
        assertTrue(withCarry.hasWork)
        assertFalse(withCarry.weekReviewEligible)
        assertFalse(withCarry.cleanWeekEligible)

        // A week without a plan is not eligible for a clean-week record.
        val noPlan = RecoveryEngine.preview(snapshot(), today)!!
        assertFalse(noPlan.weekReviewEligible)
        assertFalse(noPlan.cleanWeekEligible)
    }
}
