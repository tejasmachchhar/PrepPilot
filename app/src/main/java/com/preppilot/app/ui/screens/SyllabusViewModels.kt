package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.data.repo.SnapshotLoad
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.MasteryStatus
import com.preppilot.app.domain.ProgressEngine
import com.preppilot.app.domain.ProjectOverview
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.ResourceType
import com.preppilot.app.domain.ScheduleStatus
import com.preppilot.app.domain.SubjectProgress
import com.preppilot.app.domain.TopicProgress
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

enum class SyllabusFilter(val label: String) {
    ALL("All"),
    HIGH("High priority"),
    BEHIND("Needs attention"),
    NOT_STARTED("Not started"),
    MASTERED("Mastered"),
}

/** One snapshot plus its precomputed overview and current filtered rows. */
data class SyllabusContent(
    val snapshot: ProjectSnapshot,
    val overview: ProjectOverview,
    val filteredSubjects: List<SubjectProgress>,
)

private fun filterSubjects(
    overview: ProjectOverview,
    snapshot: ProjectSnapshot,
    search: String,
    filter: SyllabusFilter,
): List<SubjectProgress> {
    val query = search.trim().lowercase()
    return overview.subjects.mapNotNull { subject ->
        val subjectMatches = query.isNotEmpty() &&
            subject.subject.name.lowercase().contains(query)
        val filteredTopics = subject.topics.filter { topic ->
            val entity = snapshot.topic(topic.topicId)
            val name = entity?.name.orEmpty()
            val matchesQuery = query.isEmpty() || subjectMatches || name.lowercase().contains(query)
            matchesQuery && matchesFilter(topic, entity, filter)
        }
        when {
            filteredTopics.isNotEmpty() -> subject.copy(topics = filteredTopics)
            subjectMatches && filter == SyllabusFilter.ALL -> subject
            else -> null
        }
    }
}

private fun matchesFilter(
    topic: TopicProgress,
    entity: TopicEntity?,
    filter: SyllabusFilter,
): Boolean = when (filter) {
    SyllabusFilter.ALL -> true
    SyllabusFilter.HIGH -> entity?.priority == 1
    SyllabusFilter.BEHIND ->
        topic.status == ScheduleStatus.BEHIND || topic.status == ScheduleStatus.OVERDUE
    SyllabusFilter.NOT_STARTED ->
        topic.actualHours <= 0 && topic.sessionsCount == 0 && !topic.mastery.isMastered
    SyllabusFilter.MASTERED -> topic.mastery.isMastered
}

class SyllabusViewModel(
    private val repo: PrepRepository,
    private val projectId: Long,
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _retry = MutableStateFlow(0)
    private val _search = MutableStateFlow("")
    private val _filter = MutableStateFlow(SyllabusFilter.ALL)

    val search: StateFlow<String> = _search.asStateFlow()
    val filter: StateFlow<SyllabusFilter> = _filter.asStateFlow()

    val snapshotLoad: StateFlow<SnapshotLoad> = repo
        .snapshotLoads(projectId, _retry.map { Unit })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SnapshotLoad())

    val snapshot: StateFlow<ProjectSnapshot?> = snapshotLoad
        .map { it.snapshot }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val loadError: StateFlow<String?> = snapshotLoad
        .map { it.error }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * The overview and filtered rows are derived off the main thread. The UI
     * only formats the result, so typing and scrolling never run the per-topic
     * progress scans during composition.
     */
    val content: StateFlow<SyllabusContent?> = combine(
        snapshot.map { snap -> snap?.let { it to ProgressEngine.overview(it) } },
        _search,
        _filter,
    ) { source, query, filter ->
        source?.let { (snap, overview) ->
            SyllabusContent(
                snapshot = snap,
                overview = overview,
                filteredSubjects = filterSubjects(overview, snap, query, filter),
            )
        }
    }.flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setSearch(value: String) {
        _search.value = value
    }

    fun toggleFilter(value: SyllabusFilter) {
        _filter.value = if (_filter.value == value) SyllabusFilter.ALL else value
    }

    fun retrySnapshot() {
        _retry.value++
    }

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
                        contentDurationMinutes = if (ResourceType.from(type).isTimeBased) totalUnits.coerceAtLeast(0.0) else null,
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

    fun updateVideo(
        video: VideoItemEntity,
        title: String,
        durationMinutes: Double,
        watchedMinutes: Double,
        isCompleted: Boolean,
    ) {
        if (title.isBlank()) {
            _message.value = "Enter a video title."
            return
        }
        if (durationMinutes < 0) {
            _message.value = "Duration cannot be negative."
            return
        }
        if (durationMinutes > 0 && watchedMinutes > durationMinutes + 0.001) {
            _message.value = "Watched minutes cannot exceed the video duration."
            return
        }
        viewModelScope.launch {
            runCatching {
                repo.updateVideo(
                    video.copy(
                        title = title.trim(),
                        durationMinutes = durationMinutes.coerceAtLeast(0.0),
                        watchedMinutes = watchedMinutes.coerceAtLeast(0.0),
                        isCompleted = isCompleted,
                    ),
                )
            }.onSuccess { _message.value = "Video updated." }
                .onFailure { _message.value = it.message ?: "Could not update the video." }
        }
    }

    fun deleteVideo(video: VideoItemEntity) {
        viewModelScope.launch {
            runCatching { repo.deleteVideo(video.id) }
                .onSuccess { _message.value = "Video removed from the playlist." }
                .onFailure { _message.value = it.message ?: "Could not remove the video." }
        }
    }

    fun setMastery(stepId: Long, status: MasteryStatus) {
        viewModelScope.launch {
            runCatching { repo.setMasteryStatus(topicId, stepId, status) }
                .onFailure { _message.value = it.message ?: "Could not update mastery." }
        }
    }

    private fun formatUnit(resource: StudyResourceEntity): String =
        "${resource.totalUnits.toInt()} ${ResourceType.from(resource.type).progressUnit}"
}
