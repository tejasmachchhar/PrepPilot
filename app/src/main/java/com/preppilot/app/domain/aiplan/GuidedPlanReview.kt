package com.preppilot.app.domain.aiplan

import com.preppilot.app.domain.Dates
import java.time.LocalDate

/**
 * Reviewed guided plan ready to be committed.
 *
 * The ViewModel builds this from the persisted draft and the current review
 * edits; the repository only trusts the validated [document] and the intake
 * context.
 */
data class GuidedPlanReview(
    val intake: GuidedPlanIntake,
    val document: GuidedPlanDocument,
    val sourceFormat: GuidedPlanReplyFormat? = null,
    val warnings: List<String> = emptyList(),
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
    val rawReply: String = "",
)

/** Result of an idempotent guided-plan commit. */
data class GuidedPlanImportResult(
    val projectId: Long,
    val guidedPlanId: Long,
    val fingerprint: String,
    /** False when the same fingerprint was already imported earlier. */
    val created: Boolean,
)

/** Narrow seam so the ViewModel can be unit-tested without Room. */
interface GuidedPlanImporter {
    suspend fun importGuidedPlan(review: GuidedPlanReview): GuidedPlanImportResult
}

/**
 * Fills only clearly missing defaults from the intake so the review screen and
 * repository have usable dates and labels. Invalid user/AI values are left
 * untouched for [GuidedPlanValidator] to report.
 */
object GuidedPlanNormalizer {

    fun normalize(
        document: GuidedPlanDocument,
        intake: GuidedPlanIntake,
        today: LocalDate = Dates.today(),
    ): GuidedPlanDocument {
        val rawStart = document.plan.startDate.trim()
        val planStart = if (rawStart.isEmpty()) {
            Dates.format(intake.resolvedStartDate(today))
        } else {
            rawStart
        }
        val start = Dates.parse(planStart)

        val rawExamDate = document.plan.examDate?.trim().orEmpty()
        val examDate = if (rawExamDate.isEmpty()) {
            if (intake.examDateKnown) intake.examDate?.let(Dates::format) else null
        } else {
            rawExamDate
        }

        val examName = document.exam.name.trim().ifBlank { intake.examName.trim() }
        val examPost = document.exam.post?.trim()?.takeIf { it.isNotEmpty() }
            ?: intake.examName.trim().takeIf { it.isNotEmpty() }
        val authority = document.exam.conductingBody?.trim()?.takeIf { it.isNotEmpty() }
            ?: intake.conductingBody.trim().takeIf { it.isNotEmpty() }

        val totalDays = document.plan.totalDays.takeIf { it > 0 } ?: document.days.size

        val days = document.days.map { day ->
            val rawDate = day.date?.trim().orEmpty()
            val filledDate = if (rawDate.isEmpty() && start != null && day.day > 0) {
                Dates.format(start.plusDays((day.day - 1).toLong()))
            } else {
                rawDate.takeIf { it.isNotEmpty() }
            }
            day.copy(date = filledDate)
        }

        val mocks = document.mocks.map { mock ->
            val rawDate = mock.date?.trim().orEmpty()
            val filledDate = if (rawDate.isEmpty() && start != null && mock.day != null && mock.day > 0) {
                Dates.format(start.plusDays((mock.day - 1).toLong()))
            } else {
                rawDate.takeIf { it.isNotEmpty() }
            }
            mock.copy(date = filledDate)
        }

        return document.copy(
            plan = document.plan.copy(
                startDate = planStart,
                totalDays = totalDays,
                examDate = examDate,
            ),
            exam = document.exam.copy(
                name = examName,
                post = examPost,
                conductingBody = authority,
            ),
            days = days,
            mocks = mocks,
        )
    }
}
