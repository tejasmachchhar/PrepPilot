package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.CombinedOverview
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanResult
import com.preppilot.app.domain.ProjectOverview
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.ProgressEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val overview: StateFlow<ProjectOverview?> = combine(snapshot, _today) { snap, day ->
        snap?.let { ProgressEngine.overview(it, day) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allOverviews: StateFlow<List<ProjectOverview>> = combine(repo.allSnapshots(), _today) { snaps, day ->
        snaps.map { ProgressEngine.overview(it, day) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val combined: StateFlow<CombinedOverview?> = allOverviews
        .map { buildCombined(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun refreshToday() {
        _today.value = Dates.today()
    }

    fun clearMessage() {
        _message.value = null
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
