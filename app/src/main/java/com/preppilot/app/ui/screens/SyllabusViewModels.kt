package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.MasteryStatus
import com.preppilot.app.domain.ProjectSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class SyllabusViewModel(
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

    fun addSubject(name: String, priority: Int, notes: String = "") {
        if (name.isBlank()) {
            _message.value = "Enter a subject name."
            return
        }
        viewModelScope.launch {
            val order = snapshot.value?.subjects?.size ?: 0
            runCatching {
                repo.addSubject(
                    SubjectEntity(
                        projectId = projectId,
                        name = name.trim(),
                        priority = priority,
                        notes = notes.trim(),
                        orderIndex = order,
                    ),
                )
            }.onSuccess { _message.value = "Subject added." }
                .onFailure { _message.value = it.message ?: "Could not add the subject." }
        }
    }

    fun addTopic(
        subjectId: Long,
        name: String,
        hours: Double,
        priority: Int,
        targetDate: LocalDate?,
        notes: String = "",
    ) {
        if (name.isBlank()) {
            _message.value = "Enter a topic name."
            return
        }
        if (hours <= 0.0) {
            _message.value = "Estimated hours must be greater than zero."
            return
        }
        viewModelScope.launch {
            val order = snapshot.value?.topics?.count { it.subjectId == subjectId } ?: 0
            runCatching {
                repo.addTopic(
                    TopicEntity(
                        projectId = projectId,
                        subjectId = subjectId,
                        name = name.trim(),
                        priority = priority,
                        estimatedHours = hours,
                        notes = notes.trim(),
                        targetCompletionDate = targetDate?.let { Dates.format(it) },
                        orderIndex = order,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }.onSuccess { _message.value = "Topic added." }
                .onFailure { _message.value = it.message ?: "Could not add the topic." }
        }
    }

    fun updateSubject(subject: SubjectEntity, name: String, priority: Int, notes: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            runCatching { repo.updateSubject(subject.copy(name = name.trim(), priority = priority, notes = notes.trim())) }
                .onFailure { _message.value = it.message ?: "Could not update the subject." }
        }
    }

    fun archiveSubject(subject: SubjectEntity) {
        viewModelScope.launch {
            runCatching { repo.updateSubject(subject.copy(isActive = false)) }
                .onSuccess { _message.value = "${subject.name} archived. Topics and history are kept." }
                .onFailure { _message.value = it.message ?: "Could not archive the subject." }
        }
    }
}

class TopicViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
    private val topicId: Long,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = repo.snapshot(projectId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val topic: StateFlow<TopicEntity?> = snapshot
        .map { it?.topic(topicId) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun clearMessage() {
        _message.value = null
    }

    fun updateTopic(name: String, hours: Double, priority: Int, targetDate: LocalDate?, notes: String) {
        val current = topic.value ?: return
        if (name.isBlank()) {
            _message.value = "A topic needs a name."
            return
        }
        if (hours <= 0.0) {
            _message.value = "Estimated hours must be greater than zero."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.updateTopic(
                    current.copy(
                        name = name.trim(),
                        estimatedHours = hours,
                        priority = priority,
                        targetCompletionDate = targetDate?.let { Dates.format(it) },
                        notes = notes.trim(),
                    ),
                )
            }.onFailure { _message.value = it.message ?: "Could not update the topic." }
        }
    }

    fun deleteTopic(onDone: () -> Unit) {
        viewModelScope.launch {
            runCatching { repo.deleteTopic(topicId) }
                .onSuccess {
                    _message.value = "Topic removed. Sessions remain in history."
                    onDone()
                }
                .onFailure { _message.value = it.message ?: "Could not remove the topic." }
        }
    }

    fun addSubtopic(name: String, hours: Double) {
        if (name.isBlank()) {
            _message.value = "Enter a subtopic name."
            return
        }
        viewModelScope.launch {
            runCatching { repo.addSubtopic(topicId, name.trim(), hours.coerceAtLeast(0.0)) }
                .onFailure { _message.value = it.message ?: "Could not add the subtopic." }
        }
    }

    fun toggleSubtopic(subtopic: SubtopicEntity) {
        viewModelScope.launch {
            runCatching { repo.updateSubtopic(subtopic.copy(isCompleted = !subtopic.isCompleted)) }
                .onFailure { _message.value = it.message ?: "Could not update the subtopic." }
        }
    }

    fun deleteSubtopic(subtopic: SubtopicEntity) {
        viewModelScope.launch {
            runCatching { repo.deleteSubtopic(subtopic.id) }
                .onFailure { _message.value = it.message ?: "Could not delete the subtopic." }
        }
    }

    fun addResource(
        type: String,
        title: String,
        url: String?,
        totalUnits: Double,
        estimatedMinutes: Double?,
        onAdded: () -> Unit,
    ) {
        val current = topic.value ?: return
        if (title.isBlank()) {
            _message.value = "Enter a resource title."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.addResource(
                    StudyResourceEntity(
                        projectId = projectId,
                        subjectId = current.subjectId,
                        topicId = current.id,
                        type = type,
                        title = title.trim(),
                        url = url?.takeIf { it.isNotBlank() },
                        totalUnits = totalUnits.coerceAtLeast(0.0),
                        estimatedStudyMinutes = estimatedMinutes?.takeIf { it > 0 },
                        contentDurationMinutes = if (type == "VIDEO" || type == "PLAYLIST") totalUnits.coerceAtLeast(0.0) else null,
                        videoRatio = snapshot.value?.settings?.videoRatioDefault ?: 1.0,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
            }.onSuccess {
                _message.value = "Resource added."
                onAdded()
            }.onFailure { _message.value = it.message ?: "Could not add the resource." }
        }
    }

    fun updateResourcePosition(resource: StudyResourceEntity, newPosition: Double, minutes: Int, note: String) {
        if (resource.totalUnits > 0 && newPosition > resource.totalUnits + 0.001) {
            _message.value = "Position cannot exceed the resource total of ${formatUnit(resource)}."
            return
        }
        viewModelScope.launch {
            runCatching { repo.updateResourcePosition(resource.id, newPosition, minutes, note.trim()) }
                .onSuccess { _message.value = "Progress updated." }
                .onFailure { _message.value = it.message ?: "Could not update progress." }
        }
    }

    fun deleteResource(resource: StudyResourceEntity) {
        viewModelScope.launch {
            runCatching { repo.deleteResource(resource.id) }
                .onSuccess { _message.value = "Resource removed. Position history is kept with the backup data." }
                .onFailure { _message.value = it.message ?: "Could not delete the resource." }
        }
    }

    fun attachFile(resource: StudyResourceEntity, uri: String) {
        viewModelScope.launch {
            runCatching { repo.updateResource(resource.copy(url = uri, lastAccessAt = System.currentTimeMillis())) }
                .onSuccess { _message.value = "File linked to the resource." }
                .onFailure { _message.value = it.message ?: "Could not link the file." }
        }
    }

    fun setMastery(stepId: Long, status: MasteryStatus) {
        viewModelScope.launch {
            runCatching { repo.setMasteryStatus(topicId, stepId, status) }
                .onFailure { _message.value = it.message ?: "Could not update mastery." }
        }
    }

    private fun formatUnit(resource: StudyResourceEntity): String =
        if (resource.type == "VIDEO" || resource.type == "PLAYLIST") {
            "${resource.totalUnits.toInt()} min"
        } else {
            "${resource.totalUnits.toInt()} units"
        }
}
