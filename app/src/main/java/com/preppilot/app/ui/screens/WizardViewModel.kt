package com.preppilot.app.ui.screens

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.preppilot.app.data.db.ActivityTypeEntity
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.data.repo.NewProjectDraft
import com.preppilot.app.data.repo.PrepRepository
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.PlanResult
import com.preppilot.app.domain.ProjectSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class WizardViewModel(
    private val repo: PrepRepository,
    initialProjectId: Long,
) : ViewModel() {

    private val _projectId = MutableStateFlow(initialProjectId.takeIf { it > 0 })
    val projectId: StateFlow<Long?> = _projectId.asStateFlow()

    val snapshot: StateFlow<ProjectSnapshot?> = _projectId
        .flatMapLatest { id -> if (id == null) flowOf(null) else repo.snapshot(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _planResult = MutableStateFlow<PlanResult?>(null)
    val planResult: StateFlow<PlanResult?> = _planResult.asStateFlow()

    fun clearError() {
        _error.value = null
    }

    fun createProject(draft: NewProjectDraft, onCreated: () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.createProject(draft) }
                .onSuccess { id ->
                    repo.setOnboardingStep(id, 1)
                    _projectId.value = id
                    onCreated()
                }
                .onFailure { _error.value = it.message ?: "Could not create the project." }
            _busy.value = false
        }
    }

    fun addPhase(
        name: String,
        examDate: LocalDate,
        totalQuestions: Int,
        maxMarks: Double,
        durationMinutes: Int,
        marksPerCorrect: Double,
        negativeMarking: Double,
    ) {
        val projectId = _projectId.value ?: return
        viewModelScope.launch {
            runCatching {
                repo.addPhase(
                    ExamPhaseEntity(
                        projectId = projectId,
                        name = name.ifBlank { "Exam stage" },
                        examDate = Dates.format(examDate),
                        totalQuestions = totalQuestions,
                        maxMarks = maxMarks,
                        durationMinutes = durationMinutes,
                        marksPerCorrect = marksPerCorrect,
                        negativeMarking = negativeMarking,
                    ),
                )
            }.onFailure { _error.value = it.message ?: "Could not add the exam stage." }
        }
    }

    fun deletePhase(id: Long) {
        viewModelScope.launch { repo.deletePhase(id) }
    }

    fun addSubject(name: String, priority: Int, phaseId: Long?, notes: String = "") {
        val projectId = _projectId.value ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            runCatching {
                repo.addSubject(
                    SubjectEntity(
                        projectId = projectId,
                        phaseId = phaseId,
                        name = name.trim(),
                        priority = priority,
                        notes = notes,
                        orderIndex = snapshot.value?.subjects?.size ?: 0,
                    ),
                )
            }.onFailure { _error.value = it.message ?: "Could not add the subject." }
        }
    }

    fun deleteSubject(id: Long) {
        viewModelScope.launch { repo.deleteSubject(id) }
    }

    fun addTopics(subjectId: Long, text: String, defaultHours: Double) {
        val projectId = _projectId.value ?: return
        if (text.isBlank()) return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.bulkAddTopics(projectId, subjectId, text, defaultHours) }
                .onFailure { _error.value = it.message ?: "Could not add topics." }
            _busy.value = false
        }
    }

    fun deleteTopic(id: Long) {
        viewModelScope.launch { repo.deleteTopic(id) }
    }

    fun addResource(
        type: String,
        title: String,
        topicId: Long?,
        totalUnits: Double,
        url: String?,
        author: String?,
        estimatedStudyMinutes: Double?,
        onDone: () -> Unit,
    ) {
        val projectId = _projectId.value ?: return
        val topic = snapshot.value?.topic(topicId)
        val subjectId = topic?.subjectId ?: snapshot.value?.subjects?.firstOrNull()?.id ?: return
        if (title.isBlank()) return
        viewModelScope.launch {
            runCatching {
                repo.addResource(
                    StudyResourceEntity(
                        projectId = projectId,
                        subjectId = subjectId,
                        topicId = topic?.id,
                        type = type,
                        title = title.trim(),
                        url = url?.takeIf { it.isNotBlank() },
                        author = author?.takeIf { it.isNotBlank() },
                        totalUnits = totalUnits.coerceAtLeast(0.0),
                        estimatedStudyMinutes = estimatedStudyMinutes,
                        contentDurationMinutes = if (type == "VIDEO" || type == "PLAYLIST") totalUnits else null,
                        videoRatio = snapshot.value?.settings?.videoRatioDefault ?: 1.0,
                        createdAt = System.currentTimeMillis(),
                    ),
                )
                onDone()
            }.onFailure { _error.value = it.message ?: "Could not add the resource." }
        }
    }

    fun deleteResource(id: Long) {
        viewModelScope.launch { repo.deleteResource(id) }
    }

    fun saveAvailability(
        advanced: Boolean,
        hoursByDay: Map<Int, Double>,
        weeklyTarget: Double,
        sleepHours: Double,
        exerciseMinutes: Int,
        mealsMinutes: Int,
        otherMinutes: Int,
        commuteMinutes: Int,
        workStartMinute: Int?,
        workEndMinute: Int?,
        shiftDaysMask: Int,
        deductSleep: Boolean,
        deductRoutine: Boolean,
        deductCommute: Boolean,
        onDone: () -> Unit,
    ) {
        val projectId = _projectId.value ?: return
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                if (!advanced) {
                    repo.saveBasicAvailability(projectId, weeklyTarget, hoursByDay.toList().sortedBy { it.first })
                } else {
                    val existing = repo.loadSnapshot(projectId)?.profile
                    val profileId = repo.saveProfile(
                        (existing ?: AvailabilityProfileEntity(projectId = projectId)).copy(
                            mode = "ADVANCED",
                            weeklyTargetHours = weeklyTarget.coerceIn(0.0, 168.0),
                            sleepHours = sleepHours.coerceIn(0.0, 14.0),
                            exerciseMinutes = exerciseMinutes.coerceAtLeast(0),
                            mealsChoresMinutes = mealsMinutes.coerceAtLeast(0),
                            otherCommitmentsMinutes = otherMinutes.coerceAtLeast(0),
                            commuteMinutes = commuteMinutes.coerceAtLeast(0),
                            deductSleep = deductSleep,
                            deductRoutine = deductRoutine,
                            deductCommute = deductCommute,
                            workStartMinute = workStartMinute,
                            workEndMinute = workEndMinute,
                            shiftDaysMask = shiftDaysMask,
                            updatedAt = System.currentTimeMillis(),
                        ),
                    )
                    repo.saveWeekly(
                        hoursByDay.toList().sortedBy { it.first }.map { (dow, hours) ->
                            WeeklyAvailabilityEntity(
                                profileId = profileId,
                                dayOfWeek = dow,
                                regularHours = hours.coerceIn(0.0, 24.0),
                                bonusHours = 0.0,
                                isOff = hours <= 0.0,
                            )
                        },
                    )
                }
                onDone()
            }.onFailure { _error.value = it.message ?: "Could not save availability." }
            _busy.value = false
        }
    }

    fun useTemplate(template: MasteryTemplateEntity) {
        viewModelScope.launch { repo.setDefaultMasteryTemplate(template.id) }
    }

    fun createTemplate(name: String, steps: List<String>, onDone: () -> Unit) {
        val projectId = _projectId.value ?: return
        if (steps.filter { it.isNotBlank() }.size < 1) return
        viewModelScope.launch {
            runCatching { repo.saveMasteryTemplate(projectId, name, steps, makeDefault = true) }
                .onSuccess { onDone() }
                .onFailure { _error.value = it.message ?: "Could not save the template." }
        }
    }

    fun generatePlan(onDone: (PlanResult) -> Unit) {
        val projectId = _projectId.value ?: return
        viewModelScope.launch {
            _busy.value = true
            runCatching { repo.generatePlan(projectId) }
                .onSuccess {
                    _planResult.value = it
                    onDone(it)
                }
                .onFailure { _error.value = it.message ?: "Could not generate the plan." }
            _busy.value = false
        }
    }

    fun reschedule(onDone: (PlanResult) -> Unit) = generatePlan(onDone)

    fun finish(onDone: () -> Unit) {
        val projectId = _projectId.value ?: return
        viewModelScope.launch {
            repo.setOnboardingStep(projectId, 7)
            onDone()
        }
    }

    fun saveStep(step: Int) {
        val projectId = _projectId.value ?: return
        viewModelScope.launch { repo.setOnboardingStep(projectId, step.coerceIn(0, 7)) }
    }

    fun retryLoad() {
        viewModelScope.launch { _projectId.value?.let { repo.invalidate() } }
    }

    fun defaultActivityTypes(): List<ActivityTypeEntity> = snapshot.value?.activityTypes ?: emptyList()

    fun addTopicDirect(subjectId: Long, name: String, hours: Double, priority: Int) {
        val projectId = _projectId.value ?: return
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.addTopic(
                TopicEntity(
                    projectId = projectId,
                    subjectId = subjectId,
                    name = name.trim(),
                    estimatedHours = hours.coerceIn(0.25, 1000.0),
                    priority = priority,
                    createdAt = System.currentTimeMillis(),
                ),
            )
        }
    }
}
