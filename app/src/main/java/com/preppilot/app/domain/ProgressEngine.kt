package com.preppilot.app.domain

import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

/**
 * Single source of truth for topic, subject and project progress.
 * The UI must never re-derive these numbers; it only formats them.
 */
object ProgressEngine {

    fun masteryFor(topic: TopicEntity, snapshot: ProjectSnapshot): MasterySummary {
        val defaultTemplate = snapshot.settings.defaultMasteryTemplateId
            ?.let { id -> snapshot.templates.firstOrNull { it.id == id } }
            ?: snapshot.templates.firstOrNull { it.isDefault }
            ?: snapshot.templates.firstOrNull { it.isBuiltIn }
        val template = topic.masteryTemplateId
            ?.let { id -> snapshot.templates.firstOrNull { it.id == id } }
            ?: defaultTemplate
        val steps = template?.let { t ->
            snapshot.masterySteps.filter { it.templateId == t.id }.sortedBy { it.orderIndex }
        } ?: emptyList()
        val progressByStep = snapshot.masteryProgress
            .filter { it.topicId == topic.id }
            .associateBy { it.stepId }
        val required = steps.filter { it.isRequired }.ifEmpty { steps }
        val completed = required.count { progressByStep[it.id]?.status == MasteryStatus.DONE.name }
        return MasterySummary(
            templateId = template?.id,
            templateName = template?.name ?: "No mastery template",
            steps = steps,
            completedRequired = completed,
            requiredCount = required.size,
            isMastered = steps.isNotEmpty() && required.isNotEmpty() && completed == required.size,
            progressByStep = progressByStep,
        )
    }

    fun topicProgress(
        topic: TopicEntity,
        snapshot: ProjectSnapshot,
        today: LocalDate = Dates.today(),
    ): TopicProgress = ProgressIndex(snapshot, today).topicProgress(topic)

    /**
     * Per-snapshot indexes used by the overview. Building them once turns the
     * per-topic scans in [topicProgress] into lookups, which keeps the syllabus
     * overview off the jank path for large projects.
     */
    private class ProgressIndex(
        private val snapshot: ProjectSnapshot,
        private val today: LocalDate,
    ) {
        private data class SessionStats(
            var sessionsCount: Int = 0,
            var actualMinutes: Int = 0,
            var learningMinutes: Int = 0,
            var practiceMinutes: Int = 0,
            var revisionMinutes: Int = 0,
            var otherMinutes: Int = 0,
            var attempted: Int = 0,
            var correct: Int = 0,
            var incorrect: Int = 0,
            var lastDate: LocalDate? = null,
        )

        private val sessionStatsByTopic: Map<Long, SessionStats> = buildMap {
            snapshot.sessions.forEach { session ->
                if (session.status == SessionStatus.SKIPPED.name) return@forEach
                val stats = getOrPut(session.topicId) { SessionStats() }
                stats.sessionsCount++
                if (session.actualMinutes <= 0) return@forEach
                stats.actualMinutes += session.actualMinutes
                when (snapshot.categoryOf(session.activityTypeId)) {
                    ActivityCategory.LEARNING,
                    ActivityCategory.READING,
                    -> stats.learningMinutes += session.actualMinutes
                    ActivityCategory.PRACTICE,
                    ActivityCategory.TEST,
                    -> stats.practiceMinutes += session.actualMinutes
                    ActivityCategory.REVISION -> stats.revisionMinutes += session.actualMinutes
                    ActivityCategory.OTHER -> stats.otherMinutes += session.actualMinutes
                }
                stats.attempted += session.questionsAttempted
                stats.correct += session.questionsCorrect
                stats.incorrect += session.questionsIncorrect
                val date = Dates.parse(session.date)
                if (date != null && (stats.lastDate == null || date.isAfter(stats.lastDate))) {
                    stats.lastDate = date
                }
            }
        }

        private val expectedMinutesByTopic: Map<Long, Int> = buildMap {
            snapshot.blocks.forEach { block ->
                val topicId = block.topicId ?: return@forEach
                if (block.status == BlockStatus.MOVED.name) return@forEach
                val date = Dates.parse(block.date) ?: return@forEach
                if (date.isAfter(today)) return@forEach
                put(topicId, (this[topicId] ?: 0) + block.plannedMinutes)
            }
        }

        private val resourceCompletionByTopic: Map<Long, Double> = buildMap {
            val totals = HashMap<Long, Double>()
            val done = HashMap<Long, Double>()
            snapshot.resources.forEach { resource ->
                val topicId = resource.topicId ?: return@forEach
                if (resource.totalUnits <= 0) return@forEach
                val type = ResourceType.from(resource.type)
                if (!type.isTimeBased && !type.isPageBased) return@forEach
                totals[topicId] = (totals[topicId] ?: 0.0) + resource.totalUnits
                done[topicId] = (done[topicId] ?: 0.0) +
                    min(resource.currentUnit, resource.totalUnits)
            }
            totals.forEach { (topicId, total) ->
                if (total > 0) put(topicId, (done[topicId] ?: 0.0) / total * 100.0)
            }
        }

        private val templatesById = snapshot.templates.associateBy { it.id }
        private val defaultTemplate = snapshot.settings.defaultMasteryTemplateId
            ?.let(templatesById::get)
            ?: snapshot.templates.firstOrNull { it.isDefault }
            ?: snapshot.templates.firstOrNull { it.isBuiltIn }
        private val stepsByTemplate = snapshot.masterySteps
            .groupBy { it.templateId }
            .mapValues { (_, steps) -> steps.sortedBy { it.orderIndex } }
        private val progressByTopic = snapshot.masteryProgress
            .groupBy { it.topicId }
            .mapValues { (_, rows) -> rows.associateBy { it.stepId } }

        private fun masteryFor(topic: TopicEntity): MasterySummary {
            val template = topic.masteryTemplateId
                ?.let(templatesById::get)
                ?: defaultTemplate
            val steps = template?.let { stepsByTemplate[it.id] } ?: emptyList()
            val progressByStep = progressByTopic[topic.id].orEmpty()
            val required = steps.filter { it.isRequired }.ifEmpty { steps }
            val completed = required.count {
                progressByStep[it.id]?.status == MasteryStatus.DONE.name
            }
            return MasterySummary(
                templateId = template?.id,
                templateName = template?.name ?: "No mastery template",
                steps = steps,
                completedRequired = completed,
                requiredCount = required.size,
                isMastered = steps.isNotEmpty() && required.isNotEmpty() &&
                    completed == required.size,
                progressByStep = progressByStep,
            )
        }

        fun topicProgress(topic: TopicEntity): TopicProgress {
            val stats = sessionStatsByTopic[topic.id]
            val actualMinutes = stats?.actualMinutes ?: 0
            val planned = max(0.0, topic.estimatedHours)
            val learningRatio = snapshot.settings.learningRatio.coerceIn(0.0, 1.0)
            val revisionShare = (snapshot.settings.revisionSharePct / 100.0).coerceIn(0.0, 1.0)
            val learningTarget = planned * learningRatio
            val nonLearning = planned * (1.0 - learningRatio)
            val revisionTarget = nonLearning * revisionShare
            val practiceTarget = nonLearning - revisionTarget

            val expectedMinutes = expectedMinutesByTopic[topic.id] ?: 0
            val expectedHours = expectedMinutes / 60.0
            val mastery = masteryFor(topic)
            val lastDate = stats?.lastDate
            val daysSince = lastDate?.let { Dates.daysBetween(it, today) }
            val toleranceMinutes = snapshot.settings.behindToleranceHours.coerceAtLeast(0.0) * 60.0
            val remaining = max(0.0, planned - actualMinutes / 60.0)
            val targetDate = Dates.parse(topic.targetCompletionDate) ?: Dates.parse(snapshot.project.endDate)
            val overdue = remaining > 0.25 && targetDate != null && targetDate.isBefore(today)
            val notYetDue = expectedMinutes <= 0 && actualMinutes == 0
            val status = when {
                mastery.isMastered -> ScheduleStatus.DONE
                overdue -> ScheduleStatus.OVERDUE
                notYetDue -> ScheduleStatus.NOT_YET_DUE
                expectedMinutes > 0 && actualMinutes < expectedMinutes - toleranceMinutes ->
                    ScheduleStatus.BEHIND
                expectedMinutes > 0 && actualMinutes > expectedMinutes + toleranceMinutes ->
                    ScheduleStatus.AHEAD
                else -> ScheduleStatus.ON_TRACK
            }

            val attempted = stats?.attempted ?: 0
            val correct = stats?.correct ?: 0
            val accuracy = if (attempted > 0) correct.toDouble() / attempted * 100.0 else null
            val activity = daysSince?.let { it > snapshot.settings.inactivityDays } ?: false

            return TopicProgress(
                topicId = topic.id,
                plannedHours = planned,
                learningTarget = learningTarget,
                practiceTarget = practiceTarget,
                revisionTarget = revisionTarget,
                actualHours = actualMinutes / 60.0,
                actualLearningHours = (stats?.learningMinutes ?: 0) / 60.0,
                actualPracticeHours = (stats?.practiceMinutes ?: 0) / 60.0,
                actualRevisionHours = (stats?.revisionMinutes ?: 0) / 60.0,
                actualOtherHours = (stats?.otherMinutes ?: 0) / 60.0,
                extraHours = max(0.0, actualMinutes / 60.0 - planned),
                completionPct = if (planned > 0) {
                    (actualMinutes / 60.0 / planned * 100.0).coerceAtMost(100.0)
                } else {
                    0.0
                },
                expectedHoursToDate = expectedHours,
                sessionsCount = stats?.sessionsCount ?: 0,
                questionsAttempted = attempted,
                questionsCorrect = correct,
                questionsIncorrect = stats?.incorrect ?: 0,
                accuracyPct = accuracy,
                lastStudiedDate = lastDate,
                daysSinceLastStudy = daysSince,
                mastery = mastery,
                resourceCompletionPct = resourceCompletionByTopic[topic.id],
                status = status,
                targetHoursMet = planned <= 0.0 || actualMinutes / 60.0 + 0.01 >= planned,
                inactivityWarning = activity && !mastery.isMastered,
            )
        }
    }

    fun subjectProgresses(
        snapshot: ProjectSnapshot,
        today: LocalDate = Dates.today(),
    ): List<SubjectProgress> {
        val index = ProgressIndex(snapshot, today)
        val activeTopicsBySubject = snapshot.activeTopics.groupBy { it.subjectId }
        val progressByTopic = snapshot.activeTopics.associate { it.id to index.topicProgress(it) }
        return snapshot.activeSubjects.map { subject ->
            val topics = activeTopicsBySubject[subject.id].orEmpty()
            val progresses = topics.mapNotNull { progressByTopic[it.id] }
            val planned = progresses.sumOf { it.plannedHours }
            val actual = progresses.sumOf { it.actualHours }
            SubjectProgress(
                subject = subject,
                topics = progresses,
                plannedHours = planned,
                actualHours = actual,
                completionPct = if (planned > 0) {
                    (actual / planned * 100.0).coerceAtMost(100.0)
                } else {
                    0.0
                },
                masteredTopics = progresses.count { it.mastery.isMastered },
                inProgressTopics = progresses.count { it.actualHours > 0 && !it.mastery.isMastered },
                notStartedTopics = progresses.count { it.actualHours <= 0.0 && it.sessionsCount == 0 },
                behindTopics = progresses.count { it.status == ScheduleStatus.BEHIND },
                overdueTopics = progresses.count { it.status == ScheduleStatus.OVERDUE },
            )
        }
    }

    fun todayStats(snapshot: ProjectSnapshot, today: LocalDate = Dates.today()): TodayStats {
        val date = Dates.format(today)
        val blocks = snapshot.blocks.filter { it.date == date && it.status != BlockStatus.MOVED.name }
        val targetBlocks = blocks.filter { it.status != BlockStatus.SKIPPED.name }
        val sessions = snapshot.sessions.filter {
            it.date == date && it.status != SessionStatus.SKIPPED.name && it.actualMinutes > 0
        }
        return TodayStats(
            date = today,
            targetMinutes = targetBlocks.sumOf { it.plannedMinutes },
            actualMinutes = sessions.sumOf { it.actualMinutes },
            completedSessions = snapshot.sessions.count { it.date == date && it.status == SessionStatus.COMPLETED.name },
            topicsStudied = sessions.map { it.topicId }.distinct().size,
            plannedBlocks = blocks.size,
            completedBlocks = blocks.count { it.status == BlockStatus.DONE.name || it.status == BlockStatus.SKIPPED.name },
        )
    }

    fun weekStats(
        snapshot: ProjectSnapshot,
        weekStart: LocalDate,
        weekStartDay: Int = snapshot.settings.weekStartDay,
    ): WeekStats {
        val days = Dates.weekDays(weekStart)
        val from = Dates.format(days.first())
        val to = Dates.format(days.last())
        val blocks = snapshot.blocks.filter {
            it.date in from..to && it.status != BlockStatus.MOVED.name && it.status != BlockStatus.SKIPPED.name
        }
        val sessions = snapshot.sessions.filter {
            it.date in from..to && it.status != SessionStatus.SKIPPED.name && it.actualMinutes > 0
        }
        val learning = sessions.filter { snapshot.categoryOf(it.activityTypeId).isLearning() }.sumOf { it.actualMinutes }
        val revision = sessions.filter { snapshot.categoryOf(it.activityTypeId) == ActivityCategory.REVISION }.sumOf { it.actualMinutes }
        val practice = sessions.filter {
            val c = snapshot.categoryOf(it.activityTypeId)
            c == ActivityCategory.PRACTICE || c == ActivityCategory.TEST
        }.sumOf { it.actualMinutes }
        val capacity = CapacityEngine.weekCapacity(
            snapshot.profile, snapshot.weeklyAvailability, snapshot.shifts, snapshot.overrides, weekStart, weekStartDay,
        )
        return WeekStats(
            weekStart = weekStart,
            plannedMinutes = blocks.sumOf { it.plannedMinutes },
            actualMinutes = sessions.sumOf { it.actualMinutes },
            learningMinutes = learning,
            practiceMinutes = practice,
            revisionMinutes = revision,
            capacityHours = capacity.totalHours,
        )
    }

    fun overview(snapshot: ProjectSnapshot, today: LocalDate = Dates.today()): ProjectOverview {
        val subjectProgress = subjectProgresses(snapshot, today)
        val progressByTopic = buildMap {
            subjectProgress.forEach { sp -> sp.topics.forEach { put(it.topicId, it) } }
        }
        val activeTopicProgress = snapshot.activeTopics.mapNotNull { progressByTopic[it.id] }
        val plannedHours = activeTopicProgress.sumOf { it.plannedHours }
        val countedSessions = snapshot.sessions.filter { it.status != SessionStatus.SKIPPED.name && it.actualMinutes > 0 }
        val actualHours = countedSessions.sumOf { it.actualMinutes } / 60.0
        val remaining = max(0.0, plannedHours - actualHours)

        val learningRatio = snapshot.settings.learningRatio.coerceIn(0.0, 1.0)
        val learningTarget = plannedHours * learningRatio
        val practiceTarget = plannedHours - learningTarget
        val actualLearning = countedSessions.filter { snapshot.categoryOf(it.activityTypeId).isLearning() }
            .sumOf { it.actualMinutes } / 60.0
        val actualPractice = countedSessions.filter {
            val c = snapshot.categoryOf(it.activityTypeId)
            c != ActivityCategory.LEARNING && c != ActivityCategory.READING && c != ActivityCategory.OTHER
        }.sumOf { it.actualMinutes } / 60.0

        val projectStart = Dates.parse(snapshot.project.startDate) ?: today
        val projectEnd = Dates.parse(snapshot.project.endDate) ?: today
        val currentWeek = Dates.currentWeekNumber(projectStart, today)
        val totalWeeks = Dates.weeksBetween(projectStart, projectEnd, snapshot.settings.weekStartDay).size.coerceAtLeast(1)
        val weekStart = Dates.weekStart(today, snapshot.settings.weekStartDay)
        val countdowns = snapshot.phases
            .mapNotNull { phase ->
                Dates.parse(phase.examDate)?.let { d ->
                    if (!d.isBefore(today)) ExamCountdown(phase, Dates.daysBetween(today, d)) else null
                }
            }
            .sortedBy { it.daysRemaining }

        return ProjectOverview(
            project = snapshot.project,
            phases = snapshot.phases,
            currentWeek = currentWeek.coerceIn(1, totalWeeks),
            totalWeeks = totalWeeks,
            plannedHours = plannedHours,
            actualHours = actualHours,
            remainingHours = remaining,
            completionPct = if (plannedHours > 0) (actualHours / plannedHours * 100.0).coerceAtMost(100.0) else 0.0,
            learningCompletionPct = if (learningTarget > 0) (actualLearning / learningTarget * 100.0).coerceAtMost(100.0) else 0.0,
            practiceCompletionPct = if (practiceTarget > 0) (actualPractice / practiceTarget * 100.0).coerceAtMost(100.0) else 0.0,
            topicCount = activeTopicProgress.size,
            masteredTopics = activeTopicProgress.count { it.mastery.isMastered },
            inProgressTopics = activeTopicProgress.count { !it.mastery.isMastered && (it.actualHours > 0 || it.sessionsCount > 0) },
            notStartedTopics = activeTopicProgress.count { it.actualHours <= 0 && it.sessionsCount == 0 },
            behindTopics = activeTopicProgress.count { it.status == ScheduleStatus.BEHIND },
            overdueTopics = activeTopicProgress.count { it.status == ScheduleStatus.OVERDUE },
            today = todayStats(snapshot, today),
            week = weekStats(snapshot, weekStart, snapshot.settings.weekStartDay),
            subjects = subjectProgress,
            countdowns = countdowns,
        )
    }

    fun resourceCompletion(topicId: Long, snapshot: ProjectSnapshot): Double? {
        val relevant = snapshot.resources.filter {
            it.topicId == topicId && it.totalUnits > 0 &&
                (ResourceType.from(it.type).isTimeBased || ResourceType.from(it.type).isPageBased)
        }
        if (relevant.isEmpty()) return null
        val total = relevant.sumOf { it.totalUnits }
        val done = relevant.sumOf { min(it.currentUnit, it.totalUnits) }
        return if (total > 0) done / total * 100.0 else null
    }

    private fun ActivityCategory.isLearning(): Boolean =
        this == ActivityCategory.LEARNING || this == ActivityCategory.READING
}
