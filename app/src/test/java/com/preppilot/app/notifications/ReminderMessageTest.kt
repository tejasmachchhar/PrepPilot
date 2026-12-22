package com.preppilot.app.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure text helper used by the daily reminder for pending recovery. */
class ReminderMessageTest {

    @Test
    fun reportsPendingTopicsWithProjectName() {
        assertEquals(
            "3 topic(s) pending recovery — IBPS RRB Clerk",
            ReminderWorker.recoveryReminderMessage(3, "IBPS RRB Clerk"),
        )
    }

    @Test
    fun saysNothingWhenNothingIsPending() {
        assertNull(ReminderWorker.recoveryReminderMessage(0, "IBPS RRB Clerk"))
        assertNull(ReminderWorker.recoveryReminderMessage(-1, "IBPS RRB Clerk"))
    }
}
