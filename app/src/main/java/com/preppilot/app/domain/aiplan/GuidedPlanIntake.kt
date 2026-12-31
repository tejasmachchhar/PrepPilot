package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.Dates
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Daily study time bands shown on the intake form and in the prompt. */
enum class StudyHours(val key: String, val label: String) {
    ONE_TO_TWO("1-2", "1–2 hours"),
    TWO_TO_THREE("2-3", "2–3 hours"),
    THREE_TO_FOUR("3-4", "3–4 hours"),
    FIVE_TO_SIX("5-6", "5–6 hours"),
    MORE_THAN_SIX("6+", "More than 6 hours");

    companion object {
        fun fromKey(key: String?): StudyHours =
            entries.firstOrNull { it.key == key } ?: THREE_TO_FOUR
    }
}

/** Current preparation level bands. */
enum class PreparationLevel(val key: String, val label: String) {
    BEGINNER("beginner", "Beginner – need basics"),
    INTERMEDIATE("intermediate", "Intermediate – know concepts, need revision"),
    GOOD("good", "Good – need MCQs and practice"),
    STRONG("strong", "Strong – mostly mocks and revision");

    companion object {
        fun fromKey(key: String?): PreparationLevel =
            entries.firstOrNull { it.key == key } ?: INTERMEDIATE
    }
}

/** Preferred study method. */
enum class PreferredMethod(val key: String, val label: String) {
    SELF_STUDY_MCQS("self_study_mcqs", "Self-study with MCQs"),
    YOUTUBE_NOTES_MCQS("youtube_notes_mcqs", "YouTube + notes + MCQs"),
    BOOKS_PDF_MCQS("books_pdf_mcqs", "Books or PDFs + MCQs"),
    COMBINATION("combination", "Combination of all");

    companion object {
        fun fromKey(key: String?): PreferredMethod =
            entries.firstOrNull { it.key == key } ?: YOUTUBE_NOTES_MCQS
    }
}

/**
 * Immutable input for the Guided AI Plan prompt.
 *
 * All fields except [examName] have a default, so the form only needs a name
 * before the user can generate a prompt. The class is plain Kotlin so
 * validation, day calculation and prompt generation stay JVM-testable.
 */
data class GuidedPlanIntake(
    val examName: String = "",
    val conductingBody: String = "",
    val candidateBackground: String = "",
    val examDateKnown: Boolean = false,
    val examDate: LocalDate? = null,
    val planLengthDays: Int = DEFAULT_PLAN_LENGTH_DAYS,
    val startDate: LocalDate? = null,
    val studyHours: StudyHours = StudyHours.THREE_TO_FOUR,
    val preparationLevel: PreparationLevel = PreparationLevel.INTERMEDIATE,
    val preferredMethod: PreferredMethod = PreferredMethod.YOUTUBE_NOTES_MCQS,
    val sourceText: String = "",
    val sourceLink: String = "",
) {
    /** The plan starts today when no explicit start date has been chosen. */
    fun resolvedStartDate(today: LocalDate = Dates.today()): LocalDate = startDate ?: today

    /** True when either a pasted source or a source link was supplied. */
    val sourceProvided: Boolean
        get() = sourceText.isNotBlank() || sourceLink.isNotBlank()

    val sourceTextProvided: Boolean
        get() = sourceText.isNotBlank()

    /**
     * Number of consecutive plan days the AI must cover.
     *
     * If an exam date is known this is inclusive of both the start date and the
     * exam date, clamped to 1..365. Otherwise the selected fixed length is used.
     */
    fun totalDays(today: LocalDate = Dates.today()): Int {
        val start = resolvedStartDate(today)
        val knownDate = examDate
        if (examDateKnown && knownDate != null) {
            val inclusive = ChronoUnit.DAYS.between(start, knownDate).toInt() + 1
            return inclusive.coerceIn(1, MAX_TOTAL_DAYS)
        }
        return planLengthDays.coerceIn(1, MAX_TOTAL_DAYS)
    }

    /** True when a known exam date puts the plan beyond the UI hint threshold. */
    fun isLongPlan(today: LocalDate = Dates.today()): Boolean =
        examDateKnown && totalDays(today) > LONG_PLAN_HINT_DAYS

    /** Blocking validation messages; empty means the prompt can be generated. */
    fun validationErrors(today: LocalDate = Dates.today()): List<String> = buildList {
        if (examName.isBlank()) add(ERROR_EXAM_NAME_REQUIRED)
        val start = resolvedStartDate(today)
        if (start.isBefore(today)) add(ERROR_START_DATE_IN_PAST)
        if (examDateKnown) {
            val exam = examDate
            when {
                exam == null -> add(ERROR_EXAM_DATE_REQUIRED)
                exam.isBefore(start) -> add(ERROR_EXAM_DATE_BEFORE_START)
            }
        }
    }

    fun isValid(today: LocalDate = Dates.today()): Boolean =
        validationErrors(today).isEmpty()

    /** Copy with user-entered text trimmed for display/prompt generation. */
    fun normalized(): GuidedPlanIntake = copy(
        examName = examName.trim(),
        conductingBody = conductingBody.trim(),
        candidateBackground = candidateBackground.trim(),
        sourceLink = sourceLink.trim(),
    )

    companion object {
        const val DEFAULT_PLAN_LENGTH_DAYS = 60
        val PLAN_LENGTH_OPTIONS: List<Int> = listOf(30, 45, 60, 90)
        const val MAX_TOTAL_DAYS = 365
        const val LONG_PLAN_HINT_DAYS = 180

        const val ERROR_EXAM_NAME_REQUIRED = "Exam or post name is required."
        const val ERROR_START_DATE_IN_PAST = "Plan start date cannot be before today."
        const val ERROR_EXAM_DATE_REQUIRED =
            "Choose an exam date or switch \"Have you got an exam date announced?\" to No."
        const val ERROR_EXAM_DATE_BEFORE_START =
            "Exam date must be on or after the plan start date."
    }
}
