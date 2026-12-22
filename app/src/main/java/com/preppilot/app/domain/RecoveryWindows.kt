package com.preppilot.app.domain

import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * One week's recovery window after the reserve has been distributed over days.
 *
 * [reservedMinutesByDate] is the space still kept free for recovery in this
 * week. Recovery blocks that are already placed are *not* part of it: the
 * caller's usable capacity has already had those locked minutes removed, so
 * counting them again would double-book the day.
 */
data class RecoveryWeek(
    val weekStart: LocalDate,
    val windowDates: List<LocalDate>,
    val reservedMinutesByDate: Map<LocalDate, Int>,
    val contentMinutesByDate: Map<LocalDate, Int>,
    val reservedMinutes: Int,
    val contentMinutes: Int,
    val usableMinutes: Int,
    val alreadyPlacedMinutes: Int = 0,
    val warnings: List<String> = emptyList(),
) {
    /** Total size of the window, including recovery already placed in it. */
    val windowMinutes: Int get() = reservedMinutes + alreadyPlacedMinutes

    /** Free space in the window for new recovery blocks. */
    val freeWindowMinutes: Int get() = reservedMinutes
}

/**
 * Turns a policy into per-day reserves.
 *
 * ```
 * U_w = Σ usable(d)
 * R_w = clamp(round5(U_w * pct), 0, floor(U_w * 0.25))
 * C_w = U_w - R_w
 * ```
 *
 * Guard rails: weeks below 120 usable minutes, weeks whose first partial
 * portion is shorter than three days, and weeks where the reserve would be
 * smaller than one study block keep `R_w = 0`.
 */
object RecoveryWindows {

    fun forWeeks(
        usableByDate: Map<LocalDate, Int>,
        weekStartDay: Int,
        policy: RecoveryPolicy,
        existingRecoveryByDate: Map<LocalDate, Int> = emptyMap(),
        projectStart: LocalDate? = null,
        projectEnd: LocalDate? = null,
        minBlockMinutes: Int = 45,
    ): List<RecoveryWeek> {
        val byWeek = usableByDate
            .filterValues { it > 0 }
            .toSortedMap()
            .entries
            .groupBy { Dates.weekStart(it.key, weekStartDay) }
            .toSortedMap()

        return byWeek.map { (weekStart, entries) ->
            buildWeek(
                weekStart = weekStart,
                usableByDate = entries.associate { it.key to it.value },
                weekStartDay = weekStartDay,
                policy = policy,
                existingRecoveryByDate = existingRecoveryByDate,
                projectStart = projectStart,
                projectEnd = projectEnd,
                minBlockMinutes = minBlockMinutes,
            )
        }
    }

    /** Reserve for a single week, exposed for tests and the impact preview. */
    fun reserveFor(usableMinutes: Int, policy: RecoveryPolicy, minBlockMinutes: Int = 45): Int {
        if (!policy.active || usableMinutes < RecoveryPolicy.MIN_WEEKLY_MINUTES) return 0
        val raw = usableMinutes * policy.reservePct / 100.0
        val rounded = roundTo5(raw)
        val cap = floor(usableMinutes * RecoveryPolicy.MAX_PCT / 100.0).toInt()
        val reserve = min(rounded, cap)
        return if (reserve < minBlockMinutes) 0 else roundTo5(reserve.toDouble())
    }

    fun roundTo5(value: Double): Int = (value / 5.0).roundToInt() * 5

    private fun buildWeek(
        weekStart: LocalDate,
        usableByDate: Map<LocalDate, Int>,
        weekStartDay: Int,
        policy: RecoveryPolicy,
        existingRecoveryByDate: Map<LocalDate, Int>,
        projectStart: LocalDate?,
        projectEnd: LocalDate?,
        minBlockMinutes: Int,
    ): RecoveryWeek {
        val warnings = mutableListOf<String>()
        val weekDates = Dates.weekDays(weekStart)
        val usable = weekDates.sumOf { usableByDate[it] ?: 0 }
        val alreadyPlacedByDate = weekDates
            .associateWith { existingRecoveryByDate[it] ?: 0 }
            .filterValues { it > 0 }
        val alreadyPlaced = alreadyPlacedByDate.values.sum()

        // Recovery blocks already placed are real work: whatever the policy,
        // they reduce the day. With the window active they sit inside it.
        val contentWithoutWindow = weekDates.associateWith { date ->
            max(0, (usableByDate[date] ?: 0) - (alreadyPlacedByDate[date] ?: 0))
        }

        if (!policy.active) {
            return RecoveryWeek(
                weekStart = weekStart,
                windowDates = emptyList(),
                reservedMinutesByDate = emptyMap(),
                contentMinutesByDate = contentWithoutWindow,
                reservedMinutes = 0,
                contentMinutes = contentWithoutWindow.values.sum(),
                usableMinutes = usable,
                alreadyPlacedMinutes = alreadyPlaced,
            )
        }

        val firstPartial = projectStart != null &&
            !projectStart.isAfter(weekStart.plusDays(6)) &&
            Dates.daysBetween(projectStart, weekStart.plusDays(6)) < 2
        if (firstPartial) {
            warnings += "The first partial week keeps no recovery window."
        }

        val reserve = if (firstPartial) 0 else reserveFor(usable, policy, minBlockMinutes)
        if (reserve == 0) {
            if (usable in 1 until RecoveryPolicy.MIN_WEEKLY_MINUTES) {
                warnings += "This week is too small for a recovery window."
            }
            return RecoveryWeek(
                weekStart = weekStart,
                windowDates = emptyList(),
                reservedMinutesByDate = emptyMap(),
                contentMinutesByDate = contentWithoutWindow,
                reservedMinutes = 0,
                contentMinutes = contentWithoutWindow.values.sum(),
                usableMinutes = usable,
                alreadyPlacedMinutes = alreadyPlaced,
                warnings = warnings,
            )
        }

        var windowDates = windowDatesFor(weekStart, weekStartDay, policy)
            .filter { (usableByDate[it] ?: 0) > 0 }
        if (windowDates.isEmpty()) {
            // e.g. an off day that is always 0 h: fall back to every day.
            windowDates = weekDates.filter { (usableByDate[it] ?: 0) > 0 }
            if (windowDates.isNotEmpty()) {
                warnings += "The chosen recovery day has no time this week; the window is spread across the week."
            }
        }
        if (windowDates.isEmpty()) {
            return RecoveryWeek(
                weekStart = weekStart,
                windowDates = emptyList(),
                reservedMinutesByDate = emptyMap(),
                contentMinutesByDate = contentWithoutWindow,
                reservedMinutes = 0,
                contentMinutes = contentWithoutWindow.values.sum(),
                usableMinutes = usable,
                alreadyPlacedMinutes = alreadyPlaced,
                warnings = warnings + "No day this week has free time.",
            )
        }

        // The window's target size is the reserve; anything already placed
        // inside it reduces the space still held free for top-ups.
        val freeTarget = max(0, reserve - alreadyPlaced)
        val headroom = weekDates.associateWith { date ->
            max(0, (usableByDate[date] ?: 0) - (alreadyPlacedByDate[date] ?: 0))
        }
        val reserved = if (freeTarget <= 0) {
            emptyMap()
        } else {
            distribute(
                total = freeTarget,
                days = windowDates,
                usableByDate = headroom,
                capShare = RecoveryPolicy.MAX_DAY_SHARE,
            )
        }
        val reservedTotal = reserved.values.sum()
        if (reservedTotal < freeTarget && reservedTotal < minBlockMinutes) {
            warnings += "The window could not hold a full study block this week."
        }
        val contentByDate = weekDates.associateWith { date ->
            max(0, (usableByDate[date] ?: 0) - (alreadyPlacedByDate[date] ?: 0) - (reserved[date] ?: 0))
        }
        return RecoveryWeek(
            weekStart = weekStart,
            windowDates = windowDates.filter {
                (reserved[it] ?: 0) > 0 || (alreadyPlacedByDate[it] ?: 0) > 0
            }.sorted(),
            reservedMinutesByDate = reserved.filterValues { it > 0 },
            contentMinutesByDate = contentByDate,
            reservedMinutes = reservedTotal,
            contentMinutes = contentByDate.values.sum(),
            usableMinutes = usable,
            alreadyPlacedMinutes = alreadyPlaced,
            warnings = warnings,
        )
    }

    private fun windowDatesFor(
        weekStart: LocalDate,
        weekStartDay: Int,
        policy: RecoveryPolicy,
    ): List<LocalDate> = when (policy.mode) {
        RecoveryWindowMode.WEEKEND -> listOf(weekStart.plusDays(5), weekStart.plusDays(6))
        RecoveryWindowMode.OFF_DAY -> {
            val day = if (policy.dayOfWeek in 1..7) policy.dayOfWeek else weekStartDay
            listOf(weekStart.plusDays(((day - weekStartDay + 7) % 7).toLong()))
        }
        RecoveryWindowMode.BALANCED -> Dates.weekDays(weekStart)
        RecoveryWindowMode.NONE -> emptyList()
    }

    /**
     * Splits [total] across [days] in 5-minute units, proportional to usable
     * minutes, never above [capShare] of a day. Deterministic: ties go to the
     * earlier date.
     */
    fun distribute(
        total: Int,
        days: List<LocalDate>,
        usableByDate: Map<LocalDate, Int>,
        capShare: Double = RecoveryPolicy.MAX_DAY_SHARE,
    ): Map<LocalDate, Int> {
        if (total <= 0 || days.isEmpty()) return emptyMap()
        val ordered = days.distinct().sorted()
        val usable = ordered.associateWith { (usableByDate[it] ?: 0).coerceAtLeast(0) }
        val usableTotal = usable.values.sum()
        if (usableTotal <= 0) return emptyMap()
        val cap = ordered.associateWith { day ->
            val limit = floor(usable.getValue(day) * capShare / 5.0).coerceAtLeast(0.0)
            (limit * 5).toInt()
        }
        val out = ordered.associateWith { 0 }.toMutableMap()
        var unitsLeft = total / 5
        while (unitsLeft > 0) {
            val candidates = ordered.filter { out.getValue(it) + 5 <= cap.getValue(it) }
            if (candidates.isEmpty()) break
            val best = candidates.maxWithOrNull(
                compareBy<LocalDate> { day ->
                    total.toDouble() * usable.getValue(day) / usableTotal - out.getValue(day)
                }.thenBy { -it.toEpochDay() },
            ) ?: break
            out[best] = out.getValue(best) + 5
            unitsLeft--
        }
        return out.filterValues { it > 0 }
    }
}
