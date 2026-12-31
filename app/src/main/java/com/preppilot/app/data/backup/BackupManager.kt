package com.preppilot.app.data.backup

import androidx.room.withTransaction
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
import com.preppilot.app.data.db.MasteryStepEntity
import com.preppilot.app.data.db.MasteryTemplateEntity
import com.preppilot.app.data.db.MockSectionScoreEntity
import com.preppilot.app.data.db.MockTestEntity
import com.preppilot.app.data.db.NotificationRecordEntity
import com.preppilot.app.data.db.PrepDatabase
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.ResourceProgressEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.SyllabusImportEntity
import com.preppilot.app.data.db.SyllabusSourceEntity
import com.preppilot.app.data.db.SyncMetadataEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import com.preppilot.app.data.db.TopicWeeklyAllocationEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.data.db.WeeklyReviewEntity
import com.preppilot.app.data.db.WeeklyStudyPlanEntity
import com.preppilot.app.data.db.RecoveryShieldEventEntity
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

data class RestoreResult(
    val projects: Int,
    val sessions: Int,
    val warnings: List<String>,
)

/**
 * Versioned, self-describing backup format.
 *
 * v1 layout:
 * { "format": "preppilot-backup", "version": 1, "exportedAt": ISO-8601,
 *   "app": "...", "data": { "projects": [...], ... } }
 *
 * Restore is transactional: either the entire backup is applied or nothing is.
 * PDF files themselves are not embedded; only their URIs and progress metadata
 * are stored, and Android may not be able to reopen a URI from another device.
 */
object BackupManager {

    const val FORMAT = "preppilot-backup"
    const val VERSION = 5
    const val APP = "PrepPilot Android 1.0.0"

    suspend fun exportJson(db: PrepDatabase): String {
        val dao = db.backupDao()
        val data = JSONObject()
        data.put("projects", JSONArray().apply { dao.projects().forEach { put(it.toJson()) } })
        data.put("examPhases", JSONArray().apply { dao.phases().forEach { put(it.toJson()) } })
        data.put("subjects", JSONArray().apply { dao.subjects().forEach { put(it.toJson()) } })
        data.put("topics", JSONArray().apply { dao.topics().forEach { put(it.toJson()) } })
        data.put("subtopics", JSONArray().apply { dao.subtopics().forEach { put(it.toJson()) } })
        data.put("syllabusSources", JSONArray().apply { dao.syllabusSources().forEach { put(it.toJson()) } })
        data.put("syllabusImports", JSONArray().apply { dao.syllabusImports().forEach { put(it.toJson()) } })
        data.put("masteryTemplates", JSONArray().apply { dao.templates().forEach { put(it.toJson()) } })
        data.put("masterySteps", JSONArray().apply { dao.steps().forEach { put(it.toJson()) } })
        data.put("masteryProgress", JSONArray().apply { dao.masteryProgress().forEach { put(it.toJson()) } })
        data.put("resources", JSONArray().apply { dao.resources().forEach { put(it.toJson()) } })
        data.put("videoItems", JSONArray().apply { dao.videos().forEach { put(it.toJson()) } })
        data.put("resourceProgress", JSONArray().apply { dao.resourceProgress().forEach { put(it.toJson()) } })
        data.put("availabilityProfiles", JSONArray().apply { dao.profiles().forEach { put(it.toJson()) } })
        data.put("weeklyAvailability", JSONArray().apply { dao.weekly().forEach { put(it.toJson()) } })
        data.put("shiftPatterns", JSONArray().apply { dao.shifts().forEach { put(it.toJson()) } })
        data.put("availabilityOverrides", JSONArray().apply { dao.overrides().forEach { put(it.toJson()) } })
        data.put("weeklyPlans", JSONArray().apply { dao.plans().forEach { put(it.toJson()) } })
        data.put("weeklyAllocations", JSONArray().apply { dao.allocations().forEach { put(it.toJson()) } })
        data.put("planBlocks", JSONArray().apply { dao.blocks().forEach { put(it.toJson()) } })
        data.put("sessions", JSONArray().apply { dao.sessions().forEach { put(it.toJson()) } })
        data.put("mockTests", JSONArray().apply { dao.mocks().forEach { put(it.toJson()) } })
        data.put("mockSections", JSONArray().apply { dao.sections().forEach { put(it.toJson()) } })
        data.put("errorLog", JSONArray().apply { dao.errors().forEach { put(it.toJson()) } })
        data.put("activityTypes", JSONArray().apply { dao.activityTypes().forEach { put(it.toJson()) } })
        data.put("settings", JSONArray().apply { dao.settings().forEach { put(it.toJson()) } })
        data.put("notifications", JSONArray().apply { dao.notifications().forEach { put(it.toJson()) } })
        data.put("syncMetadata", JSONArray().apply { dao.syncMetadata().forEach { put(it.toJson()) } })
        data.put("weeklyReviews", JSONArray().apply { dao.weeklyReviews().forEach { put(it.toJson()) } })
        data.put("recoveryShields", JSONArray().apply { dao.recoveryShields().forEach { put(it.toJson()) } })
        data.put("guidedPlans", JSONArray().apply { dao.guidedPlans().forEach { put(it.toJson()) } })
        data.put("guidedDayProgress", JSONArray().apply { dao.guidedDayProgress().forEach { put(it.toJson()) } })
        data.put("guidedRevisionCompletions", JSONArray().apply { dao.guidedRevisionCompletions().forEach { put(it.toJson()) } })
        data.put("guidedMockResults", JSONArray().apply { dao.guidedMockResults().forEach { put(it.toJson()) } })

        val root = JSONObject()
        root.put("format", FORMAT)
        root.put("version", VERSION)
        root.put("exportedAt", Instant.now().toString())
        root.put("app", APP)
        root.put("data", data)
        return root.toString(2)
    }

    suspend fun restoreJson(db: PrepDatabase, raw: String): RestoreResult {
        val root = runCatching { JSONObject(raw) }
            .getOrElse { throw IllegalArgumentException("This file is not valid JSON.") }
        val format = root.optString("format")
        if (format != FORMAT) {
            throw IllegalArgumentException("Not a PrepPilot backup (format=\"$format\").")
        }
        val version = root.optInt("version", 0)
        if (version > VERSION) {
            throw IllegalArgumentException("Backup version $version is newer than this app supports (v$VERSION).")
        }
        val data = root.optJSONObject("data") ?: throw IllegalArgumentException("Backup contains no data section.")
        val warnings = mutableListOf<String>()
        if (version < 3) {
            warnings += "This backup predates weekly recovery; recovery history is empty and existing projects start with the window off."
        }
        if (version < 4) {
            warnings += "This backup predates guided AI plans; guided plans are empty."
        }
        if (version < 5) {
            warnings += "This backup predates guided plan tracking; tracker progress is empty and guided mock results are empty."
        }

        val projects = data.array("projects").map { it.toProject() }
        val phases = data.array("examPhases").map { it.toPhase() }
        val subjects = data.array("subjects").map { it.toSubject() }
        val topics = data.array("topics").map { it.toTopic() }
        val subtopics = data.array("subtopics").map { it.toSubtopic() }
        val syllabusSources = data.array("syllabusSources").map { it.toSyllabusSource() }
        val syllabusImports = data.array("syllabusImports").map { it.toSyllabusImport() }
        val templates = data.array("masteryTemplates").map { it.toTemplate() }
        val steps = data.array("masterySteps").map { it.toStep() }
        val masteryProgress = data.array("masteryProgress").map { it.toMasteryProgress() }
        val resources = data.array("resources").map { it.toResource() }
        val videos = data.array("videoItems").map { it.toVideo() }
        val resourceProgress = data.array("resourceProgress").map { it.toResourceProgress() }
        val profiles = data.array("availabilityProfiles").map { it.toProfile() }
        val weekly = data.array("weeklyAvailability").map { it.toWeekly() }
        val shifts = data.array("shiftPatterns").map { it.toShift() }
        val overrides = data.array("availabilityOverrides").map { it.toOverride() }
        val plans = data.array("weeklyPlans").map { it.toPlan() }
        val allocations = data.array("weeklyAllocations").map { it.toAllocation() }
        val blocks = data.array("planBlocks").map { it.toBlock() }
        val sessions = data.array("sessions").map { it.toSession() }
        val mocks = data.array("mockTests").map { it.toMock() }
        val sections = data.array("mockSections").map { it.toSection() }
        val errors = data.array("errorLog").map { it.toError() }
        val activityTypes = data.array("activityTypes").map { it.toActivityType() }
        val settings = data.array("settings").map { it.toSettings() }
        val notifications = data.array("notifications").map { it.toNotification() }
        val sync = data.array("syncMetadata").map { it.toSync() }
        val reviews = data.array("weeklyReviews").map { it.toWeeklyReview() }
        val shields = data.array("recoveryShields").map { it.toRecoveryShield() }
        val guidedPlans = data.array("guidedPlans").map { it.toGuidedPlan() }
        val dayProgress = data.array("guidedDayProgress").map { it.toGuidedDayProgress() }
        val revisionCompletions = data.array("guidedRevisionCompletions").map { it.toGuidedRevisionCompletion() }
        val guidedMockResults = data.array("guidedMockResults").map { it.toGuidedMockResult() }

        if (projects.isEmpty()) {
            throw IllegalArgumentException("Backup has no projects. Restore was cancelled.")
        }

        val projectIds = projects.map { it.id }.toSet()
        val subjectIds = subjects.filter { it.projectId in projectIds }.map { it.id }.toSet()
        val topicIds = topics.filter { it.projectId in projectIds }.map { it.id }.toSet()
        val templateIds = templates.map { it.id }.toSet()
        val resourceIds = resources.filter { it.projectId in projectIds }.map { it.id }.toSet()
        val profileIds = profiles.filter { it.projectId in projectIds }.map { it.id }.toSet()
        val planIds = plans.filter { it.projectId in projectIds }.map { it.id }.toSet()
        val mockIds = mocks.filter { it.projectId in projectIds }.map { it.id }.toSet()

        // Drop dangling children instead of failing the whole restore.
        val cleanPhases = phases.filter { it.projectId in projectIds }
        val cleanSubjects = subjects.filter { it.projectId in projectIds }
        val cleanTopics = topics.filter { it.projectId in projectIds && it.subjectId in subjectIds }
        val cleanSubtopics = subtopics.filter { it.topicId in topicIds }
        val cleanSources = syllabusSources.filter { it.projectId in projectIds }
        val cleanImports = syllabusImports.filter { it.projectId in projectIds }
        val cleanSteps = steps.filter { it.templateId in templateIds }
        val cleanMastery = masteryProgress.filter { it.topicId in topicIds && it.stepId in steps.map { s -> s.id }.toSet() }
        val cleanResources = resources.filter { it.projectId in projectIds && it.subjectId in subjectIds }
        val cleanVideos = videos.filter { it.resourceId in resourceIds }
        val cleanResourceProgress = resourceProgress.filter { it.resourceId in resourceIds }
        val cleanProfiles = profiles.filter { it.projectId in projectIds }
        val cleanWeekly = weekly.filter { it.profileId in profileIds }
        val cleanShifts = shifts.filter { it.profileId in profileIds }
        val cleanOverrides = overrides.filter { it.profileId in profileIds }
        val cleanPlans = plans.filter { it.projectId in projectIds }
        val cleanAllocations = allocations.filter { it.planId in planIds && it.topicId in topicIds }
        val cleanBlocks = blocks.filter { it.projectId in projectIds }
        val cleanSessions = sessions.filter { it.projectId in projectIds }
        val cleanMocks = mocks.filter { it.projectId in projectIds }
        val cleanSections = sections.filter { it.mockId in mockIds }
        val cleanErrors = errors.filter { it.projectId in projectIds }
        val cleanReviews = reviews.filter { it.projectId in projectIds }
        val cleanShields = shields.filter { it.projectId in projectIds }
        val cleanGuidedPlans = guidedPlans.filter { it.projectId in projectIds }
        val cleanDayProgress = dayProgress.filter { it.projectId in projectIds }
        val cleanRevisionCompletions = revisionCompletions.filter { it.projectId in projectIds }
        val projectMockResults = guidedMockResults.filter { it.projectId in projectIds }
        var danglingLinkedMocks = 0
        val cleanGuidedMockResults = projectMockResults.map { result ->
            if (result.linkedMockId != null && result.linkedMockId !in mockIds) {
                danglingLinkedMocks++
                result.copy(linkedMockId = null)
            } else {
                result
            }
        }

        if (cleanSessions.size != sessions.size) {
            warnings += "${sessions.size - cleanSessions.size} session(s) referenced missing projects and were skipped."
        }
        if (cleanTopics.size != topics.size) {
            warnings += "${topics.size - cleanTopics.size} topic(s) referenced missing subjects and were skipped."
        }
        if (cleanDayProgress.size != dayProgress.size) {
            warnings += "${dayProgress.size - cleanDayProgress.size} guided day progress row(s) referenced missing projects and were skipped."
        }
        if (cleanRevisionCompletions.size != revisionCompletions.size) {
            warnings += "${revisionCompletions.size - cleanRevisionCompletions.size} guided revision completion(s) referenced missing projects and were skipped."
        }
        if (cleanGuidedMockResults.size != guidedMockResults.size) {
            warnings += "${guidedMockResults.size - cleanGuidedMockResults.size} guided mock result(s) referenced missing projects and were skipped."
        }
        if (danglingLinkedMocks > 0) {
            warnings += "$danglingLinkedMocks guided mock result(s) referenced a missing mock and were unlinked."
        }

        db.withTransaction {
            val dao = db.backupDao()
            // Children first.
            dao.clearMasteryProgress()
            dao.clearSections()
            dao.clearErrors()
            dao.clearMocks()
            dao.clearSessions()
            dao.clearShieldEvents()
            dao.clearGuidedPlans()
            dao.clearGuidedDayProgress()
            dao.clearGuidedRevisionCompletions()
            dao.clearGuidedMockResults()
            dao.clearWeeklyReviews()
            dao.clearBlocks()
            dao.clearAllocations()
            dao.clearPlans()
            dao.clearOverrides()
            dao.clearShifts()
            dao.clearWeekly()
            dao.clearProfiles()
            dao.clearResourceProgress()
            dao.clearVideos()
            dao.clearResources()
            dao.clearSubtopics()
            dao.clearSyllabusSources()
            dao.clearSyllabusImports()
            dao.clearTopics()
            dao.clearSteps()
            dao.clearTemplates()
            dao.clearSubjects()
            dao.clearPhases()
            dao.clearProjects()
            dao.clearActivityTypes()
            dao.clearSettings()
            dao.clearNotifications()
            dao.clearSyncMetadata()

            dao.putProjects(projects)
            dao.putPhases(cleanPhases)
            dao.putSubjects(cleanSubjects)
            dao.putTopics(cleanTopics)
            dao.putSubtopics(cleanSubtopics)
            dao.putSyllabusSources(cleanSources)
            dao.putSyllabusImports(cleanImports)
            dao.putTemplates(templates)
            dao.putSteps(cleanSteps)
            dao.putMasteryProgress(cleanMastery)
            dao.putResources(cleanResources)
            dao.putVideos(cleanVideos)
            dao.putResourceProgress(cleanResourceProgress)
            dao.putProfiles(cleanProfiles)
            dao.putWeekly(cleanWeekly)
            dao.putShifts(cleanShifts)
            dao.putOverrides(cleanOverrides)
            dao.putPlans(cleanPlans)
            dao.putAllocations(cleanAllocations)
            dao.putBlocks(cleanBlocks)
            dao.putSessions(cleanSessions)
            dao.putMocks(cleanMocks)
            dao.putSections(cleanSections)
            dao.putErrors(cleanErrors)
            dao.putActivityTypes(activityTypes)
            dao.putSettings(settings)
            dao.putNotifications(notifications)
            dao.putSyncMetadata(sync)
            dao.putWeeklyReviews(cleanReviews)
            dao.putRecoveryShields(cleanShields)
            dao.putGuidedPlans(cleanGuidedPlans)
            dao.putGuidedDayProgress(cleanDayProgress)
            dao.putGuidedRevisionCompletions(cleanRevisionCompletions)
            dao.putGuidedMockResults(cleanGuidedMockResults)
        }

        return RestoreResult(projects = projects.size, sessions = cleanSessions.size, warnings = warnings)
    }

    suspend fun sessionsCsv(db: PrepDatabase): String {
        val projectNames = db.backupDao().projects().associate { it.id to it.name }
        val subjectNames = db.backupDao().subjects().associate { it.id to it.name }
        val topicNames = db.backupDao().topics().associate { it.id to it.name }
        val typeNames = db.backupDao().activityTypes().associate { it.id to it.name }
        return buildString {
            appendLine("project,date,subject,topic,activity,status,planned_minutes,actual_minutes,questions_attempted,correct,incorrect,notes")
            db.backupDao().sessions().sortedBy { it.date }.forEach { s ->
                appendLine(
                    listOf(
                        projectNames[s.projectId] ?: s.projectId.toString(),
                        s.date,
                        subjectNames[s.subjectId] ?: s.subjectId.toString(),
                        topicNames[s.topicId] ?: s.topicId.toString(),
                        typeNames[s.activityTypeId] ?: "",
                        s.status,
                        s.plannedMinutes.toString(),
                        s.actualMinutes.toString(),
                        s.questionsAttempted.toString(),
                        s.questionsCorrect.toString(),
                        s.questionsIncorrect.toString(),
                        s.notes,
                    ).joinToString(",") { escapeCsv(it) },
                )
            }
        }
    }

    suspend fun syllabusCsv(db: PrepDatabase): String {
        val projects = db.backupDao().projects().associate { it.id to it.name }
        val subjects = db.backupDao().subjects()
        val topics = db.backupDao().topics()
        return buildString {
            appendLine("project,subject,priority,topic,estimated_hours,active,target_date")
            topics.forEach { topic ->
                val subject = subjects.firstOrNull { it.id == topic.subjectId }
                appendLine(
                    listOf(
                        projects[topic.projectId] ?: "",
                        subject?.name ?: "",
                        topic.priority.toString(),
                        topic.name,
                        topic.estimatedHours.toString(),
                        if (topic.isActive) "yes" else "no",
                        topic.targetCompletionDate ?: "",
                    ).joinToString(",") { escapeCsv(it) },
                )
            }
        }
    }

    private fun escapeCsv(value: String): String {
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        val escaped = value.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    // ------------------------------------------------------------------ JSON
    private fun JSONObject?.array(key: String): List<JSONObject> {
        val arr = this?.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
    }

    private fun JSONObject.putNullable(key: String, value: Any?) {
        if (value == null) put(key, JSONObject.NULL) else put(key, value)
    }

    private fun JSONObject.nullableLong(key: String): Long? =
        if (has(key) && !isNull(key)) optLong(key) else null

    private fun JSONObject.nullableInt(key: String): Int? =
        if (has(key) && !isNull(key)) optInt(key) else null

    private fun JSONObject.nullableDouble(key: String): Double? =
        if (has(key) && !isNull(key)) optDouble(key) else null

    private fun ProjectEntity.toJson() = JSONObject().apply {
        put("id", id); put("name", name); put("examName", examName); put("description", description)
        put("startDate", startDate); put("endDate", endDate); put("language", language)
        put("colorArgb", colorArgb); put("priority", priority); put("isArchived", isArchived)
        put("onboardingStep", onboardingStep); putNullable("planGeneratedAt", planGeneratedAt)
        putNullable("examAuthority", examAuthority); putNullable("targetPost", targetPost)
        putNullable("notificationUrl", notificationUrl)
        put("createdAt", createdAt); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toProject() = ProjectEntity(
        id = optLong("id"), name = optString("name"), examName = optString("examName"),
        description = optString("description"), startDate = optString("startDate"),
        endDate = optString("endDate"), language = optString("language", "English"),
        colorArgb = optLong("colorArgb", 0xFF0F2A56), priority = optInt("priority", 2),
        isArchived = optBoolean("isArchived", false), onboardingStep = optInt("onboardingStep", 7),
        planGeneratedAt = nullableLong("planGeneratedAt"), createdAt = optLong("createdAt"),
        updatedAt = optLong("updatedAt"), examAuthority = nullableString("examAuthority"),
        targetPost = nullableString("targetPost"), notificationUrl = nullableString("notificationUrl"),
    )

    private fun ExamPhaseEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("name", name); put("examDate", examDate)
        putNullable("prepDeadline", prepDeadline); putNullable("importedKey", importedKey)
        put("totalQuestions", totalQuestions)
        put("maxMarks", maxMarks); put("durationMinutes", durationMinutes)
        put("marksPerCorrect", marksPerCorrect); put("negativeMarking", negativeMarking)
        put("sectionsJson", sectionsJson); put("orderIndex", orderIndex)
    }

    private fun JSONObject.toPhase() = ExamPhaseEntity(
        id = optLong("id"), projectId = optLong("projectId"), name = optString("name"),
        examDate = optString("examDate"), prepDeadline = nullableString("prepDeadline"),
        importedKey = nullableString("importedKey"),
        totalQuestions = optInt("totalQuestions"), maxMarks = optDouble("maxMarks"),
        durationMinutes = optInt("durationMinutes"), marksPerCorrect = optDouble("marksPerCorrect", 1.0),
        negativeMarking = optDouble("negativeMarking"), sectionsJson = optString("sectionsJson", "[]"),
        orderIndex = optInt("orderIndex"),
    )

    private fun SubjectEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); putNullable("phaseId", phaseId); putNullable("importedKey", importedKey); put("name", name)
        put("priority", priority); putNullable("colorArgb", colorArgb); put("orderIndex", orderIndex)
        put("isActive", isActive); put("notes", notes)
        putNullable("importedNotes", importedNotes); put("userEditedFields", userEditedFields)
        put("origin", origin)
    }

    private fun JSONObject.toSubject() = SubjectEntity(
        id = optLong("id"), projectId = optLong("projectId"), phaseId = nullableLong("phaseId"),
        importedKey = nullableString("importedKey"), name = optString("name"), priority = optInt("priority", 2), colorArgb = nullableLong("colorArgb"),
        orderIndex = optInt("orderIndex"), isActive = optBoolean("isActive", true), notes = optString("notes"),
        importedNotes = nullableString("importedNotes"), userEditedFields = optString("userEditedFields"),
        origin = optString("origin", "MANUAL"),
    )

    private fun TopicEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("subjectId", subjectId)
        putNullable("phaseId", phaseId); putNullable("importedKey", importedKey); put("name", name); put("priority", priority)
        put("estimatedHours", estimatedHours); put("notes", notes)
        putNullable("targetCompletionDate", targetCompletionDate)
        putNullable("importedKey", importedKey); putNullable("difficulty", difficulty)
        putNullable("targetQuestionCount", targetQuestionCount)
        putNullable("targetMarks", targetMarks)
        putNullable("weightagePercent", weightagePercent)
        putNullable("weightageBasis", weightageBasis)
        putNullable("masteryTemplateId", masteryTemplateId)
        putNullable("prerequisiteTopicId", prerequisiteTopicId)
        put("orderIndex", orderIndex); put("isActive", isActive)
        putNullable("deletedAt", deletedAt); put("createdAt", createdAt)
        putNullable("importedNotes", importedNotes); put("userEditedFields", userEditedFields)
        put("origin", origin)
    }

    private fun JSONObject.toTopic() = TopicEntity(
        id = optLong("id"), projectId = optLong("projectId"), subjectId = optLong("subjectId"),
        phaseId = nullableLong("phaseId"), name = optString("name"), priority = optInt("priority", 2),
        estimatedHours = optDouble("estimatedHours", 4.0), notes = optString("notes"),
        targetCompletionDate = nullableString("targetCompletionDate"),
        importedKey = nullableString("importedKey"), difficulty = nullableString("difficulty"),
        targetQuestionCount = nullableInt("targetQuestionCount"),
        targetMarks = nullableDouble("targetMarks"),
        weightagePercent = nullableDouble("weightagePercent"),
        weightageBasis = nullableString("weightageBasis"),
        masteryTemplateId = nullableLong("masteryTemplateId"),
        prerequisiteTopicId = nullableLong("prerequisiteTopicId"), orderIndex = optInt("orderIndex"),
        isActive = optBoolean("isActive", true), deletedAt = nullableLong("deletedAt"),
        createdAt = optLong("createdAt"), importedNotes = nullableString("importedNotes"),
        userEditedFields = optString("userEditedFields"), origin = optString("origin", "MANUAL"),
    )

    private fun SubtopicEntity.toJson() = JSONObject().apply {
        put("id", id); put("topicId", topicId); putNullable("importedKey", importedKey)
        put("name", name); putNullable("difficulty", difficulty)
        put("estimatedHours", estimatedHours); put("isCompleted", isCompleted); put("orderIndex", orderIndex)
        putNullable("importedNotes", importedNotes); put("userEditedFields", userEditedFields)
    }

    private fun JSONObject.toSubtopic() = SubtopicEntity(
        id = optLong("id"), topicId = optLong("topicId"), name = optString("name"),
        importedKey = nullableString("importedKey"), difficulty = nullableString("difficulty"),
        estimatedHours = optDouble("estimatedHours"), isCompleted = optBoolean("isCompleted"),
        orderIndex = optInt("orderIndex"), importedNotes = nullableString("importedNotes"),
        userEditedFields = optString("userEditedFields"),
    )

    private fun MasteryTemplateEntity.toJson() = JSONObject().apply {
        put("id", id); putNullable("projectId", projectId); put("name", name)
        put("isBuiltIn", isBuiltIn); put("isDefault", isDefault); put("createdAt", createdAt)
    }

    private fun SyllabusSourceEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); putNullable("importedKey", importedKey)
        put("title", title); put("sourceType", sourceType); putNullable("publisher", publisher)
        putNullable("url", url); putNullable("publicationDate", publicationDate)
        putNullable("relevantSection", relevantSection); putNullable("reliability", reliability)
        put("createdAt", createdAt)
    }

    private fun JSONObject.toSyllabusSource() = SyllabusSourceEntity(
        id = optLong("id"), projectId = optLong("projectId"), importedKey = nullableString("importedKey"),
        title = optString("title"), sourceType = optString("sourceType"),
        publisher = nullableString("publisher"), url = nullableString("url"),
        publicationDate = nullableString("publicationDate"), relevantSection = nullableString("relevantSection"),
        reliability = nullableString("reliability"), createdAt = optLong("createdAt"),
    )

    private fun SyllabusImportEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("schemaVersion", schemaVersion)
        put("importedAt", importedAt); put("status", status); put("sourceCount", sourceCount)
        put("topicCount", topicCount); put("subtopicCount", subtopicCount)
        put("warningCount", warningCount); put("errorCount", errorCount); put("notes", notes)
        put("mode", mode); putNullable("sessionId", sessionId); put("materialCount", materialCount)
        put("createdCount", createdCount); put("updatedCount", updatedCount)
        put("unchangedCount", unchangedCount); put("skippedCount", skippedCount)
        put("supersededCount", supersededCount); putNullable("promptTemplateId", promptTemplateId)
        putNullable("promptTemplateVersion", promptTemplateVersion)
    }

    private fun JSONObject.toSyllabusImport() = SyllabusImportEntity(
        id = optLong("id"), projectId = optLong("projectId"), schemaVersion = optInt("schemaVersion", 1),
        importedAt = optLong("importedAt"), status = optString("status", "committed"),
        sourceCount = optInt("sourceCount"), topicCount = optInt("topicCount"),
        subtopicCount = optInt("subtopicCount"), warningCount = optInt("warningCount"),
        errorCount = optInt("errorCount"), notes = optString("notes"),
        mode = optString("mode", "INITIAL"), sessionId = nullableLong("sessionId"),
        materialCount = optInt("materialCount"), createdCount = optInt("createdCount"),
        updatedCount = optInt("updatedCount"), unchangedCount = optInt("unchangedCount"),
        skippedCount = optInt("skippedCount"), supersededCount = optInt("supersededCount"),
        promptTemplateId = nullableString("promptTemplateId"),
        promptTemplateVersion = nullableInt("promptTemplateVersion"),
    )

    private fun JSONObject.toTemplate() = MasteryTemplateEntity(
        id = optLong("id"), projectId = nullableLong("projectId"), name = optString("name"),
        isBuiltIn = optBoolean("isBuiltIn"), isDefault = optBoolean("isDefault"), createdAt = optLong("createdAt"),
    )

    private fun MasteryStepEntity.toJson() = JSONObject().apply {
        put("id", id); put("templateId", templateId); put("name", name)
        put("orderIndex", orderIndex); put("isRequired", isRequired)
    }

    private fun JSONObject.toStep() = MasteryStepEntity(
        id = optLong("id"), templateId = optLong("templateId"), name = optString("name"),
        orderIndex = optInt("orderIndex"), isRequired = optBoolean("isRequired", true),
    )

    private fun TopicMasteryProgressEntity.toJson() = JSONObject().apply {
        put("id", id); put("topicId", topicId); put("stepId", stepId); put("status", status)
        putNullable("completedAt", completedAt); put("questionsAttempted", questionsAttempted)
        put("questionsCorrect", questionsCorrect); put("note", note); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toMasteryProgress() = TopicMasteryProgressEntity(
        id = optLong("id"), topicId = optLong("topicId"), stepId = optLong("stepId"),
        status = optString("status", "NOT_STARTED"), completedAt = nullableLong("completedAt"),
        questionsAttempted = optInt("questionsAttempted"), questionsCorrect = optInt("questionsCorrect"),
        note = optString("note"), updatedAt = optLong("updatedAt"),
    )

    private fun StudyResourceEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("subjectId", subjectId)
        putNullable("topicId", topicId); putNullable("subtopicId", subtopicId); put("type", type)
        put("title", title); putNullable("url", url); putNullable("author", author); put("notes", notes)
        put("totalUnits", totalUnits); put("currentUnit", currentUnit)
        putNullable("contentDurationMinutes", contentDurationMinutes)
        putNullable("estimatedStudyMinutes", estimatedStudyMinutes)
        put("videoRatio", videoRatio); put("isCompleted", isCompleted)
        putNullable("lastAccessAt", lastAccessAt); put("metadataJson", metadataJson)
        put("createdAt", createdAt)
        putNullable("importedKey", importedKey); putNullable("importedNotes", importedNotes)
        putNullable("sourceIdsJson", sourceIdsJson); putNullable("provenance", provenance)
        putNullable("confidence", confidence); put("userEditedFields", userEditedFields)
        put("origin", origin); putNullable("lastImportedAt", lastImportedAt)
    }

    private fun JSONObject.toResource() = StudyResourceEntity(
        id = optLong("id"), projectId = optLong("projectId"), subjectId = optLong("subjectId"),
        topicId = nullableLong("topicId"), subtopicId = nullableLong("subtopicId"),
        type = optString("type", "OTHER"), title = optString("title"), url = nullableString("url"),
        author = nullableString("author"), notes = optString("notes"),
        totalUnits = optDouble("totalUnits"), currentUnit = optDouble("currentUnit"),
        contentDurationMinutes = nullableDouble("contentDurationMinutes"),
        estimatedStudyMinutes = nullableDouble("estimatedStudyMinutes"),
        videoRatio = optDouble("videoRatio", 1.0), isCompleted = optBoolean("isCompleted"),
        lastAccessAt = nullableLong("lastAccessAt"), metadataJson = optString("metadataJson", "{}"),
        createdAt = optLong("createdAt"), importedKey = nullableString("importedKey"),
        importedNotes = nullableString("importedNotes"), sourceIdsJson = nullableString("sourceIdsJson"),
        provenance = nullableString("provenance"), confidence = nullableString("confidence"),
        userEditedFields = optString("userEditedFields"), origin = optString("origin", "MANUAL"),
        lastImportedAt = nullableLong("lastImportedAt"),
    )

    private fun VideoItemEntity.toJson() = JSONObject().apply {
        put("id", id); put("resourceId", resourceId); putNullable("topicId", topicId)
        put("title", title); putNullable("url", url)
        put("durationMinutes", durationMinutes); put("watchedMinutes", watchedMinutes)
        put("isCompleted", isCompleted); put("orderIndex", orderIndex)
        putNullable("lastWatchedAt", lastWatchedAt); putNullable("importedKey", importedKey)
    }

    private fun JSONObject.toVideo() = VideoItemEntity(
        id = optLong("id"), resourceId = optLong("resourceId"), title = optString("title"),
        topicId = nullableLong("topicId"), url = nullableString("url"),
        durationMinutes = optDouble("durationMinutes"), watchedMinutes = optDouble("watchedMinutes"),
        isCompleted = optBoolean("isCompleted"), orderIndex = optInt("orderIndex"),
        lastWatchedAt = nullableLong("lastWatchedAt"), importedKey = nullableString("importedKey"),
    )

    private fun ResourceProgressEntity.toJson() = JSONObject().apply {
        put("id", id); put("resourceId", resourceId); putNullable("sessionId", sessionId)
        put("date", date); put("startUnit", startUnit); put("endUnit", endUnit)
        put("minutesSpent", minutesSpent); put("note", note); put("createdAt", createdAt)
    }

    private fun JSONObject.toResourceProgress() = ResourceProgressEntity(
        id = optLong("id"), resourceId = optLong("resourceId"), sessionId = nullableLong("sessionId"),
        date = optString("date"), startUnit = optDouble("startUnit"), endUnit = optDouble("endUnit"),
        minutesSpent = optInt("minutesSpent"), note = optString("note"), createdAt = optLong("createdAt"),
    )

    private fun AvailabilityProfileEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("mode", mode); put("weeklyTargetHours", weeklyTargetHours)
        put("sleepHours", sleepHours); put("exerciseMinutes", exerciseMinutes)
        put("commuteMinutes", commuteMinutes); put("mealsChoresMinutes", mealsChoresMinutes)
        put("otherCommitmentsMinutes", otherCommitmentsMinutes); put("deductSleep", deductSleep)
        put("deductRoutine", deductRoutine); put("deductCommute", deductCommute)
        put("bonusEnabled", bonusEnabled); putNullable("workStartMinute", workStartMinute)
        putNullable("workEndMinute", workEndMinute); put("shiftDaysMask", shiftDaysMask)
        put("updatedAt", updatedAt)
        put("recoveryEnabled", recoveryEnabled); put("recoveryMode", recoveryMode)
        put("recoveryReservePct", recoveryReservePct)
        put("recoveryDayOfWeek", recoveryDayOfWeek)
    }

    private fun JSONObject.toProfile() = AvailabilityProfileEntity(
        id = optLong("id"), projectId = optLong("projectId"), mode = optString("mode", "BASIC"),
        weeklyTargetHours = optDouble("weeklyTargetHours", 20.0), sleepHours = optDouble("sleepHours", 7.0),
        exerciseMinutes = optInt("exerciseMinutes", 30), commuteMinutes = optInt("commuteMinutes"),
        mealsChoresMinutes = optInt("mealsChoresMinutes", 90),
        otherCommitmentsMinutes = optInt("otherCommitmentsMinutes"), deductSleep = optBoolean("deductSleep", true),
        deductRoutine = optBoolean("deductRoutine", true), deductCommute = optBoolean("deductCommute", true),
        bonusEnabled = optBoolean("bonusEnabled", true), workStartMinute = nullableInt("workStartMinute"),
        workEndMinute = nullableInt("workEndMinute"), shiftDaysMask = optInt("shiftDaysMask"),
        updatedAt = optLong("updatedAt"),
        // v2 backups predate recovery; keep it off for restored projects.
        recoveryEnabled = optBoolean("recoveryEnabled", false),
        recoveryMode = optString("recoveryMode", "WEEKEND"),
        recoveryReservePct = optDouble("recoveryReservePct", 10.0),
        recoveryDayOfWeek = optInt("recoveryDayOfWeek", 0),
    )

    private fun WeeklyAvailabilityEntity.toJson() = JSONObject().apply {
        put("id", id); put("profileId", profileId); put("dayOfWeek", dayOfWeek)
        put("regularHours", regularHours); put("bonusHours", bonusHours); put("isOff", isOff)
        putNullable("startMinute", startMinute); putNullable("endMinute", endMinute)
    }

    private fun JSONObject.toWeekly() = WeeklyAvailabilityEntity(
        id = optLong("id"), profileId = optLong("profileId"), dayOfWeek = optInt("dayOfWeek", 1),
        regularHours = optDouble("regularHours"), bonusHours = optDouble("bonusHours"),
        isOff = optBoolean("isOff"), startMinute = nullableInt("startMinute"), endMinute = nullableInt("endMinute"),
    )

    private fun ShiftPatternEntity.toJson() = JSONObject().apply {
        put("id", id); put("profileId", profileId); put("name", name)
        put("workStartMinute", workStartMinute); put("workEndMinute", workEndMinute)
        put("commuteMinutes", commuteMinutes); put("daysMask", daysMask); put("isActive", isActive)
    }

    private fun JSONObject.toShift() = ShiftPatternEntity(
        id = optLong("id"), profileId = optLong("profileId"), name = optString("name"),
        workStartMinute = optInt("workStartMinute", 540), workEndMinute = optInt("workEndMinute", 1020),
        commuteMinutes = optInt("commuteMinutes"), daysMask = optInt("daysMask"),
        isActive = optBoolean("isActive", true),
    )

    private fun DailyAvailabilityOverrideEntity.toJson() = JSONObject().apply {
        put("id", id); put("profileId", profileId); put("date", date)
        putNullable("regularHours", regularHours); putNullable("bonusHours", bonusHours)
        put("isOff", isOff); put("note", note)
    }

    private fun JSONObject.toOverride() = DailyAvailabilityOverrideEntity(
        id = optLong("id"), profileId = optLong("profileId"), date = optString("date"),
        regularHours = nullableDouble("regularHours"), bonusHours = nullableDouble("bonusHours"),
        isOff = optBoolean("isOff"), note = optString("note"),
    )

    private fun WeeklyStudyPlanEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("weekStartDate", weekStartDate)
        put("plannedHours", plannedHours); put("learningHours", learningHours)
        put("practiceHours", practiceHours); put("revisionHours", revisionHours)
        put("generatedAt", generatedAt); put("isLocked", isLocked)
    }

    private fun JSONObject.toPlan() = WeeklyStudyPlanEntity(
        id = optLong("id"), projectId = optLong("projectId"), weekStartDate = optString("weekStartDate"),
        plannedHours = optDouble("plannedHours"), learningHours = optDouble("learningHours"),
        practiceHours = optDouble("practiceHours"), revisionHours = optDouble("revisionHours"),
        generatedAt = optLong("generatedAt"), isLocked = optBoolean("isLocked"),
    )

    private fun TopicWeeklyAllocationEntity.toJson() = JSONObject().apply {
        put("id", id); put("planId", planId); put("projectId", projectId); put("topicId", topicId)
        put("weekStartDate", weekStartDate); put("plannedHours", plannedHours)
        put("learningHours", learningHours); put("practiceHours", practiceHours)
        put("revisionHours", revisionHours)
    }

    private fun JSONObject.toAllocation() = TopicWeeklyAllocationEntity(
        id = optLong("id"), planId = optLong("planId"), projectId = optLong("projectId"),
        topicId = optLong("topicId"), weekStartDate = optString("weekStartDate"),
        plannedHours = optDouble("plannedHours"), learningHours = optDouble("learningHours"),
        practiceHours = optDouble("practiceHours"), revisionHours = optDouble("revisionHours"),
    )

    private fun DailyPlanBlockEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("date", date); putNullable("topicId", topicId)
        put("label", label); put("kind", kind); put("plannedMinutes", plannedMinutes)
        put("status", status); put("isLocked", isLocked); put("note", note); put("createdAt", createdAt)
        put("isRecovery", isRecovery)
    }

    private fun JSONObject.toBlock() = DailyPlanBlockEntity(
        id = optLong("id"), projectId = optLong("projectId"), date = optString("date"),
        topicId = nullableLong("topicId"), label = optString("label"), kind = optString("kind", "LEARNING"),
        plannedMinutes = optInt("plannedMinutes"), status = optString("status", "PENDING"),
        isLocked = optBoolean("isLocked"), note = optString("note"), createdAt = optLong("createdAt"),
        isRecovery = optBoolean("isRecovery", false),
    )

    private fun WeeklyReviewEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId)
        put("sourceWeekStartDate", sourceWeekStartDate)
        put("targetWeekStartDate", targetWeekStartDate)
        put("status", status); put("plannedMinutes", plannedMinutes)
        put("completedMinutes", completedMinutes); put("carriedMinutes", carriedMinutes)
        put("placedMinutes", placedMinutes); put("overflowMinutes", overflowMinutes)
        put("reservedMinutes", reservedMinutes); put("batches", batches)
        put("shieldSpent", shieldSpent); put("shieldEarned", shieldEarned)
        put("streakAfter", streakAfter); put("clean", clean)
        put("placementsJson", placementsJson); put("notes", notes)
        put("createdAt", createdAt); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toWeeklyReview() = WeeklyReviewEntity(
        id = optLong("id"), projectId = optLong("projectId"),
        sourceWeekStartDate = optString("sourceWeekStartDate"),
        targetWeekStartDate = optString("targetWeekStartDate"),
        status = optString("status", "SETTLED"),
        plannedMinutes = optInt("plannedMinutes"), completedMinutes = optInt("completedMinutes"),
        carriedMinutes = optInt("carriedMinutes"), placedMinutes = optInt("placedMinutes"),
        overflowMinutes = optInt("overflowMinutes"), reservedMinutes = optInt("reservedMinutes"),
        batches = optInt("batches"), shieldSpent = optBoolean("shieldSpent"),
        shieldEarned = optBoolean("shieldEarned"), streakAfter = optInt("streakAfter"),
        clean = optBoolean("clean"), placementsJson = optString("placementsJson", "[]"),
        notes = optString("notes"), createdAt = optLong("createdAt"), updatedAt = optLong("updatedAt"),
    )

    private fun RecoveryShieldEventEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("type", type)
        put("reason", reason); put("weekStartDate", weekStartDate); put("createdAt", createdAt)
    }

    private fun JSONObject.toRecoveryShield() = RecoveryShieldEventEntity(
        id = optLong("id"), projectId = optLong("projectId"), type = optString("type"),
        reason = optString("reason"), weekStartDate = optString("weekStartDate"),
        createdAt = optLong("createdAt"),
    )

    private fun StudySessionEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("subjectId", subjectId); put("topicId", topicId)
        putNullable("subtopicId", subtopicId); putNullable("activityTypeId", activityTypeId)
        putNullable("resourceId", resourceId); put("date", date); put("plannedMinutes", plannedMinutes)
        put("actualMinutes", actualMinutes); put("status", status); put("notes", notes)
        put("questionsAttempted", questionsAttempted); put("questionsCorrect", questionsCorrect)
        put("questionsIncorrect", questionsIncorrect); putNullable("startedAt", startedAt)
        putNullable("endedAt", endedAt); put("source", source); put("clientId", clientId)
        put("createdAt", createdAt)
    }

    private fun JSONObject.toSession() = StudySessionEntity(
        id = optLong("id"), projectId = optLong("projectId"), subjectId = optLong("subjectId"),
        topicId = optLong("topicId"), subtopicId = nullableLong("subtopicId"),
        activityTypeId = nullableLong("activityTypeId"), resourceId = nullableLong("resourceId"),
        date = optString("date"), plannedMinutes = optInt("plannedMinutes"),
        actualMinutes = optInt("actualMinutes"), status = optString("status", "COMPLETED"),
        notes = optString("notes"), questionsAttempted = optInt("questionsAttempted"),
        questionsCorrect = optInt("questionsCorrect"), questionsIncorrect = optInt("questionsIncorrect"),
        startedAt = nullableLong("startedAt"), endedAt = nullableLong("endedAt"),
        source = optString("source", "MANUAL"), clientId = optString("clientId"),
        createdAt = optLong("createdAt"),
    )

    private fun MockTestEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); putNullable("phaseId", phaseId); putNullable("importedKey", importedKey); put("name", name)
        put("date", date); put("testType", testType); put("totalQuestions", totalQuestions)
        put("correct", correct); put("incorrect", incorrect); put("unattempted", unattempted)
        put("maxMarks", maxMarks); put("marksPerCorrect", marksPerCorrect)
        put("negativeMarking", negativeMarking); put("durationMinutes", durationMinutes)
        putNullable("percentile", percentile); putNullable("rank", rank); put("notes", notes)
        put("createdAt", createdAt)
    }

    private fun JSONObject.toMock() = MockTestEntity(
        id = optLong("id"), projectId = optLong("projectId"), phaseId = nullableLong("phaseId"),
        importedKey = nullableString("importedKey"),
        name = optString("name"), date = optString("date"), testType = optString("testType", "Full mock"),
        totalQuestions = optInt("totalQuestions"), correct = optInt("correct"), incorrect = optInt("incorrect"),
        unattempted = optInt("unattempted"), maxMarks = optDouble("maxMarks"),
        marksPerCorrect = optDouble("marksPerCorrect", 1.0), negativeMarking = optDouble("negativeMarking"),
        durationMinutes = optInt("durationMinutes"), percentile = nullableDouble("percentile"),
        rank = nullableInt("rank"), notes = optString("notes"), createdAt = optLong("createdAt"),
    )

    private fun MockSectionScoreEntity.toJson() = JSONObject().apply {
        put("id", id); put("mockId", mockId); put("sectionName", sectionName)
        put("correct", correct); put("incorrect", incorrect); put("unattempted", unattempted)
        put("maxMarks", maxMarks); putNullable("marksPerCorrect", marksPerCorrect)
        putNullable("negativeMarking", negativeMarking); put("orderIndex", orderIndex)
    }

    private fun JSONObject.toSection() = MockSectionScoreEntity(
        id = optLong("id"), mockId = optLong("mockId"), sectionName = optString("sectionName"),
        correct = optInt("correct"), incorrect = optInt("incorrect"), unattempted = optInt("unattempted"),
        maxMarks = optDouble("maxMarks"), marksPerCorrect = nullableDouble("marksPerCorrect"),
        negativeMarking = nullableDouble("negativeMarking"), orderIndex = optInt("orderIndex"),
    )

    private fun ErrorLogEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); putNullable("mockId", mockId)
        putNullable("subjectId", subjectId); putNullable("topicId", topicId)
        putNullable("subtopicId", subtopicId); put("date", date); put("questionsMissed", questionsMissed)
        put("causeCategory", causeCategory); put("correctiveAction", correctiveAction)
        put("status", status); putNullable("plannedRetestDate", plannedRetestDate)
        putNullable("retestResult", retestResult); put("notes", notes); put("createdAt", createdAt)
    }

    private fun JSONObject.toError() = ErrorLogEntity(
        id = optLong("id"), projectId = optLong("projectId"), mockId = nullableLong("mockId"),
        subjectId = nullableLong("subjectId"), topicId = nullableLong("topicId"),
        subtopicId = nullableLong("subtopicId"), date = optString("date"),
        questionsMissed = optInt("questionsMissed", 1), causeCategory = optString("causeCategory"),
        correctiveAction = optString("correctiveAction"), status = optString("status", "OPEN"),
        plannedRetestDate = nullableString("plannedRetestDate"), retestResult = nullableString("retestResult"),
        notes = optString("notes"), createdAt = optLong("createdAt"),
    )

    private fun ActivityTypeEntity.toJson() = JSONObject().apply {
        put("id", id); putNullable("projectId", projectId); put("name", name)
        put("category", category); put("requiresQuestionStats", requiresQuestionStats)
        put("isBuiltIn", isBuiltIn); put("orderIndex", orderIndex)
    }

    private fun JSONObject.toActivityType() = ActivityTypeEntity(
        id = optLong("id"), projectId = nullableLong("projectId"), name = optString("name"),
        category = optString("category", "LEARNING"),
        requiresQuestionStats = optBoolean("requiresQuestionStats"),
        isBuiltIn = optBoolean("isBuiltIn"), orderIndex = optInt("orderIndex"),
    )

    private fun AppSettingsEntity.toJson() = JSONObject().apply {
        put("id", id); put("themeMode", themeMode); put("dateFormat", dateFormat)
        put("weekStartDay", weekStartDay); put("language", language)
        put("learningRatio", learningRatio); put("revisionSharePct", revisionSharePct)
        put("planningUtilization", planningUtilization); put("weeklyBufferPct", weeklyBufferPct)
        put("behindTolerancePct", behindTolerancePct); put("behindToleranceHours", behindToleranceHours); put("inactivityDays", inactivityDays)
        put("accuracyWeak", accuracyWeak); put("accuracyStrong", accuracyStrong)
        put("minQuestionsForAccuracy", minQuestionsForAccuracy)
        put("videoRatioDefault", videoRatioDefault)
        putNullable("defaultMasteryTemplateId", defaultMasteryTemplateId)
        put("notificationsEnabled", notificationsEnabled); put("reminderHour", reminderHour)
        put("reminderMinute", reminderMinute); put("countdownReminders", countdownReminders)
        put("revisionReminders", revisionReminders); put("mockReminders", mockReminders)
        put("maxDailyMinutes", maxDailyMinutes)
        put("dailyTopicFocusLimit", dailyTopicFocusLimit); put("minStudyBlockMinutes", minStudyBlockMinutes)
    }

    private fun JSONObject.toSettings() = AppSettingsEntity(
        id = optInt("id", 1), themeMode = optString("themeMode", "SYSTEM"),
        dateFormat = optString("dateFormat", "dd MMM yyyy"), weekStartDay = optInt("weekStartDay", 1),
        language = optString("language", "English"), learningRatio = optDouble("learningRatio", 0.60),
        revisionSharePct = optDouble("revisionSharePct", 35.0),
        planningUtilization = optDouble("planningUtilization", 0.85),
        weeklyBufferPct = optDouble("weeklyBufferPct", 0.12),
        behindTolerancePct = optDouble("behindTolerancePct", 10.0),
        behindToleranceHours = optDouble("behindToleranceHours", 1.0),
        inactivityDays = optInt("inactivityDays", 10),
        accuracyWeak = optDouble("accuracyWeak", 50.0), accuracyStrong = optDouble("accuracyStrong", 75.0),
        minQuestionsForAccuracy = optInt("minQuestionsForAccuracy", 10),
        videoRatioDefault = optDouble("videoRatioDefault", 1.0),
        defaultMasteryTemplateId = nullableLong("defaultMasteryTemplateId"),
        notificationsEnabled = optBoolean("notificationsEnabled", true),
        reminderHour = optInt("reminderHour", 7), reminderMinute = optInt("reminderMinute", 30),
        countdownReminders = optBoolean("countdownReminders", true),
        revisionReminders = optBoolean("revisionReminders", true),
        mockReminders = optBoolean("mockReminders", true), maxDailyMinutes = optInt("maxDailyMinutes", 600),
        dailyTopicFocusLimit = optInt("dailyTopicFocusLimit", 3), minStudyBlockMinutes = optInt("minStudyBlockMinutes", 45),
    )

    private fun NotificationRecordEntity.toJson() = JSONObject().apply {
        put("id", id); putNullable("projectId", projectId); put("type", type); put("title", title)
        put("message", message); put("scheduledAt", scheduledAt); putNullable("sentAt", sentAt)
        put("isRead", isRead)
    }

    private fun JSONObject.toNotification() = NotificationRecordEntity(
        id = optLong("id"), projectId = nullableLong("projectId"), type = optString("type"),
        title = optString("title"), message = optString("message"), scheduledAt = optLong("scheduledAt"),
        sentAt = nullableLong("sentAt"), isRead = optBoolean("isRead"),
    )

    private fun SyncMetadataEntity.toJson() = JSONObject().apply {
        put("id", id); putNullable("lastBackupAt", lastBackupAt); putNullable("lastSyncAt", lastSyncAt)
        put("deviceId", deviceId); put("cloudEnabled", cloudEnabled); put("state", state)
    }

    private fun JSONObject.toSync() = SyncMetadataEntity(
        id = optInt("id", 1), lastBackupAt = nullableLong("lastBackupAt"),
        lastSyncAt = nullableLong("lastSyncAt"), deviceId = optString("deviceId"),
        cloudEnabled = optBoolean("cloudEnabled"), state = optString("state", "LOCAL_ONLY"),
    )

    private fun GuidedPlanEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("schemaVersion", schemaVersion)
        put("fingerprint", fingerprint); put("documentJson", documentJson)
        put("warningsJson", warningsJson); putNullable("sourceFormat", sourceFormat)
        putNullable("promptTemplateId", promptTemplateId)
        putNullable("promptTemplateVersion", promptTemplateVersion)
        put("sourceReply", sourceReply); put("createdAt", createdAt); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toGuidedPlan() = GuidedPlanEntity(
        id = optLong("id"), projectId = optLong("projectId"),
        schemaVersion = optInt("schemaVersion", 1), fingerprint = optString("fingerprint"),
        documentJson = optString("documentJson"), warningsJson = optString("warningsJson", "[]"),
        sourceFormat = nullableString("sourceFormat"),
        promptTemplateId = nullableString("promptTemplateId"),
        promptTemplateVersion = nullableInt("promptTemplateVersion"),
        sourceReply = optString("sourceReply"), createdAt = optLong("createdAt"),
        updatedAt = optLong("updatedAt"),
    )

    private fun GuidedDayProgressEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("dayNumber", dayNumber)
        put("technicalDone", technicalDone); putNullable("technicalDoneOn", technicalDoneOn)
        put("partADone", partADone); putNullable("partADoneOn", partADoneOn)
        put("checklistJson", checklistJson); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toGuidedDayProgress() = GuidedDayProgressEntity(
        id = optLong("id"), projectId = optLong("projectId"), dayNumber = optInt("dayNumber"),
        technicalDone = optBoolean("technicalDone", false),
        technicalDoneOn = nullableString("technicalDoneOn"),
        partADone = optBoolean("partADone", false),
        partADoneOn = nullableString("partADoneOn"),
        checklistJson = optString("checklistJson", "[]"), updatedAt = optLong("updatedAt"),
    )

    private fun GuidedRevisionCompletionEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("sourceDayNumber", sourceDayNumber)
        put("cycleIndex", cycleIndex); put("status", status)
        putNullable("completedOn", completedOn); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toGuidedRevisionCompletion() = GuidedRevisionCompletionEntity(
        id = optLong("id"), projectId = optLong("projectId"),
        sourceDayNumber = optInt("sourceDayNumber"), cycleIndex = optInt("cycleIndex"),
        status = optString("status"), completedOn = nullableString("completedOn"),
        updatedAt = optLong("updatedAt"),
    )

    private fun GuidedMockResultEntity.toJson() = JSONObject().apply {
        put("id", id); put("projectId", projectId); put("mockNumber", mockNumber)
        put("scoresJson", scoresJson); putNullable("partAMarks", partAMarks)
        putNullable("partBMarks", partBMarks); putNullable("totalMarks", totalMarks)
        put("takenOn", takenOn); put("notes", notes); putNullable("linkedMockId", linkedMockId)
        put("createdAt", createdAt); put("updatedAt", updatedAt)
    }

    private fun JSONObject.toGuidedMockResult() = GuidedMockResultEntity(
        id = optLong("id"), projectId = optLong("projectId"), mockNumber = optInt("mockNumber"),
        scoresJson = optString("scoresJson", "[]"), partAMarks = nullableDouble("partAMarks"),
        partBMarks = nullableDouble("partBMarks"), totalMarks = nullableDouble("totalMarks"),
        takenOn = optString("takenOn"), notes = optString("notes"),
        linkedMockId = nullableLong("linkedMockId"), createdAt = optLong("createdAt"),
        updatedAt = optLong("updatedAt"),
    )

    private fun JSONObject.nullableString(key: String): String? =
        if (has(key) && !isNull(key)) optString(key) else null

    // ------------------------------------------------------------------ test seams
    // Internal, side-effect free codecs so backup round-trips can be unit-tested
    // without opening Room or the Android framework.
    internal fun encodePhase(phase: ExamPhaseEntity): JSONObject = phase.toJson()
    internal fun decodePhase(json: JSONObject): ExamPhaseEntity = json.toPhase()
    internal fun encodeVideo(video: VideoItemEntity): JSONObject = video.toJson()
    internal fun decodeVideo(json: JSONObject): VideoItemEntity = json.toVideo()
    internal fun encodeProject(project: ProjectEntity): JSONObject = project.toJson()
    internal fun decodeProject(json: JSONObject): ProjectEntity = json.toProject()
    internal fun encodeResource(resource: StudyResourceEntity): JSONObject = resource.toJson()
    internal fun decodeResource(json: JSONObject): StudyResourceEntity = json.toResource()
    internal fun encodeSubject(subject: SubjectEntity): JSONObject = subject.toJson()
    internal fun decodeSubject(json: JSONObject): SubjectEntity = json.toSubject()
    internal fun encodeTopic(topic: TopicEntity): JSONObject = topic.toJson()
    internal fun decodeTopic(json: JSONObject): TopicEntity = json.toTopic()
    internal fun encodeSubtopic(subtopic: SubtopicEntity): JSONObject = subtopic.toJson()
    internal fun decodeSubtopic(json: JSONObject): SubtopicEntity = json.toSubtopic()
    internal fun encodeImport(importRecord: SyllabusImportEntity): JSONObject = importRecord.toJson()
    internal fun decodeImport(json: JSONObject): SyllabusImportEntity = json.toSyllabusImport()
    internal fun encodeSource(source: SyllabusSourceEntity): JSONObject = source.toJson()
    internal fun decodeSource(json: JSONObject): SyllabusSourceEntity = json.toSyllabusSource()
    internal fun encodeProfile(profile: AvailabilityProfileEntity): JSONObject = profile.toJson()
    internal fun decodeProfile(json: JSONObject): AvailabilityProfileEntity = json.toProfile()
    internal fun encodeBlock(block: DailyPlanBlockEntity): JSONObject = block.toJson()
    internal fun decodeBlock(json: JSONObject): DailyPlanBlockEntity = json.toBlock()
    internal fun encodeWeeklyReview(review: WeeklyReviewEntity): JSONObject = review.toJson()
    internal fun decodeWeeklyReview(json: JSONObject): WeeklyReviewEntity = json.toWeeklyReview()
    internal fun encodeShieldEvent(event: RecoveryShieldEventEntity): JSONObject = event.toJson()
    internal fun decodeShieldEvent(json: JSONObject): RecoveryShieldEventEntity = json.toRecoveryShield()
    internal fun encodeGuidedPlan(plan: GuidedPlanEntity): JSONObject = plan.toJson()
    internal fun decodeGuidedPlan(json: JSONObject): GuidedPlanEntity = json.toGuidedPlan()
    internal fun encodeGuidedDayProgress(row: GuidedDayProgressEntity): JSONObject = row.toJson()
    internal fun decodeGuidedDayProgress(json: JSONObject): GuidedDayProgressEntity = json.toGuidedDayProgress()
    internal fun encodeGuidedRevisionCompletion(row: GuidedRevisionCompletionEntity): JSONObject = row.toJson()
    internal fun decodeGuidedRevisionCompletion(json: JSONObject): GuidedRevisionCompletionEntity = json.toGuidedRevisionCompletion()
    internal fun encodeGuidedMockResult(row: GuidedMockResultEntity): JSONObject = row.toJson()
    internal fun decodeGuidedMockResult(json: JSONObject): GuidedMockResultEntity = json.toGuidedMockResult()
}
