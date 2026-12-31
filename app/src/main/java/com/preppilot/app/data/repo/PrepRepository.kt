package com.preppilot.app.data.repo

import android.content.Context
import android.util.Log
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
import com.preppilot.app.data.db.GuidedDayProgressEntity
import com.preppilot.app.data.db.GuidedMockResultEntity
import com.preppilot.app.data.db.GuidedPlanEntity
import com.preppilot.app.data.db.GuidedRevisionCompletionEntity
import com.preppilot.app.data.db.ImportSessionEntity
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.MockSectionScoreEntity
import com.preppilot.app.data.db.MockTestEntity
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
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
import com.preppilot.app.data.db.WeeklyReviewEntity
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
import com.preppilot.app.domain.MockEngine
import com.preppilot.app.domain.PlanKind
import com.preppilot.app.domain.PlanResult
import com.preppilot.app.domain.PlanningEngine
import com.preppilot.app.domain.ProjectSnapshot
import com.preppilot.app.domain.RecoveryEngine
import com.preppilot.app.domain.RecoveryPolicy
import com.preppilot.app.domain.RecoveryPreview
import com.preppilot.app.domain.RecoverySettlement
import com.preppilot.app.domain.RecoveryWindowFullException
import com.preppilot.app.domain.ShieldEngine
import com.preppilot.app.domain.ShieldRequiredException
import com.preppilot.app.domain.WorkloadEstimator
import com.preppilot.app.domain.withPolicy
import com.preppilot.app.domain.aiplan.GuidedPlanDocument
import com.preppilot.app.domain.aiplan.GuidedPlanDocumentCodec
import com.preppilot.app.domain.aiplan.GuidedPlanImportResult
import com.preppilot.app.domain.aiplan.GuidedPlanImporter
import com.preppilot.app.domain.aiplan.GuidedPlanNormalizer
import com.preppilot.app.domain.aiplan.GuidedPlanReview
import com.preppilot.app.domain.aiplan.GuidedPlanTopic
import com.preppilot.app.domain.aiplan.GuidedPlanValidator
import com.preppilot.app.domain.aiplan.GuidedMockScoring
import com.preppilot.app.domain.aiplan.GuidedRevisionStatus
import com.preppilot.app.domain.aiplan.GuidedTrackerCodec
import com.preppilot.app.domain.aiplan.GuidedTrackerMockScore
import com.preppilot.app.domain.aiplan.GuidedTrackerTopic
import com.preppilot.app.domain.aiplan.GuidedPlanTracker
import com.preppilot.app.domain.syllabusimport.ConflictChoice
import com.preppilot.app.domain.syllabusimport.FieldMergePolicy
import com.preppilot.app.domain.syllabusimport.ImportCounts
import com.preppilot.app.domain.syllabusimport.ImportMatcher
import com.preppilot.app.domain.syllabusimport.ImportMode
import com.preppilot.app.domain.syllabusimport.ImportOptions
import com.preppilot.app.domain.syllabusimport.ImportRecordTypes
import com.preppilot.app.domain.syllabusimport.ImportSummary
import com.preppilot.app.domain.syllabusimport.KnownImportReferences
import com.preppilot.app.domain.syllabusimport.ImportStep
import com.preppilot.app.domain.syllabusimport.ResolvedResourceParent
import com.preppilot.app.domain.syllabusimport.ResourceTypeAliases
import com.preppilot.app.domain.syllabusimport.SyllabusImportDocument
import com.preppilot.app.domain.syllabusimport.SyllabusStage
import com.preppilot.app.domain.syllabusimport.SyllabusTopic
import com.preppilot.app.domain.syllabusimport.SyllabusImportSerializer
import com.preppilot.app.domain.syllabusimport.UserEditTracker
import com.preppilot.app.domain.ResourceType
import com.preppilot.app.domain.SessionStatus
import com.preppilot.app.domain.WeekAllocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.roundToInt

/** A snapshot read that keeps a load failure visible instead of spinning. */
data class SnapshotLoad(
    val snapshot: ProjectSnapshot? = null,
    val error: String? = null,
)

data class AllSnapshotsLoad(
    val snapshots: List<ProjectSnapshot> = emptyList(),
    val error: String? = null,
)

data class NewProjectDraft(
    val name: String,
    val examName: String,
    val description: String = "",
    val startDate: LocalDate,
    val endDate: LocalDate,
    val language: String = "English",
    val colorArgb: Long = 0xFF0F2A56,
    val priority: Int = 2,
    /** 0 marks an AI-onboarding shell that is completed by the first import. */
    val onboardingStep: Int = 1,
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
) : GuidedPlanImporter, GuidedTrackerRepository {
    private val dataVersion = MutableStateFlow(0L)

    /** One commit at a time per project, even across wizard instances. */
    private val importLocks = ConcurrentHashMap<Long, Mutex>()

    /**
     * Identical requests that overlap in time share one result. A ViewModel
     * normally stops a second tap, but this also protects two wizard instances
     * (or a tap racing a process/state restore) from writing two import rows.
     */
    private data class ImportFlight(
        val document: SyllabusImportDocument,
        val options: ImportOptions,
        val result: CompletableDeferred<ImportSummary> = CompletableDeferred(),
    )

    private val importFlights = ConcurrentHashMap<Long, ImportFlight>()

    /** Serializes guided-plan commits so one fingerprint can never create two projects. */
    private val guidedPlanImportLock = Mutex()

    /** Serializes lazy topic creation and guided mock saves per repository instance. */
    private val guidedTrackerLock = Mutex()

    private fun importLock(projectId: Long): Mutex =
        importLocks.getOrPut(projectId) { Mutex() }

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
    /**
     * Retries transient snapshot failures, then emits [SnapshotLoad.error] so a
     * screen can offer Retry instead of showing an endless spinner.
     */
    fun snapshotLoads(
        projectId: Long,
        retries: Flow<Unit> = flowOf(Unit),
    ): Flow<SnapshotLoad> =
        combine(dataVersion, retries) { version, _ -> version }
            .mapLatest { loadSnapshot(projectId) }
            .retryWhen { cause, attempt ->
                if (cause is CancellationException || attempt >= 2) {
                    false
                } else {
                    delay(250L * (attempt + 1))
                    true
                }
            }
            .map { SnapshotLoad(snapshot = it) }
            .catch { error ->
                Log.e("PrepRepository", "Could not load project $projectId", error)
                emit(SnapshotLoad(error = error.message ?: "Could not load the saved data."))
            }
            .flowOn(Dispatchers.IO)

    fun snapshot(projectId: Long): Flow<ProjectSnapshot?> =
        snapshotLoads(projectId).map { it.snapshot }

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
        val reviews = db.planDao().getReviews(projectId)
        val shieldEvents = db.planDao().getShieldEvents(projectId)
        val guidedPlan = db.guidedPlanDao().getGuidedPlan(projectId)
        val guidedDayProgress = db.guidedTrackerDao().getDayProgress(projectId)
        val guidedRevisionCompletions = db.guidedTrackerDao().getRevisionCompletions(projectId)
        val guidedMockResults = db.guidedTrackerDao().getMockResults(projectId)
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
            reviews = reviews,
            shieldEvents = shieldEvents,
            guidedPlan = guidedPlan,
            guidedDayProgress = guidedDayProgress,
            guidedRevisionCompletions = guidedRevisionCompletions,
            guidedMockResults = guidedMockResults,
            settings = settings,
            syncMetadata = db.settingsDao().getSyncMetadata(),
        )
    }

    suspend fun loadAllSnapshots(): List<ProjectSnapshot> =
        projectsFirst().mapNotNull { loadSnapshot(it.id) }

    /** Refreshes every project whenever any data changes, for combined views. */
    fun allSnapshotsLoads(
        retries: Flow<Unit> = flowOf(Unit),
    ): Flow<AllSnapshotsLoad> =
        combine(projects, dataVersion, retries) { list, _, _ -> list }
            .mapLatest { loadAllSnapshots() }
            .retryWhen { cause, attempt ->
                if (cause is CancellationException || attempt >= 2) {
                    false
                } else {
                    delay(250L * (attempt + 1))
                    true
                }
            }
            .map { AllSnapshotsLoad(snapshots = it) }
            .catch { error ->
                Log.e("PrepRepository", "Could not load all project snapshots", error)
                emit(AllSnapshotsLoad(error = error.message ?: "Could not load the saved data."))
            }
            .flowOn(Dispatchers.IO)

    fun allSnapshots(): Flow<List<ProjectSnapshot>> =
        allSnapshotsLoads().map { it.snapshots }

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
                onboardingStep = draft.onboardingStep,
                createdAt = now,
                updatedAt = now,
            ),
        )
        val profileId = db.availabilityDao().insertProfile(
            AvailabilityProfileEntity(
                projectId = id,
                mode = "BASIC",
                weeklyTargetHours = 23.0,
                // New projects start with a visible, modest recovery window.
                // Projects created before this feature keep the migration
                // default (off) until the person enables it.
                recoveryEnabled = true,
                recoveryMode = "WEEKEND",
                recoveryReservePct = 10.0,
                recoveryDayOfWeek = 0,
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

    // ------------------------------------------------------------- guided plan
    override fun observeGuidedPlan(projectId: Long): Flow<GuidedPlanEntity?> =
        db.guidedPlanDao().observeGuidedPlan(projectId)

    override suspend fun guidedPlan(projectId: Long): GuidedPlanEntity? =
        db.guidedPlanDao().getGuidedPlan(projectId)

    /**
     * Commits a reviewed guided plan atomically.
     *
     * A new project, one exam phase, deterministic syllabus subjects/topics
     * (`gp:` import keys) and one guided plan row are written in a single
     * transaction. No availability profile, weekly plan, daily block, session,
     * mock, mastery row or PlanningEngine call is involved.
     *
     * Re-importing the same canonical document returns the original project
     * instead of creating a duplicate.
     */
    override suspend fun importGuidedPlan(review: GuidedPlanReview): GuidedPlanImportResult =
        guidedPlanImportLock.withLock {
            val today = Dates.today()
            val intake = review.intake.normalized()
            val document = GuidedPlanNormalizer.normalize(review.document, intake, today)
            val validation = GuidedPlanValidator.validate(document)
            require(validation.errors.isEmpty()) {
                validation.errors.joinToString(" ")
            }
            val encoded = GuidedPlanDocumentCodec.encode(document)
            val fingerprint = GuidedPlanDocumentCodec.fingerprint(document)

            var result: GuidedPlanImportResult? = null
            db.withTransaction {
                val existing = db.guidedPlanDao().getByFingerprint(fingerprint)
                if (existing != null) {
                    result = GuidedPlanImportResult(
                        projectId = existing.projectId,
                        guidedPlanId = existing.id,
                        fingerprint = fingerprint,
                        created = false,
                    )
                    return@withTransaction
                }

                val now = System.currentTimeMillis()
                val start = Dates.parse(document.plan.startDate)
                    ?: intake.resolvedStartDate(today)
                val totalDays = document.days.size.takeIf { it > 0 }
                    ?: document.plan.totalDays.coerceAtLeast(1)
                val end = start.plusDays((totalDays - 1).toLong())

                val examName = document.exam.name.trim()
                    .ifBlank { intake.examName.trim() }
                    .ifBlank { "Guided study plan" }
                val authority = document.exam.conductingBody?.trim()?.takeIf { it.isNotEmpty() }
                    ?: intake.conductingBody.trim().takeIf { it.isNotEmpty() }
                val targetPost = document.exam.post?.trim()?.takeIf { it.isNotEmpty() }
                    ?: intake.examName.trim().takeIf { it.isNotEmpty() }

                val projectId = db.projectDao().insert(
                    ProjectEntity(
                        name = examName,
                        examName = examName,
                        description = "",
                        startDate = Dates.format(start),
                        endDate = Dates.format(end),
                        language = "English",
                        colorArgb = 0xFF0F2A56,
                        priority = 2,
                        isArchived = false,
                        onboardingStep = 7,
                        planGeneratedAt = null,
                        examAuthority = authority,
                        targetPost = targetPost,
                        notificationUrl = intake.sourceLink.trim().takeIf { it.isNotEmpty() },
                        createdAt = now,
                        updatedAt = now,
                    ),
                )

                val phaseId = db.projectDao().insertPhase(
                    buildGuidedPhase(projectId, document, intake, start, end),
                )

                val groups = LinkedHashMap<String, MutableList<GuidedPlanTopic>>()
                document.topics.forEach { topic ->
                    val key = "${topic.part.trim().lowercase()}|${topic.section.trim().lowercase()}"
                    groups.getOrPut(key) { mutableListOf() }.add(topic)
                }
                var subjectOrder = 0
                var topicOrder = 0
                groups.forEach { (_, topics) ->
                    val first = topics.first()
                    val part = first.part.trim()
                    val section = first.section.trim()
                    val subjectName = section.ifBlank {
                        if (part.isNotBlank()) "Part ${part.uppercase()}" else "Syllabus"
                    }
                    val subjectKey = "gp:subject:${guidedSlug(part.ifBlank { "general" })}:" +
                        guidedSlug(section.ifBlank { "general" })
                    val subjectPriority = topics.mapNotNull { it.priority }
                        .minOrNull()?.coerceIn(1, 3) ?: 2
                    val subjectId = db.syllabusDao().insertSubject(
                        SubjectEntity(
                            projectId = projectId,
                            phaseId = phaseId,
                            importedKey = subjectKey,
                            name = subjectName,
                            priority = subjectPriority,
                            orderIndex = subjectOrder++,
                            isActive = true,
                            notes = "",
                            origin = "IMPORTED",
                        ),
                    )
                    topics.forEach { topic ->
                        val topicKey = "gp:topic:${guidedSlug(topic.id.ifBlank { "topic-${topicOrder + 1}" })}"
                        val estimated = topic.estimatedHours?.takeIf { it > 0 }
                            ?: DEFAULT_GUIDED_TOPIC_HOURS
                        db.syllabusDao().insertTopic(
                            TopicEntity(
                                projectId = projectId,
                                subjectId = subjectId,
                                phaseId = phaseId,
                                name = topic.name.trim(),
                                priority = (topic.priority ?: 2).coerceIn(1, 3),
                                estimatedHours = estimated,
                                notes = "",
                                importedKey = topicKey,
                                targetQuestionCount = topic.mcqTarget,
                                orderIndex = topicOrder++,
                                isActive = true,
                                createdAt = now,
                                origin = "IMPORTED",
                            ),
                        )
                    }
                }

                val warnings = (review.warnings + validation.warnings).distinct()
                val planId = db.guidedPlanDao().insert(
                    GuidedPlanEntity(
                        projectId = projectId,
                        schemaVersion = document.schemaVersion,
                        fingerprint = fingerprint,
                        documentJson = encoded,
                        warningsJson = JSONArray(warnings).toString(),
                        sourceFormat = review.sourceFormat?.name,
                        promptTemplateId = review.promptTemplateId,
                        promptTemplateVersion = review.promptTemplateVersion,
                        sourceReply = review.rawReply,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                result = GuidedPlanImportResult(
                    projectId = projectId,
                    guidedPlanId = planId,
                    fingerprint = fingerprint,
                    created = true,
                )
            }

            val committed = result
                ?: throw IllegalStateException("Guided plan import did not produce a result.")
            preferences.setSelectedProject(committed.projectId)
            invalidate()
            committed
        }

    private fun buildGuidedPhase(
        projectId: Long,
        document: GuidedPlanDocument,
        intake: com.preppilot.app.domain.aiplan.GuidedPlanIntake,
        start: LocalDate,
        end: LocalDate,
    ): ExamPhaseEntity {
        val pattern = document.pattern
        val sections = JSONArray()
        pattern.parts.forEach { part ->
            val obj = JSONObject()
            obj.put("name", part.name)
            obj.put("maxMarks", part.marks ?: 0.0)
            obj.put("questions", part.questions ?: 0)
            if (part.id.isNotBlank()) obj.put("id", part.id)
            part.qualifyingPercent?.let { obj.put("qualifyingPercent", it) }
            part.qualifyingMarks?.let { obj.put("qualifyingMarks", it) }
            part.targetMinMarks?.let { obj.put("targetMinMarks", it) }
            part.targetMaxMarks?.let { obj.put("targetMaxMarks", it) }
            sections.put(obj)
        }
        val totalQuestions = pattern.totalQuestions
            ?: pattern.parts.sumOf { it.questions ?: 0 }
        val totalMarks = pattern.totalMarks
            ?: pattern.parts.mapNotNull { it.marks }.takeIf { it.isNotEmpty() }?.sum()
            ?: 0.0
        val durationMinutes = pattern.durationMinutes ?: 0
        val negativeMarking = pattern.negativeMarking?.let { kotlin.math.abs(it) } ?: 0.0
        val marksPerCorrect = if (totalQuestions > 0 && totalMarks > 0) {
            totalMarks / totalQuestions
        } else {
            1.0
        }
        val examDate = document.plan.examDate?.let(Dates::parse)?.let(Dates::format)
            ?: intake.examDate?.let(Dates::format)
            ?: Dates.format(end)
        val phaseName = document.exam.name.trim()
            .ifBlank { intake.examName.trim() }
            .ifBlank { "Exam" }
        return ExamPhaseEntity(
            projectId = projectId,
            name = phaseName,
            examDate = examDate,
            prepDeadline = null,
            importedKey = "gp:phase:1",
            totalQuestions = totalQuestions,
            maxMarks = totalMarks,
            durationMinutes = durationMinutes,
            marksPerCorrect = marksPerCorrect,
            negativeMarking = negativeMarking,
            sectionsJson = sections.toString(),
            orderIndex = 0,
        )
    }

    private fun guidedSlug(raw: String): String =
        raw.trim().lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "x" }

    private companion object {
        const val DEFAULT_GUIDED_TOPIC_HOURS = 4.0
    }

    // ------------------------------------------------------- guided tracker
    override fun observeGuidedDayProgress(projectId: Long): Flow<List<GuidedDayProgressEntity>> =
        db.guidedTrackerDao().observeDayProgress(projectId)

    override suspend fun guidedDayProgress(projectId: Long): List<GuidedDayProgressEntity> =
        db.guidedTrackerDao().getDayProgress(projectId)

    override fun observeGuidedRevisionCompletions(projectId: Long): Flow<List<GuidedRevisionCompletionEntity>> =
        db.guidedTrackerDao().observeRevisionCompletions(projectId)

    override suspend fun guidedRevisionCompletions(projectId: Long): List<GuidedRevisionCompletionEntity> =
        db.guidedTrackerDao().getRevisionCompletions(projectId)

    override fun observeGuidedMockResults(projectId: Long): Flow<List<GuidedMockResultEntity>> =
        db.guidedTrackerDao().observeMockResults(projectId)

    override suspend fun guidedMockResults(projectId: Long): List<GuidedMockResultEntity> =
        db.guidedTrackerDao().getMockResults(projectId)

    override fun observeTopics(projectId: Long): Flow<List<TopicEntity>> =
        db.syllabusDao().observeTopics(projectId)

    override fun observeSubjects(projectId: Long): Flow<List<SubjectEntity>> =
        db.syllabusDao().observeSubjects(projectId)

    override fun observeSessions(projectId: Long): Flow<List<StudySessionEntity>> =
        db.sessionDao().observeByProject(projectId)

    override suspend fun setGuidedTechnicalDone(
        projectId: Long,
        dayNumber: Int,
        done: Boolean,
        onDate: LocalDate,
    ) {
        require(dayNumber > 0) { "Day number must be positive." }
        db.withTransaction {
            val dao = db.guidedTrackerDao()
            val existing = dao.getDayProgressFor(projectId, dayNumber)
            val now = System.currentTimeMillis()
            val base = existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)
            val updated = if (done) {
                val doneOn = if (existing?.technicalDone == true) {
                    existing.technicalDoneOn ?: Dates.format(onDate)
                } else {
                    Dates.format(onDate)
                }
                base.copy(
                    technicalDone = true,
                    technicalDoneOn = doneOn,
                    updatedAt = now,
                )
            } else {
                base.copy(
                    technicalDone = false,
                    technicalDoneOn = null,
                    updatedAt = now,
                )
            }
            dao.upsertDayProgress(updated)
            if (!done) {
                dao.deleteRevisionCompletionsForDay(projectId, dayNumber)
            }
        }
        invalidate()
    }

    override suspend fun setGuidedPartADone(
        projectId: Long,
        dayNumber: Int,
        done: Boolean,
        onDate: LocalDate,
    ) {
        require(dayNumber > 0) { "Day number must be positive." }
        db.withTransaction {
            val dao = db.guidedTrackerDao()
            val existing = dao.getDayProgressFor(projectId, dayNumber)
            val now = System.currentTimeMillis()
            val base = existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)
            val updated = if (done) {
                val doneOn = if (existing?.partADone == true) {
                    existing.partADoneOn ?: Dates.format(onDate)
                } else {
                    Dates.format(onDate)
                }
                base.copy(partADone = true, partADoneOn = doneOn, updatedAt = now)
            } else {
                base.copy(partADone = false, partADoneOn = null, updatedAt = now)
            }
            dao.upsertDayProgress(updated)
        }
        invalidate()
    }

    override suspend fun setGuidedChecklistItem(
        projectId: Long,
        dayNumber: Int,
        index: Int,
        checked: Boolean,
        checklistSize: Int,
    ) {
        if (checklistSize <= 0 || index !in 0 until checklistSize) return
        db.withTransaction {
            val dao = db.guidedTrackerDao()
            val existing = dao.getDayProgressFor(projectId, dayNumber)
            val values = GuidedTrackerCodec.decodeChecklist(existing?.checklistJson).toMutableList()
            val normalized = MutableList(checklistSize) { position ->
                values.getOrNull(position) ?: false
            }
            normalized[index] = checked
            val base = existing ?: GuidedDayProgressEntity(projectId = projectId, dayNumber = dayNumber)
            dao.upsertDayProgress(
                base.copy(
                    checklistJson = GuidedTrackerCodec.encodeChecklist(normalized),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        invalidate()
    }

    override suspend fun markGuidedRevision(
        projectId: Long,
        sourceDayNumber: Int,
        cycleIndex: Int,
        status: GuidedRevisionStatus,
        onDate: LocalDate,
    ) {
        require(sourceDayNumber > 0) { "Source day number must be positive." }
        require(cycleIndex >= 0) { "Revision cycle index cannot be negative." }
        require(status == GuidedRevisionStatus.DONE || status == GuidedRevisionStatus.SKIPPED) {
            "Revision status must be DONE or SKIPPED."
        }
        db.withTransaction {
            val dao = db.guidedTrackerDao()
            val existing = dao.getRevisionCompletion(projectId, sourceDayNumber, cycleIndex)
            val base = existing ?: GuidedRevisionCompletionEntity(
                projectId = projectId,
                sourceDayNumber = sourceDayNumber,
                cycleIndex = cycleIndex,
                status = status.name,
            )
            dao.upsertRevisionCompletion(
                base.copy(
                    status = status.name,
                    completedOn = Dates.format(onDate),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
        invalidate()
    }

    suspend fun markGuidedRevision(
        projectId: Long,
        sourceDayNumber: Int,
        cycleIndex: Int,
        status: String,
        onDate: LocalDate,
    ) = markGuidedRevision(
        projectId,
        sourceDayNumber,
        cycleIndex,
        runCatching { GuidedRevisionStatus.valueOf(status.trim().uppercase()) }
            .getOrElse { throw IllegalArgumentException("Revision status must be DONE or SKIPPED.") },
        onDate,
    )

    override suspend fun clearGuidedRevision(projectId: Long, sourceDayNumber: Int, cycleIndex: Int) {
        db.guidedTrackerDao().deleteRevisionCompletion(projectId, sourceDayNumber, cycleIndex)
        invalidate()
    }

    override suspend fun resolveGuidedPracticeTarget(
        projectId: Long,
        dayNumber: Int,
        part: GuidedPracticePart,
    ): GuidedPracticeTarget = guidedTrackerLock.withLock {
        var result: GuidedPracticeTarget? = null
        db.withTransaction {
            val planEntity = db.guidedPlanDao().getGuidedPlan(projectId)
                ?: throw IllegalStateException("No guided plan is imported for this project.")
            val document = GuidedPlanDocumentCodec.decode(planEntity.documentJson)
                ?: throw IllegalStateException("The stored guided plan could not be read.")
            val day = document.days.firstOrNull { it.day == dayNumber }
                ?: throw IllegalArgumentException("Day $dayNumber is not in the guided plan.")
            val phases = db.projectDao().getPhases(projectId)
            val phase = phases.firstOrNull { it.importedKey == "gp:phase:1" } ?: phases.firstOrNull()
            val subjects = db.syllabusDao().getSubjects(projectId)
            val allTopics = db.syllabusDao().getAllTopicsForProject(projectId)
            val activeTopics = allTopics.filter { it.deletedAt == null }
            val subjectsById = subjects.associateBy { it.id }
            val appendixKeys = document.topics.associateBy { "gp:topic:${guidedSlug(it.id)}" }
            fun classify(topic: TopicEntity): com.preppilot.app.domain.aiplan.GuidedMcqPart? {
                val subject = subjectsById[topic.subjectId]
                return GuidedPlanTracker.classifyTopic(
                    document,
                    GuidedTrackerTopic(
                        id = topic.id,
                        name = topic.name,
                        importedKey = topic.importedKey,
                        subjectId = topic.subjectId,
                        subjectName = subject?.name.orEmpty(),
                        subjectImportedKey = subject?.importedKey,
                        createdAt = topic.createdAt,
                    ),
                    appendixKeys,
                )
            }
            fun targetOf(topic: TopicEntity, created: Boolean) = GuidedPracticeTarget(
                subjectId = topic.subjectId,
                topicId = topic.id,
                topicName = topic.name,
                created = created,
            )
            fun existingSubject(key: String): SubjectEntity? =
                subjects.firstOrNull { it.importedKey == key }

            val now = System.currentTimeMillis()
            when (part) {
                GuidedPracticePart.TECHNICAL -> {
                    day.technicalTopicIds.forEach { id ->
                        val key = "gp:topic:${guidedSlug(id)}"
                        activeTopics.firstOrNull { it.importedKey == key }?.let {
                            result = targetOf(it, created = false)
                            return@withTransaction
                        }
                    }
                    val text = day.technicalTopic.trim()
                    if (text.isNotEmpty()) {
                        activeTopics.firstOrNull { topic ->
                            topic.name.trim().equals(text, ignoreCase = true) &&
                                classify(topic) == com.preppilot.app.domain.aiplan.GuidedMcqPart.TECHNICAL
                        }?.let {
                            result = targetOf(it, created = false)
                            return@withTransaction
                        }
                    }
                    val topicName = text.ifBlank { "Day $dayNumber technical" }
                    val topicKey = "gp:day:${guidedSlug(topicName)}"
                    activeTopics.firstOrNull { it.importedKey == topicKey }?.let {
                        result = targetOf(it, created = false)
                        return@withTransaction
                    }
                    val subjectKey = "gp:subject:other-technical"
                    val subject = existingSubject(subjectKey) ?: run {
                        val id = db.syllabusDao().insertSubject(
                            SubjectEntity(
                                projectId = projectId,
                                phaseId = phase?.id,
                                importedKey = subjectKey,
                                name = "Other technical topics",
                                priority = 2,
                                orderIndex = subjects.size,
                                isActive = true,
                                notes = "",
                                origin = "IMPORTED",
                            ),
                        )
                        SubjectEntity(
                            id = id,
                            projectId = projectId,
                            phaseId = phase?.id,
                            importedKey = subjectKey,
                            name = "Other technical topics",
                            priority = 2,
                            orderIndex = subjects.size,
                            isActive = true,
                            notes = "",
                            origin = "IMPORTED",
                        )
                    }
                    val topicId = db.syllabusDao().insertTopic(
                        TopicEntity(
                            projectId = projectId,
                            subjectId = subject.id,
                            phaseId = phase?.id,
                            name = topicName,
                            priority = 2,
                            estimatedHours = 0.0,
                            notes = "",
                            importedKey = topicKey,
                            targetQuestionCount = null,
                            orderIndex = (allTopics.maxOfOrNull { it.orderIndex } ?: -1) + 1,
                            isActive = true,
                            createdAt = now,
                            origin = "IMPORTED",
                        ),
                    )
                    result = GuidedPracticeTarget(
                        subjectId = subject.id,
                        topicId = topicId,
                        topicName = topicName,
                        created = true,
                    )
                }
                GuidedPracticePart.PART_A -> {
                    val text = day.partATopic.trim()
                    val topicName = text.ifBlank { "Day $dayNumber Part A" }
                    if (text.isNotEmpty()) {
                        activeTopics.firstOrNull { topic ->
                            topic.name.trim().equals(text, ignoreCase = true) &&
                                classify(topic) == com.preppilot.app.domain.aiplan.GuidedMcqPart.PART_A
                        }?.let {
                            result = targetOf(it, created = false)
                            return@withTransaction
                        }
                    }
                    val topicKey = "gp:parta:${guidedSlug(topicName)}"
                    activeTopics.firstOrNull { it.importedKey == topicKey }?.let {
                        result = targetOf(it, created = false)
                        return@withTransaction
                    }
                    val subjectKey = "gp:subject:part-a-daily"
                    val subject = existingSubject(subjectKey) ?: run {
                        val id = db.syllabusDao().insertSubject(
                            SubjectEntity(
                                projectId = projectId,
                                phaseId = phase?.id,
                                importedKey = subjectKey,
                                name = "Part A – Daily Practice",
                                priority = 2,
                                orderIndex = subjects.size,
                                isActive = true,
                                notes = "",
                                origin = "IMPORTED",
                            ),
                        )
                        SubjectEntity(
                            id = id,
                            projectId = projectId,
                            phaseId = phase?.id,
                            importedKey = subjectKey,
                            name = "Part A – Daily Practice",
                            priority = 2,
                            orderIndex = subjects.size,
                            isActive = true,
                            notes = "",
                            origin = "IMPORTED",
                        )
                    }
                    val topicId = db.syllabusDao().insertTopic(
                        TopicEntity(
                            projectId = projectId,
                            subjectId = subject.id,
                            phaseId = phase?.id,
                            name = topicName,
                            priority = 2,
                            estimatedHours = 0.0,
                            notes = "",
                            importedKey = topicKey,
                            targetQuestionCount = null,
                            orderIndex = (allTopics.maxOfOrNull { it.orderIndex } ?: -1) + 1,
                            isActive = true,
                            createdAt = now,
                            origin = "IMPORTED",
                        ),
                    )
                    result = GuidedPracticeTarget(
                        subjectId = subject.id,
                        topicId = topicId,
                        topicName = topicName,
                        created = true,
                    )
                }
            }
        }
        invalidate()
        result ?: throw IllegalStateException("Could not resolve a practice topic.")
    }

    override suspend fun saveGuidedMockResult(
        projectId: Long,
        mockNumber: Int,
        input: GuidedMockResultInput,
    ) {
        require(mockNumber > 0) { "Mock number must be positive." }
        guidedTrackerLock.withLock {
            db.withTransaction {
                val planEntity = db.guidedPlanDao().getGuidedPlan(projectId)
                    ?: throw IllegalStateException("No guided plan is imported for this project.")
                val document = GuidedPlanDocumentCodec.decode(planEntity.documentJson)
                    ?: throw IllegalStateException("The stored guided plan could not be read.")
                val pattern = document.pattern
                val dao = db.guidedTrackerDao()
                val existingResult = dao.getMockResult(projectId, mockNumber)
                val now = System.currentTimeMillis()
                val availability = GuidedMockScoring.availability(pattern)
                if (availability.usable) {
                    val countsA = input.partACounts
                    val countsB = input.partBCounts
                    require(countsA != null && countsB != null) {
                        "Part A and Part B counts are required for counts mode."
                    }
                    val scoring = GuidedMockScoring.evaluate(pattern, countsA, countsB)
                    require(scoring.errors.isEmpty()) {
                        scoring.errors.joinToString("\n") { it.message }
                    }
                    val phases = db.projectDao().getPhases(projectId)
                    val phase = phases.firstOrNull { it.importedKey == "gp:phase:1" } ?: phases.firstOrNull()
                    val purpose = document.mocks.firstOrNull { it.number == mockNumber }
                        ?.purpose?.trim().orEmpty()
                    val name = buildString {
                        append("Guided Mock ")
                        append(mockNumber)
                        if (purpose.isNotEmpty()) append(" – ").append(purpose)
                    }
                    val importedKey = "gp:mock:$mockNumber"
                    val existingLinked = existingResult?.linkedMockId?.let { db.mockDao().getMock(it) }
                    val existingByKey = db.mockDao().getMocks(projectId)
                        .firstOrNull { it.importedKey == importedKey }
                    val targetExisting = existingLinked ?: existingByKey
                    val mock = GuidedMockScoring.toMockEntity(
                        result = scoring,
                        projectId = projectId,
                        phaseId = phase?.id,
                        importedKey = importedKey,
                        name = name,
                        date = Dates.format(input.takenOn),
                        durationMinutes = pattern.durationMinutes ?: 0,
                        notes = input.notes.trim(),
                        createdAt = targetExisting?.createdAt ?: now,
                        existingId = targetExisting?.id ?: 0,
                    )
                    val sections = GuidedMockScoring.toSectionEntities(
                        scoring,
                        mockId = targetExisting?.id ?: 0,
                    )
                    val issues = MockEngine.validate(mock, sections)
                    require(issues.isEmpty()) { issues.joinToString("\n") }
                    val mockId = if (targetExisting != null) {
                        db.mockDao().updateMock(mock.copy(id = targetExisting.id, createdAt = targetExisting.createdAt))
                        db.mockDao().deleteSections(targetExisting.id)
                        if (sections.isNotEmpty()) {
                            db.mockDao().insertSections(
                                sections.mapIndexed { index, section ->
                                    section.copy(id = 0, mockId = targetExisting.id, orderIndex = index)
                                },
                            )
                        }
                        targetExisting.id
                    } else {
                        val id = db.mockDao().insertMock(mock)
                        if (sections.isNotEmpty()) {
                            db.mockDao().insertSections(
                                sections.mapIndexed { index, section ->
                                    section.copy(id = 0, mockId = id, orderIndex = index)
                                },
                            )
                        }
                        id
                    }
                    val scores = scoring.parts.map { part ->
                        GuidedTrackerMockScore(
                            partId = part.partId,
                            name = part.name,
                            marks = part.marksObtained,
                            maxMarks = part.maxMarks,
                            correct = part.correct,
                            incorrect = part.incorrect,
                            unattempted = part.unattempted,
                        )
                    }
                    val base = existingResult ?: GuidedMockResultEntity(
                        projectId = projectId,
                        mockNumber = mockNumber,
                        takenOn = Dates.format(input.takenOn),
                    )
                    dao.upsertMockResult(
                        base.copy(
                            scoresJson = GuidedTrackerCodec.encodeScores(scores),
                            partAMarks = scoring.partAMarks,
                            partBMarks = scoring.partBMarks,
                            totalMarks = scoring.totalMarks,
                            takenOn = Dates.format(input.takenOn),
                            notes = input.notes.trim(),
                            linkedMockId = mockId,
                            createdAt = existingResult?.createdAt ?: now,
                            updatedAt = now,
                        ),
                    )
                } else {
                    val manual = GuidedMockScoring.evaluateManual(
                        pattern,
                        input.partAMarks,
                        input.partBMarks,
                    )
                    require(manual.errors.isEmpty()) {
                        manual.errors.joinToString("\n") { it.message }
                    }
                    // Manual mode never keeps a linked Insights mock.
                    existingResult?.linkedMockId?.let { linkedId ->
                        db.mockDao().deleteSections(linkedId)
                        db.mockDao().deleteMock(linkedId)
                    }
                    val pair = GuidedMockScoring.identifyParts(pattern.parts)
                    val scores = listOf(
                        GuidedTrackerMockScore(
                            partId = pair?.first?.id.orEmpty(),
                            name = pair?.first?.name?.trim()?.ifBlank { "Part A" } ?: "Part A",
                            marks = manual.partAMarks ?: 0.0,
                            maxMarks = manual.partAMaxMarks,
                        ),
                        GuidedTrackerMockScore(
                            partId = pair?.second?.id.orEmpty(),
                            name = pair?.second?.name?.trim()?.ifBlank { "Part B" } ?: "Part B",
                            marks = manual.partBMarks ?: 0.0,
                            maxMarks = manual.partBMaxMarks,
                        ),
                    )
                    val base = existingResult ?: GuidedMockResultEntity(
                        projectId = projectId,
                        mockNumber = mockNumber,
                        takenOn = Dates.format(input.takenOn),
                    )
                    dao.upsertMockResult(
                        base.copy(
                            scoresJson = GuidedTrackerCodec.encodeScores(scores),
                            partAMarks = manual.partAMarks,
                            partBMarks = manual.partBMarks,
                            totalMarks = manual.totalMarks,
                            takenOn = Dates.format(input.takenOn),
                            notes = input.notes.trim(),
                            linkedMockId = null,
                            createdAt = existingResult?.createdAt ?: now,
                            updatedAt = now,
                        ),
                    )
                }
            }
            invalidate()
        }
    }

    override suspend fun deleteGuidedMockResult(projectId: Long, mockNumber: Int) {
        guidedTrackerLock.withLock {
            var changed = false
            db.withTransaction {
                val dao = db.guidedTrackerDao()
                val result = dao.getMockResult(projectId, mockNumber) ?: return@withTransaction
                changed = true
                dao.deleteMockResult(projectId, mockNumber)
                result.linkedMockId?.let { linkedId ->
                    val mock = db.mockDao().getMock(linkedId)
                    if (mock != null) {
                        db.mockDao().deleteSections(linkedId)
                        db.mockDao().deleteMock(linkedId)
                    }
                }
            }
            if (changed) invalidate()
        }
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

    /**
     * Removes a shell created for AI onboarding when the user backs out before
     * committing. Returns true only when the project was still a shell; a
     * committed project is left untouched.
     */
    suspend fun discardImportShell(projectId: Long): Boolean {
        val project = db.projectDao().getById(projectId) ?: return false
        if (project.onboardingStep != 0) return false
        db.projectDao().deleteById(projectId)
        // Only called from the Welcome AI path, where the shell is the selection.
        preferences.clearSelectedProject()
        invalidate()
        return true
    }

    /**
     * Fills blank project identity fields. Pass [overwrite] = true only when the
     * user explicitly edits these values in Settings.
     */
    suspend fun updateProjectIdentity(
        projectId: Long,
        examAuthority: String?,
        targetPost: String?,
        notificationUrl: String?,
        overwrite: Boolean = false,
    ) {
        val project = db.projectDao().getById(projectId) ?: return
        fun pick(current: String?, incoming: String?): String? {
            val candidate = incoming?.trim()?.takeIf { it.isNotEmpty() }
            val existing = current?.trim()?.takeIf { it.isNotEmpty() }
            return when {
                overwrite -> candidate ?: existing
                existing == null -> candidate
                else -> existing
            }
        }
        val updated = project.copy(
            examAuthority = pick(project.examAuthority, examAuthority),
            targetPost = pick(project.targetPost, targetPost),
            notificationUrl = pick(project.notificationUrl, notificationUrl),
            updatedAt = System.currentTimeMillis(),
        )
        if (updated == project) return
        db.projectDao().update(updated)
        invalidate()
    }

    // ------------------------------------------------------------- import sessions
    suspend fun createImportSession(projectId: Long, mode: ImportMode): Long {
        val project = db.projectDao().getById(projectId)
        val previous = db.importSessionDao().getLatestSession(projectId)
        val now = System.currentTimeMillis()
        val session = ImportSessionEntity(
            projectId = projectId,
            mode = mode.name,
            status = "DRAFT",
            step = ImportStep.FORM.name,
            examName = project?.examName,
            examAuthority = project?.examAuthority ?: (previous?.examAuthority),
            postApplied = project?.targetPost ?: previous?.postApplied,
            examYear = previous?.examYear,
            stageName = previous?.stageName,
            examDate = previous?.examDate,
            language = project?.language,
            notificationUrl = project?.notificationUrl ?: previous?.notificationUrl,
            materialLinksJson = previous?.materialLinksJson,
            additionalInstructions = previous?.additionalInstructions,
            officialSourceAvailable = previous?.officialSourceAvailable ?: false,
            hasNotificationText = previous?.hasNotificationText ?: false,
            notificationText = previous?.notificationText,
            createdAt = now,
            updatedAt = now,
        )
        val id = db.importSessionDao().insert(session)
        invalidate()
        return id
    }

    suspend fun loadImportSession(id: Long): ImportSessionEntity? = db.importSessionDao().getSession(id)

    fun observeImportSession(id: Long): Flow<ImportSessionEntity?> = db.importSessionDao().observeSession(id)

    suspend fun latestOpenSession(projectId: Long, mode: ImportMode): ImportSessionEntity? =
        db.importSessionDao().getOpenSession(projectId, mode.name)

    suspend fun latestImportSession(projectId: Long): ImportSessionEntity? =
        db.importSessionDao().getLatestSession(projectId)

    /**
     * Import keys that already exist in the project.
     *
     * A materials-only document intentionally carries `stages: []`, so the
     * parser cannot see the syllabus it is enriching. Passing these references
     * keeps valid `topicId`/`sectionId` links instead of dropping them.
     */
    suspend fun knownImportReferences(projectId: Long): KnownImportReferences {
        val subjects = db.syllabusDao().getSubjects(projectId)
        val topics = db.syllabusDao().getAllTopicsForProject(projectId)
        val topicIds = topics.map { it.id }.toSet()
        return KnownImportReferences(
            sourceIds = db.syllabusSourceDao().getSources(projectId)
                .mapNotNull { it.importedKey }
                .toSet(),
            stageIds = db.projectDao().getPhases(projectId)
                .mapNotNull { it.importedKey }
                .toSet(),
            sectionIds = subjects.mapNotNull { it.importedKey }.toSet(),
            topicIds = topics.mapNotNull { it.importedKey }.toSet(),
            subtopicIds = db.syllabusDao().getAllSubtopics()
                .filter { it.topicId in topicIds }
                .mapNotNull { it.importedKey }
                .toSet(),
        )
    }

    suspend fun saveImportSession(session: ImportSessionEntity) {
        db.importSessionDao().update(session.copy(updatedAt = System.currentTimeMillis()))
        invalidate()
    }

    suspend fun saveReviewedDraft(
        id: Long,
        document: SyllabusImportDocument,
        decisions: Map<String, String> = emptyMap(),
        issuesJson: String? = null,
    ) {
        val session = db.importSessionDao().getSession(id) ?: return
        val decisionsJson = if (decisions.isEmpty()) {
            null
        } else {
            JSONObject().apply { decisions.forEach { (key, value) -> put(key, value) } }.toString()
        }
        db.importSessionDao().update(
            session.copy(
                step = ImportStep.REVIEW.name,
                documentJson = SyllabusImportSerializer.toJson(document),
                decisionsJson = decisionsJson,
                issuesJson = issuesJson ?: session.issuesJson,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        invalidate()
    }

    suspend fun completeImportSession(id: Long, importId: Long) {
        val now = System.currentTimeMillis()
        db.withTransaction {
            db.importSessionDao().complete(id, now)
            db.syllabusImportDao().attachSession(importId, id)
        }
        invalidate()
    }

    suspend fun discardImportSession(id: Long) {
        db.importSessionDao().discard(id, System.currentTimeMillis())
        invalidate()
    }

    suspend fun deleteOldImportDrafts(olderThanMillis: Long = 30L * 24 * 60 * 60 * 1000): Int {
        val removed = db.importSessionDao().deleteOldDrafts(System.currentTimeMillis() - olderThanMillis)
        if (removed > 0) invalidate()
        return removed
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
        val existing = db.syllabusDao().getSubject(subject.id)
        val tracked = if (existing == null) {
            subject
        } else {
            subject.copy(
                userEditedFields = UserEditTracker.merge(
                    subject.userEditedFields,
                    UserEditTracker.subjectChanges(existing, subject),
                ),
            )
        }
        db.syllabusDao().updateSubject(tracked)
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
        val existing = db.syllabusDao().getTopic(topic.id)
        val tracked = if (existing == null) {
            topic
        } else {
            topic.copy(
                userEditedFields = UserEditTracker.merge(
                    topic.userEditedFields,
                    UserEditTracker.topicChanges(existing, topic),
                ),
            )
        }
        db.syllabusDao().updateTopic(tracked)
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
    ): Int {
        val result = db.withTransaction {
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
        invalidate()
        return result
    }

    /**
     * Legacy entry point kept for the pre-P4 import screen.
     *
     * It now delegates to the P3 commit engine, so it inherits the fixes:
     * no unconditional deactivation, no `null` wipes, no notes duplication,
     * no source replacement and real resource import. Plan generation stays
     * with the caller (the old screen generates it explicitly).
     */
    suspend fun commitImportedSyllabus(
        projectId: Long,
        document: SyllabusImportDocument,
        estimatedHoursByTopicKey: Map<String, Double> = emptyMap(),
    ): SyllabusCommitResult {
        val snapshot = loadSnapshot(projectId)
            ?: throw IllegalStateException("Project not found.")
        val hasImportedContent = snapshot.subjects.any { it.importedKey != null } ||
            snapshot.topics.any { it.importedKey != null }
        val mode = if (hasImportedContent) ImportMode.FULL_UPDATE else ImportMode.INITIAL
        val summary = commitImport(
            projectId = projectId,
            document = document,
            options = ImportOptions(
                mode = mode,
                archiveMissing = false,
                regeneratePlan = false,
                estimatedHoursByTopicKey = estimatedHoursByTopicKey,
            ),
        )
        return SyllabusCommitResult(
            phaseCount = summary.phases.created + summary.phases.updated,
            subjectCount = summary.subjects.created + summary.subjects.updated,
            topicCount = summary.topics.created + summary.topics.updated,
            subtopicCount = summary.subtopics.created + summary.subtopics.updated,
            sourceCount = summary.sources.created + summary.sources.updated,
        )
    }

    /**
     * P3 transactional commit. Everything that writes rows happens in one Room
     * transaction; plan regeneration runs afterwards because it is expensive
     * and must not roll the import back if it fails.
     *
     * Guarantees:
     * - never deletes syllabus rows;
     * - never touches study sessions, mastery progress, resource progress or plans;
     * - never resets `currentUnit`, `isCompleted`, `watchedMinutes`, `videoRatio`;
     * - missing incoming values never wipe stored values;
     * - deactivation only in FULL_UPDATE when `archiveMissing` is explicitly on,
     *   and only for IMPORTED records.
     */
    suspend fun commitImport(
        projectId: Long,
        document: SyllabusImportDocument,
        options: ImportOptions = ImportOptions(),
    ): ImportSummary {
        while (true) {
            val flight = ImportFlight(document, options)
            val existing = importFlights.putIfAbsent(projectId, flight)
            if (existing != null) {
                if (existing.document == document && existing.options == options) {
                    return existing.result.await()
                }
                // Different documents must not share a result. Wait for the
                // current transaction, then take a fresh turn through the lock.
                existing.result.await()
                continue
            }
            try {
                val summary = importLock(projectId).withLock {
                    commitImportLocked(projectId, document, options)
                }
                flight.result.complete(summary)
                return summary
            } catch (error: Throwable) {
                flight.result.completeExceptionally(error)
                throw error
            } finally {
                importFlights.remove(projectId, flight)
            }
        }
    }

    private suspend fun commitImportLocked(
        projectId: Long,
        document: SyllabusImportDocument,
        options: ImportOptions = ImportOptions(),
    ): ImportSummary {
        val now = System.currentTimeMillis()
        val decisions = options.decisions
        val warnings = mutableListOf<String>()
        val structural = options.mode != ImportMode.MATERIALS_ONLY
        val allowNewTopics = options.mode != ImportMode.MATERIALS_ONLY || options.includeNewTopics

        class Tally {
            var created = 0
            var updated = 0
            var unchanged = 0
            var skipped = 0
            var superseded = 0

            fun result() = ImportCounts(created, updated, unchanged, skipped, superseded)
        }

        val phaseTally = Tally()
        val subjectTally = Tally()
        val topicTally = Tally()
        val subtopicTally = Tally()
        val sourceTally = Tally()
        val resourceTally = Tally()
        val videoTally = Tally()

        val summary = db.withTransaction {
            val project = db.projectDao().getById(projectId)
                ?: throw IllegalStateException("Project not found.")
            val existingPhases = db.projectDao().getPhases(projectId)
            val existingSubjects = db.syllabusDao().getSubjects(projectId)
            val existingTopics = db.syllabusDao().getAllTopicsForProject(projectId)
            val projectTopicIds = existingTopics.map { it.id }.toSet()
            val existingSubtopics = db.syllabusDao().getAllSubtopics()
                .filter { it.topicId in projectTopicIds }
            val existingResources = db.resourceDao().getResources(projectId)
            val existingResourceIds = existingResources.map { it.id }.toSet()
            val existingVideos = db.resourceDao().getAllVideos()
                .filter { it.resourceId in existingResourceIds }
            val existingSources = db.syllabusSourceDao().getSources(projectId)

            val snapshot = ProjectSnapshot(
                project = project,
                phases = existingPhases,
                subjects = existingSubjects,
                topics = existingTopics,
                subtopics = existingSubtopics,
                resources = existingResources,
                videos = existingVideos,
                syllabusSources = existingSources,
            )
            val plan = ImportMatcher.match(document, snapshot, options.reviewEditedKeys)
            warnings += plan.ambiguous.map {
                "${it.reason} (${it.recordType}: ${it.label})"
            }
            val ambiguousKeys = plan.ambiguous.map { it.recordType to it.importedKey }.toSet()
            fun isAmbiguous(type: String, key: String) = (type to key) in ambiguousKeys

            /** Fields the user explicitly chose to take from the import. */
            fun clearedFields(type: String, key: String, fields: List<String>): Set<String> =
                fields.filterTo(mutableSetOf()) { field ->
                    decisions[FieldMergePolicy.decisionKey(type, key, field)] ==
                        ConflictChoice.USE_INCOMING
                }

            val phaseIdByKey = mutableMapOf<String, Long>()
            val subjectIdByKey = mutableMapOf<String, Long>()
            val topicIdByKey = mutableMapOf<String, Long>()
            val topicSubjectIds = existingTopics.associate { it.id to it.subjectId }.toMutableMap()
            if (!structural) {
                phaseIdByKey.putAll(plan.phaseIds)
                subjectIdByKey.putAll(plan.subjectIds)
                topicIdByKey.putAll(plan.topicIds)
            }

            // ----- phases ---------------------------------------------------
            if (structural) {
                var nextPhaseOrder = existingPhases.size
                document.stages.forEachIndexed { index, stage ->
                    if (isAmbiguous(ImportRecordTypes.PHASE, stage.stageId)) {
                        phaseTally.skipped++
                        return@forEachIndexed
                    }
                    val existing = plan.phaseIds[stage.stageId]
                        ?.let { id -> existingPhases.firstOrNull { it.id == id } }
                    val origin = when {
                        existing == null -> FieldMergePolicy.IMPORTED
                        existing.importedKey == null -> FieldMergePolicy.MANUAL
                        else -> FieldMergePolicy.IMPORTED
                    }
                    val userEdited = ""
                    val key = stage.stageId
                    val entity = ExamPhaseEntity(
                        id = existing?.id ?: 0,
                        projectId = projectId,
                        name = mergedString(
                            ImportRecordTypes.PHASE, key, UserEditTracker.NAME,
                            existing?.name, stage.stageName.ifBlank { null },
                            userEdited, origin, decisions,
                        ) ?: existing?.name ?: "Imported stage ${index + 1}",
                        examDate = mergedString(
                            ImportRecordTypes.PHASE, key, "examDate",
                            existing?.examDate, stage.examDate,
                            userEdited, origin, decisions,
                        ) ?: existing?.examDate ?: project.endDate,
                        prepDeadline = mergedString(
                            ImportRecordTypes.PHASE, key, "prepDeadline",
                            existing?.prepDeadline, stage.preparationDeadline,
                            userEdited, origin, decisions,
                        ),
                        importedKey = key,
                        totalQuestions = mergedInt(
                            ImportRecordTypes.PHASE, key, "totalQuestions",
                            existing?.totalQuestions, stage.totalQuestions,
                            userEdited, origin, decisions,
                        ) ?: existing?.totalQuestions ?: 0,
                        maxMarks = mergedDouble(
                            ImportRecordTypes.PHASE, key, "maxMarks",
                            existing?.maxMarks, stage.maxMarks,
                            userEdited, origin, decisions,
                        ) ?: existing?.maxMarks ?: 0.0,
                        durationMinutes = mergedInt(
                            ImportRecordTypes.PHASE, key, "durationMinutes",
                            existing?.durationMinutes, stage.durationMinutes,
                            userEdited, origin, decisions,
                        ) ?: existing?.durationMinutes ?: 0,
                        marksPerCorrect = mergedDouble(
                            ImportRecordTypes.PHASE, key, "marksPerCorrect",
                            existing?.marksPerCorrect, stage.marksPerCorrect,
                            userEdited, origin, decisions,
                        ) ?: existing?.marksPerCorrect ?: 1.0,
                        negativeMarking = mergedDouble(
                            ImportRecordTypes.PHASE, key, "negativeMarking",
                            existing?.negativeMarking, stage.negativeMarking,
                            userEdited, origin, decisions,
                        ) ?: existing?.negativeMarking ?: 0.0,
                        sectionsJson = existing?.sectionsJson ?: "[]",
                        orderIndex = existing?.orderIndex ?: nextPhaseOrder++,
                    )
                    if (existing == null) {
                        phaseIdByKey[key] = db.projectDao().insertPhase(entity)
                        phaseTally.created++
                    } else {
                        phaseIdByKey[key] = existing.id
                        if (entity == existing) {
                            phaseTally.unchanged++
                        } else {
                            db.projectDao().updatePhase(entity)
                            phaseTally.updated++
                        }
                    }
                }
            }

            // ----- subjects -------------------------------------------------
            if (structural) {
                var nextSubjectOrder = existingSubjects.size
                document.stages.forEach { stage ->
                    val phaseId = phaseIdByKey[stage.stageId] ?: return@forEach
                    stage.sections.forEachIndexed { index, section ->
                        if (isAmbiguous(ImportRecordTypes.SUBJECT, section.sectionId)) {
                            subjectTally.skipped++
                            return@forEachIndexed
                        }
                        val existing = plan.subjectIds[section.sectionId]
                            ?.let { id -> existingSubjects.firstOrNull { it.id == id } }
                        val origin = existing?.origin ?: FieldMergePolicy.IMPORTED
                        val userEdited = existing?.userEditedFields ?: ""
                        val key = section.sectionId
                        val incomingNotes = assembleImportedNotes(
                            section.notes,
                            listOf(
                                section.weightagePercent?.let { "Weightage: $it%" },
                                section.questionCount?.likely?.let { "Questions: $it" },
                                section.marks?.likely?.let { "Marks: $it" },
                                section.mandatory?.let { "Mandatory: $it" },
                            ),
                        )
                        val entity = SubjectEntity(
                            id = existing?.id ?: 0,
                            projectId = projectId,
                            phaseId = phaseId,
                            importedKey = key,
                            name = mergedString(
                                ImportRecordTypes.SUBJECT, key, UserEditTracker.NAME,
                                existing?.name, section.sectionName.ifBlank { null },
                                userEdited, origin, decisions,
                            ) ?: existing?.name ?: "Imported section ${index + 1}",
                            priority = mergedInt(
                                ImportRecordTypes.SUBJECT, key, UserEditTracker.PRIORITY,
                                existing?.priority, section.priority,
                                userEdited, origin, decisions,
                            ) ?: existing?.priority ?: 2,
                            colorArgb = existing?.colorArgb,
                            orderIndex = existing?.orderIndex ?: nextSubjectOrder++,
                            isActive = existing?.isActive ?: (section.included ?: true),
                            notes = existing?.notes ?: "",
                            importedNotes = incomingNotes ?: existing?.importedNotes,
                            userEditedFields = UserEditTracker.without(
                                userEdited,
                                clearedFields(ImportRecordTypes.SUBJECT, key, subjectTrackedFields),
                            ),
                            origin = origin,
                        )
                        if (existing == null) {
                            subjectIdByKey[key] = db.syllabusDao().insertSubject(entity)
                            subjectTally.created++
                        } else {
                            subjectIdByKey[key] = existing.id
                            if (entity == existing) {
                                subjectTally.unchanged++
                            } else {
                                db.syllabusDao().updateSubject(entity)
                                subjectTally.updated++
                            }
                        }
                    }
                }
            }

            // ----- topics and subtopics ------------------------------------
            suspend fun upsertTopic(
                stage: SyllabusStage,
                topic: SyllabusTopic,
                topicIndex: Int,
                phaseId: Long?,
                subjectId: Long,
                updateExisting: Boolean,
            ): Long {
                val existing = plan.topicIds[topic.topicId]
                    ?.let { id -> existingTopics.firstOrNull { it.id == id } }
                if (existing != null && !updateExisting) {
                    topicTally.unchanged++
                    return existing.id
                }
                val origin = existing?.origin ?: FieldMergePolicy.IMPORTED
                val userEdited = existing?.userEditedFields ?: ""
                val key = topic.topicId
                val override = options.estimatedHoursByTopicKey[key]?.takeIf { it > 0 }
                val estimatedHours = when {
                    existing != null && override != null -> override
                    existing != null -> existing.estimatedHours
                    override != null -> override
                    topic.estimatedHours != null && topic.estimatedHours > 0 -> topic.estimatedHours
                    else -> WorkloadEstimator.estimate(
                        WorkloadEstimator.Input(
                            difficulty = topic.difficulty,
                            targetQuestionCount = topic.questionCount?.likely
                                ?: topic.questionCount?.max ?: topic.questionCount?.min,
                            weightagePercent = topic.weightagePercent,
                            subtopicCount = topic.subtopics.size,
                            prerequisiteCount = topic.prerequisites.size,
                        ),
                    )
                }
                val incomingNotes = assembleImportedNotes(
                    topic.notes,
                    listOf(
                        topic.description?.let { "Description: $it" },
                        topic.mandatory?.let { "Mandatory: $it" },
                        topic.included?.let { "Included: $it" },
                        topic.questionCount?.likely?.let { "Questions: $it" },
                        topic.marks?.likely?.let { "Marks: $it" },
                        topic.weightagePercent?.let { "Weightage: $it%" },
                        topic.weightageBasis?.let { "Weightage basis: $it" },
                        topic.learningObjectives.takeIf { it.isNotEmpty() }
                            ?.let { "Learning objectives: ${it.joinToString("; ")}" },
                        topic.sourceIds.takeIf { it.isNotEmpty() }
                            ?.let { "Sources: ${it.joinToString(", ")}" },
                    ),
                )
                val entity = TopicEntity(
                    id = existing?.id ?: 0,
                    projectId = projectId,
                    subjectId = subjectId,
                    phaseId = existing?.phaseId ?: phaseId,
                    name = mergedString(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.NAME,
                        existing?.name, topic.topicName.ifBlank { null },
                        userEdited, origin, decisions,
                    ) ?: existing?.name ?: "Imported topic ${topicIndex + 1}",
                    priority = mergedInt(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.PRIORITY,
                        existing?.priority, topic.priority,
                        userEdited, origin, decisions,
                    ) ?: existing?.priority ?: 2,
                    estimatedHours = estimatedHours,
                    notes = existing?.notes ?: "",
                    targetCompletionDate = existing?.targetCompletionDate
                        ?: topic.targetCompletionDate
                        ?: stage.examDate
                        ?: stage.preparationDeadline,
                    importedKey = key,
                    difficulty = mergedString(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.DIFFICULTY,
                        existing?.difficulty, topic.difficulty,
                        userEdited, origin, decisions,
                    ),
                    targetQuestionCount = mergedInt(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.TARGET_QUESTION_COUNT,
                        existing?.targetQuestionCount,
                        topic.questionCount?.likely ?: topic.questionCount?.max ?: topic.questionCount?.min,
                        userEdited, origin, decisions,
                    ),
                    targetMarks = mergedDouble(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.TARGET_MARKS,
                        existing?.targetMarks,
                        topic.marks?.likely ?: topic.marks?.max ?: topic.marks?.min,
                        userEdited, origin, decisions,
                    ),
                    weightagePercent = mergedDouble(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.WEIGHTAGE_PERCENT,
                        existing?.weightagePercent, topic.weightagePercent,
                        userEdited, origin, decisions,
                    ),
                    weightageBasis = mergedString(
                        ImportRecordTypes.TOPIC, key, UserEditTracker.WEIGHTAGE_BASIS,
                        existing?.weightageBasis, topic.weightageBasis,
                        userEdited, origin, decisions,
                    ),
                    masteryTemplateId = existing?.masteryTemplateId,
                    prerequisiteTopicId = existing?.prerequisiteTopicId,
                    orderIndex = existing?.orderIndex ?: topicIndex,
                    isActive = existing?.isActive ?: (topic.included ?: true),
                    deletedAt = existing?.deletedAt,
                    createdAt = existing?.createdAt ?: now,
                    importedNotes = incomingNotes ?: existing?.importedNotes,
                    userEditedFields = UserEditTracker.without(
                        userEdited,
                        clearedFields(ImportRecordTypes.TOPIC, key, topicTrackedFields) +
                            if (override != null) {
                                setOf(UserEditTracker.ESTIMATED_HOURS)
                            } else {
                                emptySet()
                            },
                    ),
                    origin = origin,
                )
                return if (existing == null) {
                    val id = db.syllabusDao().insertTopic(entity)
                    topicSubjectIds[id] = subjectId
                    topicTally.created++
                    id
                } else {
                    topicSubjectIds[existing.id] = subjectId
                    if (entity == existing) {
                        topicTally.unchanged++
                    } else {
                        db.syllabusDao().updateTopic(entity)
                        topicTally.updated++
                    }
                    existing.id
                }
            }

            if (structural) {
                document.stages.forEach { stage ->
                    val phaseId = phaseIdByKey[stage.stageId] ?: return@forEach
                    stage.sections.forEach { section ->
                        val subjectId = subjectIdByKey[section.sectionId] ?: return@forEach
                        section.topics.forEachIndexed { topicIndex, topic ->
                            if (isAmbiguous(ImportRecordTypes.TOPIC, topic.topicId)) {
                                topicTally.skipped++
                            } else {
                                val topicId = upsertTopic(
                                    stage, topic, topicIndex, phaseId, subjectId, updateExisting = true,
                                )
                                topicIdByKey[topic.topicId] = topicId

                                val existingSubtopics =
                                    db.syllabusDao().getSubtopicsForTopic(topicId)
                                var nextSubtopicOrder = existingSubtopics.size
                                topic.subtopics.forEachIndexed { subtopicIndex, subtopic ->
                                    if (isAmbiguous(
                                            ImportRecordTypes.SUBTOPIC, subtopic.subtopicId,
                                        )
                                    ) {
                                        subtopicTally.skipped++
                                        return@forEachIndexed
                                    }
                                    val existingSubtopic = plan.subtopicIds[subtopic.subtopicId]
                                        ?.let { id -> existingSubtopics.firstOrNull { it.id == id } }
                                    val subOrigin = when {
                                        existingSubtopic == null -> FieldMergePolicy.IMPORTED
                                        existingSubtopic.importedKey == null -> FieldMergePolicy.MANUAL
                                        else -> FieldMergePolicy.IMPORTED
                                    }
                                    val subEdited = existingSubtopic?.userEditedFields ?: ""
                                    val subKey = subtopic.subtopicId
                                    val incomingSubNotes = assembleImportedNotes(
                                        subtopic.notes,
                                        listOf(
                                            subtopic.description?.let { "Description: $it" },
                                            subtopic.mandatory?.let { "Mandatory: $it" },
                                            subtopic.questionCount?.likely?.let { "Questions: $it" },
                                            subtopic.weightagePercent?.let { "Weightage: $it%" },
                                        ),
                                    )
                                    val entity = SubtopicEntity(
                                        id = existingSubtopic?.id ?: 0,
                                        topicId = topicId,
                                        name = mergedString(
                                            ImportRecordTypes.SUBTOPIC, subKey, UserEditTracker.NAME,
                                            existingSubtopic?.name, subtopic.subtopicName.ifBlank { null },
                                            subEdited, subOrigin, decisions,
                                        ) ?: existingSubtopic?.name
                                        ?: "Imported subtopic ${subtopicIndex + 1}",
                                        importedKey = subKey,
                                        difficulty = mergedString(
                                            ImportRecordTypes.SUBTOPIC, subKey, UserEditTracker.DIFFICULTY,
                                            existingSubtopic?.difficulty, subtopic.difficulty,
                                            subEdited, subOrigin, decisions,
                                        ),
                                        estimatedHours = existingSubtopic?.estimatedHours
                                            ?: subtopic.estimatedHours ?: 0.0,
                                        isCompleted = existingSubtopic?.isCompleted ?: false,
                                        orderIndex = existingSubtopic?.orderIndex ?: nextSubtopicOrder++,
                                        importedNotes = incomingSubNotes
                                            ?: existingSubtopic?.importedNotes,
                                        userEditedFields = UserEditTracker.without(
                                            subEdited,
                                            clearedFields(
                                                ImportRecordTypes.SUBTOPIC,
                                                subKey,
                                                subtopicTrackedFields,
                                            ),
                                        ),
                                    )
                                    if (existingSubtopic == null) {
                                        db.syllabusDao().insertSubtopic(entity)
                                        subtopicTally.created++
                                    } else if (entity == existingSubtopic) {
                                        subtopicTally.unchanged++
                                    } else {
                                        db.syllabusDao().updateSubtopic(entity)
                                        subtopicTally.updated++
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // Materials-only: never restructure existing syllabus rows.
                document.stages.forEach { stage ->
                    stage.sections.forEach { section ->
                        val subjectId = subjectIdByKey[section.sectionId] ?: return@forEach
                        val phaseId = phaseIdByKey[stage.stageId]
                            ?: existingSubjects.firstOrNull { it.id == subjectId }?.phaseId
                        section.topics.forEachIndexed { topicIndex, topic ->
                            val existingId = plan.topicIds[topic.topicId]
                            when {
                                existingId != null -> {
                                    topicIdByKey[topic.topicId] = existingId
                                    topicTally.unchanged++
                                }
                                allowNewTopics && !isAmbiguous(
                                    ImportRecordTypes.TOPIC, topic.topicId,
                                ) -> {
                                    val id = upsertTopic(
                                        stage, topic, topicIndex, phaseId, subjectId,
                                        updateExisting = false,
                                    )
                                    topicIdByKey[topic.topicId] = id
                                }
                                else -> topicTally.skipped++
                            }
                        }
                    }
                }
            }

            // Resolve prerequisites now that every key has an id.
            document.stages.forEach { stage ->
                stage.sections.forEach { section ->
                    section.topics.forEach { topic ->
                        val topicId = topicIdByKey[topic.topicId] ?: return@forEach
                        val current = db.syllabusDao().getTopic(topicId) ?: return@forEach
                        if (current.prerequisiteTopicId != null) return@forEach
                        val prerequisiteId = topic.prerequisites.firstOrNull()
                            ?.let { topicIdByKey[it] }
                        if (prerequisiteId != null && prerequisiteId != current.id) {
                            db.syllabusDao().updateTopic(
                                current.copy(prerequisiteTopicId = prerequisiteId),
                            )
                        }
                    }
                }
            }

            // ----- sources (upsert, never delete) ---------------------------
            document.exam.sources.forEach { source ->
                if (isAmbiguous(ImportRecordTypes.SOURCE, source.sourceId)) {
                    sourceTally.skipped++
                    return@forEach
                }
                val existing = plan.sourceIds[source.sourceId]
                    ?.let { id -> existingSources.firstOrNull { it.id == id } }
                val origin = when {
                    existing == null -> FieldMergePolicy.IMPORTED
                    existing.importedKey == null -> FieldMergePolicy.MANUAL
                    else -> FieldMergePolicy.IMPORTED
                }
                val key = source.sourceId
                val entity = SyllabusSourceEntity(
                    id = existing?.id ?: 0,
                    projectId = projectId,
                    importedKey = key,
                    title = mergedString(
                        ImportRecordTypes.SOURCE, key, UserEditTracker.NAME,
                        existing?.title, source.title,
                        "", origin, decisions,
                    ) ?: existing?.title ?: "Untitled source",
                    sourceType = mergedString(
                        ImportRecordTypes.SOURCE, key, UserEditTracker.TYPE,
                        existing?.sourceType, source.sourceType,
                        "", origin, decisions,
                    ) ?: existing?.sourceType ?: "website",
                    publisher = mergedString(
                        ImportRecordTypes.SOURCE, key, UserEditTracker.AUTHOR,
                        existing?.publisher, source.publisher,
                        "", origin, decisions,
                    ),
                    url = mergedString(
                        ImportRecordTypes.SOURCE, key, UserEditTracker.URL,
                        existing?.url, source.url,
                        "", origin, decisions,
                    ),
                    publicationDate = mergedString(
                        ImportRecordTypes.SOURCE, key, "publicationDate",
                        existing?.publicationDate, source.publicationDate,
                        "", origin, decisions,
                    ),
                    relevantSection = mergedString(
                        ImportRecordTypes.SOURCE, key, "relevantSection",
                        existing?.relevantSection, source.relevantSection,
                        "", origin, decisions,
                    ),
                    reliability = mergedString(
                        ImportRecordTypes.SOURCE, key, "reliability",
                        existing?.reliability, source.reliability,
                        "", origin, decisions,
                    ),
                    createdAt = existing?.createdAt ?: now,
                )
                if (existing == null) {
                    db.syllabusSourceDao().insertSource(entity)
                    sourceTally.created++
                } else if (entity == existing) {
                    sourceTally.unchanged++
                } else {
                    // The rebuilt entity carries the existing id; inserting it a
                    // second time aborts the whole commit on the primary key.
                    db.syllabusSourceDao().updateSource(entity)
                    sourceTally.updated++
                }
            }

            // ----- resources and videos ------------------------------------
            document.resources.forEach { resource ->
                if (isAmbiguous(ImportRecordTypes.RESOURCE, resource.resourceId)) {
                    resourceTally.skipped++
                    return@forEach
                }
                val parent = plan.resourceParents[resource.resourceId] ?: ResolvedResourceParent()
                val topicId = parent.topicId ?: resource.topicId?.let { topicIdByKey[it] }
                val subtopicId = parent.subtopicId
                val subjectId = parent.subjectId
                    ?: topicId?.let { topicSubjectIds[it] }
                    ?: resource.sectionId?.let { subjectIdByKey[it] }
                val parentUnresolved = (resource.topicId != null && topicId == null) ||
                    (resource.subtopicId != null && subtopicId == null) ||
                    (resource.sectionId != null && subjectId == null)
                if (parentUnresolved || subjectId == null) {
                    resourceTally.skipped++
                    warnings += "Material \"${resource.title}\" has no resolvable parent in this project."
                    return@forEach
                }

                val existing = plan.resourceIds[resource.resourceId]
                    ?.let { id -> existingResources.firstOrNull { it.id == id } }
                val origin = existing?.origin ?: FieldMergePolicy.IMPORTED
                val userEdited = existing?.userEditedFields ?: ""
                val key = resource.resourceId
                val playlistMinutes = resource.playlistItems.sumOf { it.durationMinutes ?: 0.0 }
                val incomingUnits = resource.totalUnits
                    ?: resource.contentDurationMinutes
                    ?: resource.pageCount?.toDouble()
                    ?: playlistMinutes.takeIf { it > 0 }
                val incomingNotes = assembleImportedNotes(
                    resource.notes,
                    listOf(
                        resource.provenance?.let { "Provenance: $it" },
                        resource.confidence?.let { "Confidence: $it" },
                        resource.pageCount?.let { "Pages: $it" },
                    ),
                )
                val entity = StudyResourceEntity(
                    id = existing?.id ?: 0,
                    projectId = projectId,
                    subjectId = subjectId,
                    topicId = topicId,
                    subtopicId = subtopicId,
                    type = mergedString(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.TYPE,
                        existing?.type, ResourceTypeAliases.canonicalName(resource.resourceType),
                        userEdited, origin, decisions,
                    ) ?: existing?.type
                    ?: ResourceTypeAliases.canonicalName(resource.resourceType),
                    title = mergedString(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.NAME,
                        existing?.title, resource.title.ifBlank { null },
                        userEdited, origin, decisions,
                    ) ?: existing?.title ?: "Imported material",
                    url = mergedString(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.URL,
                        existing?.url, resource.url,
                        userEdited, origin, decisions,
                    ),
                    author = mergedString(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.AUTHOR,
                        existing?.author, resource.author,
                        userEdited, origin, decisions,
                    ),
                    notes = existing?.notes ?: "",
                    totalUnits = mergedDouble(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.TOTAL_UNITS,
                        existing?.totalUnits, incomingUnits,
                        userEdited, origin, decisions,
                    ) ?: existing?.totalUnits ?: 0.0,
                    currentUnit = existing?.currentUnit ?: 0.0,
                    contentDurationMinutes = mergedDouble(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.CONTENT_DURATION_MINUTES,
                        existing?.contentDurationMinutes, resource.contentDurationMinutes,
                        userEdited, origin, decisions,
                    ),
                    estimatedStudyMinutes = mergedDouble(
                        ImportRecordTypes.RESOURCE, key, UserEditTracker.ESTIMATED_STUDY_MINUTES,
                        existing?.estimatedStudyMinutes, resource.estimatedStudyMinutes,
                        userEdited, origin, decisions,
                    ),
                    videoRatio = existing?.videoRatio ?: 1.0,
                    isCompleted = existing?.isCompleted ?: false,
                    lastAccessAt = existing?.lastAccessAt,
                    metadataJson = existing?.metadataJson
                        ?: resource.metadataJson?.takeIf { it.isNotBlank() } ?: "{}",
                    createdAt = existing?.createdAt ?: now,
                    importedKey = key,
                    importedNotes = incomingNotes ?: existing?.importedNotes,
                    sourceIdsJson = resource.sourceIds.takeIf { it.isNotEmpty() }
                        ?.let { JSONArray(it).toString() } ?: existing?.sourceIdsJson,
                    provenance = mergedString(
                        ImportRecordTypes.RESOURCE, key, "provenance",
                        existing?.provenance, resource.provenance,
                        userEdited, origin, decisions,
                    ),
                    confidence = mergedString(
                        ImportRecordTypes.RESOURCE, key, "confidence",
                        existing?.confidence, resource.confidence,
                        userEdited, origin, decisions,
                    ),
                    userEditedFields = UserEditTracker.without(
                        userEdited,
                        clearedFields(ImportRecordTypes.RESOURCE, key, resourceTrackedFields),
                    ),
                    origin = origin,
                    lastImportedAt = now,
                )
                val comparable = entity.copy(lastImportedAt = existing?.lastImportedAt)
                val resourceId = when {
                    existing == null -> {
                        resourceTally.created++
                        db.resourceDao().insert(entity)
                    }
                    comparable == existing -> {
                        resourceTally.unchanged++
                        existing.id
                    }
                    else -> {
                        resourceTally.updated++
                        db.resourceDao().update(entity)
                        existing.id
                    }
                }

                val existingVideos = db.resourceDao().getVideos(resourceId)
                var nextVideoOrder = existingVideos.size
                val matchedItems = plan.playlistVideoIds[resource.resourceId].orEmpty()
                resource.playlistItems.forEach { item ->
                    val existingVideo = matchedItems[item.itemId]
                        ?.let { id -> existingVideos.firstOrNull { it.id == id } }
                    val itemTopicId = item.topicId?.let { topicIdByKey[it] } ?: existingVideo?.topicId
                    val entityVideo = VideoItemEntity(
                        id = existingVideo?.id ?: 0,
                        resourceId = resourceId,
                        topicId = itemTopicId,
                        title = item.title.ifBlank { existingVideo?.title ?: "Video ${nextVideoOrder + 1}" },
                        url = item.url?.takeIf { it.isNotBlank() } ?: existingVideo?.url,
                        durationMinutes = item.durationMinutes
                            ?.takeIf { it > 0 }
                            ?: existingVideo?.durationMinutes
                            ?: 0.0,
                        // Content position is user progress: never reset or overwrite.
                        watchedMinutes = existingVideo?.watchedMinutes ?: 0.0,
                        isCompleted = existingVideo?.isCompleted ?: false,
                        orderIndex = existingVideo?.orderIndex ?: nextVideoOrder++,
                        lastWatchedAt = existingVideo?.lastWatchedAt,
                        importedKey = item.itemId,
                    )
                    if (existingVideo == null) {
                        db.resourceDao().insertVideo(entityVideo)
                        videoTally.created++
                    } else if (entityVideo == existingVideo) {
                        videoTally.unchanged++
                    } else {
                        db.resourceDao().updateVideo(entityVideo)
                        videoTally.updated++
                    }
                }
            }

            // ----- archive missing (FULL_UPDATE, explicit, IMPORTED only) ---
            if (structural && options.mode == ImportMode.FULL_UPDATE &&
                options.archiveMissing && document.stages.isNotEmpty()
            ) {
                val keepSubjectKeys = document.stages
                    .flatMap { stage -> stage.sections.map { it.sectionId } }
                    .toSet()
                existingSubjects.filter {
                    it.importedKey != null &&
                        it.importedKey !in keepSubjectKeys &&
                        it.origin == FieldMergePolicy.IMPORTED &&
                        it.isActive
                }.forEach {
                    db.syllabusDao().setSubjectActive(it.id, false)
                    subjectTally.superseded++
                }
                val keepTopicKeys = document.stages
                    .flatMap { stage ->
                        stage.sections.flatMap { section -> section.topics.map { it.topicId } }
                    }
                    .toSet()
                existingTopics.filter {
                    it.importedKey != null &&
                        it.importedKey !in keepTopicKeys &&
                        it.origin == FieldMergePolicy.IMPORTED &&
                        it.isActive && it.deletedAt == null
                }.forEach {
                    db.syllabusDao().setTopicActive(it.id, false)
                    topicTally.superseded++
                }
            }

            // ----- exam identity: fill blanks, or replace a shell's placeholders -----
            val identity = document.exam
            val incomingExamName = identity.examName.trim().takeIf { it.isNotEmpty() }
            val filledProject = if (project.onboardingStep == 0) {
                project.copy(
                    name = incomingExamName ?: project.name,
                    examName = incomingExamName ?: project.examName,
                    examAuthority = identity.conductingBody?.takeIf { it.isNotBlank() }
                        ?: project.examAuthority,
                    targetPost = identity.targetPost?.takeIf { it.isNotBlank() }
                        ?: project.targetPost,
                    notificationUrl = identity.notificationUrl?.takeIf { it.isNotBlank() }
                        ?: project.notificationUrl,
                    onboardingStep = 7,
                )
            } else {
                project.copy(
                    examName = project.examName.takeIf { it.isNotBlank() } ?: identity.examName,
                    examAuthority = project.examAuthority
                        ?: identity.conductingBody?.takeIf { it.isNotBlank() },
                    targetPost = project.targetPost
                        ?: identity.targetPost?.takeIf { it.isNotBlank() },
                    notificationUrl = project.notificationUrl
                        ?: identity.notificationUrl?.takeIf { it.isNotBlank() },
                )
            }
            if (filledProject != project) {
                db.projectDao().update(filledProject.copy(updatedAt = now))
            }

            val createdTotal = listOf(
                phaseTally, subjectTally, topicTally, subtopicTally,
                sourceTally, resourceTally, videoTally,
            ).sumOf { it.created }
            val updatedTotal = listOf(
                phaseTally, subjectTally, topicTally, subtopicTally,
                sourceTally, resourceTally, videoTally,
            ).sumOf { it.updated }
            val unchangedTotal = listOf(
                phaseTally, subjectTally, topicTally, subtopicTally,
                sourceTally, resourceTally, videoTally,
            ).sumOf { it.unchanged }
            val skippedTotal = listOf(
                phaseTally, subjectTally, topicTally, subtopicTally,
                sourceTally, resourceTally, videoTally,
            ).sumOf { it.skipped }
            val supersededTotal = listOf(subjectTally, topicTally).sumOf { it.superseded }
            val noChanges = createdTotal == 0 && updatedTotal == 0 &&
                skippedTotal == 0 && supersededTotal == 0

            val importId = db.syllabusImportDao().insertImport(
                SyllabusImportEntity(
                    projectId = projectId,
                    schemaVersion = document.schemaVersion,
                    importedAt = now,
                    status = if (noChanges) "NO_CHANGES" else "committed",
                    sourceCount = document.exam.sources.size,
                    topicCount = document.stages.sumOf { stage ->
                        stage.sections.sumOf { section -> section.topics.size }
                    },
                    subtopicCount = document.stages.sumOf { stage ->
                        stage.sections.sumOf { section ->
                            section.topics.sumOf { topic -> topic.subtopics.size }
                        }
                    },
                    warningCount = document.warnings.size + warnings.size,
                    errorCount = 0,
                    notes = document.exam.notes ?: "",
                    mode = options.mode.name,
                    sessionId = options.sessionId,
                    materialCount = document.resources.size,
                    createdCount = createdTotal,
                    updatedCount = updatedTotal,
                    unchangedCount = unchangedTotal,
                    skippedCount = skippedTotal,
                    supersededCount = supersededTotal,
                    promptTemplateId = options.promptTemplateId,
                    promptTemplateVersion = options.promptTemplateVersion,
                ),
            )
            options.sessionId?.let { sessionId ->
                db.importSessionDao().complete(sessionId, now)
                db.syllabusImportDao().attachSession(importId, sessionId)
            }

            ImportSummary(
                importId = importId,
                mode = options.mode,
                phases = phaseTally.result(),
                subjects = subjectTally.result(),
                topics = topicTally.result(),
                subtopics = subtopicTally.result(),
                sources = sourceTally.result(),
                resources = resourceTally.result(),
                videos = videoTally.result(),
                warnings = warnings.toList(),
                conflictsResolved = decisions.size,
                ambiguous = plan.ambiguous,
            )
        }

        invalidate()

        val regenerate = options.regeneratePlan
            ?: (options.mode != ImportMode.MATERIALS_ONLY)
        if (!regenerate) return summary
        return try {
            generatePlan(projectId)
            summary.copy(planRegenerated = true)
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            summary.copy(planError = error.message ?: "Plan generation failed.")
        }
    }

    private val subjectTrackedFields = listOf(
        UserEditTracker.NAME,
        UserEditTracker.PRIORITY,
        UserEditTracker.NOTES,
        UserEditTracker.PHASE_ID,
    )

    private val topicTrackedFields = listOf(
        UserEditTracker.NAME,
        UserEditTracker.PRIORITY,
        UserEditTracker.ESTIMATED_HOURS,
        UserEditTracker.DIFFICULTY,
        UserEditTracker.TARGET_QUESTION_COUNT,
        UserEditTracker.TARGET_MARKS,
        UserEditTracker.WEIGHTAGE_PERCENT,
        UserEditTracker.WEIGHTAGE_BASIS,
        UserEditTracker.NOTES,
        UserEditTracker.TARGET_COMPLETION_DATE,
    )

    private val subtopicTrackedFields = listOf(
        UserEditTracker.NAME,
        UserEditTracker.DIFFICULTY,
    )

    private val resourceTrackedFields = listOf(
        UserEditTracker.NAME,
        UserEditTracker.TYPE,
        UserEditTracker.URL,
        UserEditTracker.AUTHOR,
        UserEditTracker.TOTAL_UNITS,
        UserEditTracker.ESTIMATED_STUDY_MINUTES,
        UserEditTracker.CONTENT_DURATION_MINUTES,
        UserEditTracker.NOTES,
        UserEditTracker.TOPIC_ID,
        UserEditTracker.SUBTOPIC_ID,
    )

    private fun mergedString(
        recordType: String,
        importedKey: String,
        field: String,
        current: String?,
        incoming: String?,
        userEditedFields: String?,
        origin: String?,
        decisions: Map<String, ConflictChoice>,
    ): String? = if (FieldMergePolicy.useIncoming(
            recordType = recordType,
            importedKey = importedKey,
            field = field,
            current = current,
            incoming = incoming,
            userEditedFields = userEditedFields,
            origin = origin,
            decisions = decisions,
        )
    ) {
        incoming
    } else {
        current
    }

    private fun mergedInt(
        recordType: String,
        importedKey: String,
        field: String,
        current: Int?,
        incoming: Int?,
        userEditedFields: String?,
        origin: String?,
        decisions: Map<String, ConflictChoice>,
    ): Int? = if (FieldMergePolicy.useIncoming(
            recordType = recordType,
            importedKey = importedKey,
            field = field,
            current = current,
            incoming = incoming,
            userEditedFields = userEditedFields,
            origin = origin,
            decisions = decisions,
        )
    ) {
        incoming
    } else {
        current
    }

    private fun mergedDouble(
        recordType: String,
        importedKey: String,
        field: String,
        current: Double?,
        incoming: Double?,
        userEditedFields: String?,
        origin: String?,
        decisions: Map<String, ConflictChoice>,
    ): Double? = if (FieldMergePolicy.useIncoming(
            recordType = recordType,
            importedKey = importedKey,
            field = field,
            current = current,
            incoming = incoming,
            userEditedFields = userEditedFields,
            origin = origin,
            decisions = decisions,
        )
    ) {
        incoming
    } else {
        current
    }

    /**
     * AI notes are separate from the user's own [notes]. They are replaced on
     * each import (never appended), and a blank import never clears them.
     */
    private fun assembleImportedNotes(importedNotes: String?, extras: List<String?>): String? {
        val parts = buildList {
            importedNotes?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            extras.mapNotNull { it?.trim()?.takeIf { value -> value.isNotEmpty() } }
                .forEach { add(it) }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString("\n")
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
        val existing = db.resourceDao().getResource(resource.id)
        val tracked = if (existing == null) {
            resource
        } else {
            resource.copy(
                userEditedFields = UserEditTracker.merge(
                    resource.userEditedFields,
                    UserEditTracker.resourceChanges(existing, resource),
                ),
            )
        }
        db.resourceDao().update(tracked)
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

    suspend fun addSubjectPlaylist(
        projectId: Long,
        subjectId: Long,
        title: String,
        url: String?,
        topicDurations: List<Pair<Long, Double>>,
    ): Long = db.withTransaction {
        val now = System.currentTimeMillis()
        val totalMinutes = topicDurations.sumOf { it.second }
        val resourceId = db.resourceDao().insert(
            StudyResourceEntity(
                projectId = projectId,
                subjectId = subjectId,
                topicId = null,
                type = "PLAYLIST",
                title = title.trim().ifBlank { "Subject playlist" },
                url = url?.takeIf { it.isNotBlank() },
                totalUnits = totalMinutes,
                contentDurationMinutes = totalMinutes,
                videoRatio = 1.0,
                createdAt = now,
            ),
        )
        val videos = topicDurations.mapIndexed { index, (topicId, minutes) ->
            VideoItemEntity(
                resourceId = resourceId,
                topicId = topicId,
                title = db.syllabusDao().getTopic(topicId)?.name ?: "Topic ${index + 1}",
                url = url?.takeIf { it.isNotBlank() },
                durationMinutes = minutes,
                orderIndex = index,
            )
        }
        if (videos.isNotEmpty()) db.resourceDao().insertVideos(videos)
        invalidate()
        resourceId
    }

    suspend fun addVideos(videos: List<VideoItemEntity>) {
        db.resourceDao().insertVideos(videos)
        invalidate()
    }

    /** Replaces the topic durations in a subject playlist while preserving watch progress. */
    suspend fun updateSubjectPlaylist(
        resourceId: Long,
        title: String,
        url: String?,
        topicDurations: List<Pair<Long, Double>>,
    ): Unit = db.withTransaction {
        val resource = db.resourceDao().getResource(resourceId)
            ?: throw IllegalArgumentException("Playlist not found.")
        require(resource.type == "PLAYLIST") { "This resource is not a playlist." }

        db.resourceDao().update(
            resource.copy(
                title = title.trim().ifBlank { resource.title },
                url = url?.takeIf { it.isNotBlank() },
                lastAccessAt = System.currentTimeMillis(),
            ),
        )
        val existing = db.resourceDao().getVideos(resourceId)
        val retainedTopicIds = topicDurations.map { it.first }.toSet()

        existing.filter { it.topicId != null && it.topicId !in retainedTopicIds }.forEach { video ->
            db.resourceDao().deleteVideo(video.id)
        }
        topicDurations.forEachIndexed { index, (topicId, minutes) ->
            val topic = db.syllabusDao().getTopic(topicId)
            val current = existing.firstOrNull { it.topicId == topicId }
            if (current == null) {
                db.resourceDao().insertVideo(
                    VideoItemEntity(
                        resourceId = resourceId,
                        topicId = topicId,
                        title = topic?.name ?: "Topic ${index + 1}",
                        url = url?.takeIf { it.isNotBlank() },
                        durationMinutes = minutes.coerceAtLeast(0.0),
                        orderIndex = index,
                    ),
                )
            } else {
                val watched = current.watchedMinutes.coerceAtLeast(0.0)
                val nextWatched = if (minutes > 0) watched.coerceAtMost(minutes) else watched
                db.resourceDao().updateVideo(
                    current.copy(
                        topicId = topicId,
                        title = topic?.name ?: current.title,
                        durationMinutes = minutes.coerceAtLeast(0.0),
                        watchedMinutes = nextWatched,
                        isCompleted = current.isCompleted && (minutes <= 0.0 || nextWatched >= minutes - 0.5),
                        orderIndex = index,
                    ),
                )
            }
        }
        refreshPlaylistTotals(resourceId)
        invalidate()
    }

    suspend fun updateVideo(video: VideoItemEntity) {
        val current = db.resourceDao().getVideo(video.id) ?: return
        val clamped = if (video.durationMinutes > 0) {
            video.copy(watchedMinutes = video.watchedMinutes.coerceAtLeast(0.0).coerceAtMost(video.durationMinutes))
        } else {
            video.copy(watchedMinutes = video.watchedMinutes.coerceAtLeast(0.0))
        }
        db.resourceDao().updateVideo(clamped)
        refreshPlaylistTotals(clamped.resourceId)
        invalidate()
    }

    suspend fun deleteVideo(id: Long) {
        val video = db.resourceDao().getVideo(id) ?: return
        db.resourceDao().deleteVideo(id)
        refreshPlaylistTotals(video.resourceId)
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

    private suspend fun refreshPlaylistTotals(resourceId: Long) {
        val resource = db.resourceDao().getResource(resourceId) ?: return
        if (resource.type != "PLAYLIST") return
        val videos = db.resourceDao().getVideos(resourceId)
        val watched = videos.sumOf { it.watchedMinutes.coerceAtLeast(0.0) }
        val duration = videos.sumOf { it.durationMinutes.coerceAtLeast(0.0) }
        db.resourceDao().update(
            resource.copy(
                totalUnits = duration,
                currentUnit = watched,
                contentDurationMinutes = duration,
                isCompleted = duration > 0 && watched >= duration - 0.5,
            ),
        )
    }

    // ------------------------------------------------------------- availability
    suspend fun saveBasicAvailability(
        projectId: Long,
        weeklyTarget: Double,
        rows: List<Pair<Int, Double>>,
        bonusEnabled: Boolean = true,
        recovery: RecoveryPolicy? = null,
    ) = db.withTransaction {
        val now = System.currentTimeMillis()
        val existing = db.availabilityDao().getProfile(projectId)
        var profile = (existing ?: AvailabilityProfileEntity(projectId = projectId)).copy(
            mode = "BASIC",
            weeklyTargetHours = weeklyTarget.coerceIn(0.0, 24.0 * 7),
            bonusEnabled = bonusEnabled,
            updatedAt = now,
        )
        // Saving availability and the recovery window together keeps the wizard
        // and Availability screen to a single write.
        recovery?.let { profile = profile.withPolicy(it) }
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
    suspend fun generatePlan(projectId: Long, fromDate: LocalDate = Dates.today()): PlanResult =
        withContext(Dispatchers.Default) {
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
            // Recovery blocks already placed are real work: they reduce the day
            // and the topic's remaining minutes. But they are *not* subtracted
            // from usable capacity here, because the recovery window itself
            // accounts for them (otherwise the reserve would be counted twice).
            val recoveryLocked = lockedBlocks.filter { it.isRecovery }
            val otherLocked = lockedBlocks.filter { !it.isRecovery }
            val lockedByDate = otherLocked.groupBy { it.date }.mapValues { (_, v) -> v.sumOf { it.plannedMinutes } }
            val lockedByTopic = lockedBlocks.filter { it.topicId != null }
                .groupBy { it.topicId!! }.mapValues { (_, v) -> v.sumOf { it.plannedMinutes } }
            val existingRecoveryByDate = recoveryLocked
                .groupBy { it.date }
                .mapValues { (_, v) -> v.sumOf { it.plannedMinutes } }
                .mapKeys { Dates.parse(it.key) ?: start }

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
                    totalLockedMinutes = otherLocked.sumOf { it.plannedMinutes },
                    recovery = RecoveryPolicy.from(profile),
                    existingRecoveryByDate = existingRecoveryByDate,
                ),
            )
            persistPlan(snapshot, result, start)
            result
        }

    suspend fun reschedule(projectId: Long): PlanResult = generatePlan(projectId, Dates.today())

    // ------------------------------------------------------- weekly recovery
    suspend fun recoveryPolicy(projectId: Long): RecoveryPolicy =
        RecoveryPolicy.from(db.availabilityDao().getProfile(projectId))

    suspend fun saveRecoveryPolicy(projectId: Long, policy: RecoveryPolicy) = db.withTransaction {
        val now = System.currentTimeMillis()
        val existing = db.availabilityDao().getProfile(projectId)
        val base = existing ?: AvailabilityProfileEntity(projectId = projectId, updatedAt = now)
        val updated = base.withPolicy(policy).copy(updatedAt = now)
        if (existing == null) db.availabilityDao().insertProfile(updated)
        else db.availabilityDao().updateProfile(updated)
        invalidate()
    }

    /** Read-only preview for the Home banner and the recovery screen. */
    suspend fun recoveryPreview(
        projectId: Long,
        today: LocalDate = Dates.today(),
    ): RecoveryPreview? = withContext(Dispatchers.Default) {
        loadSnapshot(projectId)?.let { RecoveryEngine.preview(it, today) }
    }

    /**
     * Records a "not now": the banner stays quiet for the rest of the day and
     * nothing in the plan changes.
     */
    suspend fun dismissRecovery(projectId: Long, today: LocalDate = Dates.today()) {
        val snapshot = loadSnapshot(projectId) ?: return
        val policy = RecoveryPolicy.from(snapshot.profile)
        if (!policy.active) return
        val weekStartDay = snapshot.settings.weekStartDay.coerceIn(1, 7)
        val target = RecoveryEngine.targetWeekStart(
            today, weekStartDay, policy, Dates.parse(snapshot.project.endDate),
        )
        val now = System.currentTimeMillis()
        db.withTransaction {
            val existing = db.planDao().getReviewForTarget(projectId, Dates.format(target))
            when {
                existing == null -> db.planDao().insertReview(
                    WeeklyReviewEntity(
                        projectId = projectId,
                        sourceWeekStartDate = Dates.format(target.minusWeeks(1)),
                        targetWeekStartDate = Dates.format(target),
                        status = "DISMISSED",
                        notes = "Postponed by the user.",
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
                existing.status != "SETTLED" -> db.planDao().updateReview(
                    existing.copy(status = "DISMISSED", notes = "Postponed by the user.", updatedAt = now),
                )
            }
        }
        invalidate()
    }

    /**
     * Closes the pending carry-over work without placing it. Topics and future
     * plans are untouched; the shield balance and streak reset to zero.
     */
    suspend fun skipRecovery(projectId: Long, today: LocalDate = Dates.today()): RecoverySettlement {
        val snapshot = loadSnapshot(projectId) ?: throw IllegalStateException("Project not found.")
        val preview = RecoveryEngine.preview(snapshot, today)
            ?: throw IllegalStateException("Weekly recovery is off for this project.")
        val now = System.currentTimeMillis()
        val review = db.withTransaction {
            val planDao = db.planDao()
            val skipIds = preview.carryItems.map { it.sourceBlockId } + preview.ignoredBlocks.map { it.first }
            val blocks = planDao.getAllBlocks(projectId).associateBy { it.id }
            skipIds.forEach { id ->
                val block = blocks[id] ?: return@forEach
                if (block.status == BlockStatus.PENDING.name && !block.isLocked) {
                    planDao.updateBlock(
                        block.copy(
                            status = BlockStatus.SKIPPED.name,
                            note = appendNote(block.note, "closed in weekly review"),
                        ),
                    )
                }
            }
            val existing = planDao.getReviewForTarget(projectId, Dates.format(preview.targetWeekStart))
            val row = if (existing?.status == "SETTLED") {
                // A settled week can still have overflow carry left over. Closing
                // those blocks must not erase the settlement's placement, shield
                // or streak record.
                existing.copy(
                    notes = appendNote(
                        existing.notes,
                        "Closed ${skipIds.size} remaining missed block(s).",
                    ),
                    updatedAt = now,
                )
            } else {
                (existing ?: WeeklyReviewEntity(
                    projectId = projectId,
                    sourceWeekStartDate = Dates.format(preview.sourceWeekStart),
                    targetWeekStartDate = Dates.format(preview.targetWeekStart),
                    createdAt = now,
                    updatedAt = now,
                )).copy(
                    status = "DISMISSED",
                    plannedMinutes = preview.plannedMinutes,
                    completedMinutes = preview.completedMinutes,
                    carriedMinutes = preview.carryMinutes,
                    placedMinutes = 0,
                    overflowMinutes = 0,
                    reservedMinutes = preview.reservedMinutes,
                    batches = (existing?.batches ?: 0) + 1,
                    shieldSpent = false,
                    shieldEarned = false,
                    streakAfter = 0,
                    clean = preview.cleanSourceWeek,
                    notes = appendNote(existing?.notes ?: "", "Skipped the weekly review."),
                    updatedAt = now,
                )
            }
            if (existing == null) {
                val id = planDao.insertReview(row)
                planDao.getReviews(projectId).first { it.id == id }
            } else {
                planDao.updateReview(row)
                row
            }
        }
        invalidate()
        return if (review.status == "SETTLED") {
            RecoverySettlement.fromReview(review)
        } else {
            RecoverySettlement(
                review = review,
                placedMinutes = 0,
                overflowMinutes = 0,
                shieldSpent = false,
                shieldEarned = false,
                streakAfter = 0,
            )
        }
    }

    /**
     * Accepts a recovery review: creates locked recovery blocks inside the
     * window, closes the source blocks, spends at most one shield per target
     * week and records the review. Placement is recomputed here; a preview is
     * never trusted as the write source.
     */
    suspend fun settleRecovery(
        projectId: Long,
        today: LocalDate = Dates.today(),
        includeSourceBlockIds: Set<Long>? = null,
        allowWithoutShield: Boolean = false,
        recordWhenNothing: Boolean = false,
    ): RecoverySettlement {
        val snapshot = loadSnapshot(projectId) ?: throw IllegalStateException("Project not found.")
        val preview = RecoveryEngine.preview(snapshot, today)
            ?: throw IllegalStateException("Weekly recovery is off for this project.")
        val selected = preview.carryItems.filter {
            includeSourceBlockIds == null || it.sourceBlockId in includeSourceBlockIds
        }
        if (selected.isEmpty() && !recordWhenNothing) {
            throw IllegalStateException("There is no unfinished work to recover.")
        }
        val minBlock = snapshot.settings.minStudyBlockMinutes
        val (plannedPlacements, plannedOverflow) = RecoveryEngine.place(selected, preview.slots, minBlock)
        if (plannedPlacements.isEmpty() && plannedOverflow > 0) {
            throw RecoveryWindowFullException(plannedOverflow)
        }

        val now = System.currentTimeMillis()
        val weekStartDay = snapshot.settings.weekStartDay.coerceIn(1, 7)
        val target = preview.targetWeekStart
        val source = preview.sourceWeekStart

        val settlement = db.withTransaction {
            val planDao = db.planDao()
            val targetText = Dates.format(target)
            val existing = planDao.getReviewForTarget(projectId, targetText)
            if (recordWhenNothing && selected.isEmpty() && existing != null &&
                (existing.status == "SETTLED" ||
                    (existing.status == "DISMISSED" && existing.batches > 0))
            ) {
                return@withTransaction RecoverySettlement.fromReview(existing)
            }
            val currentBlocks = planDao.getAllBlocks(projectId).associateBy { it.id }
            val events = planDao.getShieldEvents(projectId)
            val sourceText = Dates.format(source)
            val spentThisWeek = events.any {
                it.type == ShieldEngine.TYPE_SPENT && it.weekStartDate == targetText
            }
            val earnedAlready = events.any {
                it.type == ShieldEngine.TYPE_EARNED && it.weekStartDate == sourceText
            }

            // Re-validate the selection against current state: a block edited or
            // ticked while the screen was open must not be moved again.
            val stillOpen = selected.filter { item ->
                val block = currentBlocks[item.sourceBlockId]
                block != null && block.status == BlockStatus.PENDING.name && !block.isLocked
            }
            val dropped = selected.size - stillOpen.size
            val (placements, overflow) = if (stillOpen.isEmpty()) {
                emptyList<com.preppilot.app.domain.RecoveryPlacement>() to 0
            } else {
                RecoveryEngine.place(stillOpen, preview.slots, minBlock)
            }
            val carried = stillOpen.sumOf { it.minutes }
            val placed = placements.sumOf { it.minutes }

            if (placed == 0 && !recordWhenNothing && selected.isNotEmpty()) {
                // Blocked by the re-validation (everything changed underneath).
                throw IllegalStateException("The unfinished work changed while the review was open. Reopen it.")
            }

            var shieldSpent = false
            var shieldEarned = false
            val balance = ShieldEngine.balance(events)
            if (placed > 0) {
                if (balance <= 0 && !spentThisWeek && !allowWithoutShield) {
                    throw ShieldRequiredException(target)
                }
                if (balance > 0 && !spentThisWeek) {
                    planDao.insertShieldEvent(
                        RecoveryShieldEventEntity(
                            projectId = projectId,
                            type = ShieldEngine.TYPE_SPENT,
                            reason = "Recovery week of ${Dates.pretty(target)}",
                            weekStartDate = targetText,
                            createdAt = now,
                        ),
                    )
                    shieldSpent = true
                }
                placements.forEach { placement ->
                    planDao.insertBlock(
                        DailyPlanBlockEntity(
                            projectId = projectId,
                            date = Dates.format(placement.date),
                            topicId = placement.topicId,
                            label = placement.label,
                            kind = placement.kind,
                            plannedMinutes = placement.minutes,
                            status = BlockStatus.PENDING.name,
                            isLocked = true,
                            note = "Recovered from week of ${Dates.pretty(source)}",
                            createdAt = now,
                            isRecovery = true,
                        ),
                    )
                }
                val placedBySource = placements.groupBy { it.sourceBlockId }
                stillOpen.forEach { item ->
                    val block = currentBlocks[item.sourceBlockId] ?: return@forEach
                    val targetDate = placedBySource[item.sourceBlockId]?.firstOrNull()?.date
                    if (targetDate != null) {
                        planDao.updateBlock(
                            block.copy(
                                status = BlockStatus.MOVED.name,
                                note = appendNote(block.note, "recovered to ${Dates.pretty(targetDate)}"),
                            ),
                        )
                    }
                    // Unplaced work stays PENDING so it can be recovered later.
                }
            }

            val firstBatch = existing == null || existing.batches == 0
            val previousStreak = snapshot.reviews
                .firstOrNull { it.targetWeekStartDate == Dates.format(source) }
                ?.streakAfter ?: 0
            var streak = existing?.streakAfter ?: previousStreak
            var clean = existing?.clean ?: false
            if (firstBatch) {
                clean = ShieldEngine.isCleanWeek(snapshot.blocks, snapshot.sessions, source, weekStartDay)
                val canEarn = clean && balance < ShieldEngine.MAX_SHIELDS && !earnedAlready &&
                    ShieldEngine.roll(projectId, source, balance, previousStreak)
                if (canEarn) {
                    planDao.insertShieldEvent(
                        RecoveryShieldEventEntity(
                            projectId = projectId,
                            type = ShieldEngine.TYPE_EARNED,
                            reason = "Clean week of ${Dates.pretty(source)}",
                            weekStartDate = Dates.format(source),
                            createdAt = now,
                        ),
                    )
                    shieldEarned = true
                }
                streak = ShieldEngine.streakAfter(
                    previousStreak = previousStreak,
                    cleanSourceWeek = clean,
                    placedMinutes = placed,
                    shieldSpent = shieldSpent || spentThisWeek,
                    shieldAlreadySpentThisWeek = spentThisWeek,
                    sourceWeekHadPlan = preview.sourceWeekHadPlan,
                )
            }

            val totalCarried = (existing?.carriedMinutes ?: 0) + carried
            val totalPlaced = (existing?.placedMinutes ?: 0) + placed
            val row = (existing ?: WeeklyReviewEntity(
                projectId = projectId,
                sourceWeekStartDate = Dates.format(source),
                targetWeekStartDate = targetText,
                createdAt = now,
                updatedAt = now,
            )).copy(
                status = "SETTLED",
                plannedMinutes = preview.plannedMinutes,
                completedMinutes = preview.completedMinutes,
                carriedMinutes = totalCarried,
                placedMinutes = totalPlaced,
                overflowMinutes = (totalCarried - totalPlaced).coerceAtLeast(0),
                reservedMinutes = preview.reservedMinutes,
                batches = (existing?.batches ?: 0) + 1,
                shieldSpent = (existing?.shieldSpent ?: false) || shieldSpent,
                shieldEarned = (existing?.shieldEarned ?: false) || shieldEarned || earnedAlready,
                streakAfter = streak,
                clean = clean,
                placementsJson = mergePlacements(existing?.placementsJson, placements, now),
                notes = buildString {
                    if (dropped > 0) append("$dropped block(s) changed while the review was open. ")
                    if (overflow > 0) append("${Dates.formatMinutes(overflow)} did not fit. ")
                },
                updatedAt = now,
            )
            val saved = if (existing == null) {
                val id = planDao.insertReview(row)
                planDao.getReviews(projectId).first { it.id == id }
            } else {
                planDao.updateReview(row)
                row
            }
            RecoverySettlement(
                review = saved,
                placedMinutes = totalPlaced,
                overflowMinutes = row.overflowMinutes,
                shieldSpent = row.shieldSpent,
                shieldEarned = row.shieldEarned,
                streakAfter = streak,
            )
        }
        invalidate()
        return settlement
    }

    /**
     * Records a clean week (or any check-in with no carry) so the streak and
     * shield roll progress even when there is nothing to recover.
     */
    suspend fun settleCleanWeek(
        projectId: Long,
        today: LocalDate = Dates.today(),
    ): RecoverySettlement {
        val snapshot = loadSnapshot(projectId) ?: throw IllegalStateException("Project not found.")
        val preview = RecoveryEngine.preview(snapshot, today)
            ?: throw IllegalStateException("Weekly recovery is off for this project.")
        if (preview.hasWork) {
            throw IllegalStateException(
                "There is unfinished work to recover; use the weekly recovery review.",
            )
        }
        preview.existingReview?.let { existing ->
            if (existing.status == "SETTLED" ||
                (existing.status == "DISMISSED" && existing.batches > 0)
            ) {
                return RecoverySettlement.fromReview(existing)
            }
        }
        return settleRecovery(
            projectId = projectId,
            today = today,
            includeSourceBlockIds = emptySet(),
            recordWhenNothing = true,
        )
    }

    private fun appendNote(existing: String, addition: String): String =
        if (existing.isBlank()) addition else "$existing · $addition"

    private fun mergePlacements(
        existingJson: String?,
        placements: List<com.preppilot.app.domain.RecoveryPlacement>,
        batchAt: Long,
    ): String {
        val array = runCatching {
            if (existingJson.isNullOrBlank()) org.json.JSONArray() else org.json.JSONArray(existingJson)
        }.getOrElse { org.json.JSONArray() }
        placements.forEach { placement ->
            array.put(
                org.json.JSONObject()
                    .put("date", Dates.format(placement.date))
                    .put("topicId", placement.topicId)
                    .put("kind", placement.kind)
                    .put("minutes", placement.minutes)
                    .put("sourceBlockId", placement.sourceBlockId)
                    .put("batchAt", batchAt),
            )
        }
        return array.toString()
    }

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
    override suspend fun logSession(session: NewSession): LogResult {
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
