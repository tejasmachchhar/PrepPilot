package com.preppilot.app.domain

import com.preppilot.app.data.db.GuidedPlanEntity
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrityGuidedPlanTest {

    private val today = java.time.LocalDate.of(2026, 1, 2)

    private fun document() = GuidedPlanDocument(
        plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 1),
        exam = GuidedPlanExam(name = "Exam"),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = "2026-01-01",
                technicalTopic = "Maths",
                partATopic = "English",
            ),
        ),
    )

    private fun snapshot(plan: GuidedPlanEntity?) = ProjectSnapshot(
        project = TestFixtures.project(),
        subjects = listOf(TestFixtures.subject()),
        topics = listOf(TestFixtures.topic()),
        settings = TestFixtures.settings(),
        guidedPlan = plan,
    )

    @Test
    fun validGuidedPlanProducesNoGuidedIssues() {
        val doc = document()
        val entity = GuidedPlanEntity(
            id = 1,
            projectId = TestFixtures.PROJECT_ID,
            fingerprint = GuidedPlanDocumentCodec.fingerprint(doc),
            documentJson = GuidedPlanDocumentCodec.encode(doc),
        )
        val issues = IntegrityChecker.check(snapshot(entity), today)
        assertFalse(issues.any { it.category == "Guided plan" })
    }

    @Test
    fun corruptDocumentIsReportedAsError() {
        val entity = GuidedPlanEntity(
            id = 1,
            projectId = TestFixtures.PROJECT_ID,
            fingerprint = "abc",
            documentJson = "not json",
        )
        val issues = IntegrityChecker.check(snapshot(entity), today)
        assertTrue(
            issues.any { it.category == "Guided plan" && it.severity == IssueSeverity.ERROR },
        )
    }

    @Test
    fun fingerprintMismatchIsReportedAsWarning() {
        val doc = document()
        val entity = GuidedPlanEntity(
            id = 1,
            projectId = TestFixtures.PROJECT_ID,
            fingerprint = "wrong",
            documentJson = GuidedPlanDocumentCodec.encode(doc),
        )
        val issues = IntegrityChecker.check(snapshot(entity), today)
        assertTrue(
            issues.any {
                it.category == "Guided plan" &&
                    it.title == "Guided plan fingerprint mismatch" &&
                    it.severity == IssueSeverity.WARNING
            },
        )
    }

    @Test
    fun validationErrorsAreReported() {
        val doc = document().copy(
            days = listOf(
                GuidedPlanDay(day = 1, technicalTopic = "", partATopic = ""),
            ),
        )
        val entity = GuidedPlanEntity(
            id = 1,
            projectId = TestFixtures.PROJECT_ID,
            fingerprint = GuidedPlanDocumentCodec.fingerprint(doc),
            documentJson = GuidedPlanDocumentCodec.encode(doc),
        )
        val issues = IntegrityChecker.check(snapshot(entity), today)
        assertTrue(issues.any { it.category == "Guided plan" && it.severity == IssueSeverity.ERROR })
    }
}
