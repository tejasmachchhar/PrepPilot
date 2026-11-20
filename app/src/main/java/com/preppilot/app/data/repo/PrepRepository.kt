package com.preppilot.app.data.repo

import android.content.Context
import androidx.room.withTransaction
import com.preppilot.app.data.backup.BackupManager
import com.preppilot.app.data.backup.RestoreResult
import com.preppilot.app.data.db.ActivityTypeEntity
import com.preppilot.app.data.db.AppSettingsEntity
import com.preppilot.app.data.db.AvailabilityProfileEntity
import com.preppilot.app.data.db.DailyAvailabilityOverrideEntity
import com.preppilot.app.data.db.DailyPlanBlockEntity
import com.preppilot.app.data.db.ErrorLogEntity
import com.preppilot.app.data.db.ExamPhaseEntity
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.MockSectionScoreEntity
import com.preppilot.app.data.db.MockTestEntity
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.ResourceProgressEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.SyncMetadataEntity
import com.preppilot.app.data.db.SyllabusImportEntity
import com.preppilot.app.data.db.SyllabusSourceEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import com.preppilot.app.data.db.TopicWeeklyAllocationEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.data.db.WeeklyStudyPlanEntity
import com.preppilot.app.data.prefs.AppPreferences
import com.preppilot.app.domain.ActivityCategory
import com.preppilot.app.domain.BlockStatus
import com.preppilot.app.domain.CapacityEngine
import com.preppilot.app.domain.DateWindow
import com.preppilot.app.domain.Dates
import com.preppilot.app.domain.IntegrityChecker
import com.preppilot.app.domain.IntegrityIssue
import com.preppilot.app.domain.MasteryStatus
import com.preppilot.app.domain.PlanKind
import com.preppilot.app.domain.PlanResult
import com.preppilot.app.domain.PlanningEngine
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.WorkloadEstimator
import com.preppilot.app.domain.syllabusimport.SyllabusImportDocument
import com.preppilot.app.domain.ResourceType
import com.preppilot.app.domain.SessionStatus
import com.preppilot.app.domain.WeekAllocation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.util.UUID
import kotlin.math.max
import kotlin.math.roundToInt

data class NewProjectDraft(
    val name: String,
    val examName: String,
    val description: String = "",
    val startDate: LocalDate,
    val endDate: LocalDate,
    val language: String = "English",
    val colorArgb: Long = 0xFF0F2A56,
    val priority: Int = 2,
)

data class ResourceUpdate(
    val resourceId: Long,
    val startUnit: Double,
    val endUnit: Double,
    val minutesSpent: Int,
    val videoId: Long? = null,
    val note: String = "",
)

data class NewSession(
    val projectId: Long,
    val subjectId: Long,
    val topicId: Long,
    val subtopicId: Long? = null,
    val activityTypeId: Long? = null,
    val resourceId: Long? = null,
    val date: LocalDate,
    val plannedMinutes: Int = 0,
    val actualMinutes: Int,
    val status: SessionStatus = SessionStatus.COMPLETED,
    val notes: String = "",
    val questionsAttempted: Int = 0,
    val questionsCorrect: Int = 0,
    val questionsIncorrect: Int = 0,
    val blockId: Long? = null,
    val source: String = "MANUAL",
    val clientId: String = UUID.randomUUID().toString(),
    val resourceUpdate: ResourceUpdate? = null,
    val videoUpdate: VideoProgressUpdate? = null,
)

data class VideoProgressUpdate(
    val videoId: Long,
    val watchedMinutes: Double,
    val isCompleted: Boolean,
)

data class LogResult(val sessionId: Long, val duplicate: Boolean)

data class SyllabusCommitResult(
    val phaseCount: Int,
    val subjectCount: Int,
    val topicCount: Int,
    val subtopicCount: Int,
    val sourceCount: Int,
)

class PrepRepository(
    private val context: Context,
    private val db: PrepDatabase,
    private val preferences: AppPreferences,
) {
    private val dataVersion = MutableStateFlow(0L)

    val projects: Flow<List<ProjectEntity>> = db.projectDao().observeAll()
    val settings: Flow<AppSettingsEntity> = db.settingsDao().observeSettings()
        .map { it ?: AppSettingsEntity() }
    val selectedProjectId: Flow<Long?> = preferences.selectedProjectId

    fun invalidate() {
        dataVersion.update { it + 1 }
    }

    suspend fun setSelectedProject(id: Long) = preferences.setSelectedProject(id)

    // ------------------------------------------------------------- seeding
    suspend fun ensureSeeded() = db.withTransaction {
        val settingsDao = db.settingsDao()
        if (settingsDao.getSettings() == null) settingsDao.upsertSettings(AppSettingsEntity())
        if (settingsDao.getAllActivityTypes().none { it.isBuiltIn }) {
            settingsDao.insertActivityTypes(defaultActivityTypes())
        }
        val syllabusDao = db.syllabusDao()
        if (syllabusDao.getAllTemplates().none { it.isBuiltIn }) {
            val templateIds = mutableListOf<Long>()
            templateIds += createTemplateInternal(
                projectId = null,
                name = "Three-cycle (default)",
                steps = listOf("First learning", "Revision 1", "Revision 2"),
                isDefault = true,
                isBuiltIn = true,
            )
            templateIds += createTemplateInternal(
                projectId = null,
                name = "Four-cycle",
                steps = listOf("First learning", "Practice", "Revision 1", "Final revision"),
                isDefault = false,
                isBuiltIn = true,
            )
            templateIds += createTemplateInternal(
                projectId = null,
                name = "Single pass",
                steps = listOf("Learning"),
                isDefault = false,
                isBuiltIn = true,
            )
            val current = settingsDao.getSettings() ?: AppSettingsEntity()
            settingsDao.upsertSettings(current.copy(defaultMasteryTemplateId = templateIds.firstOrNull()))
        }
        if (settingsDao.getSyncMetadata() == null) {
            settingsDao.upsertSyncMetadata(
                SyncMetadataEntity(id = 1, deviceId = UUID.randomUUID().toString(), state = "LOCAL_ONLY"),
            )
        }
        val currentSettings = settingsDao.getSettings()
        if (currentSettings?.defaultMasteryTemplateId == null) {
            val fallback = syllabusDao.getAllTemplates().firstOrNull()?.id
            if (fallback != null) settingsDao.upsertSettings(currentSettings!!.copy(defaultMasteryTemplateId = fallback))
        }
    }

    private fun defaultActivityTypes(): List<ActivityTypeEntity> = listOf(
        ActivityTypeEntity(name = "Video / Learning", category = ActivityCategory.LEARNING.name, isBuiltIn = true, orderIndex = 0),
        ActivityTypeEntity(name = "Reading", category = ActivityCategory.READING.name, isBuiltIn = true, orderIndex = 1),
        ActivityTypeEntity(name = "Test / Practice", category = ActivityCategory.PRACTICE.name, requiresQuestionStats = true, isBuiltIn = true, orderIndex = 2),
        ActivityTypeEntity(name = "Revision", category = ActivityCategory.REVISION.name, isBuiltIn = true, orderIndex = 3),
        ActivityTypeEntity(name = "Previous Year Questions", category = ActivityCategory.PRACTICE.name, requiresQuestionStats = true, isBuiltIn = true, orderIndex = 4),
        ActivityTypeEntity(name = "Sectional Test", category = ActivityCategory.TEST.name, requiresQuestionStats = true, isBuiltIn = true, orderIndex = 5),
        ActivityTypeEntity(name = "Mock Test", category = ActivityCategory.TEST.name, requiresQuestionStats = true, isBuiltIn = true, orderIndex = 6),
        ActivityTypeEntity(name = "Mock Analysis", category = ActivityCategory.REVISION.name, isBuiltIn = true, orderIndex = 7),
        ActivityTypeEntity(name = "Error Correction", category = ActivityCategory.REVISION.name, isBuiltIn = true, orderIndex = 8),
        ActivityTypeEntity(name = "Other", category = ActivityCategory.OTHER.name, isBuiltIn = true, orderIndex = 9),
    )

    // ------------------------------------------------------------- snapshot
    fun snapshot(projectId: Long): Flow<ProjectSnapshot?> =
        dataVersion.mapLatest { loadSnapshot(projectId) }.flowOn(Dispatchers.IO)

    suspend fun loadSnapshot(projectId: Long): ProjectSnapshot? = db.withTransaction {
        val project = db.projectDao().getById(projectId) ?: return@withTransaction null
        val phases = db.projectDao().getPhases(projectId)
        val subjects = db.syllabusDao().getSubjects(projectId)
        val topics = db.syllabusDao().getAllTopicsForProject(projectId)
        val topicIds = topics.map { it.id }.toSet()
        val subtopics = db.syllabusDao().getAllSubtopics().filter { it.topicId in topicIds }
        val resources = db.resourceDao().getResources(projectId)
        val resourceIds = resources.map { it.id }.toSet()
        val videos = db.resourceDao().getAllVideos().filter { it.resourceId in resourceIds }
        val progress = db.resourceDao().getAllProgress().filter { it.resourceId in resourceIds }
        val plans = db.planDao().getPlans(projectId)
        val allocations = db.planDao().getAllocations(projectId)
        val blocks = db.planDao().getAllBlocks(projectId)
        val sessions = db.sessionDao().getByProject(projectId)
        val mocks = db.mockDao().getMocks(projectId)
        val mockIds = mocks.map { it.id }.toSet()
        val sections = db.mockDao().getAllSections().filter { it.mockId in mockIds }
        val errors = db.mockDao().getErrors(projectId)
        val templates = db.syllabusDao().getTemplates(projectId)
        val templateIds = templates.map { it.id }.toSet()
        val steps = db.syllabusDao().getAllSteps().filter { it.templateId in templateIds }
        val mastery = db.syllabusDao().getAllProgress().filter { it.topicId in topicIds }
        val profile = db.availabilityDao().getProfile(projectId)
        val weekly = profile?.let { db.availabilityDao().getWeekly(it.id) } ?: emptyList()
        val shifts = profile?.let { db.availabilityDao().getShifts(it.id) } ?: emptyList()
        val overrides = profile?.let { db.availabilityDao().getOverrides(it.id) } ?: emptyList()
        val activityTypes = db.settingsDao().getActivityTypes(projectId)
        val syllabusSources = db.syllabusSourceDao().getSources(projectId)
        val syllabusImports = db.syllabusImportDao().getImports(projectId)
        val settings = db.settingsDao().getSettings() ?: AppSettingsEntity()
        ProjectSnapshot(
            project = project,
            phases = phases,
            subjects = subjects,
            topics = topics,
            subtopics = subtopics,
            resources = resources,
            videos = videos,
            resourceProgress = progress,
            plans = plans,
            allocations = allocations,
            blocks = blocks,
            sessions = sessions,
            mocks = mocks,
            mockSections = sections,
            errors = errors,
            templates = templates,
            masterySteps = steps,
            masteryProgress = mastery,
            profile = profile,
            weeklyAvailability = weekly,
            shifts = shifts,
            overrides = overrides,
            activityTypes = activityTypes,
            syllabusSources = syllabusSources,
            syllabusImports = syllabusImports,
            settings = settings,
            syncMetadata = db.settingsDao().getSyncMetadata(),
        )
    }

    suspend fun loadAllSnapshots(): List<ProjectSnapshot> =
        projectsFirst().mapNotNull { loadSnapshot(it.id) }

    /** Refreshes every project whenever any data changes, for combined views. */
    fun allSnapshots(): Flow<List<ProjectSnapshot>> =
        combine(projects, dataVersion) { list, _ -> list }
            .mapLatest { loadAllSnapshots() }
            .flowOn(Dispatchers.IO)

    private suspend fun projectsFirst(): List<ProjectEntity> = db.projectDao().getAll()

    // ------------------------------------------------------------- projects
    suspend fun createProject(draft: NewProjectDraft): Long = db.withTransaction {
        require(draft.name.isNotBlank()) { "Project name is required." }
        require(draft.examName.isNotBlank()) { "Examination name is required." }
        require(!draft.endDate.isBefore(draft.startDate)) { "End date cannot be before the start date." }
        val now = System.currentTimeMillis()
        val id = db.projectDao().insert(
            ProjectEntity(
                name = draft.name.trim(),
                examName = draft.examName.trim(),
                description = draft.description.trim(),
                startDate = Dates.format(draft.startDate),
                endDate = Dates.format(draft.endDate),
                language = draft.language,
                colorArgb = draft.colorArgb,
                priority = draft.priority,
                onboardingStep = 1,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val profileId = db.availabilityDao().insertProfile(
            AvailabilityProfileEntity(
                projectId = id,
                mode = "BASIC",
                weeklyTargetHours = 23.0,
                updatedAt = now,
            ),
        )
        db.availabilityDao().upsertWeekly(defaultWeekly(profileId))
        prefsSet(id)
        id
    }

    private suspend fun prefsSet(id: Long) {
        preferences.setSelectedProject(id)
    }

    private fun defaultWeekly(profileId: Long): List<WeeklyAvailabilityEntity> =
        (1..7).map { dow ->
            WeeklyAvailabilityEntity(
                profileId = profileId,
                dayOfWeek = dow,
                regularHours = if (dow <= 5) 3.0 else 4.0,
                bonusHours = 0.0,
            )
        }

    suspend fun updateProject(project: ProjectEntity) {
        db.projectDao().update(project.copy(updatedAt = System.currentTimeMillis()))
        invalidate()
    }

    suspend fun setOnboardingStep(projectId: Long, step: Int) {
        db.projectDao().setOnboardingStep(projectId, step, System.currentTimeMillis())
        invalidate()
    }

    suspend fun setArchived(projectId: Long, archived: Boolean) {
        db.projectDao().setArchived(projectId, archived, System.currentTimeMillis())
        invalidate()
    }

    suspend fun deleteProject(projectId: Long) {
        db.projectDao().deleteById(projectId)
        preferences.clearSelectedProject()
        invalidate()
    }

    // ------------------------------------------------------------- phases
    suspend fun addPhase(phase: ExamPhaseEntity): Long {
        val id = db.projectDao().insertPhase(phase)
        invalidate()
        return id
    }

    suspend fun updatePhase(phase: ExamPhaseEntity) {
        db.projectDao().updatePhase(phase)
        invalidate()
    }

    suspend fun deletePhase(id: Long) {
        db.projectDao().deletePhase(id)
        invalidate()
    }

    // ------------------------------------------------------------- syllabus
    suspend fun addSubject(subject: SubjectEntity): Long {
        val id = db.syllabusDao().insertSubject(subject)
        invalidate()
        return id
    }

    suspend fun updateSubject(subject: SubjectEntity) {
        db.syllabusDao().updateSubject(subject)
        invalidate()
    }

    /** Soft delete keeps history; its topics are hidden from planning too. */
    suspend fun deleteSubject(subjectId: Long) {
        val topics = db.syllabusDao().getTopicsBySubject(subjectId)
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.syllabusDao().setSubjectActive(subjectId, false)
            topics.forEach { db.syllabusDao().softDeleteTopic(it.id, now) }
        }
        invalidate()
    }

    suspend fun addTopic(topic: TopicEntity): Long {
        val id = db.syllabusDao().insertTopic(topic)
        invalidate()
        return id
    }

    suspend fun updateTopic(topic: TopicEntity) {
        db.syllabusDao().updateTopic(topic)
        invalidate()
    }

    suspend fun deleteTopic(topicId: Long) {
        db.syllabusDao().softDeleteTopic(topicId, System.currentTimeMillis())
        invalidate()
    }

    suspend fun addSubtopic(topicId: Long, name: String, estimatedHours: Double = 0.0): Long {
        if (name.isBlank()) return 0
        val existing = db.syllabusDao().getSubtopics(topicId)
        val id = db.syllabusDao().insertSubtopic(
            SubtopicEntity(
                topicId = topicId,
                name = name.trim(),
                estimatedHours = estimatedHours,
                orderIndex = existing.size,
            ),
        )
        invalidate()
        return id
    }

    suspend fun updateSubtopic(subtopic: SubtopicEntity) {
        db.syllabusDao().updateSubtopic(subtopic)
        invalidate()
    }

    suspend fun deleteSubtopic(id: Long) {
        db.syllabusDao().deleteSubtopic(id)
        invalidate()
    }

    /**
     * Bulk entry: one topic per line. Optional "| hours | priority" suffixes,
     * e.g. "Seating arrangement | 6 | high".
     */
    suspend fun bulkAddTopics(
        projectId: Long,
        subjectId: Long,
        text: String,
        defaultHours: Double = 4.0,
    ): Int = db.withTransaction {
        val existing = db.syllabusDao().getTopicsBySubject(subjectId)
        var order = existing.size
        var count = 0
        val now = System.currentTimeMillis()
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val parts = line.split("|").map { it.trim() }
            val name = parts[0]
            if (name.isBlank()) return@forEach
            val hours = parts.getOrNull(1)?.toDoubleOrNull()?.coerceIn(0.25, 1000.0) ?: defaultHours
            val priority = when (parts.getOrNull(2)?.lowercase()) {
                "high", "1", "h" -> 1
                "low", "3", "l" -> 3
                else -> 2
            }
            db.syllabusDao().insertTopic(
                TopicEntity(
                    projectId = projectId,
                    subjectId = subjectId,
                    name = name,
                    priority = priority,
                    estimatedHours = hours,
                    orderIndex = order++,
                    createdAt = now,
                ),
            )
            count++
        }
        count
    }

    suspend fun commitImportedSyllabus(projectId: Long, document: SyllabusImportDocument): SyllabusCommitResult = db.withTransaction {
        val project = db.projectDao().getById(projectId) ?: throw IllegalStateException("Project not found.")
        val now = System.currentTimeMillis()
        val phases = db.projectDao().getPhases(projectId)
        val subjects = db.syllabusDao().getSubjects(projectId)
        val topics = db.syllabusDao().getAllTopicsForProject(projectId)
        val allSubtopics = db.syllabusDao().getAllSubtopics()

        val importedPhaseKeys = document.stages.map { it.stageId }.toSet()
        val importedSubjectKeys = document.stages.flatMap { stage -> stage.sections.map { it.sectionId } }.toSet()
        val importedTopicKeys = document.stages.flatMap { stage -> stage.sections.flatMap { section -> section.topics.map { it.topicId } } }.toSet()
        val importedSubtopicKeys = document.stages.flatMap { stage ->
            stage.sections.flatMap { section -> section.topics.flatMap { topic -> topic.subtopics.map { it.subtopicId } } }
        }.toSet()

        val phaseIdByKey = mutableMapOf<String, Long>()
        document.stages.forEachIndexed { stageIndex, stage ->
            val existing = phases.firstOrNull { it.importedKey == stage.stageId }
                ?: phases.firstOrNull { it.name == stage.stageName && it.examDate == (stage.examDate ?: project.endDate) }
            val phase = ExamPhaseEntity(
                id = existing?.id ?: 0,
                projectId = projectId,
                name = stage.stageName.ifBlank { "Imported stage ${stageIndex + 1}" },
                examDate = stage.examDate ?: project.endDate,
                prepDeadline = stage.preparationDeadline,
                totalQuestions = stage.totalQuestions ?: existing?.totalQuestions ?: 0,
                maxMarks = stage.maxMarks ?: existing?.maxMarks ?: 0.0,
                durationMinutes = stage.durationMinutes ?: existing?.durationMinutes ?: 0,
                marksPerCorrect = stage.marksPerCorrect ?: existing?.marksPerCorrect ?: 1.0,
                negativeMarking = stage.negativeMarking ?: existing?.negativeMarking ?: 0.0,
                importedKey = stage.stageId,
                orderIndex = existing?.orderIndex ?: stageIndex,
            )
            val phaseId = if (existing == null) db.projectDao().insertPhase(phase) else {
                db.projectDao().updatePhase(phase)
                existing.id
            }
            phaseIdByKey[stage.stageId] = phaseId
        }

        val subjectIdByKey = mutableMapOf<String, Long>()
        document.stages.forEach { stage ->
            val phaseId = phaseIdByKey[stage.stageId] ?: return@forEach
            stage.sections.forEachIndexed { sectionIndex, section ->
                val existing = subjects.firstOrNull { it.importedKey == section.sectionId }
                    ?: subjects.firstOrNull { it.projectId == projectId && it.phaseId == phaseId && it.name == section.sectionName }
                val subject = SubjectEntity(
                    id = existing?.id ?: 0,
                    projectId = projectId,
                    phaseId = phaseId,
                    importedKey = section.sectionId,
                    name = section.sectionName.ifBlank { "Imported section ${sectionIndex + 1}" },
                    priority = section.priority ?: existing?.priority ?: 2,
                    orderIndex = existing?.orderIndex ?: (subjects.size + sectionIndex),
                    isActive = section.included ?: true,
                    notes = buildImportedNotes(
                        existingNotes = existing?.notes,
                        importedNotes = section.notes,
                        extras = listOf(
                            section.weightagePercent?.let { "Weightage: $it%" },
                            section.questionCount?.likely?.let { "Questions: $it" },
                            section.marks?.likely?.let { "Marks: $it" },
                        ),
                    ),
                )
                val subjectId = if (existing == null) db.syllabusDao().insertSubject(subject) else {
                    db.syllabusDao().updateSubject(subject)
                    existing.id
                }
                subjectIdByKey[section.sectionId] = subjectId
            }
        }

        subjects.filter { it.importedKey != null && it.importedKey !in importedSubjectKeys }.forEach { subject ->
            db.syllabusDao().setSubjectActive(subject.id, false)
        }

        val topicIdByKey = mutableMapOf<String, Long>()
        document.stages.forEach { stage ->
            stage.sections.forEach { section ->
                val subjectId = subjectIdByKey[section.sectionId] ?: return@forEach
                val phaseId = phaseIdByKey[stage.stageId]
                section.topics.forEachIndexed { topicIndex, topic ->
                    val existing = topics.firstOrNull { it.importedKey == topic.topicId }
                        ?: topics.firstOrNull { it.projectId == projectId && it.subjectId == subjectId && it.name == topic.topicName }
                    val included = topic.included ?: true
                    val topicEntity = TopicEntity(
                        id = existing?.id ?: 0,
                        projectId = projectId,
                        subjectId = subjectId,
                        phaseId = phaseId,
                        importedKey = topic.topicId,
                        name = topic.topicName.ifBlank { "Imported topic ${topicIndex + 1}" },
                        priority = topic.priority ?: existing?.priority ?: 2,
                        estimatedHours = existing?.estimatedHours ?: WorkloadEstimator.estimate(
                            WorkloadEstimator.Input(
                                difficulty = topic.difficulty,
                                targetQuestionCount = topic.questionCount?.likely ?: topic.questionCount?.max ?: topic.questionCount?.min,
                                weightagePercent = topic.weightagePercent,
                                subtopicCount = topic.subtopics.size,
                                prerequisiteCount = topic.prerequisites.size,
                            ),
                        ),
                        notes = buildImportedNotes(
                            existingNotes = existing?.notes,
                            importedNotes = topic.notes,
                            extras = listOf(
                                topic.description?.let { "Description: $it" },
                                topic.difficulty?.let { "Difficulty: $it" },
                                topic.mandatory?.let { "Mandatory: $it" },
                                topic.included?.let { "Included: $it" },
                                topic.questionCount?.likely?.let { "Questions: $it" },
                                topic.marks?.likely?.let { "Marks: $it" },
                                topic.weightagePercent?.let { "Weightage: $it%" },
                                topic.weightageBasis?.let { "Weightage basis: $it" },
                                topic.learningObjectives.takeIf { it.isNotEmpty() }?.let { "Learning objectives: ${it.joinToString("; ")}" },
                                topic.sourceIds.takeIf { it.isNotEmpty() }?.let { "Sources: ${it.joinToString(", ")}" },
                            ),
                        ),
                        targetCompletionDate = existing?.targetCompletionDate ?: stage.examDate ?: stage.preparationDeadline,
                        difficulty = topic.difficulty,
                        targetQuestionCount = topic.questionCount?.likely ?: topic.questionCount?.max ?: topic.questionCount?.min,
                        targetMarks = topic.marks?.likely ?: topic.marks?.max ?: topic.marks?.min,
                        weightagePercent = topic.weightagePercent,
                        weightageBasis = topic.weightageBasis,
                        orderIndex = existing?.orderIndex ?: (topics.size + topicIndex),
                        isActive = included && (existing?.isActive ?: true),
                        deletedAt = existing?.deletedAt,
                        createdAt = existing?.createdAt ?: now,
                    )
                    val topicId = if (existing == null) db.syllabusDao().insertTopic(topicEntity) else {
                        db.syllabusDao().updateTopic(topicEntity)
                        existing.id
                    }
                    topicIdByKey[topic.topicId] = topicId

                    val existingSubtopics = db.syllabusDao().getSubtopicsForTopic(topicId)
                    topic.subtopics.forEachIndexed { subtopicIndex, subtopic ->
                        val existingSubtopic = existingSubtopics.firstOrNull { it.importedKey == subtopic.subtopicId }
                            ?: existingSubtopics.firstOrNull { it.name == subtopic.subtopicName }
                        val subtopicEntity = SubtopicEntity(
                            id = existingSubtopic?.id ?: 0,
                            topicId = topicId,
                            name = subtopic.subtopicName.ifBlank { "Imported subtopic ${subtopicIndex + 1}" },
                            importedKey = subtopic.subtopicId,
                            difficulty = subtopic.difficulty,
                            estimatedHours = existingSubtopic?.estimatedHours ?: 0.0,
                            orderIndex = existingSubtopic?.orderIndex ?: (existingSubtopics.size + subtopicIndex),
                        )
                        if (existingSubtopic == null) db.syllabusDao().insertSubtopic(subtopicEntity)
                        else db.syllabusDao().updateSubtopic(subtopicEntity)
                    }

                    // Removed imported subtopics are retained for history; their names may be
                    // duplicated on a later import, which the review screen can resolve.
                }
            }
        }

        document.stages.forEach { stage ->
            stage.sections.forEach { section ->
                section.topics.forEach { topic ->
                    val topicId = topicIdByKey[topic.topicId] ?: return@forEach
                    val existingTopic = db.syllabusDao().getTopic(topicId) ?: return@forEach
                    val prerequisiteId = topic.prerequisites.firstOrNull()?.let { topicIdByKey[it] }
                    if (prerequisiteId != existingTopic.prerequisiteTopicId) {
                        db.syllabusDao().updateTopic(existingTopic.copy(prerequisiteTopicId = prerequisiteId))
                    }
                }
            }
        }

        topics.filter { it.importedKey != null && it.importedKey !in importedTopicKeys }.forEach { topic ->
            db.syllabusDao().setTopicActive(topic.id, false)
        }

        db.syllabusSourceDao().deleteSources(projectId)
        db.syllabusSourceDao().insertSources(
            document.exam.sources.map { source ->
                SyllabusSourceEntity(
                    projectId = projectId,
                    importedKey = source.sourceId,
                    title = source.title,
                    sourceType = source.sourceType,
                    publisher = source.publisher,
                    url = source.url,
                    publicationDate = source.publicationDate,
                    relevantSection = source.relevantSection,
                    reliability = source.reliability,
                    createdAt = now,
                )
            },
        )

        db.syllabusImportDao().insertImport(
            SyllabusImportEntity(
                projectId = projectId,
                schemaVersion = document.schemaVersion,
                importedAt = now,
                status = "committed",
                sourceCount = document.exam.sources.size,
                topicCount = importedTopicKeys.size,
                subtopicCount = importedSubtopicKeys.size,
                warningCount = document.warnings.size,
                errorCount = 0,
                notes = document.exam.notes ?: "",
            ),
        )

        invalidate()
        SyllabusCommitResult(
            phaseCount = document.stages.size,
            subjectCount = importedSubjectKeys.size,
            topicCount = importedTopicKeys.size,
            subtopicCount = importedSubtopicKeys.size,
            sourceCount = document.exam.sources.size,
        )
    }

    private fun buildImportedNotes(
        existingNotes: String?,
        importedNotes: String?,
        extras: List<String?>,
    ): String {
        val imported = buildList {
            importedNotes?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            extras.mapNotNull { it?.trim()?.takeIf { value -> value.isNotEmpty() } }.forEach { add(it) }
        }
        val existing = existingNotes?.trim().orEmpty()
        return when {
            imported.isEmpty() -> existing
            existing.isEmpty() -> imported.joinToString("\\n")
            else -> existing + "\\n" + imported.joinToString("\\n")
        }
    }

    suspend fun saveMasteryTemplate(
        projectId: Long,
        name: String,
        steps: List<String>,
        makeDefault: Boolean,
        templateId: Long? = null,
    ): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val id = if (templateId == null) {
            db.syllabusDao().insertTemplate(
                MasteryTemplateEntity(
                    projectId = projectId,
                    name = name.trim().ifBlank { "Custom cycles" },
                    isBuiltIn = false,
                    isDefault = false,
                    createdAt = now,
                ),
            )
        } else {
            db.syllabusDao().getTemplate(templateId)?.let { existing ->
                db.syllabusDao().updateTemplate(existing.copy(name = name.trim()))
                db.syllabusDao().deleteStepsForTemplate(templateId)
                templateId
            } ?: return@withTransaction 0
        }
        db.syllabusDao().insertSteps(
            steps.filter { it.isNotBlank() }.mapIndexed { index, step ->
                MasteryStepEntity(templateId = id, name = step.trim(), orderIndex = index, isRequired = true)
            },
        )
        if (makeDefault) {
            db.syllabusDao().clearDefaultFlags()
            db.syllabusDao().getTemplate(id)?.let { db.syllabusDao().updateTemplate(it.copy(isDefault = true)) }
            val settings = db.settingsDao().getSettings() ?: AppSettingsEntity()
            db.settingsDao().upsertSettings(settings.copy(defaultMasteryTemplateId = id))
        }
        id
    }

    suspend fun setDefaultMasteryTemplate(templateId: Long) {
        db.withTransaction {
            db.syllabusDao().clearDefaultFlags()
            db.syllabusDao().getTemplate(templateId)?.let { db.syllabusDao().updateTemplate(it.copy(isDefault = true)) }
            val settings = db.settingsDao().getSettings() ?: AppSettingsEntity()
            db.settingsDao().upsertSettings(settings.copy(defaultMasteryTemplateId = templateId))
        }
        invalidate()
    }

    private suspend fun createTemplateInternal(
        projectId: Long?,
        name: String,
        steps: List<String>,
        isDefault: Boolean,
        isBuiltIn: Boolean,
    ): Long {
        val id = db.syllabusDao().insertTemplate(
            MasteryTemplateEntity(
                projectId = projectId,
                name = name,
                isBuiltIn = isBuiltIn,
                isDefault = isDefault,
                createdAt = System.currentTimeMillis(),
            ),
        )
        db.syllabusDao().insertSteps(
            steps.mapIndexed { index, step ->
                MasteryStepEntity(templateId = id, name = step, orderIndex = index, isRequired = true)
            },
        )
        return id
    }

    suspend fun setMasteryStatus(
        topicId: Long,
        stepId: Long,
        status: MasteryStatus,
        questionsAttempted: Int? = null,
        questionsCorrect: Int? = null,
        note: String? = null,
    ) {
        val existing = db.syllabusDao().getProgress(topicId).firstOrNull { it.stepId == stepId }
        val entity = TopicMasteryProgressEntity(
            id = existing?.id ?: 0,
            topicId = topicId,
            stepId = stepId,
            status = status.name,
            completedAt = if (status == MasteryStatus.DONE) System.currentTimeMillis() else null,
            questionsAttempted = questionsAttempted ?: existing?.questionsAttempted ?: 0,
            questionsCorrect = questionsCorrect ?: existing?.questionsCorrect ?: 0,
            note = note ?: existing?.note ?: "",
            updatedAt = System.currentTimeMillis(),
        )
        require(entity.questionsCorrect <= entity.questionsAttempted) {
            "Correct answers cannot exceed attempted questions."
        }
        db.syllabusDao().upsertProgress(entity)
        invalidate()
    }

    // ------------------------------------------------------------- resources
    suspend fun addResource(resource: StudyResourceEntity): Long {
        val id = db.resourceDao().insert(resource)
        invalidate()
        return id
    }

    suspend fun updateResource(resource: StudyResourceEntity) {
        db.resourceDao().update(resource)
        invalidate()
    }

    suspend fun deleteResource(id: Long) {
        db.resourceDao().deleteById(id)
        invalidate()
    }

    /**
     * Updates only the content position of a resource. Study time stays in
     * StudySession, so reading a page or watching a video is not counted twice.
     */
    suspend fun updateResourcePosition(
        resourceId: Long,
        endUnit: Double,
        minutesSpent: Int = 0,
        note: String = "",
    ) {
        val resource = db.resourceDao().getResource(resourceId) ?: return
        val clamped = if (resource.totalUnits > 0) {
            endUnit.coerceIn(0.0, resource.totalUnits)
        } else {
            endUnit.coerceAtLeast(0.0)
        }
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.resourceDao().update(
                resource.copy(
                    currentUnit = clamped,
                    isCompleted = resource.totalUnits > 0 && clamped >= resource.totalUnits - 0.001,
                    lastAccessAt = now,
                ),
            )
            db.resourceDao().insertProgress(
                ResourceProgressEntity(
                    resourceId = resource.id,
                    sessionId = null,
                    date = Dates.format(Dates.today()),
                    startUnit = resource.currentUnit,
                    endUnit = clamped,
                    minutesSpent = minutesSpent.coerceAtLeast(0),
                    note = note,
                    createdAt = now,
                ),
            )
        }
        invalidate()
    }

    suspend fun addVideos(videos: List<VideoItemEntity>) {
        db.resourceDao().insertVideos(videos)
        invalidate()
    }

    suspend fun updateVideo(video: VideoItemEntity) {
        db.resourceDao().updateVideo(video)
        invalidate()
    }

    suspend fun deleteVideo(id: Long) {
        db.resourceDao().deleteVideo(id)
        invalidate()
    }

    suspend fun updateVideoProgress(resourceId: Long, update: VideoProgressUpdate) {
        val video = db.resourceDao().getVideo(update.videoId) ?: return
        val clamped = update.watchedMinutes.coerceIn(0.0, video.durationMinutes.takeIf { it > 0 } ?: update.watchedMinutes)
        val completed = update.isCompleted || (video.durationMinutes > 0 && clamped >= video.durationMinutes - 0.5)
        db.resourceDao().updateVideo(
            video.copy(
                watchedMinutes = clamped,
                isCompleted = completed,
                lastWatchedAt = System.currentTimeMillis(),
            ),
        )
        val all = db.resourceDao().getVideos(resourceId)
        val resource = db.resourceDao().getResource(resourceId)
        if (resource != null) {
            val watched = all.sumOf { it.watchedMinutes }
            val duration = all.sumOf { it.durationMinutes }
            db.resourceDao().update(
                resource.copy(
                    totalUnits = if (duration > 0) duration else resource.totalUnits,
                    currentUnit = watched,
                    contentDurationMinutes = if (duration > 0) duration else resource.contentDurationMinutes,
                    isCompleted = duration > 0 && watched >= duration - 0.5,
                    lastAccessAt = System.currentTimeMillis(),
                ),
            )
        }
        invalidate()
    }

    // ------------------------------------------------------------- availability
    suspend fun saveBasicAvailability(
        projectId: Long,
        weeklyTarget: Double,
        rows: List<Pair<Int, Double>>,
        bonusEnabled: Boolean = true,
    ) = db.withTransaction {
        val now = System.currentTimeMillis()
        val existing = db.availabilityDao().getProfile(projectId)
        val profile = (existing ?: AvailabilityProfileEntity(projectId = projectId)).copy(
            mode = "BASIC",
            weeklyTargetHours = weeklyTarget.coerceIn(0.0, 24.0 * 7),
            bonusEnabled = bonusEnabled,
            updatedAt = now,
        )
        val profileId = if (existing == null) db.availabilityDao().insertProfile(profile)
        else {
            db.availabilityDao().updateProfile(profile)
            existing.id
        }
        val bonusById = db.availabilityDao().getWeekly(profileId).associate { it.dayOfWeek to it.bonusHours }
        db.availabilityDao().upsertWeekly(
            rows.map { (dow, hours) ->
                WeeklyAvailabilityEntity(
                    profileId = profileId,
                    dayOfWeek = dow,
                    regularHours = hours.coerceIn(0.0, 24.0),
                    bonusHours = bonusById[dow] ?: 0.0,
                    isOff = hours <= 0.0,
                )
            },
        )
        invalidate()
    }

    suspend fun saveProfile(profile: AvailabilityProfileEntity): Long {
        val existing = db.availabilityDao().getProfile(profile.projectId)
        val id = if (existing == null) db.availabilityDao().insertProfile(profile)
        else {
            db.availabilityDao().updateProfile(profile.copy(id = existing.id))
            existing.id
        }
        invalidate()
        return id
    }

    suspend fun saveWeekly(rows: List<WeeklyAvailabilityEntity>) {
        db.availabilityDao().upsertWeekly(rows)
        invalidate()
    }

    suspend fun saveShift(shift: ShiftPatternEntity): Long {
        val id = if (shift.id == 0L) db.availabilityDao().insertShift(shift)
        else {
            db.availabilityDao().updateShift(shift)
            shift.id
        }
        invalidate()
        return id
    }

    suspend fun deleteShift(id: Long) {
        db.availabilityDao().deleteShift(id)
        invalidate()
    }

    suspend fun saveOverride(override: DailyAvailabilityOverrideEntity) {
        db.availabilityDao().upsertOverride(override)
        invalidate()
    }

    suspend fun deleteOverride(profileId: Long, date: String) {
        db.availabilityDao().deleteOverride(profileId, date)
        invalidate()
    }

    suspend fun capacityPreview(projectId: Long, weekStart: LocalDate): List<com.preppilot.app.domain.DayCapacity> {
        val snapshot = loadSnapshot(projectId) ?: return emptyList()
        return CapacityEngine.weekCapacity(
            snapshot.profile,
            snapshot.weeklyAvailability,
            snapshot.shifts,
            snapshot.overrides,
            weekStart,
            snapshot.settings.weekStartDay,
        ).days
    }

    // ------------------------------------------------------------- planning
    suspend fun generatePlan(projectId: Long, fromDate: LocalDate = Dates.today()): PlanResult {
        val snapshot = loadSnapshot(projectId) ?: throw IllegalStateException("Project not found.")
        val projectStart = Dates.parse(snapshot.project.startDate) ?: fromDate
        val projectEnd = Dates.parse(snapshot.project.endDate) ?: fromDate
        val start = maxOf(fromDate, projectStart)

        val now = System.currentTimeMillis()
        var profile = snapshot.profile
        var weekly = snapshot.weeklyAvailability
        if (profile == null) {
            val profileId = db.availabilityDao().insertProfile(
                AvailabilityProfileEntity(projectId = projectId, weeklyTargetHours = 20.0, updatedAt = now),
            )
            db.availabilityDao().upsertWeekly(defaultWeekly(profileId))
            profile = db.availabilityDao().getProfile(projectId)
            weekly = profile?.let { db.availabilityDao().getWeekly(it.id) } ?: emptyList()
        }

        val window = DateWindow(start, projectEnd)
        val capacities = CapacityEngine.capacitiesForWindow(
            profile, weekly, snapshot.shifts, snapshot.overrides, window,
        )

        val lockedBlocks = snapshot.blocks.filter {
            it.isLocked && it.status == BlockStatus.PENDING.name &&
                (Dates.parse(it.date)?.let { d -> !d.isBefore(start) } == true)
        }
        val lockedByDate = lockedBlocks.groupBy { it.date }.mapValues { (_, v) -> v.sumOf { it.plannedMinutes } }
        val lockedByTopic = lockedBlocks.filter { it.topicId != null }
            .groupBy { it.topicId!! }.mapValues { (_, v) -> v.sumOf { it.plannedMinutes } }

        val usable = PlanningEngine.usableCapacity(capacities.values.toList(), snapshot.settings, lockedByDate.mapKeys { Dates.parse(it.key) ?: start })
        val actualByTopic = snapshot.sessions
            .filter { it.status != SessionStatus.SKIPPED.name && it.actualMinutes > 0 }
            .groupBy { it.topicId }.mapValues { (_, v) -> v.sumOf { it.actualMinutes } }

        val result = PlanningEngine.buildPlan(
            PlanningEngine.Input(
                project = snapshot.project,
                topics = snapshot.topics,
                subjects = snapshot.subjects,
                phases = snapshot.phases,
                capacities = usable,
                settings = snapshot.settings,
                fromDate = start,
                actualMinutesByTopic = actualByTopic,
                lockedMinutesByTopic = lockedByTopic,
                totalLockedMinutes = lockedBlocks.sumOf { it.plannedMinutes },
            ),
        )
        persistPlan(snapshot, result, start)
        return result
    }

    suspend fun reschedule(projectId: Long): PlanResult = generatePlan(projectId, Dates.today())

    suspend fun clearFuturePlan(projectId: Long, fromDate: LocalDate = Dates.today()) {
        val weekStart = Dates.format(Dates.weekStart(fromDate))
        db.planDao().deletePendingBlocksFrom(projectId, Dates.format(fromDate))
        db.planDao().deleteAllocationsFrom(projectId, weekStart)
        db.planDao().deletePlansFrom(projectId, weekStart)
        invalidate()
    }

    private suspend fun persistPlan(snapshot: ProjectSnapshot, result: PlanResult, start: LocalDate) {
        val ratio = snapshot.settings.learningRatio.coerceIn(0.0, 1.0)
        val revisionShare = (snapshot.settings.revisionSharePct / 100.0).coerceIn(0.0, 1.0)
        val weekStart = Dates.format(Dates.weekStart(start, snapshot.settings.weekStartDay))
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.planDao().deletePendingBlocksFrom(snapshot.project.id, Dates.format(start))
            db.planDao().deleteAllocationsFrom(snapshot.project.id, weekStart)
            db.planDao().deletePlansFrom(snapshot.project.id, weekStart)

            result.weeks.filter { it.plannedMinutes > 0 }.forEach { week ->
                val planId = db.planDao().insertPlan(
                    WeeklyStudyPlanEntity(
                        projectId = snapshot.project.id,
                        weekStartDate = Dates.format(week.weekStart),
                        plannedHours = week.plannedMinutes / 60.0,
                        learningHours = week.learningMinutes / 60.0,
                        practiceHours = week.practiceMinutes / 60.0,
                        revisionHours = week.revisionMinutes / 60.0,
                        generatedAt = now,
                    ),
                )
                val allocations = week.byTopic.mapNotNull { (topicId, minutes) ->
                    if (minutes <= 0) return@mapNotNull null
                    val learning = (minutes * ratio).roundToInt().coerceIn(0, minutes)
                    val rest = minutes - learning
                    val revision = (rest * revisionShare).roundToInt().coerceIn(0, rest)
                    TopicWeeklyAllocationEntity(
                        planId = planId,
                        projectId = snapshot.project.id,
                        topicId = topicId,
                        weekStartDate = Dates.format(week.weekStart),
                        plannedHours = minutes / 60.0,
                        learningHours = learning / 60.0,
                        practiceHours = (rest - revision) / 60.0,
                        revisionHours = revision / 60.0,
                    )
                }
                if (allocations.isNotEmpty()) db.planDao().insertAllocations(allocations)
                val blocks = week.blocks.map { block ->
                    DailyPlanBlockEntity(
                        projectId = snapshot.project.id,
                        date = block.date,
                        topicId = block.topicId,
                        label = block.label,
                        kind = block.kind.name,
                        plannedMinutes = block.minutes,
                        status = BlockStatus.PENDING.name,
                        createdAt = now,
                    )
                }
                if (blocks.isNotEmpty()) db.planDao().insertBlocks(blocks)
            }
            db.projectDao().markPlanGenerated(snapshot.project.id, now, now)
        }
        invalidate()
    }

    suspend fun addManualBlock(block: DailyPlanBlockEntity): Long {
        require(block.plannedMinutes in 1..(24 * 60)) { "A study block must be between 1 minute and 24 hours." }
        require(Dates.parse(block.date) != null) { "Choose a valid date." }
        val id = db.planDao().insertBlock(block)
        invalidate()
        return id
    }

    suspend fun updateBlock(block: DailyPlanBlockEntity) {
        require(block.plannedMinutes in 0..(24 * 60)) { "Block length is not plausible." }
        db.planDao().updateBlock(block)
        invalidate()
    }

    suspend fun setBlockStatus(blockId: Long, status: BlockStatus) {
        db.planDao().setBlockStatus(blockId, status.name)
        invalidate()
    }

    suspend fun toggleBlockLock(blockId: Long) {
        val block = db.planDao().getAllBlocksAllProjects().firstOrNull { it.id == blockId } ?: return
        db.planDao().updateBlock(block.copy(isLocked = !block.isLocked))
        invalidate()
    }

    suspend fun moveBlock(blockId: Long, newDate: LocalDate) {
        val block = db.planDao().getAllBlocksAllProjects().firstOrNull { it.id == blockId } ?: return
        db.planDao().updateBlock(block.copy(date = Dates.format(newDate), status = BlockStatus.PENDING.name))
        invalidate()
    }

    suspend fun deleteBlock(blockId: Long) {
        db.planDao().deleteBlock(blockId)
        invalidate()
    }

    // ------------------------------------------------------------- sessions
    suspend fun logSession(session: NewSession): LogResult {
        session.duplicateCheck()
        val existing = db.sessionDao().getByClientId(session.clientId)
        if (existing != null) return LogResult(existing.id, duplicate = true)
        val date = Dates.format(session.date)
        val actual = if (session.status == SessionStatus.SKIPPED) 0 else session.actualMinutes
        require(actual in 0..(24 * 60)) { "Actual duration must be between 0 and 24 hours." }
        require(session.plannedMinutes in 0..(24 * 60)) { "Planned duration must be between 0 and 24 hours." }
        require(session.questionsAttempted >= 0 && session.questionsCorrect >= 0 && session.questionsIncorrect >= 0) {
            "Question counts cannot be negative."
        }
        require(session.questionsCorrect <= session.questionsAttempted) {
            "Correct answers cannot exceed attempted questions."
        }
        require(session.questionsCorrect + session.questionsIncorrect <= session.questionsAttempted) {
            "Correct + incorrect cannot exceed attempted questions."
        }
        val now = System.currentTimeMillis()
        val id = db.withTransaction {
            val id = db.sessionDao().insert(
                StudySessionEntity(
                    projectId = session.projectId,
                    subjectId = session.subjectId,
                    topicId = session.topicId,
                    subtopicId = session.subtopicId,
                    activityTypeId = session.activityTypeId,
                    resourceId = session.resourceId,
                    date = date,
                    plannedMinutes = session.plannedMinutes,
                    actualMinutes = actual,
                    status = session.status.name,
                    notes = session.notes,
                    questionsAttempted = session.questionsAttempted,
                    questionsCorrect = session.questionsCorrect,
                    questionsIncorrect = session.questionsIncorrect,
                    startedAt = if (session.source == "TIMER") now - actual * 60_000L else null,
                    endedAt = if (session.source == "TIMER") now else null,
                    source = session.source,
                    clientId = session.clientId,
                    createdAt = now,
                ),
            )
            session.blockId?.let { blockId ->
                db.planDao().setBlockStatus(
                    blockId,
                    if (session.status == SessionStatus.SKIPPED) BlockStatus.SKIPPED.name else BlockStatus.DONE.name,
                )
            }
            session.resourceUpdate?.let { update ->
                val resource = db.resourceDao().getResource(update.resourceId)
                if (resource != null) {
                    val clampedEnd = when {
                        resource.totalUnits > 0 -> update.endUnit.coerceIn(0.0, resource.totalUnits)
                        else -> max(0.0, update.endUnit)
                    }
                    val total = resource.totalUnits
                    db.resourceDao().update(
                        resource.copy(
                            currentUnit = max(resource.currentUnit, clampedEnd),
                            isCompleted = total > 0 && max(resource.currentUnit, clampedEnd) >= total - 0.001,
                            lastAccessAt = now,
                        ),
                    )
                    db.resourceDao().insertProgress(
                        ResourceProgressEntity(
                            resourceId = resource.id,
                            sessionId = id,
                            date = date,
                            startUnit = update.startUnit,
                            endUnit = clampedEnd,
                            minutesSpent = update.minutesSpent,
                            note = update.note,
                            createdAt = now,
                        ),
                    )
                }
            }
            id
        }
        session.videoUpdate?.let { updateVideoProgress(session.resourceId ?: 0, it) }
        invalidate()
        return LogResult(id, duplicate = false)
    }

    private fun NewSession.duplicateCheck() {
        require(topicId > 0) { "Choose a topic." }
        require(subjectId > 0) { "Choose a subject." }
    }

    suspend fun deleteSession(id: Long) {
        db.sessionDao().deleteById(id)
        invalidate()
    }

    // ------------------------------------------------------------- mocks
    suspend fun saveMock(mock: MockTestEntity, sections: List<MockSectionScoreEntity>): Long {
        val issues = com.preppilot.app.domain.MockEngine.validate(mock, sections)
        require(issues.isEmpty()) { issues.joinToString("\n") }
        val id = db.withTransaction {
            val id = if (mock.id == 0L) db.mockDao().insertMock(mock)
            else {
                db.mockDao().updateMock(mock)
                mock.id
            }
            db.mockDao().deleteSections(id)
            if (sections.isNotEmpty()) {
                db.mockDao().insertSections(sections.mapIndexed { index, s -> s.copy(id = 0, mockId = id, orderIndex = index) })
            }
            id
        }
        invalidate()
        return id
    }

    suspend fun deleteMock(id: Long) {
        db.mockDao().deleteMock(id)
        invalidate()
    }

    suspend fun saveError(error: ErrorLogEntity): Long {
        require(error.questionsMissed > 0) { "Questions missed must be at least 1." }
        val id = if (error.id == 0L) db.mockDao().insertError(error)
        else {
            db.mockDao().updateError(error)
            error.id
        }
        invalidate()
        return id
    }

    suspend fun deleteError(id: Long) {
        db.mockDao().deleteError(id)
        invalidate()
    }

    // ------------------------------------------------------------- settings
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = db.settingsDao().getSettings() ?: AppSettingsEntity()
        db.settingsDao().upsertSettings(transform(current).copy(id = 1))
        invalidate()
    }

    suspend fun addCustomActivityType(projectId: Long, name: String, category: ActivityCategory, requiresQuestions: Boolean): Long {
        require(name.isNotBlank()) { "Activity name is required." }
        val existing = db.settingsDao().getActivityTypes(projectId)
        val id = db.settingsDao().insertActivityType(
            ActivityTypeEntity(
                projectId = projectId,
                name = name.trim(),
                category = category.name,
                requiresQuestionStats = requiresQuestions,
                isBuiltIn = false,
                orderIndex = existing.size,
            ),
        )
        invalidate()
        return id
    }

    suspend fun deleteCustomActivityType(id: Long) {
        db.settingsDao().deleteCustomActivityType(id)
        invalidate()
    }

    // ------------------------------------------------------------- backup
    suspend fun exportBackup(): String {
        val json = BackupManager.exportJson(db)
        markBackupNow()
        return json
    }

    suspend fun restoreBackup(json: String): RestoreResult {
        val result = BackupManager.restoreJson(db, json)
        invalidate()
        return result
    }

    suspend fun sessionsCsv(): String = BackupManager.sessionsCsv(db)
    suspend fun syllabusCsv(): String = BackupManager.syllabusCsv(db)

    private suspend fun markBackupNow() {
        val meta = db.settingsDao().getSyncMetadata() ?: SyncMetadataEntity(id = 1, deviceId = UUID.randomUUID().toString())
        db.settingsDao().upsertSyncMetadata(meta.copy(lastBackupAt = System.currentTimeMillis(), state = "LOCAL_BACKUP"))
    }

    suspend fun integrity(projectId: Long): List<IntegrityIssue> {
        val snapshot = loadSnapshot(projectId) ?: return emptyList()
        return IntegrityChecker.check(snapshot)
    }

    /** Explicit cloud-sync placeholder. Local operation never depends on it. */
    suspend fun cloudState(): SyncMetadataEntity =
        db.settingsDao().getSyncMetadata() ?: SyncMetadataEntity(id = 1, state = "LOCAL_ONLY")
}
