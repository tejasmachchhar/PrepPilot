package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.IntegrityIssue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class IntegrityViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _issues = MutableStateFlow<List<IntegrityIssue>?>(null)
    val issues: StateFlow<List<IntegrityIssue>?> = _issues.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _busy.value = true
            _error.value = null
            runCatching { repo.integrity(projectId) }
                .onSuccess { _issues.value = it }
                .onFailure { _error.value = it.message ?: "Could not run the integrity check." }
            _busy.value = false
        }
    }
}
