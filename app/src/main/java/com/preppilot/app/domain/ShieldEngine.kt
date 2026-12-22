package com.preppilot.app.domain

import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
import com.preppilot.app.data.db.StudySessionEntity
import java.time.LocalDate

/**
 * Recovery shields: the only gamified reward in v1.
 *
 * A clean week earns a deterministic roll (never re-rolled by reopening the
 * screen), a shield covers one recovery week, and the bank is capped at three.
 * Nothing here blocks studying: with no shield the learner can still recover,
 * they just restart the streak.
 */
object ShieldEngine {
    const val MAX_SHIELDS = 3

    const val CHANCE_AT_ZERO = 0.35
    const val CHANCE_AT_ONE = 0.18
    const val CHANCE_AT_TWO = 0.08
    const val CHANCE_AT_THREE = 0.0
    const val PITY_CHANCE = 0.60
    const val PITY_MIN_STREAK = 4

    /** Completion share that counts as a full week (logs cover the rest). */
    const val CLEAN_COMPLETION_PCT = 90.0

    fun balance(events: List<RecoveryShieldEventEntity>): Int {
        val earned = events.count { it.type == TYPE_EARNED }
        val spent = events.count { it.type == TYPE_SPENT }
        return (earned - spent).coerceIn(0, MAX_SHIELDS)
    }

    fun chanceFor(balance: Int, streak: Int): Double = when {
        balance >= MAX_SHIELDS -> CHANCE_AT_THREE
        balance == 2 -> CHANCE_AT_TWO
        balance == 1 -> CHANCE_AT_ONE
        streak >= PITY_MIN_STREAK -> PITY_CHANCE
        else -> CHANCE_AT_ZERO
    }

    /**
     * Deterministic per project/week roll. The seed only depends on stable
     * inputs, so restores and reopens give the same answer.
     */
    fun roll(projectId: Long, sourceWeekStart: LocalDate, balance: Int, streak: Int): Boolean {
        val chance = chanceFor(balance, streak)
        if (chance <= 0.0) return false
        val seed = projectId * 1_000_003L + sourceWeekStart.toEpochDay()
        return unitDouble(seed) < chance
    }

    /**
     * A source week is clean when it had a plan, nothing was carried out of it,
     * and at least 90% of its planned minutes are done (ticked blocks plus
     * logged coverage).
     */
    fun isCleanWeek(
        blocks: List<DailyPlanBlockEntity>,
        sessions: List<StudySessionEntity>,
        sourceWeekStart: LocalDate,
        weekStartDay: Int,
    ): Boolean {
        val week = Dates.weekDays(sourceWeekStart).map { Dates.format(it) }.toSet()
        val weekBlocks = blocks.filter { it.date in week && !it.isRecovery }
        val planned = weekBlocks
            .filter { it.status != BlockStatus.MOVED.name && it.status != BlockStatus.SKIPPED.name }
            .sumOf { it.plannedMinutes }
        if (planned <= 0) return false
        val done = weekBlocks
            .filter { it.status == BlockStatus.DONE.name }
            .sumOf { it.plannedMinutes }
        val coverage = RecoveryEngine.coverageByBlock(weekBlocks, sessions).values.sum()
        val completed = minOf(planned, done + coverage)
        val completionPct = completed.toDouble() / planned * 100.0
        return completionPct >= CLEAN_COMPLETION_PCT
    }

    /** Streak after a settled review, per the contract in the plan. */
    fun streakAfter(
        previousStreak: Int,
        cleanSourceWeek: Boolean,
        placedMinutes: Int,
        shieldSpent: Boolean,
        shieldAlreadySpentThisWeek: Boolean,
        sourceWeekHadPlan: Boolean,
    ): Int = when {
        cleanSourceWeek -> previousStreak + 1
        placedMinutes > 0 && (shieldSpent || shieldAlreadySpentThisWeek) -> previousStreak
        placedMinutes > 0 -> 0
        !sourceWeekHadPlan -> previousStreak
        else -> 0
    }

    const val TYPE_EARNED = "EARNED"
    const val TYPE_SPENT = "SPENT"

    // ------------------------------------------------------------- SplitMix64
    // Tiny, dependency-free PRNG so the roll is stable across platforms and
    // unit-testable without java.util.Random.
    private fun unitDouble(seed: Long): Double {
        val mixed = mix(seed)
        // 53 bits of mantissa from the top of the mixed value.
        return (mixed ushr 11) * (1.0 / (1L shl 53))
    }

    fun mix(value: Long): Long {
        var z = value + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}
