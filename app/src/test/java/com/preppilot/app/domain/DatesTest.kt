package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class DatesTest {

    @Test
    fun weekStartHonoursConfiguredDay() {
        val wednesday = LocalDate.of(2026, 1, 7)
        assertEquals(LocalDate.of(2026, 1, 5), Dates.weekStart(wednesday, 1))
        assertEquals(LocalDate.of(2026, 1, 7), Dates.weekStart(wednesday, 3))
        assertEquals(LocalDate.of(2026, 1, 4), Dates.weekStart(wednesday, 7))
    }

    @Test
    fun weeksBetweenIncludesBothEndWeeks() {
        val weeks = Dates.weeksBetween(
            LocalDate.of(2026, 1, 5),
            LocalDate.of(2026, 1, 19),
            1,
        )
        assertEquals(3, weeks.size)
        assertEquals(LocalDate.of(2026, 1, 5), weeks.first())
        assertEquals(LocalDate.of(2026, 1, 19), weeks.last())
    }

    @Test
    fun formatsDurationsForHumans() {
        assertEquals("45m", Dates.formatMinutes(45))
        assertEquals("2h", Dates.formatMinutes(120))
        assertEquals("2h 15m", Dates.formatMinutes(135))
        assertEquals("1h", Dates.formatHours(1.0))
        assertEquals("1.5h", Dates.formatHours(1.5))
    }

    @Test
    fun parsesOnlyValidIsoDates() {
        assertEquals(LocalDate.of(2026, 2, 3), Dates.parse("2026-02-03"))
        assertNull(Dates.parse("03/02/2026"))
        assertNull(Dates.parse(null))
    }

    @Test
    fun fileStampIsFilesystemSafeAndSecondPrecise() {
        val stamp = Dates.fileStamp(LocalDateTime.of(2026, 12, 12, 9, 5, 7))
        assertEquals("2026-12-12_09-05-07", stamp)
        assertTrue(stamp.matches(Regex("^[A-Za-z0-9._-]+$")))
        assertTrue(
            Dates.fileStamp(LocalDateTime.of(2026, 12, 12, 9, 5, 7)) !=
                Dates.fileStamp(LocalDateTime.of(2026, 12, 12, 9, 5, 8)),
        )
    }
}
