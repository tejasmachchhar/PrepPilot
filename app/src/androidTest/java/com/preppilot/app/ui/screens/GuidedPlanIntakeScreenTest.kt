package com.preppilot.app.ui.screens

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.preppilot.app.data.prefs.GuidedPlanDraftStore
import com.preppilot.app.domain.aiplan.GuidedPlanDraft
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanPromptTemplate
import com.preppilot.app.ui.theme.PrepPilotTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

/**
 * Compose UI smoke test for the Guided AI Plan prompt screen and Back to edit.
 */
class GuidedPlanIntakeScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private class FakeStore(initial: GuidedPlanDraft) : GuidedPlanDraftStore {
        val state = MutableStateFlow(initial)
        override val draft: Flow<GuidedPlanDraft> = state
        override suspend fun save(draft: GuidedPlanDraft) {
            state.value = draft
        }

        override suspend fun clear() {
            state.value = GuidedPlanDraft()
        }
    }

    @Test
    fun promptScreenShowsHintAndBackToEditPreservesInputs() {
        val today = LocalDate.of(2026, 1, 1)
        val store = FakeStore(
            GuidedPlanDraft(
                intake = GuidedPlanIntake(
                    examName = "GSSSB Technical Assistant, Class-3",
                    startDate = today,
                ),
                showingPrompt = true,
                prompt = "PREPPILOT GUIDED AI STUDY PLAN PROMPT\nH1. Exam snapshot & important deadlines",
                promptTemplateId = GuidedPlanPromptTemplate.ID,
                promptTemplateVersion = GuidedPlanPromptTemplate.VERSION,
            ),
        )
        val vm = GuidedPlanIntakeViewModel(store) { today }
        rule.setContent {
            PrepPilotTheme {
                GuidedPlanIntakeScreen(vm = vm, onBack = {})
            }
        }

        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("Back to edit").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText(
            "Paste this into your AI chat. Then paste the AI reply back here to review and import it.",
        ).assertIsDisplayed()
        rule.onNodeWithText("Copy prompt").assertIsDisplayed()
        rule.onNodeWithText("Share").assertIsDisplayed()

        rule.onNodeWithText("Back to edit").performClick()
        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("Exam / post name").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Exam / post name").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Study time per day"))
        rule.onNodeWithText("Study time per day").assertIsDisplayed()
        rule.onNodeWithText("3–4 hours").assertIsDisplayed()
        rule.onNodeWithText("Intermediate – know concepts, need revision").assertIsDisplayed()
        rule.onNodeWithText("YouTube + notes + MCQs").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Generate prompt"))
        rule.onNodeWithText("Generate prompt").assertIsDisplayed()
        rule.runOnIdle {
            assertTrue(store.state.value.intake.examName == "GSSSB Technical Assistant, Class-3")
        }
    }

    @Test
    fun pasteScreenParsesIntoReviewWithWarningsAndEditors() {
        val today = LocalDate.of(2026, 1, 1)
        val reply = """
            | Day | Date | Technical topic | Part A practice | MCQ target |
            | --- | --- | --- | --- | --- |
            | 1 | 2026-01-01 | Percentage | English Grammar | 35 + 15 |
        """.trimIndent()
        val store = FakeStore(
            GuidedPlanDraft(
                intake = GuidedPlanIntake(examName = "Exam", startDate = today),
                step = com.preppilot.app.domain.aiplan.GuidedPlanStep.PASTE,
                pastedReply = reply,
            ),
        )
        val vm = GuidedPlanIntakeViewModel(store) { today }
        rule.setContent {
            PrepPilotTheme {
                GuidedPlanIntakeScreen(vm = vm, onBack = {})
            }
        }

        rule.waitUntil(3_000) {
            rule.onAllNodesWithText("Parse reply").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Parse reply").performClick()
        rule.waitUntil(5_000) {
            rule.onAllNodesWithText("Review guided plan").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("Review guided plan").assertIsDisplayed()
        rule.onNodeWithText("Warnings").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Day 1"))
        rule.onNodeWithText("Day 1").assertIsDisplayed()
        rule.onNodeWithText("Technical topic").assertIsDisplayed()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Import plan"))
        rule.onNodeWithText("Import plan").assertIsDisplayed()
        rule.onNodeWithText("Discard").assertIsDisplayed()
    }
}
