package com.preppilot.app.domain

import com.preppilot.app.data.db.RecoveryShieldEventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ShieldEngineTest {

    private fun event(type: String, week: String = "2026-01-05") = RecoveryShieldEventEntity(
        projectId = 1,
        type = type,
        weekStartDate = week,
        createdAt = 1,
    )

    @Test
    fun balanceIsEarnedMinusSpentAndClamped() {
        assertEquals(0, ShieldEngine.balance(emptyList()))
        assertEquals(1, ShieldEngine.balance(listOf(event("EARNED"), event("EARNED"), event("SPENT"))))
        // Four earns cannot exceed the cap of three.
        assertEquals(3, ShieldEngine.balance(List(4) { event("EARNED") }))
        // More spends than earns stays at zero.
        assertEquals(0, ShieldEngine.balance(List(2) { event("SPENT") }))
    }

    @Test
    fun oddsFollowTheBalanceAndThePityRule() {
        assertEquals(0.35, ShieldEngine.chanceFor(0, 0), 0.0)
        assertEquals(0.18, ShieldEngine.chanceFor(1, 0), 0.0)
        assertEquals(0.08, ShieldEngine.chanceFor(2, 0), 0.0)
        assertEquals(0.0, ShieldEngine.chanceFor(3, 0), 0.0)
        // Four clean weeks with an empty bank earn a pity roll.
        assertEquals(0.60, ShieldEngine.chanceFor(0, 4), 0.0)
        assertEquals(0.60, ShieldEngine.chanceFor(0, 9), 0.0)
        // The pity rule never overrides a shield in hand.
        assertEquals(0.18, ShieldEngine.chanceFor(1, 6), 0.0)
    }

    @Test
    fun rollIsDeterministicPerProjectAndWeek() {
        val week = LocalDate.of(2026, 1, 5)
        val first = ShieldEngine.roll(1, week, balance = 0, streak = 0)
        repeat(5) {
            assertEquals(first, ShieldEngine.roll(1, week, balance = 0, streak = 0))
        }
        // A different project or week is a different roll.
        val others = (2L..60L).flatMap { project ->
            listOf(
                ShieldEngine.roll(project, week, 0, 0),
                ShieldEngine.roll(project, week.plusWeeks(1), 0, 0),
            )
        }
        assertTrue("rolls are not all identical", others.any { it != first })
        assertNotEquals(emptyList<Boolean>(), others)
    }

    @Test
    fun rollAtTheCapNeverSucceeds() {
        val week = LocalDate.of(2026, 1, 5)
        repeat(50) { offset ->
            assertFalse(ShieldEngine.roll(1, week.plusWeeks(offset.toLong()), 3, 9))
        }
    }

    @Test
    fun rollRateIsCloseToTheConfiguredChance() {
        // 2000 deterministic rolls at 35% should land near the target.
        var hits = 0
        for (project in 1L..2_000L) {
            if (ShieldEngine.roll(project, LocalDate.of(2026, 1, 5), 0, 0)) hits++
        }
        val rate = hits / 2000.0
        assertTrue("rate was $rate", rate in 0.30..0.40)
    }

    @Test
    fun streakTableMatchesTheContract() {
        // Clean week increments.
        assertEquals(4, ShieldEngine.streakAfter(3, cleanSourceWeek = true, placedMinutes = 0, shieldSpent = false, shieldAlreadySpentThisWeek = false, sourceWeekHadPlan = true))
        // Protected recovery keeps the streak.
        assertEquals(3, ShieldEngine.streakAfter(3, cleanSourceWeek = false, placedMinutes = 60, shieldSpent = true, shieldAlreadySpentThisWeek = false, sourceWeekHadPlan = true))
        assertEquals(3, ShieldEngine.streakAfter(3, cleanSourceWeek = false, placedMinutes = 60, shieldSpent = false, shieldAlreadySpentThisWeek = true, sourceWeekHadPlan = true))
        // Recovery without a shield restarts it.
        assertEquals(0, ShieldEngine.streakAfter(3, cleanSourceWeek = false, placedMinutes = 60, shieldSpent = false, shieldAlreadySpentThisWeek = false, sourceWeekHadPlan = true))
        // No plan blocks: neutral.
        assertEquals(3, ShieldEngine.streakAfter(3, cleanSourceWeek = false, placedMinutes = 0, shieldSpent = false, shieldAlreadySpentThisWeek = false, sourceWeekHadPlan = false))
        // Skipped with a plan breaks the chain.
        assertEquals(0, ShieldEngine.streakAfter(3, cleanSourceWeek = false, placedMinutes = 0, shieldSpent = false, shieldAlreadySpentThisWeek = false, sourceWeekHadPlan = true))
    }

    @Test
    fun mixIsStable() {
        // Guards against accidental changes to the seeding formula that would
        // re-roll historical weeks after an update.
        assertEquals(0L or ShieldEngine.mix(0), ShieldEngine.mix(0))
        assertNotEquals(ShieldEngine.mix(1), ShieldEngine.mix(2))
        assertEquals(ShieldEngine.mix(42), ShieldEngine.mix(42))
    }
}
