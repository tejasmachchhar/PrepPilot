package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.prefs.TimerState
import com.preppilot.app.data.prefs.TimerStore
import com.preppilot.app.data.repo.NewSession
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.ActivityCategory
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanKind
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.SessionStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StudyViewModel(
    private val repo: PrepRepository,
    private val timerStore: TimerStore,
    private val projectId: Long,
) : ViewModel() {

    private val _busy = MutableStateFlow(false)
    private val _message = MutableStateFlow<String?>(null)
    private val _today = MutableStateFlow(Dates.today())

    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    val message: StateFlow<String?> = _message.asStateFlow()
    val today: StateFlow<java.time.LocalDate> = _today.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val timer: StateFlow<TimerState?> = timerStore.state
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearMessage() {
        _message.value = null
    }

    fun refreshToday() {
        _today.value = Dates.today()
    }

    fun startTimer(
        topicId: Long?,
        activityTypeId: Long?,
        block: DailyPlanBlockEntity? = null,
        label: String = "",
    ) {
        val snap = snapshot.value ?: return
        if (topicId == null) {
            _message.value = "Choose a topic before starting the timer."
            return
        }
        val topic = snap.topic(topicId) ?: return
        val display = label.ifBlank { topic.name }
        viewModelScope.launch {
            runCatching {
                timerStore.start(
                    projectId = projectId,
                    topicId = topicId,
                    activityTypeId = activityTypeId,
                    blockId = block?.id,
                    label = display,
                    plannedMinutes = block?.plannedMinutes ?: 0,
                )
            }.onFailure { _message.value = "Could not start the timer." }
        }
    }

    fun startForBlock(block: DailyPlanBlockEntity) {
        if (block.topicId == null) {
            _message.value = "Link this block to a topic before timing it."
            return
        }
        val snap = snapshot.value ?: return
        val kind = PlanKind.from(block.kind)
        val category = when (kind) {
            PlanKind.LEARNING -> ActivityCategory.LEARNING
            PlanKind.PRACTICE -> ActivityCategory.PRACTICE
            PlanKind.REVISION -> ActivityCategory.REVISION
            PlanKind.TEST -> ActivityCategory.TEST
            PlanKind.OTHER -> ActivityCategory.OTHER
        }
        val activity = snap.activityTypes.firstOrNull { ActivityCategory.from(it.category) == category }
            ?: snap.activityTypes.firstOrNull()
        startTimer(block.topicId, activity?.id, block, block.label)
    }

    fun pauseTimer() {
        viewModelScope.launch { runCatching { timerStore.pause() } }
    }

    fun resumeTimer() {
        viewModelScope.launch { runCatching { timerStore.resume() } }
    }

    fun discardTimer() {
        viewModelScope.launch {
            timerStore.clear()
            _message.value = "Timer discarded. No session was logged."
        }
    }

    fun finishTimer(
        actualMinutes: Int,
        status: SessionStatus,
        notes: String,
        questionsAttempted: Int = 0,
        questionsCorrect: Int = 0,
        questionsIncorrect: Int = 0,
    ) {
        if (_busy.value) return
        val current = timer.value ?: return
        val snap = snapshot.value ?: return
        val topic = snap.topic(current.topicId)
        if (topic == null) {
            _message.value = "The timer's topic no longer exists. Discard the timer and log manually."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                repo.logSession(
                    NewSession(
                        projectId = projectId,
                        subjectId = topic.subjectId,
                        topicId = topic.id,
                        activityTypeId = current.activityTypeId,
                        date = Dates.today(),
                        plannedMinutes = current.plannedMinutes,
                        actualMinutes = if (status == SessionStatus.SKIPPED) 0 else actualMinutes,
                        status = status,
                        notes = notes,
                        questionsAttempted = questionsAttempted,
                        questionsCorrect = questionsCorrect,
                        questionsIncorrect = questionsIncorrect,
                        blockId = current.blockId,
                        source = "TIMER",
                    ),
                )
            }.onSuccess {
                timerStore.clear()
                _message.value = "Session saved: ${Dates.formatMinutes(actualMinutes)} on ${topic.name}."
            }.onFailure { _message.value = it.message ?: "Could not save the session." }
            _busy.value = false
        }
    }

    fun quickLog(
        topicId: Long?,
        activityTypeId: Long?,
        block: DailyPlanBlockEntity?,
        minutes: Int,
        status: SessionStatus,
        notes: String,
        attempted: Int,
        correct: Int,
        incorrect: Int,
    ) {
        if (_busy.value) return
        val snap = snapshot.value ?: return
        if (topicId == null) {
            _message.value = "Choose a topic to log."
            return
        }
        val topic = snap.topic(topicId) ?: return
        if (status != SessionStatus.SKIPPED && minutes <= 0) {
            _message.value = "Enter at least one minute, or mark the session as skipped."
            return
        }
        if (correct > attempted || correct + incorrect > attempted) {
            _message.value = "Correct plus incorrect answers cannot exceed attempted questions."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                repo.logSession(
                    NewSession(
                        projectId = projectId,
                        subjectId = topic.subjectId,
                        topicId = topic.id,
                        activityTypeId = activityTypeId,
                        date = Dates.today(),
                        plannedMinutes = block?.plannedMinutes ?: 0,
                        actualMinutes = if (status == SessionStatus.SKIPPED) 0 else minutes,
                        status = status,
                        notes = notes,
                        questionsAttempted = attempted,
                        questionsCorrect = correct,
                        questionsIncorrect = incorrect,
                        blockId = block?.id,
                        source = "MANUAL",
                    ),
                )
            }.onSuccess {
                _message.value = if (status == SessionStatus.SKIPPED) {
                    "Marked as skipped."
                } else {
                    "Logged ${Dates.formatMinutes(minutes)} on ${topic.name}."
                }
            }.onFailure { _message.value = it.message ?: "Could not log the session." }
            _busy.value = false
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteSession(sessionId) }
                .onSuccess { _message.value = "Session removed from history." }
                .onFailure { _message.value = it.message ?: "Could not delete the session." }
        }
    }
}
