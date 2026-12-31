package com.preppilot.app.domain.aiplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidedPlanValidatorTest {

    private fun validDocument() = GuidedPlanDocument(
        plan = GuidedPlanMeta(startDate = "2026-01-01", totalDays = 2),
        exam = GuidedPlanExam(name = "Technical Assistant", conductingBody = "GSSSB"),
        pattern = GuidedPlanPattern(
            totalQuestions = 100,
            totalMarks = 100.0,
            durationMinutes = 120,
            negativeMarking = 0.25,
            parts = listOf(
                GuidedPlanPart(id = "part-a", name = "Part A", questions = 50, marks = 50.0),
            ),
        ),
        topics = listOf(
            GuidedPlanTopic(id = "t1", part = "B", section = "Maths", name = "Percentage"),
        ),
        days = listOf(
            GuidedPlanDay(
                day = 1,
                date = "2026-01-01",
                technicalTopic = "Percentage",
                partATopic = "Grammar",
                mcqTarget = GuidedPlanMcqTarget(35, 15),
                technicalTopicIds = listOf("t1"),
            ),
            GuidedPlanDay(
                day = 2,
                date = "2026-01-02",
                technicalTopic = "Ratio",
                partATopic = "GK",
                kind = "mock",
                mockNumber = 1,
            ),
        ),
        mocks = listOf(
            GuidedPlanMock(
                number = 1,
                day = 2,
                date = "2026-01-02",
                purpose = "Full mock",
                partAMarks = 20.0,
                partBMarks = 40.0,
            ),
        ),
    )

    @Test
    fun validDocumentHasNoErrors() {
        val result = GuidedPlanValidator.validate(validDocument())
        assertTrue(result.errors.isEmpty())
        assertTrue(result.isValid)
    }

    @Test
    fun wrongSchemaVersionIsBlocking() {
        val result = GuidedPlanValidator.validate(validDocument().copy(schemaVersion = 2))
        assertTrue(result.errors.any { it.contains("schema version") })
    }

    @Test
    fun totalDaysMismatchIsBlocking() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(plan = doc.plan.copy(totalDays = 5)),
        )
        assertTrue(result.errors.any { it.contains("totalDays") })
    }

    @Test
    fun nonContiguousDaysAreBlocking() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(days = doc.days.mapIndexed { index, day ->
                if (index == 1) day.copy(day = 3, mockNumber = null, kind = "study") else day
            }, mocks = emptyList()),
        )
        assertTrue(result.errors.any { it.contains("consecutive starting at 1") })
    }

    @Test
    fun missingTechnicalTopicIsBlocking() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(days = doc.days.mapIndexed { index, day ->
                if (index == 0) day.copy(technicalTopic = " ") else day
            }),
        )
        assertTrue(result.errors.any { it.contains("missing a technical topic") })
    }

    @Test
    fun unknownKindAndMockReferenceAreBlocking() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(
                mocks = emptyList(),
                days = doc.days.mapIndexed { index, day ->
                    if (index == 0) day.copy(kind = "holiday", mockNumber = 1) else day.copy(kind = "study", mockNumber = null)
                },
            ),
        )
        assertTrue(result.errors.any { it.contains("unknown kind") })
        assertTrue(result.errors.any { it.contains("not in mocks") })
    }

    @Test
    fun duplicateTopicIdsAreBlocking() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(topics = doc.topics + doc.topics.first().copy(name = "Other")),
        )
        assertTrue(result.errors.any { it.contains("Duplicate topic id") })
    }

    @Test
    fun missingDatesAndNegativeMarkingAreWarningsNotErrors() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(
                plan = doc.plan.copy(startDate = "", totalDays = 2),
                pattern = doc.pattern.copy(negativeMarking = -0.25),
                days = doc.days.map { it.copy(date = null) },
                mocks = doc.mocks.map { it.copy(date = null) },
            ),
        )
        assertTrue(result.errors.isEmpty())
        assertTrue(result.warnings.any { it.contains("no date") })
        assertTrue(result.warnings.any { it.contains("negativeMarking") })
    }

    @Test
    fun invalidDateIsBlocking() {
        val doc = validDocument()
        val result = GuidedPlanValidator.validate(
            doc.copy(plan = doc.plan.copy(startDate = "01-01-2026")),
        )
        assertTrue(result.errors.any { it.contains("not an ISO date") })
    }

    @Test
    fun codecIsCanonicalAndFingerprintIsStable() {
        val doc = validDocument()
        val encoded = GuidedPlanDocumentCodec.encode(doc)
        val decoded = GuidedPlanDocumentCodec.decode(encoded)!!
        assertEquals(doc, decoded)
        assertEquals(encoded, GuidedPlanDocumentCodec.encode(decoded))
        assertEquals(
            GuidedPlanDocumentCodec.fingerprint(doc),
            GuidedPlanDocumentCodec.fingerprint(decoded),
        )
        assertTrue(encoded.startsWith("{\"schemaVersion\":1,\"plan\":"))
        assertNull(GuidedPlanDocumentCodec.decode("not json"))
        assertNull(GuidedPlanDocumentCodec.decode(null))
    }

    @Test
    fun fingerprintChangesWhenDocumentChanges() {
        val doc = validDocument()
        val changed = doc.copy(exam = doc.exam.copy(name = "Different"))
        assertNotEquals(
            GuidedPlanDocumentCodec.fingerprint(doc),
            GuidedPlanDocumentCodec.fingerprint(changed),
        )
        val fingerprint = GuidedPlanDocumentCodec.fingerprint(doc)
        assertEquals(64, fingerprint.length)
        assertTrue(fingerprint.matches(Regex("[0-9a-f]{64}")))
    }
}
