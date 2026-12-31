package com.preppilot.app.ui.screens

import com.preppilot.app.data.prefs.GuidedPlanDraftStore
import com.preppilot.app.domain.aiplan.GuidedPlanDraft
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanPromptTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
class GuidedPlanIntakeViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 1, 1)

    private class FakeStore(
        initial: GuidedPlanDraft = GuidedPlanDraft(),
    ) : GuidedPlanDraftStore {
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
    fun generateWithBlankExamNameShowsErrorAndStaysOnForm() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val vm = GuidedPlanIntakeViewModel(store) { today }
        advanceUntilIdle()

        vm.onEvent(GuidedPlanIntakeEvent.GeneratePrompt)
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.showPrompt)
        assertTrue(state.errors.contains(GuidedPlanIntake.ERROR_EXAM_NAME_REQUIRED))
    }

    @Test
    fun generateProducesPromptPersistsDraftAndBackToEditPreservesInputs() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeStore()
            val vm = GuidedPlanIntakeViewModel(store) { today }
            advanceUntilIdle()

            vm.onEvent(
                GuidedPlanIntakeEvent.ExamNameChanged("GSSSB Technical Assistant, Class-3"),
            )
            vm.onEvent(GuidedPlanIntakeEvent.GeneratePrompt)
            advanceUntilIdle()

            val generated = vm.state.value
            assertTrue(generated.showPrompt)
            assertTrue(generated.prompt.contains("GSSSB Technical Assistant, Class-3"))
            assertEquals(GuidedPlanPromptTemplate.ID, generated.promptTemplateId)
            assertEquals(GuidedPlanPromptTemplate.VERSION, generated.promptTemplateVersion)
            assertTrue(store.state.value.showingPrompt)
            assertEquals("GSSSB Technical Assistant, Class-3", store.state.value.intake.examName)

            vm.onEvent(GuidedPlanIntakeEvent.BackToEdit)
            advanceUntilIdle()
            val edited = vm.state.value
            assertFalse(edited.showPrompt)
            assertEquals("GSSSB Technical Assistant, Class-3", edited.intake.examName)
            assertFalse(store.state.value.showingPrompt)
        }

    @Test
    fun restoresValidPersistedPromptAfterRestart() = runTest(mainDispatcherRule.dispatcher) {
        val intake = GuidedPlanIntake(
            examName = "Exam",
            startDate = today,
        )
        val store = FakeStore(
            GuidedPlanDraft(
                intake = intake,
                showingPrompt = true,
                prompt = "saved prompt",
                promptTemplateId = GuidedPlanPromptTemplate.ID,
                promptTemplateVersion = GuidedPlanPromptTemplate.VERSION,
            ),
        )
        val vm = GuidedPlanIntakeViewModel(store) { today }
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.showPrompt)
        assertEquals("saved prompt", state.prompt)
        assertEquals("Exam", state.intake.examName)
    }

    @Test
    fun doesNotRestoreStalePromptWhenDraftIsInvalid() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore(
            GuidedPlanDraft(
                intake = GuidedPlanIntake(examName = "   ", startDate = today),
                showingPrompt = true,
                prompt = "stale prompt",
                promptTemplateId = GuidedPlanPromptTemplate.ID,
                promptTemplateVersion = GuidedPlanPromptTemplate.VERSION,
            ),
        )
        val vm = GuidedPlanIntakeViewModel(store) { today }
        advanceUntilIdle()

        val state = vm.state.value
        assertFalse(state.showPrompt)
        assertTrue(state.ready)
    }

    @Test
    fun doesNotRestorePromptFromOlderTemplateVersion() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore(
            GuidedPlanDraft(
                intake = GuidedPlanIntake(examName = "Exam", startDate = today),
                showingPrompt = true,
                prompt = "old prompt",
                promptTemplateId = GuidedPlanPromptTemplate.ID,
                promptTemplateVersion = 0,
            ),
        )
        val vm = GuidedPlanIntakeViewModel(store) { today }
        advanceUntilIdle()

        assertFalse(vm.state.value.showPrompt)
    }

    @Test
    fun newDraftDefaultsStartDateToInjectedToday() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val vm = GuidedPlanIntakeViewModel(store) { today }
        advanceUntilIdle()

        val state = vm.state.value
        assertTrue(state.ready)
        assertEquals(today, state.intake.startDate)
        assertEquals(60, state.totalDays)
    }

    @Test
    fun turningExamDateKnownOnSuppliesDefaultAndUpdatesTotalDays() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeStore()
            val vm = GuidedPlanIntakeViewModel(store) { today }
            advanceUntilIdle()
            vm.onEvent(GuidedPlanIntakeEvent.ExamNameChanged("Exam"))
            vm.onEvent(GuidedPlanIntakeEvent.ExamDateKnownChanged(true))
            advanceUntilIdle()

            val state = vm.state.value
            assertTrue(state.intake.examDateKnown)
            assertEquals(today.plusDays(59), state.intake.examDate)
            assertEquals(60, state.totalDays)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class GuidedPlanIntakeViewModelPhase2Test {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val today = LocalDate.of(2026, 1, 1)

    private class FakeStore(
        initial: GuidedPlanDraft = GuidedPlanDraft(),
    ) : GuidedPlanDraftStore {
        val state = MutableStateFlow(initial)
        override val draft: Flow<GuidedPlanDraft> = state
        override suspend fun save(draft: GuidedPlanDraft) {
            state.value = draft
        }

        override suspend fun clear() {
            state.value = GuidedPlanDraft()
        }
    }

    private class FakeImporter(
        private val failure: Throwable? = null,
    ) : com.preppilot.app.domain.aiplan.GuidedPlanImporter {
        var calls = 0
        var lastReview: com.preppilot.app.domain.aiplan.GuidedPlanReview? = null
        override suspend fun importGuidedPlan(
            review: com.preppilot.app.domain.aiplan.GuidedPlanReview,
        ): com.preppilot.app.domain.aiplan.GuidedPlanImportResult {
            calls++
            lastReview = review
            failure?.let { throw it }
            return com.preppilot.app.domain.aiplan.GuidedPlanImportResult(
                projectId = 42L,
                guidedPlanId = 7L,
                fingerprint = "abc",
                created = true,
            )
        }
    }

    private fun sampleReply(): String = """
        | Day | Date | Technical topic | Part A practice | MCQ target |
        | --- | --- | --- | --- | --- |
        | 1 | 2026-01-01 | Maths | English | 35 + 15 |
    """.trimIndent()

    private fun createVm(
        store: FakeStore,
        importer: com.preppilot.app.domain.aiplan.GuidedPlanImporter? = null,
    ) = GuidedPlanIntakeViewModel(
        store = store,
        importer = importer,
        parseDispatcher = mainDispatcherRule.dispatcher,
        todayProvider = { today },
    )

    private fun TestScope.reachPaste(vm: GuidedPlanIntakeViewModel) {
        vm.onEvent(GuidedPlanIntakeEvent.ExamNameChanged("Exam"))
        vm.onEvent(GuidedPlanIntakeEvent.GeneratePrompt)
        vm.onEvent(GuidedPlanIntakeEvent.OpenPaste)
        advanceUntilIdle()
    }

    @Test
    fun pastedReplyIsCappedAtMaxLength() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val vm = createVm(store)
        advanceUntilIdle()

        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged("a".repeat(GuidedPlanIntakeViewModel.MAX_PASTED_REPLY_CHARS + 50)))
        advanceUntilIdle()

        assertEquals(
            GuidedPlanIntakeViewModel.MAX_PASTED_REPLY_CHARS,
            vm.state.value.pastedReply.length,
        )
        assertEquals(GuidedPlanIntakeViewModel.MAX_PASTED_REPLY_CHARS, store.state.value.pastedReply.length)
    }

    @Test
    fun parseReplyMovesToReviewNormalizesAndPersistsDraft() =
        runTest(mainDispatcherRule.dispatcher) {
            val store = FakeStore()
            val vm = createVm(store)
            advanceUntilIdle()
            reachPaste(vm)

            vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged(sampleReply()))
            vm.onEvent(GuidedPlanIntakeEvent.ParseReply)
            advanceUntilIdle()

            val state = vm.state.value
            assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.REVIEW, state.step)
            assertTrue(state.reviewErrors.isEmpty())
            assertTrue(state.parseWarnings.isNotEmpty())
            val doc = state.reviewDocument!!
            assertEquals("Exam", doc.exam.name)
            assertEquals("2026-01-01", doc.days.single().date)
            assertEquals(1, doc.plan.totalDays)
            assertEquals("MARKDOWN_TABLE", store.state.value.sourceFormat)
            assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.REVIEW, store.state.value.step)
        }

    @Test
    fun malformedReplyStaysOnPasteWithErrors() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val vm = createVm(store)
        advanceUntilIdle()
        reachPaste(vm)

        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged("not a plan"))
        vm.onEvent(GuidedPlanIntakeEvent.ParseReply)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.PASTE, state.step)
        assertTrue(state.parseErrors.isNotEmpty())
        assertEquals(null, state.reviewDocument)
    }

    @Test
    fun editingReviewUpdatesValidationAndPersists() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val vm = createVm(store)
        advanceUntilIdle()
        reachPaste(vm)
        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged(sampleReply()))
        vm.onEvent(GuidedPlanIntakeEvent.ParseReply)
        advanceUntilIdle()

        val day = vm.state.value.reviewDocument!!.days.single()
        vm.onEvent(GuidedPlanIntakeEvent.ReviewDayUpdated(0, day.copy(technicalTopic = "")))
        advanceUntilIdle()

        assertTrue(vm.state.value.reviewErrors.any { it.contains("technical topic") })
        assertEquals("", store.state.value.reviewDocument!!.days.single().technicalTopic)

        vm.onEvent(GuidedPlanIntakeEvent.ReviewDayUpdated(0, day.copy(technicalTopic = "Algebra")))
        advanceUntilIdle()
        assertTrue(vm.state.value.reviewErrors.isEmpty())
        assertEquals("Algebra", store.state.value.reviewDocument!!.days.single().technicalTopic)
    }

    @Test
    fun importCommitsViaImporterAndClearsDraft() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val importer = FakeImporter()
        val vm = createVm(store, importer)
        advanceUntilIdle()
        reachPaste(vm)
        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged(sampleReply()))
        vm.onEvent(GuidedPlanIntakeEvent.ParseReply)
        advanceUntilIdle()

        vm.onEvent(GuidedPlanIntakeEvent.ImportGuidedPlan)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.IMPORTED, state.step)
        assertEquals(42L, state.importedProjectId)
        assertEquals(7L, state.importedPlanId)
        assertEquals(1, importer.calls)
        assertEquals("Exam", importer.lastReview!!.document.exam.name)
        assertEquals(GuidedPlanDraft(), store.state.value)
    }

    @Test
    fun importFailureReturnsToReviewWithError() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val importer = FakeImporter(IllegalStateException("disk full"))
        val vm = createVm(store, importer)
        advanceUntilIdle()
        reachPaste(vm)
        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged(sampleReply()))
        vm.onEvent(GuidedPlanIntakeEvent.ParseReply)
        advanceUntilIdle()

        vm.onEvent(GuidedPlanIntakeEvent.ImportGuidedPlan)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.REVIEW, state.step)
        assertEquals("disk full", state.commitError)
        assertFalse(state.committing)
    }

    @Test
    fun discardReviewClearsReplyAndReturnsToForm() = runTest(mainDispatcherRule.dispatcher) {
        val store = FakeStore()
        val vm = createVm(store)
        advanceUntilIdle()
        reachPaste(vm)
        vm.onEvent(GuidedPlanIntakeEvent.ReplyChanged(sampleReply()))
        vm.onEvent(GuidedPlanIntakeEvent.ParseReply)
        advanceUntilIdle()

        vm.onEvent(GuidedPlanIntakeEvent.DiscardReview)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.FORM, state.step)
        assertEquals("", state.pastedReply)
        assertEquals(null, state.reviewDocument)
        assertEquals("Exam", state.intake.examName)
    }

    @Test
    fun restoresPersistedReviewDraft() = runTest(mainDispatcherRule.dispatcher) {
        val doc = com.preppilot.app.domain.aiplan.GuidedPlanDocument(
            plan = com.preppilot.app.domain.aiplan.GuidedPlanMeta(
                startDate = "2026-01-01",
                totalDays = 1,
            ),
            exam = com.preppilot.app.domain.aiplan.GuidedPlanExam(name = "Exam"),
            days = listOf(
                com.preppilot.app.domain.aiplan.GuidedPlanDay(
                    day = 1,
                    date = "2026-01-01",
                    technicalTopic = "Maths",
                    partATopic = "English",
                ),
            ),
        )
        val store = FakeStore(
            GuidedPlanDraft(
                intake = GuidedPlanIntake(examName = "Exam", startDate = today),
                step = com.preppilot.app.domain.aiplan.GuidedPlanStep.REVIEW,
                pastedReply = "reply",
                reviewDocument = doc,
                parseWarnings = listOf("warn"),
                sourceFormat = "APPENDIX",
            ),
        )
        val vm = createVm(store)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals(com.preppilot.app.domain.aiplan.GuidedPlanStep.REVIEW, state.step)
        assertEquals("reply", state.pastedReply)
        assertEquals(doc, state.reviewDocument)
        assertTrue(state.reviewWarnings.contains("warn"))
    }
}
