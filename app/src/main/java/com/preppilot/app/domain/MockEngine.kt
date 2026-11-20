package com.preppilot.app.domain

import com.preppilot.app.data.db.ErrorLogEntity
import com.preppilot.app.data.db.MockSectionScoreEntity
import com.preppilot.app.data.db.MockTestEntity
import java.time.LocalDate

/** Mock-test scoring and error analytics, independent of the UI. */
object MockEngine {

    fun score(mock: MockTestEntity): MockScore = MockScore(
        correct = mock.correct,
        incorrect = mock.incorrect,
        unattempted = mock.unattempted,
        marksPerCorrect = mock.marksPerCorrect,
        negativeMarking = mock.negativeMarking,
        maxMarks = mock.maxMarks,
    )

    fun score(
        correct: Int,
        incorrect: Int,
        unattempted: Int,
        marksPerCorrect: Double,
        negativeMarking: Double,
        maxMarks: Double,
    ): MockScore = MockScore(correct, incorrect, unattempted, marksPerCorrect, negativeMarking, maxMarks)

    fun sectionScore(section: MockSectionScoreEntity, fallbackCorrect: Double, fallbackNegative: Double): MockScore =
        MockScore(
            correct = section.correct,
            incorrect = section.incorrect,
            unattempted = section.unattempted,
            marksPerCorrect = section.marksPerCorrect ?: fallbackCorrect,
            negativeMarking = section.negativeMarking ?: fallbackNegative,
            maxMarks = section.maxMarks,
        )

    /** Validation shared by the entry form and the integrity screen. */
    fun validate(mock: MockTestEntity, sections: List<MockSectionScoreEntity> = emptyList()): List<String> {
        val issues = mutableListOf<String>()
        if (mock.correct < 0 || mock.incorrect < 0 || mock.unattempted < 0) {
            issues += "Question counts cannot be negative."
        }
        if (mock.totalQuestions > 0) {
            val sum = mock.correct + mock.incorrect + mock.unattempted
            if (sum != mock.totalQuestions) {
                issues += "Correct + incorrect + unattempted ($sum) must equal total questions (${mock.totalQuestions})."
            }
        }
        if (mock.marksPerCorrect <= 0) issues += "Marks per correct answer must be greater than zero."
        if (mock.negativeMarking < 0) issues += "Negative marking cannot be negative."
        if (mock.maxMarks <= 0) issues += "Maximum marks must be greater than zero."
        val score = score(mock)
        if (mock.maxMarks > 0 && score.netScore > mock.maxMarks + 0.01) {
            issues += "Net score ${format(score.netScore)} exceeds maximum marks ${format(mock.maxMarks)}. Check the marking scheme."
        }
        mock.percentile?.let { if (it < 0 || it > 100) issues += "Percentile must be between 0 and 100." }
        mock.rank?.let { if (it < 1) issues += "Rank must be 1 or higher." }
        if (sections.isNotEmpty()) {
            val sc = sections.sumOf { it.correct }
            val si = sections.sumOf { it.incorrect }
            val su = sections.sumOf { it.unattempted }
            if (mock.correct + mock.incorrect + mock.unattempted > 0 &&
                (sc != mock.correct || si != mock.incorrect || su != mock.unattempted)
            ) {
                issues += "Section totals (C$sc / I$si / U$su) do not match the overall result."
            }
            val sectionMax = sections.sumOf { it.maxMarks }
            if (mock.maxMarks > 0 && sectionMax > 0 && kotlin.math.abs(sectionMax - mock.maxMarks) > 0.5) {
                issues += "Section maximum marks (${format(sectionMax)}) do not add up to the paper maximum (${format(mock.maxMarks)})."
            }
        }
        return issues
    }

    fun trend(mocks: List<MockTestEntity>): List<Pair<LocalDate, Double>> =
        mocks.mapNotNull { mock ->
            Dates.parse(mock.date)?.let { date -> date to score(mock).scorePct }
        }.sortedBy { it.first }

    fun accuracyTrend(mocks: List<MockTestEntity>): List<Pair<LocalDate, Double>> =
        mocks.mapNotNull { mock ->
            Dates.parse(mock.date)?.let { date -> date to score(mock).accuracyPct }
        }.sortedBy { it.first }

    fun averageAccuracy(mocks: List<MockTestEntity>): Double? {
        val withAttempts = mocks.filter { it.correct + it.incorrect > 0 }
        if (withAttempts.isEmpty()) return null
        val correct = withAttempts.sumOf { it.correct }
        val attempted = withAttempts.sumOf { it.correct + it.incorrect }
        return if (attempted > 0) correct.toDouble() / attempted * 100.0 else null
    }

    /** Topics with repeated errors, used for revision recommendations. */
    fun repeatedErrorTopics(errors: List<ErrorLogEntity>, threshold: Int = 2): Map<Long, Int> =
        errors.filter { it.topicId != null }
            .groupingBy { it.topicId!! }
            .eachCount()
            .filterValues { it >= threshold }

    fun unresolvedErrorsByTopic(errors: List<ErrorLogEntity>): Map<Long, Int> =
        errors.filter { it.topicId != null && it.status != ErrorStatus.RESOLVED.name }
            .groupingBy { it.topicId!! }
            .eachCount()

    fun errorCauses(errors: List<ErrorLogEntity>): List<Pair<String, Int>> =
        errors.groupingBy { it.causeCategory }.eachCount().toList().sortedByDescending { it.second }

    private fun format(value: Double): String =
        if (kotlin.math.abs(value - value.toInt()) < 0.005) value.toInt().toString()
        else String.format(java.util.Locale.US, "%.2f", value)
}
