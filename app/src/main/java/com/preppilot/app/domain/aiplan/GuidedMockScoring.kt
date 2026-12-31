package com.preppilot.app.domain.aiplan

import com.preppilot.app.data.db.MockSectionScoreEntity
import com.preppilot.app.data.db.MockTestEntity
import com.preppilot.app.domain.MockEngine
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

enum class GuidedMockScoringMode { COUNTS, MANUAL }

enum class GuidedMockPartRole { PART_A, PART_B }

data class GuidedMockCounts(
    val correct: Int,
    val incorrect: Int,
)

data class GuidedScoringError(
    val field: String,
    val message: String,
)

data class GuidedMockCountsAvailability(
    val usable: Boolean,
    val reason: String? = null,
    val partA: GuidedPlanPart? = null,
    val partB: GuidedPlanPart? = null,
)

data class GuidedMockPartComputation(
    val role: GuidedMockPartRole,
    val partId: String,
    val name: String,
    val questions: Int,
    val marks: Double,
    val marksPerCorrect: Double,
    val negativeMarking: Double,
    val correct: Int,
    val incorrect: Int,
    val unattempted: Int,
    /** Full precision marks before display rounding. */
    val rawMarks: Double,
    /** Marks rounded to 2 decimals for display and storage. */
    val marksObtained: Double,
    val maxMarks: Double,
)

data class GuidedMockScoringResult(
    val mode: GuidedMockScoringMode,
    val usableCounts: Boolean,
    val reason: String? = null,
    val partA: GuidedMockPartComputation? = null,
    val partB: GuidedMockPartComputation? = null,
    val partAMarks: Double? = null,
    val partBMarks: Double? = null,
    val totalMarks: Double? = null,
    val maxMarks: Double? = null,
    val totalQuestions: Int = 0,
    val correct: Int = 0,
    val incorrect: Int = 0,
    val unattempted: Int = 0,
    val marksPerCorrect: Double = 1.0,
    val negativeMarking: Double = 0.0,
    val rawTotalMarks: Double? = null,
    val errors: List<GuidedScoringError> = emptyList(),
) {
    val isValid: Boolean get() = errors.isEmpty()
    val parts: List<GuidedMockPartComputation>
        get() = listOfNotNull(partA, partB)
}

data class GuidedMockManualResult(
    val partAMarks: Double? = null,
    val partBMarks: Double? = null,
    val totalMarks: Double? = null,
    val partAMaxMarks: Double? = null,
    val partBMaxMarks: Double? = null,
    val totalMaxMarks: Double? = null,
    val errors: List<GuidedScoringError> = emptyList(),
) {
    val isValid: Boolean get() = errors.isEmpty()
}

/**
 * Pure scoring for guided-plan mock results.
 *
 * Counts mode is used only when the plan pattern has a negative-marking value
 * and two identifiable parts with positive questions and marks. Otherwise the
 * UI and repository fall back to manual Part A / Part B marks.
 */
object GuidedMockScoring {

    fun availability(pattern: GuidedPlanPattern): GuidedMockCountsAvailability {
        if (pattern.negativeMarking == null) {
            return GuidedMockCountsAvailability(
                usable = false,
                reason = "Negative marking is not specified in the plan pattern.",
            )
        }
        val pair = identifyParts(pattern.parts)
            ?: return GuidedMockCountsAvailability(
                usable = false,
                reason = "The plan pattern needs two identifiable parts (Part A and Part B).",
            )
        val (a, b) = pair
        if ((a.questions ?: 0) <= 0 || (b.questions ?: 0) <= 0) {
            return GuidedMockCountsAvailability(
                usable = false,
                reason = "Part A and Part B question counts are needed for counts mode.",
                partA = a,
                partB = b,
            )
        }
        if ((a.marks ?: 0.0) <= 0.0 || (b.marks ?: 0.0) <= 0.0) {
            return GuidedMockCountsAvailability(
                usable = false,
                reason = "Part A and Part B maximum marks are needed for counts mode.",
                partA = a,
                partB = b,
            )
        }
        return GuidedMockCountsAvailability(usable = true, partA = a, partB = b)
    }

    fun evaluate(
        pattern: GuidedPlanPattern,
        partA: GuidedMockCounts,
        partB: GuidedMockCounts,
    ): GuidedMockScoringResult {
        val availability = availability(pattern)
        if (!availability.usable) {
            return GuidedMockScoringResult(
                mode = GuidedMockScoringMode.MANUAL,
                usableCounts = false,
                reason = availability.reason,
            )
        }
        val planA = availability.partA!!
        val planB = availability.partB!!
        val neg = abs(pattern.negativeMarking ?: 0.0)
        val errors = mutableListOf<GuidedScoringError>()

        validateCounts("partA", partA, planA.questions!!, errors)
        validateCounts("partB", partB, planB.questions!!, errors)
        if (errors.isNotEmpty()) {
            return GuidedMockScoringResult(
                mode = GuidedMockScoringMode.COUNTS,
                usableCounts = true,
                partA = null,
                partB = null,
                errors = errors,
            )
        }

        val computedA = computePart(
            role = GuidedMockPartRole.PART_A,
            part = planA,
            counts = partA,
            negativeMarking = neg,
        )
        val computedB = computePart(
            role = GuidedMockPartRole.PART_B,
            part = planB,
            counts = partB,
            negativeMarking = neg,
        )
        val rawTotal = computedA.rawMarks + computedB.rawMarks
        val roundedA = round2(computedA.rawMarks)
        val roundedB = round2(computedB.rawMarks)
        val roundedTotal = round2(roundedA + roundedB)
        val totalQuestions = planA.questions!! + planB.questions!!
        val partMarksSum = planA.marks!! + planB.marks!!
        val maxMarks = pattern.totalMarks?.takeIf { it > 0.0 } ?: round2(partMarksSum)
        val marksPerCorrect = if (maxMarks > 0.0 && totalQuestions > 0) {
            maxMarks / totalQuestions
        } else {
            1.0
        }
        val overallCorrect = partA.correct + partB.correct
        val overallIncorrect = partA.incorrect + partB.incorrect
        val overallUnattempted = computedA.unattempted + computedB.unattempted

        // Build the same row shapes the repository stores, then use the shared
        // MockEngine validation so a saved mock can never be rejected later.
        val mock = MockTestEntity(
            projectId = 0,
            name = "Guided Mock",
            date = "1970-01-01",
            totalQuestions = totalQuestions,
            correct = overallCorrect,
            incorrect = overallIncorrect,
            unattempted = overallUnattempted,
            maxMarks = maxMarks,
            marksPerCorrect = marksPerCorrect,
            negativeMarking = neg,
        )
        val sections = listOf(
            sectionFor(computedA),
            sectionFor(computedB),
        )
        val mockIssues = MockEngine.validate(mock, sections)
        if (mockIssues.isNotEmpty()) {
            mockIssues.forEach { message ->
                errors += GuidedScoringError(field = "mock", message = message)
            }
        }
        if (rawTotal > maxMarks + 0.01) {
            val message = "Net score ${formatNumber(rawTotal)} exceeds maximum marks ${formatNumber(maxMarks)}. Check the marking scheme."
            if (errors.none { it.message == message }) {
                errors += GuidedScoringError(field = "mock", message = message)
            }
        }

        return GuidedMockScoringResult(
            mode = GuidedMockScoringMode.COUNTS,
            usableCounts = true,
            partA = computedA.copy(marksObtained = roundedA),
            partB = computedB.copy(marksObtained = roundedB),
            partAMarks = roundedA,
            partBMarks = roundedB,
            totalMarks = roundedTotal,
            maxMarks = maxMarks,
            totalQuestions = totalQuestions,
            correct = overallCorrect,
            incorrect = overallIncorrect,
            unattempted = overallUnattempted,
            marksPerCorrect = marksPerCorrect,
            negativeMarking = neg,
            rawTotalMarks = rawTotal,
            errors = errors,
        )
    }

    fun evaluateCounts(
        pattern: GuidedPlanPattern,
        partACorrect: Int,
        partAIncorrect: Int,
        partBCorrect: Int,
        partBIncorrect: Int,
    ): GuidedMockScoringResult = evaluate(
        pattern,
        GuidedMockCounts(partACorrect, partAIncorrect),
        GuidedMockCounts(partBCorrect, partBIncorrect),
    )

    fun evaluateManual(
        pattern: GuidedPlanPattern,
        partAMarks: Double?,
        partBMarks: Double?,
    ): GuidedMockManualResult {
        val errors = mutableListOf<GuidedScoringError>()
        validateManualMarks("partAMarks", "Part A marks", partAMarks, errors)
        validateManualMarks("partBMarks", "Part B marks", partBMarks, errors)
        val pair = identifyParts(pattern.parts)
        val a = pair?.first
        val b = pair?.second
        val validA = partAMarks?.takeIf { it.isFinite() && it >= 0.0 && decimals(it) <= 2 }
        val validB = partBMarks?.takeIf { it.isFinite() && it >= 0.0 && decimals(it) <= 2 }
        val total = if (validA != null && validB != null) round2(validA + validB) else null
        val partAMax = a?.marks?.takeIf { it > 0.0 }
        val partBMax = b?.marks?.takeIf { it > 0.0 }
        val totalMax = when {
            pattern.totalMarks != null && pattern.totalMarks > 0.0 -> pattern.totalMarks
            partAMax != null && partBMax != null -> round2(partAMax + partBMax)
            else -> null
        }
        return GuidedMockManualResult(
            partAMarks = validA?.let(::round2),
            partBMarks = validB?.let(::round2),
            totalMarks = total,
            partAMaxMarks = partAMax,
            partBMaxMarks = partBMax,
            totalMaxMarks = totalMax,
            errors = errors,
        )
    }

    fun toMockEntity(
        result: GuidedMockScoringResult,
        projectId: Long,
        phaseId: Long?,
        importedKey: String,
        name: String,
        date: String,
        durationMinutes: Int,
        notes: String,
        createdAt: Long,
        existingId: Long = 0,
    ): MockTestEntity = MockTestEntity(
        id = existingId,
        projectId = projectId,
        phaseId = phaseId,
        importedKey = importedKey,
        name = name,
        date = date,
        testType = "Full mock",
        totalQuestions = result.totalQuestions,
        correct = result.correct,
        incorrect = result.incorrect,
        unattempted = result.unattempted,
        maxMarks = result.maxMarks ?: 0.0,
        marksPerCorrect = result.marksPerCorrect,
        negativeMarking = result.negativeMarking,
        durationMinutes = durationMinutes,
        notes = notes,
        createdAt = createdAt,
    )

    fun toSectionEntities(
        result: GuidedMockScoringResult,
        mockId: Long,
    ): List<MockSectionScoreEntity> = result.parts.mapIndexed { index, part ->
        sectionFor(part).copy(mockId = mockId, orderIndex = index)
    }

    fun identifyParts(parts: List<GuidedPlanPart>): Pair<GuidedPlanPart, GuidedPlanPart>? {
        if (parts.isEmpty()) return null
        val explicitA = parts.indexOfFirst { roleOf(it) == GuidedMockPartRole.PART_A }
        val explicitB = parts.indexOfFirst { roleOf(it) == GuidedMockPartRole.PART_B }
        val indexA: Int
        val indexB: Int
        when {
            explicitA >= 0 && explicitB >= 0 && explicitA != explicitB -> {
                indexA = explicitA
                indexB = explicitB
            }
            explicitA >= 0 -> {
                indexA = explicitA
                indexB = parts.indices.firstOrNull { it != indexA } ?: return null
            }
            explicitB >= 0 -> {
                indexB = explicitB
                indexA = parts.indices.firstOrNull { it != indexB } ?: return null
            }
            parts.size >= 2 -> {
                indexA = 0
                indexB = 1
            }
            else -> return null
        }
        return parts[indexA] to parts[indexB]
    }

    fun roleOf(part: GuidedPlanPart): GuidedMockPartRole? {
        val id = normalizePartToken(part.id)
        val name = normalizePartToken(part.name)
        return when {
            isPartA(id) || isPartA(name) -> GuidedMockPartRole.PART_A
            isPartB(id) || isPartB(name) -> GuidedMockPartRole.PART_B
            else -> null
        }
    }

    fun round2(value: Double): Double =
        if (!value.isFinite()) value
        else BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).toDouble()

    private fun computePart(
        role: GuidedMockPartRole,
        part: GuidedPlanPart,
        counts: GuidedMockCounts,
        negativeMarking: Double,
    ): GuidedMockPartComputation {
        val questions = part.questions!!
        val marks = part.marks!!
        val marksPerCorrect = marks / questions
        val unattempted = questions - counts.correct - counts.incorrect
        val raw = counts.correct * marksPerCorrect - counts.incorrect * negativeMarking
        val name = part.name.trim().ifBlank {
            if (role == GuidedMockPartRole.PART_A) "Part A" else "Part B"
        }
        return GuidedMockPartComputation(
            role = role,
            partId = part.id,
            name = name,
            questions = questions,
            marks = marks,
            marksPerCorrect = marksPerCorrect,
            negativeMarking = negativeMarking,
            correct = counts.correct,
            incorrect = counts.incorrect,
            unattempted = unattempted,
            rawMarks = raw,
            marksObtained = round2(raw),
            maxMarks = marks,
        )
    }

    private fun sectionFor(part: GuidedMockPartComputation): MockSectionScoreEntity =
        MockSectionScoreEntity(
            mockId = 0,
            sectionName = part.name,
            correct = part.correct,
            incorrect = part.incorrect,
            unattempted = part.unattempted,
            maxMarks = part.maxMarks,
            marksPerCorrect = part.marksPerCorrect,
            negativeMarking = part.negativeMarking,
            orderIndex = if (part.role == GuidedMockPartRole.PART_A) 0 else 1,
        )

    private fun validateCounts(
        prefix: String,
        counts: GuidedMockCounts,
        questions: Int,
        errors: MutableList<GuidedScoringError>,
    ) {
        val label = if (prefix == "partA") "Part A" else "Part B"
        if (counts.correct < 0) {
            errors += GuidedScoringError("$prefix.correct", "$label correct answers cannot be negative.")
        }
        if (counts.incorrect < 0) {
            errors += GuidedScoringError("$prefix.incorrect", "$label incorrect answers cannot be negative.")
        }
        if (counts.correct >= 0 && counts.incorrect >= 0 && counts.correct + counts.incorrect > questions) {
            errors += GuidedScoringError(
                "$prefix.total",
                "$label correct + incorrect (${counts.correct + counts.incorrect}) cannot exceed questions ($questions).",
            )
        }
    }

    private fun validateManualMarks(
        field: String,
        label: String,
        value: Double?,
        errors: MutableList<GuidedScoringError>,
    ) {
        when {
            value == null -> errors += GuidedScoringError(field, "$label are required.")
            !value.isFinite() -> errors += GuidedScoringError(field, "$label must be a valid number.")
            value < 0.0 -> errors += GuidedScoringError(field, "$label cannot be negative.")
            decimals(value) > 2 -> errors += GuidedScoringError(field, "$label can have at most 2 decimal places.")
        }
    }

    private fun decimals(value: Double): Int =
        runCatching { BigDecimal.valueOf(value).stripTrailingZeros().scale().coerceAtLeast(0) }
            .getOrDefault(0)

    private fun normalizePartToken(raw: String): String =
        raw.trim().lowercase()
            .replace('-', ' ')
            .replace('_', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun isPartA(token: String): Boolean =
        token == "a" || token == "part a" || token.startsWith("part a ")

    private fun isPartB(token: String): Boolean =
        token == "b" || token == "part b" || token.startsWith("part b ")

    private fun formatNumber(value: Double): String =
        if (abs(value - value.toInt()) < 0.005) value.toInt().toString()
        else String.format(java.util.Locale.US, "%.2f", value)
}
