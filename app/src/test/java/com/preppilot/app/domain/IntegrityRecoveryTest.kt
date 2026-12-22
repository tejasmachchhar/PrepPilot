package com.preppilot.app.domain

import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
import com.preppilot.app.data.db.WeeklyReviewEntity
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class IntegrityRecoveryTest {

    private val monday: LocalDate = LocalDate.of(2026, 1, 5)

    private fun block(id: Long, date: LocalDate, recovery: Boolean = true) = DailyPlanBlockEntity(
        id = id,
        projectId = TestFixtures.PROJECT_ID,
        date = Dates.format(date),
        topicId = 100L,
        label = "Recovery",
        kind = "REVISION",
        plannedMinutes = 45,
        isLocked = true,
        isRecovery = recovery,
    )

    private fun review(
        target: LocalDate = monday,
        carried: Int = 120,
        placed: Int = 90,
        overflow: Int = 30,
        streak: Int = 2,
        status: String = "SETTLED",
    ) = WeeklyReviewEntity(
        id = 1,
        projectId = TestFixtures.PROJECT_ID,
        sourceWeekStartDate = Dates.format(target.minusWeeks(1)),
        targetWeekStartDate = Dates.format(target),
        status = status,
        carriedMinutes = carried,
        placedMinutes = placed,
        overflowMinutes = overflow,
        streakAfter = streak,
        createdAt = 1,
        updatedAt = 1,
    )

    private fun snapshot(
        reviews: List<WeeklyReviewEntity> = emptyList(),
        blocks: List<DailyPlanBlockEntity> = emptyList(),
        shields: List<RecoveryShieldEventEntity> = emptyList(),
    ) = ProjectSnapshot(
        project = TestFixtures.project(),
        subjects = listOf(TestFixtures.subject()),
        topics = listOf(TestFixtures.topic()),
        blocks = blocks,
        reviews = reviews,
        shieldEvents = shields,
        settings = TestFixtures.settings(),
    )

    @Test
    fun reconciledReviewProducesNoRecoveryIssue() {
        val issues = IntegrityChecker.check(
            snapshot(
                reviews = listOf(review()),
                blocks = listOf(block(1, monday), block(2, monday)),
            ),
            monday.plusDays(2),
        )
        assertTrue(issues.none { it.category == "Recovery" })
    }

    @Test
    fun unreconciledMinutesAreReported() {
        val issues = IntegrityChecker.check(
            snapshot(reviews = listOf(review(overflow = 0))),
            monday.plusDays(2),
        )
        assertTrue(issues.any { it.title == "Recovery minutes do not reconcile" })
    }

    @Test
    fun blocksWithoutASettlementAreReported() {
        val issues = IntegrityChecker.check(
            snapshot(blocks = listOf(block(1, monday))),
            monday.plusDays(2),
        )
        assertTrue(issues.any { it.title == "Recovery blocks without a settlement" })
    }

    @Test
    fun reviewTargetMustBeAWeekStart() {
        val issues = IntegrityChecker.check(
            snapshot(reviews = listOf(review(target = monday.plusDays(2)))),
            monday.plusDays(2),
        )
        assertTrue(issues.any { it.title == "Recovery review target is not a week start" })
    }

    @Test
    fun negativeStreakIsAnError() {
        val issues = IntegrityChecker.check(
            snapshot(reviews = listOf(review(streak = -2))),
            monday.plusDays(2),
        )
        assertTrue(
            issues.any { it.title == "Negative recovery streak" && it.severity == IssueSeverity.ERROR },
        )
    }

    @Test
    fun overspendingShieldsIsReported() {
        val schield = { type: String, week: String ->
            RecoveryShieldEventEntity(
                projectId = 1, type = type, weekStartDate = week, createdAt = 1,
            )
        }
        val issues = IntegrityChecker.check(
            snapshot(
                shields = listOf(schield("EARNED", "2026-01-05"), schield("SPENT", "2026-01-12")),
            ),
            monday.plusDays(2),
        )
        // balance is 0 (clamped), earned 1, spent 1: no inconsistency warning.
        assertTrue(issues.none { it.title == "More shields spent than earned" })

        val over = IntegrityChecker.check(
            snapshot(
                shields = listOf(
                    schield("EARNED", "2026-01-05"),
                    schield("SPENT", "2026-01-12"),
                    schield("SPENT", "2026-01-19"),
                ),
            ),
            monday.plusDays(2),
        )
        assertTrue(over.any { it.title == "More shields spent than earned" })
    }
}
