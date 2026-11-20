package com.preppilot.app.domain

import com.preppilot.app.data.db.ActivityTypeEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProgressEngineTest {

    private val learningType = ActivityTypeEntity(id = 1, name = "Learning", category = "LEARNING", isBuiltIn = true)
    private val practiceType = ActivityTypeEntity(id = 2, name = "Practice", category = "PRACTICE", isBuiltIn = true)
    private val revisionType = ActivityTypeEntity(id = 3, name = "Revision", category = "REVISION", isBuiltIn = true)

    private fun session(
        id: Long,
        date: LocalDate,
        minutes: Int,
        activityTypeId: Long = 1,
        status: String = SessionStatus.COMPLETED.name,
        attempted: Int = 0,
        correct: Int = 0,
    ) = StudySessionEntity(
        id = id,
        projectId = TestFixtures.PROJECT_ID,
        subjectId = 10,
        topicId = 100,
        activityTypeId = activityTypeId,
        date = Dates.format(date),
        actualMinutes = minutes,
        status = status,
        questionsAttempted = attempted,
        questionsCorrect = correct,
        questionsIncorrect = attempted - correct,
        clientId = "session-$id",
    )

    private fun snapshot(
        sessions: List<StudySessionEntity> = emptyList(),
        blocks: List<DailyPlanBlockEntity> = emptyList(),
        templates: List<MasteryTemplateEntity> = emptyList(),
        steps: List<MasteryStepEntity> = emptyList(),
        masteryProgress: List<TopicMasteryProgressEntity> = emptyList(),
    ) = ProjectSnapshot(
        project = TestFixtures.project(end = LocalDate.of(2026, 12, 31)),
        subjects = listOf(TestFixtures.subject()),
        topics = listOf(TestFixtures.topic(estimatedHours = 10.0)),
        sessions = sessions,
        blocks = blocks,
        activityTypes = listOf(learningType, practiceType, revisionType),
        templates = templates,
        masterySteps = steps,
        masteryProgress = masteryProgress,
        settings = TestFixtures.settings().copy(inactivityDays = 10),
    )

    @Test
    fun separatesLearningPracticeAndRevisionAndComputesStatus() {
        val snap = snapshot(
            sessions = listOf(
                session(1, TestFixtures.TODAY.minusDays(2), 240, activityTypeId = 1, attempted = 20, correct = 15),
                session(2, TestFixtures.TODAY.minusDays(1), 120, activityTypeId = 2, attempted = 10, correct = 8),
                session(3, TestFixtures.TODAY.minusDays(1), 60, activityTypeId = 3),
                session(4, TestFixtures.TODAY, 999, status = SessionStatus.SKIPPED.name),
            ),
            blocks = listOf(
                DailyPlanBlockEntity(
                    id = 1,
                    projectId = TestFixtures.PROJECT_ID,
                    date = Dates.format(TestFixtures.TODAY.minusDays(1)),
                    topicId = 100,
                    plannedMinutes = 600,
                    status = BlockStatus.PENDING.name,
                ),
            ),
        )

        val progress = ProgressEngine.topicProgress(snap.activeTopics.first(), snap, TestFixtures.TODAY)

        assertEquals(7.0, progress.actualHours, 0.001)
        assertEquals(4.0, progress.actualLearningHours, 0.001)
        assertEquals(2.0, progress.actualPracticeHours, 0.001)
        assertEquals(1.0, progress.actualRevisionHours, 0.001)
        assertEquals(70.0, progress.completionPct, 0.001)
        assertEquals(3, progress.sessionsCount)
        assertEquals(30, progress.questionsAttempted)
        assertEquals(23, progress.questionsCorrect)
        assertEquals(76.666, progress.accuracyPct!!, 0.01)
        assertEquals(ScheduleStatus.BEHIND, progress.status)
        assertEquals(10.0, progress.expectedHoursToDate, 0.001)
        assertFalse(progress.mastery.isMastered)
    }

    @Test
    fun masteredTopicTakesPrecedenceOverSchedule() {
        val template = MasteryTemplateEntity(id = 50, name = "Three-pass", isDefault = true)
        val steps = listOf(
            MasteryStepEntity(id = 501, templateId = 50, name = "Learn", orderIndex = 1),
            MasteryStepEntity(id = 502, templateId = 50, name = "Retest", orderIndex = 2),
        )
        val snap = snapshot(
            templates = listOf(template),
            steps = steps,
            masteryProgress = steps.mapIndexed { index, step ->
                TopicMasteryProgressEntity(
                    id = (index + 1).toLong(),
                    topicId = 100,
                    stepId = step.id,
                    status = MasteryStatus.DONE.name,
                )
            },
        )

        val progress = ProgressEngine.topicProgress(snap.activeTopics.first(), snap, TestFixtures.TODAY)

        assertTrue(progress.mastery.isMastered)
        assertEquals(2, progress.mastery.completedRequired)
        assertEquals(2, progress.mastery.requiredCount)
        assertEquals("Three-pass", progress.mastery.templateName)
        assertEquals(ScheduleStatus.DONE, progress.status)
    }

    @Test
    fun absoluteHourToleranceDrivesBehindAndAhead() {
        val snap = snapshot(
            sessions = listOf(session(1, TestFixtures.TODAY.minusDays(1), 239, activityTypeId = 1)),
            blocks = listOf(
                DailyPlanBlockEntity(
                    id = 1,
                    projectId = TestFixtures.PROJECT_ID,
                    date = Dates.format(TestFixtures.TODAY.minusDays(1)),
                    topicId = 100,
                    plannedMinutes = 300,
                    status = BlockStatus.PENDING.name,
                ),
            ),
        )

        val behind = ProgressEngine.topicProgress(snap.activeTopics.first(), snap, TestFixtures.TODAY)
        assertEquals(ScheduleStatus.BEHIND, behind.status)

        val aheadSnap = snapshot(
            sessions = listOf(session(1, TestFixtures.TODAY.minusDays(1), 361, activityTypeId = 1)),
            blocks = listOf(
                DailyPlanBlockEntity(
                    id = 1,
                    projectId = TestFixtures.PROJECT_ID,
                    date = Dates.format(TestFixtures.TODAY.minusDays(1)),
                    topicId = 100,
                    plannedMinutes = 300,
                    status = BlockStatus.PENDING.name,
                ),
            ),
        )
        val ahead = ProgressEngine.topicProgress(aheadSnap.activeTopics.first(), aheadSnap, TestFixtures.TODAY)
        assertEquals(ScheduleStatus.AHEAD, ahead.status)
    }

    @Test
    fun notStartedTopicIsNotYetDueRatherThanBehind() {
        val progress = ProgressEngine.topicProgress(
            snapshot().activeTopics.first(),
            snapshot(),
            TestFixtures.TODAY,
        )

        assertEquals(0.0, progress.actualHours, 0.001)
        assertEquals(ScheduleStatus.NOT_YET_DUE, progress.status)
        assertNull(progress.accuracyPct)
        assertNull(progress.lastStudiedDate)
    }

    @Test
    fun inactivityWarningIsRaisedAfterThreshold() {
        val snap = snapshot(
            sessions = listOf(session(1, LocalDate.of(2026, 1, 1), 60)),
        )

        val progress = ProgressEngine.topicProgress(
            snap.activeTopics.first(),
            snap,
            LocalDate.of(2026, 1, 20),
        )

        assertTrue(progress.inactivityWarning)
        assertEquals(19L, progress.daysSinceLastStudy)
    }

    @Test
    fun subjectAndOverviewAggregateTopicTotals() {
        val snap = snapshot(
            sessions = listOf(
                session(1, TestFixtures.TODAY.minusDays(1), 180, activityTypeId = 1),
                session(2, TestFixtures.TODAY, 120, activityTypeId = 2),
            ),
        )

        val subject = ProgressEngine.subjectProgresses(snap, TestFixtures.TODAY).single()
        assertEquals(10.0, subject.plannedHours, 0.001)
        assertEquals(5.0, subject.actualHours, 0.001)
        assertEquals(50.0, subject.completionPct, 0.001)
        assertEquals(1, subject.inProgressTopics)

        val overview = ProgressEngine.overview(snap, TestFixtures.TODAY)
        assertEquals(10.0, overview.plannedHours, 0.001)
        assertEquals(5.0, overview.actualHours, 0.001)
        assertEquals(5.0, overview.remainingHours, 0.001)
    }

    @Test
    fun todayStatsIgnoreSkippedSessionsAndMovedBlocks() {
        val snap = snapshot(
            sessions = listOf(
                session(1, TestFixtures.TODAY, 90),
                session(2, TestFixtures.TODAY, 300, status = SessionStatus.SKIPPED.name),
            ),
            blocks = listOf(
                DailyPlanBlockEntity(id = 1, projectId = 1, date = Dates.format(TestFixtures.TODAY), plannedMinutes = 60, status = BlockStatus.PENDING.name),
                DailyPlanBlockEntity(id = 2, projectId = 1, date = Dates.format(TestFixtures.TODAY), plannedMinutes = 120, status = BlockStatus.MOVED.name),
                DailyPlanBlockEntity(id = 3, projectId = 1, date = Dates.format(TestFixtures.TODAY), plannedMinutes = 30, status = BlockStatus.DONE.name),
            ),
        )

        val stats = ProgressEngine.todayStats(snap, TestFixtures.TODAY)
        assertEquals(90, stats.actualMinutes)
        assertEquals(90, stats.targetMinutes)
        assertNotNull(stats.date)
        assertEquals(1, stats.completedBlocks)
    }
}
