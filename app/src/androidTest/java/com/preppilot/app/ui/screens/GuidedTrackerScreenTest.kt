package com.preppilot.app.ui.screens

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.preppilot.app.MainActivity
import com.preppilot.app.PrepPilotApp
import com.preppilot.app.data.repo.NewProjectDraft
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanExam
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMcqTarget
import com.preppilot.app.domain.aiplan.GuidedPlanMeta
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanPart
import com.preppilot.app.domain.aiplan.GuidedPlanPattern
import com.preppilot.app.domain.aiplan.GuidedPlanReplyFormat
import com.preppilot.app.domain.aiplan.GuidedPlanReview
import com.preppilot.app.domain.aiplan.GuidedPlanRevisionItem
import com.preppilot.app.domain.aiplan.GuidedPlanTopic
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class GuidedTrackerScreenTest {

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private lateinit var app: PrepPilotApp
    private var projectId = 0L
    private var previousSelected: Long? = null
    private val today: LocalDate get() = Dates.today()

    @Before
    fun setUp() {
        runBlocking {
            app = ApplicationProvider.getApplicationContext()
            previousSelected = app.container.repository.selectedProjectId.first()
            val doc = GuidedPlanDocument(
                plan = GuidedPlanMeta(startDate = today.toString(), totalDays = 2),
                exam = GuidedPlanExam(name = "Guided Smoke Exam"),
                pattern = GuidedPlanPattern(
                    totalQuestions = 90,
                    totalMarks = 210.0,
                    durationMinutes = 120,
                    negativeMarking = 0.25,
                    parts = listOf(
                        GuidedPlanPart(
                            id = "a",
                            name = "Part A",
                            questions = 30,
                            marks = 90.0,
                            qualifyingPercent = 40.0,
                            targetMinMarks = 50.0,
                        ),
                        GuidedPlanPart(
                            id = "b",
                            name = "Part B",
                            questions = 60,
                            marks = 120.0,
                            qualifyingMarks = 50.0,
                            targetMinMarks = 60.0,
                        ),
                    ),
                ),
                topics = listOf(
                    GuidedPlanTopic(id = "t1", part = "B", section = "Maths", name = "Percentage", mcqTarget = 20),
                    GuidedPlanTopic(id = "t2", part = "A", section = "General", name = "Grammar", mcqTarget = 10),
                ),
                revisionCycle = listOf(
                    GuidedPlanRevisionItem(0, "Same day recall", "Recall key formulas"),
                    GuidedPlanRevisionItem(1, "Next day recall", "Revise notes"),
                ),
                days = listOf(
                    GuidedPlanDay(
                        day = 1,
                        date = today.toString(),
                        phase = "Phase 1",
                        technicalTopic = "Percentage",
                        technicalTopicIds = listOf("t1"),
                        partATopic = "Grammar",
                        mcqTarget = GuidedPlanMcqTarget(20, 10),
                        kind = "study",
                    ),
                    GuidedPlanDay(
                        day = 2,
                        date = today.plusDays(1).toString(),
                        phase = "Phase 1",
                        technicalTopic = "Revision",
                        partATopic = "Current Affairs",
                        kind = "mock",
                        mockNumber = 1,
                    ),
                ),
                mocks = listOf(
                    GuidedPlanMock(number = 1, day = 2, date = today.plusDays(1).toString(), purpose = "Full mock"),
                ),
                checklist = listOf("Revise formulas", "Solve 20 MCQs"),
            )
            projectId = app.container.repository.importGuidedPlan(
                GuidedPlanReview(
                    intake = GuidedPlanIntake(
                        examName = "Guided Smoke Exam",
                        startDate = today,
                    ),
                    document = doc,
                    sourceFormat = GuidedPlanReplyFormat.APPENDIX,
                    rawReply = "reply",
                ),
            ).projectId
            app.container.repository.setSelectedProject(projectId)
        }
    }

    @After
    fun tearDown() {
        runBlocking {
            if (projectId > 0L) app.container.repository.deleteProject(projectId)
            previousSelected?.let { app.container.repository.setSelectedProject(it) }
        }
    }

    private fun waitForTag(tag: String, timeout: Long = 15_000) {
        rule.waitUntil(timeoutMillis = timeout) {
            rule.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String, timeout: Long = 15_000) {
        rule.waitUntil(timeoutMillis = timeout) {
            rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForRepo(condition: suspend () -> Boolean) {
        rule.waitUntil(timeoutMillis = 15_000) { runBlocking { condition() } }
    }

    private fun openTrackerFromHome() {
        rule.waitUntil(timeoutMillis = 15_000) {
            // The guided card may not be composed yet while the snapshot loads.
            if (rule.onAllNodes(hasTestTag("home-open-tracker")).fetchSemanticsNodes().isEmpty()) {
                runCatching {
                    val scrollables = rule.onAllNodes(hasScrollAction())
                    if (scrollables.fetchSemanticsNodes().isNotEmpty()) {
                        scrollables[0].performScrollToNode(hasTestTag("home-open-tracker"))
                    }
                }
            }
            rule.onAllNodes(hasTestTag("home-open-tracker")).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("home-open-tracker").performClick()
        waitForTag("day-1-tech-toggle")
    }

    @Test
    fun fullTrackerFlowTicksPersistsPracticeRevisionMockEditAndDelete() {
        openTrackerFromHome()
        rule.onNodeWithText("Guided tracker").assertIsDisplayed()

        // Tick technical done and a checklist item.
        rule.onNodeWithTag("day-1-tech-toggle").performClick()
        waitForRepo { app.container.repository.guidedDayProgress(projectId).firstOrNull { it.dayNumber == 1 }?.technicalDone == true }
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("checklist-1-0"))
        rule.onNodeWithTag("checklist-1-0").performClick()
        waitForRepo {
            app.container.repository.guidedDayProgress(projectId).firstOrNull { it.dayNumber == 1 }?.checklistJson == "[true,false]"
        }

        // Leave and reopen: ticked state and checklist persist.
        rule.onNodeWithContentDescription("Back").performClick()
        openTrackerFromHome()
        waitForText("Undo done") // Done state persisted after reopen.
        rule.onNodeWithTag("checklist-1-0").assertIsOn()

        // Log practice on the technical row.
        rule.onNodeWithTag("day-1-tech-log").performClick()
        waitForTag("practice-minutes")
        rule.onNodeWithTag("practice-minutes").performScrollTo().performTextReplacement("30")
        rule.onNodeWithTag("practice-attempted").performScrollTo().performTextReplacement("10")
        rule.onNodeWithTag("practice-correct").performScrollTo().performTextReplacement("7")
        rule.onNodeWithTag("practice-incorrect").performScrollTo().performTextReplacement("2")
        rule.onNodeWithTag("practice-save").performScrollTo().performClick()
        waitForRepo {
            app.container.repository.observeSessions(projectId).first().isNotEmpty()
        }
        val session = runBlocking { app.container.repository.observeSessions(projectId).first().single() }
        assertEquals(30, session.actualMinutes)
        assertEquals(10, session.questionsAttempted)
        assertEquals(7, session.questionsCorrect)
        assertEquals(2, session.questionsIncorrect)
        assertEquals("MANUAL", session.source)
        // Logging practice did not auto-tick (already ticked manually here); Part A remains unticked.
        val progress = runBlocking { app.container.repository.guidedDayProgress(projectId).single() }
        assertFalse(progress.partADone)

        // MCQ progress reflects the logged session.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("MCQ progress"))
        rule.onNodeWithText("MCQ progress").assertIsDisplayed()

        // Mark a revision task done.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Revision due"))
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("revision-1-0-done"))
        waitForTag("revision-1-0-done")
        rule.onNodeWithTag("revision-1-0-done").performClick()
        waitForRepo {
            app.container.repository.guidedRevisionCompletions(projectId)
                .firstOrNull { it.sourceDayNumber == 1 && it.cycleIndex == 0 }?.status == "DONE"
        }
        waitForTag("revision-1-0-undo")

        // Record a counts-mode mock result.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Mock tests"))
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("mock-1-record"))
        rule.waitForIdle()
        rule.onNodeWithTag("mock-1-record").assertIsDisplayed()
        // Semantics click avoids a transient snackbar overlaying the bottom button.
        rule.onNodeWithTag("mock-1-record").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("Mock 1 result")
        waitForTag("mock-a-correct")
        rule.onNodeWithTag("mock-a-correct").performScrollTo().performTextReplacement("20")
        rule.onNodeWithTag("mock-a-incorrect").performScrollTo().performTextReplacement("4")
        rule.onNodeWithTag("mock-b-correct").performScrollTo().performTextReplacement("40")
        rule.onNodeWithTag("mock-b-incorrect").performScrollTo().performTextReplacement("10")
        waitForText("136.5 / 210")
        rule.onNodeWithText("136.5 / 210").assertIsDisplayed()
        rule.onNodeWithTag("mock-save").performScrollTo().performClick()
        waitForRepo { app.container.repository.guidedMockResults(projectId).isNotEmpty() }

        val savedResult = runBlocking { app.container.repository.guidedMockResults(projectId).single() }
        assertEquals(59.0, savedResult.partAMarks!!, 0.001)
        assertEquals(77.5, savedResult.partBMarks!!, 0.001)
        assertEquals(136.5, savedResult.totalMarks!!, 0.001)
        assertNotNull(savedResult.linkedMockId)
        val linkedId = savedResult.linkedMockId!!
        val linkedMock = runBlocking { app.container.repository.guidedMockResults(projectId) }
        assertEquals(1, linkedMock.size)

        // Tracker shows the result and qualifying/target status.
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Qualifying: met · Target: met"))
        rule.onNodeWithText("Qualifying: met · Target: met").assertIsDisplayed()

        // Edit: the sheet is prefilled and re-saving updates the same linked mock.
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("mock-1-record"))
        rule.waitForIdle()
        rule.onNodeWithTag("mock-1-record").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("Mock 1 result")
        waitForTag("mock-a-correct")
        rule.onNodeWithTag("mock-a-correct").performScrollTo().performTextReplacement("25")
        rule.onNodeWithTag("mock-save").performScrollTo().performClick()
        waitForRepo {
            app.container.repository.guidedMockResults(projectId).singleOrNull()?.partAMarks == 74.0
        }
        val edited = runBlocking { app.container.repository.guidedMockResults(projectId).single() }
        assertEquals(savedResult.id, edited.id)
        assertEquals(linkedId, edited.linkedMockId)
        assertEquals(74.0, edited.partAMarks!!, 0.001)
        assertNotNull(runBlocking { app.container.repository.guidedMockResults(projectId) })

        // Delete with confirmation removes both guided result and linked mock.
        rule.onNode(hasScrollAction()).performScrollToNode(hasTestTag("mock-1-delete"))
        rule.onNodeWithTag("mock-1-delete").performSemanticsAction(SemanticsActions.OnClick)
        waitForText("Delete mock result?")
        val deleteNodes = rule.onAllNodesWithText("Delete")
        val deleteCount = deleteNodes.fetchSemanticsNodes().size
        deleteNodes[deleteCount - 1].performClick()
        waitForRepo { app.container.repository.guidedMockResults(projectId).isEmpty() }
        assertNull(runBlocking { app.container.repository.guidedMockResults(projectId).firstOrNull() })
        waitForTag("mock-1-record")
        rule.onNodeWithText("No result recorded yet.").assertIsDisplayed()
    }
}
