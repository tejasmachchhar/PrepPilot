package com.preppilot.app.domain

import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyAvailabilityOverrideEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Priority(val value: Int, val label: String) {
    HIGH(1, "High"),
    MEDIUM(2, "Medium"),
    LOW(3, "Low");

    companion object {
        fun from(value: Int): Priority = entries.firstOrNull { it.value == value } ?: MEDIUM
    }
}

enum class ResourceType(val label: String) {
    VIDEO("Video lecture"),
    ONE_SHOT("One-shot lecture"),
    PLAYLIST("Video playlist"),
    LIVE_CLASS("Live class"),
    TEXTBOOK("Textbook"),
    EBOOK("E-book"),
    PDF("PDF"),
    PDF_NOTES("PDF notes"),
    HANDWRITTEN_NOTES("Handwritten notes"),
    REFERENCE_BOOK("Reference book"),
    FORMULA_SHEET("Formula sheet"),
    MIND_MAP("Mind map"),
    FLASHCARDS("Flashcards"),
    QUESTION_BANK("Question bank"),
    PYQ("Previous-year questions"),
    PRACTICE_SET("Practice set"),
    WORKSHEET("Worksheet"),
    ASSIGNMENT("Assignment"),
    MOCK_TEST("Mock test"),
    AUDIO_LECTURE("Audio lecture"),
    DOUBT_SESSION("Doubt-solving session"),
    NOTES("Notes"),
    WEBSITE("Website"),
    OTHER("Other");

    val isTimeBased: Boolean
        get() = this in setOf(VIDEO, ONE_SHOT, PLAYLIST, LIVE_CLASS, AUDIO_LECTURE, DOUBT_SESSION)

    val isPageBased: Boolean
        get() = this in setOf(
            EBOOK, PDF, PDF_NOTES, TEXTBOOK, REFERENCE_BOOK,
            HANDWRITTEN_NOTES, FORMULA_SHEET, MIND_MAP, NOTES,
        )

    val isQuestionBased: Boolean
        get() = this in setOf(QUESTION_BANK, PYQ, PRACTICE_SET, WORKSHEET, ASSIGNMENT, MOCK_TEST)

    val isCardBased: Boolean
        get() = this == FLASHCARDS

    val progressUnit: String
        get() = when {
            isTimeBased -> "minutes"
            isPageBased -> "pages"
            isQuestionBased -> "questions"
            isCardBased -> "cards"
            else -> "items"
        }

    val totalUnitLabel: String
        get() = when {
            isTimeBased -> "Total minutes"
            isPageBased -> "Total pages"
            isQuestionBased -> "Total questions"
            isCardBased -> "Total cards"
            else -> "Total items (optional)"
        }

    companion object {
        fun from(value: String): ResourceType = entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class ActivityCategory(val label: String) {
    LEARNING("Learning"),
    READING("Reading"),
    PRACTICE("Practice"),
    REVISION("Revision"),
    TEST("Test"),
    OTHER("Other");

    companion object {
        fun from(value: String): ActivityCategory = entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class SessionStatus(val label: String) {
    COMPLETED("Completed"),
    PARTIALLY_COMPLETED("Partially completed"),
    SKIPPED("Skipped");

    companion object {
        fun from(value: String): SessionStatus = entries.firstOrNull { it.name == value } ?: COMPLETED
    }
}

enum class BlockStatus(val label: String) {
    PENDING("Pending"),
    DONE("Done"),
    SKIPPED("Skipped"),
    MOVED("Moved");

    companion object {
        fun from(value: String): BlockStatus = entries.firstOrNull { it.name == value } ?: PENDING
    }
}

enum class MasteryStatus(val label: String) {
    NOT_STARTED("Not started"),
    IN_PROGRESS("In progress"),
    DONE("Done");

    companion object {
        fun from(value: String): MasteryStatus = entries.firstOrNull { it.name == value } ?: NOT_STARTED
    }
}

enum class ScheduleStatus(val label: String) {
    DONE("Done"),
    OVERDUE("Overdue"),
    BEHIND("Behind"),
    NOT_YET_DUE("Not yet due"),
    AHEAD("Ahead"),
    ON_TRACK("On track");

    companion object {
        fun from(value: String): ScheduleStatus = entries.firstOrNull { it.name == value } ?: ON_TRACK
    }
}

enum class ErrorStatus(val label: String) {
    OPEN("Open"),
    RETEST_PENDING("Retest pending"),
    RESOLVED("Resolved");

    companion object {
        fun from(value: String): ErrorStatus = entries.firstOrNull { it.name == value } ?: OPEN
    }
}

enum class PlanKind(val label: String) {
    LEARNING("Learning"),
    PRACTICE("Practice"),
    REVISION("Revision"),
    TEST("Test"),
    OTHER("Other");

    companion object {
        fun from(value: String): PlanKind = entries.firstOrNull { it.name == value } ?: OTHER
    }
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class AvailabilityMode { BASIC, ADVANCED }

/** Result of the 24-hour time-budget calculation for one date. */
data class DayCapacity(
    val date: LocalDate,
    val regularHours: Double,
    val bonusHours: Double,
    val freeHours: Double,
    val workHours: Double = 0.0,
    val commuteHours: Double = 0.0,
    val sleepHours: Double = 0.0,
    val routineHours: Double = 0.0,
    val requestedHours: Double = 0.0,
    val isOff: Boolean = false,
    val cappedByRealTime: Boolean = false,
    val warnings: List<String> = emptyList(),
) {
    val totalHours: Double get() = regularHours + bonusHours
}

data class WeekCapacity(
    val weekStart: LocalDate,
    val days: List<DayCapacity>,
) {
    val regularHours: Double = days.sumOf { it.regularHours }
    val bonusHours: Double = days.sumOf { it.bonusHours }
    val totalHours: Double = regularHours + bonusHours
}

/** Target hours for a topic, split into the workbook's activity buckets. */
data class TopicWorkload(
    val topicId: Long,
    val totalHours: Double,
    val learningHours: Double,
    val practiceHours: Double,
    val revisionHours: Double,
)

data class FeasibilityReport(
    val totalWorkloadHours: Double,
    val totalCapacityHours: Double,
    val scheduledHours: Double,
    val shortageHours: Double,
    val utilisationPct: Double,
    val overloadedWeeks: List<LocalDate>,
    val suggestions: List<String>,
) {
    val isFeasible: Boolean get() = shortageHours <= 0.25
}

data class PlannedBlock(
    val date: String,
    val topicId: Long,
    val label: String,
    val kind: PlanKind,
    val minutes: Int,
)

data class WeekAllocation(
    val weekStart: LocalDate,
    val plannedMinutes: Int,
    val learningMinutes: Int,
    val practiceMinutes: Int,
    val revisionMinutes: Int,
    val byTopic: Map<Long, Int>,
    val blocks: List<PlannedBlock>,
)

data class PlanResult(
    val projectId: Long,
    val weeks: List<WeekAllocation>,
    val feasibility: FeasibilityReport,
    val warnings: List<String>,
    /** Null when weekly recovery is off for this project. */
    val recovery: RecoverySummary? = null,
)

data class RecoveryWeekSummary(
    val weekStart: LocalDate,
    val reservedMinutes: Int,
    val contentMinutes: Int,
    val windowDates: List<LocalDate>,
)

data class RecoverySummary(
    val enabled: Boolean,
    val mode: String,
    val reservePct: Double,
    val reservedMinutes: Int,
    val contentMinutes: Int,
    val weeks: List<RecoveryWeekSummary>,
)

data class MasterySummary(
    val templateId: Long?,
    val templateName: String,
    val steps: List<MasteryStepEntity>,
    val completedRequired: Int,
    val requiredCount: Int,
    val isMastered: Boolean,
    val progressByStep: Map<Long, TopicMasteryProgressEntity>,
)

/** Topic-level progress. All values derive from one calculation layer. */
data class TopicProgress(
    val topicId: Long,
    val plannedHours: Double,
    val learningTarget: Double,
    val practiceTarget: Double,
    val revisionTarget: Double,
    val actualHours: Double,
    val actualLearningHours: Double,
    val actualPracticeHours: Double,
    val actualRevisionHours: Double,
    val actualOtherHours: Double,
    val extraHours: Double,
    val completionPct: Double,
    val expectedHoursToDate: Double,
    val sessionsCount: Int,
    val questionsAttempted: Int,
    val questionsCorrect: Int,
    val questionsIncorrect: Int,
    val accuracyPct: Double?,
    val lastStudiedDate: LocalDate?,
    val daysSinceLastStudy: Long?,
    val mastery: MasterySummary,
    val resourceCompletionPct: Double?,
    val status: ScheduleStatus,
    val targetHoursMet: Boolean,
    val inactivityWarning: Boolean,
) {
    val remainingHours: Double get() = max(0.0, plannedHours - actualHours)
    val scheduleStatus: ScheduleStatus get() = status
}

data class SubjectProgress(
    val subject: SubjectEntity,
    val topics: List<TopicProgress>,
    val plannedHours: Double,
    val actualHours: Double,
    val completionPct: Double,
    val masteredTopics: Int,
    val inProgressTopics: Int,
    val notStartedTopics: Int,
    val behindTopics: Int,
    val overdueTopics: Int,
)

data class ExamCountdown(
    val phase: ExamPhaseEntity,
    val daysRemaining: Long,
)

data class TodayStats(
    val date: LocalDate,
    val targetMinutes: Int,
    val actualMinutes: Int,
    val completedSessions: Int,
    val topicsStudied: Int,
    val plannedBlocks: Int,
    val completedBlocks: Int,
) {
    val achievementPct: Double
        get() = if (targetMinutes <= 0) (if (actualMinutes > 0) 100.0 else 0.0)
        else (actualMinutes.toDouble() / targetMinutes * 100.0).coerceAtMost(199.0)
}

data class WeekStats(
    val weekStart: LocalDate,
    val plannedMinutes: Int,
    val actualMinutes: Int,
    val learningMinutes: Int,
    val practiceMinutes: Int,
    val revisionMinutes: Int,
    val capacityHours: Double,
) {
    val achievementPct: Double
        get() = if (plannedMinutes <= 0) (if (actualMinutes > 0) 100.0 else 0.0)
        else (actualMinutes.toDouble() / plannedMinutes * 100.0).coerceAtMost(199.0)
    val utilisationPct: Double
        get() = if (capacityHours <= 0) 0.0 else actualMinutes / 60.0 / capacityHours * 100.0
}

data class ProjectOverview(
    val project: ProjectEntity,
    val phases: List<ExamPhaseEntity>,
    val currentWeek: Int,
    val totalWeeks: Int,
    val plannedHours: Double,
    val actualHours: Double,
    val remainingHours: Double,
    val completionPct: Double,
    val learningCompletionPct: Double,
    val practiceCompletionPct: Double,
    val topicCount: Int,
    val masteredTopics: Int,
    val inProgressTopics: Int,
    val notStartedTopics: Int,
    val behindTopics: Int,
    val overdueTopics: Int,
    val today: TodayStats,
    val week: WeekStats,
    val subjects: List<SubjectProgress>,
    val countdowns: List<ExamCountdown>,
) {
    val daysToNextExam: Long? get() = countdowns.minOfOrNull { it.daysRemaining }
}

data class MockScore(
    val correct: Int,
    val incorrect: Int,
    val unattempted: Int,
    val marksPerCorrect: Double,
    val negativeMarking: Double,
    val maxMarks: Double,
) {
    val attempted: Int get() = correct + incorrect
    val netScore: Double get() = correct * marksPerCorrect - incorrect * negativeMarking
    val scorePct: Double get() = if (maxMarks > 0) (netScore / maxMarks * 100.0) else 0.0
    val accuracyPct: Double get() = if (attempted > 0) correct.toDouble() / attempted * 100.0 else 0.0
}

/** Date helpers used across engines and UI. */
object Dates {
    private val iso = DateTimeFormatter.ISO_LOCAL_DATE
    private val fileStampFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

    fun parse(value: String?): LocalDate? = runCatching { value?.let(LocalDate::parse) }.getOrNull()
    fun format(date: LocalDate): String = date.format(iso)
    fun today(): LocalDate = LocalDate.now()
    fun pretty(date: LocalDate, pattern: String = "dd MMM yyyy"): String =
        runCatching { date.format(DateTimeFormatter.ofPattern(pattern)) }.getOrDefault(date.toString())

    /** Filesystem-safe stamp so repeated exports never overwrite each other. */
    fun fileStamp(at: LocalDateTime = LocalDateTime.now()): String = at.format(fileStampFormat)

    fun weekStart(date: LocalDate, weekStartDay: Int = DayOfWeek.MONDAY.value): LocalDate {
        val target = if (weekStartDay in 1..7) weekStartDay else DayOfWeek.MONDAY.value
        var d = date
        while (d.dayOfWeek.value != target) d = d.minusDays(1)
        return d
    }

    fun weekDays(weekStart: LocalDate): List<LocalDate> = (0L..6L).map { weekStart.plusDays(it) }

    fun daysBetween(from: LocalDate, to: LocalDate): Long = ChronoUnit.DAYS.between(from, to)

    fun weeksBetween(start: LocalDate, end: LocalDate, weekStartDay: Int = 1): List<LocalDate> {
        if (end.isBefore(start)) return emptyList()
        val out = mutableListOf<LocalDate>()
        var cursor = weekStart(start, weekStartDay)
        val last = weekStart(end, weekStartDay)
        while (!cursor.isAfter(last)) {
            out += cursor
            cursor = cursor.plusWeeks(1)
        }
        return out
    }

    fun currentWeekNumber(projectStart: LocalDate, today: LocalDate): Int {
        if (today.isBefore(projectStart)) return 1
        return (daysBetween(weekStart(projectStart), weekStart(today)) / 7).toInt() + 1
    }

    fun formatMinutes(minutes: Int): String {
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "${m}m"
            m == 0 -> "${h}h"
            else -> "${h}h ${m}m"
        }
    }

    fun formatHours(hours: Double): String {
        if (abs(hours - hours.roundToInt()) < 0.05) return "${hours.roundToInt()}h"
        return String.format("%.1fh", hours)
    }
}

/** Inclusive date window used by planning and reporting. */
data class DateWindow(val start: LocalDate, val end: LocalDate) {
    val days: List<LocalDate>
        get() = if (end.isBefore(start)) emptyList()
        else generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toList()
}

fun settingsOrDefault(settings: AppSettingsEntity?): AppSettingsEntity = settings ?: AppSettingsEntity()

fun Priority.weight(): Double = when (this) {
    Priority.HIGH -> 3.0
    Priority.MEDIUM -> 2.0
    Priority.LOW -> 1.0
}

fun MasteryStatus.isDone(): Boolean = this == MasteryStatus.DONE
