package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.BlockStatus
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanKind
import com.preppilot.app.domain.ProjectSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class PlannerViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _anchor = MutableStateFlow(Dates.today())
    private val _busy = MutableStateFlow(false)
    private val _message = MutableStateFlow<String?>(null)

    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    val message: StateFlow<String?> = _message.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val weekStart: StateFlow<LocalDate> = combine(snapshot, _anchor) { snap, anchor ->
        Dates.weekStart(anchor, snap?.settings?.weekStartDay ?: 1)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Dates.weekStart(Dates.today()))

    fun clearMessage() {
        _message.value = null
    }

    fun shiftWeek(by: Long) {
        _anchor.value = weekStart.value.plusWeeks(by)
    }

    fun goToToday() {
        _anchor.value = Dates.today()
    }

    fun jumpToWeek(date: LocalDate) {
        _anchor.value = date
    }

    fun generatePlan() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            val from = if (weekStart.value.isAfter(Dates.today())) weekStart.value else Dates.today()
            runCatching { repo.generatePlan(projectId, from) }
                .onSuccess { result ->
                    _message.value = if (result.feasibility.isFeasible) {
                        "Plan generated: ${Dates.formatHours(result.feasibility.scheduledHours)} scheduled, ${result.weeks.size} week(s) considered."
                    } else {
                        "Plan generated with a ${Dates.formatHours(result.feasibility.shortageHours)} shortfall. ${result.feasibility.suggestions.firstOrNull().orEmpty()}"
                    }
                }
                .onFailure { _message.value = it.message ?: "Could not generate the plan." }
            _busy.value = false
        }
    }

    fun clearFuturePlan() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.clearFuturePlan(projectId, Dates.today()) }
                .onSuccess { _message.value = "Future pending blocks were cleared. Logged history is untouched." }
                .onFailure { _message.value = it.message ?: "Could not clear the future plan." }
            _busy.value = false
        }
    }

    fun setStatus(blockId: Long, status: BlockStatus) {
        viewModelScope.launch {
            runCatching { repo.setBlockStatus(blockId, status) }
                .onFailure { _message.value = it.message ?: "Could not update the block." }
        }
    }

    fun toggleLock(blockId: Long) {
        viewModelScope.launch {
            runCatching { repo.toggleBlockLock(blockId) }
                .onFailure { _message.value = it.message ?: "Could not lock the block." }
        }
    }

    fun deleteBlock(blockId: Long) {
        viewModelScope.launch {
            runCatching { repo.deleteBlock(blockId) }
                .onFailure { _message.value = it.message ?: "Could not delete the block." }
        }
    }

    fun moveBlock(blockId: Long, date: LocalDate) {
        viewModelScope.launch {
            runCatching { repo.moveBlock(blockId, date) }
                .onFailure { _message.value = it.message ?: "Could not move the block." }
        }
    }

    fun addBlock(date: LocalDate, topicId: Long?, minutes: Int, kind: PlanKind, label: String) {
        if (minutes !in 1..(24 * 60)) {
            _message.value = "A study block must be between 1 minute and 24 hours."
            return
        }
        viewModelScope.launch {
            val topicName = snapshot.value?.topic(topicId)?.name
            val cleanLabel = label.ifBlank { topicName ?: kind.label }
            runCatching {
                repo.addManualBlock(
                    DailyPlanBlockEntity(
                        projectId = projectId,
                        date = Dates.format(date),
                        topicId = topicId,
                        label = cleanLabel,
                        kind = kind.name,
                        plannedMinutes = minutes,
                        status = BlockStatus.PENDING.name,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }.onSuccess { _message.value = "Block added to ${Dates.pretty(date)}." }
                .onFailure { _message.value = it.message ?: "Could not add the block." }
        }
    }

    fun updateBlock(
        blockId: Long,
        date: LocalDate,
        topicId: Long?,
        minutes: Int,
        kind: PlanKind,
        label: String,
    ) {
        if (minutes !in 0..(24 * 60)) {
            _message.value = "Block length is not plausible."
            return
        }
        viewModelScope.launch {
            val block = snapshot.value?.blocks?.firstOrNull { it.id == blockId } ?: return@launch
            val topicName = snapshot.value?.topic(topicId)?.name
            val cleanLabel = label.ifBlank { topicName ?: kind.label }
            runCatching {
                repo.updateBlock(
                    block.copy(
                        date = Dates.format(date),
                        topicId = topicId,
                        plannedMinutes = minutes,
                        kind = kind.name,
                        label = cleanLabel,
                    ),
                )
            }.onFailure { _message.value = it.message ?: "Could not update the block." }
        }
    }
}
