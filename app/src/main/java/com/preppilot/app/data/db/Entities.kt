package com.preppilot.app.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Entity design notes
 * -------------------
 * - Every row that belongs to a preparation project carries projectId, so records
 *   survive project switching and combined dashboards can aggregate them.
 * - Historical rows (study sessions, mock tests, error entries) deliberately use
 *   plain id references without cascading foreign keys. Renaming or removing a
 *   topic from the active syllabus must never delete history.
 * - Dates are ISO-8601 local dates (yyyy-MM-dd) so they sort lexicographically.
 * - Actual study time has exactly one source of truth: StudySession.actualMinutes.
 *   Resource progress stores content position and time spent, never a second
 *   copy of the topic's actual study total.
 */

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val examName: String,
    val description: String = "",
    val startDate: String,
    val endDate: String,
    val language: String = "English",
    val colorArgb: Long = 0xFF0F2A56,
    /** 1 high, 2 medium, 3 low */
    val priority: Int = 2,
    val isArchived: Boolean = false,
    /** 0..7; 7 means guided setup finished. */
    val onboardingStep: Int = 0,
    val planGeneratedAt: Long? = null,
    /** Exam identity captured once, reused by incremental imports and prompts. */
    val examAuthority: String? = null,
    val targetPost: String? = null,
    val notificationUrl: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "exam_phases",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId")],
)
data class ExamPhaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val name: String,
    val examDate: String,
    val prepDeadline: String? = null,
    val importedKey: String? = null,
    val totalQuestions: Int = 0,
    val maxMarks: Double = 0.0,
    val durationMinutes: Int = 0,
    val marksPerCorrect: Double = 1.0,
    val negativeMarking: Double = 0.0,
    /** Optional JSON array of {name,maxMarks,questions}. Parsed defensively. */
    val sectionsJson: String = "[]",
    val orderIndex: Int = 0,
)

@Entity(
    tableName = "subjects",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId"), Index("projectId", "importedKey")],
)
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val phaseId: Long? = null,
    val importedKey: String? = null,
    val name: String,
    /** 1 high, 2 medium, 3 low */
    val priority: Int = 2,
    val colorArgb: Long? = null,
    val orderIndex: Int = 0,
    val isActive: Boolean = true,
    val notes: String = "",
    /** AI-provided notes; kept separate from the user's own [notes]. */
    val importedNotes: String? = null,
    /** Comma-separated canonical names of fields the user has edited. */
    val userEditedFields: String = "",
    /** MANUAL or IMPORTED. Only IMPORTED records may be archived by a full update. */
    val origin: String = "MANUAL",
)

@Entity(
    tableName = "topics",
    foreignKeys = [ForeignKey(
        entity = SubjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["subjectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("subjectId"), Index("projectId"), Index("phaseId"), Index("projectId", "importedKey")],
)
data class TopicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val subjectId: Long,
    val phaseId: Long? = null,
    val name: String,
    val priority: Int = 2,
    /** Total target hours across learning + practice + revision. */
    val estimatedHours: Double = 4.0,
    val notes: String = "",
    val targetCompletionDate: String? = null,
    val importedKey: String? = null,
    val difficulty: String? = null,
    val targetQuestionCount: Int? = null,
    val targetMarks: Double? = null,
    val weightagePercent: Double? = null,
    val weightageBasis: String? = null,
    /** Null means the project/settings default template. */
    val masteryTemplateId: Long? = null,
    val prerequisiteTopicId: Long? = null,
    val orderIndex: Int = 0,
    val isActive: Boolean = true,
    val deletedAt: Long? = null,
    val createdAt: Long = 0,
    /** AI-provided notes; kept separate from the user's own [notes]. */
    val importedNotes: String? = null,
    /** Comma-separated canonical names of fields the user has edited. */
    val userEditedFields: String = "",
    /** MANUAL or IMPORTED. Only IMPORTED records may be archived by a full update. */
    val origin: String = "MANUAL",
)

@Entity(
    tableName = "subtopics",
    foreignKeys = [ForeignKey(
        entity = TopicEntity::class,
        parentColumns = ["id"],
        childColumns = ["topicId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("topicId")],
)
data class SubtopicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topicId: Long,
    val name: String,
    val importedKey: String? = null,
    val difficulty: String? = null,
    val estimatedHours: Double = 0.0,
    val isCompleted: Boolean = false,
    val orderIndex: Int = 0,
    val importedNotes: String? = null,
    val userEditedFields: String = "",
)

@Entity(tableName = "mastery_templates")
data class MasteryTemplateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Null for built-in templates shared by all projects. */
    val projectId: Long? = null,
    val name: String,
    val isBuiltIn: Boolean = false,
    val isDefault: Boolean = false,
    val createdAt: Long = 0,
)

@Entity(
    tableName = "mastery_steps",
    foreignKeys = [ForeignKey(
        entity = MasteryTemplateEntity::class,
        parentColumns = ["id"],
        childColumns = ["templateId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("templateId")],
)
data class MasteryStepEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val templateId: Long,
    val name: String,
    val orderIndex: Int = 0,
    val isRequired: Boolean = true,
)

@Entity(
    tableName = "topic_mastery_progress",
    foreignKeys = [ForeignKey(
        entity = TopicEntity::class,
        parentColumns = ["id"],
        childColumns = ["topicId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["topicId", "stepId"], unique = true), Index("stepId")],
)
data class TopicMasteryProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topicId: Long,
    val stepId: Long,
    /** NOT_STARTED / IN_PROGRESS / DONE */
    val status: String = "NOT_STARTED",
    val completedAt: Long? = null,
    val questionsAttempted: Int = 0,
    val questionsCorrect: Int = 0,
    val note: String = "",
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "study_resources",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId"), Index("topicId"), Index("subjectId"), Index("projectId", "importedKey")],
)
data class StudyResourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val subjectId: Long,
    val topicId: Long? = null,
    val subtopicId: Long? = null,
    /** VIDEO, PLAYLIST, BOOK, PDF, NOTES, OTHER */
    val type: String,
    val title: String,
    val url: String? = null,
    val author: String? = null,
    val notes: String = "",
    /** Minutes of content for video/playlist, pages for book/PDF. */
    val totalUnits: Double = 0.0,
    val currentUnit: Double = 0.0,
    val contentDurationMinutes: Double? = null,
    /** Optional manual estimate of the study time this resource needs. */
    val estimatedStudyMinutes: Double? = null,
    /** Study-minute equivalent per content minute (workbook video ratio). */
    val videoRatio: Double = 1.0,
    val isCompleted: Boolean = false,
    val lastAccessAt: Long? = null,
    /** JSON: pdfUri, chapters, pageCount, etc. */
    val metadataJson: String = "{}",
    val createdAt: Long = 0,
    /** Stable AI key from the interchange document; never user-visible. */
    val importedKey: String? = null,
    val importedNotes: String? = null,
    /** JSON array of syllabus source imported keys. */
    val sourceIdsJson: String? = null,
    /** official / estimated / inferred / unknown / user_provided */
    val provenance: String? = null,
    /** high / medium / low */
    val confidence: String? = null,
    val userEditedFields: String = "",
    /** MANUAL or IMPORTED. */
    val origin: String = "MANUAL",
    val lastImportedAt: Long? = null,
)

@Entity(
    tableName = "video_items",
    foreignKeys = [ForeignKey(
        entity = StudyResourceEntity::class,
        parentColumns = ["id"],
        childColumns = ["resourceId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("resourceId"), Index("importedKey")],
)
data class VideoItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val resourceId: Long,
    val topicId: Long? = null,
    val title: String,
    val url: String? = null,
    val durationMinutes: Double = 0.0,
    val watchedMinutes: Double = 0.0,
    val isCompleted: Boolean = false,
    val orderIndex: Int = 0,
    val lastWatchedAt: Long? = null,
    val importedKey: String? = null,
)

@Entity(
    tableName = "resource_progress",
    indices = [Index("resourceId"), Index("sessionId")],
)
data class ResourceProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val resourceId: Long,
    val sessionId: Long? = null,
    val date: String,
    val startUnit: Double,
    val endUnit: Double,
    val minutesSpent: Int,
    val note: String = "",
    val createdAt: Long = 0,
)

@Entity(
    tableName = "availability_profiles",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["projectId"], unique = true)],
)
data class AvailabilityProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    /** BASIC or ADVANCED */
    val mode: String = "BASIC",
    val weeklyTargetHours: Double = 20.0,
    val sleepHours: Double = 7.0,
    val exerciseMinutes: Int = 30,
    val commuteMinutes: Int = 0,
    val mealsChoresMinutes: Int = 90,
    val otherCommitmentsMinutes: Int = 0,
    val deductSleep: Boolean = true,
    val deductRoutine: Boolean = true,
    val deductCommute: Boolean = true,
    val bonusEnabled: Boolean = true,
    val workStartMinute: Int? = null,
    val workEndMinute: Int? = null,
    /** Bit mask Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64. */
    val shiftDaysMask: Int = 0,
    val updatedAt: Long = 0,
    /**
     * Weekly recovery window. New profiles default to on; the v6→v7 migration
     * deliberately leaves existing profiles off so the change is opt-in.
     */
    val recoveryEnabled: Boolean = true,
    /** WEEKEND / OFF_DAY / BALANCED / NONE */
    val recoveryMode: String = "WEEKEND",
    val recoveryReservePct: Double = 10.0,
    /** 0 = last two days of the week; 1 = Monday ... 7 = Sunday. */
    val recoveryDayOfWeek: Int = 0,
)

@Entity(
    tableName = "weekly_availability",
    foreignKeys = [ForeignKey(
        entity = AvailabilityProfileEntity::class,
        parentColumns = ["id"],
        childColumns = ["profileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["profileId", "dayOfWeek"], unique = true)],
)
data class WeeklyAvailabilityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    /** 1 = Monday ... 7 = Sunday. */
    val dayOfWeek: Int,
    val regularHours: Double = 0.0,
    val bonusHours: Double = 0.0,
    val isOff: Boolean = false,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
)

@Entity(
    tableName = "shift_patterns",
    foreignKeys = [ForeignKey(
        entity = AvailabilityProfileEntity::class,
        parentColumns = ["id"],
        childColumns = ["profileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("profileId")],
)
data class ShiftPatternEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val name: String,
    val workStartMinute: Int = 540,
    val workEndMinute: Int = 1020,
    val commuteMinutes: Int = 0,
    val daysMask: Int = 0,
    val isActive: Boolean = true,
)

@Entity(
    tableName = "daily_availability_overrides",
    foreignKeys = [ForeignKey(
        entity = AvailabilityProfileEntity::class,
        parentColumns = ["id"],
        childColumns = ["profileId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["profileId", "date"], unique = true)],
)
data class DailyAvailabilityOverrideEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: Long,
    val date: String,
    val regularHours: Double? = null,
    val bonusHours: Double? = null,
    val isOff: Boolean = false,
    val note: String = "",
)

@Entity(
    tableName = "weekly_study_plans",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["projectId", "weekStartDate"], unique = true)],
)
data class WeeklyStudyPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val weekStartDate: String,
    val plannedHours: Double = 0.0,
    val learningHours: Double = 0.0,
    val practiceHours: Double = 0.0,
    val revisionHours: Double = 0.0,
    val generatedAt: Long = 0,
    val isLocked: Boolean = false,
)

@Entity(
    tableName = "topic_weekly_allocations",
    foreignKeys = [ForeignKey(
        entity = WeeklyStudyPlanEntity::class,
        parentColumns = ["id"],
        childColumns = ["planId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("planId"), Index("topicId"), Index("projectId")],
)
data class TopicWeeklyAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val planId: Long,
    val projectId: Long,
    val topicId: Long,
    val weekStartDate: String,
    val plannedHours: Double = 0.0,
    val learningHours: Double = 0.0,
    val practiceHours: Double = 0.0,
    val revisionHours: Double = 0.0,
)

@Entity(
    tableName = "daily_plan_blocks",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId", "date"), Index("topicId"), Index("date")],
)
data class DailyPlanBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val date: String,
    val topicId: Long? = null,
    val label: String = "",
    /** LEARNING / PRACTICE / REVISION / TEST / OTHER */
    val kind: String = "LEARNING",
    val plannedMinutes: Int = 0,
    /** PENDING / DONE / SKIPPED / MOVED */
    val status: String = "PENDING",
    val isLocked: Boolean = false,
    val note: String = "",
    val createdAt: Long = 0,
    /** True when this block was created by a weekly recovery review. */
    val isRecovery: Boolean = false,
)

@Entity(
    tableName = "weekly_reviews",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index("projectId"),
        Index(value = ["projectId", "targetWeekStartDate"], unique = true),
    ],
)
data class WeeklyReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    /** Week being assessed (target - 7 days). */
    val sourceWeekStartDate: String,
    /** Week receiving recovery blocks. */
    val targetWeekStartDate: String,
    /** SETTLED / DISMISSED */
    val status: String = "SETTLED",
    val plannedMinutes: Int = 0,
    val completedMinutes: Int = 0,
    val carriedMinutes: Int = 0,
    val placedMinutes: Int = 0,
    val overflowMinutes: Int = 0,
    val reservedMinutes: Int = 0,
    val batches: Int = 0,
    val shieldSpent: Boolean = false,
    val shieldEarned: Boolean = false,
    val streakAfter: Int = 0,
    val clean: Boolean = false,
    /** JSON array of {date,topicId,kind,minutes,sourceBlockId,batchAt}. */
    val placementsJson: String = "[]",
    val notes: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Entity(
    tableName = "recovery_shield_events",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index("projectId"),
        Index(value = ["projectId", "type", "weekStartDate"], unique = true),
    ],
)
data class RecoveryShieldEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    /** EARNED / SPENT */
    val type: String,
    val reason: String = "",
    val weekStartDate: String,
    val createdAt: Long = 0,
)

@Entity(
    tableName = "study_sessions",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [
        Index("projectId", "date"), Index("topicId"), Index("subjectId"),
        Index(value = ["clientId"], unique = true),
    ],
)
data class StudySessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val subjectId: Long,
    val topicId: Long,
    val subtopicId: Long? = null,
    val activityTypeId: Long? = null,
    val resourceId: Long? = null,
    val date: String,
    val plannedMinutes: Int = 0,
    val actualMinutes: Int = 0,
    /** COMPLETED / PARTIALLY_COMPLETED / SKIPPED */
    val status: String = "COMPLETED",
    val notes: String = "",
    val questionsAttempted: Int = 0,
    val questionsCorrect: Int = 0,
    val questionsIncorrect: Int = 0,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    /** MANUAL / TIMER / QUICK */
    val source: String = "MANUAL",
    /** Stable client id used to reject duplicate submissions. */
    val clientId: String,
    val createdAt: Long = 0,
)

@Entity(
    tableName = "mock_tests",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId", "date"), Index("phaseId")],
)
data class MockTestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val phaseId: Long? = null,
    val importedKey: String? = null,
    val name: String,
    val date: String,
    val testType: String = "Full mock",
    val totalQuestions: Int = 0,
    val correct: Int = 0,
    val incorrect: Int = 0,
    val unattempted: Int = 0,
    val maxMarks: Double = 0.0,
    val marksPerCorrect: Double = 1.0,
    val negativeMarking: Double = 0.0,
    val durationMinutes: Int = 0,
    val percentile: Double? = null,
    val rank: Int? = null,
    val notes: String = "",
    val createdAt: Long = 0,
)

@Entity(
    tableName = "mock_section_scores",
    foreignKeys = [ForeignKey(
        entity = MockTestEntity::class,
        parentColumns = ["id"],
        childColumns = ["mockId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("mockId")],
)
data class MockSectionScoreEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val mockId: Long,
    val sectionName: String,
    val correct: Int = 0,
    val incorrect: Int = 0,
    val unattempted: Int = 0,
    val maxMarks: Double = 0.0,
    val marksPerCorrect: Double? = null,
    val negativeMarking: Double? = null,
    val orderIndex: Int = 0,
)

@Entity(
    tableName = "error_log",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId", "date"), Index("topicId"), Index("mockId")],
)
data class ErrorLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val mockId: Long? = null,
    val subjectId: Long? = null,
    val topicId: Long? = null,
    val subtopicId: Long? = null,
    val date: String,
    val questionsMissed: Int = 1,
    val causeCategory: String = "Conceptual misunderstanding",
    val correctiveAction: String = "",
    /** OPEN / RETEST_PENDING / RESOLVED */
    val status: String = "OPEN",
    val plannedRetestDate: String? = null,
    val retestResult: String? = null,
    val notes: String = "",
    val createdAt: Long = 0,
)

@Entity(tableName = "activity_types")
data class ActivityTypeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Null for built-in types shared by every project. */
    val projectId: Long? = null,
    val name: String,
    /** LEARNING / READING / PRACTICE / REVISION / TEST / OTHER */
    val category: String = "LEARNING",
    val requiresQuestionStats: Boolean = false,
    val isBuiltIn: Boolean = false,
    val orderIndex: Int = 0,
)

@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val themeMode: String = "SYSTEM",
    val dateFormat: String = "dd MMM yyyy",
    val weekStartDay: Int = 1,
    val language: String = "English",
    val learningRatio: Double = 0.45,
    /** Share of non-learning time reserved for explicit revision. */
    val revisionSharePct: Double = 35.0,
    val planningUtilization: Double = 0.85,
    val weeklyBufferPct: Double = 0.12,
    val behindTolerancePct: Double = 10.0,
    /** Absolute tolerance in hours for Behind/Ahead status flags. */
    val behindToleranceHours: Double = 1.0,
    val inactivityDays: Int = 10,
    val accuracyWeak: Double = 50.0,
    val accuracyStrong: Double = 75.0,
    val minQuestionsForAccuracy: Int = 10,
    val videoRatioDefault: Double = 1.0,
    val defaultMasteryTemplateId: Long? = null,
    val notificationsEnabled: Boolean = true,
    val reminderHour: Int = 7,
    val reminderMinute: Int = 30,
    val countdownReminders: Boolean = true,
    val revisionReminders: Boolean = true,
    val mockReminders: Boolean = true,
    val maxDailyMinutes: Int = 600,
    /** Preferred number of distinct topics in one day. */
    val dailyTopicFocusLimit: Int = 3,
    /** Minimum meaningful study block in minutes. */
    val minStudyBlockMinutes: Int = 45,
)

@Entity(tableName = "notification_records")
data class NotificationRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long? = null,
    val type: String,
    val title: String,
    val message: String,
    val scheduledAt: Long,
    val sentAt: Long? = null,
    val isRead: Boolean = false,
)

@Entity(tableName = "sync_metadata")
data class SyncMetadataEntity(
    @PrimaryKey val id: Int = 1,
    val lastBackupAt: Long? = null,
    val lastSyncAt: Long? = null,
    val deviceId: String = "",
    val cloudEnabled: Boolean = false,
    val state: String = "LOCAL_ONLY",
)

@Entity(
    tableName = "syllabus_sources",
    indices = [Index("projectId"), Index("projectId", "importedKey")],
)
data class SyllabusSourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val importedKey: String? = null,
    val title: String,
    val sourceType: String,
    val publisher: String? = null,
    val url: String? = null,
    val publicationDate: String? = null,
    val relevantSection: String? = null,
    val reliability: String? = null,
    val createdAt: Long = 0,
)

@Entity(tableName = "syllabus_imports")
data class SyllabusImportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val schemaVersion: Int,
    val importedAt: Long,
    val status: String = "committed",
    val sourceCount: Int = 0,
    val topicCount: Int = 0,
    val subtopicCount: Int = 0,
    val warningCount: Int = 0,
    val errorCount: Int = 0,
    val notes: String = "",
    /** INITIAL / FULL_UPDATE / MATERIALS_ONLY */
    val mode: String = "INITIAL",
    val sessionId: Long? = null,
    val materialCount: Int = 0,
    val createdCount: Int = 0,
    val updatedCount: Int = 0,
    val unchangedCount: Int = 0,
    val skippedCount: Int = 0,
    val supersededCount: Int = 0,
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
)

/**
 * One resumable AI-import wizard run. Drafts are intentionally **not** part of
 * the JSON backup: they are transient, can be large (raw AI response) and lose
 * meaning on another device. Committed imports are backed up instead.
 */
@Entity(
    tableName = "import_sessions",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId"), Index("projectId", "status")],
)
data class ImportSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    /** INITIAL / FULL_UPDATE / MATERIALS_ONLY */
    val mode: String = "INITIAL",
    /** DRAFT / COMMITTED / DISCARDED */
    val status: String = "DRAFT",
    /** FORM / PROMPT / PASTE / REVIEW / DONE */
    val step: String = "FORM",
    val examName: String? = null,
    val examAuthority: String? = null,
    val postApplied: String? = null,
    val examYear: String? = null,
    val stageName: String? = null,
    val examDate: String? = null,
    val language: String? = null,
    val notificationUrl: String? = null,
    /** JSON array of {url, label, type}. */
    val materialLinksJson: String? = null,
    val additionalInstructions: String? = null,
    val officialSourceAvailable: Boolean = false,
    val hasNotificationText: Boolean = false,
    val notificationText: String? = null,
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
    val generatedPrompt: String? = null,
    val rawResponse: String? = null,
    val documentJson: String? = null,
    val originalDocumentJson: String? = null,
    /** JSON object of decisionKey -> KEEP_CURRENT / USE_INCOMING. */
    val decisionsJson: String? = null,
    /** JSON array of validation/parse issues. */
    val issuesJson: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val committedAt: Long? = null,
)


/**
 * One committed Guided AI Plan attached to its project. The canonical document
 * JSON and fingerprint are immutable; edits happen in the review draft before
 * the first commit. Deleting the project cascades to this row.
 */
@Entity(
    tableName = "guided_plans",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("projectId"), Index(value = ["fingerprint"], unique = true)],
)
data class GuidedPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val schemaVersion: Int = 1,
    /** Stable SHA-256 fingerprint of the canonical document. */
    val fingerprint: String,
    /** Canonical JSON produced by GuidedPlanDocumentCodec. */
    val documentJson: String,
    /** JSON array of user-facing warnings stored with the plan. */
    val warningsJson: String = "[]",
    /** APPENDIX / JSON_FENCE / MARKDOWN_TABLE */
    val sourceFormat: String? = null,
    val promptTemplateId: String? = null,
    val promptTemplateVersion: Int? = null,
    val sourceReply: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

/** Per-day explicit ticks and checklist state for a committed guided plan. */
@Entity(
    tableName = "guided_day_progress",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["projectId", "dayNumber"], unique = true)],
)
data class GuidedDayProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val dayNumber: Int,
    val technicalDone: Boolean = false,
    val technicalDoneOn: String? = null,
    val partADone: Boolean = false,
    val partADoneOn: String? = null,
    val checklistJson: String = "[]",
    val updatedAt: Long = 0,
)

/** Explicit DONE / SKIPPED decision for one derived revision task. */
@Entity(
    tableName = "guided_revision_completions",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["projectId", "sourceDayNumber", "cycleIndex"], unique = true)],
)
data class GuidedRevisionCompletionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val sourceDayNumber: Int,
    val cycleIndex: Int,
    /** DONE or SKIPPED */
    val status: String,
    val completedOn: String? = null,
    val updatedAt: Long = 0,
)

/** Recorded result for a guided-plan mock (counts or manual marks). */
@Entity(
    tableName = "guided_mock_results",
    foreignKeys = [ForeignKey(
        entity = ProjectEntity::class,
        parentColumns = ["id"],
        childColumns = ["projectId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["projectId", "mockNumber"], unique = true)],
)
data class GuidedMockResultEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long,
    val mockNumber: Int,
    /** JSON array of {partId,name,marks,maxMarks?,correct?,incorrect?,unattempted?}. */
    val scoresJson: String = "[]",
    val partAMarks: Double? = null,
    val partBMarks: Double? = null,
    val totalMarks: Double? = null,
    val takenOn: String,
    val notes: String = "",
    /** Plain id of the linked mock_tests row; no FK so history survives. */
    val linkedMockId: Long? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)
