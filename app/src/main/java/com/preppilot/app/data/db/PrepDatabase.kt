package com.preppilot.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProjectEntity::class,
        ExamPhaseEntity::class,
        SubjectEntity::class,
        TopicEntity::class,
        SubtopicEntity::class,
        MasteryTemplateEntity::class,
        MasteryStepEntity::class,
        TopicMasteryProgressEntity::class,
        StudyResourceEntity::class,
        VideoItemEntity::class,
        ResourceProgressEntity::class,
        AvailabilityProfileEntity::class,
        WeeklyAvailabilityEntity::class,
        ShiftPatternEntity::class,
        DailyAvailabilityOverrideEntity::class,
        WeeklyStudyPlanEntity::class,
        TopicWeeklyAllocationEntity::class,
        DailyPlanBlockEntity::class,
        StudySessionEntity::class,
        MockTestEntity::class,
        MockSectionScoreEntity::class,
        ErrorLogEntity::class,
        ActivityTypeEntity::class,
        AppSettingsEntity::class,
        NotificationRecordEntity::class,
        SyncMetadataEntity::class,
        SyllabusSourceEntity::class,
        SyllabusImportEntity::class,
        ImportSessionEntity::class,
        WeeklyReviewEntity::class,
        RecoveryShieldEventEntity::class,
        GuidedPlanEntity::class,
        GuidedDayProgressEntity::class,
        GuidedRevisionCompletionEntity::class,
        GuidedMockResultEntity::class,
    ],
    version = 9,
    exportSchema = true,
)
abstract class PrepDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun syllabusDao(): SyllabusDao
    abstract fun syllabusSourceDao(): SyllabusSourceDao
    abstract fun syllabusImportDao(): SyllabusImportDao
    abstract fun importSessionDao(): ImportSessionDao
    abstract fun resourceDao(): ResourceDao
    abstract fun availabilityDao(): AvailabilityDao
    abstract fun planDao(): PlanDao
    abstract fun sessionDao(): SessionDao
    abstract fun mockDao(): MockDao
    abstract fun settingsDao(): SettingsDao
    abstract fun backupDao(): BackupDao
    abstract fun guidedPlanDao(): GuidedPlanDao
    abstract fun guidedTrackerDao(): GuidedTrackerDao

    companion object {
        const val NAME = "preppilot.db"

        fun build(context: Context): PrepDatabase = build(context, NAME)

        /** Builds the full app schema under an isolated file name (instrumentation tests). */
        fun build(context: Context, name: String): PrepDatabase =
            Room.databaseBuilder(context, PrepDatabase::class.java, name)
                 .addMigrations(
                     MIGRATION_1_2,
                     MIGRATION_2_3,
                     MIGRATION_3_4,
                     MIGRATION_4_5,
                     MIGRATION_5_6,
                     MIGRATION_6_7,
                     MIGRATION_7_8,
                     MIGRATION_8_9,
                 )
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "ALTER TABLE app_settings ADD COLUMN behindToleranceHours REAL NOT NULL DEFAULT 1.0",
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE exam_phases ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE subjects ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN difficulty TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN targetQuestionCount INTEGER")
                database.execSQL("ALTER TABLE topics ADD COLUMN targetMarks REAL")
                database.execSQL("ALTER TABLE topics ADD COLUMN weightagePercent REAL")
                database.execSQL("ALTER TABLE topics ADD COLUMN weightageBasis TEXT")
                database.execSQL("ALTER TABLE subtopics ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE subtopics ADD COLUMN difficulty TEXT")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS syllabus_sources (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "importedKey TEXT, " +
                        "title TEXT NOT NULL, " +
                        "sourceType TEXT NOT NULL, " +
                        "publisher TEXT, " +
                        "url TEXT, " +
                        "publicationDate TEXT, " +
                        "relevantSection TEXT, " +
                        "reliability TEXT, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_syllabus_sources_projectId ON syllabus_sources(projectId)")
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS syllabus_imports (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "schemaVersion INTEGER NOT NULL, " +
                        "importedAt INTEGER NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "sourceCount INTEGER NOT NULL, " +
                        "topicCount INTEGER NOT NULL, " +
                        "subtopicCount INTEGER NOT NULL, " +
                        "warningCount INTEGER NOT NULL, " +
                        "errorCount INTEGER NOT NULL, " +
                        "notes TEXT NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")"
                )
                database.execSQL("CREATE INDEX IF NOT EXISTS index_syllabus_imports_projectId ON syllabus_imports(projectId)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE app_settings ADD COLUMN dailyTopicFocusLimit INTEGER NOT NULL DEFAULT 3")
                database.execSQL("ALTER TABLE app_settings ADD COLUMN minStudyBlockMinutes INTEGER NOT NULL DEFAULT 45")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE video_items ADD COLUMN topicId INTEGER")
            }
        }

        /**
         * P2: additive only. Every column is nullable or has a SQL default so a
         * v5 database upgrades in place. No table is dropped or recreated with
         * data loss. Draft import sessions are new, so nothing to backfill.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // projects: exam identity reused by incremental imports.
                database.execSQL("ALTER TABLE projects ADD COLUMN examAuthority TEXT")
                database.execSQL("ALTER TABLE projects ADD COLUMN targetPost TEXT")
                database.execSQL("ALTER TABLE projects ADD COLUMN notificationUrl TEXT")

                // subjects
                database.execSQL("ALTER TABLE subjects ADD COLUMN importedNotes TEXT")
                database.execSQL("ALTER TABLE subjects ADD COLUMN userEditedFields TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE subjects ADD COLUMN origin TEXT NOT NULL DEFAULT 'MANUAL'")
                database.execSQL(
                    "UPDATE subjects SET origin = 'IMPORTED' WHERE importedKey IS NOT NULL",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_subjects_projectId_importedKey ON subjects(projectId, importedKey)",
                )

                // topics
                database.execSQL("ALTER TABLE topics ADD COLUMN importedNotes TEXT")
                database.execSQL("ALTER TABLE topics ADD COLUMN userEditedFields TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE topics ADD COLUMN origin TEXT NOT NULL DEFAULT 'MANUAL'")
                database.execSQL(
                    "UPDATE topics SET origin = 'IMPORTED' WHERE importedKey IS NOT NULL",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_topics_projectId_importedKey ON topics(projectId, importedKey)",
                )

                // subtopics
                database.execSQL("ALTER TABLE subtopics ADD COLUMN importedNotes TEXT")
                database.execSQL("ALTER TABLE subtopics ADD COLUMN userEditedFields TEXT NOT NULL DEFAULT ''")

                // study_resources
                database.execSQL("ALTER TABLE study_resources ADD COLUMN importedKey TEXT")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN importedNotes TEXT")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN sourceIdsJson TEXT")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN provenance TEXT")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN confidence TEXT")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN userEditedFields TEXT NOT NULL DEFAULT ''")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN origin TEXT NOT NULL DEFAULT 'MANUAL'")
                database.execSQL("ALTER TABLE study_resources ADD COLUMN lastImportedAt INTEGER")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_study_resources_projectId_importedKey " +
                        "ON study_resources(projectId, importedKey)",
                )

                // video_items
                database.execSQL("ALTER TABLE video_items ADD COLUMN importedKey TEXT")
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_video_items_importedKey ON video_items(importedKey)",
                )

                // syllabus_sources: matching index. v5 schema JSON did not
                // declare index_syllabus_sources_projectId even though the
                // migration created it, so recreate it idempotently.
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_syllabus_sources_projectId " +
                        "ON syllabus_sources(projectId)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_syllabus_sources_projectId_importedKey " +
                        "ON syllabus_sources(projectId, importedKey)",
                )

                // syllabus_imports: run metadata.
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN mode TEXT NOT NULL DEFAULT 'INITIAL'")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN sessionId INTEGER")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN materialCount INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN createdCount INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN updatedCount INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN unchangedCount INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN skippedCount INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN supersededCount INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN promptTemplateId TEXT")
                database.execSQL("ALTER TABLE syllabus_imports ADD COLUMN promptTemplateVersion INTEGER")

                // import_sessions: resumable wizard drafts.
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS import_sessions (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "mode TEXT NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "step TEXT NOT NULL, " +
                        "examName TEXT, " +
                        "examAuthority TEXT, " +
                        "postApplied TEXT, " +
                        "examYear TEXT, " +
                        "stageName TEXT, " +
                        "examDate TEXT, " +
                        "language TEXT, " +
                        "notificationUrl TEXT, " +
                        "materialLinksJson TEXT, " +
                        "additionalInstructions TEXT, " +
                        "officialSourceAvailable INTEGER NOT NULL DEFAULT 0, " +
                        "hasNotificationText INTEGER NOT NULL DEFAULT 0, " +
                        "notificationText TEXT, " +
                        "promptTemplateId TEXT, " +
                        "promptTemplateVersion INTEGER, " +
                        "generatedPrompt TEXT, " +
                        "rawResponse TEXT, " +
                        "documentJson TEXT, " +
                        "originalDocumentJson TEXT, " +
                        "decisionsJson TEXT, " +
                        "issuesJson TEXT, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "committedAt INTEGER, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_import_sessions_projectId ON import_sessions(projectId)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_import_sessions_projectId_status " +
                        "ON import_sessions(projectId, status)",
                )
            }
        }

        /**
         * Weekly recovery. Additive only.
         *
         * Existing projects deliberately get `recoveryEnabled = 0`: the weekly
         * reserve changes how much content fits, so it is opt-in for projects
         * that were planned before this feature. New profiles are inserted from
         * the Kotlin entity default (enabled) by Room, which writes every column.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL("ALTER TABLE availability_profiles ADD COLUMN recoveryEnabled INTEGER NOT NULL DEFAULT 0")
                database.execSQL("ALTER TABLE availability_profiles ADD COLUMN recoveryMode TEXT NOT NULL DEFAULT 'WEEKEND'")
                database.execSQL("ALTER TABLE availability_profiles ADD COLUMN recoveryReservePct REAL NOT NULL DEFAULT 10.0")
                database.execSQL("ALTER TABLE availability_profiles ADD COLUMN recoveryDayOfWeek INTEGER NOT NULL DEFAULT 0")

                database.execSQL("ALTER TABLE daily_plan_blocks ADD COLUMN isRecovery INTEGER NOT NULL DEFAULT 0")

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS weekly_reviews (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "sourceWeekStartDate TEXT NOT NULL, " +
                        "targetWeekStartDate TEXT NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "plannedMinutes INTEGER NOT NULL DEFAULT 0, " +
                        "completedMinutes INTEGER NOT NULL DEFAULT 0, " +
                        "carriedMinutes INTEGER NOT NULL DEFAULT 0, " +
                        "placedMinutes INTEGER NOT NULL DEFAULT 0, " +
                        "overflowMinutes INTEGER NOT NULL DEFAULT 0, " +
                        "reservedMinutes INTEGER NOT NULL DEFAULT 0, " +
                        "batches INTEGER NOT NULL DEFAULT 0, " +
                        "shieldSpent INTEGER NOT NULL DEFAULT 0, " +
                        "shieldEarned INTEGER NOT NULL DEFAULT 0, " +
                        "streakAfter INTEGER NOT NULL DEFAULT 0, " +
                        "clean INTEGER NOT NULL DEFAULT 0, " +
                        "placementsJson TEXT NOT NULL DEFAULT '[]', " +
                        "notes TEXT NOT NULL DEFAULT '', " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_weekly_reviews_projectId_targetWeekStartDate " +
                        "ON weekly_reviews(projectId, targetWeekStartDate)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_weekly_reviews_projectId ON weekly_reviews(projectId)",
                )

                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS recovery_shield_events (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "type TEXT NOT NULL, " +
                        "reason TEXT NOT NULL DEFAULT '', " +
                        "weekStartDate TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_recovery_shield_events_projectId_type_weekStartDate " +
                        "ON recovery_shield_events(projectId, type, weekStartDate)",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_recovery_shield_events_projectId " +
                        "ON recovery_shield_events(projectId)",
                )
            }
        }

        /**
         * Guided AI Plan. Additive only: one new table, no existing row changes.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS guided_plans (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "schemaVersion INTEGER NOT NULL, " +
                        "fingerprint TEXT NOT NULL, " +
                        "documentJson TEXT NOT NULL, " +
                        "warningsJson TEXT NOT NULL, " +
                        "sourceFormat TEXT, " +
                        "promptTemplateId TEXT, " +
                        "promptTemplateVersion INTEGER, " +
                        "sourceReply TEXT NOT NULL, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_guided_plans_projectId " +
                        "ON guided_plans(projectId)",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_guided_plans_fingerprint " +
                        "ON guided_plans(fingerprint)",
                )
            }
        }


        /**
         * Guided plan tracking. Additive only: three new tables, no existing row changes.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS guided_day_progress (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "dayNumber INTEGER NOT NULL, " +
                        "technicalDone INTEGER NOT NULL, " +
                        "technicalDoneOn TEXT, " +
                        "partADone INTEGER NOT NULL, " +
                        "partADoneOn TEXT, " +
                        "checklistJson TEXT NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_guided_day_progress_projectId_dayNumber " +
                        "ON guided_day_progress(projectId, dayNumber)",
                )
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS guided_revision_completions (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "sourceDayNumber INTEGER NOT NULL, " +
                        "cycleIndex INTEGER NOT NULL, " +
                        "status TEXT NOT NULL, " +
                        "completedOn TEXT, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_guided_revision_completions_projectId_sourceDayNumber_cycleIndex " +
                        "ON guided_revision_completions(projectId, sourceDayNumber, cycleIndex)",
                )
                database.execSQL(
                    "CREATE TABLE IF NOT EXISTS guided_mock_results (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "projectId INTEGER NOT NULL, " +
                        "mockNumber INTEGER NOT NULL, " +
                        "scoresJson TEXT NOT NULL, " +
                        "partAMarks REAL, " +
                        "partBMarks REAL, " +
                        "totalMarks REAL, " +
                        "takenOn TEXT NOT NULL, " +
                        "notes TEXT NOT NULL, " +
                        "linkedMockId INTEGER, " +
                        "createdAt INTEGER NOT NULL, " +
                        "updatedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(projectId) REFERENCES projects(id) ON UPDATE NO ACTION ON DELETE CASCADE" +
                        ")",
                )
                database.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_guided_mock_results_projectId_mockNumber " +
                        "ON guided_mock_results(projectId, mockNumber)",
                )
            }
        }

    }
}
