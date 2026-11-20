package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.ErrorLogEntity
import com.preppilot.app.data.db.MockTestEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.ErrorStatus
import com.preppilot.app.domain.ProjectSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

data class MockDraft(
    val id: Long = 0,
    val name: String = "",
    val date: LocalDate = Dates.today(),
    val testType: String = "Full mock",
    val phaseId: Long? = null,
    val totalQuestions: String = "0",
    val correct: String = "0",
    val incorrect: String = "0",
    val unattempted: String = "0",
    val maxMarks: String = "100",
    val marksPerCorrect: String = "1",
    val negativeMarking: String = "0",
    val durationMinutes: String = "0",
    val percentile: String = "",
    val rank: String = "",
    val notes: String = "",
)

data class ErrorDraft(
    val id: Long = 0,
    val date: LocalDate = Dates.today(),
    val topicId: Long? = null,
    val questionsMissed: String = "1",
    val cause: String = "Conceptual misunderstanding",
    val action: String = "",
    val status: ErrorStatus = ErrorStatus.OPEN,
    val retestDate: LocalDate? = null,
    val notes: String = "",
)

class InsightsViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearMessage() {
        _message.value = null
    }

    fun saveMock(draft: MockDraft) {
        val current = snapshot.value?.mocks?.firstOrNull { it.id == draft.id }
        val correct = draft.correct.toIntOrNull() ?: 0
        val incorrect = draft.incorrect.toIntOrNull() ?: 0
        val unattempted = draft.unattempted.toIntOrNull() ?: 0
        val total = draft.totalQuestions.toIntOrNull() ?: 0
        val maxMarks = draft.maxMarks.toDoubleOrNull() ?: 0.0
        val marksPerCorrect = draft.marksPerCorrect.toDoubleOrNull() ?: 1.0
        val negative = draft.negativeMarking.toDoubleOrNull() ?: 0.0
        if (draft.name.isBlank()) {
            _message.value = "Give the mock test a name."
            return
        }
        if (total > 0 && correct + incorrect + unattempted != total) {
            _message.value = "Correct + incorrect + unattempted must equal the total questions."
            return
        }
        if (maxMarks <= 0 || marksPerCorrect <= 0 || negative < 0) {
            _message.value = "Check the marking scheme. Maximum marks and marks per correct must be above zero."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.saveMock(
                    MockTestEntity(
                        id = draft.id,
                        projectId = projectId,
                        phaseId = draft.phaseId,
                        name = draft.name.trim(),
                        date = Dates.format(draft.date),
                        testType = draft.testType.trim().ifBlank { "Full mock" },
                        totalQuestions = total,
                        correct = correct,
                        incorrect = incorrect,
                        unattempted = unattempted,
                        maxMarks = maxMarks,
                        marksPerCorrect = marksPerCorrect,
                        negativeMarking = negative,
                        durationMinutes = draft.durationMinutes.toIntOrNull() ?: 0,
                        percentile = draft.percentile.toDoubleOrNull()?.takeIf { it in 0.0..100.0 },
                        rank = draft.rank.toIntOrNull()?.takeIf { it > 0 },
                        notes = draft.notes.trim(),
                        createdAt = current?.createdAt ?: System.currentTimeMillis(),
                    ),
                    emptyList(),
                )
            }.onSuccess { _message.value = "Mock test saved." }
                .onFailure { _message.value = it.message ?: "Could not save the mock test." }
        }
    }

    fun deleteMock(id: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteMock(id) }
                .onSuccess { _message.value = "Mock test deleted." }
                .onFailure { _message.value = it.message ?: "Could not delete the mock test." }
        }
    }

    fun saveError(draft: ErrorDraft) {
        val current = snapshot.value?.errors?.firstOrNull { it.id == draft.id }
        val missed = draft.questionsMissed.toIntOrNull() ?: 0
        if (missed < 1) {
            _message.value = "Questions missed must be at least 1."
            return
        }
        val topic = snapshot.value?.topic(draft.topicId)
        viewModelScope.launch {
            runCatching {
                repo.saveError(
                    ErrorLogEntity(
                        id = draft.id,
                        projectId = projectId,
                        subjectId = topic?.subjectId,
                        topicId = topic?.id,
                        date = Dates.format(draft.date),
                        questionsMissed = missed,
                        causeCategory = draft.cause,
                        correctiveAction = draft.action.trim(),
                        status = draft.status.name,
                        plannedRetestDate = draft.retestDate?.let { Dates.format(it) },
                        retestResult = current?.retestResult,
                        notes = draft.notes.trim(),
                        createdAt = current?.createdAt ?: System.currentTimeMillis(),
                    ),
                )
            }.onSuccess { _message.value = "Error logged." }
                .onFailure { _message.value = it.message ?: "Could not save the error." }
        }
    }

    fun updateErrorStatus(error: ErrorLogEntity, status: ErrorStatus) {
        viewModelScope.launch {
            runCatching { repo.saveError(error.copy(status = status.name)) }
                .onFailure { _message.value = it.message ?: "Could not update the error." }
        }
    }

    fun deleteError(id: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteError(id) }
                .onSuccess { _message.value = "Error entry deleted." }
                .onFailure { _message.value = it.message ?: "Could not delete the error entry." }
        }
    }
}
