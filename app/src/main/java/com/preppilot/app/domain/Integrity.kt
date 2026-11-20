package com.preppilot.app.domain

import com.preppilot.app.data.db.DailyPlanBlockEntity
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
                val blocks = snapshot.blocks.filter { it.date in plan.weekStartDate..Dates.format(weekEnd) && it.status != BlockStatus.MOVED.name }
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
            if (resource.totalUnits <= 0 && resource.type in listOf("VIDEO", "PLAYLIST", "BOOK", "PDF")) {
                issues += info(
                    "Resource has no content size",
                    "\"${resource.title}\" cannot show completion until its total minutes/pages are set.",
                    "Resources",
                )
            }
        }
        snapshot.videos.filter { it.durationMinutes > 0 && it.watchedMinutes > it.durationMinutes + 0.01 }.forEach { video ->
            issues += warning("Video progress exceeds duration", "\"${video.title}\" watched more than its duration.", "Resources")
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

    private fun error(title: String, detail: String, category: String) =
        IntegrityIssue(IssueSeverity.ERROR, title, detail, category)

    private fun warning(title: String, detail: String, category: String) =
        IntegrityIssue(IssueSeverity.WARNING, title, detail, category)

    private fun info(title: String, detail: String, category: String) =
        IntegrityIssue(IssueSeverity.INFO, title, detail, category)
}
