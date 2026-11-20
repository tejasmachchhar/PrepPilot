package com.preppilot.app.domain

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
import com.preppilot.app.data.db.ProjectEntity
import com.preppilot.app.data.db.ResourceProgressEntity
import com.preppilot.app.data.db.ShiftPatternEntity
import com.preppilot.app.data.db.StudyResourceEntity
import com.preppilot.app.data.db.StudySessionEntity
import com.preppilot.app.data.db.SubjectEntity
import com.preppilot.app.data.db.SubtopicEntity
import com.preppilot.app.data.db.SyncMetadataEntity
import com.preppilot.app.data.db.TopicEntity
import com.preppilot.app.data.db.TopicMasteryProgressEntity
import com.preppilot.app.data.db.TopicWeeklyAllocationEntity
import com.preppilot.app.data.db.VideoItemEntity
import com.preppilot.app.data.db.WeeklyAvailabilityEntity
import com.preppilot.app.data.db.WeeklyStudyPlanEntity

/** An immutable read model for one project, loaded in a single database pass. */
data class ProjectSnapshot(
    val project: ProjectEntity,
    val phases: List<ExamPhaseEntity> = emptyList(),
    val subjects: List<SubjectEntity> = emptyList(),
    val topics: List<TopicEntity> = emptyList(),
    val subtopics: List<SubtopicEntity> = emptyList(),
    val resources: List<StudyResourceEntity> = emptyList(),
    val videos: List<VideoItemEntity> = emptyList(),
    val resourceProgress: List<ResourceProgressEntity> = emptyList(),
    val plans: List<WeeklyStudyPlanEntity> = emptyList(),
    val allocations: List<TopicWeeklyAllocationEntity> = emptyList(),
    val blocks: List<DailyPlanBlockEntity> = emptyList(),
    val sessions: List<StudySessionEntity> = emptyList(),
    val mocks: List<MockTestEntity> = emptyList(),
    val mockSections: List<MockSectionScoreEntity> = emptyList(),
    val errors: List<ErrorLogEntity> = emptyList(),
    val templates: List<MasteryTemplateEntity> = emptyList(),
    val masterySteps: List<MasteryStepEntity> = emptyList(),
    val masteryProgress: List<TopicMasteryProgressEntity> = emptyList(),
    val profile: AvailabilityProfileEntity? = null,
    val weeklyAvailability: List<WeeklyAvailabilityEntity> = emptyList(),
    val shifts: List<ShiftPatternEntity> = emptyList(),
    val overrides: List<DailyAvailabilityOverrideEntity> = emptyList(),
    val activityTypes: List<ActivityTypeEntity> = emptyList(),
    val syllabusSources: List<com.preppilot.app.data.db.SyllabusSourceEntity> = emptyList(),
    val syllabusImports: List<com.preppilot.app.data.db.SyllabusImportEntity> = emptyList(),
    val settings: AppSettingsEntity = AppSettingsEntity(),
    val syncMetadata: SyncMetadataEntity? = null,
    val loaded: Boolean = true,
) {
    val activeTopics: List<TopicEntity> get() = topics.filter { it.isActive && it.deletedAt == null }
    val activeSubjects: List<SubjectEntity> get() = subjects.filter { it.isActive }

    fun topic(id: Long?): TopicEntity? = topics.firstOrNull { it.id == id }
    fun subject(id: Long?): SubjectEntity? = subjects.firstOrNull { it.id == id }
    fun phase(id: Long?): ExamPhaseEntity? = phases.firstOrNull { it.id == id }
    fun activityType(id: Long?): ActivityTypeEntity? = activityTypes.firstOrNull { it.id == id }
    fun resource(id: Long?): StudyResourceEntity? = resources.firstOrNull { it.id == id }

    fun categoryOf(activityTypeId: Long?): ActivityCategory {
        val type = activityType(activityTypeId) ?: activityTypes.firstOrNull { it.isBuiltIn && it.name.contains("Learning", true) }
        return ActivityCategory.from(type?.category ?: "LEARNING")
    }

    fun topicName(id: Long?): String = topic(id)?.name ?: "Removed topic"
    fun subjectName(id: Long?): String = subject(id)?.name ?: "Removed subject"
}

data class CombinedOverview(
    val projects: List<ProjectOverview>,
    val plannedHours: Double,
    val actualHours: Double,
    val remainingHours: Double,
    val completionPct: Double,
    val todayTargetMinutes: Int,
    val todayActualMinutes: Int,
    val upcomingExams: List<Triple<ProjectEntity, ExamPhaseEntity, Long>>,
)
