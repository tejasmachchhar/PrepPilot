package com.preppilot.app.data.backup

import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
import com.preppilot.app.data.db.WeeklyReviewEntity
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R1: backup format v3 must carry the weekly-recovery state in both
 * directions, and it must stay readable when the fields are absent (v2 files).
 */
class RecoveryBackupTest {

    @Test
    fun backupVersionIsThree() {
        assertEquals(3, BackupManager.VERSION)
    }

    @Test
    fun profileRoundTripPreservesRecoveryWindow() {
        val profile = AvailabilityProfileEntity(
            id = 5,
            projectId = 2,
            mode = "ADVANCED",
            weeklyTargetHours = 24.0,
            recoveryEnabled = true,
            recoveryMode = "OFF_DAY",
            recoveryReservePct = 15.0,
            recoveryDayOfWeek = 3,
        )
        assertEquals(
            profile,
            BackupManager.decodeProfile(BackupManager.encodeProfile(profile)),
        )
    }

    @Test
    fun v2ProfileJsonDefaultsRecoveryOff() {
        // A v2 backup has no recovery keys at all.
        val legacy = JSONObject()
            .put("id", 1)
            .put("projectId", 1)
            .put("mode", "BASIC")
            .put("weeklyTargetHours", 20.0)
            .put("shiftDaysMask", 0)

        val profile = BackupManager.decodeProfile(legacy)
        assertFalse("restored v2 projects must opt in", profile.recoveryEnabled)
        assertEquals("WEEKEND", profile.recoveryMode)
        assertEquals(10.0, profile.recoveryReservePct, 0.0)
        assertEquals(0, profile.recoveryDayOfWeek)
    }

    @Test
    fun blockRoundTripPreservesRecoveryFlag() {
        val recoveryBlock = DailyPlanBlockEntity(
            id = 9,
            projectId = 1,
            date = "2026-12-20",
            topicId = 3,
            label = "Recovery: Percentage",
            kind = "REVISION",
            plannedMinutes = 45,
            status = "PENDING",
            isLocked = true,
            note = "moved from 12 Dec",
            createdAt = 7,
            isRecovery = true,
        )
        assertEquals(
            recoveryBlock,
            BackupManager.decodeBlock(BackupManager.encodeBlock(recoveryBlock)),
        )

        val legacyJson = JSONObject()
            .put("id", 10).put("projectId", 1).put("date", "2026-01-01")
            .put("label", "x").put("kind", "LEARN").put("plannedMinutes", 60)
            .put("status", "DONE")
        assertFalse(BackupManager.decodeBlock(legacyJson).isRecovery)
    }

    @Test
    fun weeklyReviewRoundTripPreservesSettlement() {
        val placements = JSONArray().apply {
            put(
                JSONObject()
                    .put("date", "2026-12-20")
                    .put("topicId", 3)
                    .put("kind", "REVISION")
                    .put("minutes", 45)
                    .put("sourceBlockId", 50)
                    .put("batchAt", 99),
            )
        }
        val review = WeeklyReviewEntity(
            id = 4,
            projectId = 1,
            sourceWeekStartDate = "2026-12-08",
            targetWeekStartDate = "2026-12-15",
            status = "SETTLED",
            plannedMinutes = 1200,
            completedMinutes = 1080,
            carriedMinutes = 120,
            placedMinutes = 90,
            overflowMinutes = 30,
            reservedMinutes = 180,
            batches = 2,
            shieldSpent = true,
            shieldEarned = false,
            streakAfter = 4,
            clean = false,
            placementsJson = placements.toString(),
            notes = "partial",
            createdAt = 11,
            updatedAt = 12,
        )
        assertEquals(
            review,
            BackupManager.decodeWeeklyReview(BackupManager.encodeWeeklyReview(review)),
        )
    }

    @Test
    fun shieldEventRoundTripPreservesWeek() {
        val event = RecoveryShieldEventEntity(
            id = 6,
            projectId = 1,
            type = "SPENT",
            reason = "week of 15 Dec",
            weekStartDate = "2026-12-15",
            createdAt = 21,
        )
        assertEquals(
            event,
            BackupManager.decodeShieldEvent(BackupManager.encodeShieldEvent(event)),
        )
    }

    @Test
    fun reviewJsonIsStableEnoughForDiffing() {
        val review = WeeklyReviewEntity(
            id = 1,
            projectId = 1,
            sourceWeekStartDate = "2026-12-08",
            targetWeekStartDate = "2026-12-15",
            createdAt = 1,
            updatedAt = 2,
        )
        val once = BackupManager.encodeWeeklyReview(review).toString()
        val twice = BackupManager.encodeWeeklyReview(
            BackupManager.decodeWeeklyReview(JSONObject(once)),
        ).toString()
        assertEquals(once, twice)
        assertTrue(once.contains("\"placementsJson\":\"[]\""))
    }
}
