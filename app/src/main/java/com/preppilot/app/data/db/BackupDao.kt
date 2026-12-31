package com.preppilot.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

/**
 * Full-database access used only by the backup/restore engine.
 * Restore writes rows with their original ids so references stay intact.
 */
@Dao
interface BackupDao {
    @Query("SELECT * FROM projects") suspend fun projects(): List<ProjectEntity>
    @Query("SELECT * FROM exam_phases") suspend fun phases(): List<ExamPhaseEntity>
    @Query("SELECT * FROM subjects") suspend fun subjects(): List<SubjectEntity>
    @Query("SELECT * FROM topics") suspend fun topics(): List<TopicEntity>
    @Query("SELECT * FROM subtopics") suspend fun subtopics(): List<SubtopicEntity>
    @Query("SELECT * FROM syllabus_sources") suspend fun syllabusSources(): List<SyllabusSourceEntity>
    @Query("SELECT * FROM syllabus_imports") suspend fun syllabusImports(): List<SyllabusImportEntity>
    @Query("SELECT * FROM mastery_templates") suspend fun templates(): List<MasteryTemplateEntity>
    @Query("SELECT * FROM mastery_steps") suspend fun steps(): List<MasteryStepEntity>
    @Query("SELECT * FROM topic_mastery_progress") suspend fun masteryProgress(): List<TopicMasteryProgressEntity>
    @Query("SELECT * FROM study_resources") suspend fun resources(): List<StudyResourceEntity>
    @Query("SELECT * FROM video_items") suspend fun videos(): List<VideoItemEntity>
    @Query("SELECT * FROM resource_progress") suspend fun resourceProgress(): List<ResourceProgressEntity>
    @Query("SELECT * FROM availability_profiles") suspend fun profiles(): List<AvailabilityProfileEntity>
    @Query("SELECT * FROM weekly_availability") suspend fun weekly(): List<WeeklyAvailabilityEntity>
    @Query("SELECT * FROM shift_patterns") suspend fun shifts(): List<ShiftPatternEntity>
    @Query("SELECT * FROM daily_availability_overrides") suspend fun overrides(): List<DailyAvailabilityOverrideEntity>
    @Query("SELECT * FROM weekly_study_plans") suspend fun plans(): List<WeeklyStudyPlanEntity>
    @Query("SELECT * FROM topic_weekly_allocations") suspend fun allocations(): List<TopicWeeklyAllocationEntity>
    @Query("SELECT * FROM daily_plan_blocks") suspend fun blocks(): List<DailyPlanBlockEntity>
    @Query("SELECT * FROM study_sessions") suspend fun sessions(): List<StudySessionEntity>
    @Query("SELECT * FROM mock_tests") suspend fun mocks(): List<MockTestEntity>
    @Query("SELECT * FROM mock_section_scores") suspend fun sections(): List<MockSectionScoreEntity>
    @Query("SELECT * FROM error_log") suspend fun errors(): List<ErrorLogEntity>
    @Query("SELECT * FROM activity_types") suspend fun activityTypes(): List<ActivityTypeEntity>
    @Query("SELECT * FROM app_settings") suspend fun settings(): List<AppSettingsEntity>
    @Query("SELECT * FROM notification_records") suspend fun notifications(): List<NotificationRecordEntity>
    @Query("SELECT * FROM sync_metadata") suspend fun syncMetadata(): List<SyncMetadataEntity>
    @Query("SELECT * FROM weekly_reviews") suspend fun weeklyReviews(): List<WeeklyReviewEntity>
    @Query("SELECT * FROM recovery_shield_events") suspend fun recoveryShields(): List<RecoveryShieldEventEntity>
    @Query("SELECT * FROM guided_plans") suspend fun guidedPlans(): List<GuidedPlanEntity>
    @Query("SELECT * FROM guided_day_progress") suspend fun guidedDayProgress(): List<GuidedDayProgressEntity>
    @Query("SELECT * FROM guided_revision_completions") suspend fun guidedRevisionCompletions(): List<GuidedRevisionCompletionEntity>
    @Query("SELECT * FROM guided_mock_results") suspend fun guidedMockResults(): List<GuidedMockResultEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProjects(rows: List<ProjectEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putPhases(rows: List<ExamPhaseEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSubjects(rows: List<SubjectEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTopics(rows: List<TopicEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSubtopics(rows: List<SubtopicEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyllabusSources(rows: List<SyllabusSourceEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyllabusImports(rows: List<SyllabusImportEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTemplates(rows: List<MasteryTemplateEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSteps(rows: List<MasteryStepEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putMasteryProgress(rows: List<TopicMasteryProgressEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putResources(rows: List<StudyResourceEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putVideos(rows: List<VideoItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putResourceProgress(rows: List<ResourceProgressEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putProfiles(rows: List<AvailabilityProfileEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putWeekly(rows: List<WeeklyAvailabilityEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putShifts(rows: List<ShiftPatternEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putOverrides(rows: List<DailyAvailabilityOverrideEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putPlans(rows: List<WeeklyStudyPlanEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAllocations(rows: List<TopicWeeklyAllocationEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putBlocks(rows: List<DailyPlanBlockEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSessions(rows: List<StudySessionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putMocks(rows: List<MockTestEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSections(rows: List<MockSectionScoreEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putErrors(rows: List<ErrorLogEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putActivityTypes(rows: List<ActivityTypeEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSettings(rows: List<AppSettingsEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putNotifications(rows: List<NotificationRecordEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putSyncMetadata(rows: List<SyncMetadataEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putWeeklyReviews(rows: List<WeeklyReviewEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putRecoveryShields(rows: List<RecoveryShieldEventEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGuidedPlans(rows: List<GuidedPlanEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGuidedDayProgress(rows: List<GuidedDayProgressEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGuidedRevisionCompletions(rows: List<GuidedRevisionCompletionEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGuidedMockResults(rows: List<GuidedMockResultEntity>)

    @Query("DELETE FROM topic_mastery_progress") suspend fun clearMasteryProgress()
    @Query("DELETE FROM mock_section_scores") suspend fun clearSections()
    @Query("DELETE FROM error_log") suspend fun clearErrors()
    @Query("DELETE FROM mock_tests") suspend fun clearMocks()
    @Query("DELETE FROM study_sessions") suspend fun clearSessions()
    @Query("DELETE FROM guided_plans") suspend fun clearGuidedPlans()
    @Query("DELETE FROM guided_day_progress") suspend fun clearGuidedDayProgress()
    @Query("DELETE FROM guided_revision_completions") suspend fun clearGuidedRevisionCompletions()
    @Query("DELETE FROM guided_mock_results") suspend fun clearGuidedMockResults()
    @Query("DELETE FROM recovery_shield_events") suspend fun clearShieldEvents()
    @Query("DELETE FROM weekly_reviews") suspend fun clearWeeklyReviews()
    @Query("DELETE FROM daily_plan_blocks") suspend fun clearBlocks()
    @Query("DELETE FROM topic_weekly_allocations") suspend fun clearAllocations()
    @Query("DELETE FROM weekly_study_plans") suspend fun clearPlans()
    @Query("DELETE FROM daily_availability_overrides") suspend fun clearOverrides()
    @Query("DELETE FROM shift_patterns") suspend fun clearShifts()
    @Query("DELETE FROM weekly_availability") suspend fun clearWeekly()
    @Query("DELETE FROM availability_profiles") suspend fun clearProfiles()
    @Query("DELETE FROM resource_progress") suspend fun clearResourceProgress()
    @Query("DELETE FROM video_items") suspend fun clearVideos()
    @Query("DELETE FROM study_resources") suspend fun clearResources()
    @Query("DELETE FROM subtopics") suspend fun clearSubtopics()
    @Query("DELETE FROM syllabus_sources") suspend fun clearSyllabusSources()
    @Query("DELETE FROM syllabus_imports") suspend fun clearSyllabusImports()
    @Query("DELETE FROM topics") suspend fun clearTopics()
    @Query("DELETE FROM mastery_steps") suspend fun clearSteps()
    @Query("DELETE FROM mastery_templates") suspend fun clearTemplates()
    @Query("DELETE FROM subjects") suspend fun clearSubjects()
    @Query("DELETE FROM exam_phases") suspend fun clearPhases()
    @Query("DELETE FROM projects") suspend fun clearProjects()
    @Query("DELETE FROM activity_types") suspend fun clearActivityTypes()
    @Query("DELETE FROM app_settings") suspend fun clearSettings()
    @Query("DELETE FROM notification_records") suspend fun clearNotifications()
    @Query("DELETE FROM sync_metadata") suspend fun clearSyncMetadata()
}
