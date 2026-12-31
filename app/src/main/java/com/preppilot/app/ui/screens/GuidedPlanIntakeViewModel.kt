package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.prefs.GuidedPlanDraftStore
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.aiplan.GuidedPlanDay
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDraft
import com.preppilot.app.domain.aiplan.GuidedPlanImporter
import com.preppilot.app.domain.aiplan.GuidedPlanIntake
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanNormalizer
import com.preppilot.app.domain.aiplan.GuidedPlanPromptBuilder
import com.preppilot.app.domain.aiplan.GuidedPlanPromptTemplate
import com.preppilot.app.domain.aiplan.GuidedPlanReplyFormat
import com.preppilot.app.domain.aiplan.GuidedPlanReplyParser
import com.preppilot.app.domain.aiplan.GuidedPlanReview
import com.preppilot.app.domain.aiplan.GuidedPlanStep
import com.preppilot.app.domain.aiplan.GuidedPlanValidator
import com.preppilot.app.domain.aiplan.PreferredMethod
import com.preppilot.app.domain.aiplan.PreparationLevel
import com.preppilot.app.domain.aiplan.StudyHours
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Immutable snapshot rendered by [GuidedPlanIntakeScreen]. */
data class GuidedPlanIntakeUiState(
    val ready: Boolean = false,
    val today: LocalDate = Dates.today(),
    val intake: GuidedPlanIntake = GuidedPlanIntake(),
    val totalDays: Int = GuidedPlanIntake.DEFAULT_PLAN_LENGTH_DAYS,
    val step: GuidedPlanStep = GuidedPlanStep.FORM,
    val prompt: String = "",
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
    val pastedReply: String = "",
    val reviewDocument: GuidedPlanDocument? = null,
    val parseWarnings: List<String> = emptyList(),
    val parseErrors: List<String> = emptyList(),
    val validationWarnings: List<String> = emptyList(),
    val validationErrors: List<String> = emptyList(),
    val sourceFormat: GuidedPlanReplyFormat? = null,
    val parsing: Boolean = false,
    val committing: Boolean = false,
    val commitError: String? = null,
    val importedProjectId: Long? = null,
    val importedPlanId: Long? = null,
    val importedCreated: Boolean = false,
    val errors: List<String> = emptyList(),
) {
    val showPrompt: Boolean get() = step == GuidedPlanStep.PROMPT

    val examNameBlankError: String?
        get() = if (intake.examName.isBlank()) {
            GuidedPlanIntake.ERROR_EXAM_NAME_REQUIRED
        } else {
            null
        }

    val longPlanHint: Boolean
        get() = intake.isLongPlan(today)

    val reviewWarnings: List<String>
        get() = (parseWarnings + validationWarnings).distinct()

    val reviewErrors: List<String>
        get() = (parseErrors + validationErrors).distinct()
}

/** Explicit events accepted by [GuidedPlanIntakeViewModel]. */
sealed interface GuidedPlanIntakeEvent {
    data class ExamNameChanged(val value: String) : GuidedPlanIntakeEvent
    data class ConductingBodyChanged(val value: String) : GuidedPlanIntakeEvent
    data class CandidateBackgroundChanged(val value: String) : GuidedPlanIntakeEvent
    data class ExamDateKnownChanged(val known: Boolean) : GuidedPlanIntakeEvent
    data class ExamDateChanged(val date: LocalDate?) : GuidedPlanIntakeEvent
    data class PlanLengthChanged(val days: Int) : GuidedPlanIntakeEvent
    data class StartDateChanged(val date: LocalDate) : GuidedPlanIntakeEvent
    data class StudyHoursChanged(val hours: StudyHours) : GuidedPlanIntakeEvent
    data class PreparationLevelChanged(val level: PreparationLevel) : GuidedPlanIntakeEvent
    data class PreferredMethodChanged(val method: PreferredMethod) : GuidedPlanIntakeEvent
    data class SourceTextChanged(val value: String) : GuidedPlanIntakeEvent
    data class SourceLinkChanged(val value: String) : GuidedPlanIntakeEvent
    object GeneratePrompt : GuidedPlanIntakeEvent
    object BackToEdit : GuidedPlanIntakeEvent

    // Paste step.
    object OpenPaste : GuidedPlanIntakeEvent
    data class ReplyChanged(val value: String) : GuidedPlanIntakeEvent
    object ParseReply : GuidedPlanIntakeEvent
    object BackToPrompt : GuidedPlanIntakeEvent

    // Review step.
    data class ReviewExamNameChanged(val value: String) : GuidedPlanIntakeEvent
    data class ReviewExamPostChanged(val value: String) : GuidedPlanIntakeEvent
    data class ReviewExamAuthorityChanged(val value: String) : GuidedPlanIntakeEvent
    data class ReviewPlanStartDateChanged(val value: String) : GuidedPlanIntakeEvent
    data class ReviewPlanExamDateChanged(val value: String?) : GuidedPlanIntakeEvent
    data class ReviewDayUpdated(val index: Int, val day: GuidedPlanDay) : GuidedPlanIntakeEvent
    data class ReviewMockUpdated(val index: Int, val mock: GuidedPlanMock) : GuidedPlanIntakeEvent
    object AddReviewMock : GuidedPlanIntakeEvent
    data class RemoveReviewMock(val index: Int) : GuidedPlanIntakeEvent
    object BackToPaste : GuidedPlanIntakeEvent
    object DiscardReview : GuidedPlanIntakeEvent
    object ImportGuidedPlan : GuidedPlanIntakeEvent
}

/**
 * Drives the Guided AI Plan flow and persists the draft through a dedicated
 * [GuidedPlanDraftStore].
 */
class GuidedPlanIntakeViewModel(
    private val store: GuidedPlanDraftStore,
    private val importer: GuidedPlanImporter? = null,
    private val parseDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val todayProvider: () -> LocalDate = Dates::today,
) : ViewModel() {

    private val _state = MutableStateFlow(GuidedPlanIntakeUiState())
    val state: StateFlow<GuidedPlanIntakeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { loadDraft() }
    }

    private suspend fun loadDraft() {
        val today = todayProvider()
        val draft = runCatching { store.draft.first() }.getOrNull() ?: GuidedPlanDraft()
        val intake = if (draft.intake.startDate == null) {
            draft.intake.copy(startDate = today)
        } else {
            draft.intake
        }
        val templateMatches =
            draft.promptTemplateId == GuidedPlanPromptTemplate.ID &&
                draft.promptTemplateVersion == GuidedPlanPromptTemplate.VERSION
        val promptAvailable = templateMatches &&
            !draft.prompt.isNullOrBlank() &&
            intake.isValid(today)
        val requestedStep = when (draft.step) {
            GuidedPlanStep.COMMITTING -> GuidedPlanStep.REVIEW
            GuidedPlanStep.IMPORTED -> GuidedPlanStep.FORM
            else -> draft.step
        }
        val restoredStep = when (requestedStep) {
            GuidedPlanStep.PROMPT -> if (promptAvailable) GuidedPlanStep.PROMPT else GuidedPlanStep.FORM
            GuidedPlanStep.PASTE -> if (intake.isValid(today)) GuidedPlanStep.PASTE else GuidedPlanStep.FORM
            GuidedPlanStep.REVIEW -> when {
                !intake.isValid(today) -> GuidedPlanStep.FORM
                draft.reviewDocument != null -> GuidedPlanStep.REVIEW
                promptAvailable -> GuidedPlanStep.PROMPT
                else -> GuidedPlanStep.FORM
            }
            GuidedPlanStep.FORM -> if (draft.showingPrompt && promptAvailable) {
                GuidedPlanStep.PROMPT
            } else {
                GuidedPlanStep.FORM
            }
            else -> GuidedPlanStep.FORM
        }
        val reviewDocument = if (restoredStep == GuidedPlanStep.REVIEW) {
            draft.reviewDocument
        } else {
            null
        }
        val validation = reviewDocument?.let(GuidedPlanValidator::validate)
        val sourceFormat = draft.sourceFormat?.let { name ->
            GuidedPlanReplyFormat.entries.firstOrNull { it.name == name }
        }
        _state.value = GuidedPlanIntakeUiState(
            ready = true,
            today = today,
            intake = intake,
            totalDays = intake.totalDays(today),
            step = restoredStep,
            prompt = draft.prompt.orEmpty(),
            promptTemplateId = draft.promptTemplateId,
            promptTemplateVersion = draft.promptTemplateVersion,
            pastedReply = draft.pastedReply,
            reviewDocument = reviewDocument,
            parseWarnings = draft.parseWarnings,
            parseErrors = draft.parseErrors,
            validationWarnings = validation?.warnings.orEmpty(),
            validationErrors = validation?.errors.orEmpty(),
            sourceFormat = sourceFormat,
        )
    }

    fun onEvent(event: GuidedPlanIntakeEvent) {
        when (event) {
            is GuidedPlanIntakeEvent.ExamNameChanged ->
                mutate { it.copy(examName = event.value) }
            is GuidedPlanIntakeEvent.ConductingBodyChanged ->
                mutate { it.copy(conductingBody = event.value) }
            is GuidedPlanIntakeEvent.CandidateBackgroundChanged ->
                mutate { it.copy(candidateBackground = event.value) }
            is GuidedPlanIntakeEvent.ExamDateKnownChanged ->
                mutate { current ->
                    if (event.known) {
                        val start = current.resolvedStartDate(todayProvider())
                        val fallbackDate = start.plusDays(
                            (current.planLengthDays.coerceAtLeast(1) - 1).toLong(),
                        )
                        current.copy(
                            examDateKnown = true,
                            examDate = current.examDate ?: fallbackDate,
                        )
                    } else {
                        current.copy(examDateKnown = false)
                    }
                }
            is GuidedPlanIntakeEvent.ExamDateChanged ->
                mutate { it.copy(examDate = event.date) }
            is GuidedPlanIntakeEvent.PlanLengthChanged ->
                mutate { it.copy(planLengthDays = event.days) }
            is GuidedPlanIntakeEvent.StartDateChanged ->
                mutate { it.copy(startDate = event.date) }
            is GuidedPlanIntakeEvent.StudyHoursChanged ->
                mutate { it.copy(studyHours = event.hours) }
            is GuidedPlanIntakeEvent.PreparationLevelChanged ->
                mutate { it.copy(preparationLevel = event.level) }
            is GuidedPlanIntakeEvent.PreferredMethodChanged ->
                mutate { it.copy(preferredMethod = event.method) }
            is GuidedPlanIntakeEvent.SourceTextChanged ->
                mutate { it.copy(sourceText = event.value) }
            is GuidedPlanIntakeEvent.SourceLinkChanged ->
                mutate { it.copy(sourceLink = event.value) }
            GuidedPlanIntakeEvent.GeneratePrompt -> generatePrompt()
            GuidedPlanIntakeEvent.BackToEdit -> backToEdit()
            GuidedPlanIntakeEvent.OpenPaste -> openPaste()
            is GuidedPlanIntakeEvent.ReplyChanged -> updateReply(event.value)
            GuidedPlanIntakeEvent.ParseReply -> parseReply()
            GuidedPlanIntakeEvent.BackToPrompt -> backToPrompt()
            is GuidedPlanIntakeEvent.ReviewExamNameChanged ->
                updateReviewDocument { doc ->
                    doc.copy(exam = doc.exam.copy(name = event.value))
                }
            is GuidedPlanIntakeEvent.ReviewExamPostChanged ->
                updateReviewDocument { doc ->
                    doc.copy(exam = doc.exam.copy(post = event.value.takeIf { it.isNotBlank() }))
                }
            is GuidedPlanIntakeEvent.ReviewExamAuthorityChanged ->
                updateReviewDocument { doc ->
                    doc.copy(
                        exam = doc.exam.copy(
                            conductingBody = event.value.takeIf { it.isNotBlank() },
                        ),
                    )
                }
            is GuidedPlanIntakeEvent.ReviewPlanStartDateChanged ->
                updateReviewDocument { doc ->
                    doc.copy(plan = doc.plan.copy(startDate = event.value.trim()))
                }
            is GuidedPlanIntakeEvent.ReviewPlanExamDateChanged ->
                updateReviewDocument { doc ->
                    doc.copy(
                        plan = doc.plan.copy(
                            examDate = event.value?.trim()?.takeIf { it.isNotEmpty() },
                        ),
                    )
                }
            is GuidedPlanIntakeEvent.ReviewDayUpdated ->
                updateReviewDocument { doc ->
                    if (event.index !in doc.days.indices) return@updateReviewDocument doc
                    doc.copy(
                        days = doc.days.toMutableList().also { it[event.index] = event.day },
                    )
                }
            is GuidedPlanIntakeEvent.ReviewMockUpdated ->
                updateReviewDocument { doc ->
                    if (event.index !in doc.mocks.indices) return@updateReviewDocument doc
                    doc.copy(
                        mocks = doc.mocks.toMutableList().also { it[event.index] = event.mock },
                    )
                }
            GuidedPlanIntakeEvent.AddReviewMock -> addReviewMock()
            is GuidedPlanIntakeEvent.RemoveReviewMock -> removeReviewMock(event.index)
            GuidedPlanIntakeEvent.BackToPaste -> backToPaste()
            GuidedPlanIntakeEvent.DiscardReview -> discardReview()
            GuidedPlanIntakeEvent.ImportGuidedPlan -> commitGuidedPlan()
        }
    }

    private fun mutate(transform: (GuidedPlanIntake) -> GuidedPlanIntake) {
        val today = todayProvider()
        _state.update { current ->
            val updated = transform(current.intake)
            current.copy(
                today = today,
                intake = updated,
                totalDays = updated.totalDays(today),
                step = GuidedPlanStep.FORM,
                errors = emptyList(),
                reviewDocument = null,
                parseWarnings = emptyList(),
                parseErrors = emptyList(),
                validationWarnings = emptyList(),
                validationErrors = emptyList(),
                sourceFormat = null,
                parsing = false,
                committing = false,
                commitError = null,
                importedProjectId = null,
                importedPlanId = null,
                importedCreated = false,
            )
        }
        persist()
    }

    private fun generatePrompt() {
        val today = todayProvider()
        val intake = _state.value.intake
        val errors = intake.validationErrors(today)
        if (errors.isNotEmpty()) {
            _state.update {
                it.copy(
                    today = today,
                    totalDays = intake.totalDays(today),
                    step = GuidedPlanStep.FORM,
                    errors = errors,
                )
            }
            persist()
            return
        }
        val prompt = GuidedPlanPromptBuilder.build(intake, today)
        _state.update {
            it.copy(
                today = today,
                totalDays = intake.totalDays(today),
                step = GuidedPlanStep.PROMPT,
                prompt = prompt,
                promptTemplateId = GuidedPlanPromptTemplate.ID,
                promptTemplateVersion = GuidedPlanPromptTemplate.VERSION,
                errors = emptyList(),
                parseErrors = emptyList(),
            )
        }
        persist()
    }

    private fun backToEdit() {
        _state.update {
            it.copy(step = GuidedPlanStep.FORM, errors = emptyList())
        }
        persist()
    }

    private fun openPaste() {
        _state.update {
            it.copy(
                step = GuidedPlanStep.PASTE,
                parseErrors = emptyList(),
                errors = emptyList(),
            )
        }
        persist()
    }

    private fun updateReply(value: String) {
        val capped = if (value.length > MAX_PASTED_REPLY_CHARS) {
            value.substring(0, MAX_PASTED_REPLY_CHARS)
        } else {
            value
        }
        _state.update {
            it.copy(
                step = GuidedPlanStep.PASTE,
                pastedReply = capped,
                reviewDocument = null,
                parseWarnings = emptyList(),
                parseErrors = emptyList(),
                validationWarnings = emptyList(),
                validationErrors = emptyList(),
                sourceFormat = null,
                parsing = false,
                committing = false,
                commitError = null,
                importedProjectId = null,
                importedPlanId = null,
                importedCreated = false,
            )
        }
        persist()
    }

    private fun parseReply() {
        val reply = _state.value.pastedReply
        if (reply.isBlank()) {
            _state.update {
                it.copy(
                    step = GuidedPlanStep.PASTE,
                    parsing = false,
                    parseErrors = listOf("Paste the AI reply first."),
                )
            }
            persist()
            return
        }
        if (_state.value.parsing) return
        _state.update {
            it.copy(parsing = true, parseErrors = emptyList(), commitError = null)
        }
        viewModelScope.launch {
            val parsed = withContext(parseDispatcher) {
                GuidedPlanReplyParser.parse(reply)
            }
            val today = todayProvider()
            val intake = _state.value.intake
            if (parsed.document != null) {
                val normalized = GuidedPlanNormalizer.normalize(parsed.document, intake, today)
                val validation = GuidedPlanValidator.validate(normalized)
                _state.update {
                    it.copy(
                        today = today,
                        step = GuidedPlanStep.REVIEW,
                        reviewDocument = normalized,
                        parseWarnings = parsed.warnings,
                        parseErrors = parsed.errors,
                        validationWarnings = validation.warnings,
                        validationErrors = validation.errors,
                        sourceFormat = parsed.format,
                        parsing = false,
                        errors = emptyList(),
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        today = today,
                        step = GuidedPlanStep.PASTE,
                        reviewDocument = null,
                        parseWarnings = parsed.warnings,
                        parseErrors = parsed.errors.ifEmpty {
                            listOf("Could not read a guided plan from the reply.")
                        },
                        validationWarnings = emptyList(),
                        validationErrors = emptyList(),
                        sourceFormat = parsed.format,
                        parsing = false,
                    )
                }
            }
            persist()
        }
    }

    private fun backToPrompt() {
        _state.update {
            it.copy(step = GuidedPlanStep.PROMPT, parsing = false, parseErrors = emptyList())
        }
        persist()
    }

    private fun updateReviewDocument(transform: (GuidedPlanDocument) -> GuidedPlanDocument) {
        val current = _state.value
        val doc = current.reviewDocument ?: return
        val updated = transform(doc)
        if (updated == doc) return
        val validation = GuidedPlanValidator.validate(updated)
        _state.update {
            it.copy(
                step = GuidedPlanStep.REVIEW,
                reviewDocument = updated,
                validationWarnings = validation.warnings,
                validationErrors = validation.errors,
                commitError = null,
            )
        }
        persist()
    }

    private fun addReviewMock() {
        updateReviewDocument { doc ->
            val nextNumber = (doc.mocks.maxOfOrNull { it.number } ?: 0) + 1
            doc.copy(
                mocks = doc.mocks + GuidedPlanMock(
                    number = nextNumber,
                    day = null,
                    date = null,
                    purpose = "",
                    partAMarks = null,
                    partBMarks = null,
                ),
            )
        }
    }

    private fun removeReviewMock(index: Int) {
        val doc = _state.value.reviewDocument ?: return
        if (index !in doc.mocks.indices) return
        val removed = doc.mocks[index]
        val updated = doc.copy(
            mocks = doc.mocks.filterIndexed { i, _ -> i != index },
            days = doc.days.map { day ->
                if (day.mockNumber == removed.number) day.copy(mockNumber = null) else day
            },
        )
        val validation = GuidedPlanValidator.validate(updated)
        _state.update {
            it.copy(
                step = GuidedPlanStep.REVIEW,
                reviewDocument = updated,
                validationWarnings = validation.warnings,
                validationErrors = validation.errors,
                commitError = null,
            )
        }
        persist()
    }

    private fun backToPaste() {
        _state.update {
            it.copy(
                step = GuidedPlanStep.PASTE,
                committing = false,
                commitError = null,
            )
        }
        persist()
    }

    private fun discardReview() {
        _state.update {
            it.copy(
                step = GuidedPlanStep.FORM,
                pastedReply = "",
                reviewDocument = null,
                parseWarnings = emptyList(),
                parseErrors = emptyList(),
                validationWarnings = emptyList(),
                validationErrors = emptyList(),
                sourceFormat = null,
                parsing = false,
                committing = false,
                commitError = null,
                importedProjectId = null,
                importedPlanId = null,
                importedCreated = false,
                errors = emptyList(),
            )
        }
        persist()
    }

    private fun commitGuidedPlan() {
        val current = _state.value
        val doc = current.reviewDocument
        if (doc == null) {
            _state.update {
                it.copy(
                    step = GuidedPlanStep.REVIEW,
                    commitError = "There is no reviewed plan to import.",
                )
            }
            persist()
            return
        }
        val validation = GuidedPlanValidator.validate(doc)
        if (validation.errors.isNotEmpty()) {
            _state.update {
                it.copy(
                    step = GuidedPlanStep.REVIEW,
                    validationWarnings = validation.warnings,
                    validationErrors = validation.errors,
                    commitError = "Fix the errors before importing.",
                )
            }
            persist()
            return
        }
        val gateway = importer
        if (gateway == null) {
            _state.update {
                it.copy(
                    step = GuidedPlanStep.REVIEW,
                    validationWarnings = validation.warnings,
                    validationErrors = validation.errors,
                    commitError = "Import is unavailable right now.",
                )
            }
            persist()
            return
        }
        if (current.step == GuidedPlanStep.COMMITTING) return
        _state.update {
            it.copy(
                step = GuidedPlanStep.COMMITTING,
                committing = true,
                commitError = null,
                validationWarnings = validation.warnings,
                validationErrors = validation.errors,
            )
        }
        persist()
        viewModelScope.launch {
            val snapshot = _state.value
            val review = GuidedPlanReview(
                intake = snapshot.intake,
                document = doc,
                sourceFormat = snapshot.sourceFormat,
                warnings = (snapshot.parseWarnings + validation.warnings).distinct(),
                promptTemplateId = snapshot.promptTemplateId,
                promptTemplateVersion = snapshot.promptTemplateVersion,
                rawReply = snapshot.pastedReply,
            )
            runCatching { gateway.importGuidedPlan(review) }
                .onSuccess { result ->
                    _state.update {
                        it.copy(
                            step = GuidedPlanStep.IMPORTED,
                            committing = false,
                            commitError = null,
                            importedProjectId = result.projectId,
                            importedPlanId = result.guidedPlanId,
                            importedCreated = result.created,
                        )
                    }
                    runCatching { store.clear() }
                }
                .onFailure { error ->
                    _state.update {
                        it.copy(
                            step = GuidedPlanStep.REVIEW,
                            committing = false,
                            commitError = error.message ?: "Could not import the plan.",
                        )
                    }
                    persist()
                }
        }
    }

    private fun persist() {
        val current = _state.value
        val draft = GuidedPlanDraft(
            intake = current.intake,
            showingPrompt = current.step == GuidedPlanStep.PROMPT,
            prompt = current.prompt.ifBlank { null },
            promptTemplateId = current.promptTemplateId,
            promptTemplateVersion = current.promptTemplateVersion,
            step = current.step,
            pastedReply = current.pastedReply,
            reviewDocument = current.reviewDocument,
            parseWarnings = current.parseWarnings,
            parseErrors = current.parseErrors,
            sourceFormat = current.sourceFormat?.name,
        )
        viewModelScope.launch {
            runCatching { store.save(draft) }
        }
    }

    companion object {
        const val MAX_PASTED_REPLY_CHARS = 250_000
    }
}
