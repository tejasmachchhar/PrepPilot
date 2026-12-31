package com.preppilot.app.domain

import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.domain.aiplan.GuidedPlanValidator
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.TopicWeeklyAllocationEntity
import java.time.LocalDate
import kotlin.math.abs

enum class IssueSeverity { ERROR, WARNING, INFO }

data class IntegrityIssue(
    val severity: IssueSeverity,
    val title: String,
    val detail: String,
    val category: String,
)

/**
 * Non-destructive integrity audit. Anything uncertain is reported, never
 * silently coerced to zero.
 */
object IntegrityChecker {

    fun check(snapshot: ProjectSnapshot, today: LocalDate = Dates.today()): List<IntegrityIssue> {
        val issues = mutableListOf<IntegrityIssue>()
        val projectStart = Dates.parse(snapshot.project.startDate)
        val projectEnd = Dates.parse(snapshot.project.endDate)

        if (projectStart == null || projectEnd == null) {
            issues += error("Project dates", "Start or end date is missing or invalid.", "Configuration")
        } else if (projectEnd.isBefore(projectStart)) {
            issues += error("Project end precedes start", "The preparation end date is before its start date.", "Configuration")
        }

        if (snapshot.phases.isEmpty()) {
            issues += info("No examination stage", "Add an exam date to enable countdowns and milestone planning.", "Configuration")
        }
        snapshot.phases.forEach { phase ->
            val date = Dates.parse(phase.examDate)
            if (date == null) {
                issues += error("Exam date invalid", "${phase.name} has an unreadable exam date.", "Exams")
            }
            if (phase.totalQuestions > 0 && phase.maxMarks <= 0) {
                issues += warning("Exam maximum marks missing", "${phase.name} has questions but no maximum marks.", "Exams")
            }
        }

        if (snapshot.activeSubjects.isEmpty()) {
            issues += warning("No subjects", "The syllabus has no active subjects yet.", "Syllabus")
        }
        val topicsWithoutSubject = snapshot.topics.filter { t -> snapshot.subjects.none { it.id == t.subjectId } }
        if (topicsWithoutSubject.isNotEmpty()) {
            issues += warning(
                "Topics without a subject",
                "${topicsWithoutSubject.size} topic(s) reference a removed subject. Their history is preserved but they cannot be planned.",
                "Syllabus",
            )
        }
        snapshot.activeTopics.filter { it.estimatedHours <= 0 }.forEach { topic ->
            issues += warning(
                "No estimated hours",
                "\"${topic.name}\" has no estimated hours and will be skipped by the planner.",
                "Syllabus",
            )
        }

        // Plan vs weekly allocations vs daily blocks.
        val plansById = snapshot.plans.associateBy { it.id }
        snapshot.plans.forEach { plan ->
            val allocations = snapshot.allocations.filter { it.planId == plan.id }
            val allocationSum = allocations.sumOf { it.plannedHours }
            if (plan.plannedHours > 0 && abs(allocationSum - plan.plannedHours) > 0.2) {
                issues += warning(
                    "Weekly plan does not reconcile",
                    "Week of ${plan.weekStartDate}: allocations total ${Dates.formatHours(allocationSum)}, plan says ${Dates.formatHours(plan.plannedHours)}.",
                    "Planning",
                )
            }
            val weekEnd = Dates.parse(plan.weekStartDate)?.plusDays(6)
            if (weekEnd != null) {
                // Recovery blocks are not part of the generated content plan.
                val blocks = snapshot.blocks.filter {
                    it.date in plan.weekStartDate..Dates.format(weekEnd) &&
                        it.status != BlockStatus.MOVED.name && !it.isRecovery
                }
                val blockHours = blocks.sumOf { it.plannedMinutes } / 60.0
                if (plan.plannedHours > 0 && abs(blockHours - plan.plannedHours) > 0.2) {
                    issues += info(
                        "Daily blocks changed",
                        "Week of ${plan.weekStartDate}: daily blocks total ${Dates.formatHours(blockHours)} versus the generated plan ${Dates.formatHours(plan.plannedHours)}.",
                        "Planning",
                    )
                }
            }
        }
        snapshot.allocations.filter { plansById[it.planId] == null }.takeIf { it.isNotEmpty() }?.let { orphans ->
            issues += warning("Orphaned weekly allocations", "${orphans.size} allocation row(s) have no weekly plan.", "Planning")
        }
        snapshot.allocations.filter { snapshot.topics.none { t -> t.id == it.topicId } }.takeIf { it.isNotEmpty() }?.let { orphans ->
            issues += warning("Allocations for removed topics", "${orphans.size} allocation row(s) reference topics that no longer exist.", "Planning")
        }

        // Sessions.
        snapshot.sessions.forEach { session ->
            if (session.actualMinutes < 0) {
                issues += error("Negative study duration", "A session on ${session.date} has ${session.actualMinutes} minutes.", "Study log")
            } else if (session.actualMinutes > 24 * 60) {
                issues += error("Implausible study duration", "A session on ${session.date} exceeds 24 hours.", "Study log")
            } else if (session.actualMinutes > 12 * 60) {
                issues += warning("Very long session", "A session on ${session.date} is longer than 12 hours. Confirm the duration.", "Study log")
            }
            if (session.status == SessionStatus.COMPLETED.name && session.actualMinutes == 0) {
                issues += warning(
                    "Completed session with no time",
                    "A session on ${session.date} is marked completed but has 0 minutes. Use Skipped for a genuine zero.",
                    "Study log",
                )
            }
            val attempted = session.questionsAttempted
            if (session.questionsCorrect > attempted && attempted > 0) {
                issues += error("Correct answers exceed attempted", "A session on ${session.date} has more correct answers than attempts.", "Study log")
            }
            if (attempted > 0 && session.questionsCorrect + session.questionsIncorrect > attempted) {
                issues += error("Question counts inconsistent", "Correct + incorrect exceed attempted questions on ${session.date}.", "Study log")
            }
            if (session.questionsAttempted < 0 || session.questionsCorrect < 0 || session.questionsIncorrect < 0) {
                issues += error("Negative question count", "A session on ${session.date} has negative question values.", "Study log")
            }
            if (snapshot.topics.none { it.id == session.topicId }) {
                issues += info("Session references a removed topic", "A session on ${session.date} keeps its history but its topic was deleted.", "Study log")
            }
        }

        // Resources.
        snapshot.resources.forEach { resource ->
            if (resource.totalUnits > 0 && resource.currentUnit > resource.totalUnits + 0.01) {
                issues += error(
                    "Resource progress exceeds total",
                    "\"${resource.title}\" is at ${resource.currentUnit} of ${resource.totalUnits}.",
                    "Resources",
                )
            }
            if (resource.currentUnit < 0) {
                issues += error("Negative resource position", "\"${resource.title}\" has a negative position.", "Resources")
            }
            val resourceType = ResourceType.from(resource.type)
            if (resource.totalUnits <= 0 && (resourceType.isTimeBased || resourceType.isPageBased || resourceType.isQuestionBased || resourceType.isCardBased)) {
                issues += info(
                    "Resource has no content size",
                    "\"${resource.title}\" cannot show completion until its total ${resourceType.progressUnit} are set.",
                    "Resources",
                )
            }
        }
        snapshot.videos.filter { it.durationMinutes > 0 && it.watchedMinutes > it.durationMinutes + 0.01 }.forEach { video ->
            issues += warning("Video progress exceeds duration", "\"${video.title}\" watched more than its duration.", "Resources")
        }
        snapshot.resources.forEach { resource ->
            if (resource.topicId != null && snapshot.topics.none { it.id == resource.topicId }) {
                issues += info(
                    "Material references a removed topic",
                    "\"${resource.title}\" keeps its history but its topic is no longer in the syllabus.",
                    "Resources",
                )
            }
        }

        // Import identity: duplicate AI keys would make incremental matching ambiguous.
        snapshot.subjects.filter { !it.importedKey.isNullOrBlank() }
            .groupBy { it.importedKey }
            .filterValues { it.size > 1 }
            .forEach { (key, duplicates) ->
                issues += warning(
                    "Duplicate subject import key",
                    "'$key' is used by ${duplicates.size} subjects. A later import cannot match them reliably.",
                    "Import",
                )
            }
        snapshot.topics.filter { !it.importedKey.isNullOrBlank() }
            .groupBy { it.importedKey }
            .filterValues { it.size > 1 }
            .forEach { (key, duplicates) ->
                issues += warning(
                    "Duplicate topic import key",
                    "'$key' is used by ${duplicates.size} topics. A later import cannot match them reliably.",
                    "Import",
                )
            }

        // Mocks and errors.
        snapshot.mocks.forEach { mock ->
            MockEngine.validate(mock, snapshot.mockSections.filter { it.mockId == mock.id }).forEach { message ->
                issues += warning("Mock test: ${mock.name}", message, "Mocks")
            }
        }
        snapshot.errors.filter { it.plannedRetestDate != null && it.status == ErrorStatus.RETEST_PENDING.name }.forEach { entry ->
            val retest = Dates.parse(entry.plannedRetestDate)
            if (retest != null && retest.isBefore(today)) {
                issues += info(
                    "Retest date passed",
                    "An error logged on ${entry.date} was due for retest on ${Dates.pretty(retest)}.",
                    "Error log",
                )
            }
        }

        // Settings and templates.
        if (snapshot.settings.accuracyWeak >= snapshot.settings.accuracyStrong) {
            issues += warning("Accuracy thresholds overlap", "Weak accuracy must be below strong accuracy.", "Settings")
        }
        if (snapshot.templates.count { it.isDefault } > 1) {
            issues += warning("Multiple default mastery templates", "More than one template is marked default.", "Mastery")
        }
        snapshot.templates.forEach { template ->
            val steps = snapshot.masterySteps.filter { it.templateId == template.id }
            if (steps.isEmpty()) {
                issues += warning("Template without cycles", "\"${template.name}\" has no mastery cycles.", "Mastery")
            }
        }

        // Weekly recovery: report-only checks, never repair.
        val weekStartDay = snapshot.settings.weekStartDay.coerceIn(1, 7)
        snapshot.reviews.forEach { review ->
            val target = Dates.parse(review.targetWeekStartDate)
            if (target == null) {
                issues += warning(
                    "Recovery review has an invalid target week",
                    "Review ${review.id} has target '${review.targetWeekStartDate}'.",
                    "Recovery",
                )
            } else if (target != Dates.weekStart(target, weekStartDay)) {
                issues += warning(
                    "Recovery review target is not a week start",
                    "${Dates.pretty(target)} is not the configured start of a week.",
                    "Recovery",
                )
            }
            if (review.status == "SETTLED" &&
                abs((review.placedMinutes + review.overflowMinutes) - review.carriedMinutes) > 1
            ) {
                issues += warning(
                    "Recovery minutes do not reconcile",
                    "Week of ${review.targetWeekStartDate}: carried ${Dates.formatMinutes(review.carriedMinutes)}, " +
                        "placed ${Dates.formatMinutes(review.placedMinutes)}, overflow ${Dates.formatMinutes(review.overflowMinutes)}.",
                    "Recovery",
                )
            }
            if (review.streakAfter < 0) {
                issues += error("Negative recovery streak", "Streak is ${review.streakAfter} for ${review.targetWeekStartDate}.", "Recovery")
            }
            if (review.placedMinutes > 0 && target != null) {
                val placedOnDevice = snapshot.blocks
                    .filter { block ->
                        block.isRecovery &&
                            Dates.parse(block.date)?.let { it in Dates.weekDays(target) } == true
                    }
                    .sumOf { it.plannedMinutes }
                if (abs(placedOnDevice - review.placedMinutes) > 1) {
                    issues += warning(
                        "Recovery blocks do not match the review",
                        "Week of ${review.targetWeekStartDate}: blocks total ${Dates.formatMinutes(placedOnDevice)}, " +
                            "review placed ${Dates.formatMinutes(review.placedMinutes)}.",
                        "Recovery",
                    )
                }
            }
        }
        snapshot.blocks.filter { it.isRecovery }.groupBy { block ->
            Dates.parse(block.date)?.let { Dates.weekStart(it, weekStartDay) }
        }.forEach { (weekStart, blocks) ->
            if (weekStart == null) return@forEach
            val settled = snapshot.reviews.any {
                it.status == "SETTLED" && it.targetWeekStartDate == Dates.format(weekStart)
            }
            if (!settled) {
                issues += info(
                    "Recovery blocks without a settlement",
                    "Week of ${Dates.format(weekStart)} has ${blocks.size} recovery block(s) but no settled review.",
                    "Recovery",
                )
            }
        }
        if (snapshot.reviews.isNotEmpty() || snapshot.shieldEvents.isNotEmpty()) {
            val earned = snapshot.shieldEvents.count { it.type == ShieldEngine.TYPE_EARNED }
            val spent = snapshot.shieldEvents.count { it.type == ShieldEngine.TYPE_SPENT }
            val balance = ShieldEngine.balance(snapshot.shieldEvents)
            if (balance != (earned - spent).coerceAtLeast(0)) {
                issues += warning(
                    "Shield balance is capped",
                    "Earned $earned, spent $spent, usable balance $balance (cap ${ShieldEngine.MAX_SHIELDS}).",
                    "Recovery",
                )
            }
            if (earned > 0 && spent > earned) {
                issues += warning(
                    "More shields spent than earned",
                    "$spent shield(s) spent but only $earned earned.",
                    "Recovery",
                )
            }
        }


        // Guided AI Plan: report-only checks, never rewrite the stored plan.
        snapshot.guidedPlan?.let { plan ->
            if (plan.projectId != snapshot.project.id) {
                issues += warning(
                    "Guided plan belongs to another project",
                    "Guided plan ${plan.id} references project ${plan.projectId}, not ${snapshot.project.id}.",
                    "Guided plan",
                )
            }
            val document = GuidedPlanDocumentCodec.decode(plan.documentJson)
            if (document == null) {
                issues += error(
                    "Guided plan unreadable",
                    "The stored guided plan document cannot be decoded.",
                    "Guided plan",
                )
            } else {
                val expectedFingerprint = GuidedPlanDocumentCodec.fingerprint(document)
                if (plan.fingerprint != expectedFingerprint) {
                    issues += warning(
                        "Guided plan fingerprint mismatch",
                        "The stored fingerprint does not match the plan document.",
                        "Guided plan",
                    )
                }
                val validation = GuidedPlanValidator.validate(document)
                validation.errors.forEach { message ->
                    issues += error("Guided plan: $message", message, "Guided plan")
                }
                validation.warnings.forEach { message ->
                    issues += warning("Guided plan: $message", message, "Guided plan")
                }
                checkGuidedTracker(snapshot, document, issues)
            }
        }

        // Availability.
        snapshot.profile?.let { profile ->
            val weeklySum = snapshot.weeklyAvailability.sumOf { it.regularHours }
            if (profile.weeklyTargetHours > 0 && weeklySum + 0.25 < profile.weeklyTargetHours) {
                issues += info(
                    "Weekly target above configured days",
                    "Target ${Dates.formatHours(profile.weeklyTargetHours)} vs ${Dates.formatHours(weeklySum)} across weekdays.",
                    "Availability",
                )
            }
        }

        return issues
    }

    private fun checkGuidedTracker(
        snapshot: ProjectSnapshot,
        document: com.preppilot.app.domain.aiplan.GuidedPlanDocument,
        issues: MutableList<IntegrityIssue>,
    ) {
        val planDayNumbers = document.days.map { it.day }.toSet()
        val totalDays = document.days.size.takeIf { it > 0 } ?: document.plan.totalDays
        val validDay: (Int) -> Boolean = { day ->
            if (planDayNumbers.isNotEmpty()) day in planDayNumbers else day in 1..totalDays
        }
        snapshot.guidedDayProgress.forEach { row ->
            if (!validDay(row.dayNumber)) {
                issues += warning(
                    "Guided tracker: day outside plan",
                    "Day ${row.dayNumber} progress does not match any day in the guided plan.",
                    "Guided plan",
                )
            }
        }
        val cycleIndices = document.revisionCycle.indices.toSet()
        snapshot.guidedRevisionCompletions.forEach { row ->
            if (!validDay(row.sourceDayNumber)) {
                issues += warning(
                    "Guided tracker: revision source day missing",
                    "Revision completion for day ${row.sourceDayNumber} references a day that is not in the guided plan.",
                    "Guided plan",
                )
            }
            if (row.cycleIndex !in cycleIndices) {
                issues += warning(
                    "Guided tracker: revision cycle missing",
                    "Revision completion for day ${row.sourceDayNumber} references cycle ${row.cycleIndex}, which is not in the guided plan.",
                    "Guided plan",
                )
            }
        }
        val plannedMockNumbers = document.mocks.map { it.number }.toSet()
        snapshot.guidedMockResults.forEach { row ->
            if (row.mockNumber !in plannedMockNumbers) {
                issues += warning(
                    "Guided tracker: mock not in plan",
                    "Mock result ${row.mockNumber} does not match any planned mock.",
                    "Guided plan",
                )
            }
        }
    }

    private fun error(title: String, detail: String, category: String) =
        IntegrityIssue(IssueSeverity.ERROR, title, detail, category)

    private fun warning(title: String, detail: String, category: String) =
        IntegrityIssue(IssueSeverity.WARNING, title, detail, category)

    private fun info(title: String, detail: String, category: String) =
        IntegrityIssue(IssueSeverity.INFO, title, detail, category)
}
