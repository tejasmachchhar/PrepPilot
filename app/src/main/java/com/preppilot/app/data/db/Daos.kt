package com.preppilot.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY isArchived ASC, createdAt ASC")
    fun observeAll(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observeById(id: Long): Flow<ProjectEntity?>

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getById(id: Long): ProjectEntity?

    @Query("SELECT * FROM projects ORDER BY createdAt ASC")
    suspend fun getAll(): List<ProjectEntity>

    @Insert
    suspend fun insert(project: ProjectEntity): Long

    @Update
    suspend fun update(project: ProjectEntity)

    @Query("UPDATE projects SET isArchived = :archived, updatedAt = :now WHERE id = :id")
    suspend fun setArchived(id: Long, archived: Boolean, now: Long)

    @Query("UPDATE projects SET onboardingStep = :step, updatedAt = :now WHERE id = :id")
    suspend fun setOnboardingStep(id: Long, step: Int, now: Long)

    @Query("UPDATE projects SET planGeneratedAt = :at, updatedAt = :now WHERE id = :id")
    suspend fun markPlanGenerated(id: Long, at: Long, now: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteById(id: Long)

    // ----- examination phases -----
    @Query("SELECT * FROM exam_phases WHERE projectId = :projectId ORDER BY examDate ASC, orderIndex ASC")
    fun observePhases(projectId: Long): Flow<List<ExamPhaseEntity>>

    @Query("SELECT * FROM exam_phases WHERE projectId = :projectId ORDER BY examDate ASC, orderIndex ASC")
    suspend fun getPhases(projectId: Long): List<ExamPhaseEntity>

    @Query("SELECT * FROM exam_phases")
    suspend fun getAllPhases(): List<ExamPhaseEntity>

    @Query("SELECT * FROM exam_phases WHERE id = :id")
    suspend fun getPhase(id: Long): ExamPhaseEntity?

    @Insert
    suspend fun insertPhase(phase: ExamPhaseEntity): Long

    @Update
    suspend fun updatePhase(phase: ExamPhaseEntity)

    @Query("DELETE FROM exam_phases WHERE id = :id")
    suspend fun deletePhase(id: Long)
}

@Dao
interface SyllabusDao {
    @Query("SELECT * FROM subjects WHERE projectId = :projectId ORDER BY orderIndex ASC, id ASC")
    fun observeSubjects(projectId: Long): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects WHERE projectId = :projectId ORDER BY orderIndex ASC, id ASC")
    suspend fun getSubjects(projectId: Long): List<SubjectEntity>

    @Query("SELECT * FROM subjects")
    suspend fun getAllSubjects(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id")
    suspend fun getSubject(id: Long): SubjectEntity?

    @Insert
    suspend fun insertSubject(subject: SubjectEntity): Long

    @Update
    suspend fun updateSubject(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :id")
    suspend fun deleteSubject(id: Long)

    @Query("UPDATE subjects SET isActive = :active WHERE id = :id")
    suspend fun setSubjectActive(id: Long, active: Boolean)

    @Query("SELECT * FROM topics WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY orderIndex ASC, id ASC")
    fun observeTopics(projectId: Long): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics WHERE projectId = :projectId AND deletedAt IS NULL ORDER BY orderIndex ASC, id ASC")
    suspend fun getTopics(projectId: Long): List<TopicEntity>

    /** Includes soft-deleted topics so historical sessions keep their labels. */
    @Query("SELECT * FROM topics WHERE projectId = :projectId ORDER BY orderIndex ASC, id ASC")
    suspend fun getAllTopicsForProject(projectId: Long): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY orderIndex ASC, id ASC")
    fun observeTopicsBySubject(subjectId: Long): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics WHERE subjectId = :subjectId AND deletedAt IS NULL ORDER BY orderIndex ASC, id ASC")
    suspend fun getTopicsBySubject(subjectId: Long): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE deletedAt IS NULL")
    suspend fun getAllTopics(): List<TopicEntity>

    @Query("SELECT * FROM topics WHERE id = :id")
    fun observeTopic(id: Long): Flow<TopicEntity?>

    @Query("SELECT * FROM topics WHERE id = :id")
    suspend fun getTopic(id: Long): TopicEntity?

    @Query("SELECT * FROM subtopics WHERE topicId = :topicId ORDER BY orderIndex ASC, id ASC")
    suspend fun getSubtopicsForTopic(topicId: Long): List<SubtopicEntity>

    @Insert
    suspend fun insertTopic(topic: TopicEntity): Long

    @Insert
    suspend fun insertTopics(topics: List<TopicEntity>): List<Long>

    @Update
    suspend fun updateTopic(topic: TopicEntity)

    @Query("UPDATE topics SET isActive = :active WHERE id = :id")
    suspend fun setTopicActive(id: Long, active: Boolean)

    /** Soft delete keeps the row available for historical reports. */
    @Query("UPDATE topics SET isActive = 0, deletedAt = :now WHERE id = :id")
    suspend fun softDeleteTopic(id: Long, now: Long)

    @Query("DELETE FROM topics WHERE id = :id")
    suspend fun hardDeleteTopic(id: Long)

    @Query("SELECT * FROM subtopics WHERE topicId = :topicId ORDER BY orderIndex ASC, id ASC")
    fun observeSubtopics(topicId: Long): Flow<List<SubtopicEntity>>

    @Query("SELECT * FROM subtopics WHERE topicId = :topicId ORDER BY orderIndex ASC, id ASC")
    suspend fun getSubtopics(topicId: Long): List<SubtopicEntity>

    @Query("SELECT * FROM subtopics")
    suspend fun getAllSubtopics(): List<SubtopicEntity>

    @Insert
    suspend fun insertSubtopic(subtopic: SubtopicEntity): Long

    @Insert
    suspend fun insertSubtopics(subtopics: List<SubtopicEntity>): List<Long>

    @Update
    suspend fun updateSubtopic(subtopic: SubtopicEntity)

    @Query("DELETE FROM subtopics WHERE id = :id")
    suspend fun deleteSubtopic(id: Long)

    // ----- mastery -----
    @Query("SELECT * FROM mastery_templates WHERE projectId IS NULL OR projectId = :projectId ORDER BY isBuiltIn DESC, id ASC")
    fun observeTemplates(projectId: Long): Flow<List<MasteryTemplateEntity>>

    @Query("SELECT * FROM mastery_templates WHERE projectId IS NULL OR projectId = :projectId ORDER BY isBuiltIn DESC, id ASC")
    suspend fun getTemplates(projectId: Long): List<MasteryTemplateEntity>

    @Query("SELECT * FROM mastery_templates")
    suspend fun getAllTemplates(): List<MasteryTemplateEntity>

    @Query("SELECT * FROM mastery_templates WHERE id = :id")
    suspend fun getTemplate(id: Long): MasteryTemplateEntity?

    @Query("SELECT * FROM mastery_templates WHERE isDefault = 1 LIMIT 1")
    suspend fun getDefaultTemplate(): MasteryTemplateEntity?

    @Insert
    suspend fun insertTemplate(template: MasteryTemplateEntity): Long

    @Update
    suspend fun updateTemplate(template: MasteryTemplateEntity)

    @Query("UPDATE mastery_templates SET isDefault = 0 WHERE isDefault = 1")
    suspend fun clearDefaultFlags()

    @Query("DELETE FROM mastery_templates WHERE id = :id")
    suspend fun deleteTemplate(id: Long)

    @Query("SELECT * FROM mastery_steps WHERE templateId = :templateId ORDER BY orderIndex ASC, id ASC")
    fun observeSteps(templateId: Long): Flow<List<MasteryStepEntity>>

    @Query("SELECT * FROM mastery_steps WHERE templateId = :templateId ORDER BY orderIndex ASC, id ASC")
    suspend fun getSteps(templateId: Long): List<MasteryStepEntity>

    @Query("SELECT * FROM mastery_steps")
    suspend fun getAllSteps(): List<MasteryStepEntity>

    @Insert
    suspend fun insertStep(step: MasteryStepEntity): Long

    @Insert
    suspend fun insertSteps(steps: List<MasteryStepEntity>): List<Long>

    @Query("DELETE FROM mastery_steps WHERE templateId = :templateId")
    suspend fun deleteStepsForTemplate(templateId: Long)

    @Query("SELECT * FROM topic_mastery_progress WHERE topicId = :topicId")
    fun observeProgress(topicId: Long): Flow<List<TopicMasteryProgressEntity>>

    @Query("SELECT * FROM topic_mastery_progress WHERE topicId = :topicId")
    suspend fun getProgress(topicId: Long): List<TopicMasteryProgressEntity>

    @Query("SELECT * FROM topic_mastery_progress")
    suspend fun getAllProgress(): List<TopicMasteryProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgress(progress: TopicMasteryProgressEntity): Long

    @Query("DELETE FROM topic_mastery_progress WHERE topicId = :topicId AND stepId = :stepId")
    suspend fun deleteProgress(topicId: Long, stepId: Long)
}

@Dao
interface ResourceDao {
    @Query("SELECT * FROM study_resources WHERE projectId = :projectId ORDER BY createdAt DESC")
    fun observeResources(projectId: Long): Flow<List<StudyResourceEntity>>

    @Query("SELECT * FROM study_resources WHERE projectId = :projectId ORDER BY createdAt DESC")
    suspend fun getResources(projectId: Long): List<StudyResourceEntity>

    @Query("SELECT * FROM study_resources")
    suspend fun getAllResources(): List<StudyResourceEntity>

    @Query("SELECT * FROM study_resources WHERE id = :id")
    fun observeResource(id: Long): Flow<StudyResourceEntity?>

    @Query("SELECT * FROM study_resources WHERE id = :id")
    suspend fun getResource(id: Long): StudyResourceEntity?

    @Query("SELECT * FROM study_resources WHERE topicId = :topicId ORDER BY createdAt DESC")
    fun observeByTopic(topicId: Long): Flow<List<StudyResourceEntity>>

    @Insert
    suspend fun insert(resource: StudyResourceEntity): Long

    @Update
    suspend fun update(resource: StudyResourceEntity)

    @Query("DELETE FROM study_resources WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM video_items WHERE resourceId = :resourceId ORDER BY orderIndex ASC, id ASC")
    fun observeVideos(resourceId: Long): Flow<List<VideoItemEntity>>

    @Query("SELECT * FROM video_items WHERE resourceId = :resourceId ORDER BY orderIndex ASC, id ASC")
    suspend fun getVideos(resourceId: Long): List<VideoItemEntity>

    @Query("SELECT * FROM video_items WHERE id = :id")
    suspend fun getVideo(id: Long): VideoItemEntity?

    @Query("SELECT * FROM video_items")
    suspend fun getAllVideos(): List<VideoItemEntity>

    @Insert
    suspend fun insertVideo(video: VideoItemEntity): Long

    @Insert
    suspend fun insertVideos(videos: List<VideoItemEntity>): List<Long>

    @Update
    suspend fun updateVideo(video: VideoItemEntity)

    @Query("DELETE FROM video_items WHERE id = :id")
    suspend fun deleteVideo(id: Long)

    @Query("SELECT * FROM resource_progress WHERE resourceId = :resourceId ORDER BY date DESC, id DESC")
    fun observeProgress(resourceId: Long): Flow<List<ResourceProgressEntity>>

    @Query("SELECT * FROM resource_progress")
    suspend fun getAllProgress(): List<ResourceProgressEntity>

    @Insert
    suspend fun insertProgress(progress: ResourceProgressEntity): Long
}

@Dao
interface AvailabilityDao {
    @Query("SELECT * FROM availability_profiles WHERE projectId = :projectId LIMIT 1")
    fun observeProfile(projectId: Long): Flow<AvailabilityProfileEntity?>

    @Query("SELECT * FROM availability_profiles WHERE projectId = :projectId LIMIT 1")
    suspend fun getProfile(projectId: Long): AvailabilityProfileEntity?

    @Query("SELECT * FROM availability_profiles")
    suspend fun getAllProfiles(): List<AvailabilityProfileEntity>

    @Insert
    suspend fun insertProfile(profile: AvailabilityProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: AvailabilityProfileEntity)

    @Query("SELECT * FROM weekly_availability WHERE profileId = :profileId ORDER BY dayOfWeek ASC")
    fun observeWeekly(profileId: Long): Flow<List<WeeklyAvailabilityEntity>>

    @Query("SELECT * FROM weekly_availability WHERE profileId = :profileId ORDER BY dayOfWeek ASC")
    suspend fun getWeekly(profileId: Long): List<WeeklyAvailabilityEntity>

    @Query("SELECT * FROM weekly_availability")
    suspend fun getAllWeekly(): List<WeeklyAvailabilityEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWeekly(rows: List<WeeklyAvailabilityEntity>)

    @Query("SELECT * FROM shift_patterns WHERE profileId = :profileId ORDER BY id ASC")
    fun observeShifts(profileId: Long): Flow<List<ShiftPatternEntity>>

    @Query("SELECT * FROM shift_patterns WHERE profileId = :profileId ORDER BY id ASC")
    suspend fun getShifts(profileId: Long): List<ShiftPatternEntity>

    @Query("SELECT * FROM shift_patterns")
    suspend fun getAllShifts(): List<ShiftPatternEntity>

    @Insert
    suspend fun insertShift(shift: ShiftPatternEntity): Long

    @Update
    suspend fun updateShift(shift: ShiftPatternEntity)

    @Query("DELETE FROM shift_patterns WHERE id = :id")
    suspend fun deleteShift(id: Long)

    @Query("SELECT * FROM daily_availability_overrides WHERE profileId = :profileId ORDER BY date ASC")
    fun observeOverrides(profileId: Long): Flow<List<DailyAvailabilityOverrideEntity>>

    @Query("SELECT * FROM daily_availability_overrides WHERE profileId = :profileId ORDER BY date ASC")
    suspend fun getOverrides(profileId: Long): List<DailyAvailabilityOverrideEntity>

    @Query("SELECT * FROM daily_availability_overrides")
    suspend fun getAllOverrides(): List<DailyAvailabilityOverrideEntity>

    @Query("SELECT * FROM daily_availability_overrides WHERE profileId = :profileId AND date = :date LIMIT 1")
    suspend fun getOverride(profileId: Long, date: String): DailyAvailabilityOverrideEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOverride(override: DailyAvailabilityOverrideEntity): Long

    @Query("DELETE FROM daily_availability_overrides WHERE profileId = :profileId AND date = :date")
    suspend fun deleteOverride(profileId: Long, date: String)
}

@Dao
interface PlanDao {
    @Query("SELECT * FROM weekly_study_plans WHERE projectId = :projectId ORDER BY weekStartDate ASC")
    fun observePlans(projectId: Long): Flow<List<WeeklyStudyPlanEntity>>

    @Query("SELECT * FROM weekly_study_plans WHERE projectId = :projectId ORDER BY weekStartDate ASC")
    suspend fun getPlans(projectId: Long): List<WeeklyStudyPlanEntity>

    @Query("SELECT * FROM weekly_study_plans")
    suspend fun getAllPlans(): List<WeeklyStudyPlanEntity>

    @Insert
    suspend fun insertPlan(plan: WeeklyStudyPlanEntity): Long

    @Query("SELECT * FROM weekly_study_plans WHERE projectId = :projectId AND weekStartDate = :weekStart LIMIT 1")
    suspend fun getPlanForWeek(projectId: Long, weekStart: String): WeeklyStudyPlanEntity?

    @Query("DELETE FROM weekly_study_plans WHERE projectId = :projectId AND weekStartDate >= :fromWeek")
    suspend fun deletePlansFrom(projectId: Long, fromWeek: String)

    @Query("SELECT * FROM topic_weekly_allocations WHERE projectId = :projectId ORDER BY weekStartDate ASC")
    fun observeAllocations(projectId: Long): Flow<List<TopicWeeklyAllocationEntity>>

    @Query("SELECT * FROM topic_weekly_allocations WHERE projectId = :projectId ORDER BY weekStartDate ASC")
    suspend fun getAllocations(projectId: Long): List<TopicWeeklyAllocationEntity>

    @Query("SELECT * FROM topic_weekly_allocations")
    suspend fun getAllAllocations(): List<TopicWeeklyAllocationEntity>

    @Query("SELECT * FROM topic_weekly_allocations WHERE planId = :planId ORDER BY plannedHours DESC")
    suspend fun getAllocationsForPlan(planId: Long): List<TopicWeeklyAllocationEntity>

    @Insert
    suspend fun insertAllocations(rows: List<TopicWeeklyAllocationEntity>): List<Long>

    @Query("DELETE FROM topic_weekly_allocations WHERE projectId = :projectId AND weekStartDate >= :fromWeek")
    suspend fun deleteAllocationsFrom(projectId: Long, fromWeek: String)

    @Query("SELECT * FROM daily_plan_blocks WHERE projectId = :projectId AND date = :date ORDER BY id ASC")
    fun observeBlocksForDate(projectId: Long, date: String): Flow<List<DailyPlanBlockEntity>>

    @Query("SELECT * FROM daily_plan_blocks WHERE projectId = :projectId AND date BETWEEN :from AND :to ORDER BY date ASC, id ASC")
    fun observeBlocksInRange(projectId: Long, from: String, to: String): Flow<List<DailyPlanBlockEntity>>

    @Query("SELECT * FROM daily_plan_blocks WHERE projectId = :projectId ORDER BY date ASC, id ASC")
    fun observeAllBlocks(projectId: Long): Flow<List<DailyPlanBlockEntity>>

    @Query("SELECT * FROM daily_plan_blocks WHERE projectId = :projectId AND date BETWEEN :from AND :to ORDER BY date ASC, id ASC")
    suspend fun getBlocksInRange(projectId: Long, from: String, to: String): List<DailyPlanBlockEntity>

    @Query("SELECT * FROM daily_plan_blocks WHERE projectId = :projectId ORDER BY date ASC, id ASC")
    suspend fun getAllBlocks(projectId: Long): List<DailyPlanBlockEntity>

    @Query("SELECT * FROM daily_plan_blocks")
    suspend fun getAllBlocksAllProjects(): List<DailyPlanBlockEntity>

    @Query("SELECT * FROM daily_plan_blocks WHERE topicId = :topicId ORDER BY date ASC")
    suspend fun getBlocksForTopic(topicId: Long): List<DailyPlanBlockEntity>

    @Insert
    suspend fun insertBlocks(blocks: List<DailyPlanBlockEntity>): List<Long>

    @Insert
    suspend fun insertBlock(block: DailyPlanBlockEntity): Long

    @Update
    suspend fun updateBlock(block: DailyPlanBlockEntity)

    @Query("DELETE FROM daily_plan_blocks WHERE id = :id")
    suspend fun deleteBlock(id: Long)

    @Query("DELETE FROM daily_plan_blocks WHERE projectId = :projectId AND date >= :from AND status = 'PENDING' AND isLocked = 0")
    suspend fun deletePendingBlocksFrom(projectId: Long, from: String)

    @Query("UPDATE daily_plan_blocks SET status = :status WHERE id = :id")
    suspend fun setBlockStatus(id: Long, status: String)

    // ------------------------------------------------------- weekly recovery
    @Query("SELECT * FROM weekly_reviews WHERE projectId = :projectId ORDER BY targetWeekStartDate DESC")
    fun observeReviews(projectId: Long): Flow<List<WeeklyReviewEntity>>

    @Query("SELECT * FROM weekly_reviews WHERE projectId = :projectId ORDER BY targetWeekStartDate DESC")
    suspend fun getReviews(projectId: Long): List<WeeklyReviewEntity>

    @Query("SELECT * FROM weekly_reviews WHERE projectId = :projectId AND targetWeekStartDate = :target LIMIT 1")
    suspend fun getReviewForTarget(projectId: Long, target: String): WeeklyReviewEntity?

    @Insert
    suspend fun insertReview(review: WeeklyReviewEntity): Long

    @Update
    suspend fun updateReview(review: WeeklyReviewEntity)

    @Query("SELECT * FROM recovery_shield_events WHERE projectId = :projectId ORDER BY createdAt ASC")
    fun observeShieldEvents(projectId: Long): Flow<List<RecoveryShieldEventEntity>>

    @Query("SELECT * FROM recovery_shield_events WHERE projectId = :projectId ORDER BY createdAt ASC")
    suspend fun getShieldEvents(projectId: Long): List<RecoveryShieldEventEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertShieldEvent(event: RecoveryShieldEventEntity): Long

    @Query("SELECT COUNT(*) FROM daily_plan_blocks WHERE projectId = :projectId AND status = 'PENDING' AND date < :today AND isLocked = 0")
    suspend fun countPastPending(projectId: Long, today: String): Int
}

@Dao
interface SessionDao {
    @Query("SELECT * FROM study_sessions WHERE projectId = :projectId ORDER BY date DESC, id DESC")
    fun observeByProject(projectId: Long): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE projectId = :projectId ORDER BY date DESC, id DESC")
    suspend fun getByProject(projectId: Long): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions WHERE projectId = :projectId AND date BETWEEN :from AND :to ORDER BY date ASC, id ASC")
    suspend fun getInRange(projectId: Long, from: String, to: String): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions WHERE projectId = :projectId AND date BETWEEN :from AND :to ORDER BY date DESC, id DESC")
    fun observeInRange(projectId: Long, from: String, to: String): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE projectId = :projectId AND date = :date ORDER BY id ASC")
    fun observeForDate(projectId: Long, date: String): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE topicId = :topicId ORDER BY date DESC, id DESC")
    fun observeByTopic(topicId: Long): Flow<List<StudySessionEntity>>

    @Query("SELECT * FROM study_sessions WHERE topicId = :topicId ORDER BY date DESC, id DESC")
    suspend fun getByTopic(topicId: Long): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions")
    suspend fun getAll(): List<StudySessionEntity>

    @Query("SELECT * FROM study_sessions WHERE id = :id")
    suspend fun getById(id: Long): StudySessionEntity?

    @Query("SELECT * FROM study_sessions WHERE clientId = :clientId LIMIT 1")
    suspend fun getByClientId(clientId: String): StudySessionEntity?

    @Insert
    suspend fun insert(session: StudySessionEntity): Long

    @Update
    suspend fun update(session: StudySessionEntity)

    @Query("DELETE FROM study_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT COUNT(*) FROM study_sessions WHERE projectId = :projectId AND date = :date")
    suspend fun countForDate(projectId: Long, date: String): Int
}

@Dao
interface MockDao {
    @Query("SELECT * FROM mock_tests WHERE projectId = :projectId ORDER BY date DESC, id DESC")
    fun observeMocks(projectId: Long): Flow<List<MockTestEntity>>

    @Query("SELECT * FROM mock_tests WHERE projectId = :projectId ORDER BY date ASC, id ASC")
    suspend fun getMocks(projectId: Long): List<MockTestEntity>

    @Query("SELECT * FROM mock_tests")
    suspend fun getAllMocks(): List<MockTestEntity>

    @Query("SELECT * FROM mock_tests WHERE id = :id")
    suspend fun getMock(id: Long): MockTestEntity?

    @Insert
    suspend fun insertMock(mock: MockTestEntity): Long

    @Update
    suspend fun updateMock(mock: MockTestEntity)

    @Query("DELETE FROM mock_tests WHERE id = :id")
    suspend fun deleteMock(id: Long)

    @Query("SELECT * FROM mock_section_scores WHERE mockId = :mockId ORDER BY orderIndex ASC")
    fun observeSections(mockId: Long): Flow<List<MockSectionScoreEntity>>

    @Query("SELECT * FROM mock_section_scores WHERE mockId = :mockId ORDER BY orderIndex ASC")
    suspend fun getSections(mockId: Long): List<MockSectionScoreEntity>

    @Query("SELECT * FROM mock_section_scores")
    suspend fun getAllSections(): List<MockSectionScoreEntity>

    @Insert
    suspend fun insertSections(sections: List<MockSectionScoreEntity>)

    @Query("DELETE FROM mock_section_scores WHERE mockId = :mockId")
    suspend fun deleteSections(mockId: Long)

    @Query("SELECT * FROM error_log WHERE projectId = :projectId ORDER BY date DESC, id DESC")
    fun observeErrors(projectId: Long): Flow<List<ErrorLogEntity>>

    @Query("SELECT * FROM error_log WHERE projectId = :projectId ORDER BY date DESC, id DESC")
    suspend fun getErrors(projectId: Long): List<ErrorLogEntity>

    @Query("SELECT * FROM error_log")
    suspend fun getAllErrors(): List<ErrorLogEntity>

    @Query("SELECT * FROM error_log WHERE topicId = :topicId")
    suspend fun getErrorsForTopic(topicId: Long): List<ErrorLogEntity>

    @Insert
    suspend fun insertError(error: ErrorLogEntity): Long

    @Update
    suspend fun updateError(error: ErrorLogEntity)

    @Query("DELETE FROM error_log WHERE id = :id")
    suspend fun deleteError(id: Long)
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observeSettings(): Flow<AppSettingsEntity?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettings(): AppSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: AppSettingsEntity)

    @Query("SELECT * FROM activity_types WHERE projectId IS NULL OR projectId = :projectId ORDER BY orderIndex ASC, id ASC")
    fun observeActivityTypes(projectId: Long): Flow<List<ActivityTypeEntity>>

    @Query("SELECT * FROM activity_types WHERE projectId IS NULL OR projectId = :projectId ORDER BY orderIndex ASC, id ASC")
    suspend fun getActivityTypes(projectId: Long): List<ActivityTypeEntity>

    @Query("SELECT * FROM activity_types")
    suspend fun getAllActivityTypes(): List<ActivityTypeEntity>

    @Insert
    suspend fun insertActivityType(type: ActivityTypeEntity): Long

    @Insert
    suspend fun insertActivityTypes(types: List<ActivityTypeEntity>): List<Long>

    @Query("DELETE FROM activity_types WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomActivityType(id: Long)

    @Query("SELECT * FROM notification_records ORDER BY scheduledAt DESC LIMIT 100")
    fun observeNotifications(): Flow<List<NotificationRecordEntity>>

    @Query("SELECT * FROM notification_records")
    suspend fun getAllNotifications(): List<NotificationRecordEntity>

    @Insert
    suspend fun insertNotification(record: NotificationRecordEntity): Long

    @Query("SELECT * FROM sync_metadata WHERE id = 1")
    suspend fun getSyncMetadata(): SyncMetadataEntity?

    @Query("SELECT * FROM sync_metadata WHERE id = 1")
    fun observeSyncMetadata(): Flow<SyncMetadataEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncMetadata(meta: SyncMetadataEntity)

    // Integrity helpers.
    @Query("SELECT COUNT(*) FROM study_sessions WHERE actualMinutes < 0")
    suspend fun countNegativeSessions(): Int

    @Query("SELECT COUNT(*) FROM study_sessions WHERE actualMinutes > 24 * 60")
    suspend fun countImplausibleSessions(): Int

    @Query("SELECT COUNT(*) FROM study_sessions WHERE questionsCorrect > questionsAttempted")
    suspend fun countImpossibleQuestionStats(): Int

    @Query("SELECT COUNT(*) FROM study_resources WHERE totalUnits > 0 AND currentUnit > totalUnits")
    suspend fun countOverrunResources(): Int

    @Query("SELECT COUNT(*) FROM mock_tests WHERE correct + incorrect + unattempted != totalQuestions AND totalQuestions > 0")
    suspend fun countInconsistentMocks(): Int
}

@Dao
interface SyllabusSourceDao {
    @Query("SELECT * FROM syllabus_sources WHERE projectId = :projectId ORDER BY id ASC")
    suspend fun getSources(projectId: Long): List<SyllabusSourceEntity>

    @Query("SELECT * FROM syllabus_sources WHERE projectId = :projectId AND importedKey = :importedKey LIMIT 1")
    suspend fun getSourceByKey(projectId: Long, importedKey: String): SyllabusSourceEntity?

    @Insert
    suspend fun insertSource(source: SyllabusSourceEntity): Long

    /**
     * Repeat imports rebuild the row with the existing primary key, so a changed
     * source must be updated in place. A second [insertSource] would abort the
     * whole import transaction with a primary-key constraint failure.
     */
    @Update
    suspend fun updateSource(source: SyllabusSourceEntity)

    @Insert
    suspend fun insertSources(sources: List<SyllabusSourceEntity>): List<Long>

    @Query("DELETE FROM syllabus_sources WHERE projectId = :projectId")
    suspend fun deleteSources(projectId: Long)
}

@Dao
interface SyllabusImportDao {
    @Query("SELECT * FROM syllabus_imports WHERE projectId = :projectId ORDER BY importedAt DESC")
    suspend fun getImports(projectId: Long): List<SyllabusImportEntity>

    @Insert
    suspend fun insertImport(importRecord: SyllabusImportEntity): Long

    @Query("UPDATE syllabus_imports SET sessionId = :sessionId WHERE id = :id")
    suspend fun attachSession(id: Long, sessionId: Long)

    @Query("DELETE FROM syllabus_imports WHERE projectId = :projectId")
    suspend fun deleteImports(projectId: Long)
}

@Dao
interface ImportSessionDao {

    @Query("SELECT * FROM import_sessions WHERE id = :id")
    fun observeSession(id: Long): Flow<ImportSessionEntity?>

    @Query("SELECT * FROM import_sessions WHERE id = :id")
    suspend fun getSession(id: Long): ImportSessionEntity?

    @Query(
        "SELECT * FROM import_sessions WHERE projectId = :projectId AND mode = :mode " +
            "AND status = 'DRAFT' ORDER BY updatedAt DESC LIMIT 1",
    )
    suspend fun getOpenSession(projectId: Long, mode: String): ImportSessionEntity?

    @Query("SELECT * FROM import_sessions WHERE projectId = :projectId ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestSession(projectId: Long): ImportSessionEntity?

    @Query("SELECT * FROM import_sessions WHERE projectId = :projectId ORDER BY updatedAt DESC")
    suspend fun getSessions(projectId: Long): List<ImportSessionEntity>

    @Insert
    suspend fun insert(session: ImportSessionEntity): Long

    @Update
    suspend fun update(session: ImportSessionEntity)

    @Query(
        "UPDATE import_sessions SET status = 'COMMITTED', step = 'DONE', committedAt = :now, " +
            "updatedAt = :now WHERE id = :id",
    )
    suspend fun complete(id: Long, now: Long)

    @Query("UPDATE import_sessions SET status = 'DISCARDED', updatedAt = :now WHERE id = :id")
    suspend fun discard(id: Long, now: Long)

    @Query("DELETE FROM import_sessions WHERE status = 'DRAFT' AND updatedAt < :cutoff")
    suspend fun deleteOldDrafts(cutoff: Long): Int

    @Query("DELETE FROM import_sessions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface GuidedPlanDao {
    @Query("SELECT * FROM guided_plans WHERE projectId = :projectId ORDER BY id DESC LIMIT 1")
    fun observeGuidedPlan(projectId: Long): Flow<GuidedPlanEntity?>

    @Query("SELECT * FROM guided_plans WHERE projectId = :projectId ORDER BY id DESC LIMIT 1")
    suspend fun getGuidedPlan(projectId: Long): GuidedPlanEntity?

    @Query("SELECT * FROM guided_plans WHERE fingerprint = :fingerprint LIMIT 1")
    suspend fun getByFingerprint(fingerprint: String): GuidedPlanEntity?

    @Query("SELECT * FROM guided_plans ORDER BY id ASC")
    suspend fun getAll(): List<GuidedPlanEntity>

    @Insert
    suspend fun insert(plan: GuidedPlanEntity): Long

    @Update
    suspend fun update(plan: GuidedPlanEntity)

    @Query("DELETE FROM guided_plans WHERE projectId = :projectId")
    suspend fun deleteByProject(projectId: Long)
}

@Dao
interface GuidedTrackerDao {
    @Query("SELECT * FROM guided_day_progress WHERE projectId = :projectId ORDER BY dayNumber ASC")
    fun observeDayProgress(projectId: Long): Flow<List<GuidedDayProgressEntity>>

    @Query("SELECT * FROM guided_day_progress WHERE projectId = :projectId ORDER BY dayNumber ASC")
    suspend fun getDayProgress(projectId: Long): List<GuidedDayProgressEntity>

    @Query("SELECT * FROM guided_day_progress WHERE projectId = :projectId AND dayNumber = :dayNumber LIMIT 1")
    suspend fun getDayProgressFor(projectId: Long, dayNumber: Int): GuidedDayProgressEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDayProgress(row: GuidedDayProgressEntity): Long

    @Query("DELETE FROM guided_day_progress WHERE projectId = :projectId AND dayNumber = :dayNumber")
    suspend fun deleteDayProgress(projectId: Long, dayNumber: Int)

    @Query("SELECT * FROM guided_revision_completions WHERE projectId = :projectId ORDER BY sourceDayNumber ASC, cycleIndex ASC")
    fun observeRevisionCompletions(projectId: Long): Flow<List<GuidedRevisionCompletionEntity>>

    @Query("SELECT * FROM guided_revision_completions WHERE projectId = :projectId ORDER BY sourceDayNumber ASC, cycleIndex ASC")
    suspend fun getRevisionCompletions(projectId: Long): List<GuidedRevisionCompletionEntity>

    @Query("SELECT * FROM guided_revision_completions WHERE projectId = :projectId AND sourceDayNumber = :sourceDayNumber AND cycleIndex = :cycleIndex LIMIT 1")
    suspend fun getRevisionCompletion(projectId: Long, sourceDayNumber: Int, cycleIndex: Int): GuidedRevisionCompletionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRevisionCompletion(row: GuidedRevisionCompletionEntity): Long

    @Query("DELETE FROM guided_revision_completions WHERE projectId = :projectId AND sourceDayNumber = :sourceDayNumber AND cycleIndex = :cycleIndex")
    suspend fun deleteRevisionCompletion(projectId: Long, sourceDayNumber: Int, cycleIndex: Int)

    @Query("DELETE FROM guided_revision_completions WHERE projectId = :projectId AND sourceDayNumber = :sourceDayNumber")
    suspend fun deleteRevisionCompletionsForDay(projectId: Long, sourceDayNumber: Int)

    @Query("SELECT * FROM guided_mock_results WHERE projectId = :projectId ORDER BY mockNumber ASC")
    fun observeMockResults(projectId: Long): Flow<List<GuidedMockResultEntity>>

    @Query("SELECT * FROM guided_mock_results WHERE projectId = :projectId ORDER BY mockNumber ASC")
    suspend fun getMockResults(projectId: Long): List<GuidedMockResultEntity>

    @Query("SELECT * FROM guided_mock_results WHERE projectId = :projectId AND mockNumber = :mockNumber LIMIT 1")
    suspend fun getMockResult(projectId: Long, mockNumber: Int): GuidedMockResultEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMockResult(row: GuidedMockResultEntity): Long

    @Query("DELETE FROM guided_mock_results WHERE projectId = :projectId AND mockNumber = :mockNumber")
    suspend fun deleteMockResult(projectId: Long, mockNumber: Int)
}
