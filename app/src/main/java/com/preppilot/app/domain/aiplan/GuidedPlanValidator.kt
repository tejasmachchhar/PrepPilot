package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.Dates
import java.time.LocalDate

/**
 * Structural and semantic validation for a guided plan document.
 *
 * Blocking [GuidedPlanValidation.errors] prevent import. [warnings] are shown
 * to the user and stored with the committed plan but do not block import.
 */
object GuidedPlanValidator {

    private val ALLOWED_KINDS = setOf("study", "revision", "test", "mock")
    private val ISO_DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun validate(document: GuidedPlanDocument): GuidedPlanValidation {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (document.schemaVersion != GuidedPlanPromptTemplate.SCHEMA_VERSION) {
            errors += "Unsupported guided plan schema version ${document.schemaVersion}. " +
                "Expected ${GuidedPlanPromptTemplate.SCHEMA_VERSION}."
        }

        val planStart = validateStartDate(document.plan.startDate, errors, warnings)
        val examDate = validateOptionalDate(
            document.plan.examDate,
            label = "Exam date",
            errors = errors,
            warnings = warnings,
        )

        if (document.plan.totalDays <= 0) {
            errors += "The plan must contain at least one day."
        }
        if (document.days.isEmpty()) {
            errors += "The plan has no day-wise schedule."
        } else if (document.plan.totalDays > 0 && document.plan.totalDays != document.days.size) {
            errors += "Plan totalDays (${document.plan.totalDays}) does not match the " +
                "number of day rows (${document.days.size})."
        }

        if (document.exam.name.isBlank()) {
            warnings += "The plan has no exam name; the project name from your intake will be used."
        }
        if (document.pattern.totalQuestions != null && document.pattern.totalQuestions!! < 0) {
            errors += "Pattern totalQuestions cannot be negative."
        }
        if (document.pattern.totalMarks != null && document.pattern.totalMarks!! < 0) {
            errors += "Pattern totalMarks cannot be negative."
        }
        if (document.pattern.durationMinutes != null && document.pattern.durationMinutes!! < 0) {
            errors += "Pattern durationMinutes cannot be negative."
        }
        if (document.pattern.negativeMarking != null && document.pattern.negativeMarking!! < 0) {
            // Existing app convention stores the magnitude of negative marking.
            warnings += "negativeMarking is negative; its magnitude will be stored."
        }

        val partIds = mutableSetOf<String>()
        document.pattern.parts.forEachIndexed { index, part ->
            val label = "Pattern part ${index + 1}"
            if (part.id.isBlank()) warnings += "$label is missing an id."
            if (part.name.isBlank()) warnings += "$label is missing a name."
            if (part.id.isNotBlank() && !partIds.add(part.id.trim().lowercase())) {
                warnings += "Duplicate pattern part id '${part.id}'."
            }
            if (part.questions != null && part.questions!! < 0) {
                errors += "$label has a negative question count."
            }
            if (part.marks != null && part.marks!! < 0) {
                errors += "$label has negative marks."
            }
        }

        val topicIds = mutableSetOf<String>()
        document.topics.forEachIndexed { index, topic ->
            val label = "Topic ${index + 1}" + if (topic.name.isNotBlank()) " ('${topic.name}')" else ""
            if (topic.id.isBlank()) {
                errors += "$label is missing an id."
            } else if (!topicIds.add(topic.id.trim().lowercase())) {
                errors += "Duplicate topic id '${topic.id}'."
            }
            if (topic.name.isBlank()) errors += "$label is missing a name."
            if (topic.priority != null && topic.priority !in 1..3) {
                warnings += "$label has priority ${topic.priority}; expected 1, 2 or 3."
            }
            if (topic.mcqTarget != null && topic.mcqTarget!! < 0) {
                errors += "$label has a negative MCQ target."
            }
            if (topic.estimatedHours != null && topic.estimatedHours!! < 0) {
                errors += "$label has negative estimated hours."
            }
        }

        document.timeSplit.forEachIndexed { index, item ->
            val label = "Time split item ${index + 1}"
            if (item.area.isBlank()) warnings += "$label is missing an area."
            if (item.percent != null && item.percent!! < 0) {
                errors += "$label has a negative percentage."
            }
        }
        document.dailyRoutine.forEachIndexed { index, item ->
            val label = "Daily routine item ${index + 1}"
            if (item.activity.isBlank()) warnings += "$label is missing an activity."
            if (item.minutes != null && item.minutes!! < 0) {
                errors += "$label has negative minutes."
            }
        }

        val mockNumbers = mutableSetOf<Int>()
        document.mocks.forEachIndexed { index, mock ->
            val label = if (mock.number > 0) "Mock ${mock.number}" else "Mock ${index + 1}"
            if (mock.number <= 0) {
                errors += "$label must have a positive number."
            } else if (!mockNumbers.add(mock.number)) {
                errors += "Duplicate mock number ${mock.number}."
            }
            if (mock.purpose.isBlank()) warnings += "$label has no purpose."
            if (mock.day != null) {
                if (mock.day!! <= 0) {
                    errors += "$label has an invalid day ${mock.day}."
                } else if (document.days.isNotEmpty() && mock.day!! > document.days.size) {
                    errors += "$label is on day ${mock.day}, but the plan has only " +
                        "${document.days.size} day(s)."
                }
            } else {
                warnings += "$label has no day assigned."
            }
            validateOptionalDate(
                mock.date,
                label = "$label date",
                errors = errors,
                warnings = warnings,
            )
            if (mock.partAMarks != null && mock.partAMarks!! < 0) {
                errors += "$label has negative Part A marks."
            }
            if (mock.partBMarks != null && mock.partBMarks!! < 0) {
                errors += "$label has negative Part B marks."
            }
        }

        val seenDays = mutableSetOf<Int>()
        val duplicateDays = mutableListOf<Int>()
        var missingDateCount = 0
        document.days.forEachIndexed { index, day ->
            val label = "Day ${day.day.takeIf { it > 0 } ?: (index + 1)}"
            if (day.day <= 0) {
                errors += "Day row ${index + 1} has an invalid day number."
            } else if (!seenDays.add(day.day)) {
                duplicateDays += day.day
            }
            if (day.technicalTopic.isBlank()) {
                errors += "$label is missing a technical topic."
            }
            if (day.partATopic.isBlank()) {
                errors += "$label is missing a Part A / general topic."
            }
            val kind = day.kind.trim().lowercase()
            if (kind !in ALLOWED_KINDS) {
                errors += "$label has unknown kind '${day.kind}'. Use study, revision, test or mock."
            }
            val dateRaw = day.date?.trim().orEmpty()
            if (dateRaw.isEmpty()) {
                missingDateCount++
            } else if (!dateRaw.matches(ISO_DATE) || Dates.parse(dateRaw) == null) {
                errors += "$label has an invalid date '$dateRaw'. Use YYYY-MM-DD."
            } else if (planStart != null) {
                val expected = planStart.plusDays((day.day - 1).toLong())
                val actual = Dates.parse(dateRaw)
                if (actual != null && actual != expected) {
                    warnings += "$label date $dateRaw does not match the expected " +
                        "${Dates.format(expected)} (start date + ${day.day - 1} day(s))."
                }
            }
            day.technicalTopicIds.forEach { id ->
                if (id.isNotBlank() && id.trim().lowercase() !in topicIds) {
                    warnings += "$label references unknown topic id '$id'."
                }
            }
            val target = day.mcqTarget
            if (target != null) {
                if (target.technical != null && target.technical!! < 0) {
                    errors += "$label has a negative technical MCQ target."
                }
                if (target.partA != null && target.partA!! < 0) {
                    errors += "$label has a negative Part A MCQ target."
                }
            }
            if (day.mockNumber != null) {
                if (day.mockNumber!! <= 0) {
                    errors += "$label has an invalid mock number."
                } else if (day.mockNumber !in mockNumbers) {
                    errors += "$label references mock ${day.mockNumber}, which is not in mocks."
                }
            } else if (kind == "mock") {
                warnings += "$label is marked as a mock day but has no mockNumber."
            }
        }
        if (duplicateDays.isNotEmpty()) {
            errors += "Duplicate day number(s): ${duplicateDays.distinct().joinToString(", ")}."
        }
        if (seenDays.isNotEmpty()) {
            val expected = (1..seenDays.size).toList()
            val actual = seenDays.sorted()
            if (actual != expected) {
                val missing = expected.filter { it !in seenDays }
                errors += "Days must be consecutive starting at 1." +
                    if (missing.isNotEmpty()) " Missing day(s): ${missing.joinToString(", ")}." else ""
            }
        }
        if (missingDateCount > 0 && document.days.isNotEmpty()) {
            warnings += "$missingDateCount day(s) have no date; dates will be filled from the " +
                "plan start date."
        }
        if (document.days.isNotEmpty() && examDate != null) {
            val lastDay = planStart?.plusDays((document.days.size - 1).toLong())
            if (lastDay != null && examDate.isBefore(lastDay)) {
                warnings += "The exam date is before the last day of the plan."
            }
        }

        return GuidedPlanValidation(
            errors = errors.distinct(),
            warnings = warnings.distinct(),
        )
    }

    private fun validateStartDate(
        raw: String?,
        errors: MutableList<String>,
        warnings: MutableList<String>,
    ): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) {
            warnings += "The plan has no start date; the intake start date will be used."
            return null
        }
        if (!text.matches(ISO_DATE)) {
            errors += "Plan startDate '$text' is not an ISO date (YYYY-MM-DD)."
            return null
        }
        val parsed = Dates.parse(text)
        if (parsed == null) {
            errors += "Plan startDate '$text' is not a valid calendar date."
            return null
        }
        return parsed
    }

    private fun validateOptionalDate(
        raw: String?,
        label: String,
        errors: MutableList<String>,
        warnings: MutableList<String>,
    ): LocalDate? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        if (!text.matches(ISO_DATE)) {
            errors += "$label '$text' is not an ISO date (YYYY-MM-DD)."
            return null
        }
        val parsed = Dates.parse(text)
        if (parsed == null) {
            errors += "$label '$text' is not a valid calendar date."
            return null
        }
        return parsed
    }
}
