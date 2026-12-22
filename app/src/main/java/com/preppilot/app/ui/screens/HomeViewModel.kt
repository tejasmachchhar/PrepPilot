package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.repo.AllSnapshotsLoad
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.data.repo.SnapshotLoad
import com.preppilot.app.domain.CombinedOverview
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanResult
import com.preppilot.app.domain.ProjectOverview
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.ProgressEngine
import com.preppilot.app.domain.RecoveryEngine
import com.preppilot.app.domain.RecoveryPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class HomeViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _today = MutableStateFlow(Dates.today())
    val today: StateFlow<LocalDate> = _today.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _retry = MutableStateFlow(0)

    val snapshotLoad: StateFlow<SnapshotLoad> = repo
        .snapshotLoads(projectId, _retry.map { Unit })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SnapshotLoad())

    val snapshot: StateFlow<ProjectSnapshot?> = snapshotLoad
        .map { it.snapshot }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val loadError: StateFlow<String?> = snapshotLoad
        .map { it.error }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val overview: StateFlow<ProjectOverview?> = combine(snapshot, _today) { snap, day ->
        snap?.let { ProgressEngine.overview(it, day) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Read-only weekly recovery status; null when the window is off. */
    val recovery: StateFlow<RecoveryPreview?> = combine(snapshot, _today) { snap, day ->
        snap?.let { RecoveryEngine.preview(it, day) }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val allSnapshotsLoad: StateFlow<AllSnapshotsLoad> = repo
        .allSnapshotsLoads(_retry.map { Unit })
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            AllSnapshotsLoad(),
        )

    val allError: StateFlow<String?> = allSnapshotsLoad
        .map { it.error }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allOverviews: StateFlow<List<ProjectOverview>> =
        combine(allSnapshotsLoad, _today) { load, day ->
            load.snapshots.map { ProgressEngine.overview(it, day) }
        }.flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val combined: StateFlow<CombinedOverview?> = allOverviews
        .map { buildCombined(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshToday() {
        _today.value = Dates.today()
    }

    fun retrySnapshot() {
        _retry.value++
    }

    fun clearMessage() {
        _message.value = null
    }

    fun dismissRecovery() {
        viewModelScope.launch {
            runCatching { repo.dismissRecovery(projectId) }
                .onSuccess { _message.value = "Recovery postponed until tomorrow." }
                .onFailure { _message.value = it.message ?: "Could not postpone recovery." }
        }
    }

    fun generatePlan() {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.generatePlan(projectId) }
                .onSuccess { result ->
                    _message.value = if (result.feasibility.isFeasible) {
                        "Plan generated: ${Dates.formatHours(result.feasibility.scheduledHours)} scheduled."
                    } else {
                        "Plan generated with a ${Dates.formatHours(result.feasibility.shortageHours)} shortfall. Check the plan for suggestions."
                    }
                }
                .onFailure { _message.value = it.message ?: "Could not generate a plan." }
            _busy.value = false
        }
    }

    fun generatePlanWith(callback: (PlanResult) -> Unit) {
        if (_busy.value) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.generatePlan(projectId) }
                .onSuccess(callback)
                .onFailure { _message.value = it.message ?: "Could not generate a plan." }
            _busy.value = false
        }
    }

    private fun buildCombined(list: List<ProjectOverview>): CombinedOverview? {
        if (list.isEmpty()) return null
        val planned = list.sumOf { it.plannedHours }
        val actual = list.sumOf { it.actualHours }
        val remaining = list.sumOf { it.remainingHours }
        val completion = if (planned <= 0.0) 0.0 else (actual / planned * 100.0).coerceIn(0.0, 100.0)
        val upcoming = list
            .flatMap { overview ->
                overview.countdowns.map { Triple(overview.project, it.phase, it.daysRemaining) }
            }
            .sortedBy { it.third }
            .take(8)
        return CombinedOverview(
            projects = list,
            plannedHours = planned,
            actualHours = actual,
            remainingHours = remaining,
            completionPct = completion,
            todayTargetMinutes = list.sumOf { it.today.targetMinutes },
            todayActualMinutes = list.sumOf { it.today.actualMinutes },
            upcomingExams = upcoming,
        )
    }
}
