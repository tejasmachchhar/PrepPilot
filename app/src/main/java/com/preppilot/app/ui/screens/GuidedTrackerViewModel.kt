package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.GuidedDayProgressEntity
import com.preppilot.app.data.db.GuidedMockResultEntity
import com.preppilot.app.data.db.GuidedPlanEntity
import com.preppilot.app.data.db.GuidedRevisionCompletionEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.repo.GuidedMockResultInput
import com.preppilot.app.data.repo.GuidedPracticePart
import com.preppilot.app.data.repo.GuidedPracticeTarget
import com.preppilot.app.data.repo.GuidedTrackerRepository
import com.preppilot.app.data.repo.NewSession
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.aiplan.GuidedMcqPart
import com.preppilot.app.domain.aiplan.GuidedMockCounts
import com.preppilot.app.domain.aiplan.GuidedMockManualResult
import com.preppilot.app.domain.aiplan.GuidedMockScoring
import com.preppilot.app.domain.aiplan.GuidedMockScoringMode
import com.preppilot.app.domain.aiplan.GuidedMockScoringResult
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.domain.aiplan.GuidedPlanMock
import com.preppilot.app.domain.aiplan.GuidedPlanPattern
import com.preppilot.app.domain.aiplan.GuidedPlanTracker
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
import com.preppilot.app.domain.aiplan.GuidedTrackerCodec
import com.preppilot.app.domain.aiplan.GuidedTrackerMockResult
import com.preppilot.app.domain.aiplan.GuidedTrackerMockScore
import com.preppilot.app.domain.aiplan.GuidedTrackerProgress
import com.preppilot.app.domain.aiplan.GuidedTrackerRevisionCompletion
import com.preppilot.app.domain.aiplan.GuidedTrackerSession
import com.preppilot.app.domain.aiplan.GuidedTrackerState
import com.preppilot.app.domain.aiplan.GuidedTrackerTopic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.time.LocalDate

data class GuidedPracticeSheetState(
    val dayNumber: Int,
    val part: GuidedPracticePart,
    val resolving: Boolean = true,
    val resolveError: String? = null,
    val target: GuidedPracticeTarget? = null,
    val date: LocalDate = Dates.today(),
    val minutes: String = "",
    val attempted: String = "0",
    val correct: String = "0",
    val incorrect: String = "0",
    val notes: String = "",
    val errors: List<String> = emptyList(),
    val saving: Boolean = false,
    val clientId: String = "",
) {
    val partLabel: String
        get() = if (part == GuidedPracticePart.PART_A) "Part A" else "Technical"
}

data class GuidedMockSheetState(
    val mockNumber: Int,
    val plannedMock: GuidedPlanMock?,
    val pattern: GuidedPlanPattern,
    val mode: GuidedMockScoringMode,
    val manualReason: String?,
    val partAName: String,
    val partBName: String,
    val partAQuestions: Int?,
    val partBQuestions: Int?,
    val partAMaxMarks: Double?,
    val partBMaxMarks: Double?,
    val partAQualifyingMarks: Double?,
    val partBQualifyingMarks: Double?,
    val partATargetMin: Double?,
    val partATargetMax: Double?,
    val partBTargetMin: Double?,
    val partBTargetMax: Double?,
    val totalMaxMarks: Double?,
    val partACorrect: String = "0",
    val partAIncorrect: String = "0",
    val partBCorrect: String = "0",
    val partBIncorrect: String = "0",
    val partAMarks: String = "",
    val partBMarks: String = "",
    val date: LocalDate = Dates.today(),
    val notes: String = "",
    val errors: List<String> = emptyList(),
    val saving: Boolean = false,
    val isEdit: Boolean = false,
    val computed: GuidedMockScoringResult? = null,
    val computedManual: GuidedMockManualResult? = null,
)

data class GuidedTrackerUiState(
    val ready: Boolean = false,
    val projectId: Long = 0,
    val today: LocalDate = Dates.today(),
    val document: GuidedPlanDocument? = null,
    val planMissing: Boolean = false,
    val tracker: GuidedTrackerState? = null,
    val daySheetNumber: Int? = null,
    val practiceSheet: GuidedPracticeSheetState? = null,
    val mockSheet: GuidedMockSheetState? = null,
    val pendingDeleteMockNumber: Int? = null,
    val deletingMock: Boolean = false,
    val message: String? = null,
)

/**
 * Drives the guided plan tracker. All day ticks, checklist changes, revision
 * decisions and mock results are explicit user actions; logging a practice
 * session never ticks a task automatically.
 */
class GuidedTrackerViewModel(
    private val repository: GuidedTrackerRepository,
    private val projectId: Long,
    private val todayProvider: () -> LocalDate = Dates::today,
    private val clientIdProvider: () -> String = { UUID.randomUUID().toString() },
) : ViewModel() {

    private val _state = MutableStateFlow(
        GuidedTrackerUiState(
            projectId = projectId,
            today = todayProvider(),
        ),
    )
    val state: StateFlow<GuidedTrackerUiState> = _state.asStateFlow()

    private val inFlight = mutableSetOf<String>()
    private var lastBundle: DataBundle? = null
    private var lastSessions: List<StudySessionEntity> = emptyList()

    init {
        observeData()
    }

    private fun observeData() {
        viewModelScope.launch {
            val base = combine(
                repository.observeGuidedPlan(projectId),
                repository.observeGuidedDayProgress(projectId),
                repository.observeGuidedRevisionCompletions(projectId),
                repository.observeGuidedMockResults(projectId),
            ) { plan, progress, revisions, results ->
                arrayOf(plan, progress, revisions, results)
            }
            val withCatalog = combine(
                base,
                repository.observeTopics(projectId),
                repository.observeSubjects(projectId),
            ) { values, topics, subjects ->
                @Suppress("UNCHECKED_CAST")
                DataBundle(
                    plan = values[0] as GuidedPlanEntity?,
                    progress = values[1] as List<GuidedDayProgressEntity>,
                    revisions = values[2] as List<GuidedRevisionCompletionEntity>,
                    results = values[3] as List<GuidedMockResultEntity>,
                    topics = topics,
                    subjects = subjects,
                )
            }
            combine(withCatalog, repository.observeSessions(projectId)) { bundle, sessions ->
                bundle to sessions
            }.collect { (bundle, sessions) ->
                applyData(bundle, sessions)
            }
        }
    }

    private data class DataBundle(
        val plan: GuidedPlanEntity?,
        val progress: List<GuidedDayProgressEntity>,
        val revisions: List<GuidedRevisionCompletionEntity>,
        val results: List<GuidedMockResultEntity>,
        val topics: List<TopicEntity>,
        val subjects: List<SubjectEntity>,
    )

    private fun applyData(bundle: DataBundle, sessions: List<StudySessionEntity>) {
        lastBundle = bundle
        lastSessions = sessions
        val today = todayProvider()
        val plan = bundle.plan
        val document = plan?.let { GuidedPlanDocumentCodec.decode(it.documentJson) }
        if (plan == null || document == null) {
            _state.update {
                it.copy(
                    ready = true,
                    today = today,
                    document = null,
                    planMissing = true,
                    tracker = null,
                )
            }
            return
        }
        val subjectsById = bundle.subjects.associateBy { it.id }
        val trackerTopics = bundle.topics
            .filter { it.deletedAt == null }
            .map { topic ->
                val subject = subjectsById[topic.subjectId]
                GuidedTrackerTopic(
                    id = topic.id,
                    name = topic.name,
                    importedKey = topic.importedKey,
                    subjectId = topic.subjectId,
                    subjectName = subject?.name.orEmpty(),
                    subjectImportedKey = subject?.importedKey,
                    createdAt = topic.createdAt,
                )
            }
        val trackerProgress = bundle.progress.map {
            GuidedTrackerProgress(
                dayNumber = it.dayNumber,
                technicalDone = it.technicalDone,
                technicalDoneOn = it.technicalDoneOn,
                partADone = it.partADone,
                partADoneOn = it.partADoneOn,
                checklistJson = it.checklistJson,
            )
        }
        val trackerRevisions = bundle.revisions.map {
            GuidedTrackerRevisionCompletion(
                sourceDayNumber = it.sourceDayNumber,
                cycleIndex = it.cycleIndex,
                status = it.status,
                completedOn = it.completedOn,
            )
        }
        val trackerResults = bundle.results.map { result ->
            GuidedTrackerMockResult(
                mockNumber = result.mockNumber,
                scores = GuidedTrackerCodec.decodeScores(result.scoresJson),
                partAMarks = result.partAMarks,
                partBMarks = result.partBMarks,
                totalMarks = result.totalMarks,
                takenOn = result.takenOn,
                notes = result.notes,
                linkedMockId = result.linkedMockId,
                createdAt = result.createdAt,
                updatedAt = result.updatedAt,
            )
        }
        val trackerSessions = sessions.map { session ->
            GuidedTrackerSession(
                id = session.id,
                date = session.date,
                topicId = session.topicId,
                subjectId = session.subjectId,
                actualMinutes = session.actualMinutes,
                questionsAttempted = session.questionsAttempted,
                questionsCorrect = session.questionsCorrect,
                questionsIncorrect = session.questionsIncorrect,
            )
        }
        val tracker = GuidedPlanTracker.evaluate(
            document = document,
            today = today,
            progress = trackerProgress,
            revisionCompletions = trackerRevisions,
            sessions = trackerSessions,
            topics = trackerTopics,
            mockResults = trackerResults,
        )
        _state.update {
            it.copy(
                ready = true,
                today = today,
                document = document,
                planMissing = false,
                tracker = tracker,
            )
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun refreshToday() {
        val today = todayProvider()
        _state.update { it.copy(today = today) }
        val bundle = lastBundle ?: return
        applyData(bundle, lastSessions)
    }

    // ------------------------------------------------------------- day ticks
    fun setTechnicalDone(dayNumber: Int, done: Boolean) {
        val key = "tech:$dayNumber"
        if (!claim(key)) return
        viewModelScope.launch {
            runCatching {
                repository.setGuidedTechnicalDone(projectId, dayNumber, done, todayProvider())
            }.onFailure { error ->
                _state.update { it.copy(message = error.message ?: "Could not update day progress.") }
            }.also { release(key) }
        }
    }

    fun setPartADone(dayNumber: Int, done: Boolean) {
        val key = "parta:$dayNumber"
        if (!claim(key)) return
        viewModelScope.launch {
            runCatching {
                repository.setGuidedPartADone(projectId, dayNumber, done, todayProvider())
            }.onFailure { error ->
                _state.update { it.copy(message = error.message ?: "Could not update day progress.") }
            }.also { release(key) }
        }
    }

    fun setChecklistItem(dayNumber: Int, index: Int, checked: Boolean, checklistSize: Int) {
        val key = "check:$dayNumber:$index"
        if (!claim(key)) return
        viewModelScope.launch {
            runCatching {
                repository.setGuidedChecklistItem(
                    projectId,
                    dayNumber,
                    index,
                    checked,
                    checklistSize,
                )
            }.onFailure { error ->
                _state.update { it.copy(message = error.message ?: "Could not update checklist.") }
            }.also { release(key) }
        }
    }

    // --------------------------------------------------------------- revision
    fun markRevision(sourceDayNumber: Int, cycleIndex: Int, status: GuidedRevisionStatus) {
        val key = "rev:$sourceDayNumber:$cycleIndex"
        if (!claim(key)) return
        viewModelScope.launch {
            runCatching {
                repository.markGuidedRevision(
                    projectId,
                    sourceDayNumber,
                    cycleIndex,
                    status,
                    todayProvider(),
                )
            }.onFailure { error ->
                _state.update { it.copy(message = error.message ?: "Could not update revision.") }
            }.also { release(key) }
        }
    }

    fun clearRevision(sourceDayNumber: Int, cycleIndex: Int) {
        val key = "rev:$sourceDayNumber:$cycleIndex"
        if (!claim(key)) return
        viewModelScope.launch {
            runCatching {
                repository.clearGuidedRevision(projectId, sourceDayNumber, cycleIndex)
            }.onFailure { error ->
                _state.update { it.copy(message = error.message ?: "Could not update revision.") }
            }.also { release(key) }
        }
    }

    // -------------------------------------------------------------- day sheet
    fun openDaySheet(dayNumber: Int) {
        _state.update { it.copy(daySheetNumber = dayNumber) }
    }

    fun closeDaySheet() {
        _state.update { it.copy(daySheetNumber = null) }
    }

    // ---------------------------------------------------------- practice sheet
    fun openPracticeSheet(dayNumber: Int, part: GuidedPracticePart) {
        val current = _state.value
        if (current.practiceSheet?.saving == true) return
        val tracker = current.tracker ?: return
        val day = tracker.day(dayNumber) ?: return
        val target = when (part) {
            GuidedPracticePart.TECHNICAL -> day.technicalMcqTarget
            GuidedPracticePart.PART_A -> day.partAMcqTarget
        }
        val sheet = GuidedPracticeSheetState(
            dayNumber = dayNumber,
            part = part,
            date = todayProvider(),
            notes = "Guided plan Day $dayNumber – ${if (part == GuidedPracticePart.PART_A) "Part A" else "Technical"}",
            clientId = clientIdProvider(),
        )
        _state.update { it.copy(practiceSheet = sheet) }
        resolvePracticeTarget(sheet)
        // target unused in sheet; the day card shows it directly.
        if (target != null) Unit
    }

    fun openRevisionPracticeSheet(sourceDayNumber: Int) {
        openPracticeSheet(sourceDayNumber, GuidedPracticePart.TECHNICAL)
    }

    fun retryResolvePracticeTarget() {
        val sheet = _state.value.practiceSheet ?: return
        if (sheet.saving) return
        val retry = sheet.copy(resolving = true, resolveError = null)
        _state.update { it.copy(practiceSheet = retry) }
        resolvePracticeTarget(retry)
    }

    private fun resolvePracticeTarget(sheet: GuidedPracticeSheetState) {
        viewModelScope.launch {
            val result = runCatching {
                repository.resolveGuidedPracticeTarget(projectId, sheet.dayNumber, sheet.part)
            }
            val current = _state.value.practiceSheet
            if (current == null || current.dayNumber != sheet.dayNumber || current.part != sheet.part) {
                return@launch
            }
            result.onSuccess { target ->
                _state.update { state ->
                    val active = state.practiceSheet
                    if (active == null || active.dayNumber != sheet.dayNumber || active.part != sheet.part) {
                        state
                    } else {
                        state.copy(
                            practiceSheet = active.copy(
                                resolving = false,
                                resolveError = null,
                                target = target,
                            ),
                        )
                    }
                }
            }.onFailure { error ->
                _state.update { state ->
                    val active = state.practiceSheet
                    if (active == null || active.dayNumber != sheet.dayNumber || active.part != sheet.part) {
                        state
                    } else {
                        state.copy(
                            practiceSheet = active.copy(
                                resolving = false,
                                resolveError = error.message ?: "Could not prepare a topic for this practice.",
                            ),
                        )
                    }
                }
            }
        }
    }

    fun closePracticeSheet() {
        if (_state.value.practiceSheet?.saving == true) return
        _state.update { it.copy(practiceSheet = null) }
    }

    fun onPracticeEvent(event: GuidedPracticeEvent) {
        val sheet = _state.value.practiceSheet ?: return
        if (sheet.saving) return
        val updated = when (event) {
            is GuidedPracticeEvent.DateChanged -> sheet.copy(date = event.date, errors = emptyList())
            is GuidedPracticeEvent.MinutesChanged -> sheet.copy(minutes = event.value, errors = emptyList())
            is GuidedPracticeEvent.AttemptedChanged -> sheet.copy(attempted = event.value, errors = emptyList())
            is GuidedPracticeEvent.CorrectChanged -> sheet.copy(correct = event.value, errors = emptyList())
            is GuidedPracticeEvent.IncorrectChanged -> sheet.copy(incorrect = event.value, errors = emptyList())
            is GuidedPracticeEvent.NotesChanged -> sheet.copy(notes = event.value, errors = emptyList())
            GuidedPracticeEvent.Save -> return savePracticeSheet()
        }
        _state.update { it.copy(practiceSheet = updated) }
    }

    private fun savePracticeSheet() {
        val sheet = _state.value.practiceSheet ?: return
        if (sheet.saving) return
        val target = sheet.target
        if (sheet.resolving) {
            updatePracticeErrors(listOf("Preparing the topic…"))
            return
        }
        if (sheet.resolveError != null || target == null) {
            updatePracticeErrors(listOf(sheet.resolveError ?: "No topic is ready for this practice."))
            return
        }
        val errors = validatePracticeInputs(sheet)
        if (errors.isNotEmpty()) {
            updatePracticeErrors(errors)
            return
        }
        val minutes = sheet.minutes.trim().toInt()
        val attempted = sheet.attempted.trim().toIntOrNull() ?: 0
        val correct = sheet.correct.trim().toIntOrNull() ?: 0
        val incorrect = sheet.incorrect.trim().toIntOrNull() ?: 0
        _state.update { state ->
            state.copy(practiceSheet = state.practiceSheet?.copy(saving = true, errors = emptyList()))
        }
        viewModelScope.launch {
            runCatching {
                repository.logSession(
                    NewSession(
                        projectId = projectId,
                        subjectId = target.subjectId,
                        topicId = target.topicId,
                        date = sheet.date,
                        plannedMinutes = 0,
                        actualMinutes = minutes,
                        notes = sheet.notes.trim(),
                        questionsAttempted = attempted,
                        questionsCorrect = correct,
                        questionsIncorrect = incorrect,
                        source = "MANUAL",
                        clientId = sheet.clientId,
                    ),
                )
            }.onSuccess {
                _state.update { state ->
                    state.copy(
                        practiceSheet = null,
                        message = "Practice logged",
                    )
                }
            }.onFailure { error ->
                _state.update { state ->
                    val active = state.practiceSheet
                    if (active == null || active.clientId != sheet.clientId) {
                        state
                    } else {
                        state.copy(
                            practiceSheet = active.copy(
                                saving = false,
                                errors = listOf(error.message ?: "Could not log practice."),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun updatePracticeErrors(errors: List<String>) {
        _state.update { state ->
            state.copy(practiceSheet = state.practiceSheet?.copy(errors = errors))
        }
    }

    private fun validatePracticeInputs(sheet: GuidedPracticeSheetState): List<String> {
        val errors = mutableListOf<String>()
        val minutesText = sheet.minutes.trim()
        val minutes = minutesText.toIntOrNull()
        when {
            minutesText.isEmpty() -> errors += "Enter minutes studied."
            minutes == null -> errors += "Minutes must be a whole number."
            minutes <= 0 -> errors += "Minutes studied must be greater than 0."
            minutes > 1440 -> errors += "Minutes studied must be between 0 and 24 hours."
        }
        val attemptedText = sheet.attempted.trim().ifEmpty { "0" }
        val correctText = sheet.correct.trim().ifEmpty { "0" }
        val incorrectText = sheet.incorrect.trim().ifEmpty { "0" }
        val attempted = attemptedText.toIntOrNull()
        val correct = correctText.toIntOrNull()
        val incorrect = incorrectText.toIntOrNull()
        if (attempted == null) errors += "Questions attempted must be a whole number."
        if (correct == null) errors += "Correct answers must be a whole number."
        if (incorrect == null) errors += "Incorrect answers must be a whole number."
        if (attempted != null && attempted < 0) errors += "Question counts cannot be negative."
        if (correct != null && correct < 0) errors += "Question counts cannot be negative."
        if (incorrect != null && incorrect < 0) errors += "Question counts cannot be negative."
        if (attempted != null && correct != null && incorrect != null &&
            attempted >= 0 && correct >= 0 && incorrect >= 0
        ) {
            if (correct > attempted) errors += "Correct answers cannot exceed attempted questions."
            if (correct + incorrect > attempted) {
                errors += "Correct + incorrect cannot exceed attempted questions."
            }
        }
        return errors.distinct()
    }

    // -------------------------------------------------------------- mock sheet
    fun openMockSheet(mockNumber: Int) {
        val current = _state.value
        if (current.mockSheet?.saving == true) return
        val tracker = current.tracker ?: return
        val document = current.document ?: return
        val planned = document.mocks.firstOrNull { it.number == mockNumber }
        val existing = tracker.mocks.items.firstOrNull { it.number == mockNumber }?.result
        val pattern = document.pattern
        val availability = GuidedMockScoring.availability(pattern)
        val pair = GuidedMockScoring.identifyParts(pattern.parts)
        val partA = availability.partA ?: pair?.first
        val partB = availability.partB ?: pair?.second
        val mode = if (availability.usable) GuidedMockScoringMode.COUNTS else GuidedMockScoringMode.MANUAL
        val base = GuidedMockSheetState(
            mockNumber = mockNumber,
            plannedMock = planned,
            pattern = pattern,
            mode = mode,
            manualReason = if (mode == GuidedMockScoringMode.MANUAL) availability.reason else null,
            partAName = partA?.name?.trim()?.ifBlank { "Part A" } ?: "Part A",
            partBName = partB?.name?.trim()?.ifBlank { "Part B" } ?: "Part B",
            partAQuestions = partA?.questions,
            partBQuestions = partB?.questions,
            partAMaxMarks = partA?.marks,
            partBMaxMarks = partB?.marks,
            partAQualifyingMarks = qualifyingMarks(partA),
            partBQualifyingMarks = qualifyingMarks(partB),
            partATargetMin = partA?.targetMinMarks,
            partATargetMax = partA?.targetMaxMarks,
            partBTargetMin = partB?.targetMinMarks,
            partBTargetMax = partB?.targetMaxMarks,
            totalMaxMarks = pattern.totalMarks?.takeIf { it > 0.0 }
                ?: pair?.let { (a, b) -> listOfNotNull(a.marks, b.marks).takeIf { it.size == 2 }?.sum() },
            date = existing?.takenOn ?: todayProvider(),
            notes = existing?.notes.orEmpty(),
            isEdit = existing != null,
        )
        var sheet = base
        if (existing != null) {
            val scores = existing.scores
            val scoreA = scores.firstOrNull {
                GuidedMockScoring.roleOf(
                    com.preppilot.app.domain.aiplan.GuidedPlanPart(id = it.partId, name = it.name),
                ) == com.preppilot.app.domain.aiplan.GuidedMockPartRole.PART_A
            } ?: scores.getOrNull(0)
            val scoreB = scores.firstOrNull {
                GuidedMockScoring.roleOf(
                    com.preppilot.app.domain.aiplan.GuidedPlanPart(id = it.partId, name = it.name),
                ) == com.preppilot.app.domain.aiplan.GuidedMockPartRole.PART_B
            } ?: scores.getOrNull(1)
            sheet = if (mode == GuidedMockScoringMode.COUNTS && existing.hasCounts) {
                sheet.copy(
                    partACorrect = (scoreA?.correct ?: 0).toString(),
                    partAIncorrect = (scoreA?.incorrect ?: 0).toString(),
                    partBCorrect = (scoreB?.correct ?: 0).toString(),
                    partBIncorrect = (scoreB?.incorrect ?: 0).toString(),
                )
            } else {
                sheet.copy(
                    mode = if (mode == GuidedMockScoringMode.COUNTS) mode else GuidedMockScoringMode.MANUAL,
                    partAMarks = (existing.partAMarks ?: scoreA?.marks)?.let(::formatInputNumber).orEmpty(),
                    partBMarks = (existing.partBMarks ?: scoreB?.marks)?.let(::formatInputNumber).orEmpty(),
                )
            }
        }
        sheet = recomputeMockSheet(sheet)
        _state.update { it.copy(mockSheet = sheet, pendingDeleteMockNumber = null) }
    }

    fun closeMockSheet() {
        if (_state.value.mockSheet?.saving == true) return
        _state.update { it.copy(mockSheet = null, pendingDeleteMockNumber = null) }
    }

    fun onMockEvent(event: GuidedMockEvent) {
        val sheet = _state.value.mockSheet ?: return
        if (sheet.saving) return
        val updated = when (event) {
            is GuidedMockEvent.PartACorrectChanged -> sheet.copy(partACorrect = event.value)
            is GuidedMockEvent.PartAIncorrectChanged -> sheet.copy(partAIncorrect = event.value)
            is GuidedMockEvent.PartBCorrectChanged -> sheet.copy(partBCorrect = event.value)
            is GuidedMockEvent.PartBIncorrectChanged -> sheet.copy(partBIncorrect = event.value)
            is GuidedMockEvent.PartAMarksChanged -> sheet.copy(partAMarks = event.value)
            is GuidedMockEvent.PartBMarksChanged -> sheet.copy(partBMarks = event.value)
            is GuidedMockEvent.DateChanged -> sheet.copy(date = event.date)
            is GuidedMockEvent.NotesChanged -> sheet.copy(notes = event.value)
            GuidedMockEvent.Save -> return saveMockSheet()
        }
        val cleared = updated.copy(errors = emptyList())
        _state.update { it.copy(mockSheet = recomputeMockSheet(cleared)) }
    }

    private fun recomputeMockSheet(sheet: GuidedMockSheetState): GuidedMockSheetState {
        return if (sheet.mode == GuidedMockScoringMode.COUNTS) {
            val parsed = parseCounts(sheet)
            if (parsed == null) {
                sheet.copy(computed = null, computedManual = null)
            } else {
                val result = GuidedMockScoring.evaluate(
                    sheet.pattern,
                    GuidedMockCounts(parsed[0], parsed[1]),
                    GuidedMockCounts(parsed[2], parsed[3]),
                )
                sheet.copy(computed = result, computedManual = null)
            }
        } else {
            val manual = GuidedMockScoring.evaluateManual(
                sheet.pattern,
                sheet.partAMarks.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
                sheet.partBMarks.trim().takeIf { it.isNotEmpty() }?.toDoubleOrNull(),
            )
            sheet.copy(computed = null, computedManual = manual)
        }
    }

    private fun parseCounts(sheet: GuidedMockSheetState): List<Int>? {
        val a = sheet.partACorrect.trim().toIntOrNull() ?: return null
        val b = sheet.partAIncorrect.trim().toIntOrNull() ?: return null
        val c = sheet.partBCorrect.trim().toIntOrNull() ?: return null
        val d = sheet.partBIncorrect.trim().toIntOrNull() ?: return null
        return listOf(a, b, c, d)
    }

    private fun saveMockSheet() {
        val sheet = _state.value.mockSheet ?: return
        if (sheet.saving) return
        val errors = validateMockSheet(sheet)
        if (errors.isNotEmpty()) {
            _state.update { state ->
                state.copy(mockSheet = state.mockSheet?.copy(errors = errors))
            }
            return
        }
        val input = if (sheet.mode == GuidedMockScoringMode.COUNTS) {
            val parsed = parseCounts(sheet)!!
            GuidedMockResultInput(
                partACounts = GuidedMockCounts(parsed[0], parsed[1]),
                partBCounts = GuidedMockCounts(parsed[2], parsed[3]),
                takenOn = sheet.date,
                notes = sheet.notes.trim(),
            )
        } else {
            GuidedMockResultInput(
                partAMarks = sheet.partAMarks.trim().toDouble(),
                partBMarks = sheet.partBMarks.trim().toDouble(),
                takenOn = sheet.date,
                notes = sheet.notes.trim(),
            )
        }
        _state.update { state ->
            state.copy(mockSheet = state.mockSheet?.copy(saving = true, errors = emptyList()))
        }
        viewModelScope.launch {
            runCatching {
                repository.saveGuidedMockResult(projectId, sheet.mockNumber, input)
            }.onSuccess {
                _state.update { state ->
                    state.copy(
                        mockSheet = null,
                        pendingDeleteMockNumber = null,
                        message = "Mock result saved",
                    )
                }
            }.onFailure { error ->
                _state.update { state ->
                    val active = state.mockSheet
                    if (active == null || active.mockNumber != sheet.mockNumber) {
                        state
                    } else {
                        state.copy(
                            mockSheet = active.copy(
                                saving = false,
                                errors = listOf(error.message ?: "Could not save mock result."),
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun validateMockSheet(sheet: GuidedMockSheetState): List<String> {
        val errors = mutableListOf<String>()
        if (sheet.mode == GuidedMockScoringMode.COUNTS) {
            val names = listOf(
                "Part A correct" to sheet.partACorrect,
                "Part A incorrect" to sheet.partAIncorrect,
                "Part B correct" to sheet.partBCorrect,
                "Part B incorrect" to sheet.partBIncorrect,
            )
            var parsedOk = true
            names.forEach { (label, value) ->
                val parsed = value.trim().toIntOrNull()
                if (parsed == null) {
                    errors += "$label must be a whole number."
                    parsedOk = false
                } else if (parsed < 0) {
                    errors += "$label cannot be negative."
                    parsedOk = false
                }
            }
            if (parsedOk) {
                val parsed = parseCounts(sheet)!!
                val result = GuidedMockScoring.evaluate(
                    sheet.pattern,
                    GuidedMockCounts(parsed[0], parsed[1]),
                    GuidedMockCounts(parsed[2], parsed[3]),
                )
                result.errors.forEach { errors += it.message }
            }
        } else {
            val a = sheet.partAMarks.trim()
            val b = sheet.partBMarks.trim()
            if (a.isEmpty()) errors += "Part A marks are required."
            if (b.isEmpty()) errors += "Part B marks are required."
            val da = a.toDoubleOrNull()
            val db = b.toDoubleOrNull()
            if (a.isNotEmpty() && da == null) errors += "Part A marks must be a valid number."
            if (b.isNotEmpty() && db == null) errors += "Part B marks must be a valid number."
            if (da != null || db != null) {
                val manual = GuidedMockScoring.evaluateManual(sheet.pattern, da, db)
                manual.errors.forEach { error ->
                    if (error.message !in errors) errors += error.message
                }
            }
        }
        return errors.distinct()
    }

    // ------------------------------------------------------------ mock delete
    fun requestDeleteMock(mockNumber: Int) {
        if (_state.value.deletingMock) return
        _state.update { it.copy(pendingDeleteMockNumber = mockNumber) }
    }

    fun cancelDeleteMock() {
        if (_state.value.deletingMock) return
        _state.update { it.copy(pendingDeleteMockNumber = null) }
    }

    fun confirmDeleteMock() {
        val mockNumber = _state.value.pendingDeleteMockNumber ?: return
        if (_state.value.deletingMock) return
        _state.update { it.copy(deletingMock = true) }
        viewModelScope.launch {
            runCatching {
                repository.deleteGuidedMockResult(projectId, mockNumber)
            }.onSuccess {
                _state.update { state ->
                    val sheet = state.mockSheet
                    state.copy(
                        deletingMock = false,
                        pendingDeleteMockNumber = null,
                        mockSheet = if (sheet?.mockNumber == mockNumber) null else sheet,
                        message = "Mock result deleted",
                    )
                }
            }.onFailure { error ->
                _state.update { state ->
                    state.copy(
                        deletingMock = false,
                        pendingDeleteMockNumber = null,
                        message = error.message ?: "Could not delete mock result.",
                    )
                }
            }
        }
    }

    private fun claim(key: String): Boolean {
        synchronized(inFlight) {
            if (key in inFlight) return false
            inFlight += key
            return true
        }
    }

    private fun release(key: String) {
        synchronized(inFlight) {
            inFlight -= key
        }
    }

    private fun qualifyingMarks(part: com.preppilot.app.domain.aiplan.GuidedPlanPart?): Double? {
        if (part == null) return null
        part.qualifyingMarks?.let { return it }
        val percent = part.qualifyingPercent
        val marks = part.marks
        if (percent != null && marks != null) return percent / 100.0 * marks
        return null
    }

    private fun formatInputNumber(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
}

sealed interface GuidedPracticeEvent {
    data class DateChanged(val date: LocalDate) : GuidedPracticeEvent
    data class MinutesChanged(val value: String) : GuidedPracticeEvent
    data class AttemptedChanged(val value: String) : GuidedPracticeEvent
    data class CorrectChanged(val value: String) : GuidedPracticeEvent
    data class IncorrectChanged(val value: String) : GuidedPracticeEvent
    data class NotesChanged(val value: String) : GuidedPracticeEvent
    object Save : GuidedPracticeEvent
}

sealed interface GuidedMockEvent {
    data class PartACorrectChanged(val value: String) : GuidedMockEvent
    data class PartAIncorrectChanged(val value: String) : GuidedMockEvent
    data class PartBCorrectChanged(val value: String) : GuidedMockEvent
    data class PartBIncorrectChanged(val value: String) : GuidedMockEvent
    data class PartAMarksChanged(val value: String) : GuidedMockEvent
    data class PartBMarksChanged(val value: String) : GuidedMockEvent
    data class DateChanged(val date: LocalDate) : GuidedMockEvent
    data class NotesChanged(val value: String) : GuidedMockEvent
    object Save : GuidedMockEvent
}
