package com.preppilot.app.domain

import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Generates a realistic, editable plan.
 *
 * Method
 * ------
 * 1. Remaining minutes per topic = estimate - logged time - locked future blocks.
 * 2. Each week's usable minutes = (regular + bonus) * utilisation * (1 - buffer).
 * 3. Weekly minutes are shared between unfinished topics by priority and by how
 *    close their target completion date is. Shares never exceed what a topic
 *    still needs, and leftover capacity flows to the next topic.
 * 4. Each topic's weekly minutes are spread across that week's days in
 *    proportion to the real capacity of each day.
 * 5. Every day/topic slice is split into learning, practice and revision blocks.
 *
 * The plan never silently drops topics: if the workload does not fit, the
 * report states the shortage and how many weeks/capacity are missing.
 *
 * Assumption (documented in the report): topic estimatedHours already covers
 * its full learning + practice + revision effort. Mastery cycles are tracked
 * separately and never add hidden hours to the plan.
 */
object PlanningEngine {

    data class Input(
        val project: ProjectEntity,
        val topics: List<TopicEntity>,
        val subjects: List<SubjectEntity>,
        val phases: List<ExamPhaseEntity>,
        val capacities: Map<LocalDate, Int>, // usable minutes per date (after locked blocks)
        val settings: AppSettingsEntity,
        val fromDate: LocalDate,
        val actualMinutesByTopic: Map<Long, Int> = emptyMap(),
        val lockedMinutesByTopic: Map<Long, Int> = emptyMap(),
        val totalLockedMinutes: Int = 0,
    )

    fun buildPlan(input: Input): PlanResult {
        val warnings = mutableListOf<String>()
        val learningRatio = input.settings.learningRatio.coerceIn(0.0, 1.0)
        val revisionShare = (input.settings.revisionSharePct / 100.0).coerceIn(0.0, 1.0)
        val projectEnd = Dates.parse(input.project.endDate) ?: input.fromDate
        val windowStart = maxDate(input.fromDate, Dates.parse(input.project.startDate) ?: input.fromDate)
        val subjectById = input.subjects.associateBy { it.id }
        val phaseById = input.phases.associateBy { it.id }

        val activeTopics = input.topics.filter { it.isActive && it.deletedAt == null && it.estimatedHours > 0 }
        if (activeTopics.isEmpty()) {
            warnings += "No active topics with estimated hours. Add topics before generating a plan."
        }

        val remaining = activeTopics.associate { topic ->
            val estimated = (topic.estimatedHours.coerceAtLeast(0.0) * 60).roundToInt()
            val done = input.actualMinutesByTopic[topic.id] ?: 0
            val locked = input.lockedMinutesByTopic[topic.id] ?: 0
            topic.id to max(0, estimated - done - locked)
        }.toMutableMap()

        val topicById = activeTopics.associateBy { it.id }
        val weights = activeTopics.associate { topic ->
            topic.id to weightFor(topic, subjectById[topic.subjectId], phaseById, projectEnd, windowStart)
        }

        val usableDates = input.capacities
            .filterKeys { !it.isBefore(windowStart) && !it.isAfter(projectEnd) }
            .filterValues { it > 0 }
            .toSortedMap()

        val weeks = usableDates.keys
            .groupBy { Dates.weekStart(it, input.settings.weekStartDay) }
            .toSortedMap()

        val weekResults = mutableListOf<WeekAllocation>()
        var totalScheduled = 0

        for ((weekStart, dates) in weeks) {
            if (remaining.values.all { it <= 0 }) break
            // Recalculate weights with the current week's urgency.
            val weekWeights = remaining.filterValues { it > 0 }.keys.associateWith { id ->
                topicById[id]?.let { t ->
                    weightFor(
                        t, subjectById[t.subjectId], phaseById, projectEnd,
                        weekStart,
                    )
                } ?: 1.0
            }
            val weekCap = dates.sumOf { input.capacities[it] ?: 0 }
            val allocated = weightedAllocate(weekCap, remaining, weekWeights)
            if (allocated.isEmpty()) continue

            val capByDate = dates.associateWith { input.capacities[it] ?: 0 }
            val blocks = mutableListOf<PlannedBlock>()
            var weekLearning = 0
            var weekPractice = 0
            var weekRevision = 0

            for ((topicId, weekMinutes) in allocated) {
                if (weekMinutes <= 0) continue
                val topic = topicById[topicId] ?: continue
                val perDay = distributeAcrossDays(weekMinutes, capByDate)
                for ((date, minutes) in perDay) {
                    if (minutes <= 0) continue
                    val learning = (minutes * learningRatio).roundToInt().coerceIn(0, minutes)
                    val rest = minutes - learning
                    val revision = (rest * revisionShare).roundToInt().coerceIn(0, rest)
                    val practice = rest - revision
                    if (learning > 0) {
                        blocks += PlannedBlock(
                            date = Dates.format(date), topicId = topic.id, label = topic.name,
                            kind = PlanKind.LEARNING, minutes = learning,
                        )
                        weekLearning += learning
                    }
                    if (practice > 0) {
                        blocks += PlannedBlock(
                            date = Dates.format(date), topicId = topic.id, label = topic.name,
                            kind = PlanKind.PRACTICE, minutes = practice,
                        )
                        weekPractice += practice
                    }
                    if (revision > 0) {
                        blocks += PlannedBlock(
                            date = Dates.format(date), topicId = topic.id, label = topic.name,
                            kind = PlanKind.REVISION, minutes = revision,
                        )
                        weekRevision += revision
                    }
                }
            }

            if (blocks.isNotEmpty()) {
                val planned = blocks.sumOf { it.minutes }
                totalScheduled += planned
                weekResults += WeekAllocation(
                    weekStart = weekStart,
                    plannedMinutes = planned,
                    learningMinutes = weekLearning,
                    practiceMinutes = weekPractice,
                    revisionMinutes = weekRevision,
                    byTopic = allocated,
                    blocks = blocks,
                )
            }
        }

        val totalWorkloadMinutes = activeTopics.sumOf { (it.estimatedHours.coerceAtLeast(0.0) * 60).roundToInt() }
        val activeTopicIds = activeTopics.map { it.id }.toSet()
        // Only sessions and locks for active topics cover the active workload.
        val totalActualMinutes = input.actualMinutesByTopic
            .filterKeys { it in activeTopicIds }.values.sum().coerceAtLeast(0)
        val coveredLockedMinutes = input.lockedMinutesByTopic
            .filterKeys { it in activeTopicIds }.values.sum().coerceAtLeast(0)
        val totalAvailableMinutes = usableDates.values.sum()
        val scheduledWithLocked = totalScheduled + input.totalLockedMinutes
        // Capacities arrive already reduced by utilisation and buffer in the repository.
        val effectiveAvailable = totalAvailableMinutes
        // Past sessions and locked future topic blocks already cover part of the workload.
        val coveredMinutes = scheduledWithLocked + totalActualMinutes
        val remainingAfterLogged = max(0, totalWorkloadMinutes - totalActualMinutes - coveredLockedMinutes)
        val shortageMinutes = max(0, totalWorkloadMinutes - coveredMinutes)
        val overloaded = weekResults.filter { week ->
            val weeksLeft = weekResults.count { !it.weekStart.isBefore(week.weekStart) }
            val remainingWork = totalWorkloadMinutes - totalActualMinutes -
                totalScheduledBefore(weekResults, week.weekStart) - coveredLockedMinutes
            val capacity = week.plannedMinutes.coerceAtLeast(1)
            weeksLeft > 0 && remainingWork / weeksLeft > capacity * 1.05
        }.map { it.weekStart }

        val suggestions = mutableListOf<String>()
        if (shortageMinutes > 15) {
            val shortageHours = shortageMinutes / 60.0
            val avgWeek = weekResults.map { it.plannedMinutes }.takeIf { it.isNotEmpty() }?.average() ?: 0.0
            val extraPerWeek = if (weekResults.isNotEmpty()) shortageMinutes.toDouble() / weekResults.size / 60.0 else 0.0
            suggestions += "Increase weekly study time by about ${Dates.formatHours(extraPerWeek)} " +
                "across the remaining ${weekResults.size} week(s)."
            if (avgWeek > 0) {
                val extraWeeks = kotlin.math.ceil(shortageMinutes / avgWeek).toInt()
                suggestions += "Or extend the preparation end date by about $extraWeeks week(s)."
            }
            suggestions += "Reduce estimated topic hours by at least ${Dates.formatHours(shortageHours)}, " +
                "or exclude low-priority topics from this plan."
            val currentUtil = (input.settings.planningUtilization * 100).roundToInt()
            suggestions += "Raise planning utilisation (currently $currentUtil%) if your days can support it — but keep a realistic buffer."
            if (input.totalLockedMinutes > 0) {
                suggestions += "Locked sessions reserve ${Dates.formatMinutes(input.totalLockedMinutes)}; unlock some to free space."
            }
        }
        if (totalAvailableMinutes == 0) {
            warnings += "No usable study capacity was found between ${Dates.format(windowStart)} and ${Dates.format(projectEnd)}."
        }
        if (input.phases.isEmpty()) {
            warnings += "No examination date configured yet. Add a stage to see countdowns and milestone planning."
        }
        if (input.settings.planningUtilization > 0.95) {
            warnings += "Planning utilisation is above 95%. This leaves no room for delays, mocks or revision overflow."
        }
        if (effectiveAvailable < remainingAfterLogged) {
            warnings += "Usable capacity is ${Dates.formatHours(effectiveAvailable / 60.0)} but remaining workload is " +
                "${Dates.formatHours(remainingAfterLogged / 60.0)}."
        }

        val feasibility = FeasibilityReport(
            totalWorkloadHours = totalWorkloadMinutes / 60.0,
            totalCapacityHours = totalAvailableMinutes / 60.0,
            scheduledHours = scheduledWithLocked / 60.0,
            shortageHours = shortageMinutes / 60.0,
            utilisationPct = if (totalAvailableMinutes > 0) scheduledWithLocked.toDouble() / totalAvailableMinutes * 100.0 else 0.0,
            overloadedWeeks = overloaded,
            suggestions = suggestions,
        )

        return PlanResult(
            projectId = input.project.id,
            weeks = weekResults,
            feasibility = feasibility,
            warnings = warnings,
        )
    }

    private fun totalScheduledBefore(weeks: List<WeekAllocation>, weekStart: LocalDate): Int =
        weeks.filter { it.weekStart.isBefore(weekStart) }.sumOf { it.plannedMinutes }

    private fun weightFor(
        topic: TopicEntity,
        subject: SubjectEntity?,
        phaseById: Map<Long, ExamPhaseEntity>,
        projectEnd: LocalDate,
        reference: LocalDate,
    ): Double {
        val base = Priority.from(topic.priority).weight()
        val phaseDate = topic.phaseId?.let { phaseById[it]?.examDate }
            ?: subject?.phaseId?.let { phaseById[it]?.examDate }
        val deadline = Dates.parse(topic.targetCompletionDate)
            ?: Dates.parse(phaseDate ?: "")
            ?: projectEnd
        val daysLeft = Dates.daysBetween(reference, deadline)
        val urgency = when {
            daysLeft <= 14 -> 1.8
            daysLeft <= 42 -> 1.4
            daysLeft <= 84 -> 1.15
            else -> 1.0
        }
        // A little boost for topics that already started but are unfinished,
        // so momentum does not stall behind fresh low-priority topics.
        return base * urgency
    }

    /**
     * Shares [capMinutes] between topics proportionally to weight, capping each
     * topic at the minutes it still needs and re-flowing leftovers.
     */
    fun weightedAllocate(
        capMinutes: Int,
        remaining: MutableMap<Long, Int>,
        weights: Map<Long, Double>,
    ): Map<Long, Int> {
        val result = mutableMapOf<Long, Int>()
        var pool = max(0, capMinutes)
        val eligible = remaining.filterValues { it > 0 }.keys.toMutableSet()
        var guard = 0
        while (pool >= 5 && eligible.isNotEmpty() && guard++ < 500) {
            val totalWeight = eligible.sumOf { weights[it] ?: 1.0 }.coerceAtLeast(0.0001)
            var used = 0
            for (id in eligible.toList()) {
                val shareUnits = (pool * ((weights[id] ?: 1.0) / totalWeight) / 5.0)
                val maxUnits = (remaining[id] ?: 0) / 5
                val giveUnits = min(shareUnits.toInt(), maxUnits)
                if (giveUnits > 0) {
                    val give = giveUnits * 5
                    result[id] = (result[id] ?: 0) + give
                    remaining[id] = (remaining[id] ?: 0) - give
                    used += give
                }
                if ((remaining[id] ?: 0) < 5) eligible.remove(id)
            }
            if (used == 0) {
                val id = eligible.maxByOrNull { weights[it] ?: 1.0 } ?: break
                val give = min(5, remaining[id] ?: 0)
                result[id] = (result[id] ?: 0) + give
                remaining[id] = (remaining[id] ?: 0) - give
                used += give
                if ((remaining[id] ?: 0) < 5) eligible.remove(id)
            }
            pool -= used
        }
        return result
    }

    /** Spreads topic minutes over days in proportion to each day's usable time. */
    fun distributeAcrossDays(
        totalMinutes: Int,
        capacityByDate: Map<LocalDate, Int>,
    ): Map<LocalDate, Int> {
        val totalCap = capacityByDate.values.sum()
        if (totalMinutes <= 0 || totalCap <= 0) return emptyMap()
        val exact = capacityByDate.mapValues { totalMinutes.toDouble() * it.value / totalCap }
        val base = exact.mapValues { it.value.toInt() }.toMutableMap()
        var assigned = base.values.sum()
        val order = exact.entries
            .sortedByDescending { it.value - it.value.toInt() }
            .map { it.key }
        var index = 0
        while (assigned < totalMinutes && order.isNotEmpty()) {
            val key = order[index % order.size]
            base[key] = (base[key] ?: 0) + 1
            assigned++
            index++
        }
        // Respect capacity: move overflow to days with room.
        if (totalMinutes <= totalCap) {
            for (date in order) {
                var over = (base[date] ?: 0) - (capacityByDate[date] ?: 0)
                if (over <= 0) continue
                base[date] = capacityByDate[date] ?: 0
                for (other in order) {
                    if (over <= 0) break
                    val room = (capacityByDate[other] ?: 0) - (base[other] ?: 0)
                    if (room <= 0) continue
                    val move = min(over, room)
                    base[other] = (base[other] ?: 0) + move
                    over -= move
                }
            }
        }
        return base.filterValues { it > 0 }
    }

    /** Usable minutes per day from real capacity and planning settings. */
    fun usableCapacity(
        days: List<DayCapacity>,
        settings: AppSettingsEntity,
        lockedMinutesByDate: Map<LocalDate, Int> = emptyMap(),
    ): Map<LocalDate, Int> {
        val factor = settings.planningUtilization.coerceIn(0.1, 1.0) *
            (1.0 - settings.weeklyBufferPct.coerceIn(0.0, 0.9))
        return days.associate { day ->
            val raw = ((day.regularHours + day.bonusHours) * 60.0 * factor).roundToInt()
            val locked = lockedMinutesByDate[day.date] ?: 0
            day.date to max(0, raw - locked)
        }
    }

    private fun maxDate(a: LocalDate, b: LocalDate): LocalDate = if (a.isAfter(b)) a else b
}
