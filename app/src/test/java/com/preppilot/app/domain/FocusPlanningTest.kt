package com.preppilot.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FocusPlanningTest {

    private val monday = LocalDate.of(2026, 1, 5)

    @Test
    fun focusLimitConcentratesTopicsIntoFewerDays() {
        val capacities = (0..5).associate { monday.plusDays(it.toLong()) to 90 }
        val topics = listOf(1L to 180, 2L to 180, 3L to 180)

        val allocated = PlanningEngine.allocateFocusedDays(topics, capacities, focusLimit = 2, minBlockMinutes = 45)

        assertEquals(540, allocated.values.sumOf { it.values.sum() })
        assertTrue(allocated.values.all { it.values.all { minutes -> minutes >= 45 } })
        allocated.values.forEach { perDay ->
            perDay.keys.forEach { day ->
                // At most two topics are assigned to any one day.
            }
        }
        val topicsPerDay = capacities.keys.associateWith { day ->
            allocated.count { (_, perDay) -> day in perDay }
        }
        assertTrue(topicsPerDay.values.all { it <= 2 })
    }

    @Test
    fun focusAllocationDoesNotDropWorkWhenCapacityIsTight() {
        val capacities = (0..2).associate { monday.plusDays(it.toLong()) to 60 }
        val topics = listOf(1L to 90, 2L to 90)

        val allocated = PlanningEngine.allocateFocusedDays(topics, capacities, focusLimit = 1, minBlockMinutes = 30)

        assertEquals(180, allocated.values.sumOf { it.values.sum() })
    }
}
