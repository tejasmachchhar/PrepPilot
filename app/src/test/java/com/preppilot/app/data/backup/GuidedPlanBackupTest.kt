package com.preppilot.app.data.backup

import com.preppilot.app.data.db.GuidedPlanEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backup schema v4: committed guided plans must survive export → restore. */
class GuidedPlanBackupTest {

    @Test
    fun guidedPlanRoundTripPreservesEveryField() {
        val plan = GuidedPlanEntity(
            id = 12,
            projectId = 3,
            schemaVersion = 1,
            fingerprint = "a".repeat(64),
            documentJson = """{"schemaVersion":1,"plan":{"startDate":"2026-01-01","totalDays":1}}""",
            warningsJson = """["warning one","warning two"]""",
            sourceFormat = "MARKDOWN_TABLE",
            promptTemplateId = "guided-plan-v1",
            promptTemplateVersion = 1,
            sourceReply = "full AI reply",
            createdAt = 100,
            updatedAt = 200,
        )
        val restored = BackupManager.decodeGuidedPlan(BackupManager.encodeGuidedPlan(plan))
        assertEquals(plan, restored)
    }

    @Test
    fun legacyGuidedPlanJsonDefaultsMissingOptionalFields() {
        val legacy = JSONObject()
            .put("id", 1)
            .put("projectId", 2)
            .put("fingerprint", "abc")
            .put("documentJson", "{}")
            .put("createdAt", 5)
            .put("updatedAt", 6)

        val plan = BackupManager.decodeGuidedPlan(legacy)
        assertEquals(1, plan.schemaVersion)
        assertEquals("[]", plan.warningsJson)
        assertNull(plan.sourceFormat)
        assertNull(plan.promptTemplateId)
        assertNull(plan.promptTemplateVersion)
        assertEquals("", plan.sourceReply)
    }

    @Test
    fun backupVersionIsFour() {
        assertEquals(5, BackupManager.VERSION)
        assertTrue(BackupManager.VERSION >= 4)
    }
}
