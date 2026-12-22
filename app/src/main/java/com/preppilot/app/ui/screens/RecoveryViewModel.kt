package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.RecoveryEngine
import com.preppilot.app.domain.RecoveryPlacement
import com.preppilot.app.domain.RecoveryPreview
import com.preppilot.app.domain.RecoverySettlement
import com.preppilot.app.domain.RecoveryWindowFullException
import com.preppilot.app.domain.ShieldRequiredException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Everything the review screen needs, recomputed off the main thread. */
data class RecoveryUiState(
    val preview: RecoveryPreview? = null,
    val selected: Set<Long> = emptySet(),
    val placements: List<RecoveryPlacement> = emptyList(),
    val overflowMinutes: Int = 0,
    val busy: Boolean = false,
    val loading: Boolean = true,
)

class RecoveryViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _selection = MutableStateFlow<Set<Long>?>(null)
    private val _busy = MutableStateFlow(false)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _settlement = MutableStateFlow<RecoverySettlement?>(null)
    val settlement: StateFlow<RecoverySettlement?> = _settlement.asStateFlow()

    private val snapshot = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<RecoveryUiState> = combine(snapshot, _selection, _busy) { snap, selection, busy ->
        val preview = snap?.let { RecoveryEngine.preview(it) }
        val items = preview?.carryItems.orEmpty()
        // No explicit choice means "all included", so a fresh preview is ready
        // to accept without extra taps.
        val selected = selection ?: items.map { it.sourceBlockId }.toSet()
        val chosen = items.filter { it.sourceBlockId in selected }
        val minBlock = snap?.settings?.minStudyBlockMinutes ?: 45
        val (placements, overflow) = if (preview == null || chosen.isEmpty()) {
            emptyList<RecoveryPlacement>() to 0
        } else {
            RecoveryEngine.place(chosen, preview.slots, minBlock)
        }
        RecoveryUiState(
            preview = preview,
            selected = selected,
            placements = placements,
            overflowMinutes = overflow,
            busy = busy,
            loading = snap == null,
        )
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecoveryUiState())

    fun toggleItem(blockId: Long) {
        val current = state.value.selected
        _selection.value = if (blockId in current) current - blockId else current + blockId
    }

    fun selectAll() {
        _selection.value = state.value.preview?.carryItems?.map { it.sourceBlockId }?.toSet() ?: emptySet()
    }

    fun selectNone() {
        _selection.value = emptySet()
    }

    fun accept(allowWithoutShield: Boolean = false) {
        if (_busy.value) return
        val ui = state.value
        _busy.value = true
        viewModelScope.launch {
            runCatching {
                repo.settleRecovery(
                    projectId = projectId,
                    includeSourceBlockIds = ui.selected,
                    allowWithoutShield = allowWithoutShield,
                )
            }.onSuccess { result ->
                _settlement.value = result
                _selection.value = null
            }.onFailure { error ->
                _message.value = when (error) {
                    is ShieldRequiredException ->
                        "A shield is needed for this week. Tap again to recover without one."
                    is RecoveryWindowFullException ->
                        "Only ${error.overflowMinutes.coerceAtLeast(0)} minute(s) did not fit. Shorten or skip part of the work."
                    else -> error.message ?: "Could not recover the unfinished work."
                }
            }
            _busy.value = false
        }
    }

    /**
     * Explicitly records the week when there is no carry-over. Never called on
     * screen open: recording is a user decision. The busy flag blocks rapid
     * double taps and the repository makes repeated calls idempotent.
     */
    fun recordCleanWeek() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            runCatching { repo.settleCleanWeek(projectId) }
                .onSuccess { result ->
                    _settlement.value = result
                    _selection.value = null
                    _message.value = if (result.review.clean) {
                        "Clean week recorded."
                    } else {
                        "Week result recorded."
                    }
                }
                .onFailure { error ->
                    _message.value = error.message ?: "Could not record this week."
                }
            _busy.value = false
        }
    }

    fun skip() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            runCatching { repo.skipRecovery(projectId) }
                .onSuccess {
                    _settlement.value = it
                    _selection.value = null
                }
                .onFailure { _message.value = it.message ?: "Could not close the missed blocks." }
            _busy.value = false
        }
    }

    fun later(onDone: () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            runCatching { repo.dismissRecovery(projectId) }
                .onSuccess {
                    _message.value = "Recovery postponed until tomorrow."
                    onDone()
                }
                .onFailure { _message.value = it.message ?: "Could not postpone recovery." }
            _busy.value = false
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
