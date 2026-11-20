package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.domain.syllabusimport.SyllabusImportParser
import com.preppilot.app.domain.syllabusimport.SyllabusImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SyllabusImportViewModel(
    private val repo: com.preppilot.app.data.repo.PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _input = MutableStateFlow("")
    val input: StateFlow<String> = _input.asStateFlow()

    private val _result = MutableStateFlow<SyllabusImportResult?>(null)
    val result: StateFlow<SyllabusImportResult?> = _result.asStateFlow()

    private val _planResult = MutableStateFlow<com.preppilot.app.domain.PlanResult?>(null)
    val planResult: StateFlow<com.preppilot.app.domain.PlanResult?> = _planResult.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearMessage() {
        _message.value = null
    }

    fun setInput(value: String) {
        _input.value = value
    }

    fun parse() {
        val text = _input.value
        if (text.isBlank()) {
            _result.value = SyllabusImportResult.Failure(
                listOf(
                    com.preppilot.app.domain.syllabusimport.SyllabusImportError(
                        "empty_input",
                        "$",
                        "Paste the AI response before parsing.",
                    ),
                ),
            )
            return
        }
        viewModelScope.launch {
            _busy.value = true
            val parsed = withContext(Dispatchers.Default) {
                SyllabusImportParser.parse(text)
            }
            _result.value = parsed
            _busy.value = false
        }
    }

    fun commit(onCommitted: (com.preppilot.app.data.repo.SyllabusCommitResult) -> Unit = {}) {
        val current = _result.value
        if (current !is com.preppilot.app.domain.syllabusimport.SyllabusImportResult.Success) {
            _message.value = "Parse a valid syllabus before importing."
            return
        }
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.commitImportedSyllabus(projectId, current.document) }
                .onSuccess { commitResult ->
                    _message.value = "Imported ${commitResult.topicCount} topic(s), ${commitResult.subtopicCount} subtopic(s) and ${commitResult.sourceCount} source(s)."
                    runCatching { repo.generatePlan(projectId) }
                        .onSuccess { plan ->
                            _planResult.value = plan
                            _message.value = "Imported ${commitResult.topicCount} topic(s) and generated a ${if (plan.feasibility.isFeasible) "feasible" else "tight"} plan."
                        }
                        .onFailure { _message.value = "Imported ${commitResult.topicCount} topic(s), but plan generation failed: ${it.message ?: "unknown error"}." }
                    onCommitted(commitResult)
                }
                .onFailure { _message.value = it.message ?: "Could not import the syllabus." }
            _busy.value = false
        }
    }

    fun clear() {
        _input.value = ""
        _result.value = null
    }
}
