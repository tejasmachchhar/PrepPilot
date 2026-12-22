package com.preppilot.app.domain

import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.WeeklyReviewEntity
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class CarryItem(
    val sourceBlockId: Long,
    val topicId: Long,
    val subjectId: Long?,
    val kind: String,
    val label: String,
    val originalDate: LocalDate,
    val minutes: Int,
    val topicPriority: Int,
)

data class RecoveryPlacement(
    val date: LocalDate,
    val sourceBlockId: Long,
    val topicId: Long,
    val kind: String,
    val label: String,
    val minutes: Int,
)

/** Read-only preview of what a recovery settlement would do. */
data class RecoveryPreview(
    val sourceWeekStart: LocalDate,
    val targetWeekStart: LocalDate,
    val plannedMinutes: Int,
    val completedMinutes: Int,
    val completionPct: Double,
    val carryItems: List<CarryItem>,
    val ignoredBlocks: List<Pair<Long, String>>,
    val windowDates: List<LocalDate>,
    val reservedMinutes: Int,
    val usedWindowMinutes: Int,
    val slots: Map<LocalDate, Int>,
    val placements: List<RecoveryPlacement>,
    val overflowMinutes: Int,
    val shieldBalance: Int,
    val streakWeeks: Int,
    val cleanSourceWeek: Boolean,
    val shieldOutcome: Boolean,
    val sourceWeekHadPlan: Boolean,
    val warnings: List<String>,
    /** The person tapped "Later" for this target week today. */
    val dismissedToday: Boolean = false,
    /** A shield was spent for this target week, whether or not work was placed. */
    val shieldSpentThisWeek: Boolean = false,
    /** Persisted review row for the target week, if one already exists. */
    val existingReview: WeeklyReviewEntity? = null,
) {
    val carryMinutes: Int get() = carryItems.sumOf { it.minutes }
    val placedMinutes: Int get() = placements.sumOf { it.minutes }
    val hasWork: Boolean get() = carryItems.isNotEmpty()
    val needsShield: Boolean get() = shieldBalance <= 0

    /** The target week was already settled (or its missed blocks were closed). */
    val reviewCompleted: Boolean
        get() = existingReview?.let {
            it.status == "SETTLED" || (it.status == "DISMISSED" && it.batches > 0)
        } == true

    /**
     * No carry is pending, the source week had a plan, and no review has been
     * recorded yet for the target week. Recording is always an explicit user
     * action; this only describes eligibility.
     */
    val weekReviewEligible: Boolean
        get() = !hasWork && sourceWeekHadPlan && !reviewCompleted

    /** Eligible to record a clean week (which may advance streak / roll a shield). */
    val cleanWeekEligible: Boolean
        get() = weekReviewEligible && cleanSourceWeek
}

/**
 * Pure recovery logic: which past blocks are still real work, where they fit in
 * the reserved window, and what the settlement should report.
 *
 * Nothing here writes; the repository re-runs the placement inside the write
 * transaction and never trusts a preview.
 */
object RecoveryEngine {

    /** Leftover below this (or 25% of the block) is treated as fulfilled. */
    const val MIN_UNRESOLVED_MINUTES = 15
    const val UNRESOLVED_SHARE = 0.25

    /** Recovery stays narrow: at most this many topics on one recovery day. */
    const val MAX_TOPICS_PER_DAY = 3

    /** Hard floor for a split-off tail; below this the whole block moves on. */
    const val TAIL_MIN_MINUTES = 20

    fun targetWeekStart(
        today: LocalDate,
        weekStartDay: Int,
        policy: RecoveryPolicy,
        projectEnd: LocalDate? = null,
    ): LocalDate {
        val current = Dates.weekStart(today, weekStartDay)
        if (!policy.active) return current
        val window = windowDatesFor(current, weekStartDay, policy)
        val lastWindowDay = window.maxOrNull() ?: current.plusDays(6)
        var target = if (lastWindowDay.isBefore(today)) current.plusWeeks(1) else current
        if (projectEnd != null) {
            val targetWindow = windowDatesFor(target, weekStartDay, policy)
            if (targetWindow.isNotEmpty() && targetWindow.min().isAfter(projectEnd)) {
                // No window before the project ends; keep the current week so the
                // UI can say so instead of offering an impossible placement.
                target = current
            }
        }
        return target
    }

    fun windowDatesFor(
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

    fun preview(snapshot: ProjectSnapshot, today: LocalDate = Dates.today()): RecoveryPreview? {
        val policy = RecoveryPolicy.from(snapshot.profile)
        if (!policy.active) return null
        val settings = snapshot.settings
        val weekStartDay = settings.weekStartDay.coerceIn(1, 7)
        val projectStart = Dates.parse(snapshot.project.startDate) ?: today
        val projectEnd = Dates.parse(snapshot.project.endDate) ?: today
        val target = targetWeekStart(today, weekStartDay, policy, projectEnd)
        val source = target.minusWeeks(1)

        val windowStart = minOf(projectStart, today)
        val capacities = CapacityEngine.capacitiesForWindow(
            snapshot.profile,
            snapshot.weeklyAvailability,
            snapshot.shifts,
            snapshot.overrides,
            DateWindow(windowStart, projectEnd),
        )
        // Locked non-recovery blocks are real work and reduce the day; placed
        // recovery blocks are handled by the window itself so they are not
        // subtracted twice.
        val lockedByDate = snapshot.blocks
            .filter {
                it.isLocked && !it.isRecovery && it.status == BlockStatus.PENDING.name
            }
            .groupBy { it.date }
            .mapValues { (_, blocks) -> blocks.sumOf { it.plannedMinutes } }
        val usable = PlanningEngine.usableCapacity(
            capacities.values.toList(),
            settings,
            lockedByDate.mapKeys { Dates.parse(it.key) ?: today },
        )
        val placedRecoveryByDate = snapshot.blocks
            .filter { it.isRecovery && it.status != BlockStatus.SKIPPED.name }
            .groupBy { it.date }
            .mapValues { (_, blocks) -> blocks.sumOf { it.plannedMinutes } }
            .mapKeys { Dates.parse(it.key) ?: today }

        val weeks = RecoveryWindows.forWeeks(
            usableByDate = usable,
            weekStartDay = weekStartDay,
            policy = policy,
            existingRecoveryByDate = placedRecoveryByDate,
            projectStart = projectStart,
            projectEnd = projectEnd,
            minBlockMinutes = settings.minStudyBlockMinutes,
        )
        val week = weeks.firstOrNull { it.weekStart == target }
        val warnings = mutableListOf<String>()
        val dismissedToday = isDismissedToday(snapshot, target, today)
        val existingReview = snapshot.reviews
            .firstOrNull { it.targetWeekStartDate == Dates.format(target) }
        if (week == null) {
            warnings += "No recovery window before ${Dates.pretty(projectEnd)}."
            return RecoveryPreview(
                sourceWeekStart = source,
                targetWeekStart = target,
                plannedMinutes = 0,
                completedMinutes = 0,
                completionPct = 0.0,
                carryItems = emptyList(),
                ignoredBlocks = emptyList(),
                windowDates = emptyList(),
                reservedMinutes = 0,
                usedWindowMinutes = 0,
                slots = emptyMap(),
                placements = emptyList(),
                overflowMinutes = 0,
                shieldBalance = ShieldEngine.balance(snapshot.shieldEvents),
                streakWeeks = previousStreak(snapshot.reviews, source),
                cleanSourceWeek = false,
                shieldOutcome = false,
                sourceWeekHadPlan = false,
                warnings = warnings,
                dismissedToday = dismissedToday,
                existingReview = existingReview,
            )
        }
        warnings += week.warnings
        if (week.freeWindowMinutes <= 0) {
            warnings += "The recovery window is full this week; only later weeks have room."
        }

        val carry = carryItems(snapshot, today)
        val ignored = ignoredBlocks(snapshot, today)
        val targetKey = Dates.format(target)
        val shieldSpentThisWeek = snapshot.shieldEvents.any {
            it.type == ShieldEngine.TYPE_SPENT && it.weekStartDate == targetKey
        }
        val slots = week.reservedMinutesByDate
            .filterKeys { !it.isBefore(today) }
            .toSortedMap()
        val (placements, overflow) = if (carry.isEmpty()) {
            emptyList<RecoveryPlacement>() to 0
        } else {
            place(carry, slots, settings.minStudyBlockMinutes)
        }

        val sourceStats = weekStats(snapshot, source, weekStartDay)
        val clean = ShieldEngine.isCleanWeek(
            snapshot.blocks, snapshot.sessions, source, weekStartDay,
        )
        val balance = ShieldEngine.balance(snapshot.shieldEvents)
        val streak = previousStreak(snapshot.reviews, source)
        val outcome = clean && balance < ShieldEngine.MAX_SHIELDS &&
            ShieldEngine.roll(snapshot.project.id, source, balance, streak)

        if (overflow > 0) {
            warnings += "Only ${Dates.formatMinutes(placements.sumOf { it.minutes })} fits the window; " +
                "${Dates.formatMinutes(overflow)} does not fit."
        }
        return RecoveryPreview(
            sourceWeekStart = source,
            targetWeekStart = target,
            plannedMinutes = sourceStats.first,
            completedMinutes = sourceStats.second,
            completionPct = if (sourceStats.first > 0) {
                sourceStats.second.toDouble() / sourceStats.first * 100.0
            } else {
                0.0
            },
            carryItems = carry,
            ignoredBlocks = ignored,
            windowDates = week.windowDates,
            reservedMinutes = week.windowMinutes,
            usedWindowMinutes = week.alreadyPlacedMinutes,
            slots = slots,
            placements = placements,
            overflowMinutes = overflow,
            shieldBalance = balance,
            streakWeeks = streak,
            cleanSourceWeek = clean,
            shieldOutcome = outcome,
            sourceWeekHadPlan = sourceStats.third,
            warnings = warnings,
            dismissedToday = dismissedToday,
            shieldSpentThisWeek = shieldSpentThisWeek,
            existingReview = existingReview,
        )
    }

    /** Past, unlocked, still-meaningful blocks with their unresolved minutes. */
    fun carryItems(snapshot: ProjectSnapshot, today: LocalDate): List<CarryItem> {
        val todayText = Dates.format(today)
        val topicById = snapshot.topics.associateBy { it.id }
        val coverage = coverageByBlock(snapshot.blocks, snapshot.sessions)
        val actualByTopic = snapshot.sessions
            .filter { it.status != SessionStatus.SKIPPED.name && it.actualMinutes > 0 }
            .groupBy { it.topicId }
            .mapValues { (_, sessions) -> sessions.sumOf { it.actualMinutes } }

        val candidates = snapshot.blocks.asSequence()
            .filter { it.status == BlockStatus.PENDING.name }
            .filter { it.date < todayText }
            .filter { !it.isLocked }
            .mapNotNull { block ->
                val topicId = block.topicId ?: return@mapNotNull null
                val topic = topicById[topicId] ?: return@mapNotNull null
                if (!topic.isActive || topic.deletedAt != null || topic.estimatedHours <= 0) {
                    return@mapNotNull null
                }
                val covered = coverage[block.id] ?: 0
                val unresolved = block.plannedMinutes - min(block.plannedMinutes, covered)
                val threshold = max(
                    MIN_UNRESOLVED_MINUTES,
                    (block.plannedMinutes * UNRESOLVED_SHARE).roundToInt(),
                )
                if (unresolved < threshold) return@mapNotNull null
                CarryItem(
                    sourceBlockId = block.id,
                    topicId = topicId,
                    subjectId = topic.subjectId,
                    kind = block.kind,
                    label = block.label,
                    originalDate = Dates.parse(block.date) ?: today,
                    minutes = unresolved,
                    topicPriority = topic.priority,
                )
            }
            .toList()

        // Never ask for more than the topic still needs.
        val trimmed = mutableListOf<CarryItem>()
        candidates.groupBy { it.topicId }.forEach { (topicId, items) ->
            val topic = topicById.getValue(topicId)
            val estimated = (topic.estimatedHours.coerceAtLeast(0.0) * 60).roundToInt()
            val remaining = max(0, estimated - (actualByTopic[topicId] ?: 0))
            var budget = remaining
            // Oldest work is protected; the newest blocks are trimmed first
            // when the topic no longer needs that much time.
            items.sortedWith(compareBy<CarryItem> { it.originalDate }.thenBy { it.sourceBlockId })
                .forEach { item ->
                    if (budget <= 0) return@forEach
                    val keep = min(item.minutes, budget)
                    if (keep >= MIN_UNRESOLVED_MINUTES) {
                        trimmed += item.copy(minutes = keep)
                        budget -= keep
                    } else {
                        budget = 0
                    }
                }
        }

        val subjectOrder = snapshot.subjects.associate { it.id to it.orderIndex }
        return trimmed.sortedWith(
            compareBy<CarryItem> { it.originalDate }
                .thenBy { it.topicPriority }
                .thenBy { subjectOrder[it.subjectId] ?: Int.MAX_VALUE }
                .thenBy { it.sourceBlockId },
        )
    }

    /** Past blocks of inactive or deleted topics: reported, never recovered. */
    fun ignoredBlocks(snapshot: ProjectSnapshot, today: LocalDate): List<Pair<Long, String>> {
        val todayText = Dates.format(today)
        val topicById = snapshot.topics.associateBy { it.id }
        return snapshot.blocks
            .filter { it.status == BlockStatus.PENDING.name && it.date < todayText && !it.isLocked }
            .mapNotNull { block ->
                val topic = block.topicId?.let { topicById[it] }
                when {
                    topic == null -> block.id to "Topic removed"
                    !topic.isActive || topic.deletedAt != null -> block.id to "Topic no longer active"
                    topic.estimatedHours <= 0 -> block.id to "Topic has no estimated hours"
                    else -> null
                }
            }
    }

    /**
     * Greedy, deterministic placement: earliest window day first, whole blocks
     * when they fit, otherwise fair chunks of at least [minBlockMinutes], and
     * never more than [MAX_TOPICS_PER_DAY] topics a day.
     */
    fun place(
        items: List<CarryItem>,
        slots: Map<LocalDate, Int>,
        minBlockMinutes: Int,
    ): Pair<List<RecoveryPlacement>, Int> {
        if (items.isEmpty() || slots.isEmpty()) {
            return emptyList<RecoveryPlacement>() to items.sumOf { it.minutes }
        }
        val remaining = slots.toSortedMap().mapValues { it.value.coerceAtLeast(0) }.toMutableMap()
        val topicsByDate = mutableMapOf<LocalDate, MutableSet<Long>>()
        val placements = mutableListOf<RecoveryPlacement>()
        var overflow = 0
        val minBlock = minBlockMinutes.coerceAtLeast(15)
        val tailMin = min(minBlock, TAIL_MIN_MINUTES)
        val ordered = items.sortedWith(
            compareBy<CarryItem> { it.originalDate }
                .thenBy { it.topicPriority }
                .thenBy { it.sourceBlockId },
        )

        for (item in ordered) {
            var left = item.minutes
            for (date in remaining.keys.toList()) {
                if (left <= 0) break
                val free = remaining.getValue(date)
                if (free <= 0) continue
                val topics = topicsByDate.getOrPut(date) { mutableSetOf() }
                if (item.topicId !in topics && topics.size >= MAX_TOPICS_PER_DAY) continue
                val fitsWhole = left <= free
                // Never strand a tail smaller than a study block on this day;
                // try the next slot so the remainder can stay whole.
                if (!fitsWhole && free < tailMin) continue
                if (!fitsWhole && left - free in 1 until tailMin) continue
                val chunk = if (fitsWhole) left else free
                placements += RecoveryPlacement(
                    date = date,
                    sourceBlockId = item.sourceBlockId,
                    topicId = item.topicId,
                    kind = item.kind,
                    label = item.label,
                    minutes = chunk,
                )
                topics += item.topicId
                remaining[date] = free - chunk
                left -= chunk
            }
            if (left > 0) overflow += left
        }
        return placements to overflow
    }

    /**
     * Session minutes per block, allocated per topic/date in id order and capped
     * at the block's planned minutes.
     */
    fun coverageByBlock(
        blocks: List<DailyPlanBlockEntity>,
        sessions: List<StudySessionEntity>,
    ): Map<Long, Int> {
        val pool = sessions
            .filter { it.status != SessionStatus.SKIPPED.name && it.actualMinutes > 0 }
            .groupBy { it.topicId to it.date }
            .mapValues { (_, rows) -> rows.sumOf { it.actualMinutes } }
        val out = HashMap<Long, Int>()
        blocks.filter { it.topicId != null }
            .groupBy { it.topicId!! to it.date }
            .forEach { (key, dayBlocks) ->
                var available = pool[key] ?: 0
                if (available <= 0) return@forEach
                for (block in dayBlocks.sortedBy { it.id }) {
                    if (available <= 0) break
                    val take = min(available, block.plannedMinutes)
                    if (take > 0) {
                        out[block.id] = take
                        available -= take
                    }
                }
            }
        return out
    }

    /** planned / completed / hadPlan for one week, excluding recovery and moved work. */
    fun weekStats(
        snapshot: ProjectSnapshot,
        weekStart: LocalDate,
        weekStartDay: Int,
    ): Triple<Int, Int, Boolean> {
        val week = Dates.weekDays(weekStart).map { Dates.format(it) }.toSet()
        val blocks = snapshot.blocks.filter { it.date in week && !it.isRecovery }
        val planned = blocks
            .filter { it.status != BlockStatus.MOVED.name && it.status != BlockStatus.SKIPPED.name }
            .sumOf { it.plannedMinutes }
        if (planned <= 0) return Triple(0, 0, false)
        val done = blocks.filter { it.status == BlockStatus.DONE.name }.sumOf { it.plannedMinutes }
        val coverage = coverageByBlock(blocks, snapshot.sessions).values.sum()
        return Triple(planned, min(planned, done + coverage), true)
    }

    /**
     * Streak entering this review: the `streakAfter` of the review for the
     * source week (last week's review). A missing row breaks the chain, which
     * is intentional — the streak requires a weekly check-in.
     */
    /** True when this target week was postponed by the person today. */
    private fun isDismissedToday(
        snapshot: ProjectSnapshot,
        target: LocalDate,
        today: LocalDate,
    ): Boolean = snapshot.reviews.any { review ->
        review.targetWeekStartDate == Dates.format(target) &&
            review.status == "DISMISSED" &&
            runCatching {
                java.time.Instant.ofEpochMilli(review.updatedAt)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toLocalDate() == today
            }.getOrDefault(false)
    }

    private fun previousStreak(
        reviews: List<com.preppilot.app.data.db.WeeklyReviewEntity>,
        source: LocalDate,
    ): Int = reviews
        .firstOrNull { it.targetWeekStartDate == Dates.format(source) }
        ?.streakAfter
        ?: 0
}
