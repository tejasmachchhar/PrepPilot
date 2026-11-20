package com.preppilot.app.domain

import com.preppilot.app.data.db.AppSettingsEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsDefaultsTest {

    @Test
    fun defaultLearningShareMatchesWorkbookMethodology() {
        // Workbook default is 45% learning / 55% practice-revision.
        assertEquals(0.45, AppSettingsEntity().learningRatio, 0.0001)
        assertEquals(35.0, AppSettingsEntity().revisionSharePct, 0.0001)
        assertEquals(0.85, AppSettingsEntity().planningUtilization, 0.0001)
    }
}
