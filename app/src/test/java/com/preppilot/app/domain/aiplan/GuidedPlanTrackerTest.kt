package com.preppilot.app.domain.aiplan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GuidedPlanTrackerTest {

    private val start = LocalDate.of(2026, 1, 5)
    private fun date(day: Int): String = start.plusDays((day - 1).toLong()).toString()

    private fun day(
        number: Int,
        technical: String = "Topic $number",
        partA: String = "Part A $number",
        technicalIds: List<String> = emptyList(),
        targetTechnical: Int? = 10,
        targetPartA: Int? = 10,
        kind: String = "study",
        mockNumber: Int? = null,
        phase: String? = "Phase 1",
    ) = GuidedPlanDay(
        day = number,
        date = date(number),
        phase = phase,
        technicalTopic = technical,
        technicalTopicIds = technicalIds,
        partATopic = partA,
        mcqTarget = GuidedPlanMcqTarget(targetTechnical, targetPartA),
        kind = kind,
        mockNumber = mockNumber,
    )

    private fun doc(
        days: List<GuidedPlanDay> = (1..5).map { day(it) },
        topics: List<GuidedPlanTopic> = emptyList(),
        revisionCycle: List<GuidedPlanRevisionItem> = emptyList(),
        checklist: List<String> = emptyList(),
        mocks: List<GuidedPlanMock> = emptyList(),
        pattern: GuidedPlanPattern = GuidedPlanPattern(),
        examDate: String? = null,
        examName: String = "Test exam",
    ) = GuidedPlanDocument(
        plan = GuidedPlanMeta(
            startDate = start.toString(),
            totalDays = days.size,
            examDate = examDate,
        ),
        exam = GuidedPlanExam(name = examName),
        pattern = pattern,
        topics = topics,
        revisionCycle = revisionCycle,
        days = days,
        mocks = mocks,
        checklist = checklist,
    )

    @Test
    fun positionBeforeOnAndAfterPlan() {
        val document = doc(days = (1..3).map { day(it) })
        val before = GuidedPlanTracker.evaluate(document, LocalDate.of(2026, 1, 4))
        assertEquals(GuidedTrackerPosition.BEFORE_PLAN, before.header.position)
        assertNull(before.header.currentDayNumber)
        assertNull(before.todayDay)
        assertEquals(1L, before.header.daysUntilStart)
        assertEquals(3, before.header.totalDays)
        assertEquals(LocalDate.of(2026, 1, 5), before.header.planStart)
        assertEquals(LocalDate.of(2026, 1, 7), before.header.planEnd)

        val on = GuidedPlanTracker.evaluate(document, LocalDate.of(2026, 1, 6))
        assertEquals(GuidedTrackerPosition.ON_PLAN, on.header.position)
        assertEquals(2, on.header.currentDayNumber)
        assertEquals(2, on.todayDay?.dayNumber)
        assertEquals("Phase 1", on.header.currentPhase)
        assertEquals("study", on.header.currentKind)

        val after = GuidedPlanTracker.evaluate(document, LocalDate.of(2026, 1, 8))
        assertEquals(GuidedTrackerPosition.AFTER_PLAN, after.header.position)
        assertNull(after.header.currentDayNumber)
        assertNull(after.todayDay)
    }

    @Test
    fun examDateComesOnlyFromPlanDocument() {
        val without = GuidedPlanTracker.evaluate(doc(), LocalDate.of(2026, 1, 5))
        assertNull(without.header.examDate)
        assertNull(without.header.daysUntilExam)

        val with = GuidedPlanTracker.evaluate(doc(examDate = "2026-02-01"), LocalDate.of(2026, 1, 30))
        assertEquals(LocalDate.of(2026, 2, 1), with.header.examDate)
        assertEquals(2L, with.header.daysUntilExam)
    }

    @Test
    fun checklistIsPaddedAndTruncatedToDocumentLength() {
        val document = doc(
            days = listOf(day(1), day(2)),
            checklist = listOf("Read", "Revise", "Practice"),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 5),
            progress = listOf(
                GuidedTrackerProgress(dayNumber = 1, checklistJson = "[true]"),
                GuidedTrackerProgress(dayNumber = 2, checklistJson = "[true,true,true,true]"),
            ),
        )
        val day1 = state.day(1)!!
        assertEquals(3, day1.checklist.size)
        assertTrue(day1.checklist[0].checked)
        assertFalse(day1.checklist[1].checked)
        assertFalse(day1.checklist[2].checked)
        assertEquals(listOf("Read", "Revise", "Practice"), day1.checklist.map { it.text })

        val day2 = state.day(2)!!
        assertEquals(3, day2.checklist.size)
        assertTrue(day2.checklist.all { it.checked })
    }

    @Test
    fun doneFlagsAndDatesAreReadFromProgress() {
        val document = doc(days = listOf(day(1), day(2), day(3)))
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 6),
            progress = listOf(
                GuidedTrackerProgress(
                    dayNumber = 1,
                    technicalDone = true,
                    technicalDoneOn = "2026-01-05",
                    partADone = true,
                    partADoneOn = "2026-01-06",
                ),
            ),
        )
        val day1 = state.day(1)!!
        assertTrue(day1.technicalDone)
        assertEquals(LocalDate.of(2026, 1, 5), day1.technicalDoneOn)
        assertTrue(day1.partADone)
        assertEquals(LocalDate.of(2026, 1, 6), day1.partADoneOn)
        assertEquals(1, state.header.completedDays)
        assertEquals(1, state.header.technicalDoneDays)
        assertEquals(1, state.header.partADoneDays)
        assertFalse(state.day(2)!!.technicalDone)
    }

    @Test
    fun sessionsAreCountedOnTheirDateByPartAndManualTopicsIgnored() {
        val document = doc(
            days = listOf(day(1, targetTechnical = 20, targetPartA = 10), day(2)),
            topics = listOf(
                GuidedPlanTopic(id = "t1", part = "B", name = "Technical topic", mcqTarget = 20),
                GuidedPlanTopic(id = "pa", part = "A", name = "Part A topic", mcqTarget = 10),
            ),
        )
        val catalog = listOf(
            GuidedTrackerTopic(1, "Technical topic", "gp:topic:t1", 10, "Technical", "gp:subject:tech"),
            GuidedTrackerTopic(2, "Part A topic", "gp:topic:pa", 11, "Part A", "gp:subject:part-a-daily"),
            GuidedTrackerTopic(3, "Manual topic", null, 12, "Other", null),
        )
        val sessions = listOf(
            GuidedTrackerSession(1, "2026-01-05", 1, 10, 30, 10, 8, 2),
            GuidedTrackerSession(2, "2026-01-05", 2, 11, 15, 5, 4, 1),
            GuidedTrackerSession(3, "2026-01-05", 3, 12, 60, 100, 100, 0),
            GuidedTrackerSession(4, "2026-01-06", 1, 10, 20, 7, 6, 1),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 5),
            sessions = sessions,
            topics = catalog,
        )
        val day1 = state.day(1)!!
        assertEquals(10, day1.technicalAttemptsToday)
        assertEquals(8, day1.technicalCorrectToday)
        assertEquals(30, day1.technicalMinutesToday)
        assertEquals(5, day1.partAAttemptsToday)
        assertEquals(4, day1.partACorrectToday)
        assertEquals(15, day1.partAMinutesToday)
        assertEquals(7, state.day(2)!!.technicalAttemptsToday)
        // Summary includes both dates.
        assertEquals(17, state.mcq.technicalAttempted)
        assertEquals(5, state.mcq.partAAttempted)
    }

    @Test
    fun revisionTasksFollowOffsetsAndGrouping() {
        val document = doc(
            days = listOf(day(1, technical = "Polity"), day(2, technical = "Economy")),
            revisionCycle = listOf(
                GuidedPlanRevisionItem(0, "Same day", "Recall"),
                GuidedPlanRevisionItem(1, "Day 1", "Recall"),
                GuidedPlanRevisionItem(3, "Day 3", "Test"),
                GuidedPlanRevisionItem(7, "Day 7", "Test"),
                GuidedPlanRevisionItem(15, "Day 15", "Test"),
                GuidedPlanRevisionItem(null, "Missing", "Ignore"),
                GuidedPlanRevisionItem(-2, "Negative", "Ignore"),
            ),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 8),
            progress = listOf(
                GuidedTrackerProgress(
                    dayNumber = 1,
                    technicalDone = true,
                    technicalDoneOn = "2026-01-05",
                ),
                GuidedTrackerProgress(
                    dayNumber = 2,
                    technicalDone = true,
                    technicalDoneOn = null,
                ),
            ),
        )
        val revision = state.revision
        assertEquals(1, revision.warnings.size)
        assertTrue(revision.warnings.single().contains("2"))
        assertEquals(5, revision.tasks.size)
        assertTrue(revision.tasks.all { it.sourceDay == 1 })
        assertEquals(2, revision.groups.overdue.size)
        // Due dates: Jan 5, 6 overdue; Jan 8 due today; Jan 12 upcoming; Jan 20 later.
        assertEquals(listOf(5, 6), revision.groups.overdue.map { it.dueDate.dayOfMonth })
        assertEquals(listOf(8), revision.groups.dueToday.map { it.dueDate.dayOfMonth })
        assertEquals(listOf(12), revision.groups.upcoming.map { it.dueDate.dayOfMonth })
        assertEquals(listOf(20), revision.groups.later.map { it.dueDate.dayOfMonth })
        assertTrue(revision.groups.overdue.all { it.overdue })
        assertFalse(revision.groups.dueToday.single().overdue)
        assertEquals("Polity", revision.tasks.first().topicText)
        assertEquals(LocalDate.of(2026, 1, 5), revision.tasks.first().completionDate)

        // Un-ticking technical removes every derived task.
        val unticked = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 8),
            progress = listOf(
                GuidedTrackerProgress(dayNumber = 1, technicalDone = false, technicalDoneOn = null),
            ),
        )
        assertTrue(unticked.revision.tasks.isEmpty())
        assertTrue(unticked.revision.groups.overdue.isEmpty())
    }

    @Test
    fun revisionCompletionsAndDuplicateOffsetsUseCycleIndex() {
        val document = doc(
            days = listOf(day(1, technical = "History")),
            revisionCycle = listOf(
                GuidedPlanRevisionItem(0, "Same day", "Recall"),
                GuidedPlanRevisionItem(1, "Day 1 first", "Recall"),
                GuidedPlanRevisionItem(1, "Day 1 second", "Recall"),
            ),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 6),
            progress = listOf(
                GuidedTrackerProgress(1, true, "2026-01-05"),
            ),
            revisionCompletions = listOf(
                GuidedTrackerRevisionCompletion(1, 0, "DONE", "2026-01-05"),
                GuidedTrackerRevisionCompletion(1, 2, "SKIPPED", "2026-01-06"),
            ),
        )
        val revision = state.revision
        assertEquals(3, revision.tasks.size)
        assertEquals(GuidedRevisionStatus.PENDING, revision.tasks.first { it.cycleIndex == 1 }.status)
        assertEquals(GuidedRevisionStatus.DONE, revision.tasks.first { it.cycleIndex == 0 }.status)
        assertEquals(GuidedRevisionStatus.SKIPPED, revision.tasks.first { it.cycleIndex == 2 }.status)
        assertEquals(0, revision.groups.overdue.size) // cycle 0 is done, so not overdue
        assertEquals(1, revision.groups.dueToday.size) // cycle 1 due Jan 6
        assertEquals(2, revision.groups.completed.size)
        assertEquals(GuidedRevisionStatus.DONE, revision.groups.completed.first { it.cycleIndex == 0 }.status)
    }

    @Test
    fun mcqClassificationAndTopicTotals() {
        val pattern = GuidedPlanPattern(
            parts = listOf(
                GuidedPlanPart(id = "ga", name = "General Aptitude", questions = 30, marks = 90.0),
                GuidedPlanPart(id = "tech", name = "Technical", questions = 60, marks = 120.0),
            ),
        )
        val document = doc(
            days = listOf(
                day(1, targetTechnical = 10, targetPartA = 20),
                day(2, targetTechnical = 10, targetPartA = 30),
            ),
            pattern = pattern,
            topics = listOf(
                GuidedPlanTopic(id = "t1", part = "A", name = "Part A topic", mcqTarget = 100),
                GuidedPlanTopic(id = "t2", part = "B", name = "Technical topic", mcqTarget = 50),
                GuidedPlanTopic(id = "t3", part = "ga", name = "General topic", mcqTarget = null),
                GuidedPlanTopic(id = "t4", part = "tech", name = "Second technical", mcqTarget = null),
            ),
        )
        val catalog = listOf(
            GuidedTrackerTopic(1, "Part A topic", "gp:topic:t1", 10, "Part A daily", "gp:subject:part-a-daily"),
            GuidedTrackerTopic(2, "Technical topic", "gp:topic:t2", 11, "Technical", "gp:subject:tech"),
            GuidedTrackerTopic(3, "General topic", "gp:topic:t3", 10, "Part A daily", "gp:subject:part-a-daily"),
            GuidedTrackerTopic(4, "Second technical", "gp:topic:t4", 11, "Technical", "gp:subject:tech"),
            GuidedTrackerTopic(5, "Reasoning lazy", "gp:parta:reasoning", 12, "Part A – Daily Practice", "gp:subject:part-a-daily", createdAt = 10),
            GuidedTrackerTopic(6, "New technical lazy", "gp:day:new-topic", 13, "Other technical topics", "gp:subject:other-technical", createdAt = 20),
            GuidedTrackerTopic(7, "Manual topic", null, 14, "Own subject", null),
        )
        val sessions = listOf(
            GuidedTrackerSession(1, "2026-01-05", 2, 11, 40, 60, 45, 15),
            GuidedTrackerSession(2, "2026-01-05", 6, 13, 10, 5, 5, 0),
            GuidedTrackerSession(3, "2026-01-05", 1, 10, 80, 120, 90, 20),
            GuidedTrackerSession(4, "2026-01-05", 5, 12, 15, 10, 7, 3),
            GuidedTrackerSession(5, "2026-01-05", 7, 14, 60, 100, 100, 0),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 5),
            sessions = sessions,
            topics = catalog,
        )
        val mcq = state.mcq
        assertEquals(6, mcq.topics.size)
        val partATopic = mcq.topics.first { it.topicId == 1L }
        assertEquals(GuidedMcqPart.PART_A, partATopic.part)
        assertEquals(120, partATopic.attempted)
        assertEquals(100.0, partATopic.targetPercent!!, 0.0001)
        assertEquals(90.0 / 110.0, partATopic.accuracy!!, 0.0001)

        val technicalTopic = mcq.topics.first { it.topicId == 2L }
        assertEquals(GuidedMcqPart.TECHNICAL, technicalTopic.part)
        assertEquals(60, technicalTopic.attempted)
        assertEquals(0.75, technicalTopic.accuracy!!, 0.0001)
        assertEquals(100.0, technicalTopic.targetPercent!!, 0.0001)

        val patternPartA = mcq.topics.first { it.topicId == 3L }
        assertEquals(GuidedMcqPart.PART_A, patternPartA.part)
        assertNull(patternPartA.target)
        assertNull(patternPartA.targetPercent)
        assertEquals(0, patternPartA.attempted)

        val lazyPartA = mcq.topics.first { it.topicId == 5L }
        assertEquals(GuidedMcqPart.PART_A, lazyPartA.part)
        assertNull(lazyPartA.target)
        assertEquals(10, lazyPartA.attempted)
        assertEquals(0.7, lazyPartA.accuracy!!, 0.0001)
        assertEquals(70.0, lazyPartA.accuracyPercent!!, 0.0001)

        val lazyTechnical = mcq.topics.first { it.topicId == 6L }
        assertEquals(GuidedMcqPart.TECHNICAL, lazyTechnical.part)
        assertNull(lazyTechnical.target)
        assertEquals(5, lazyTechnical.attempted)
        assertEquals(1.0, lazyTechnical.accuracy!!, 0.0001)

        // Manual topic excluded completely.
        assertTrue(mcq.topics.none { it.topicId == 7L })

        assertEquals(65, mcq.technicalAttempted)
        assertEquals(50, mcq.technicalTarget)
        assertEquals(50, mcq.technicalCorrect)
        assertEquals(15, mcq.technicalIncorrect)
        assertEquals(50.0 / 65.0, mcq.technicalAccuracy!!, 0.0001)
        assertEquals(100.0, mcq.technicalTargetPercent!!, 0.0001)
        assertEquals(130, mcq.partAAttempted)
        assertEquals(50, mcq.partATarget)
        assertEquals(97, mcq.partACorrect)
        assertEquals(23, mcq.partAIncorrect)
        assertEquals(97.0 / 120.0, mcq.partAAccuracy!!, 0.0001)
        assertEquals(100.0, mcq.partATargetPercent!!, 0.0001)
    }

    @Test
    fun missingTargetsNeverInventedAndAccuracyHandlesZeroIncorrect() {
        val document = doc(
            days = listOf(day(1, targetTechnical = null, targetPartA = null)),
            topics = listOf(
                GuidedPlanTopic(id = "t1", part = "B", name = "Technical", mcqTarget = null),
            ),
        )
        val catalog = listOf(
            GuidedTrackerTopic(1, "Technical", "gp:topic:t1", 10, "Technical", "gp:subject:tech"),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 5),
            sessions = listOf(GuidedTrackerSession(1, "2026-01-05", 1, 10, 10, 10, 10, 0)),
            topics = catalog,
        )
        assertNull(state.mcq.technicalTarget)
        assertNull(state.mcq.partATarget)
        assertNull(state.mcq.technicalTargetPercent)
        assertNull(state.mcq.partATargetPercent)
        assertEquals(1.0, state.mcq.technicalAccuracy!!, 0.0001)
        assertEquals(100.0, state.mcq.technicalAccuracyPercent!!, 0.0001)
        assertEquals(10, state.mcq.topics.single().attempted)
        assertNull(state.mcq.topics.single().targetPercent)
    }

    @Test
    fun mockStatusesAveragesThresholdsAndExtras() {
        val pattern = GuidedPlanPattern(
            totalQuestions = 90,
            totalMarks = 210.0,
            negativeMarking = 0.25,
            parts = listOf(
                GuidedPlanPart(
                    id = "a",
                    name = "General Studies",
                    questions = 30,
                    marks = 90.0,
                    qualifyingPercent = 40.0,
                    targetMinMarks = 50.0,
                    targetMaxMarks = 60.0,
                ),
                GuidedPlanPart(
                    id = "b",
                    name = "Technical",
                    questions = 60,
                    marks = 120.0,
                    qualifyingMarks = 50.0,
                    targetMinMarks = 60.0,
                ),
            ),
        )
        val days = (1..5).map { number ->
            day(number, kind = "mock", mockNumber = number)
        }
        val document = doc(
            days = days,
            pattern = pattern,
            mocks = (1..5).map { number ->
                GuidedPlanMock(
                    number = number,
                    day = number,
                    date = if (number == 4) date(2) else date(number),
                    purpose = "Mock purpose $number",
                )
            },
        )
        val results = listOf(
            GuidedTrackerMockResult(
                mockNumber = 1,
                scores = listOf(
                    GuidedTrackerMockScore("a", "General Studies", 55.0, 90.0, 20, 3, 7),
                    GuidedTrackerMockScore("b", "Technical", 65.0, 120.0, 36, 7, 17),
                ),
                partAMarks = 55.0,
                partBMarks = 65.0,
                totalMarks = 120.0,
                takenOn = "2026-01-05",
                notes = "good",
                linkedMockId = 100L,
            ),
            GuidedTrackerMockResult(
                mockNumber = 2,
                partAMarks = 30.0,
                partBMarks = 40.0,
                totalMarks = 70.0,
                takenOn = "2026-01-06",
            ),
            GuidedTrackerMockResult(
                mockNumber = 9,
                partAMarks = 50.0,
                partBMarks = 55.0,
                totalMarks = 105.0,
                takenOn = "2026-01-07",
                notes = "outside",
            ),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 7),
            mockResults = results,
        )
        val mocks = state.mocks
        assertEquals(6, mocks.items.size)
        val mock1 = mocks.items.first { it.number == 1 }
        assertEquals(GuidedMockStatus.RECORDED, mock1.status)
        assertEquals(GuidedThresholdStatus.PASS, mock1.qualifyingStatus)
        assertEquals(GuidedThresholdStatus.PASS, mock1.targetStatus)
        assertTrue(mock1.result!!.hasCounts)
        assertEquals(55.0, mock1.result!!.partAMarks!!, 0.0001)
        assertEquals(120.0, mock1.result!!.totalMarks!!, 0.0001)
        // Qualifying for Part A uses percent of marks: 40% of 90 = 36.
        assertEquals(36.0, mock1.partAssessments.first { it.role == GuidedMockPartRole.PART_A }.qualifyingMarks!!, 0.0001)
        assertEquals(50.0, mock1.partAssessments.first { it.role == GuidedMockPartRole.PART_B }.qualifyingMarks!!, 0.0001)

        val mock2 = mocks.items.first { it.number == 2 }
        assertEquals(GuidedMockStatus.RECORDED, mock2.status)
        assertEquals(GuidedThresholdStatus.FAIL, mock2.qualifyingStatus)
        assertEquals(GuidedThresholdStatus.FAIL, mock2.targetStatus)

        val mock3 = mocks.items.first { it.number == 3 }
        assertEquals(GuidedMockStatus.TODAY, mock3.status)
        assertEquals(GuidedThresholdStatus.UNKNOWN, mock3.qualifyingStatus)
        assertEquals(GuidedThresholdStatus.UNKNOWN, mock3.targetStatus)
        assertNull(mock3.result)

        val mock4 = mocks.items.first { it.number == 4 }
        assertEquals(GuidedMockStatus.DUE, mock4.status)
        assertEquals(GuidedThresholdStatus.UNKNOWN, mock4.qualifyingStatus)
        assertEquals(GuidedMockStatus.UPCOMING, mocks.items.first { it.number == 5 }.status)

        val extra = mocks.items.first { it.number == 9 }
        assertTrue(extra.isExtra)
        assertEquals(GuidedMockStatus.RECORDED, extra.status)
        assertEquals("Recorded outside plan", extra.purpose)
        assertNull(extra.plannedDay)

        assertEquals(3, mocks.recordedCount)
        assertEquals((55.0 + 30.0 + 50.0) / 3.0, mocks.averagePartA!!, 0.0001)
        assertEquals((65.0 + 40.0 + 55.0) / 3.0, mocks.averagePartB!!, 0.0001)
        assertEquals((120.0 + 70.0 + 105.0) / 3.0, mocks.averageTotal!!, 0.0001)
        assertEquals(120.0, mocks.bestTotal!!, 0.0001)
    }

    @Test
    fun mockWithoutThresholdsIsUnknownAndNoAveragesWhenUnrecorded() {
        val document = doc(
            days = listOf(day(1, kind = "mock", mockNumber = 1)),
            pattern = GuidedPlanPattern(
                parts = listOf(
                    GuidedPlanPart(id = "a", name = "Part A", questions = 10, marks = 20.0),
                    GuidedPlanPart(id = "b", name = "Part B", questions = 10, marks = 20.0),
                ),
            ),
            mocks = listOf(GuidedPlanMock(number = 1, day = 1, date = date(1), purpose = "Mock")),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 1),
            mockResults = listOf(
                GuidedTrackerMockResult(
                    mockNumber = 1,
                    partAMarks = 10.0,
                    partBMarks = 12.0,
                    totalMarks = 22.0,
                    takenOn = "2026-01-01",
                ),
            ),
        )
        val item = state.mocks.items.single()
        assertEquals(GuidedMockStatus.RECORDED, item.status)
        assertEquals(GuidedThresholdStatus.UNKNOWN, item.qualifyingStatus)
        assertEquals(GuidedThresholdStatus.UNKNOWN, item.targetStatus)
        assertTrue(item.partAssessments.all { it.qualifyingStatus == GuidedThresholdStatus.UNKNOWN })
        assertEquals(10.0, state.mocks.averagePartA!!, 0.0001)
        assertEquals(22.0, state.mocks.bestTotal!!, 0.0001)

        val unrecorded = GuidedPlanTracker.evaluate(document, LocalDate.of(2026, 1, 1))
        assertNull(unrecorded.mocks.averagePartA)
        assertNull(unrecorded.mocks.averagePartB)
        assertNull(unrecorded.mocks.averageTotal)
        assertNull(unrecorded.mocks.bestTotal)
        assertEquals(0, unrecorded.mocks.recordedCount)
    }

    @Test
    fun resolvedTopicsMatchPlanIdsOrNames() {
        val document = doc(
            days = listOf(
                day(1, technical = "Indian Polity", partA = "Quant basics", technicalIds = listOf("t1")),
                day(2, technical = "Unmapped topic", partA = "Unmapped Part A"),
            ),
            topics = listOf(
                GuidedPlanTopic(id = "t1", part = "B", name = "Indian Polity"),
                GuidedPlanTopic(id = "pa", part = "A", name = "Quant basics"),
            ),
        )
        val catalog = listOf(
            GuidedTrackerTopic(1, "Polity in syllabus", "gp:topic:t1", 10, "Technical", "gp:subject:tech"),
            GuidedTrackerTopic(2, "Quant basics", "gp:topic:pa", 11, "Part A", "gp:subject:part-a-daily"),
        )
        val state = GuidedPlanTracker.evaluate(
            document = document,
            today = LocalDate.of(2026, 1, 5),
            topics = catalog,
        )
        assertEquals(1L, state.day(1)!!.resolvedTechnicalTopic?.id)
        assertEquals(2L, state.day(1)!!.resolvedPartATopic?.id)
        assertNull(state.day(2)!!.resolvedTechnicalTopic)
        assertNull(state.day(2)!!.resolvedPartATopic)
        assertNotNull(state.day(1)!!.checklist)
    }
}
